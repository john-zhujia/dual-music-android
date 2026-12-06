package app.dualmusic.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Selects the highest verified, normally authorized recording without changing queue identity. */
public final class PlaybackResolver {
    private static final java.util.concurrent.ThreadPoolExecutor fileLookups=new java.util.concurrent.ThreadPoolExecutor(
            0,1,30,java.util.concurrent.TimeUnit.SECONDS,new java.util.concurrent.SynchronousQueue<Runnable>(),
            job->{Thread thread=new Thread(job,"music-file-lookup");thread.setDaemon(true);return thread;});
    private final Map<String,MusicProvider> providers;
    private final TrackCandidates candidates;

    public PlaybackResolver(Map<String,MusicProvider> providers, TrackCandidates candidates) {
        if (providers == null || candidates == null) throw new IllegalArgumentException("Playback dependencies are required");
        this.providers = providers;
        this.candidates = candidates;
    }

    public JSONObject resolve(JSONObject original, String userQuality) throws Exception {
        TrackCandidates.checkInterrupted();
        if (original == null) throw new IllegalArgumentException("歌曲信息缺失");
        String quality = userQuality == null ? "highest" : userQuality.trim().toLowerCase(Locale.ROOT);
        boolean highest = quality.isEmpty() || "highest".equals(quality) || "auto".equals(quality) || "max".equals(quality);
        if (!highest && PlaybackPolicy.qualityRank(quality) == 0) throw new IllegalArgumentException("无法确认本次要求的音质档位");
        String originalProvider = original.optString("provider");
        Map<String,List<String>> failures = new LinkedHashMap<String,List<String>>();
        Selection originalSelection = null;
        List<Selection> selections = new ArrayList<Selection>();
        MusicProvider preferred = providers.get(originalProvider);
        if (preferred != null) {
            try {
                originalSelection = attempt(preferred, original, highest ? null : quality);
                selections.add(originalSelection);
            } catch (Exception problem) { recordFailure(failures, preferred.label(), problem); }
        } else addFailure(failures, "原平台", "找不到歌曲对应的平台");

        String recording=original.optString("albumAudioId");
        if(preferred!=null&&"kugou-concept".equals(originalProvider)&&recording.matches("[1-9][0-9]*")
                &&(originalSelection==null||originalSelection.rank<PlaybackPolicy.qualityRank("high"))){
            try{
                JSONArray hits=preferred.search(SongMatcher.recordingTitle(original)+" "+original.optString("artist"));
                TrackCandidates.checkInterrupted();
                int verified=0;
                for(int i=0;hits!=null&&i<hits.length()&&verified<2;i++){
                    JSONObject hit=hits.optJSONObject(i);
                    if(hit==null||!originalProvider.equals(hit.optString("provider"))
                            ||!(recording.equals(hit.optString("albumAudioId"))||!original.optString("album").isEmpty()&&original.optString("album").equals(hit.optString("album")))
                            ||original.optString("id").equalsIgnoreCase(hit.optString("id"))||!SongMatcher.sameRecording(original,hit))continue;
                    verified++;
                    Selection fresh;
                    try{fresh=attempt(preferred,hit,highest?null:quality);}
                    catch(Exception problem){recordFailure(failures,preferred.label(),problem);continue;}
                    if(originalSelection==null||fresh.rank>originalSelection.rank){
                        selections.add(fresh);originalSelection=fresh;
                    }
                    if(fresh.rank>=PlaybackPolicy.qualityRank("high"))break;
                }
            }catch(Exception problem){recordFailure(failures,preferred.label(),problem);}
        }
        JSONObject lookupOrigin = new JSONObject((originalSelection==null?original:originalSelection.track).toString());
        if (lookupOrigin.optLong("durationMs", 0) <= 0 && originalSelection != null)
            lookupOrigin.put("durationMs", originalSelection.source.optLong("durationMs", 0));
        List<JSONObject> cloudCandidates=new ArrayList<>();
        if("kugou-concept".equals(originalProvider)){
            cloudCandidates.add(lookupOrigin);
            if(!lookupOrigin.optString("id").equals(original.optString("id")))cloudCandidates.add(original);
        }
        for (Map.Entry<String,MusicProvider> entry : providers.entrySet()) {
            TrackCandidates.checkInterrupted();
            if (entry.getKey().equals(originalProvider)) continue;
            MusicProvider provider = entry.getValue();
            List<JSONObject> matches;
            try { matches = candidates.find(entry.getKey(), lookupOrigin); }
            catch (Exception problem) { recordFailure(failures, provider.label(), problem); continue; }
            if (matches.isEmpty()) { addFailure(failures, provider.label(), "未找到可确认的相同录音"); continue; }
            if("kugou-concept".equals(entry.getKey()))cloudCandidates.addAll(matches);
            for (JSONObject candidate : matches) {
                TrackCandidates.checkInterrupted();
                try {
                    selections.add(attempt(provider, candidate, highest ? null : quality));
                } catch (Exception problem) { recordFailure(failures, provider.label(), problem); }
            }
        }
        TrackCandidates.checkInterrupted();
        int bestRank=0;for(Selection candidate:selections)bestRank=Math.max(bestRank,candidate.rank);
        MusicProvider concept=providers.get("kugou-concept");
        if(concept!=null&&!cloudCandidates.isEmpty()&&bestRank<PlaybackPolicy.qualityRank("high")){
            Selection better=findPersonalFile(concept,cloudCandidates,bestRank,highest?"highest":quality);
            if(better!=null)selections.add(better);
        }
        if (selections.isEmpty()) throw new IllegalStateException(failureMessage(failures));
        Collections.sort(selections, new Comparator<Selection>() {
            @Override public int compare(Selection first, Selection second) {
                int rank = Integer.compare(second.rank, first.rank);
                if (rank != 0) return rank;
                if ("netease".equals(first.provider) != "netease".equals(second.provider))
                    return "netease".equals(first.provider) ? -1 : 1;
                return 0;
            }
        });
        for (Selection selection : selections) selection.source.put("provider", selection.provider)
            .put("switchReason", switchReason(originalProvider, originalSelection, selection));
        Selection best = selections.get(0);
        JSONArray alternatives = new JSONArray();
        for (int i = 1; i < selections.size() && i < 4; i++) alternatives.put(result(selections.get(i)));
        return result(best).put("alternatives", alternatives);
    }

