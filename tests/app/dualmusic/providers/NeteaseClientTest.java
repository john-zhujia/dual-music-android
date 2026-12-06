package app.dualmusic.providers;

import app.dualmusic.core.HttpTransport;
import app.dualmusic.core.MusicProvider;
import app.dualmusic.core.PlaybackPolicy;
import app.dualmusic.core.SessionStore;
import java.lang.reflect.Constructor;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONObject;

/** Offline request/response contracts; no real accounts or credentials. */
public final class NeteaseClientTest {
    public static void main(String[] args) throws Exception {
        if (args.length > 0 && "--quality-regression".equals(args[0])) {
            highestFullLosslessUsesVerifiedActualGrade();
            fixedHiresStillRejectsLowerActualGrade();
            highestUnknownQualityAndTrialRemainBlocked();
            highestUsesFreshAccountQualityAndPreservesDowngrade();
            System.out.println("Netease quality regression: 4 tests passed");
            return;
        }
        if (args.length > 0 && "--version-regression".equals(args[0])) {
            searchPreservesOnlyExplicitStringVersionMetadata();
            System.out.println("Netease version regression: 1 test passed");
            return;
        }
        searchPreservesAccountAndCatalogQuality();
        searchPreservesOnlyExplicitStringVersionMetadata();
        highestUsesFreshAccountQualityAndPreservesDowngrade();
        highestFullLosslessUsesVerifiedActualGrade();
        fixedHiresStillRejectsLowerActualGrade();
        highestUnknownQualityAndTrialRemainBlocked();
        explicitQualityPreservesTrialAndUnknownMetadata();
        qrAndAccountKeepProviderSessionsIsolated();
        upstreamFailuresDoNotExposeResponseBodies();
        invalidQualityDoesNotMakeNetworkRequest();
        unconfirmedPreviewStateDoesNotBecomeFullSong();
        logoutInvalidatesEveryOutstandingCookieResponse();
        canceledQrCannotRestoreAuthorization();
        newQrInvalidatesOldKeyAndResponse();
        authorizedAccountSwitchInvalidatesOlderOrdinaryRequests();
        System.out.println("NeteaseClientTest: 15 tests passed");
    }

    static void searchPreservesAccountAndCatalogQuality() throws Exception {
        FakeHttp http = new FakeHttp();
        http.add("{\"code\":200,\"result\":{\"songs\":[{\"id\":123,\"name\":\"原版\",\"dt\":223456,\"ar\":[{\"name\":\"歌手\"}],\"al\":{\"name\":\"专辑\",\"picUrl\":\"https://p1.music.126.net/a.jpg\"},\"privilege\":{\"plLevel\":\"hires\",\"maxBrLevel\":\"jymaster\"}}]}}");
        JSONArray results = client(new MemoryStore(), http).search("原版 歌手");
        eq(1, results.length(), "search length");
        JSONObject song = results.getJSONObject(0);
        eq("netease", song.getString("provider"), "source");
        eq("123", song.getString("id"), "stable id");
        eq("歌手", song.getString("artist"), "artist");
        eq("jymaster", song.getString("maxQuality"), "catalog quality retained");
        eq("hires", song.getString("accountQuality"), "account privilege retained");
        eq(223456L, song.getLong("durationMs"), "source duration");
        Request request = http.requests.get(0);
        eq("https://music.163.com/weapi/cloudsearch/pc", request.url, "direct provider HTTPS");
        eq("原版 歌手", request.payload.getString("s"), "search query");
        eq(1, request.payload.getInt("type"), "songs only");
        eq("POST", request.method, "normal weapi method");
        truth(request.encSecKey.matches("[0-9a-f]{256}"), "RSA envelope present");
    }

