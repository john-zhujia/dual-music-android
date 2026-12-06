package app.dualmusic.core;

import java.lang.reflect.InvocationTargetException;
import org.json.JSONArray;
import org.json.JSONObject;

public final class FavoriteTrackTest {
    public static void main(String[] args)throws Exception {
        QueueStore store=new QueueStore();JSONObject original=song("kugou-concept","a").put("maxQuality","high")
            .put("highHash","11111111111111111111111111111111").put("flacHash","22222222222222222222222222222222")
            .put("albumAudioId","123").put("versionName","Studio");
        String id=store.put(new JSONArray().put(original));PlaybackQueue active=store.activate(id,0);
        JSONObject snapshot=new JSONObject().put("queueId",id).put("entryId",active.currentEntryId()).put("index",0)
            .put("track",song("kugou-concept","a").put("maxQuality","high"));
        JSONObject saved=extract(snapshot,store);
        check(original.optString("highHash").equals(saved.optString("highHash"))&&original.optString("flacHash").equals(saved.optString("flacHash")),"player heart preserves original grade proof");
        check("123".equals(saved.optString("albumAudioId"))&&"Studio".equals(saved.optString("versionName")),"recording metadata retained");
        saved.put("title","changed");check(!"changed".equals(active.current().optString("title")),"favorite metadata is a defensive copy");
        JSONObject ne=song("netease","42");String neId=store.put(new JSONArray().put(ne));PlaybackQueue neQueue=store.activate(neId,0);
        JSONObject switched=new JSONObject().put("queueId",neId).put("entryId",neQueue.currentEntryId()).put("track",ne).put("effectiveTrack",original);
        check("netease".equals(extract(switched,store).optString("provider")),"heart retains original queue source after audio switches");
        JSONObject old=new JSONObject().put("track",song("kugou-concept","old").put("maxQuality","flac"));
        JSONObject recovered=extract(old,store);check(recovered.optBoolean("qualityNeedsRefresh")&&"old".equals(recovered.optString("id")),"unavailable queue flags legacy metadata for normal refresh");
        old.put("queueId",neId).put("entryId",neQueue.currentEntryId()).put("index",0);
        check("old".equals(extract(old,store).optString("id")),"stale snapshot never favorites a different current song");
        old.getJSONObject("track").put("url","https://example.invalid/private").put("token","secret").put("Cookie","private").put("source",new JSONObject().put("url","private"));
        JSONObject safe=extract(old,store);check(!safe.has("url")&&!safe.has("token")&&!safe.has("Cookie")&&!safe.has("source")&&!safe.has("queueEntryId"),"favorite contains metadata only");
        try{extract(new JSONObject(),store);throw new AssertionError("empty playback became a favorite");}catch(IllegalArgumentException expected){}
        System.out.println("FavoriteTrackTest: 8 scenarios passed");
    }
    private static JSONObject extract(JSONObject snapshot,QueueStore queues)throws Exception {
        Class<?> type;
        try{type=Class.forName("app.dualmusic.core.FavoriteTrack");}catch(ClassNotFoundException missing){throw new AssertionError("Player favorites must recover complete authoritative queue metadata",missing);}
        try{return (JSONObject)type.getMethod("fromSnapshot",JSONObject.class,QueueStore.class).invoke(null,snapshot,queues);}
        catch(InvocationTargetException wrapped){if(wrapped.getCause() instanceof Exception)throw(Exception)wrapped.getCause();throw new AssertionError(wrapped.getCause());}
    }
    private static JSONObject song(String provider,String id)throws Exception{return new JSONObject().put("provider",provider).put("id",id).put("title","Example").put("artist","Tester").put("durationMs",200000);}
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
