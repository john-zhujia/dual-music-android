package app.dualmusic.core;
import org.json.JSONArray;
import org.json.JSONObject;
public final class QueueStoreTest {
    public static void main(String[] args) throws Exception {
        QueueStore store=new QueueStore();JSONArray tracks=new JSONArray();
        for(int i=0;i<1500;i++)tracks.put(new JSONObject().put("id",String.valueOf(i)).put("provider","netease"));
        String key=store.put(tracks);check(key!=null&&!key.isEmpty(),"large queue gets an opaque token");
        check(store.get(key).length()==1500,"all 1500 songs retained beyond old 500 limit");
        tracks.getJSONObject(0).put("id","mutated");check(store.get(key).getJSONObject(0).getString("id").equals("0"),"caller mutation cannot change stored selection");
        JSONArray copy=store.get(key);copy.getJSONObject(1499).put("id","changed");check(store.get(key).getJSONObject(1499).getString("id").equals("1499"),"service mutation cannot change replay snapshot");
        String second=store.put(new JSONArray().put(new JSONObject().put("id","b")));
        store.put(new JSONArray().put(new JSONObject().put("id","c")));
        store.get(key);store.put(new JSONArray().put(new JSONObject().put("id","d")));
        reject(()->store.get(second),"LRU removes oldest unused queue");
        reject(()->store.get("not-a-token"),"unknown queue cannot be played");
        reject(()->store.put(new JSONArray()),"empty queue rejected");
        QueueStore pinned=new QueueStore();String activeId=pinned.put(new JSONArray().put(new JSONObject().put("provider","netease").put("id","active")));
        PlaybackQueue active=pinned.activate(activeId,0);String stableEntry=active.currentEntryId();
        for(int i=0;i<8;i++)pinned.put(new JSONArray().put(new JSONObject().put("id","other"+i)));
        check(pinned.get(activeId).length()==1&&pinned.activeId().equals(activeId),"active queue cannot be evicted by pending additions");
        active.add(new JSONArray().put(new JSONObject().put("provider","kugou-concept").put("id","added")),false,active.revision());
        check(pinned.get(activeId).length()==2,"authoritative reads include live edits");
        check(pinned.activate(activeId,0)==active&&active.currentEntryId().equals(stableEntry),"replay keeps edited queue and occurrence identity");
        active.remove(active.currentEntryId(),active.revision());active.remove(active.currentEntryId(),active.revision());
        check(pinned.get(activeId).length()==0&&pinned.active()==active,"empty active queue remains authoritative");
        String replacement=pinned.put(new JSONArray().put(new JSONObject().put("id","replacement")));
        pinned.activate(replacement,0);check(pinned.activeId().equals(replacement),"explicit selection replaces active queue");
        System.out.println("QueueStoreTest: 12 scenarios passed");
    }
    interface Action{void run();}
    private static void reject(Action action,String label){try{action.run();}catch(IllegalArgumentException expected){return;}throw new AssertionError(label);}
    private static void check(boolean condition,String label){if(!condition)throw new AssertionError(label);}
}