    static void highestUsesFreshAccountQualityAndPreservesDowngrade() throws Exception {
        FakeHttp http = new FakeHttp();
        http.add("{\"code\":200,\"songs\":[{\"id\":123,\"name\":\"原版\",\"dt\":223456}],\"privileges\":[{\"id\":123,\"plLevel\":\"hires\",\"maxBrLevel\":\"jymaster\"}]}");
        http.add("{\"code\":200,\"data\":[{\"id\":123,\"code\":200,\"url\":\"http://m801.music.126.net/fixture.mp3\",\"level\":\"exhigh\",\"br\":320000,\"type\":\"mp3\",\"time\":223456,\"freeTrialInfo\":null}]}");
        JSONObject song = new JSONObject().put("id", "123").put("provider", "netease")
                .put("maxQuality", "jymaster").put("accountQuality", "exhigh");
        JSONObject media = client(new MemoryStore(), http).resolve(song, "highest");
        eq(2, http.requests.size(), "detail then one URL request; no lower retry");
        eq("https://music.163.com/weapi/v3/song/detail", http.requests.get(0).url, "refresh current account permissions");
        Request request = http.requests.get(1);
        eq("hires", request.payload.getString("level"), "current account's highest supported level");
        truth(!request.payload.has("vipType") && !request.payload.has("fee"), "no fabricated rights");
        eq("hires", media.getString("catalogRequestedQuality"), "record catalog request separately");
        eq("exhigh", media.getString("requestedQuality"), "highest accepts the actual verified grade");
        eq("exhigh", media.getString("quality"), "actual response never relabeled as requested");
        eq(320000L, media.getLong("bitrate"), "real bitrate");
        eq("mp3", media.getString("format"), "real format");
        eq(223456L, media.getLong("durationMs"), "real duration");
        truth(!media.getBoolean("trial"), "not a preview");
        eq("https://m801.music.126.net/fixture.mp3", media.getString("url"), "upgrade NetEase CDN to HTTPS");
    }

    static void searchPreservesOnlyExplicitStringVersionMetadata() throws Exception {
        FakeHttp http = new FakeHttp();
        JSONObject explicit = new JSONObject().put("id", 123).put("name", "同名歌曲")
                .put("version", "Studio").put("versionName", "专辑版").put("versionType", "录音室");
        JSONObject invalid = new JSONObject().put("id", 124).put("name", "同名歌曲")
                .put("version", new JSONObject().put("name", "Live")).put("versionName", 1).put("versionType", true);
        JSONObject missing = new JSONObject().put("id", 125).put("name", "同名歌曲")
                .put("version", "  ").put("versionName", JSONObject.NULL).put("alias", new JSONArray().put("Live"));
        http.add(new JSONObject().put("code", 200).put("result", new JSONObject().put("songs",
                new JSONArray().put(explicit).put(invalid).put(missing))).toString());
        JSONArray songs = client(new MemoryStore(), http).search("同名歌曲");
        for (String field : new String[]{"version", "versionName", "versionType"}) {
            eq(explicit.getString(field), songs.getJSONObject(0).optString(field), "explicit version string retained: " + field);
            truth(!songs.getJSONObject(1).has(field), "non-string version must not become text: " + field);
            truth(!songs.getJSONObject(2).has(field), "missing version must not be guessed from aliases: " + field);
        }
    }

    static void highestFullLosslessUsesVerifiedActualGrade() throws Exception {
        FakeHttp http = new FakeHttp();
        http.add(highestDetail());
        http.add(losslessAudio().toString());
        JSONObject media = client(new MemoryStore(), http).resolve(new JSONObject().put("id", "123"), "highest");
        eq("hires", http.requests.get(1).payload.getString("level"), "request original account highest once");
        eq("hires", media.optString("catalogRequestedQuality"), "catalog expectation retained");
        eq("lossless", media.getString("requestedQuality"), "highest minimum follows verified full lossless response");
        eq("lossless", media.getString("quality"), "actual quality is never renamed");
        truth(media.optString("qualityNotice").contains("无损") && media.optString("qualityNotice").contains("Hi-Res"), "explain returned grade and original expectation");
        PlaybackPolicy.requirePlayable(media, "highest", 240374L);
        eq(2, http.requests.size(), "no lower-grade retry");
    }

