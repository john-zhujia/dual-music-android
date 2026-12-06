package app.dualmusic.core;

import java.lang.reflect.*;
import java.util.*;
import org.json.*;

public final class TrackCandidatesTest {
    private static int passed;
    public static void main(String[] args) throws Exception {
        lyricLookupUsesCleanCloudFilenameWithoutRelaxingAudio();
        currentCompleteCacheStillChecksFreshIds();
        noCacheMatchSearchesNormally();
        boundedDistinctCandidatesRejectOtherRecordings();
        unknownDurationDoesNotSearch();
        accountChangeCannotReadFormerCache();
        canceledLookupDoesNotSearch();
        searchReturningAfterCancellationIsDiscarded();
        freshNewIdsHaveRoomBesideCachedCandidates();
        freshMetadataReplacesSameCachedId();
        failedSearchStillUsesValidCache();
        System.out.println("TrackCandidatesTest: " + passed + " scenarios passed");
    }
    @SuppressWarnings("unchecked")
    private static void lyricLookupUsesCleanCloudFilenameWithoutRelaxingAudio() throws Exception {
        Fixture f=new Fixture();JSONObject clean=song("kugou-concept","duet",270000).put("title","等你下课 (with 杨瑞代)").put("artist","周杰伦 / 杨瑞代");
        f.save(clean);f.provider.results.put(clean);
        JSONObject origin=song("netease","origin",270153).put("title","周杰伦 - 等你下课 (with 杨瑞代).mp3").put("artist","周杰伦");
        TrackCandidates lookup=new TrackCandidates(f.providers,f.cache);
        List<JSONObject> found;
        try { found=(List<JSONObject>)TrackCandidates.class.getMethod("findLyrics",String.class,JSONObject.class).invoke(lookup,f.provider.id(),origin); }
        catch(NoSuchMethodException missing){throw new AssertionError("Lyrics require a separate canonical candidate lookup",missing);}
        check(found.size()==1&&"duet".equals(found.get(0).optString("id")),"lyric lookup merges clean cached and search duet ids");
        check("等你下课 周杰伦 / 杨瑞代".equals(f.provider.query),"lyric search uses title and all explicitly credited performers without filename packaging");
        check(lookup.find(f.provider.id(),origin).isEmpty(),"audio lookup remains strict about original title and credits");passed++;
    }
    private static void currentCompleteCacheStillChecksFreshIds() throws Exception {
        Fixture f=new Fixture();JSONObject local=song("kugou-concept","local",304500);
        f.save(local);List<JSONObject> found=f.find(origin());
        check(found.size()==1&&"local".equals(found.get(0).optString("id")),"matching current complete cache wins");
        check(f.provider.searches==1,"cache match still performs bounded normal search for current ids");found.get(0).put("title","changed");
        check("东风破".equals(f.find(origin()).get(0).optString("title")),"returned metadata does not mutate cache");passed++;
    }
    private static void noCacheMatchSearchesNormally() throws Exception {
        Fixture f=new Fixture();f.save(song("kugou-concept","wrong",304500).put("title","其他歌曲"));
        f.provider.results.put(song("kugou-concept","right",304500));
        check(f.find(origin()).size()==1,"search used after unmatched local metadata");
        check(f.provider.searches==1&&f.provider.query.contains("东风破")&&f.provider.query.contains("周杰伦"),"normal title and artist search");passed++;
    }
    private static void boundedDistinctCandidatesRejectOtherRecordings() throws Exception {
        Fixture f=new Fixture();f.provider.results.put(song("kugou-concept","live",304500).put("version","Live"));
        f.provider.results.put(song("kugou-concept","cover",304500).put("artist","翻唱者"));
        f.provider.results.put(song("netease","foreign",304500));
        for(int i=0;i<5;i++)f.provider.results.put(song("kugou-concept","same"+i,304500));
        f.provider.results.put(song("kugou-concept","same0",304500));
        List<JSONObject> found=f.find(origin());check(found.size()==3,"at most three matching distinct recordings");
        for(JSONObject track:found)check(track.optString("id").startsWith("same"),"wrong versions credits or provider excluded");passed++;
    }
    private static void unknownDurationDoesNotSearch() throws Exception {
        Fixture f=new Fixture();check(f.find(origin().put("durationMs",0)).isEmpty(),"unknown duration cannot auto match");
        check(f.provider.searches==0,"unknown duration avoids unmatchable network search");passed++;
    }
    private static void accountChangeCannotReadFormerCache() throws Exception {
        Fixture f=new Fixture();f.save(song("kugou-concept","former",304500));f.store.put("kugou-concept","token","new-account");
        check(f.find(origin()).isEmpty()&&f.provider.searches==1,"old owner cache is excluded and normal search remains scoped to provider");passed++;
    }
    private static void canceledLookupDoesNotSearch() throws Exception {
        Fixture f=new Fixture();Thread.currentThread().interrupt();
        try{try{f.find(origin());throw new AssertionError("canceled lookup accepted");}catch(InterruptedException expected){check(f.provider.searches==0,"canceled lookup has no network");}}
        finally{Thread.interrupted();}passed++;
    }
    private static void searchReturningAfterCancellationIsDiscarded() throws Exception {
        Fixture f=new Fixture();f.provider.results.put(song("kugou-concept","right",304500));f.provider.interruptSearch=true;
        try{try{f.find(origin());throw new AssertionError("late canceled result accepted");}catch(InterruptedException expected){check(f.provider.searches==1,"only original search ran");}}
        finally{Thread.interrupted();}passed++;
    }
    private static void freshNewIdsHaveRoomBesideCachedCandidates() throws Exception {
        Fixture f=new Fixture();f.save(new JSONArray().put(song("kugou-concept","cachedA",304500)).put(song("kugou-concept","cachedB",304500)).put(song("kugou-concept","cachedC",304500)));
        f.provider.results.put(song("kugou-concept","cachedA",304500)).put(song("kugou-concept","cachedB",304500)).put(song("kugou-concept","cachedC",304500)).put(song("kugou-concept","freshA",304500)).put(song("kugou-concept","freshB",304500));
        List<JSONObject> found=f.find(origin());check(found.size()==3,"combined lookup remains bounded to three");
        check("cachedA".equals(found.get(0).optString("id"))&&"freshA".equals(found.get(1).optString("id"))&&"freshB".equals(found.get(2).optString("id")),"one cached id keeps room for two fresh ids");passed++;
    }
    private static void freshMetadataReplacesSameCachedId() throws Exception {
        Fixture f=new Fixture();f.save(song("kugou-concept","same",304500).put("maxQuality","128"));
        f.provider.results.put(song("kugou-concept","same",304500).put("maxQuality","high"));
        List<JSONObject> found=f.find(origin());check(found.size()==1&&"high".equals(found.get(0).optString("maxQuality")),"fresh metadata replaces stale grade for the retained cached id");passed++;
    }
    private static void failedSearchStillUsesValidCache() throws Exception {
        Fixture f=new Fixture();f.save(song("kugou-concept","cached",304500));f.provider.failSearch=true;
        List<JSONObject> found=f.find(origin());check(found.size()==1&&"cached".equals(found.get(0).optString("id")),"normal search failure does not hide valid complete cache");passed++;
    }
    @SuppressWarnings("unchecked") static List<JSONObject> find(Map<String,MusicProvider> providers,LikedLibraryCache cache,String id,JSONObject origin)throws Exception{
        try{Class<?> type=Class.forName("app.dualmusic.core.TrackCandidates");Object lookup=type.getConstructor(Map.class,LikedLibraryCache.class).newInstance(providers,cache);
            return (List<JSONObject>)type.getMethod("find",String.class,JSONObject.class).invoke(lookup,id,origin);
        }catch(ClassNotFoundException missing){throw new AssertionError("TrackCandidates implementation is missing",missing);}
        catch(InvocationTargetException failed){Throwable cause=failed.getCause();if(cause instanceof Exception)throw (Exception)cause;throw (Error)cause;}
    }
    static JSONObject origin()throws Exception{return song("netease","origin",308043);}
    static JSONObject song(String provider,String id,long duration)throws Exception{return new JSONObject().put("provider",provider).put("id",id).put("title","东风破").put("artist","周杰伦").put("durationMs",duration);}
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    static final class Store implements SessionStore{
        final Map<String,String> data=new HashMap<>();public String get(String p,String k){return data.get(p+":"+k);}public void put(String p,String k,String v){data.put(p+":"+k,v);}public void clear(String p){data.keySet().removeIf(k->k.startsWith(p+":"));}
    }
    static class Provider implements MusicProvider{
        final String provider;JSONArray results=new JSONArray();int searches,resolves;String query;boolean interruptSearch,failSearch;
        Provider(String id){provider=id;}public String id(){return provider;}public String label(){return provider.equals("netease")?"网易云":"酷狗概念版";}
        public JSONArray search(String query){this.query=query;searches++;if(interruptSearch)Thread.currentThread().interrupt();if(failSearch)throw new IllegalStateException("fixture search unavailable");return results;}
        public JSONObject resolve(JSONObject track,String quality)throws Exception{resolves++;throw new UnsupportedOperationException();}
        public JSONObject createQr(){return new JSONObject();}public JSONObject pollQr(String key){return new JSONObject();}public JSONObject account(){return new JSONObject();}public void logout(){}
    }
    static final class Fixture{
        final Store store=new Store();final LikedLibraryCache cache=new LikedLibraryCache(store);final Provider provider=new Provider("kugou-concept");final Map<String,MusicProvider> providers=new LinkedHashMap<>();
        Fixture(){store.put("kugou-concept","token","own-token");store.put("kugou-concept","userid","42");providers.put(provider.id(),provider);}
        void save(JSONObject track)throws Exception{check(cache.save(provider.id(),cache.accountKey(provider.id()),new JSONArray().put(track),1),"fixture cache saved");}
        void save(JSONArray tracks)throws Exception{check(cache.save(provider.id(),cache.accountKey(provider.id()),tracks,tracks.length()),"fixture cache saved");}
        List<JSONObject> find(JSONObject track)throws Exception{return TrackCandidatesTest.find(providers,cache,provider.id(),track);}
    }
}
