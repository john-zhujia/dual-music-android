package app.dualmusic.providers;

import app.dualmusic.core.HttpTransport;
import app.dualmusic.core.SessionStore;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

public final class ProviderLyricsTest {
    public static void main(String[] args) throws Exception {
        kugouCloudFilenameMatchesOnlyItsVerifiedRecording();
        kugouRejectsPartialArtistCredits();
        kugouPreservesSlashInBandNames();
        kugouRejectsAdditionalPerformer();
        kugouMatchesIndependentVersionFields();
        kugouTriesNextMatchingCandidateWhenFirstEmpty();
        kugouTriesNextMatchingCandidateAfterDownloadFailure();
        kugouBoundsMatchingDownloadsAndPrefersTimedLyrics();
        kugouPassesOnlyValidatedAlbumAudioId();
        lyricCancellationStopsBeforeFurtherRequests();
        neteaseUsesPublicOfficialEndpointWithoutSession();
        kugouSearchDownloadsLrcFromOfficialEndpoint();
        kugouRejectsMismatchedCandidatesAndMissingLyrics();
        providerErrorsDoNotExposeResponseBodies();
        malformedAndForeignTracksAreRejectedBeforeRequests();
        System.out.println("ProviderLyricsTest: 15 provider lyric scenarios passed");
    }
    static void kugouCloudFilenameMatchesOnlyItsVerifiedRecording() throws Exception {
        FakeHttp http=new FakeHttp();
        http.add("{\"status\":200,\"candidates\":[{\"id\":\"1\",\"accesskey\":\"public-key\",\"song\":\"等你下课 (with 杨瑞代)\",\"singer\":\"周杰伦\",\"duration\":270153}]}");
        http.add(lyric("[00:01.00]Verified fixture lyric"));
        JSONObject original=track().put("title","周杰伦 - 等你下课 (with 杨瑞代).mp3").put("artist","周杰伦").put("durationMs",270000);
        String before=original.toString();JSONObject result=invoke(helper(http),original);
        truth(result.optBoolean("available")&&result.optBoolean("timed"),"actual cloud filename must match its clean official lyric recording");
        eq(2,http.urls.size(),"verified candidate downloaded once");eq(before,original.toString(),"cloud track remains unchanged");
    }
    static void kugouRejectsPartialArtistCredits() throws Exception {
        FakeHttp http=new FakeHttp();http.add(searchCandidate("A / C",null));http.add(lyric("[00:01.00]Must not be displayed"));
        JSONObject result=invoke(helper(http),track().put("artist","A / B"));
        truth(!result.optBoolean("available"),"A / B must not use A / C lyrics");eq(1,http.urls.size(),"different full performer credits not downloaded");
    }
    static void kugouPreservesSlashInBandNames() throws Exception {
        FakeHttp http=new FakeHttp();http.add(searchCandidate("AC",null));http.add(lyric("[00:01.00]Must not be displayed"));
        JSONObject result=invoke(helper(http),track().put("artist","AC/DC"));
        truth(!result.optBoolean("available"),"AC/DC must not use AC lyrics");eq(1,http.urls.size(),"band name not split into partial credits");
        FakeHttp exact=new FakeHttp();exact.add(searchCandidate("AC/DC",null));exact.add(lyric("[00:01.00]Exact band"));
        truth(invoke(helper(exact),track().put("artist","AC/DC")).optBoolean("available"),"exact slash-containing band still matches");
    }
    static void kugouRejectsAdditionalPerformer() throws Exception {
        FakeHttp http=new FakeHttp();http.add(searchCandidate("Tester、Co-performer",null));http.add(lyric("[00:01.00]Must not be displayed"));
        truth(!invoke(helper(http),track()).optBoolean("available"),"additional performer does not prove same recording");eq(1,http.urls.size(),"additional-performer lyric not downloaded");
    }
    static void kugouMatchesIndependentVersionFields() throws Exception {
        FakeHttp mismatch=new FakeHttp();mismatch.add(searchCandidate("Tester","Live"));mismatch.add(lyric("[00:01.00]Must not be displayed"));
        truth(!invoke(helper(mismatch),track().put("version","Studio")).optBoolean("available"),"different explicit version rejected");eq(1,mismatch.urls.size(),"different explicit version not downloaded");
        FakeHttp match=new FakeHttp();match.add(searchCandidate("Tester","Studio"));match.add(lyric("[00:01.00]Studio"));
        truth(invoke(helper(match),track().put("version","Studio")).optBoolean("available"),"matching explicit version preserved");
    }
    static String searchCandidate(String artist,String version) throws Exception {
        JSONObject candidate=new JSONObject().put("id","1").put("accesskey","public-key").put("song","Example").put("singer",artist).put("duration",200000);
        if(version!=null)candidate.put("version",version);
        return new JSONObject().put("status",200).put("candidates",new org.json.JSONArray().put(candidate)).toString();
    }
    static void kugouTriesNextMatchingCandidateWhenFirstEmpty() throws Exception {
        FakeHttp http = new FakeHttp();http.add(candidates(2));http.add(lyric(""));http.add(lyric("[00:01.00]Second matching candidate"));
        JSONObject result=invoke(helper(http),track());
        truth(result.getBoolean("available"),"empty first candidate must not hide another matching lyric");
        eq(3,http.urls.size(),"two matching lyric candidates downloaded");
    }
    static void kugouTriesNextMatchingCandidateAfterDownloadFailure() throws Exception {
        FakeHttp http=new FakeHttp();http.add(candidates(2));http.responses.add(new HttpTransport.Response(503,"private failure",null));http.add(lyric("[00:01.00]Recovered"));
        truth(invoke(helper(http),track()).getBoolean("available"),"one failed download must not hide another matching lyric");
        eq(3,http.urls.size(),"second candidate tried after transport failure");
    }
    static void kugouBoundsMatchingDownloadsAndPrefersTimedLyrics() throws Exception {
        FakeHttp bounded=new FakeHttp();bounded.add(candidates(5));bounded.add(lyric(""));bounded.add(lyric(""));bounded.add(lyric(""));
        truth(!invoke(helper(bounded),track()).getBoolean("available"),"all bounded candidates empty");
        eq(4,bounded.urls.size(),"at most three matched candidates downloaded");
        FakeHttp timed=new FakeHttp();timed.add(candidates(2));timed.add(lyric("Plain original text"));timed.add(lyric("[00:01.00]Timed original text"));
        truth(invoke(helper(timed),track()).getBoolean("timed"),"synchronized candidate preferred to plain text");
    }
    static void kugouPassesOnlyValidatedAlbumAudioId() throws Exception {
        FakeHttp valid=new FakeHttp();valid.add("{\"status\":200,\"candidates\":[]}");
        invoke(helper(valid),track().put("albumAudioId","123456789"));
        truth(valid.urls.get(0).contains("album_audio_id=123456789"),"known album recording ID sent");
        for(String invalid:new String[]{"1&token=fixture","-1","0","999999999999999999999999"}) {
            FakeHttp bad=new FakeHttp();bad.add("{\"status\":200,\"candidates\":[]}");invoke(helper(bad),track().put("albumAudioId",invalid));
            truth(!bad.urls.get(0).contains("album_audio_id="),"invalid optional recording ID omitted");
        }
    }
    static void lyricCancellationStopsBeforeFurtherRequests() throws Exception {
        FakeHttp http=new FakeHttp();Thread.currentThread().interrupt();
        try { invoke(helper(http),track());throw new AssertionError("cancelled lyric request ran"); }
        catch(InterruptedException expected){eq(0,http.urls.size(),"no cancelled request sent");}
        finally { Thread.interrupted(); }
    }
    static String candidates(int count) throws Exception {
        org.json.JSONArray values=new org.json.JSONArray();for(int i=0;i<count;i++)values.put(new JSONObject().put("id",Integer.toString(i+1)).put("accesskey","public-key").put("song","Example").put("singer","Tester").put("duration",200000));
        return new JSONObject().put("status",200).put("candidates",values).toString();
    }
    static String lyric(String source) throws Exception {
        return new JSONObject().put("status",200).put("fmt","lrc").put("content",Base64.getEncoder().encodeToString(source.getBytes(StandardCharsets.UTF_8))).toString();
    }
    static void neteaseUsesPublicOfficialEndpointWithoutSession() throws Exception {
        FakeHttp http = new FakeHttp();
        http.add(new JSONObject().put("code",200).put("lrc",new JSONObject().put("lyric","[00:01.00]Original"))
                .put("tlyric",new JSONObject().put("lyric","[00:01.00]Translation")).toString());
        NeteaseClient provider = new NeteaseClient(new NoCredentials(),http);
        JSONObject result = invoke(provider, new JSONObject().put("provider","netease").put("id","123"));
        truth(result.getBoolean("available"),"NetEase lyric returned");
        eq("Translation", result.getJSONArray("lines").getJSONObject(0).getString("translation"),"translation retained");
        truth(http.urls.get(0).startsWith("https://music.163.com/api/song/lyric?"),"public official endpoint");
        truth(http.urls.get(0).contains("id=123"),"requested song ID");
        truth(!http.lastHeaders.containsKey("Cookie") && !http.lastHeaders.containsKey("Authorization"),"no account session needed for public lyric");
    }
    static void kugouSearchDownloadsLrcFromOfficialEndpoint() throws Exception {
        FakeHttp http = new FakeHttp();
        http.add("{\"status\":200,\"candidates\":[{\"id\":\"456\",\"accesskey\":\"public-lyric-key\",\"song\":\"Example\",\"singer\":\"Tester\",\"duration\":200000}]}");
        http.add(new JSONObject().put("status",200).put("fmt","lrc").put("content",
                Base64.getEncoder().encodeToString("[00:01.00]Original".getBytes(StandardCharsets.UTF_8))).toString());
        JSONObject result = invoke(helper(http),track());
        truth(result.getBoolean("available"),"Concept LRC available");
        eq(1000L,result.getJSONArray("lines").getJSONObject(0).getLong("timeMs"),"Concept timestamp");
        truth(http.urls.get(0).startsWith("https://lyrics.kugou.com/search?"),"verified official search path");
        truth(http.urls.get(0).contains("hash="+hash()),"same recording hash used");
        truth(http.urls.get(1).startsWith("https://lyrics.kugou.com/download?") && http.urls.get(1).contains("fmt=lrc"),"unprotected LRC requested");
        truth(!http.lastHeaders.containsKey("Cookie") && !http.lastHeaders.containsKey("Authorization"),"no account tokens sent");
    }
    static void kugouRejectsMismatchedCandidatesAndMissingLyrics() throws Exception {
        FakeHttp mismatch = new FakeHttp();
        mismatch.add("{\"status\":200,\"candidates\":[{\"id\":\"4\",\"accesskey\":\"k\",\"song\":\"Different\",\"singer\":\"Tester\",\"duration\":200000}]}");
        truth(!invoke(helper(mismatch),track()).getBoolean("available"),"unrelated candidate not displayed");
        eq(1,mismatch.urls.size(),"unrelated candidate not downloaded");
        FakeHttp empty = new FakeHttp(); empty.add("{\"status\":200,\"candidates\":[]}");
        JSONObject none = invoke(helper(empty),track());
        truth(!none.getBoolean("available") && !none.getString("reason").isEmpty(),"no lyrics is explicit");
    }
    static void providerErrorsDoNotExposeResponseBodies() throws Exception {
        FakeHttp http = new FakeHttp(); http.responses.add(new HttpTransport.Response(503,"private-upstream-fixture",null));
        try { invoke(new NeteaseClient(new NoCredentials(),http),new JSONObject().put("id","123")); throw new AssertionError("upstream failure accepted"); }
        catch (IllegalStateException expected) { truth(!expected.getMessage().contains("private-upstream-fixture"),"no upstream body leaked"); }
        FakeHttp empty = new FakeHttp(); empty.add("");
        try { invoke(helper(empty),track()); throw new AssertionError("empty lyric server body accepted"); }
        catch (IllegalStateException expected) { truth(expected.getMessage().contains("歌词"),"empty response explains lyric failure"); }
    }
    static void malformedAndForeignTracksAreRejectedBeforeRequests() throws Exception {
        FakeHttp http = new FakeHttp();
        for(JSONObject invalid : new JSONObject[]{new JSONObject().put("provider","kugou-concept").put("id","123"), new JSONObject().put("id","1&token=fixture")}) {
            try { invoke(new NeteaseClient(new NoCredentials(),http),invalid);throw new AssertionError("invalid NetEase track accepted"); }
            catch(IllegalArgumentException expected) { }
        }
        try { invoke(helper(http),new JSONObject().put("provider","netease").put("hash",hash()));throw new AssertionError("foreign lyric track accepted"); }
        catch(IllegalArgumentException expected) { }
        eq(0,http.urls.size(),"invalid tracks rejected before network");
    }
    static Object helper(HttpTransport transport) throws Exception {
        try { return Class.forName("app.dualmusic.providers.KugouLyricsClient").getConstructor(HttpTransport.class).newInstance(transport); }
        catch(ClassNotFoundException missing) { throw new AssertionError("Kugou Concept lyric retrieval is missing",missing); }
    }
    static JSONObject invoke(Object provider, JSONObject track) throws Exception {
        try { return (JSONObject)provider.getClass().getMethod("lyrics",JSONObject.class).invoke(provider,track); }
        catch(NoSuchMethodException missing) { throw new AssertionError("Provider has no lyric request implementation",missing); }
        catch(InvocationTargetException wrapped) { if(wrapped.getCause() instanceof Exception)throw(Exception)wrapped.getCause();throw new AssertionError(wrapped.getCause()); }
    }
    static JSONObject track() throws Exception { return new JSONObject().put("provider","kugou-concept").put("hash",hash()).put("title","Example").put("artist","Tester").put("durationMs",200000L); }
    static String hash() { return "0123456789abcdef0123456789abcdef"; }
    static final class FakeHttp implements HttpTransport {
        final ArrayDeque<Response> responses = new ArrayDeque<>();
        final List<String> urls = new ArrayList<>();
        Map<String,String> lastHeaders;
        void add(String body){responses.add(new Response(200,body,null));}
        public Response request(String method,String url,Map<String,String> headers,byte[] body){
            eq("GET",method,"lyric requests are read-only"); urls.add(url);lastHeaders=headers;
            if(responses.isEmpty())throw new AssertionError("unexpected lyric request");return responses.remove();
        }
    }
    static final class NoCredentials implements SessionStore {
        public String get(String provider,String key){throw new AssertionError("public lyric must not read account secrets");}
        public void put(String provider,String key,String value){throw new AssertionError("lyric must not mutate session");}
        public void clear(String provider){throw new AssertionError("lyric must not clear session");}
    }
    static void truth(boolean value,String message){if(!value)throw new AssertionError(message);}
    static void eq(Object expected,Object actual,String message){if(!expected.equals(actual))throw new AssertionError(message+": expected "+expected+", got "+actual);}
}