    static void fixedHiresStillRejectsLowerActualGrade() throws Exception {
        FakeHttp http = new FakeHttp();
        http.add(losslessAudio().toString());
        JSONObject media = client(new MemoryStore(), http).resolve(new JSONObject().put("id", "123"), "hires");
        eq("hires", media.getString("requestedQuality"), "explicit minimum is retained");
        truth(media.optString("qualityNotice").isEmpty(), "fixed threshold does not promise an automatic fallback");
        try {
            PlaybackPolicy.requirePlayable(media, "hires", 240374L);
            throw new AssertionError("fixed Hi-Res must reject lossless");
        } catch (IllegalArgumentException expected) {
            truth(expected.getMessage().contains("低于"), "explicit floor remains enforced");
        }
    }

    static void highestUnknownQualityAndTrialRemainBlocked() throws Exception {
        for (boolean trial : new boolean[]{false, true}) {
            FakeHttp http = new FakeHttp();
            http.add(highestDetail());
            JSONObject response = losslessAudio();
            JSONObject audio = response.getJSONArray("data").getJSONObject(0);
            if (trial) audio.put("freeTrialInfo", new JSONObject().put("start", 0).put("end", 30));
            else audio.remove("level");
            http.add(response.toString());
            JSONObject media = client(new MemoryStore(), http).resolve(new JSONObject().put("id", "123"), "highest");
            if (!trial) {
                eq("", media.optString("quality"), "FLAC format cannot invent a missing actual grade");
                eq("hires", media.getString("requestedQuality"), "unknown grade does not lower the requested floor");
            }
            try {
                PlaybackPolicy.requirePlayable(media, "highest", 240374L);
                throw new AssertionError("unknown quality and trial must remain rejected");
            } catch (IllegalArgumentException expected) {
                truth(expected.getMessage().contains(trial ? "试听" : "音质"), "existing safety gate remains enforced");
            }
        }
    }

    private static String highestDetail() {
        return "{\"code\":200,\"songs\":[{\"id\":123,\"name\":\"毕业通知\",\"dt\":240374}],\"privileges\":[{\"id\":123,\"plLevel\":\"hires\",\"maxBrLevel\":\"hires\"}]}";
    }

    private static JSONObject losslessAudio() throws Exception {
        return new JSONObject("{\"code\":200,\"data\":[{\"id\":123,\"code\":200,\"url\":\"https://m801.music.126.net/fixture.flac\",\"level\":\"lossless\",\"br\":985551,\"type\":\"flac\",\"time\":240374,\"freeTrialInfo\":null}]}");
    }

    static void explicitQualityPreservesTrialAndUnknownMetadata() throws Exception {
        FakeHttp http = new FakeHttp();
        http.add("{\"code\":200,\"data\":[{\"code\":200,\"url\":\"https://m801.music.126.net/preview\",\"freeTrialInfo\":{\"start\":0,\"end\":30},\"time\":30000}]}");
        JSONObject media = client(new MemoryStore(), http).resolve(new JSONObject().put("id", "123"), "lossless");
        eq("lossless", http.requests.get(0).payload.getString("level"), "honor explicit quality");
        truth(media.getBoolean("trial"), "upstream preview flag retained for playback gate");
        eq("", media.optString("quality"), "unknown actual quality stays unknown");
        eq(0L, media.optLong("bitrate"), "unknown bitrate not invented");
        eq("", media.optString("format"), "flac request does not prove flac response");
        truth(media.getJSONObject("freeTrialInfo").getInt("end") == 30, "preview boundaries retained");
    }

