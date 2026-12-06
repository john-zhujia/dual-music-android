package app.dualmusic.providers;

import app.dualmusic.core.HttpTransport;
import app.dualmusic.core.SessionStore;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.URLDecoder;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/** Offline protocol contracts only: never contacts a real account or reward service. */
public final class ConceptDailyVipTest {
    private static int passed;
    public static void main(String[] args) throws Exception {
        publicOperationsExist();
        claimUsesOnlyShanghaiTodayAndConceptSession();
        noSessionMeansNoRequests();
        unconfirmedNeverClaimsSuccess();
        explicitFailuresAreSafeAndNeverRetried();
        statusIsReadOnlyAndConservative();
        concurrentClaimIsRejectedWithoutWaitingForNetwork();
        logoutDiscardsLateClaimAndDoesNotBlock();
        changedAccountDiscardsLateStatus();
        staleAuthorizationCannotOverwriteClaimRefresh();
        playbackDenialDoesNotClaimReward();
        accountAndSearchNeverClaimReward();
        failedClaimReleasesInFlightGuard();
        acceptedClaimSurvivesBenefitRecordWriteFailure();
        System.out.println("PASS ConceptDailyVipTest: " + passed + " scenarios");
    }
    private static void publicOperationsExist() throws Exception {
        operation("claimTodayVip");operation("dailyVipStatus");
        for(Method method:KugouConceptClient.class.getMethods())
            if(method.getName().equals("claimTodayVip"))check(method.getParameterTypes().length==0,"arbitrary claim dates are not public API");
        passed++;
    }
    private static void claimUsesOnlyShanghaiTodayAndConceptSession() throws Exception {
        Fixture f=logged();f.store.put(f.client.id(),"auth","old-derived-auth");
        f.http.reply("{\"status\":1,\"error_code\":0,\"data\":{\"token\":\"do-not-leak\"}}");
        TimeZone old=TimeZone.getDefault();JSONObject result;
        try{TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Honolulu"));result=call(f,"claimTodayVip");}
        finally{TimeZone.setDefault(old);}
        Map<String,String> p=f.http.query(0);
        check(f.http.urls.get(0).startsWith("https://gateway.kugou.com/youth/v1/recharge/receive_vip_listen_song?"),"exact normal claim endpoint");
        check("POST".equals(f.http.methods.get(0)),"claim is POST");
        check("application/x-www-form-urlencoded".equals(f.http.headers.get(0).get("Content-Type")),"form content type");
        check(f.http.bodies.get(0)!=null&&f.http.bodies.get(0).length==0,"empty form body");
        check("90139".equals(p.get("source_id")),"source id");
        check(LocalDate.now(ZoneId.of("Asia/Shanghai")).toString().equals(p.get("receive_day")),"Shanghai today independent of device zone");
        check("3116".equals(p.get("appid"))&&"own-token".equals(p.get("token"))&&"42".equals(p.get("userid")),"own Concept session");
        check(p.get("signature")!=null&&!p.get("signature").isEmpty(),"existing signed protocol");
        check("accepted".equals(result.optString("claimStatus")),"explicit successful response accepted");
        check(p.get("receive_day").equals(result.optString("date")),"reported date is requested date");
        check(!result.toString().contains("do-not-leak")&&!result.toString().contains("own-token"),"normalized result excludes secrets");
        check("".equals(f.store.get(f.client.id(),"auth")),"successful claim invalidates derived authorization");
        check(f.http.count()==1,"single claim, no speculative account query");passed++;
    }
    private static void noSessionMeansNoRequests() throws Exception {
        Fixture f=new Fixture();expectFailure(()->call(f,"claimTodayVip"),"登录");expectFailure(()->call(f,"dailyVipStatus"),"登录");
        check(f.http.count()==0,"unauthenticated operation never sends HTTP");passed++;
    }
    private static void unconfirmedNeverClaimsSuccess() throws Exception {
        for(String body:new String[]{"{}","{\"data\":{\"is_vip\":1}}","{\"status\":2}","{\"status\":true}","{\"status\":\"success\"}","{\"status\":1,\"error_code\":\"unknown\"}","{\"status\":1.5}"}){
            Fixture f=logged();f.store.put(f.client.id(),"auth","keep-auth");f.http.reply(body);JSONObject result=call(f,"claimTodayVip");
            check("unconfirmed".equals(result.optString("claimStatus")),"unknown response not accepted: "+body);
            check("keep-auth".equals(f.store.get(f.client.id(),"auth")),"unknown response preserves auth");check(f.http.count()==1,"unknown response no retry");
        }passed++;
    }
    private static void explicitFailuresAreSafeAndNeverRetried() throws Exception {
        for(String body:new String[]{"{\"status\":0,\"error_code\":20010,\"error\":\"token=secret https://bad.invalid\"}","{\"status\":1,\"code\":401}","{\"status\":0}","{\"status\":1,\"data\":{\"status\":0}}","{\"status\":1,\"data\":{\"error_code\":20010}}"}){
            Fixture f=logged();f.store.put(f.client.id(),"auth","keep-auth");f.http.reply(body);expectFailure(()->call(f,"claimTodayVip"),"酷狗概念版");
            check(f.http.count()==1,"business denial no retry");check("keep-auth".equals(f.store.get(f.client.id(),"auth")),"denial preserves auth");
        }
        Fixture unauthorized=logged();unauthorized.http.responses.add(new HttpTransport.Response(401,"token=secret",null));expectFailure(()->call(unauthorized,"claimTodayVip"),"401");check(unauthorized.http.count()==1,"HTTP denial no retry");
        Fixture challenge=logged();Map<String,List<String>> headers=new HashMap<>();headers.put("ssa-code",Collections.singletonList("challenge"));challenge.http.responses.add(new HttpTransport.Response(200,"{}",headers));expectFailure(()->call(challenge,"claimTodayVip"),"验证");check(challenge.http.count()==1,"challenge no retry");
        Fixture network=logged();network.http.failNext=new Exception("own-token https://example.invalid/?token=secret");expectFailure(()->call(network,"claimTodayVip"),"网络");check(network.http.count()==1,"network failure no retry");
        Fixture malformed=logged();malformed.http.reply("<html>token=secret</html>");expectFailure(()->call(malformed,"claimTodayVip"),"识别");passed++;
    }
    private static void statusIsReadOnlyAndConservative() throws Exception {
        Fixture f=logged();f.store.put(f.client.id(),"auth","keep-auth");f.http.reply("{\"status\":1,\"data\":{\"is_vip\":1,\"vip_type\":9,\"vip_token\":\"do-not-leak\"}}");
        JSONObject result=call(f,"dailyVipStatus");Map<String,String> p=f.http.query(0);
        check(f.http.urls.get(0).startsWith("https://kugouvip.kugou.com/v1/get_union_vip?"),"status official endpoint");
        check("GET".equals(f.http.methods.get(0))&&f.http.bodies.get(0)==null,"status GET has no body");
        check("concept".equals(p.get("busi_type"))&&"dvip,qvip".equals(p.get("opt_product_types"))&&"svip".equals(p.get("product_type")),"concept product query");
        check(result.optBoolean("querySucceeded")&&"unconfirmed".equals(result.optString("membershipStatus")),"endpoint success does not imply active membership");
        check(!result.toString().contains("do-not-leak"),"raw membership response not exposed");
        check("".equals(f.store.get(f.client.id(),"auth")),"confirmed status refresh clears derived auth");
        check(f.http.count()==1&&!f.http.urls.get(0).contains("receive_vip"),"refresh does not claim");
        f.store.put(f.client.id(),"auth","keep-unknown-auth");f.http.reply("{}");check(!call(f,"dailyVipStatus").optBoolean("querySucceeded"),"missing status unconfirmed");check("keep-unknown-auth".equals(f.store.get(f.client.id(),"auth")),"unknown status preserves auth");passed++;
    }
    private static void concurrentClaimIsRejectedWithoutWaitingForNetwork() throws Exception {
        Fixture f=logged();f.http.reply("{\"status\":1}");f.http.blockAt(1);AtomicReference<Throwable> firstFailure=new AtomicReference<>();Thread first=worker(()->call(f,"claimTodayVip"),firstFailure);first.start();check(f.http.entered.await(2,TimeUnit.SECONDS),"claim started");
        try{expectFailure(()->call(f,"claimTodayVip"),"正在");check(f.http.count()==1,"second claim not sent");}finally{f.http.release.countDown();first.join(2000);}
        check(firstFailure.get()==null,"original claim succeeds");f.http.reply("{\"status\":1}");call(f,"claimTodayVip");check(f.http.count()==2,"mutex released after completion");passed++;
    }
    private static void logoutDiscardsLateClaimAndDoesNotBlock() throws Exception {
        Fixture f=logged();f.http.reply("{\"status\":1}");f.http.blockAt(1);AtomicReference<Throwable> failure=new AtomicReference<>();Thread request=worker(()->call(f,"claimTodayVip"),failure);request.start();check(f.http.entered.await(2,TimeUnit.SECONDS),"claim started");
        CountDownLatch loggedOut=new CountDownLatch(1);Thread logout=new Thread(()->{f.client.logout();loggedOut.countDown();});logout.start();
        try{check(loggedOut.await(500,TimeUnit.MILLISECONDS),"logout not held by network");}finally{f.http.release.countDown();request.join(2000);logout.join(1000);}
        check(failure.get()!=null,"late result discarded");check(f.store.get(f.client.id(),"auth")==null,"late result cannot recreate session");passed++;
    }
    private static void changedAccountDiscardsLateStatus() throws Exception {
        Fixture f=logged();f.http.reply("{\"status\":1}");f.http.blockAt(1);AtomicReference<Throwable> failure=new AtomicReference<>();Thread request=worker(()->call(f,"dailyVipStatus"),failure);request.start();check(f.http.entered.await(2,TimeUnit.SECONDS),"status started");
        f.client.cancelPendingLogin();f.http.release.countDown();request.join(2000);check(failure.get()!=null,"account epoch invalidates status response");passed++;
    }
    private static void staleAuthorizationCannotOverwriteClaimRefresh() throws Exception {
        Fixture f=logged();f.http.reply("{\"status\":1,\"url\":[]}");f.http.reply("{\"status\":1,\"data\":{\"auth\":\"old-derived\"}}");f.http.reply("{\"status\":1}");f.http.blockAt(2);
        AtomicReference<Throwable> failure=new AtomicReference<>();Thread playback=worker(()->f.client.resolve(track(),"high"),failure);playback.start();check(f.http.entered.await(2,TimeUnit.SECONDS),"old auth request started");
        try{check("accepted".equals(call(f,"claimTodayVip").optString("claimStatus")),"claim succeeded during auth request");}finally{f.http.release.countDown();playback.join(2000);}
        check(failure.get()!=null,"stale authorization request canceled");check("".equals(f.store.get(f.client.id(),"auth")),"old auth not stored after entitlement refresh");check(f.http.count()==3,"stale authorization no further HTTP");passed++;
    }
    private static void playbackDenialDoesNotClaimReward() throws Exception {
        Fixture f=logged();f.http.reply("{\"status\":0,\"error_code\":20010}");expectFailure(()->f.client.resolve(track(),"high"),"20010");
        check(f.http.count()==1&&!f.http.urls.get(0).contains("receive_vip"),"playback cannot claim implicitly");passed++;
    }
    private static void accountAndSearchNeverClaimReward() throws Exception {
        Fixture f=logged();f.http.reply("{\"status\":1,\"data\":{\"nickname\":\"fixture\",\"vip_type\":0}}");f.client.account();
        f.http.reply("{\"status\":1,\"data\":{\"lists\":[]}}");f.client.search("fixture");
        check(f.http.count()==2,"only account and search requests");
        for(String url:f.http.urls)check(!url.contains("receive_vip")&&!url.contains("listen_song"),"account/search never claim or report listening");passed++;
    }
    private static void failedClaimReleasesInFlightGuard() throws Exception {
        Fixture f=logged();f.http.reply("{\"status\":0,\"error_code\":20010}");expectFailure(()->call(f,"claimTodayVip"),"20010");
        f.http.reply("{\"status\":1}");check("accepted".equals(call(f,"claimTodayVip").optString("claimStatus")),"later user action works after denied request");
        check(f.http.count()==2,"two explicit actions, no automatic retry");passed++;
    }
    private static void acceptedClaimSurvivesBenefitRecordWriteFailure() throws Exception {
        Fixture f=logged();f.store.put(f.client.id(),"auth","old-derived");f.store.failBenefits=true;f.http.reply("{\"status\":1}");
        JSONObject result=call(f,"claimTodayVip");check("accepted".equals(result.optString("claimStatus")),"local benefit-record failure cannot hide server acceptance");
        check(result.optString("message").contains("本地"),"local persistence caveat disclosed");check("".equals(f.store.get(f.client.id(),"auth")),"normal auth refreshed despite independent record failure");check(f.http.count()==1,"no retry after server acceptance");passed++;
    }
    private static Method operation(String name) {
        try{return KugouConceptClient.class.getMethod(name);}
        catch(NoSuchMethodException e){throw new AssertionError("Missing explicit daily VIP operation: "+name);}
    }
    private static JSONObject call(Fixture f,String name) throws Exception {
        try{return (JSONObject)operation(name).invoke(f.client);}
        catch(InvocationTargetException e){if(e.getCause() instanceof Exception)throw (Exception)e.getCause();throw new AssertionError(e.getCause());}
    }
    private interface Work {void run() throws Exception;}
    private static Thread worker(Work work,AtomicReference<Throwable> failure){return new Thread(()->{try{work.run();}catch(Throwable e){failure.set(e);}},"daily-vip-fixture");}
    private static void expectFailure(Work work,String expected) throws Exception {
        try{work.run();}catch(Exception e){String message=e.getMessage();check(message!=null&&message.contains(expected),"expected safe failure: "+expected);check(!message.contains("secret")&&!message.contains("own-token")&&!message.contains("https://"),"failure omits upstream secrets");return;}
        throw new AssertionError("Expected failure: "+expected);
    }
    private static JSONObject track(){return new JSONObject("{\"provider\":\"kugou-concept\",\"id\":\"abcdef0123456789abcdef0123456789\",\"albumAudioId\":\"34\",\"maxQuality\":\"high\",\"durationMs\":205000}");}
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private static Fixture logged(){Fixture f=new Fixture();f.store.put(f.client.id(),"token","own-token");f.store.put(f.client.id(),"userid","42");f.store.put(f.client.id(),"dfid","real-fixture");return f;}
    private static final class Fixture {final Store store=new Store();final FakeHttp http=new FakeHttp();final KugouConceptClient client=new KugouConceptClient(store,http);}
    private static final class Store implements SessionStore {
        final Map<String,String> data=new HashMap<>();
        boolean failBenefits;
        public synchronized String get(String provider,String key){return data.get(provider+":"+key);}
        public synchronized void put(String provider,String key,String value){if(failBenefits&&provider.equals("kugou-concept-benefits"))throw new IllegalStateException("无法保存本地福利状态");data.put(provider+":"+key,value);}
        public synchronized void clear(String provider){data.keySet().removeIf(k->k.startsWith(provider+":"));}
    }
    private static final class FakeHttp implements HttpTransport {
        final ArrayDeque<Response> responses=new ArrayDeque<>();final List<String> urls=new ArrayList<>(),methods=new ArrayList<>();final List<Map<String,String>> headers=new ArrayList<>();final List<byte[]> bodies=new ArrayList<>();
        CountDownLatch entered,release;int block=-1;Exception failNext;
        synchronized int count(){return urls.size();}
        void reply(String body){responses.add(new Response(200,body,null));}
        void blockAt(int request){block=request;entered=new CountDownLatch(1);release=new CountDownLatch(1);}
        public Response request(String method,String url,Map<String,String> h,byte[] body) throws Exception {
            Response result;boolean wait;
            synchronized(this){urls.add(url);methods.add(method);headers.add(new HashMap<>(h));bodies.add(body);wait=urls.size()==block;if(failNext!=null){Exception e=failNext;failNext=null;throw e;}if(responses.isEmpty())throw new AssertionError("Unexpected HTTP request");result=responses.remove();}
            if(wait){entered.countDown();check(release.await(3,TimeUnit.SECONDS),"fixture release timed out");}return result;
        }
        Map<String,String> query(int index) throws Exception {Map<String,String> result=new HashMap<>();for(String pair:new URI(urls.get(index)).getRawQuery().split("&")){String[] p=pair.split("=",2);result.put(URLDecoder.decode(p[0],"UTF-8"),URLDecoder.decode(p.length>1?p[1]:"","UTF-8"));}return result;}
    }
}
