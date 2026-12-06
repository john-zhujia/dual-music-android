package app.dualmusic.core;

import org.json.JSONArray;
import org.json.JSONObject;

public final class PlaybackQueueTest {
    public static void main(String[] args) throws Exception {
        PlaybackQueue queue=new PlaybackQueue(tracks("a","b","c"),1);
        String current=queue.currentEntryId();
        check(queue.index()==1&&queue.revision()==1,"initial selection and revision");
        queue.add(tracks("d"),false,queue.revision());
        check(queue.currentEntryId().equals(current)&&queue.index()==1&&id(queue,3).equals("d"),"append preserves current");
        queue.add(tracks("next1","next2"),true,queue.revision());
        check(id(queue,2).equals("next1")&&id(queue,3).equals("next2")&&queue.currentEntryId().equals(current),"play next inserts in input order");
        String before=entry(queue,0);queue.remove(before,queue.revision());
        check(queue.index()==0&&queue.currentEntryId().equals(current),"removing earlier song preserves current identity");
        queue.move(current,3,queue.revision());
        check(queue.index()==3&&queue.currentEntryId().equals(current),"moving current preserves identity");
        String following=entry(queue,4);check(queue.remove(current,queue.revision()),"current removal reported");
        check(queue.currentEntryId().equals(following),"current removal selects following song");
        queue.select(entry(queue,queue.size()-1),queue.revision());
        queue.remove(queue.currentEntryId(),queue.revision());
        check(queue.index()==queue.size()-1,"removing last current selects preceding song");
        long revision=queue.revision();String first=entry(queue,0);
        reject(()->queue.remove(first,revision-1),"stale revision rejected");
        check(queue.revision()==revision&&entry(queue,0).equals(first),"stale revision is transactional");
        reject(()->queue.remove("missing-entry",revision),"unknown entry rejected");
        reject(()->queue.move(first,-1,revision),"invalid move rejected");
        JSONArray copy=queue.tracks();copy.getJSONObject(0).put("id","corrupt");
        check(!id(queue,0).equals("corrupt"),"reader cannot mutate queue");
        JSONArray unsafe=tracks("safe");unsafe.getJSONObject(0).put("token","secret").put("url","https://audio/?token=secret")
                .put("cookie","secret").put("raw",new JSONObject().put("authorization","secret"))
                .put("artwork","https://cover.example/image?token=secret#token").put("highHash","abcd").put("qualityNeedsRefresh",true);
        PlaybackQueue safe=new PlaybackQueue(unsafe,0);JSONObject stored=safe.tracks().getJSONObject(0);
        check(!stored.has("token")&&!stored.has("url")&&!stored.has("cookie")&&!stored.has("raw"),"media and credentials excluded");
        check(stored.optString("artwork").equals("https://cover.example/image"),"public artwork strips query and fragment");
        check(stored.optString("highHash").equals("abcd")&&stored.optBoolean("qualityNeedsRefresh"),"resolution metadata retained");
        unsafe.getJSONObject(0).put("id","caller changed");check(id(safe,0).equals("safe"),"input is copied");
        safe.add(tracks("safe"),false,safe.revision());
        check(safe.size()==2&&!entry(safe,0).equals(entry(safe,1)),"duplicate occurrences have distinct stable IDs");
        safe.remove(entry(safe,0),safe.revision());safe.remove(entry(safe,0),safe.revision());
        check(safe.size()==0&&safe.index()==-1&&safe.currentEntryId().isEmpty(),"last removal leaves empty queue");
        safe.add(tracks("restored"),false,safe.revision());check(safe.index()==0&&id(safe,0).equals("restored"),"adding to empty queue selects first");
        JSONArray many=new JSONArray();for(int i=0;i<QueueStore.MAX_TRACKS;i++)many.put(track(String.valueOf(i)));
        PlaybackQueue large=new PlaybackQueue(many,999);long beforeLimit=large.revision();
        reject(()->large.add(tracks("overflow"),false,beforeLimit),"queue limit checked before mutation");
        check(large.size()==QueueStore.MAX_TRACKS&&large.index()==999&&large.revision()==beforeLimit,"limit rejection preserves selection and revision");
        long stable=safe.revision();safe.select(safe.currentEntryId(),stable);safe.move(safe.currentEntryId(),0,stable);
        check(safe.revision()==stable,"no-op selection/move keep revision");
        System.out.println("PlaybackQueueTest: 23 scenarios passed");
    }
    private static JSONObject track(String id)throws Exception{return new JSONObject().put("provider","netease").put("id",id).put("title",id);}
    private static JSONArray tracks(String...ids)throws Exception{JSONArray result=new JSONArray();for(String id:ids)result.put(track(id));return result;}
    private static String entry(PlaybackQueue q,int i){return q.tracks().optJSONObject(i).optString("queueEntryId");}
    private static String id(PlaybackQueue q,int i){return q.tracks().optJSONObject(i).optString("id");}
    interface Action{void run()throws Exception;}
    private static void reject(Action action,String label)throws Exception{try{action.run();}catch(IllegalArgumentException expected){return;}throw new AssertionError(label);}
    private static void check(boolean condition,String label){if(!condition)throw new AssertionError(label);}
}