    static void qrAndAccountKeepProviderSessionsIsolated() throws Exception {
        MemoryStore store = new MemoryStore();
        store.put("kugou", "cookies", "kugou-session-fixture");
        FakeHttp http = new FakeHttp();
        http.add("{\"code\":200,\"unikey\":\"qr-fixture\"}", "NMTID=nmt-fixture; Path=/; Domain=.music.163.com", "foreign=bad; Domain=.example.com");
        http.add("{\"code\":802,\"nickname\":\"测试用户\"}");
        http.add("{\"code\":803}", "MUSIC_U=netease-session-fixture; Path=/; Domain=.music.163.com; HttpOnly", "__csrf=csrf-fixture; Path=/");
        http.add("{\"code\":200,\"account\":{\"id\":99},\"profile\":{\"nickname\":\"测试用户\",\"avatarUrl\":\"https://p1.music.126.net/u.jpg\"}}");
        MusicProvider provider = client(store, http);
        JSONObject qr = provider.createQr();
        eq("https://interface.music.163.com/eapi/login/qrcode/unikey", http.requests.get(0).url, "QR uses current native endpoint");
        truth(http.requests.get(0).headers.get("Cookie").contains("appver=3.1.17.204416"), "native QR carries the protocol client version cookie");
        eq("qr-fixture", qr.getString("key"), "QR key");
        eq("https://music.163.com/login?codekey=qr-fixture", qr.getString("url"), "QR URL");
        eq("confirm", provider.pollQr(qr.getString("key")).getString("status"), "QR scanned");
        eq("authorized", provider.pollQr(qr.getString("key")).getString("status"), "QR authorized");
        eq("https://interface.music.163.com/eapi/login/qrcode/client/login", http.requests.get(2).url, "poll uses the same native QR protocol");
        JSONObject account = provider.account();
        truth(account.getBoolean("loggedIn"), "account authenticated");
        eq("测试用户", account.getString("displayName"), "profile normalized");
        Request request = http.requests.get(3);
        String cookie = request.headers.get("Cookie");
        truth(cookie.contains("MUSIC_U=netease-session-fixture"), "own authenticated session forwarded");
        truth(!cookie.contains("foreign=") && !cookie.contains("kugou"), "foreign session not forwarded");
        eq("csrf-fixture", request.payload.getString("csrf_token"), "CSRF matches own cookie");
        provider.logout();
        eq("", store.get("netease", "cookies"), "NetEase session cleared");
        eq("kugou-session-fixture", store.get("kugou", "cookies"), "other platform retained");
    }

    static void upstreamFailuresDoNotExposeResponseBodies() throws Exception {
        FakeHttp http = new FakeHttp();
        http.responses.add(new HttpTransport.Response(403, "private-response-token", Collections.<String,List<String>>emptyMap()));
        try {
            client(new MemoryStore(), http).search("test");
            throw new AssertionError("HTTP 403 must fail");
        } catch (IllegalStateException expected) {
            truth(!expected.getMessage().contains("private-response-token"), "no response-body credential leak");
        }
        FakeHttp denied = new FakeHttp();
        denied.add("{\"code\":200,\"data\":[{\"code\":-110,\"url\":null}]}");
        try {
            client(new MemoryStore(), denied).resolve(new JSONObject().put("id", "123"), "lossless");
            throw new AssertionError("unavailable track must fail");
        } catch (IllegalStateException expected) {
            truth(denied.requests.size() == 1, "do not work around entitlement denial");
        }
    }

    static void invalidQualityDoesNotMakeNetworkRequest() throws Exception {
        FakeHttp http = new FakeHttp();
        try {
            client(new MemoryStore(), http).resolve(new JSONObject().put("id", "123"), "fake-vip");
            throw new AssertionError("unsupported quality must fail");
        } catch (IllegalArgumentException expected) {
            eq(0, http.requests.size(), "bad quality rejected before network");
        }
    }

    static void unconfirmedPreviewStateDoesNotBecomeFullSong() throws Exception {
        String[] trialFields = {"", ",\"freeTrialInfo\":false", ",\"freeTrialInfo\":\"invalid\"", ",\"freeTrialInfo\":[]", ",\"freeTrialInfo\":0"};
        for (String trialField : trialFields) {
            FakeHttp http = new FakeHttp();
            http.add("{\"code\":200,\"data\":[{\"code\":200,\"url\":\"https://m801.music.126.net/unknown\",\"level\":\"lossless\",\"type\":\"flac\"" + trialField + "}]}");
            JSONObject media = client(new MemoryStore(), http).resolve(new JSONObject().put("id", "123"), "lossless");
            truth(media.has("trial") && media.isNull("trial"), "missing/invalid preview metadata must remain unknown");
            truth(media.optLong("durationMs", 0) == 0, "missing duration stays unknown");
            try {
                PlaybackPolicy.requirePlayable(media, "lossless", 200000L);
                throw new AssertionError("unknown preview and duration must be rejected by playback gate");
            } catch (IllegalArgumentException expected) { /* Fail closed. */ }
        }
        FakeHttp explicitNull = new FakeHttp();
        explicitNull.add("{\"code\":200,\"data\":[{\"code\":200,\"url\":\"https://m801.music.126.net/full\",\"level\":\"lossless\",\"type\":\"flac\",\"freeTrialInfo\":null}]}");
        JSONObject full = client(new MemoryStore(), explicitNull).resolve(new JSONObject().put("id", "123"), "lossless");
        eq(Boolean.FALSE, full.get("trial"), "explicit platform null means no preview");
    }

