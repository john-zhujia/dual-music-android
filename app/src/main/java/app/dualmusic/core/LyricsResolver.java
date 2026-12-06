package app.dualmusic.core;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Public lyrics follow the recording, independently of the source's audio entitlement. */
public final class LyricsResolver {
    private final Map<String,MusicProvider> providers;
    private final TrackCandidates candidates;

    public LyricsResolver(Map<String,MusicProvider> providers, TrackCandidates candidates) {
        if(providers==null||candidates==null)throw new IllegalArgumentException("Lyric providers and candidates are required");
        this.providers=providers;this.candidates=candidates;
    }

    public JSONObject resolve(JSONObject original,JSONObject effective,long actualDurationMs) throws Exception {
        checkCancelled();
        JSONObject selected=effective==null?original:effective;
        if(selected==null)return unavailable();
        JSONObject anchor=new JSONObject(selected.toString());
        if(actualDurationMs>0)anchor.put("durationMs",actualDurationMs);
        Set<String> visited=new LinkedHashSet<String>();
        JSONObject plain=attempt(anchor,visited);
        if(timed(plain))return plain;

        if(original!=null&&LyricsMatcher.sameRecording(anchor,original)) {
            JSONObject result=attempt(new JSONObject(original.toString()),visited);
            if(timed(result))return result;
            if(plain==null)plain=result;
        }
        for(String providerId:providers.keySet()) {
            checkCancelled();
            if(providerId.equals(anchor.optString("provider")))continue;
            List<JSONObject> matches;
            try { matches=candidates.findLyrics(providerId,anchor); }
            catch(InterruptedException cancelled) { throw cancelled; }
            catch(Exception failure) { checkCancelled();continue; }
            for(JSONObject match:matches) {
                checkCancelled();
                if(!LyricsMatcher.sameRecording(anchor,match))continue;
                JSONObject result=attempt(match,visited);
                if(timed(result))return result;
                if(plain==null)plain=result;
            }
        }
        checkCancelled();
        return plain==null?unavailable():plain;
    }

    private JSONObject attempt(JSONObject track,Set<String> visited) throws Exception {
        checkCancelled();
        String providerId=track.optString("provider"),id=track.optString("id",track.optString("hash"));
        MusicProvider provider=providers.get(providerId);
        if(provider==null||id.isEmpty()||!visited.add(providerId+"\u0000"+id))return null;
        JSONObject result;
        try { result=provider.lyrics(new JSONObject(track.toString())); }
        catch(InterruptedException cancelled) { throw cancelled; }
        catch(Exception failure) { checkCancelled();return null; }
        checkCancelled();
        JSONArray lines=result==null?null:result.optJSONArray("lines");
        if(result==null||!result.optBoolean("available")||lines==null||lines.length()==0)return null;
        return new JSONObject(result.toString()).put("sourceProvider",providerId).put("sourceId",id);
    }

    private static boolean timed(JSONObject result) { return result!=null&&result.optBoolean("timed"); }
    private static JSONObject unavailable() throws Exception {
        return LyricsRepository.unavailable("当前音源及匹配来源暂未提供此版本歌词，请重试").put("retryable",true);
    }
    private static void checkCancelled() throws InterruptedException {
        if(Thread.currentThread().isInterrupted())throw new InterruptedException("歌词查询已取消");
    }
}
