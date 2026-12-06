package app.dualmusic.providers;

import app.dualmusic.core.HttpTransport;
import app.dualmusic.core.SessionStore;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

/** All automatic-benefit requests use offline fixture responses only. */
public final class ConceptAutomaticVipTest {
    private static int passed;
    public static void main(String[] args) throws Exception {
        operationsExist();
        reportsRealSongOnceAndAcceptsReceipt();
        rejectsInvalidPlaybackWithoutRequests();
        rejectsMissingLoginAndStaleSessions();
        unknownOrDeniedReportNeverClaims();
        attemptSurvivesRestartAndNetworkFailure();
        failedPersistenceSendsNothing();
        differentAccountsHaveIndependentDays();
        shanghaiMidnightAllowsNextDay();
        reportCrossingMidnightKeepsObservedDayReceipt();
        manualAcceptedSkipsAutomatic();
        automaticAndManualCannotRace();
        manualInFlightDoesNotConsumeAutomaticAttempt();
        failureDoesNotBlockManualRetry();
        logoutBetweenStepsDiscardsResult();
        localStatusSurvivesRestartWithoutNetwork();
        automaticSuccessDoesNotCancelAnotherPlayingTrackResolution();
        disablingDuringReportKeepsAlreadyConfirmedReceipt();
        disabledBeforeReportDoesNotConsumeDailyAttempt();
        previousDayEvidenceDoesNotConsumeNewDay();
        clockRollbackDoesNotRepeatEarlierDay();
        acceptedAutomaticClaimSurvivesFinalRecordFailure();
        confirmedReportReceiptSurvivesRestart();
        legacyFailureDoesNotBecomeConfirmedOrRetry();
        System.out.println("PASS ConceptAutomaticVipTest: "+passed+" scenarios");
    }
    private static void operationsExist(){method("captureListeningSession");method("processAutomaticListening",JSONObject.class,long.class,long.class,String.class,BooleanSupplier.class);method("automaticVipStatus");passed++;}
    private static void reportsRealSongOnceAndAcceptsReceipt() throws Exception {
        Fixture f=logged();f.store.put("kugou-concept","auth","old-derived");f.http.reply("{\"status\":1,\"error_code\":0}");f.http.beforeRequest=()->check(f.store.containsValue("2026-10-26"),"attempt persisted before HTTP");
        JSONObject result=automatic(f,track(),1250,capture(f));
        check("accepted".equals(result.optString("status")),"confirmed listening report completes automatic benefit");check("2026-10-26".equals(result.optString("date")),"Shanghai observation date returned");
        check(f.http.urls.get(0).startsWith("https://gateway.kugou.com/youth/v2/report/listen_song?"),"normal listen report endpoint");
        check("POST".equals(f.http.methods.get(0)),"report POST");JSONObject body=new JSONObject(new String(f.http.bodies.get(0),StandardCharsets.UTF_8));
        check(body.length()==1&&body.getLong("mixsongid")==789456123L,"only real mixsongid; no invented listening time");
        Map<String,String> params=f.http.query(0);check("11440".equals(params.get("clientver")),"existing version retained");check("3116".equals(params.get("appid")),"concept identity");
        check(!f.http.headers.get(0).get("User-Agent").contains("10566"),"no old-version emulation");check(f.http.headers.get(0).get("Content-Type").startsWith("application/json"),"report JSON content type");
        check(f.http.count()==1,"successful report must never call separate day-claim endpoint");
        check("listen_report".equals(result.optString("stage"))&&result.optBoolean("reportConfirmed"),"safe stage receipt identifies actual confirmed report");
        check("".equals(f.store.get("kugou-concept","auth")),"confirmed report refreshes derived playback authorization");
        check(!result.toString().contains("own-token")&&!result.toString().contains("https://"),"safe normalized response");
        check("skipped".equals(automatic(f,track(),2000,capture(f)).optString("status")),"same account day skipped");check(f.http.count()==1,"no repeat requests");passed++;
    }
    private static void rejectsInvalidPlaybackWithoutRequests() throws Exception {
        for(JSONObject track:new JSONObject[]{null,new JSONObject("{\"provider\":\"netease\",\"albumAudioId\":\"12\"}"),new JSONObject("{\"albumAudioId\":\"12\"}"),new JSONObject("{\"provider\":\"kugou-concept\"}")}){
            Fixture f=logged();expectFailure(()->automatic(f,track,1000,capture(f)));check(f.http.count()==0,"invalid track zero requests");
        }
        for(Object id:new Object[]{"",0,-1,"12.5","1e3","12x","9223372036854775808",true}){
            Fixture f=logged();JSONObject invalid=track();invalid.put("albumAudioId",id);expectFailure(()->automatic(f,invalid,1000,capture(f)));check(f.http.count()==0,"invalid mixsongid zero requests");
        }
        for(long ms:new long[]{-1,0,999}){Fixture f=logged();expectFailure(()->automatic(f,track(),ms,capture(f)));check(f.http.count()==0,"no early report");}passed++;
    }
    private static void rejectsMissingLoginAndStaleSessions() throws Exception {
        Fixture missing=new Fixture(new Store(),new MutableClock());expectFailure(()->capture(missing));expectFailure(()->automatic(missing,track(),1000,0));check(missing.http.count()==0,"no session no requests");
        Fixture f=logged();long epoch=capture(f);f.client.cancelPendingLogin();expectFailure(()->automatic(f,track(),1000,epoch));check(f.http.count()==0,"stale observed session no requests");passed++;
    }
    private static void unknownOrDeniedReportNeverClaims() throws Exception {
        for(String response:new String[]{"{}","{\"status\":2}","{\"status\":1,\"data\":{\"status\":0}}","{\"status\":0,\"error_code\":20010}"}){
            Fixture f=logged();f.http.reply(response);try{JSONObject r=automatic(f,track(),1000,capture(f));check("unconfirmed".equals(r.optString("status")),"unknown report not accepted");}catch(Exception expected){safe(expected);}
            check(f.http.count()==1,"no claim after non-confirmed report");check("skipped".equals(automatic(f,track(),2000,capture(f)).optString("status")),"no loop after report failure");
        }passed++;
    }
    private static void attemptSurvivesRestartAndNetworkFailure() throws Exception {
        Fixture f=logged();f.http.failNext=new Exception("own-token https://bad.invalid");expectFailure(()->automatic(f,track(),1000,capture(f)));check(f.http.count()==1,"network attempted once");
        Fixture rebuilt=new Fixture(f.store,f.clock);check("skipped".equals(automatic(rebuilt,track(),1000,capture(rebuilt)).optString("status")),"restart keeps daily attempt");check(rebuilt.http.count()==0,"no network after restart");passed++;
    }
    private static void failedPersistenceSendsNothing() throws Exception {
        Fixture f=logged();f.store.failWrites=true;expectFailure(()->automatic(f,track(),1000,capture(f)));check(f.http.count()==0,"cannot report without durable attempt marker");passed++;
    }
    private static void differentAccountsHaveIndependentDays() throws Exception {
        Fixture f=logged();f.http.reply("{}");automatic(f,track(),1000,capture(f));f.client.logout();login(f.store,"84");
        f.http.reply("{\"status\":1}");check("accepted".equals(automatic(f,track(),1000,capture(f)).optString("status")),"second account has own allowance");
        f.client.logout();login(f.store,"42");check("skipped".equals(automatic(f,track(),1000,capture(f)).optString("status")),"switching back does not erase first account attempt");check(f.http.count()==2,"only independent account report requests");passed++;
    }
    private static void shanghaiMidnightAllowsNextDay() throws Exception {
        Fixture f=logged();f.clock.now=Instant.parse("2026-10-26T15:59:59Z");f.http.reply("{}");automatic(f,track(),1000,capture(f));
        f.clock.now=Instant.parse("2026-10-26T16:00:01Z");f.http.reply("{\"status\":1}");JSONObject result=automatic(f,track(),1000,capture(f));
        check("accepted".equals(result.optString("status"))&&"2026-10-27".equals(result.optString("date")),"Shanghai next day allowed");check(f.http.count()==2,"one report on each calendar day, no day-claim");passed++;
    }
    private static void reportCrossingMidnightKeepsObservedDayReceipt() throws Exception {
        Fixture f=logged();f.clock.now=Instant.parse("2026-10-26T15:59:59Z");f.http.reply("{\"status\":1}");f.http.afterResponse=()->f.clock.now=Instant.parse("2026-10-26T16:00:01Z");
        JSONObject result=automatic(f,track(),1000,capture(f));check("accepted".equals(result.optString("status"))&&result.optBoolean("reportConfirmed"),"confirmed in-flight report remains accepted after midnight");check("2026-10-26".equals(result.optString("date")),"receipt belongs to the observed day");check(f.http.count()==1,"no historical-day claim");
        check("waiting".equals(localStatus(f).optString("status")),"old-day receipt does not consume new-day allowance");f.http.afterResponse=null;f.http.reply("{\"status\":1}");check("2026-10-27".equals(automatic(f,track(),1000,capture(f)).optString("date")),"new real-day observation remains eligible");check(f.http.count()==2,"exactly one report per observed day");passed++;
    }
    private static void manualAcceptedSkipsAutomatic() throws Exception {
        Fixture f=logged();f.http.reply("{\"status\":1}");f.client.claimTodayVip();
        Fixture rebuilt=new Fixture(f.store,f.clock);check("skipped".equals(automatic(rebuilt,track(),1000,capture(rebuilt)).optString("status")),"manual acceptance durable and skips automatic report");check(rebuilt.http.count()==0,"no redundant report or claim");passed++;
    }
    private static void automaticAndManualCannotRace() throws Exception {
        Fixture f=logged();f.http.reply("{\"status\":1}");f.http.blockAt(1);AtomicReference<Throwable> failure=new AtomicReference<>();Thread task=worker(()->automatic(f,track(),1000,capture(f)),failure);task.start();check(f.http.entered.await(2,TimeUnit.SECONDS),"automatic request entered");
        try{expectFailure(()->f.client.claimTodayVip());expectFailure(()->automatic(f,track(),1000,capture(f)));check(f.http.count()==1,"no competing reward request");}finally{f.http.release.countDown();task.join(2000);}
        check(failure.get()==null,"automatic finishes normally");f.http.reply("{\"status\":1}");f.client.claimTodayVip();check(f.http.count()==2&&f.http.urls.get(1).contains("receive_vip_listen_song"),"only explicit manual action calls separate day-claim");passed++;
    }
    private static void manualInFlightDoesNotConsumeAutomaticAttempt() throws Exception {
        Fixture f=logged();f.http.reply("{}");f.http.blockAt(1);AtomicReference<Throwable> failure=new AtomicReference<>();Thread task=worker(()->f.client.claimTodayVip(),failure);task.start();check(f.http.entered.await(2,TimeUnit.SECONDS),"manual request entered");
        try{expectFailure(()->automatic(f,track(),1000,capture(f)));}finally{f.http.release.countDown();task.join(2000);}
        check(failure.get()==null,"unknown manual outcome returned");f.http.reply("{\"status\":1}");check("accepted".equals(automatic(f,track(),1000,capture(f)).optString("status")),"guard collision did not consume auto attempt");check(f.http.count()==2,"one manual request plus one automatic report");passed++;
    }
    private static void failureDoesNotBlockManualRetry() throws Exception {
        Fixture f=logged();f.http.reply("{\"status\":0,\"error_code\":20010}");expectFailure(()->automatic(f,track(),1000,capture(f)));f.http.reply("{\"status\":1}");check("accepted".equals(f.client.claimTodayVip().optString("claimStatus")),"manual retry still permitted");check(f.http.count()==2,"no automatic retry loop");passed++;
    }
    private static void logoutBetweenStepsDiscardsResult() throws Exception {
        Fixture f=logged();f.http.reply("{\"status\":1}");f.http.blockAt(1);AtomicReference<Throwable> failure=new AtomicReference<>();Thread task=worker(()->automatic(f,track(),1000,capture(f)),failure);task.start();check(f.http.entered.await(2,TimeUnit.SECONDS),"report in flight");
        CountDownLatch done=new CountDownLatch(1);new Thread(()->{f.client.logout();done.countDown();}).start();
        try{check(done.await(500,TimeUnit.MILLISECONDS),"logout not blocked by report");login(f.store,"84");}finally{f.http.release.countDown();task.join(2000);}
        check(failure.get()!=null,"old report discarded after account change");check(f.http.count()==1,"no claim sent for new account");passed++;
    }
    private static void localStatusSurvivesRestartWithoutNetwork() throws Exception {
        Fixture f=logged();JSONObject status=localStatus(f);check("waiting".equals(status.optString("status")),"fresh day waits for playback");check(f.http.count()==0,"local status has zero HTTP");
        f.http.reply("{\"status\":0,\"error_code\":20010,\"token\":\"do-not-leak\"}");expectFailure(()->automatic(f,track(),1000,capture(f)));
        Fixture rebuilt=new Fixture(f.store,f.clock);status=localStatus(rebuilt);check("failed".equals(status.optString("status")),"failure survives restart");check(!status.toString().contains("do-not-leak")&&!status.has("userid"),"local result has no private data");check(rebuilt.http.count()==0,"local result read stays offline");
        rebuilt.http.reply("{\"status\":1}");rebuilt.client.claimTodayVip();check("accepted".equals(localStatus(rebuilt).optString("status")),"manual success reflected in automatic status");
        rebuilt.clock.now=Instant.parse("2026-10-27T02:00:00Z");check("waiting".equals(localStatus(rebuilt).optString("status")),"next date resets visible status");passed++;
    }
    private static void automaticSuccessDoesNotCancelAnotherPlayingTrackResolution() throws Exception {
        Fixture f=logged();
        f.http.reply("{\"status\":1,\"url\":[]}");f.http.reply("{\"status\":1,\"data\":{\"auth\":\"old-account-authorization\"}}");
        f.http.reply("{\"status\":1}");
        f.http.reply("{\"status\":1,\"data\":{\"auth\":\"normal-song-authorization\",\"open_time\":12345}}");
        f.http.reply("{\"status\":1,\"url\":[\"https://audio.kgimg.com/song.flac\"],\"q\":\"high\",\"extName\":\"flac\",\"timeLength\":205,\"is_free_part\":0}");
        f.http.blockAt(2);AtomicReference<Throwable> failure=new AtomicReference<>();AtomicReference<JSONObject> resolved=new AtomicReference<>();
        Thread playback=worker(()->resolved.set(f.client.resolve(track(),"high")),failure);playback.start();check(f.http.entered.await(2,TimeUnit.SECONDS),"next track authorization started");
        try{check("accepted".equals(automatic(f,track(),1000,capture(f)).optString("status")),"prior track automatic benefit accepted");}finally{f.http.release.countDown();playback.join(2000);}
        check(failure.get()==null&&resolved.get()!=null,"automatic benefit does not cancel same-account next-track authorization");
        check("high".equals(resolved.get().optString("quality")),"normally authorized response retained");check("".equals(f.store.get("kugou-concept","auth")),"old in-flight auth cannot repopulate refreshed cache");check(f.http.count()==5,"one report, no separate claim or authorization workaround retry");passed++;
    }
    private static void disablingDuringReportKeepsAlreadyConfirmedReceipt() throws Exception {
        Fixture f=logged();AtomicBoolean enabled=new AtomicBoolean(true);f.http.reply("{\"status\":1}");f.http.blockAt(1);AtomicReference<Throwable> failure=new AtomicReference<>();AtomicReference<JSONObject> result=new AtomicReference<>();
        Thread task=worker(()->result.set(automatic(f,track(),1000,capture(f),"2026-10-26",enabled::get)),failure);task.start();check(f.http.entered.await(2,TimeUnit.SECONDS),"report started while enabled");
        enabled.set(false);f.http.release.countDown();task.join(2000);
        check(failure.get()==null&&"accepted".equals(result.get().optString("status"))&&result.get().optBoolean("reportConfirmed"),"turning off cannot revoke server-confirmed request already sent");check(f.http.count()==1,"no additional network after disable");
        check("accepted".equals(localStatus(f).optString("status")),"actual receipt saved locally");enabled.set(true);check("skipped".equals(automatic(f,track(),1000,capture(f)).optString("status")),"attempt marker retained");passed++;
    }
    private static void disabledBeforeReportDoesNotConsumeDailyAttempt() throws Exception {
        Fixture f=logged();JSONObject result=automatic(f,track(),1000,capture(f),"2026-10-26",()->false);check("cancelled".equals(result.optString("status")),"disabled operation returns safely");check(f.http.count()==0,"disabled operation sends nothing");
        f.http.reply("{\"status\":1}");check("accepted".equals(automatic(f,track(),1000,capture(f)).optString("status")),"disabled invocation did not consume allowance");passed++;
    }
    private static void previousDayEvidenceDoesNotConsumeNewDay() throws Exception {
        Fixture f=logged();JSONObject result=automatic(f,track(),1000,capture(f),"2026-10-25",()->true);check("skipped".equals(result.optString("status")),"stale observation day rejected");check(f.http.count()==0,"stale-day evidence sends nothing");
        f.http.reply("{\"status\":1}");check("accepted".equals(automatic(f,track(),1000,capture(f)).optString("status")),"stale evidence does not use current day's allowance");passed++;
    }
    private static void clockRollbackDoesNotRepeatEarlierDay() throws Exception {
        Fixture f=logged();f.http.reply("{}");automatic(f,track(),1000,capture(f));f.clock.now=Instant.parse("2026-10-27T02:00:00Z");f.http.reply("{}");automatic(f,track(),1000,capture(f));
        f.clock.now=Instant.parse("2026-10-26T02:00:00Z");check("skipped".equals(automatic(f,track(),1000,capture(f)).optString("status")),"clock rollback must not repeat earlier-day request");check(f.http.count()==2,"date high-water mark prevents rollback duplicates");passed++;
    }
    private static void acceptedAutomaticClaimSurvivesFinalRecordFailure() throws Exception {
        Fixture f=logged();f.store.put("kugou-concept","auth","old-derived");f.http.reply("{\"status\":1}");f.http.afterResponse=()->{if(f.http.count()==1)f.store.failBenefits=true;};
        JSONObject result=automatic(f,track(),1000,capture(f));check("accepted".equals(result.optString("status")),"local completion-record failure cannot hide accepted automatic claim");check("".equals(f.store.get("kugou-concept","auth")),"auth refresh independent of benefit-record writes");check(result.optString("message").contains("本地"),"unpersisted status disclosed");
        f.store.failBenefits=false;check("skipped".equals(automatic(f,track(),1000,capture(f)).optString("status")),"initial durable marker still suppresses duplicates");check(f.http.count()==1,"no duplicate due completion-record failure");passed++;
    }
    private static void confirmedReportReceiptSurvivesRestart() throws Exception {
        Fixture f=logged();f.http.reply("{\"status\":1,\"error_code\":0}");automatic(f,track(),1000,capture(f));
        Fixture rebuilt=new Fixture(f.store,f.clock);JSONObject status=localStatus(rebuilt);
        check("accepted".equals(status.optString("status"))&&"listen_report".equals(status.optString("stage"))&&status.optBoolean("reportConfirmed"),"only actual report receipt survives restart");
        check(rebuilt.http.count()==0&&!status.has("mixsongid")&&!status.has("userid")&&!status.has("token"),"local receipt is safe and offline");passed++;
    }
    private static void legacyFailureDoesNotBecomeConfirmedOrRetry() throws Exception {
        Fixture f=logged();f.http.reply("{}");automatic(f,track(),1000,capture(f));
        for(Map.Entry<String,String> entry:f.store.values.entrySet())if(entry.getKey().startsWith("kugou-concept-benefits:auto_"))entry.setValue("{\"date\":\"2026-10-26\",\"status\":\"failed\",\"message\":\"old attempt\"}");
        Fixture rebuilt=new Fixture(f.store,f.clock);JSONObject status=localStatus(rebuilt);check("failed".equals(status.optString("status"))&&!status.optBoolean("reportConfirmed")&&!status.has("stage"),"legacy failed record is not inferred to contain successful report");
        check("skipped".equals(automatic(rebuilt,track(),1000,capture(rebuilt)).optString("status")),"legacy day marker remains intact");check(rebuilt.http.count()==0,"no replay or claim to repair historical failure");passed++;
    }
    private static JSONObject localStatus(Fixture f) throws Exception{return (JSONObject)invoke(method("automaticVipStatus"),f);}
    private static Method method(String name,Class<?>...types){try{return KugouConceptClient.class.getMethod(name,types);}catch(NoSuchMethodException e){throw new AssertionError("Missing automatic-benefit API: "+name);}}
    private static Object invoke(Method method,Fixture f,Object...args) throws Exception {try{return method.invoke(f.client,args);}catch(InvocationTargetException e){if(e.getCause() instanceof Exception)throw (Exception)e.getCause();throw new AssertionError(e.getCause());}}
    private static long capture(Fixture f) throws Exception{return (Long)invoke(method("captureListeningSession"),f);}
    private static JSONObject automatic(Fixture f,JSONObject track,long ms,long session) throws Exception{return automatic(f,track,ms,session,LocalDate.now(f.clock.withZone(ZoneId.of("Asia/Shanghai"))).toString(),()->true);}
    private static JSONObject automatic(Fixture f,JSONObject track,long ms,long session,String observedDay,BooleanSupplier enabled) throws Exception{return (JSONObject)invoke(method("processAutomaticListening",JSONObject.class,long.class,long.class,String.class,BooleanSupplier.class),f,track,ms,session,observedDay,enabled);}
    private static JSONObject track(){return new JSONObject("{\"provider\":\"kugou-concept\",\"albumAudioId\":\"789456123\",\"id\":\"abcdef0123456789abcdef0123456789\"}");}
    private static void login(Store store,String user){store.put("kugou-concept","token","own-token");store.put("kugou-concept","userid",user);store.put("kugou-concept","dfid","fixture-device");}
    private static Fixture logged() throws Exception {Store store=new Store();login(store,"42");return new Fixture(store,new MutableClock());}
    private static void check(boolean good,String message){if(!good)throw new AssertionError(message);}
    private interface Work {void run() throws Exception;}
    private static Thread worker(Work work,AtomicReference<Throwable> failure){return new Thread(()->{try{work.run();}catch(Throwable e){failure.set(e);}},"auto-vip-fixture");}
    private static void safe(Exception failure){String message=failure.getMessage();check(message!=null&&!message.contains("own-token")&&!message.contains("https://"),"safe error message");}
    private static void expectFailure(Work work) throws Exception {try{work.run();}catch(Exception failure){safe(failure);return;}throw new AssertionError("Expected rejected operation");}
    private static final class MutableClock extends Clock {volatile Instant now=Instant.parse("2026-10-26T02:00:00Z");public ZoneId getZone(){return ZoneId.of("UTC");}public Clock withZone(ZoneId zone){return new Clock(){public ZoneId getZone(){return zone;}public Clock withZone(ZoneId other){return MutableClock.this.withZone(other);}public Instant instant(){return now;}};}public Instant instant(){return now;}}
    private static final class Fixture {final Store store;final FakeHttp http=new FakeHttp();final MutableClock clock;final KugouConceptClient client;Fixture(Store store,MutableClock clock) throws Exception {this.store=store;this.clock=clock;try{Constructor<KugouConceptClient> c=KugouConceptClient.class.getDeclaredConstructor(SessionStore.class,HttpTransport.class,Clock.class);c.setAccessible(true);client=c.newInstance(store,http,clock);}catch(NoSuchMethodException e){throw new AssertionError("Missing testable clock constructor");}}}
    private static final class Store implements SessionStore {final Map<String,String> values=new HashMap<>();boolean failWrites,failBenefits;public synchronized String get(String provider,String key){return values.get(provider+":"+key);}public synchronized void put(String provider,String key,String value){if(failWrites||(failBenefits&&provider.equals("kugou-concept-benefits")))throw new IllegalStateException("无法安全保存操作状态");values.put(provider+":"+key,value);}public synchronized void clear(String provider){values.keySet().removeIf(k->k.startsWith(provider+":"));}synchronized boolean containsValue(String value){for(String stored:values.values())if(stored!=null&&stored.contains(value))return true;return false;}}
    private static final class FakeHttp implements HttpTransport {
        final ArrayDeque<Response> replies=new ArrayDeque<>();final List<String> urls=new ArrayList<>(),methods=new ArrayList<>();final List<Map<String,String>> headers=new ArrayList<>();final List<byte[]> bodies=new ArrayList<>();int block=-1;CountDownLatch entered,release;Exception failNext;Work beforeRequest,afterResponse;
        void reply(String body){replies.add(new Response(200,body,null));}void blockAt(int count){block=count;entered=new CountDownLatch(1);release=new CountDownLatch(1);}synchronized int count(){return urls.size();}
        public Response request(String method,String url,Map<String,String> header,byte[] body) throws Exception {if(beforeRequest!=null)beforeRequest.run();Response result;boolean wait;synchronized(this){urls.add(url);methods.add(method);headers.add(new HashMap<>(header));bodies.add(body);wait=urls.size()==block;if(failNext!=null){Exception failure=failNext;failNext=null;throw failure;}if(replies.isEmpty())throw new AssertionError("Unexpected HTTP request");result=replies.remove();}if(wait){entered.countDown();check(release.await(3,TimeUnit.SECONDS),"fixture timed out");}if(afterResponse!=null)afterResponse.run();return result;}
        Map<String,String> query(int index) throws Exception {Map<String,String> result=new HashMap<>();for(String pair:new URI(urls.get(index)).getRawQuery().split("&")){String[] p=pair.split("=",2);result.put(URLDecoder.decode(p[0],"UTF-8"),URLDecoder.decode(p.length>1?p[1]:"","UTF-8"));}return result;}
    }
}
