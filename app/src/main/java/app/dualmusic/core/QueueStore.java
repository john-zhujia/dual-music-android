package app.dualmusic.core;
import org.json.JSONArray;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
public final class QueueStore {
    public static final int MAX_TRACKS=20000;
    private final Map<String,JSONArray> queues=new LinkedHashMap<String,JSONArray>(4,0.75f,true);
    private String activeId="";
    private PlaybackQueue active;
    public synchronized String put(JSONArray tracks) {
        if(tracks==null||tracks.length()==0||tracks.length()>MAX_TRACKS)throw new IllegalArgumentException("队列必须包含 1 至 20000 首歌曲");
        String key=UUID.randomUUID().toString();queues.put(key,copy(tracks));
        trim();
        return key;
    }
    public synchronized JSONArray get(String key) {
        if(active!=null&&activeId.equals(key))return active.tracks();
        JSONArray queue=queues.get(key);if(queue==null)throw new IllegalArgumentException("播放队列已失效，请重新选择歌曲");
        return copy(queue);
    }
    /** Pins the service's current queue even while new add/search snapshots churn through the LRU. */
    public synchronized PlaybackQueue activate(String key,int selectedIndex) {
        if(active!=null&&activeId.equals(key)){active.selectIndex(selectedIndex);return active;}
        JSONArray tracks=get(key);
        PlaybackQueue selected=new PlaybackQueue(tracks,selectedIndex);
        // The old active queue stays as its last edited metadata snapshot until normal LRU eviction.
        if(active!=null)queues.put(activeId,active.tracks());
        active=selected;activeId=key;queues.put(key,new JSONArray());trim();return active;
    }
    public synchronized PlaybackQueue active(){return active;}
    public synchronized String activeId(){return activeId;}
    private void trim(){
        while(queues.size()>3){String oldest=null;for(String key:queues.keySet())if(!key.equals(activeId)){oldest=key;break;}if(oldest==null)break;queues.remove(oldest);}
    }
    private static JSONArray copy(JSONArray tracks){try{return new JSONArray(tracks.toString());}catch(Exception invalid){throw new IllegalArgumentException("队列数据无效",invalid);}}
}