    private Selection findPersonalFile(MusicProvider provider,List<JSONObject> tracks,int initialRank,String floor) throws InterruptedException{
        java.util.concurrent.atomic.AtomicReference<Selection> verified=new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.Future<?> lookup;
        try{
            lookup=fileLookups.submit(()->{
                int best=initialRank;
                for(JSONObject track:tracks){
                    if(Thread.currentThread().isInterrupted()||best>=5)break;
                    try{
                        JSONObject file=provider.personalFile(track,best);
                        if(file==null)continue;
                        PlaybackPolicy.requirePlayable(file,floor,track.optLong("durationMs"));
                        int rank=PlaybackPolicy.qualityRank(file.optString("quality"));
                        if(rank>best){verified.set(new Selection(provider.id(),new JSONObject(track.toString()),file,rank));best=rank;}
                    }catch(InterruptedException interrupted){Thread.currentThread().interrupt();break;}
                    catch(Exception unavailable){/* Keep other verified sources. */}
                }
            });
        }catch(java.util.concurrent.RejectedExecutionException busy){return null;}
        try{lookup.get(5,java.util.concurrent.TimeUnit.SECONDS);}
        catch(java.util.concurrent.TimeoutException|java.util.concurrent.ExecutionException unavailable){/* Optional source. */}
        finally{lookup.cancel(true);}
        return verified.get();
    }
    private String switchReason(String originalProvider, Selection originalSelection, Selection selected) {
        String reason = "";
        if (!originalProvider.equals(selected.provider)) {
            String actualLabel = label(selected.provider);
            if (originalSelection == null) reason = label(originalProvider) + "不可用，已切换" + actualLabel + "的相同录音";
            else if (selected.rank > originalSelection.rank)
                reason = actualLabel + "实际音质更高，已从" + label(originalProvider) + "的"
                    + PlaybackPolicy.qualityLabel(originalSelection.source.optString("quality")) + "切换为"
                    + PlaybackPolicy.qualityLabel(selected.source.optString("quality"));
            else if (selected.rank == originalSelection.rank && "netease".equals(selected.provider))
                reason = "实际音质相同，优先使用网易云";
            else reason = actualLabel + "的相同录音已通过验证，可作为备用音源";
        }
        return reason;
    }

