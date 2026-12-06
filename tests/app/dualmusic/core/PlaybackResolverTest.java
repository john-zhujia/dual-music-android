package app.dualmusic.core;

import java.lang.reflect.*;
import java.util.*;
import org.json.*;

public final class PlaybackResolverTest {
    private static int passed;
    public static void main(String[] args)throws Exception{
        if(args.length>0&&"--cache-regression".equals(args[0])){cachedLowGradeDoesNotHideFreshHigherId();cachedDeniedIdDoesNotHideFreshPlayableId();return;}
        if(args.length>0&&"--cache-denied-regression".equals(args[0])){cachedDeniedIdDoesNotHideFreshPlayableId();return;}
        if(args.length>0&&"--alternatives-regression".equals(args[0])){alternativesKeepAllVerifiedSourcesInRankOrder();alternativesNeverIncludeBelowFloorSource();return;}
        higherConceptGradeWinsWithoutChangingQueueIdentity();
        higherNeteaseGradeWinsFromConceptOrigin();
        sameGradePrefersNetease();
        deniedOriginalUsesMatchingAlternate();
        firstInvalidCandidateDoesNotHideLaterPlayableCandidate();
        allFailuresKeepBothSourceReasons();
        explicitFloorIsNotRelaxed();
        highestUsesVerifiedActualGradeAndPreservesNotice();
        noMatchingAlternateKeepsOriginal();
        mismatchedRecordingNeverReachesPlayback();
        canceledRequestDoesNotReachAnotherProvider();
        originalDurationCanBeCompletedForAlternateLookup();
        cloudRecordingDurationCorrection();
        cloudFilenameUsesHigherGradeOfSameRecording();
        personalFileCompetesWithStreamingSources();
        invalidExplicitQualityStopsBeforeRequests();
        cachedLowGradeDoesNotHideFreshHigherId();
        cachedDeniedIdDoesNotHideFreshPlayableId();
        alternativesKeepAllVerifiedSourcesInRankOrder();
        alternativesNeverIncludeBelowFloorSource();
        availableOriginalHasEmptyAlternativesWhenOthersFail();
        System.out.println("PlaybackResolverTest: "+passed+" scenarios passed");
    }
    private static void higherConceptGradeWinsWithoutChangingQueueIdentity()throws Exception{
        Fixture f=new Fixture("netease");f.net.reply("origin",audio("lossless"));f.kg.reply("alt",audio("high"));
        JSONObject origin=f.origin();String before=origin.toString();JSONObject chosen=f.resolve(origin,"highest");
        check("kugou-concept".equals(effective(chosen).optString("provider")),"higher verified concept source wins");
        check("kugou-concept".equals(source(chosen).optString("provider")),"actual source tagged");
        check(!source(chosen).optString("switchReason").isEmpty(),"switch has a visible reason");
        check(before.equals(origin.toString()),"original queue identity and metadata untouched");
        check(f.net.requests.equals(Collections.singletonList("highest"))&&f.kg.requests.equals(Collections.singletonList("highest")),"both use normal highest request");passed++;
    }
    private static void higherNeteaseGradeWinsFromConceptOrigin()throws Exception{
        Fixture f=new Fixture("kugou-concept");f.kg.reply("origin",audio("320"));f.net.reply("alt",audio("hires"));
        check("netease".equals(effective(f.resolve(f.origin(),"highest")).optString("provider")),"higher netease source wins");passed++;
    }
    private static void sameGradePrefersNetease()throws Exception{
        Fixture f=new Fixture("kugou-concept");f.kg.reply("origin",audio("flac"));f.net.reply("alt",audio("lossless"));
        check("netease".equals(effective(f.resolve(f.origin(),"highest")).optString("provider")),"same grade prefers netease");passed++;
    }
    private static void deniedOriginalUsesMatchingAlternate()throws Exception{
        Fixture f=new Fixture("netease");f.net.reject("origin","网易云当前账号无法播放此曲（404）");f.kg.reply("alt",audio("high"));
        JSONObject result=f.resolve(f.origin(),"highest");check("kugou-concept".equals(source(result).optString("provider")),"normal authorized alternative plays");
        check(source(result).optString("switchReason").contains("不可用"),"unavailable origin explains switch");passed++;
    }
    private static void firstInvalidCandidateDoesNotHideLaterPlayableCandidate()throws Exception{
        Fixture f=new Fixture("netease");f.net.reject("origin","无版权");f.kg.results=new JSONArray().put(song("kugou-concept","trial")).put(song("kugou-concept","badformat")).put(song("kugou-concept","full"));
        f.kg.reply("trial",audio("high").put("trial",true));f.kg.reply("badformat",audio("high").put("format","kgm"));f.kg.reply("full",audio("flac"));
        check("full".equals(effective(f.resolve(f.origin(),"highest")).optString("id")),"try up to three matched candidates until valid full song");passed++;
    }
    private static void allFailuresKeepBothSourceReasons()throws Exception{
        Fixture f=new Fixture("netease");f.net.reject("origin","版权 unavailable https://secret.example/song?token=fixture");f.kg.reject("alt","账号不允许 token=fixture-secret");
        try{f.resolve(f.origin(),"highest");throw new AssertionError("denied sources accepted");}catch(Exception expected){String error=expected.getMessage();check(error.contains("网易云")&&error.contains("酷狗概念版")&&error.contains("版权")&&error.contains("账号"),"both provider reasons survive");check(!error.contains("secret.example")&&!error.contains("fixture-secret"),"sensitive addresses and credentials redacted");}passed++;
    }
    private static void explicitFloorIsNotRelaxed()throws Exception{
        Fixture f=new Fixture("netease");f.net.reply("origin",audio("lossless"));f.kg.reply("alt",audio("320"));
        try{f.resolve(f.origin(),"hires");throw new AssertionError("hires floor relaxed");}catch(Exception expected){check(expected.getMessage().contains("低于"),"fixed floor rejects lower normal sources");}passed++;
    }
    private static void highestUsesVerifiedActualGradeAndPreservesNotice()throws Exception{
        Fixture f=new Fixture("netease");f.net.reply("origin",audio("lossless").put("catalogRequestedQuality","hires").put("qualityNotice","平台实际提供无损"));f.kg.reply("alt",audio("128"));
        JSONObject chosen=f.resolve(f.origin(),"highest");check("netease".equals(effective(chosen).optString("provider")),"actual highest available chosen");
        check("平台实际提供无损".equals(source(chosen).optString("qualityNotice")),"provider notice retained");passed++;
    }
    private static void noMatchingAlternateKeepsOriginal()throws Exception{
        Fixture f=new Fixture("netease");f.net.reply("origin",audio("lossless"));f.kg.results=new JSONArray();
        check("origin".equals(effective(f.resolve(f.origin(),"highest")).optString("id")),"available original remains when other source has no match");passed++;
    }
    private static void mismatchedRecordingNeverReachesPlayback()throws Exception{
        Fixture f=new Fixture("netease");f.net.reply("origin",audio("lossless"));f.kg.results=new JSONArray().put(song("kugou-concept","live").put("title","东风破 Live"));
        f.resolve(f.origin(),"highest");check(f.kg.resolves==0,"wrong recording never resolved");passed++;
    }
    private static void canceledRequestDoesNotReachAnotherProvider()throws Exception{
        Fixture f=new Fixture("netease");f.net.interruptResolve=true;
        try{try{f.resolve(f.origin(),"highest");throw new AssertionError("cancel ignored");}catch(InterruptedException expected){check(f.kg.searches==0&&f.kg.resolves==0,"cancellation stops before other source");}}finally{Thread.interrupted();}passed++;
    }
    private static void originalDurationCanBeCompletedForAlternateLookup()throws Exception{
        Fixture f=new Fixture("netease");f.net.reply("origin",audio("lossless"));f.kg.reply("alt",audio("high"));JSONObject origin=f.origin().put("durationMs",0);
        check("kugou-concept".equals(effective(f.resolve(origin,"highest")).optString("provider")),"verified original source duration enables strict alternate lookup");
        check(origin.getLong("durationMs")==0,"original metadata not mutated");passed++;
    }
    private static void cloudRecordingDurationCorrection()throws Exception{
        Fixture f=new Fixture("kugou-concept");
        JSONObject origin=f.origin().put("albumAudioId","987").put("durationMs",85551);
        f.kg.reply("origin",audio("").put("durationMs",93000));
        f.kg.results=new JSONArray().put(song(f.kg.id(),"wrong").put("albumAudioId","123").put("durationMs",93000))
                .put(song(f.kg.id(),"right").put("albumAudioId","987").put("durationMs",93000));
        f.kg.reply("right",audio("128").put("durationMs",93000));
        check("right".equals(effective(f.resolve(origin,"highest")).getString("id")),"repair only same Concept recording");
        check(origin.getLong("durationMs")==85551,"saved cloud track preserved");passed++;
    }
    private static void cloudFilenameUsesHigherGradeOfSameRecording()throws Exception{
        Fixture f=new Fixture("kugou-concept");JSONObject origin=f.origin();
        origin.put("title",origin.getString("artist")+" - "+origin.getString("title")+".mp3");
        f.kg.reply("origin",audio("128"));f.net.reply("alt",audio("hires"));
        check("netease".equals(effective(f.resolve(origin,"highest")).getString("provider")),"verified higher grade found from packaged cloud title");
        origin.put("albumAudioId","963");f.net.results=new JSONArray();
        f.kg.results=new JSONArray().put(song("kugou-concept","different").put("albumAudioId","964"))
                .put(song("kugou-concept","fresh").put("albumAudioId","963"));
        f.kg.reply("fresh",audio("high"));f.kg.reply("different",audio("high"));
        check("fresh".equals(effective(f.resolve(origin,"highest")).getString("id")),"catalog-grade result must match the selected cloud recording ID");
        passed++;
    }
    private static void personalFileCompetesWithStreamingSources()throws Exception{
        Fixture f=new Fixture("kugou-concept");
        f.kg.reply("origin",audio("128"));f.kg.personal=audio("320");f.net.results=new JSONArray();
        JSONObject choice=f.resolve(f.origin(),"highest");
        check("320".equals(choice.getJSONObject("source").getString("quality")),"personal original can improve standard streaming");
        check(choice.getJSONArray("alternatives").length()==1,"original stream retained as fallback");
        passed++;
    }
    private static void invalidExplicitQualityStopsBeforeRequests()throws Exception{
        Fixture f=new Fixture("netease");try{f.resolve(f.origin(),"unknown");throw new AssertionError("unknown minimum accepted");}catch(IllegalArgumentException expected){check(f.net.resolves==0&&f.kg.searches==0,"bad floor rejected before network");}passed++;
    }
    private static void cachedLowGradeDoesNotHideFreshHigherId()throws Exception{
        Fixture f=new Fixture("netease");f.net.reply("origin",audio("lossless"));f.saveAlternative(song("kugou-concept","cached"));f.kg.reply("cached",audio("128"));
        f.kg.results=new JSONArray().put(song("kugou-concept","fresh"));f.kg.reply("fresh",audio("high"));
        check("fresh".equals(effective(f.resolve(f.origin(),"highest")).optString("id")),"cached 128 source cannot hide fresh high id");passed++;
    }
    private static void cachedDeniedIdDoesNotHideFreshPlayableId()throws Exception{
        Fixture f=new Fixture("netease");f.net.reject("origin","原源无版权");f.saveAlternative(song("kugou-concept","cached"));f.kg.reject("cached","旧ID返回404");
        f.kg.results=new JSONArray().put(song("kugou-concept","fresh"));f.kg.reply("fresh",audio("flac"));
        check("fresh".equals(effective(f.resolve(f.origin(),"highest")).optString("id")),"cached 404 source cannot hide fresh playable id");passed++;
    }
    private static void alternativesKeepAllVerifiedSourcesInRankOrder()throws Exception{
        Fixture f=new Fixture("netease");f.net.reply("origin",audio("lossless"));f.kg.results=new JSONArray().put(song("kugou-concept","high")).put(song("kugou-concept","flac")).put(song("kugou-concept","320"));
        f.kg.reply("high",audio("high"));f.kg.reply("flac",audio("flac"));f.kg.reply("320",audio("320"));JSONObject result=f.resolve(f.origin(),"highest");
        JSONArray remaining=result.optJSONArray("alternatives");check(remaining!=null&&remaining.length()==3,"all other verified sources retained as bounded alternatives");
        check("high".equals(effective(result).optString("id")),"best field remains highest");String[] order={"origin","flac","320"};
        for(int i=0;i<order.length;i++){JSONObject item=remaining.getJSONObject(i);check(order[i].equals(effective(item).optString("id")),"alternatives sorted by actual grade with netease tie priority");check(!source(item).optString("provider").isEmpty(),"every alternative has actual provider");}passed++;
    }
    private static void alternativesNeverIncludeBelowFloorSource()throws Exception{
        Fixture f=new Fixture("netease");f.net.reply("origin",audio("hires"));f.kg.results=new JSONArray().put(song("kugou-concept","high")).put(song("kugou-concept","flac")).put(song("kugou-concept","320"));
        f.kg.reply("high",audio("high"));f.kg.reply("flac",audio("flac"));f.kg.reply("320",audio("320"));JSONObject result=f.resolve(f.origin(),"lossless");
        JSONArray remaining=result.optJSONArray("alternatives");check(remaining!=null&&remaining.length()==2,"below-floor source excluded from prepared alternatives");
        for(int i=0;i<remaining.length();i++){JSONObject item=remaining.getJSONObject(i);check(PlaybackPolicy.qualityRank(source(item).optString("quality"))>=4,"every alternative meets fixed minimum");check(!"origin".equals(effective(item).optString("id")),"best is not duplicated in alternatives");}passed++;
    }
    private static void availableOriginalHasEmptyAlternativesWhenOthersFail()throws Exception{
        Fixture f=new Fixture("netease");f.net.reply("origin",audio("lossless"));f.kg.reject("alt","账号不可用");JSONObject result=f.resolve(f.origin(),"highest");
        check(result.optJSONArray("alternatives")!=null&&result.getJSONArray("alternatives").length()==0,"empty verified alternative list is explicit");passed++;
    }
    static JSONObject source(JSONObject result){JSONObject value=result.optJSONObject("source");check(value!=null,"source exists");return value;}
    static JSONObject effective(JSONObject result){JSONObject value=result.optJSONObject("effectiveTrack");check(value!=null,"effective track exists");return value;}
    static JSONObject song(String provider,String id)throws Exception{return TrackCandidatesTest.song(provider,id,304500);}
    static JSONObject audio(String quality)throws Exception{return new JSONObject().put("url","https://audio.example.com/full").put("quality",quality).put("requestedQuality",quality).put("format",PlaybackPolicy.qualityRank(quality)>=4?"flac":"mp3").put("durationMs",304500).put("trial",false);}
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    static final class Provider extends TrackCandidatesTest.Provider{
        JSONObject personal;
        public JSONObject personalFile(JSONObject track,int rank) throws Exception{return personal;}
        final Map<String,Object> replies=new HashMap<>();final List<String> requests=new ArrayList<>();boolean interruptResolve;
        Provider(String id){super(id);}void reply(String id,JSONObject audio){replies.put(id,audio);}void reject(String id,String reason){replies.put(id,new Exception(reason));}
        @Override public JSONObject resolve(JSONObject track,String quality)throws Exception{resolves++;requests.add(quality);if(interruptResolve){Thread.currentThread().interrupt();throw new InterruptedException("fixture canceled");}Object reply=replies.get(track.optString("id"));if(reply instanceof Exception)throw (Exception)reply;if(reply==null)throw new Exception("no fixture media");return new JSONObject(reply.toString());}
    }
    static final class Fixture{
        final Provider net=new Provider("netease"),kg=new Provider("kugou-concept");final Map<String,MusicProvider> providers=new LinkedHashMap<>();final String originalProvider;LikedLibraryCache cache;
        Fixture(String original)throws Exception{originalProvider=original;providers.put(net.id(),net);providers.put(kg.id(),kg);net.results.put(song(net.id(),"alt"));kg.results.put(song(kg.id(),"alt"));}
        JSONObject origin()throws Exception{return song(originalProvider,"origin").put("durationMs",308043);}
        void saveAlternative(JSONObject track)throws Exception{TrackCandidatesTest.Store store=new TrackCandidatesTest.Store();store.put("kugou-concept","token","own-token");store.put("kugou-concept","userid","42");cache=new LikedLibraryCache(store);check(cache.save("kugou-concept",cache.accountKey("kugou-concept"),new JSONArray().put(track),1),"complete account cache saved");}
        JSONObject resolve(JSONObject original,String quality)throws Exception{
            try{Class<?> candidates=Class.forName("app.dualmusic.core.TrackCandidates"),resolver=Class.forName("app.dualmusic.core.PlaybackResolver");Object lookup=candidates.getConstructor(Map.class,LikedLibraryCache.class).newInstance(providers,cache);Object instance=resolver.getConstructor(Map.class,candidates).newInstance(providers,lookup);return (JSONObject)resolver.getMethod("resolve",JSONObject.class,String.class).invoke(instance,original,quality);}
            catch(ClassNotFoundException missing){throw new AssertionError("PlaybackResolver implementation is missing",missing);}catch(InvocationTargetException failed){Throwable cause=failed.getCause();if(cause instanceof Exception)throw (Exception)cause;throw (Error)cause;}
        }
    }
}