    static void logoutInvalidatesEveryOutstandingCookieResponse() throws Exception {
        String[] paths = {"/cloudsearch/pc", "/w/nuser/account/get", "/song/enhance/player/url/v1"};
        String[] bodies = {"{\"code\":200,\"result\":{\"songs\":[]}}", "{\"code\":200,\"account\":null}",
                "{\"code\":200,\"data\":[{\"code\":200,\"url\":\"https://m801.music.126.net/full\",\"freeTrialInfo\":null}]}"};
        for (int i = 0; i < paths.length; i++) {
            MemoryStore store = new MemoryStore();
            store.put("kugou", "cookies", "other-provider-fixture");
            BlockingHttp http = new BlockingHttp(paths[i]);
            http.delegate.add(bodies[i], "MUSIC_U=late-fixture; Domain=.music.163.com; Path=/");
            MusicProvider provider = client(store, http);
            final int operation = i;
            AtomicReference<Throwable> error = new AtomicReference<>();
            Thread pending = start(error, () -> {
                if (operation == 0) provider.search("fixture");
                else if (operation == 1) provider.account();
                else provider.resolve(new JSONObject().put("id", "123"), "lossless");
            });
            try {
                truth(http.started.await(3, TimeUnit.SECONDS), "request entered transport");
                completesWhileNetworkBlocked(provider::logout);
            } finally { http.release.countDown(); }
            pending.join(3000);
            truth(!pending.isAlive(), "pending response finished");
            eq("", store.get("netease", "cookies"), "late response after logout cannot restore credentials");
            truth(error.get() instanceof IllegalStateException, "stale request reports cancellation");
            eq("other-provider-fixture", store.get("kugou", "cookies"), "other provider retained");
        }
    }

    static void canceledQrCannotRestoreAuthorization() throws Exception {
        MemoryStore store = new MemoryStore();
        BlockingHttp http = new BlockingHttp("/login/qrcode/client/login");
        http.delegate.add("{\"code\":200,\"unikey\":\"cancel-fixture\"}");
        http.delegate.add("{\"code\":803}", "MUSIC_U=late-authorized-fixture; Domain=.music.163.com; Path=/");
        MusicProvider provider = client(store, http);
        String key = provider.createQr().getString("key");
        AtomicReference<Throwable> error = new AtomicReference<>();
        Thread pending = start(error, () -> provider.pollQr(key));
        try {
            truth(http.started.await(3, TimeUnit.SECONDS), "QR poll entered transport");
            completesWhileNetworkBlocked(provider::cancelPendingLogin);
        } finally { http.release.countDown(); }
        pending.join(3000);
        eq("", store.get("netease", "cookies"), "cancelled QR cannot save late authorization");
        truth(error.get() instanceof IllegalStateException, "old authorization rejected");
        int requests = http.delegate.requests.size();
        try { provider.pollQr(key); throw new AssertionError("cancelled QR key accepted"); }
        catch (IllegalStateException expected) { eq(requests, http.delegate.requests.size(), "cancelled key rejected before network"); }
    }

