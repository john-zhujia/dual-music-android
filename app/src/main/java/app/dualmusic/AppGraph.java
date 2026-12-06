package app.dualmusic;

import android.content.Context;
import app.dualmusic.android.AndroidHttpTransport;
import app.dualmusic.android.EncryptedSessions;
import app.dualmusic.core.MusicProvider;
import app.dualmusic.core.QueueStore;
import app.dualmusic.core.LikedLibraryCache;
import app.dualmusic.core.TrackCandidates;
import app.dualmusic.core.PlaybackResolver;
import app.dualmusic.core.LyricsResolver;
import app.dualmusic.providers.NeteaseClient;
import app.dualmusic.providers.KugouConceptClient;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class AppGraph {
    private static volatile AppGraph instance;
    public final Map<String,MusicProvider> providers = new LinkedHashMap<String,MusicProvider>();
    public final ExecutorService io = Executors.newFixedThreadPool(4);
    public final QueueStore queues = new QueueStore();
    public final LikedLibraryCache likedCache;
    public final TrackCandidates trackCandidates;
    public final PlaybackResolver playbackResolver;
    public final LyricsResolver lyricsResolver;
    private AppGraph(Context context) {
        EncryptedSessions sessions = new EncryptedSessions(context.getApplicationContext());
        likedCache=new LikedLibraryCache(sessions);
        AndroidHttpTransport http = new AndroidHttpTransport();
        MusicProvider netease = new NeteaseClient(sessions, http);
        MusicProvider kugou = new KugouConceptClient(sessions, http);
        providers.put(netease.id(), netease);
        providers.put(kugou.id(), kugou);
        trackCandidates = new TrackCandidates(providers, likedCache);
        playbackResolver = new PlaybackResolver(providers, trackCandidates);
        lyricsResolver = new LyricsResolver(providers, trackCandidates);
    }
    public static AppGraph get(Context context) {
        if (instance == null) synchronized (AppGraph.class) {
            if (instance == null) instance = new AppGraph(context);
        }
        return instance;
    }
    public MusicProvider provider(String id) {
        MusicProvider provider = providers.get(id);
        if (provider == null) throw new IllegalArgumentException("找不到歌曲对应的平台");
        return provider;
    }
}
