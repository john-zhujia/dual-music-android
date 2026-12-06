package app.dualmusic.core;

import java.lang.reflect.InvocationTargetException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

public final class LyricsResolverTest {
    public static void main(String[] args) throws Exception {
        actualCloudFilenameFindsNeteaseDuetLyrics();
        effectiveSourceWinsWithoutAudioAuthorization();
        originalLyricsWorkWhenOriginalAudioIsUnavailable();
        synchronizedOtherSourceBeatsPlainPrimary();
        searchFindsStrictSameRecordingLyrics();
        differentRecordingIsNeverUsed();
        actualDurationRepairsUnknownEffectiveDuration();
        missingDurationDoesNotGuessAcrossProviders();
        originalAndResponsesAreNotMutated();
        unavailableAndFailedResultsCanBeRetried();
        cancellationStopsBeforeMoreSources();
        System.out.println("LyricsResolverTest: 11 independent lyric scenarios passed");
    }
    static void actualCloudFilenameFindsNeteaseDuetLyrics() throws Exception {
        Fixture f=new Fixture();f.ne.answer=timed("Verified fallback lyric");
        JSONObject clean=song("netease","duet",270000).put("title","等你下课 (with 杨瑞代)").put("artist","周杰伦 / 杨瑞代");
        f.ne.found.put(clean);
        JSONObject original=song("kugou-concept","cloud",270000).put("title","周杰伦 - 等你下课 (with 杨瑞代).mp3").put("artist","周杰伦");
        String before=original.toString();JSONObject result=f.resolve(original,original,270153);
        truth(result.optBoolean("available")&&result.optBoolean("timed"),"reported cloud filename must find synchronized NetEase duet lyric");
        eq("netease",result.optString("sourceProvider"),"fallback provenance");eq("duet",result.optString("sourceId"),"matching duet id");
        eq(1,f.ne.lyricCalls,"one matched fallback requested");eq(before,original.toString(),"audio queue identity unchanged");
    }
    static void effectiveSourceWinsWithoutAudioAuthorization() throws Exception {
        Fixture f=new Fixture();f.kg.answer=timed("Effective lyric");f.ne.answer=timed("Other lyric");
        JSONObject result=f.resolve(song("netease","1",200000),song("kugou-concept","a",200000),200000);
        eq("kugou-concept",result.optString("sourceProvider"),"effective lyric source");eq("a",result.optString("sourceId"),"effective lyric ID");
        eq(1,f.kg.lyricCalls,"effective source requested first");eq(0,f.ne.lyricCalls,"no needless fallback after synchronized lyric");eq(0,f.ne.searchCalls,"no fallback search after synchronized lyric");
    }
    static void originalLyricsWorkWhenOriginalAudioIsUnavailable() throws Exception {
        Fixture f=new Fixture();f.ne.answer=timed("Public lyric");
        JSONObject original=song("netease","1",200000).put("available",false).put("unavailable",true);
        JSONObject result=f.resolve(original,song("kugou-concept","a",200000),200000);
        truth(result.optBoolean("available"),"lyrics independent of audio availability");eq("netease",result.optString("sourceProvider"),"original public lyric used");eq(1,f.ne.lyricCalls,"original source accessed without resolving audio");
    }
    static void synchronizedOtherSourceBeatsPlainPrimary() throws Exception {
        Fixture f=new Fixture();f.kg.answer=LyricsRepository.fromLrc("Plain original text","");f.ne.answer=timed("Synchronized text");
        JSONObject result=f.resolve(song("netease","1",200000),song("kugou-concept","a",200000),200000);
        truth(result.optBoolean("timed"),"synchronized lyrics preferred");eq("netease",result.optString("sourceProvider"),"synchronized fallback provenance");
        Fixture plain=new Fixture();plain.kg.answer=LyricsRepository.fromLrc("Plain original text","");
        JSONObject retained=plain.resolve(song("netease","1",200000),song("kugou-concept","a",200000),200000);
        truth(retained.optBoolean("available")&&!retained.optBoolean("timed"),"plain primary retained when no synchronized lyric exists");
    }
    static void searchFindsStrictSameRecordingLyrics() throws Exception {
        Fixture f=new Fixture();f.ne.found.put(song("netease","2",201000));f.ne.answer=timed("Matched search lyric");
        JSONObject effective=song("kugou-concept","a",200000);
        JSONObject result=f.resolve(effective,effective,200000);
        eq("2",result.optString("sourceId"),"strict search match selected");eq(1,f.ne.searchCalls,"normal other-provider search");eq(1,f.ne.lyricCalls,"only strict matched candidate lyric requested");
    }
    static void differentRecordingIsNeverUsed() throws Exception {
        Fixture f=new Fixture();f.ne.answer=timed("Must not be requested");
        f.ne.found.put(song("netease","2",200000).put("title","Example Live"));
        f.ne.found.put(song("netease","3",200000).put("artist","Cover performer"));
        f.ne.found.put(song("netease","4",30000));
        JSONObject result=f.resolve(song("netease","1",200000).put("title","Other song"),song("kugou-concept","a",200000),200000);
        truth(!result.optBoolean("available"),"unrelated original, live, cover and preview lyrics refused");eq(0,f.ne.lyricCalls,"no mismatching lyric fetched");
    }
    static void actualDurationRepairsUnknownEffectiveDuration() throws Exception {
        Fixture f=new Fixture();f.kg.answer=timed("Valid lyric");JSONObject unknown=song("kugou-concept","a",0);
        f.resolve(unknown,unknown,200000);
        eq(200000L,f.kg.lastTrack.optLong("durationMs"),"known native duration used for primary lyric candidate matching");eq(0L,unknown.optLong("durationMs"),"original metadata unchanged");
    }
    static void missingDurationDoesNotGuessAcrossProviders() throws Exception {
        Fixture f=new Fixture();f.ne.answer=timed("Must not be requested");f.ne.found.put(song("netease","2",200000));
        JSONObject unknown=song("kugou-concept","a",0);JSONObject result=f.resolve(song("netease","1",200000),unknown,0);
        truth(!result.optBoolean("available"),"unknown duration cannot select another recording");eq(0,f.ne.searchCalls,"unknown recording does not trigger guess search");eq(0,f.ne.lyricCalls,"no unverified original lyric used");
    }
    static void originalAndResponsesAreNotMutated() throws Exception {
        Fixture f=new Fixture();JSONObject answer=timed("Provider response");f.kg.answer=answer;JSONObject original=song("netease","1",200000),effective=song("kugou-concept","a",200000);
        String beforeOriginal=original.toString(),beforeEffective=effective.toString(),beforeAnswer=answer.toString();JSONObject result=f.resolve(original,effective,201000);
        eq(beforeOriginal,original.toString(),"original track unchanged");eq(beforeEffective,effective.toString(),"effective track unchanged");eq(beforeAnswer,answer.toString(),"provider response unchanged");truth(result!=answer,"provenance added to a copy");
    }
    static void unavailableAndFailedResultsCanBeRetried() throws Exception {
        Fixture f=new Fixture();f.kg.failure=new IllegalStateException("private upstream content");
        JSONObject item=song("kugou-concept","a",200000),none=f.resolve(item,item,200000);
        truth(!none.optBoolean("available")&&none.optBoolean("retryable"),"all missing results explicitly retryable");truth(!none.optString("reason").contains("private upstream"),"upstream failure body not leaked");
        f.kg.failure=null;f.kg.answer=timed("Now available");truth(f.resolve(item,item,200000).optBoolean("available"),"subsequent call retries instead of retaining negative result");
    }
    static void cancellationStopsBeforeMoreSources() throws Exception {
        Fixture f=new Fixture();JSONObject item=song("kugou-concept","a",200000);Thread.currentThread().interrupt();
        try { f.resolve(item,item,200000);throw new AssertionError("cancelled lyric resolution continued"); }
        catch(InterruptedException expected) { eq(0,f.kg.lyricCalls,"pre-cancelled request not sent"); }
        finally { Thread.interrupted(); }
        Fixture during=new Fixture();during.kg.interruptDuringLyrics=true;
        try { during.resolve(song("netease","1",200000),item,200000);throw new AssertionError("mid-request cancellation continued"); }
        catch(InterruptedException expected) { eq(0,during.ne.lyricCalls,"no fallback after cancellation");eq(0,during.ne.searchCalls,"no search after cancellation"); }
        finally { Thread.interrupted(); }
    }
    static JSONObject timed(String text) throws Exception { return LyricsRepository.fromLrc("[00:01.00]"+text,""); }
    static JSONObject song(String provider,String id,long duration) throws Exception {return new JSONObject().put("provider",provider).put("id",id).put("title","Example").put("artist","Tester").put("durationMs",duration);}
    static final class Fixture {
        final FakeProvider ne=new FakeProvider("netease"),kg=new FakeProvider("kugou-concept");final Map<String,MusicProvider> providers=new LinkedHashMap<String,MusicProvider>();
        Fixture(){providers.put(ne.id(),ne);providers.put(kg.id(),kg);}
        JSONObject resolve(JSONObject original,JSONObject effective,long duration) throws Exception {
            Class<?> type;
            try { type=Class.forName("app.dualmusic.core.LyricsResolver"); }
            catch(ClassNotFoundException missing){throw new AssertionError("Independent cross-provider lyric resolution is missing",missing);}
            Object resolver=type.getConstructor(Map.class,TrackCandidates.class).newInstance(providers,new TrackCandidates(providers,null));
            try{return (JSONObject)type.getMethod("resolve",JSONObject.class,JSONObject.class,long.class).invoke(resolver,original,effective,duration);}
            catch(InvocationTargetException wrapped){if(wrapped.getCause() instanceof Exception)throw(Exception)wrapped.getCause();throw new AssertionError(wrapped.getCause());}
        }
    }
    static final class FakeProvider implements MusicProvider {
        final String id;final JSONArray found=new JSONArray();JSONObject answer,lastTrack;Exception failure;int lyricCalls,searchCalls;boolean interruptDuringLyrics;
        FakeProvider(String id){this.id=id;}
        public String id(){return id;}public String label(){return id;}
        public JSONArray search(String query){searchCalls++;return found;}
        public JSONObject lyrics(JSONObject track) throws Exception {lyricCalls++;lastTrack=track;if(interruptDuringLyrics)Thread.currentThread().interrupt();if(failure!=null)throw failure;return answer==null?LyricsRepository.unavailable("Fixture missing"):answer;}
        public JSONObject createQr(){throw new AssertionError("no login needed for lyrics");}public JSONObject pollQr(String key){throw new AssertionError("no login needed for lyrics");}public JSONObject account(){throw new AssertionError("no membership check needed for lyrics");}
        public JSONObject resolve(JSONObject track,String quality){throw new AssertionError("audio rights must not gate public lyrics");}public void logout(){throw new AssertionError("lyrics do not change sessions");}
    }
    static void truth(boolean value,String message){if(!value)throw new AssertionError(message);}
    static void eq(Object expected,Object actual,String message){if(!expected.equals(actual))throw new AssertionError(message+": expected "+expected+", got "+actual);}
}
