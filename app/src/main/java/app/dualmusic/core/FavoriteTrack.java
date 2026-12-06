package app.dualmusic.core;

import org.json.JSONArray;
import org.json.JSONObject;

/** Favorites retain the original recording's lookup evidence, rather than the UI's reduced snapshot. */
public final class FavoriteTrack {
    private FavoriteTrack(){}
    public static JSONObject fromSnapshot(JSONObject snapshot,QueueStore queues)throws Exception {
        JSONObject current=snapshot==null?null:snapshot.optJSONObject("track");
        if(current==null||current.optString("provider").isEmpty()||current.optString("id").isEmpty())
            throw new IllegalArgumentException("先选择一首歌曲再收藏");
        JSONObject selected=current;
        if(queues!=null&&!snapshot.optString("queueId").isEmpty()){
            try{
                JSONArray rows=queues.get(snapshot.optString("queueId"));String entry=snapshot.optString("entryId");
                for(int i=0;i<rows.length();i++){
                    JSONObject row=rows.optJSONObject(i);
                    if(row!=null&&identity(current).equals(identity(row))
                            &&(!entry.isEmpty()?entry.equals(row.optString("queueEntryId")):i==snapshot.optInt("index",-1))){selected=row;break;}
                }
            }catch(IllegalArgumentException expired){/* A stopped/expired queue still has safe identity metadata. */}
        }
        // Reuse the queue's explicit metadata whitelist; never persist transient audio URLs or sessions.
        JSONObject safe=new PlaybackQueue(new JSONArray().put(selected),0).current();safe.remove("queueEntryId");
        if("kugou-concept".equals(safe.optString("provider"))&&!"128".equals(safe.optString("maxQuality"))){
            boolean proof=false;for(String field:new String[]{"highHash","flacHash","320Hash","ogg320Hash"})
                if(safe.optString(field).matches("(?i)[a-f0-9]{32}"))proof=true;
            if(!proof)safe.put("qualityNeedsRefresh",true);
        }
        return safe;
    }
    private static String identity(JSONObject track){return track.optString("provider")+"\u0000"+track.optString("id");}
}