    static void newQrInvalidatesOldKeyAndResponse() throws Exception {
        MemoryStore store = new MemoryStore();
        BlockingHttp http = new BlockingHttp("/login/qrcode/client/login");
        http.delegate.add("{\"code\":200,\"unikey\":\"old-fixture\"}");
        http.delegate.add("{\"code\":803}", "MUSIC_U=old-authorized-fixture; Domain=.music.163.com; Path=/");
        http.delegate.add("{\"code\":200,\"unikey\":\"new-fixture\"}");
        MusicProvider provider = client(store, http);
        String oldKey = provider.createQr().getString("key");
        AtomicReference<Throwable> error = new AtomicReference<>();
        Thread pending = start(error, () -> provider.pollQr(oldKey));
        try {
            truth(http.started.await(3, TimeUnit.SECONDS), "old QR poll entered transport");
            eq("new-fixture", provider.createQr().getString("key"), "new QR created before old poll finishes");
        } finally { http.release.countDown(); }
        pending.join(3000);
        eq("", store.get("netease", "cookies"), "superseded QR response cannot persist credentials");
        truth(error.get() instanceof IllegalStateException, "superseded authorization rejected");
        int requests = http.delegate.requests.size();
        try { provider.pollQr(oldKey); throw new AssertionError("superseded key accepted"); }
        catch (IllegalStateException expected) { eq(requests, http.delegate.requests.size(), "superseded key rejected before network"); }
    }

    static void authorizedAccountSwitchInvalidatesOlderOrdinaryRequests() throws Exception {
        String[] paths = {"/w/nuser/account/get", "/cloudsearch/pc"};
        String[] bodies = {"{\"code\":200,\"account\":null}", "{\"code\":200,\"result\":{\"songs\":[]}}"};
        for (int i = 0; i < paths.length; i++) {
            MemoryStore store = new MemoryStore();
            BlockingHttp http = new BlockingHttp(paths[i]);
            http.delegate.add("{\"code\":200,\"unikey\":\"switch-fixture\"}");
            http.delegate.add(bodies[i], "MUSIC_U=old-account-fixture; Domain=.music.163.com; Path=/");
            http.delegate.add("{\"code\":803}", "MUSIC_U=new-account-fixture; Domain=.music.163.com; Path=/");
            MusicProvider provider = client(store, http);
            String key = provider.createQr().getString("key");
            AtomicReference<Throwable> error = new AtomicReference<>();
            final int operation = i;
            Thread pending = start(error, () -> { if (operation == 0) provider.account(); else provider.search("fixture"); });
            try {
                truth(http.started.await(3, TimeUnit.SECONDS), "older ordinary request entered transport");
                eq("authorized", provider.pollQr(key).getString("status"), "new account authorized before older response");
            } finally { http.release.countDown(); }
            pending.join(3000);
            truth(!pending.isAlive(), "older ordinary request finished");
            JSONObject jar = new JSONObject(store.get("netease", "cookies"));
            truth("new-account-fixture".equals(jar.getJSONObject("MUSIC_U").optString("value")), "older ordinary response cannot overwrite newly authorized account");
            truth(error.get() instanceof IllegalStateException, "older account operation is stale after authorization");
            int requests = http.delegate.requests.size();
            try { provider.pollQr(key); throw new AssertionError("completed login key must be consumed"); }
            catch (IllegalStateException expected) { eq(requests, http.delegate.requests.size(), "completed login key rejected before network"); }
        }
    }

    interface CheckedAction { void run() throws Exception; }

    static Thread start(AtomicReference<Throwable> error, CheckedAction action) {
        Thread worker = new Thread(() -> { try { action.run(); } catch (Throwable failure) { error.set(failure); } });
        worker.setDaemon(true);
        worker.start();
        return worker;
    }

    static void completesWhileNetworkBlocked(CheckedAction action) throws Exception {
        AtomicReference<Throwable> error = new AtomicReference<>();
        Thread worker = start(error, action);
        worker.join(1000);
        truth(!worker.isAlive(), "session invalidation must not wait for network");
        if (error.get() != null) throw new AssertionError("session invalidation failed", error.get());
    }

    static MusicProvider client(SessionStore store, HttpTransport http) throws Exception {
        Class<?> type;
        try { type = Class.forName("app.dualmusic.providers.NeteaseClient"); }
        catch (ClassNotFoundException missing) { throw new AssertionError("NetEase provider implementation is missing", missing); }
        Constructor<?> constructor = type.getDeclaredConstructor(SessionStore.class, HttpTransport.class, SecureRandom.class);
        constructor.setAccessible(true);
        return (MusicProvider) constructor.newInstance(store, http, new SecureRandom() {
            @Override public int nextInt(int bound) { return 0; }
        });
    }