    private Selection attempt(MusicProvider provider, JSONObject candidate, String minimum) throws Exception {
        TrackCandidates.checkInterrupted();
        JSONObject effective = new JSONObject(candidate.toString());
        JSONObject resolved = provider.resolve(new JSONObject(effective.toString()), "highest");
        TrackCandidates.checkInterrupted();
        long reported=resolved==null?0:resolved.optLong("durationMs"),saved=effective.optLong("durationMs");
        String recording=effective.optString("albumAudioId");
        // Some imported cloud filenames retain the user's old file length. Only
        // replace it when the same catalog recording independently confirms the stream length.
        if("kugou-concept".equals(provider.id())&&PlaybackPolicy.qualityRank(resolved==null?"":resolved.optString("quality"))==0&&recording.matches("[1-9][0-9]*")&&saved>0&&reported>0
                &&Math.abs(saved-reported)>Math.max(2500,saved*.02)&&!resolved.optBoolean("trial")){
            JSONArray found=provider.search(LyricsMatcher.searchQuery(effective));
            TrackCandidates.checkInterrupted();
            for(int i=0;found!=null&&i<found.length();i++){
                JSONObject hit=found.optJSONObject(i);
                if(hit!=null&&provider.id().equals(hit.optString("provider"))&&recording.equals(hit.optString("albumAudioId"))
                        &&Math.abs(reported-hit.optLong("durationMs"))<=1000){
                    effective=new JSONObject(hit.toString());
                    resolved=provider.resolve(new JSONObject(effective.toString()),"highest");
                    TrackCandidates.checkInterrupted();break;
                }
            }
        }
        String floor = minimum == null ? resolved == null ? "" : resolved.optString("requestedQuality") : minimum;
        PlaybackPolicy.requirePlayable(resolved, floor, effective.optLong("durationMs", 0));
        JSONObject source = new JSONObject(resolved.toString()).put("provider", provider.id());
        if (effective.optLong("durationMs", 0) <= 0 && source.optLong("durationMs", 0) > 0)
            effective.put("durationMs", source.optLong("durationMs"));
        return new Selection(provider.id(), effective, source, PlaybackPolicy.qualityRank(source.optString("quality")));
    }

    private static JSONObject result(Selection selection) throws Exception {
        return new JSONObject().put("effectiveTrack", selection.track).put("source", selection.source);
    }

    private static void recordFailure(Map<String,List<String>> failures, String provider, Exception problem) throws Exception {
        if (problem instanceof InterruptedException) throw problem;
        TrackCandidates.checkInterrupted();
        addFailure(failures, provider, safe(problem.getMessage()));
    }

    private static void addFailure(Map<String,List<String>> failures, String provider, String reason) {
        List<String> list = failures.get(provider);
        if (list == null) { list = new ArrayList<String>(); failures.put(provider, list); }
        if (!list.contains(reason)) list.add(reason);
    }

    private static String failureMessage(Map<String,List<String>> failures) {
        StringBuilder message = new StringBuilder("未找到可播放的相同录音。");
        for (Map.Entry<String,List<String>> failure : failures.entrySet()) {
            message.append("\n").append(failure.getKey()).append("：");
            for (int i = 0; i < failure.getValue().size(); i++) {
                if (i > 0) message.append("；");
                message.append(failure.getValue().get(i));
            }
        }
        return message.toString();
    }

    private String label(String provider) {
        MusicProvider value = providers.get(provider);
        return value == null ? "原平台" : value.label();
    }

    private static String safe(String message) {
        if (message == null || message.trim().isEmpty()) return "平台暂未提供可用音源";
        String clean = message.replaceAll("(?i)https?://\\S+", "[音源地址已隐藏]")
            .replaceAll("(?i)(cookie|token|authorization|password|signature)\\s*[:=]\\s*\\S+", "$1=[已隐藏]");
        return clean.length() > 160 ? clean.substring(0, 160) : clean;
    }

    private static final class Selection {
        final String provider;
        final JSONObject track, source;
        final int rank;
        Selection(String provider, JSONObject track, JSONObject source, int rank) {
            this.provider = provider; this.track = track; this.source = source; this.rank = rank;
        }
    }
}
