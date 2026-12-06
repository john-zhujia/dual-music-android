package app.dualmusic.core;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

/** Ordered metadata occurrences. Stable entry IDs keep edits independent of source switching. */
public final class PlaybackQueue {
    private static final String[] TEXT_FIELDS={"provider","id","hash","title","artist","album","albumId","albumAudioId",
            "highHash","flacHash","320Hash","ogg320Hash","maxQuality","accountQuality","unavailableReason","version","versionName","versionType"};
    private static final String[] BOOLEAN_FIELDS={"qualityNeedsRefresh","available","unavailable"};
    private final List<JSONObject> entries=new ArrayList<JSONObject>();
    private int index=-1;
    private long revision=1;

    public PlaybackQueue(JSONArray tracks,int selectedIndex) {
        List<JSONObject> initial=prepare(tracks);
        if(initial.isEmpty()||initial.size()>QueueStore.MAX_TRACKS||selectedIndex<0||selectedIndex>=initial.size())
            throw new IllegalArgumentException("播放队列位置或数量无效。");
        entries.addAll(initial);index=selectedIndex;
    }
    public synchronized int size(){return entries.size();}
    public synchronized int index(){return index;}
    public synchronized long revision(){return revision;}
    public synchronized String currentEntryId(){return index<0?"":entries.get(index).optString("queueEntryId");}
    public synchronized JSONObject current(){return index<0?new JSONObject():copy(entries.get(index));}
    public synchronized JSONArray tracks(){JSONArray result=new JSONArray();for(JSONObject entry:entries)result.put(copy(entry));return result;}
    public synchronized int indexOf(String entryId){for(int i=0;i<entries.size();i++)if(entries.get(i).optString("queueEntryId").equals(entryId))return i;return -1;}

    public synchronized void select(String entryId,long expectedRevision) {
        requireRevision(expectedRevision);int selected=requireEntry(entryId);
        if(selected!=index){index=selected;revision++;}
    }
    /** Service navigation has already selected an index from the authoritative queue. */
    public synchronized void selectIndex(int selected) {
        if(selected<0||selected>=entries.size())throw new IllegalArgumentException("播放队列位置无效。");
        if(selected!=index){index=selected;revision++;}
    }
    public synchronized void add(JSONArray tracks,boolean playNext,long expectedRevision) {
        requireRevision(expectedRevision);
        if(tracks==null||tracks.length()==0)throw new IllegalArgumentException("请选择要加入的歌曲。");
        if((long)entries.size()+tracks.length()>QueueStore.MAX_TRACKS)throw new IllegalArgumentException("播放队列最多支持 20000 首歌曲。");
        List<JSONObject> added=prepare(tracks);
        int position=playNext&&index>=0?index+1:entries.size();
        entries.addAll(position,added);if(index<0)index=0;revision++;
    }
    /** Returns whether the active occurrence was removed; other edits never request a player restart. */
    public synchronized boolean remove(String entryId,long expectedRevision) {
        requireRevision(expectedRevision);int removed=requireEntry(entryId);boolean current=removed==index;
        entries.remove(removed);
        if(entries.isEmpty())index=-1;
        else if(removed<index)index--;
        else if(current)index=Math.min(index,entries.size()-1);
        revision++;return current;
    }
    public synchronized void move(String entryId,int target,long expectedRevision) {
        requireRevision(expectedRevision);int from=requireEntry(entryId);
        if(target<0||target>=entries.size())throw new IllegalArgumentException("队列移动位置无效。");
        if(from==target)return;
        String current=currentEntryId();JSONObject moved=entries.remove(from);entries.add(target,moved);
        index=indexOf(current);revision++;
    }
    public synchronized void clearUpcoming(long expectedRevision) {
        requireRevision(expectedRevision);if(index+1>=entries.size())return;
        entries.subList(index+1,entries.size()).clear();revision++;
    }
    private void requireRevision(long expected){if(expected!=revision)throw new IllegalArgumentException("播放队列已经变化，请刷新后重试。");}
    private int requireEntry(String entryId){int found=indexOf(entryId);if(found<0)throw new IllegalArgumentException("这首歌已不在当前播放队列中。");return found;}
    private static List<JSONObject> prepare(JSONArray tracks) {
        if(tracks==null||tracks.length()>QueueStore.MAX_TRACKS)throw new IllegalArgumentException("播放队列数量超出支持范围。");
        List<JSONObject> result=new ArrayList<JSONObject>(tracks.length());
        for(int i=0;i<tracks.length();i++) {
            JSONObject source=tracks.optJSONObject(i);if(source==null)throw new IllegalArgumentException("队列中的歌曲数据无效。");
            JSONObject item=new JSONObject();
            for(String key:TEXT_FIELDS){Object value=source.opt(key);if(value instanceof String)put(item,key,value);}
            for(String key:BOOLEAN_FIELDS){Object value=source.opt(key);if(value instanceof Boolean)put(item,key,value);}
            Object duration=source.opt("durationMs");if(duration instanceof Number)put(item,"durationMs",Math.max(0,((Number)duration).longValue()));
            String artwork=artwork(source.optString("artwork"));if(!artwork.isEmpty())put(item,"artwork",artwork);
            put(item,"queueEntryId",UUID.randomUUID().toString());result.add(item);
        }
        return result;
    }
    private static String artwork(String input) {
        try {
            URI uri=new URI(input);String scheme=uri.getScheme();int port=uri.getPort();
            if(uri.getHost()==null||uri.getUserInfo()!=null)return "";
            if("http".equalsIgnoreCase(scheme)){if(port!=-1&&port!=80)return "";port=-1;}
            else if(!"https".equalsIgnoreCase(scheme))return "";
            return new URI("https",null,uri.getHost(),port,uri.getPath(),null,null).toASCIIString();
        }catch(Exception invalid){return "";}
    }
    private static JSONObject copy(JSONObject value){try{return new JSONObject(value.toString());}catch(Exception invalid){throw new IllegalArgumentException("队列数据无效。",invalid);}}
    private static void put(JSONObject object,String key,Object value){try{object.put(key,value);}catch(Exception invalid){throw new IllegalArgumentException(invalid);}}
}