    static JSONObject decrypt(String url, byte[] body) throws Exception {
        String form = new String(body, StandardCharsets.UTF_8);
        Map<String,String> fields = new HashMap<>();
        for (String part : form.split("&")) {
            String[] item = part.split("=", 2);
            fields.put(item[0], URLDecoder.decode(item.length > 1 ? item[1] : "", "UTF-8"));
        }
        if (url.contains("/eapi/")) {
            String hex = fields.get("params");
            byte[] bytes = new byte[hex.length() / 2];
            for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
            Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec("e82ckenh8dichen8".getBytes(StandardCharsets.UTF_8), "AES"));
            String envelope = new String(cipher.doFinal(bytes), StandardCharsets.UTF_8);
            String[] parts = envelope.split("-36cd479b6b5-", -1);
            eq(3, parts.length, "EAPI envelope");
            eq("/api/" + url.substring(url.indexOf("/eapi/") + 6), parts[0], "signed path matches endpoint");
            byte[] digest = MessageDigest.getInstance("MD5").digest(("nobody" + parts[0] + "use" + parts[1] + "md5forencrypt").getBytes(StandardCharsets.UTF_8));
            StringBuilder expected = new StringBuilder();
            for (byte value : digest) expected.append(String.format("%02x", value & 255));
            eq(expected.toString(), parts[2], "EAPI payload digest");
            return new JSONObject(parts[1]);
        }
        String middle = decryptAes(fields.get("params"), "aaaaaaaaaaaaaaaa");
        return new JSONObject(decryptAes(middle, "0CoJUm6Qyw8W8jud"));
    }

    static String decryptAes(String value, String key) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "AES"),
                new IvParameterSpec("0102030405060708".getBytes(StandardCharsets.UTF_8)));
        return new String(cipher.doFinal(Base64.getDecoder().decode(value)), StandardCharsets.UTF_8);
    }

    static final class MemoryStore implements SessionStore {
        final Map<String,String> values = new ConcurrentHashMap<>();
        public String get(String provider, String key) { String value = values.get(provider + ":" + key); return value == null ? "" : value; }
        public void put(String provider, String key, String value) { values.put(provider + ":" + key, value); }
        public void clear(String provider) { values.keySet().removeIf(key -> key.startsWith(provider + ":")); }
    }

    static final class Request {
        String method, url, encSecKey;
        Map<String,String> headers;
        JSONObject payload;
    }

    static final class FakeHttp implements HttpTransport {
        final ArrayDeque<Response> responses = new ArrayDeque<>();
        final List<Request> requests = new ArrayList<>();
        void add(String body, String... cookies) {
            Map<String,List<String>> headers = new HashMap<>();
            if (cookies.length > 0) headers.put("Set-Cookie", Arrays.asList(cookies));
            responses.add(new Response(200, body, headers));
        }
        public Response request(String method, String url, Map<String,String> headers, byte[] body) throws Exception {
            Request request = new Request();
            request.method = method; request.url = url; request.headers = headers;
            request.payload = decrypt(url, body);
            for (String part : new String(body, StandardCharsets.UTF_8).split("&")) {
                if (part.startsWith("encSecKey=")) request.encSecKey = part.substring("encSecKey=".length());
            }
            requests.add(request);
            if (responses.isEmpty()) throw new AssertionError("unexpected network request");
            return responses.remove();
        }
    }

    static final class BlockingHttp implements HttpTransport {
        final FakeHttp delegate = new FakeHttp();
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final String suffix;
        boolean blocked;
        BlockingHttp(String suffix) { this.suffix = suffix; }
        public Response request(String method, String url, Map<String,String> headers, byte[] body) throws Exception {
            Response response;
            boolean block;
            synchronized (this) {
                response = delegate.request(method, url, headers, body);
                block = !blocked && url.endsWith(suffix);
                if (block) blocked = true;
            }
            if (block) { started.countDown(); if (!release.await(5, TimeUnit.SECONDS)) throw new AssertionError("test network gate timeout"); }
            return response;
        }
    }

    static void truth(boolean value, String message) { if (!value) throw new AssertionError(message); }
    static void eq(Object expected, Object actual, String message) {
        if (!expected.equals(actual)) throw new AssertionError(message + ": expected " + expected + ", got " + actual);
    }
}
