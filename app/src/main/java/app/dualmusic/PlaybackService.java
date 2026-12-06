package app.dualmusic;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import app.dualmusic.core.PlaybackPolicy;
import app.dualmusic.core.SeekState;
import app.dualmusic.core.MediaSourcePolicy;
import app.dualmusic.core.QueueStore;
import app.dualmusic.core.PlaybackQueue;
import app.dualmusic.core.ListeningProgress;
import app.dualmusic.providers.KugouConceptClient;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.json.JSONArray;
import org.json.JSONObject;

/** Single foreground playback owner. Provider resolution runs off the Android main thread. */
public final class PlaybackService extends Service {
    public static final String ACTION_PLAY = "app.dualmusic.PLAY";
    public static final String ACTION_NEXT = "app.dualmusic.NEXT";
    public static final String ACTION_PREV = "app.dualmusic.PREV";
    public static final String ACTION_TOGGLE = "app.dualmusic.TOGGLE";
    public static final String ACTION_STOP = "app.dualmusic.STOP";
    public static final String ACTION_SEEK = "app.dualmusic.SEEK";
    public static final String ACTION_QUEUE_ADD = "app.dualmusic.QUEUE_ADD";
    public static final String ACTION_QUEUE_NEXT = "app.dualmusic.QUEUE_NEXT";
    public static final String ACTION_QUEUE_REMOVE = "app.dualmusic.QUEUE_REMOVE";
    public static final String ACTION_QUEUE_MOVE = "app.dualmusic.QUEUE_MOVE";
    public static final String ACTION_QUEUE_SELECT = "app.dualmusic.QUEUE_SELECT";
    public static final String ACTION_QUEUE_CLEAR_UPCOMING = "app.dualmusic.QUEUE_CLEAR_UPCOMING";
    private static final String CHANNEL = "music_playback";
    private static final int NOTIFICATION_ID = 1001;
    private static final Object SNAPSHOT_LOCK = new Object();
    private static JSONObject latestSnapshot = initialSnapshot();
    private static final Object QUEUE_RESULTS_LOCK = new Object();
    private static final Map<String,JSONObject> QUEUE_RESULTS = new LinkedHashMap<String,JSONObject>();

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService resolver = Executors.newSingleThreadExecutor();
    private final AudioAttributes audioAttributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    private MediaSession session;
    private MediaPlayer player;
    private Future<?> pendingResolution;
    private JSONArray queue = new JSONArray();
    private PlaybackQueue playbackQueue;
    private String queueId = "";
    private String queueError = "";
    private JSONObject track = new JSONObject();
    private JSONObject effectiveTrack = new JSONObject();
    private JSONObject source = new JSONObject();
    private JSONArray alternativeSources = new JSONArray();
    private int nextAlternative;
    private long fallbackPositionMs;
    private int index = -1;
    private String quality = "highest";
    private String state = "idle";
    private String error = "";
    private long generation;
    private long positionMs;
    private long durationMs;
    private final SeekState seekState = new SeekState();
    private long seekSerial, seekRequestId;
    private boolean prepared;
    private boolean wantsPlay;
    private boolean resumeOnFocusGain;
    private boolean focusGranted;
    private boolean foreground;
    private boolean destroyed;
    private boolean receiverRegistered;
    private final ListeningProgress listeningProgress = new ListeningProgress();
    private long listeningSession = -1;
    private KugouConceptClient listeningProvider;
    private String listeningDay = "";

    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) pause(false);
        }
    };
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (destroyed) return;
            publish(false);
            main.postDelayed(this, 1000);
        }
    };

    public static JSONObject snapshot() {
        synchronized (SNAPSHOT_LOCK) {
            try { return new JSONObject(latestSnapshot.toString()); }
            catch (Exception ignored) { return initialSnapshot(); }
        }
    }

    /** Per-command acknowledgement; queue edits can be rejected after the activity enqueues an Intent. */
    public static JSONObject queueCommandResult(String requestId) {
        if (!validQueueCommandId(requestId)) return null;
        synchronized (QUEUE_RESULTS_LOCK) {
            JSONObject result = QUEUE_RESULTS.get(requestId);
            return result == null ? null : copy(result);
        }
    }

    private static void recordQueueCommandResult(String requestId, boolean success, String message) {
        if (!validQueueCommandId(requestId)) return;
        JSONObject result = new JSONObject();put(result, "success", success);put(result, "error", success ? "" : message);
        synchronized (QUEUE_RESULTS_LOCK) {
            QUEUE_RESULTS.remove(requestId);QUEUE_RESULTS.put(requestId, result);
            while (QUEUE_RESULTS.size() > 32) QUEUE_RESULTS.remove(QUEUE_RESULTS.keySet().iterator().next());
        }
    }

    private static boolean validQueueCommandId(String value) { return value != null && !value.isEmpty() && value.length() <= 128; }

    @Override public void onCreate() {
        super.onCreate();
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(audioAttributes).setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener(new AudioManager.OnAudioFocusChangeListener() {
                    @Override public void onAudioFocusChange(int change) {
                        if (destroyed) return;
                        if (change == AudioManager.AUDIOFOCUS_GAIN) {
                            focusGranted = true;
                            if (resumeOnFocusGain) { resumeOnFocusGain = false; startPrepared(); }
                        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                                || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                            focusGranted = false;
                            // Buffering may still have an active player; transient focus loss must pause it too.
                            if (prepared && wantsPlay) pause(true);
                        } else if (change == AudioManager.AUDIOFOCUS_LOSS) {
                            focusGranted = false;
                            pause(false);
                            abandonFocus();
                        }
                    }
                }, main).build();
        session = new MediaSession(this, "DualMusic");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setPlaybackToLocal(audioAttributes);
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { resume(); }
            @Override public void onPause() { pause(false); }
            @Override public void onStop() { stopPlayback(); }
            @Override public void onSkipToNext() { next(false); }
            @Override public void onSkipToPrevious() { previous(); }
            @Override public void onSeekTo(long position) { seek(position); }
        }, main);
        session.setActive(true);
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "音乐播放", NotificationManager.IMPORTANCE_LOW));
        ensureForeground();
        IntentFilter noisy = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(noisyReceiver, noisy, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(noisyReceiver, noisy);
        receiverRegistered = true;
        restoreQueue();
        main.post(ticker);
        publish(true);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) { stopPlayback(); return START_NOT_STICKY; }
        String action = intent.getAction();
        try {
            if (isQueueAction(action)) {
                String commandId = intent.getStringExtra("queueCommandId");
                try { editQueue(intent, action);recordQueueCommandResult(commandId, true, ""); }
                catch (Exception rejectedEdit) {
                    queueError = safeMessage(rejectedEdit);recordQueueCommandResult(commandId, false, queueError);
                    publish(true);retireStoppedQueue();
                }
                return START_NOT_STICKY;
            }
            if (("stopped".equals(state) || "error".equals(state) || "completed".equals(state) || "idle".equals(state))
                    && (ACTION_PLAY.equals(action) || ACTION_TOGGLE.equals(action) || ACTION_NEXT.equals(action) || ACTION_PREV.equals(action))) {
                String replayQuality = intent.getStringExtra("quality");
                if (replayQuality != null && !replayQuality.isEmpty()) quality = replayQuality;
            }
            if (ACTION_PLAY.equals(action)) {
                String encodedQueue = intent.getStringExtra("queue");
                String queueId = intent.getStringExtra("queueId");
                if (encodedQueue == null && queueId == null) resume();
                else {
                    JSONArray selectedQueue = queueId == null ? new JSONArray(encodedQueue) : AppGraph.get(this).queues.get(queueId);
                    int maximum = queueId == null ? 500 : QueueStore.MAX_TRACKS;
                    if (selectedQueue.length() == 0 || selectedQueue.length() > maximum) {
                        throw new IllegalArgumentException("播放队列数量超出支持范围。");
                    }
                    int selectedIndex = intent.getIntExtra("index", 0);
                    if (selectedIndex < 0 || selectedIndex >= selectedQueue.length()) {
                        throw new IllegalArgumentException("播放队列位置无效。");
                    }
                    QueueStore store = AppGraph.get(this).queues;
                    String selectedQueueId = queueId == null ? store.put(selectedQueue) : queueId;
                    playbackQueue = store.activate(selectedQueueId, selectedIndex);
                    this.queueId = selectedQueueId;
                    syncQueue();
                    queueError = "";
                    quality = intent.getStringExtra("quality");
                    if (quality == null || quality.length() == 0) quality = "highest";
                    playIndex(selectedIndex);
                }
            } else if (ACTION_NEXT.equals(action)) next(false);
            else if (ACTION_PREV.equals(action)) previous();
            else if (ACTION_TOGGLE.equals(action)) {
                if ("playing".equals(state) || "loading".equals(state) || "buffering".equals(state)) pause(false);
                else resume();
            } else if (ACTION_SEEK.equals(action)) {
                seekRequestId = intent.getLongExtra("requestId", 0);
                seek(intent.getLongExtra("positionMs", 0));
            }
            else if (ACTION_STOP.equals(action)) {
                String account = intent.getStringExtra("accountProvider");
                if (account != null) discardAccountAlternatives(account);
                if (account == null || "loading".equals(state) || account.equals(track.optString("provider"))
                        || account.equals(source.optString("provider"))) stopPlayback();
            }
        } catch (Exception problem) { fail(safeMessage(problem)); }
        return START_NOT_STICKY;
    }

    private void playIndex(int selectedIndex) {
        if (selectedIndex < 0 || selectedIndex >= queue.length()) return;
        if (playbackQueue != null) playbackQueue.selectIndex(selectedIndex);
        cancelResolution();
        releasePlayer();
        abandonFocus();
        index = selectedIndex;
        track = queue.optJSONObject(index);
        if (track == null) { track = new JSONObject(); fail("队列中的歌曲数据无效。"); return; }
        effectiveTrack = new JSONObject();
        fallbackPositionMs = 0;
        source = new JSONObject();
        positionMs = 0;
        durationMs = track.optLong("durationMs", 0);
        error = "";
        state = "loading";
        wantsPlay = true;
        resumeOnFocusGain = false;
        ensureForeground();
        publish(true);
        final long requestGeneration = generation;
        final JSONObject requestedTrack = copy(track);
        final String requestedQuality = quality;
        pendingResolution = resolver.submit(new Runnable() {
            @Override public void run() {
                try {
                    final AppGraph graph = AppGraph.get(PlaybackService.this);
                    final app.dualmusic.core.MusicProvider concept = graph.providers.get("kugou-concept");
                    final KugouConceptClient benefitProvider = concept instanceof KugouConceptClient ? (KugouConceptClient)concept : null;
                    long capturedSession = -1;
                    try { if(benefitProvider != null) capturedSession = benefitProvider.captureListeningSession(); }
                    catch(Exception unavailable) { /* Missing Concept login never prevents other music. */ }
                    final long benefitSession = capturedSession;
                    final JSONObject selection = graph.playbackResolver.resolve(requestedTrack, requestedQuality);
                    final JSONObject resolved = selection.getJSONObject("source");
                    final JSONObject selectedTrack = selection.getJSONObject("effectiveTrack");
                    PlaybackPolicy.requirePlayable(resolved, requestedQuality, selectedTrack.optLong("durationMs", 0));
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (!destroyed && requestGeneration == generation) {
                                JSONArray alternatives = selection.optJSONArray("alternatives");
                                alternativeSources = alternatives == null ? new JSONArray() : alternatives;
                                nextAlternative = 0;
                                effectiveTrack = selectedTrack;
                                listeningProvider = benefitProvider;
                                listeningSession = benefitSession;
                                prepareSource(resolved, requestGeneration);
                            }
                        }
                    });
                } catch (final Exception problem) {
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (!destroyed && requestGeneration == generation) fail(safeMessage(problem));
                        }
                    });
                }
            }
        });
        main.postDelayed(new Runnable() {
            @Override public void run() {
                if (!destroyed && generation == requestGeneration && source.length() == 0 && !prepared) {
                    fail("查询音源超时，请检查网络后重试。");
                }
            }
        }, 45000);
    }

    private static boolean isQueueAction(String action) {
        return ACTION_QUEUE_ADD.equals(action) || ACTION_QUEUE_NEXT.equals(action) || ACTION_QUEUE_REMOVE.equals(action)
                || ACTION_QUEUE_MOVE.equals(action) || ACTION_QUEUE_SELECT.equals(action) || ACTION_QUEUE_CLEAR_UPCOMING.equals(action);
    }

    /** All queue edits run on the service main thread, with optimistic revisions from the visible sheet. */
    private void editQueue(Intent intent, String action) {
        QueueStore store = AppGraph.get(this).queues;
        String requestedId = intent.getStringExtra("queueId");
        long expectedRevision = intent.getLongExtra("queueRevision", -1);
        boolean adding = ACTION_QUEUE_ADD.equals(action) || ACTION_QUEUE_NEXT.equals(action);
        boolean planCreated = false;
        if (playbackQueue == null) {
            if (!adding || (requestedId != null && !requestedId.isEmpty()) || expectedRevision != 0)
                throw new IllegalArgumentException("播放队列已经变化，请刷新后重试。");
            String addId = intent.getStringExtra("addQueueId");
            playbackQueue = store.activate(addId, 0);queueId = addId;planCreated = true;
            String requestedQuality = intent.getStringExtra("quality");
            if (requestedQuality != null && !requestedQuality.isEmpty()) quality = requestedQuality;
        } else {
            if (!queueId.equals(requestedId) || expectedRevision != playbackQueue.revision())
                throw new IllegalArgumentException("播放队列已经变化，请刷新后重试。");
        }
        queueError = "";
        String previousEntry = playbackQueue.currentEntryId();
        boolean wasActive = "playing".equals(state) || "loading".equals(state) || "buffering".equals(state) || "paused".equals(state);
        boolean continuePlaying = wantsPlay;
        if (adding && !planCreated) {
            JSONArray additions = store.get(intent.getStringExtra("addQueueId"));
            playbackQueue.add(additions, ACTION_QUEUE_NEXT.equals(action), expectedRevision);
        } else if (ACTION_QUEUE_REMOVE.equals(action)) playbackQueue.remove(intent.getStringExtra("entryId"), expectedRevision);
        else if (ACTION_QUEUE_MOVE.equals(action)) playbackQueue.move(intent.getStringExtra("entryId"), intent.getIntExtra("toIndex", -1), expectedRevision);
        else if (ACTION_QUEUE_CLEAR_UPCOMING.equals(action)) playbackQueue.clearUpcoming(expectedRevision);
        else if (ACTION_QUEUE_SELECT.equals(action)) playbackQueue.select(intent.getStringExtra("entryId"), expectedRevision);
        syncQueue();
        if (queue.length() == 0) {
            track = new JSONObject();effectiveTrack = new JSONObject();source = new JSONObject();durationMs = 0;
            stopPlayback();return;
        }
        boolean changedCurrent = !previousEntry.equals(playbackQueue.currentEntryId());
        if (ACTION_QUEUE_SELECT.equals(action)) {
            if (changedCurrent) playIndex(index);else resume();
        } else if (changedCurrent && wasActive) {
            playIndex(index);
            if (!continuePlaying) pause(false);
        } else if (planCreated || changedCurrent || track.length() == 0) {
            // Planning an idle queue must not start network resolution or resurrect a stopped stream.
            track = queue.optJSONObject(index);effectiveTrack = new JSONObject();source = new JSONObject();
            positionMs = 0;durationMs = track.optLong("durationMs", 0);error = "";state = "stopped";wantsPlay = false;
            publish(true);retireStoppedQueue();
        } else {
            // No player/resolver/focus calls here: edits to upcoming rows preserve playback exactly.
            publish(true);retireStoppedQueue();
        }
    }

    private void restoreQueue() {
        QueueStore store = AppGraph.get(this).queues;
        playbackQueue = store.active();queueId = store.activeId();
        if (playbackQueue == null) return;
        JSONObject previous = snapshot();quality = previous.optString("quality", "highest");
        syncQueue();
        track = index < 0 ? new JSONObject() : queue.optJSONObject(index);
        durationMs = track.optLong("durationMs", 0);state = "stopped";
    }

    private void syncQueue() {
        queue = playbackQueue.tracks();index = playbackQueue.index();
    }

    private void retireStoppedQueue() {
        if ("stopped".equals(state) || "idle".equals(state) || "error".equals(state) || "completed".equals(state)) {
            stopForeground(true);foreground = false;stopSelf();
        }
    }

    private void prepareSource(JSONObject resolved, final long requestGeneration) {
        try {
            listeningProgress.reset();
            Uri uri = Uri.parse(resolved.optString("url"));
            MediaSourcePolicy.requireAllowed(resolved.optString("url"));
            source = resolved;
            final MediaPlayer nextPlayer = new MediaPlayer();
            player = nextPlayer;
            prepared = false;
            nextPlayer.setAudioAttributes(audioAttributes);
            nextPlayer.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
            nextPlayer.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer readyPlayer) {
                    if (destroyed || player != readyPlayer || generation != requestGeneration) return;
                    try {
                        long actualDuration = Math.max(0, readyPlayer.getDuration());
                        if (actualDuration <= 0) throw new IllegalArgumentException("播放器无法确认音源完整时长，已停止播放。");
                        JSONObject measuredSource = copy(source);
                        measuredSource.put("durationMs", actualDuration);
                        PlaybackPolicy.requirePlayable(measuredSource,
                                quality, effectiveTrack.optLong("durationMs", track.optLong("durationMs", 0)));
                        source = measuredSource;
                        durationMs = actualDuration;
                        prepared = true;
                        long resumePosition = fallbackPositionMs;
                        fallbackPositionMs = 0;
                        if (resumePosition > 0) {
                            long dispatch = seekState.request(resumePosition, durationMs);
                            if (dispatch >= 0) dispatchSeek(dispatch);
                            if (generation != requestGeneration || player != readyPlayer) return;
                        }
                        if (wantsPlay) startPrepared();
                        else { state = "paused"; publish(true); }
                    } catch (Exception problem) { tryAlternativeSource(safeMessage(problem), requestGeneration); }
                }
            });
            nextPlayer.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer completedPlayer) {
                    if (!destroyed && player == completedPlayer && generation == requestGeneration) next(true);
                }
            });
            nextPlayer.setOnSeekCompleteListener(new MediaPlayer.OnSeekCompleteListener() {
                @Override public void onSeekComplete(MediaPlayer current) {
                    if (destroyed || current != player || generation != requestGeneration) return;
                    listeningProgress.interrupt();
                    long following = seekState.complete();
                    if (following >= 0) dispatchSeek(following);
                    publish(true);
                }
            });
            nextPlayer.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer failedPlayer, int what, int extra) {
                    if (!destroyed && player == failedPlayer && generation == requestGeneration) {
                        tryAlternativeSource("系统播放器无法播放此音源（" + what + "/" + extra + "）。", requestGeneration);
                    }
                    return true;
                }
            });
            nextPlayer.setOnInfoListener(new MediaPlayer.OnInfoListener() {
                @Override public boolean onInfo(MediaPlayer current, int what, int extra) {
                    if (current != player || destroyed) return false;
                    if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START && wantsPlay) {
                        state = "buffering"; publish(true);
                    } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END && wantsPlay && prepared) {
                        state = "playing"; publish(true);
                    }
                    return false;
                }
            });
            // The provider URL carries its normal short-lived authorization. No account cookies go to a CDN.
            nextPlayer.setDataSource(this, uri);
            state = wantsPlay ? "buffering" : "paused";
            publish(true);
            nextPlayer.prepareAsync();
            main.postDelayed(new Runnable() {
                @Override public void run() {
                    if (!destroyed && player == nextPlayer && generation == requestGeneration && !prepared) {
                        tryAlternativeSource("音源加载超时，请检查网络后重试。", requestGeneration);
                    }
                }
            }, 20000);
        } catch (Exception problem) { tryAlternativeSource(safeMessage(problem), requestGeneration); }
    }

    private void tryAlternativeSource(String reason, long requestGeneration) {
        if (destroyed || requestGeneration != generation) return;
        releasePlayer();
        fallbackPositionMs = Math.max(fallbackPositionMs, positionMs);
        while (nextAlternative < alternativeSources.length()) {
            JSONObject alternative = alternativeSources.optJSONObject(nextAlternative++);
            if (alternative == null) continue;
            JSONObject candidateTrack = alternative.optJSONObject("effectiveTrack"), candidateSource = alternative.optJSONObject("source");
            if (candidateTrack == null || candidateSource == null) continue;
            try {
                PlaybackPolicy.requirePlayable(candidateSource, quality, candidateTrack.optLong("durationMs", 0));
                candidateSource = copy(candidateSource);
                String provider = "netease".equals(candidateSource.optString("provider")) ? "网易云" : "酷狗概念版";
                candidateSource.put("switchReason", "上一音源播放失败，已改用" + provider + "的" + PlaybackPolicy.qualityLabel(candidateSource.optString("quality")));
                effectiveTrack = copy(candidateTrack);
                durationMs = effectiveTrack.optLong("durationMs", 0);
                error = "";
                prepareSource(candidateSource, requestGeneration);
                return;
            } catch (Exception invalidAlternative) { reason = safeMessage(invalidAlternative); }
        }
        fail(reason);
    }

    private void discardAccountAlternatives(String providerId) {
        JSONArray retained = new JSONArray();
        for (int i = nextAlternative; i < alternativeSources.length(); i++) {
            JSONObject item = alternativeSources.optJSONObject(i);
            JSONObject candidate = item == null ? null : item.optJSONObject("source");
            if (candidate != null && !providerId.equals(candidate.optString("provider"))) retained.put(item);
        }
        alternativeSources = retained;
        nextAlternative = 0;
    }

    private void resume() {
        if (destroyed) return;
        resumeOnFocusGain = false;
        wantsPlay = true;
        ensureForeground();
        if (player != null) {
            if (prepared) startPrepared();
            else { state = "buffering"; publish(true); }
        } else if (pendingResolution != null && !pendingResolution.isDone()) {
            state = "loading"; publish(true);
        } else if (index >= 0 && index < queue.length()) playIndex(index);
        else { state = "idle"; wantsPlay = false; publish(true); retireStoppedQueue(); }
    }

    private void startPrepared() {
        if (player == null || !prepared || destroyed) return;
        try {
            ensureForeground();
            if (!focusGranted) {
                focusGranted = audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
                if (!focusGranted) {
                    wantsPlay = false;
                    state = "paused";
                    error = "系统暂未授予音频焦点，请稍后继续播放。";
                    publish(true);
                    return;
                }
            }
            wantsPlay = true;
            error = "";
            player.start();
            state = "playing";
            publish(true);
        } catch (Exception problem) { tryAlternativeSource(safeMessage(problem), generation); }
    }

    private void pause(boolean forFocusLoss) {
        listeningProgress.interrupt();
        wantsPlay = false;
        resumeOnFocusGain = forFocusLoss;
        if (player != null && prepared) {
            try { if (player.isPlaying()) player.pause(); }
            catch (IllegalStateException ignored) { }
        }
        if (index >= 0) state = "paused";
        if (!forFocusLoss) abandonFocus();
        publish(true);
    }

    private void next(boolean fromCompletion) {
        if (index + 1 < queue.length()) playIndex(index + 1);
        else if (fromCompletion) {
            positionMs = durationMs;
            cancelResolution();
            releasePlayer();
            abandonFocus();
            wantsPlay = false;
            state = "completed";
            publish(true);
            stopForeground(false);
            foreground = false;
        } else retireStoppedQueue();
    }
    private void previous() {
        if (index > 0) playIndex(index - 1);
        else if (index == 0 && player == null && (pendingResolution == null || pendingResolution.isDone())) playIndex(0);
        else { seek(0); retireStoppedQueue(); }
    }
    private void seek(long requestedPosition) {
        if (player == null || !prepared) return;
        listeningProgress.interrupt();
        long dispatch = seekState.request(requestedPosition, durationMs);
        if (dispatch >= 0) dispatchSeek(dispatch);
        publish(true);
    }
    private void dispatchSeek(long target) {
        final MediaPlayer current = player;
        final long serial = ++seekSerial;
        try {
            current.seekTo(target, MediaPlayer.SEEK_CLOSEST);
            main.postDelayed(new Runnable() {
                @Override public void run() {
                    if (!destroyed && player == current && seekSerial == serial && seekState.pending()) {
                        fail("此音源未能完成进度跳转，请重新选择歌曲后再试。");
                    }
                }
            }, 20000);
        } catch (IllegalStateException ignored) { fail("播放器当前无法调整进度。"); }
    }

    private void stopPlayback() {
        cancelResolution();
        releasePlayer();
        abandonFocus();
        wantsPlay = false;
        resumeOnFocusGain = false;
        state = "stopped";
        error = "";
        positionMs = 0;
        publish(true);
        stopForeground(true);
        foreground = false;
        stopSelf();
    }
    private void fail(String message) {
        cancelResolution();
        releasePlayer();
        abandonFocus();
        wantsPlay = false;
        resumeOnFocusGain = false;
        state = "error";
        error = message;
        publish(true);
        // Retry is an explicit track selection in the UI. Do not retain a foreground service
        // or an old queue containing expiring provider data after a failed playback attempt.
        stopForeground(true);
        foreground = false;
        stopSelf();
    }
    private void cancelResolution() {
        generation++;
        alternativeSources = new JSONArray();
        nextAlternative = 0;
        if (pendingResolution != null) { pendingResolution.cancel(true); pendingResolution = null; }
    }
    private void releasePlayer() {
        listeningProgress.reset();
        seekState.clear(); ++seekSerial;
        MediaPlayer old = player;
        player = null;
        if (old == null) { prepared = false; return; }
        if (prepared) {
            try { positionMs = Math.max(0, old.getCurrentPosition()); }
            catch (IllegalStateException ignored) { }
        }
        prepared = false;
        old.setOnPreparedListener(null);
        old.setOnCompletionListener(null);
        old.setOnErrorListener(null);
        old.setOnInfoListener(null);
        old.setOnSeekCompleteListener(null);
        old.release();
    }
    private void abandonFocus() {
        resumeOnFocusGain = false;
        if (audioManager != null && focusRequest != null) audioManager.abandonAudioFocusRequest(focusRequest);
        focusGranted = false;
    }

    private void ensureForeground() {
        if (foreground || destroyed || session == null) return;
        Notification notification = notification();
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(NOTIFICATION_ID, notification);
        foreground = true;
    }
    private Notification notification() {
        boolean active = wantsPlay && ("playing".equals(state) || "loading".equals(state) || "buffering".equals(state));
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(this, 10, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String subtitle = track.optString("artist", "");
        String provider = source.optString("provider", track.optString("provider", ""));
        if (provider.length() > 0) subtitle += (subtitle.length() == 0 ? "" : " · ") + provider;
        if ("error".equals(state)) subtitle = error;
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(track.optString("title", "John’s Music Harbor"))
                .setContentText(subtitle)
                .setContentIntent(content)
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(active)
                .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_previous, "上一首", action(ACTION_PREV, 1)).build())
                .addAction(new Notification.Action.Builder(active ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                        active ? "暂停" : "播放", action(ACTION_TOGGLE, 2)).build())
                .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_next, "下一首", action(ACTION_NEXT, 3)).build())
                .addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "停止", action(ACTION_STOP, 4)).build())
                .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2))
                .build();
    }
    private PendingIntent action(String action, int requestCode) {
        return PendingIntent.getService(this, requestCode, new Intent(this, PlaybackService.class).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private void publish(boolean updateNotification) {
        if (player != null && prepared) {
            try { positionMs = seekState.position(Math.max(0, player.getCurrentPosition())); durationMs = Math.max(0, player.getDuration()); }
            catch (IllegalStateException ignored) { }
        }
        observeConceptListening();
        JSONObject snapshot = initialSnapshot();
        put(snapshot, "state", state);
        String[] trackFields = { "provider", "id", "hash", "title", "artist", "album", "albumId", "albumAudioId", "durationMs", "artwork", "maxQuality", "version", "versionName", "versionType" };
        put(snapshot, "track", selectedFields(track, trackFields));
        put(snapshot, "effectiveTrack", selectedFields(effectiveTrack, trackFields));
        put(snapshot, "source", selectedFields(source, new String[] { "provider", "quality", "requestedQuality", "catalogRequestedQuality", "qualityNotice", "switchReason", "bitrate", "format", "durationMs", "trial", "sampleRate", "bitDepth", "size" }));
        put(snapshot, "index", index);
        put(snapshot, "queueSize", queue.length());
        put(snapshot, "queueId", queueId);
        put(snapshot, "queueRevision", playbackQueue == null ? 0L : playbackQueue.revision());
        put(snapshot, "entryId", playbackQueue == null ? "" : playbackQueue.currentEntryId());
        put(snapshot, "queueError", queueError);
        put(snapshot, "quality", quality);
        put(snapshot, "positionMs", positionMs);
        put(snapshot, "durationMs", durationMs);
        put(snapshot, "seekPending", seekState.pending());
        put(snapshot, "seekRequestId", seekRequestId);
        put(snapshot, "seekable", player != null && prepared && durationMs > 0);
        put(snapshot, "error", error);
        synchronized (SNAPSHOT_LOCK) { latestSnapshot = snapshot; }
        if (session != null) {
            int playbackState = "playing".equals(state) ? PlaybackState.STATE_PLAYING
                    : "paused".equals(state) ? PlaybackState.STATE_PAUSED
                    : "loading".equals(state) || "buffering".equals(state) ? PlaybackState.STATE_BUFFERING
                    : "error".equals(state) ? PlaybackState.STATE_ERROR : PlaybackState.STATE_STOPPED;
            PlaybackState.Builder builder = new PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                            | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                            | PlaybackState.ACTION_STOP | PlaybackState.ACTION_SEEK_TO)
                    .setState(playbackState, positionMs, "playing".equals(state) ? 1f : 0f, SystemClock.elapsedRealtime());
            if (error.length() > 0) builder.setErrorMessage(error);
            session.setPlaybackState(builder.build());
            session.setMetadata(new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, track.optString("title"))
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, track.optString("artist"))
                    .putString(MediaMetadata.METADATA_KEY_ALBUM, track.optString("album"))
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs).build());
        }
        if (updateNotification && session != null && !destroyed) {
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFICATION_ID, notification());
        }
    }

    /** Observe actual player movement, never the seek bar's optimistic target. */
    private void observeConceptListening() {
        if(destroyed || player == null || !prepared || listeningProvider == null || listeningSession < 0
                || !"kugou-concept".equals(source.optString("provider"))
                || !"kugou-concept".equals(effectiveTrack.optString("provider"))) {
            listeningProgress.interrupt();return;
        }
        final Context application = getApplicationContext();
        if(!application.getSharedPreferences("music_library", MODE_PRIVATE).getBoolean("auto_concept_vip", true)) {
            listeningProgress.reset();return;
        }
        final String observedDay = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).toString();
        if(!observedDay.equals(listeningDay)){listeningProgress.reset();listeningDay=observedDay;}
        try {
            listeningProgress.sample(SystemClock.elapsedRealtime(), player.getCurrentPosition(),
                    "playing".equals(state) && wantsPlay && player.isPlaying(),
                    seekState.pending() || "buffering".equals(state));
        } catch(IllegalStateException unavailable) {listeningProgress.interrupt();return;}
        if(!listeningProgress.consumeThreshold())return;
        final JSONObject playedTrack = copy(effectiveTrack);
        final long observedMs = listeningProgress.observedMs(), accountSession = listeningSession;
        final KugouConceptClient provider = listeningProvider;
        // The application worker may finish after stopping a song. It only reports
        // playback already observed, and the provider rejects a changed account.
        AppGraph.get(application).io.execute(()->{
            if(!application.getSharedPreferences("music_library", MODE_PRIVATE).getBoolean("auto_concept_vip", true))return;
            if(!observedDay.equals(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).toString()))return;
            try {provider.processAutomaticListening(playedTrack, observedMs, accountSession, observedDay,
                    ()->application.getSharedPreferences("music_library", MODE_PRIVATE).getBoolean("auto_concept_vip", true));}
            catch(Exception ignored) { /* Provider stores a safe result for the account panel; audio stays untouched. */ }
        });
    }

    @Override public void onDestroy() {
        destroyed = true;
        main.removeCallbacksAndMessages(null);
        cancelResolution();
        resolver.shutdownNow();
        releasePlayer();
        abandonFocus();
        if (receiverRegistered) { unregisterReceiver(noisyReceiver); receiverRegistered = false; }
        // Keep the last redacted failure visible to the activity after this service is gone.
        if (!"error".equals(state)) state = "stopped";
        wantsPlay = false;
        publish(false);
        if (session != null) { session.setActive(false); session.release(); session = null; }
        stopForeground(true);
        foreground = false;
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }

    private static JSONObject initialSnapshot() {
        JSONObject result = new JSONObject();
        put(result, "state", "idle"); put(result, "track", new JSONObject()); put(result, "effectiveTrack", new JSONObject()); put(result, "source", new JSONObject());
        put(result, "index", -1); put(result, "positionMs", 0); put(result, "durationMs", 0); put(result, "error", "");
        put(result, "queueId", "");put(result, "queueRevision", 0L);put(result, "entryId", "");put(result, "queueSize", 0);put(result, "queueError", "");put(result, "quality", "highest");
        return result;
    }
    private static JSONObject selectedFields(JSONObject from, String[] names) {
        JSONObject result = new JSONObject();
        for (String name : names) if (from.has(name)) put(result, name, from.opt(name));
        return result;
    }
    private static JSONObject copy(JSONObject value) {
        try { return new JSONObject(value.toString()); }
        catch (Exception ignored) { return new JSONObject(); }
    }
    private static void put(JSONObject object, String key, Object value) {
        try { object.put(key, value); } catch (Exception impossible) { throw new IllegalArgumentException(impossible); }
    }
    private static String safeMessage(Exception problem) {
        String message = problem.getMessage();
        if (message == null || message.trim().length() == 0) return "播放失败，请检查网络、账号权限和所选音质。";
        message = message.replaceAll("(?i)https?://\\S+", "[音源地址已隐藏]")
                .replaceAll("(?i)(cookie|token|authorization|password|signature)\\s*[:=]\\s*\\S+", "$1=[已隐藏]");
        return message.length() > 600 ? message.substring(0, 600) : message;
    }
}
