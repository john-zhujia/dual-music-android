package app.dualmusic.providers;

import app.dualmusic.core.HttpTransport;
import app.dualmusic.core.SessionStore;
import java.net.URI;
import java.net.URLDecoder;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

public final class KugouConceptClientTest {
    private static int passed;
    public static void main(String[] args) throws Exception {
        if(args.length>0&&"--smoke".equals(args[0])){publicEndpointSmoke();return;}
        if(args.length>0&&"--version-regression".equals(args[0])){
            searchPreservesOnlyExplicitStringVersionMetadata();
            System.out.println("Kugou version regression: "+passed+" passed");return;
        }
        if(args.length>0&&"--standard-regression".equals(args[0])){
            standardGradeNeedsAllReturnedResourceEvidence();standardGradeRejectsMissingOrContradictoryEvidence();
            System.out.println("Kugou standard regression: "+passed+" passed");return;
        }
        if(args.length>0&&"--quality-regression".equals(args[0])){
            realConceptZeroGradeUsesExactReturnedResourceHash();resourceHashDoesNotUpgradeExplicitOrLowerQuality();
            unknownOrAmbiguousResourceHashRemainsConservative();validQualityFieldIsNotHiddenByZeroPlaceholder();
            highestUsesVerifiedActualGradeWithoutChangingFixedFloor();
            standardGradeNeedsAllReturnedResourceEvidence();
            standardGradeRejectsMissingOrContradictoryEvidence();
            highestUnknownGradeAndTrialRemainBlocked();
            System.out.println("Kugou quality regression: "+passed+" passed");return;
        }
        if(args.length>0&&"--favorite-regression".equals(args[0])){
            highestLegacyFavoriteRefreshesMissingGradeProof();highestLegacyFavoriteRejectsUnknownCatalog();
            fixedLegacyFavoriteRefreshesUnverifiableResponse();fixedLegacyFavoriteKeepsRequestedFloor();
            legacyFavoriteRefreshCannotContinueAfterLogout();completeGradeProofDoesNotRefreshCatalog();
            System.out.println("Kugou favorite regression: "+passed+" passed");return;
        }
        int failed = 0;
        Work[] tests = {KugouConceptClientTest::qrUsesConceptIdentity, KugouConceptClientTest::qrStatusesAndIsolatedSessions,
            KugouConceptClientTest::searchNormalizesMetadata, KugouConceptClientTest::accountDoesNotExposeCredentials,
            KugouConceptClientTest::searchPreservesOnlyExplicitStringVersionMetadata,
            KugouConceptClientTest::resolvePreservesActualQualityAndPreview, KugouConceptClientTest::unknownPreviewRemainsUnknown,
            KugouConceptClientTest::rejectsEncryptedMusic, KugouConceptClientTest::deniedMusicDoesNotTryPrivilegeChanges,
            KugouConceptClientTest::verificationStopsWithoutSyntheticFingerprint, KugouConceptClientTest::invalidQualityStopsBeforeNetwork,
            KugouConceptClientTest::emptySearchDoesNotCallNetwork, KugouConceptClientTest::deviceRegistrationPrecedesSearch,
            KugouConceptClientTest::registrationResponseDecryptsProtocolEnvelope,
            KugouConceptClientTest::newConceptAuthorizationKeepsRequestedQuality,
            KugouConceptClientTest::newAccountDiscardsOldAccountAuthorization,
            KugouConceptClientTest::uiQualityAliasesMapToConceptValues,
            KugouConceptClientTest::flacExtensionDoesNotProveActualQuality,
            KugouConceptClientTest::oldQrResponseCannotRestoreAfterLogout,
            KugouConceptClientTest::oldQrResponseCannotRestoreAfterCancel,
            KugouConceptClientTest::newQrSupersedesOldPendingResponse,
            KugouConceptClientTest::oldAccountAuthCannotRestoreAfterLogout,
            KugouConceptClientTest::oldRegistrationCannotRestoreAfterLogout,
            KugouConceptClientTest::oldQrCreationCannotSurviveLogout,
            KugouConceptClientTest::prefersHttpsCandidateOverFirstHttpAddress,
            KugouConceptClientTest::usesOfficialHttpsBackupAddress,
            KugouConceptClientTest::upgradesSameMediaHostAfterByteRangeVerification,
            KugouConceptClientTest::triesOtherMediaCandidateAfterFailedHttpsProbe,
            KugouConceptClientTest::refusesUnverifiedHttpsUpgrade,
            KugouConceptClientTest::doesNotProbePrivateOrCredentialBearingAddresses,
            KugouConceptClientTest::encryptedHttpMediaStopsBeforeProbe,
            KugouConceptClientTest::publicLyricsDoesNotRequireAccountOrDeviceRegistration,
            KugouConceptClientTest::explicitHttpDefaultPortUsesHttpsDefaultPort,
            KugouConceptClientTest::mediaUpgradeTriesAtMostThreeCandidates,
            KugouConceptClientTest::mediaUpgradeStopsAfterTotalTimeBudget,
            KugouConceptClientTest::cancelledResolutionDoesNotStartOrContinueMediaProbes,
            KugouConceptClientTest::usesOriginalOfficialYouthMediaAfterTlsFailure,
            KugouConceptClientTest::httpFallbackDoesNotIncludeOtherHostsOrNonMediaPaths,
            KugouConceptClientTest::cancelledProbeCannotReturnOfficialHttpFallback,
            KugouConceptClientTest::realConceptZeroGradeUsesExactReturnedResourceHash,
            KugouConceptClientTest::resourceHashDoesNotUpgradeExplicitOrLowerQuality,
            KugouConceptClientTest::unknownOrAmbiguousResourceHashRemainsConservative,
            KugouConceptClientTest::validQualityFieldIsNotHiddenByZeroPlaceholder,
            KugouConceptClientTest::highestUsesVerifiedActualGradeWithoutChangingFixedFloor,
            KugouConceptClientTest::highestTriesAuthorizedLowerGrades,
            KugouConceptClientTest::cloudLikeStandardEncodings,
            KugouConceptClientTest::standardGradeNeedsAllReturnedResourceEvidence,
            KugouConceptClientTest::standardGradeRejectsMissingOrContradictoryEvidence,
            KugouConceptClientTest::highestUnknownGradeAndTrialRemainBlocked,
            KugouConceptClientTest::highestLegacyFavoriteRefreshesMissingGradeProof,
            KugouConceptClientTest::highestLegacyFavoriteRejectsUnknownCatalog,
            KugouConceptClientTest::fixedLegacyFavoriteRefreshesUnverifiableResponse,
            KugouConceptClientTest::fixedLegacyFavoriteKeepsRequestedFloor,
            KugouConceptClientTest::legacyFavoriteRefreshCannotContinueAfterLogout,
            KugouConceptClientTest::completeGradeProofDoesNotRefreshCatalog};
        for (Work test : tests) {
            try { test.run(); } catch (Throwable failure) { failed++; System.out.println("FAIL: " + failure); }
        }
        System.out.println("KugouConceptClientTest: " + passed + " passed");
        if (failed > 0) throw new AssertionError(failed + " provider behavior tests failed");
    }

    private static void qrUsesConceptIdentity() throws Exception {
        Fixture f = new Fixture();
        f.store.put("netease", "token", "other-platform-secret");
        f.http.reply("{\"status\":1,\"data\":{\"qrcode\":\"qr-fixture\"}}");
        JSONObject qr = f.client.createQr();
        check("qr-fixture".equals(qr.getString("key")), "QR key");
        check(qr.getString("url").contains("qrcode=qr-fixture"), "QR scan URL");
        Map<String,String> p = f.http.lastQuery();
        check(p.get("qrcode_txt").contains("appid=3116"), "concept app ID in QR text");
        check(!f.http.lastUrl.contains("other-platform-secret"), "foreign session absent");
        check(f.http.lastUrl.startsWith("https://login-user.kugou.com/"), "HTTPS official login host");
        check(p.get("signature").matches("[a-f0-9]{32}"), "normal protocol signature");
        passed++;
    }

    private static void qrStatusesAndIsolatedSessions() throws Exception {
        Fixture f = new Fixture();
        f.store.put("netease", "token", "keep-net");
        beginQr(f,"qr-fixture");
        for (int status : new int[]{1, 2, 0, 4}) {
            if(status==4)beginQr(f,"qr-fixture");
            f.http.reply("{\"status\":1,\"data\":{\"status\":"+status+",\"token\":\"my-token\",\"userid\":42,\"nickname\":\"听友\"}}");
            String expected = status == 1 ? "waiting" : status == 2 ? "confirm" : status == 0 ? "expired" : "authorized";
            JSONObject result = f.client.pollQr("qr-fixture");
            check(expected.equals(result.getString("status")), "QR status " + status);
            check("3116".equals(f.http.lastQuery().get("appid")), "concept polling app ID");
            check(!result.has("token"), "QR result does not expose token");
        }
        check("my-token".equals(f.store.get(f.client.id(), "token")), "own token stored");
        check("42".equals(f.store.get(f.client.id(), "userid")), "own user stored");
        f.client.logout();
        check(f.store.get(f.client.id(), "token") == null, "own logout");
        check("keep-net".equals(f.store.get("netease", "token")), "other account preserved");
        passed++;
    }

    private static void searchNormalizesMetadata() throws Exception {
        Fixture f = logged();
        f.http.reply("{\"status\":1,\"data\":{\"lists\":[{\"FileHash\":\"abcdef0123456789abcdef0123456789\",\"SongName\":\"<em>测试</em>歌\",\"SingerName\":\"歌手\",\"AlbumName\":\"专辑\",\"Duration\":205,\"SQFileHash\":\"sq-hash\",\"Image\":\"https://img.kgimg.com/{size}/cover.jpg\",\"AlbumID\":\"12\",\"MixSongID\":\"34\"}]}}");
        JSONArray tracks = f.client.search("测试");
        JSONObject t = tracks.getJSONObject(0);
        check("测试歌".equals(t.getString("title")), "search strips highlighting");
        check("kugou-concept".equals(t.getString("provider")), "source retained");
        check(t.getLong("durationMs") == 205000, "seconds converted to ms");
        check("flac".equals(t.getString("maxQuality")), "available lossless hash metadata");
        check("3116".equals(f.http.lastQuery().get("appid")), "search concept identity");
        check("201".equals(f.http.lastQuery().get("clientver")), "Young search version");
        check("complexsearch.kugou.com".equals(f.http.lastHeaders.get("x-router")), "official search router");
        check(!f.http.lastUrl.contains("keep-net"), "no account mixing");
        passed++;
    }

    private static void searchPreservesOnlyExplicitStringVersionMetadata() throws Exception {
        Fixture f=logged();String hash="abcdef0123456789abcdef0123456789";
        JSONObject explicit=new JSONObject().put("FileHash",hash).put("SongName","同名歌曲")
                .put("version","Studio").put("versionName","专辑版").put("versionType","录音室");
        JSONObject invalid=new JSONObject().put("FileHash",hash).put("SongName","同名歌曲")
                .put("version",new JSONObject().put("name","Live")).put("versionName",1).put("versionType",true);
        JSONObject missing=new JSONObject().put("FileHash",hash).put("SongName","同名歌曲")
                .put("version","  ").put("versionName",JSONObject.NULL).put("alias",new JSONArray().put("Live"));
        f.http.reply(new JSONObject().put("status",1).put("data",new JSONObject().put("lists",
                new JSONArray().put(explicit).put(invalid).put(missing))).toString());
        JSONArray songs=f.client.search("同名歌曲");
        for(String field:new String[]{"version","versionName","versionType"}){
            check(explicit.getString(field).equals(songs.getJSONObject(0).optString(field)),"explicit version string retained: "+field);
            check(!songs.getJSONObject(1).has(field),"non-string version must not become text: "+field);
            check(!songs.getJSONObject(2).has(field),"missing version must not be guessed from aliases: "+field);
        }
        passed++;
    }

    private static void accountDoesNotExposeCredentials() throws Exception {
        Fixture f = logged();
        f.http.reply("{\"status\":1,\"data\":{\"nickname\":\"听友\",\"userid\":42,\"vip_type\":0,\"token\":\"should-not-return\"}}");
        JSONObject a = f.client.account();
        check("听友".equals(a.getString("displayName")), "account display name");
        check(!a.toString().contains("should-not-return"), "account token redacted");
        check("usercenter.kugou.com".equals(f.http.lastHeaders.get("x-router")), "account official route");
        passed++;
    }

    private static void resolvePreservesActualQualityAndPreview() throws Exception {
        Fixture f = logged();
        f.http.reply("{\"status\":1,\"url\":[\"https://audio.kgimg.com/song.mp3\"],\"q\":128,\"bitRate\":128,\"extName\":\"mp3\",\"timeLength\":30,\"is_free_part\":1}");
        JSONObject r = f.client.resolve(track(), "flac");
        check("128".equals(r.getString("quality")), "returned quality is not requested quality");
        check(r.getLong("bitrate") == 128000, "kbps normalized to bps");
        check(r.getLong("durationMs") == 30000, "returned preview duration retained");
        check(r.getBoolean("trial"), "preview retained");
        check("flac".equals(f.http.lastQuery().get("quality")), "requested lossless passed without fallback");
        check("411".equals(f.http.lastQuery().get("pid")), "concept player identity");
        check("3116".equals(f.http.lastQuery().get("appid")), "concept app identity");
        passed++;
    }

    private static void unknownPreviewRemainsUnknown() throws Exception {
        Fixture f = logged();
        f.http.reply("{\"status\":1,\"url\":[\"https://audio.kgimg.com/song.flac\"],\"q\":\"flac\",\"extName\":\"flac\"}");
        JSONObject r = f.client.resolve(track(), "flac");
        check(r.isNull("trial"), "unknown preview remains unknown");
        check(r.isNull("durationMs"), "unknown response duration is not replaced by full track duration");
        check(r.isNull("bitrate"), "unknown bitrate remains unknown");
        passed++;
    }

    private static void prefersHttpsCandidateOverFirstHttpAddress() throws Exception {
        Fixture f=logged();
        String https="https://sharefs.tx.kugou.com/audio.flac?auth=a%2Bb&key=unchanged%2Fsignature";
        f.http.reply(audioFixture(new JSONArray().put("http://sharefs.kugou.com/audio.flac?auth=old").put(https),null));
        JSONObject result=f.client.resolve(track(),"flac");
        check(https.equals(result.getString("url")),"selects server-provided HTTPS candidate unchanged");
        check("flac".equals(result.getString("quality")),"HTTPS selection keeps requested source quality");
        check(f.http.count==1,"server-provided HTTPS requires no rewriting or additional authorization");passed++;
    }

    private static void usesOfficialHttpsBackupAddress() throws Exception {
        for(String field:new String[]{"backup_url","backupUrl","play_url"}){
            Fixture f=logged();String https="https://sharefs.tx.kugou.com/audio.flac?key=original%2Bsignature";
            JSONObject response=new JSONObject(audioFixture(new JSONArray().put("http://sharefs.kugou.com/audio.flac"),null));
            response.put(field,new JSONArray().put(https));f.http.reply(response.toString());
            check(https.equals(f.client.resolve(track(),"flac").getString("url")),"uses HTTPS alternate field "+field);
            check(f.http.count==1,"no unnecessary auth exchange for "+field);
        }
        // Some responses contain only the backup address, with no primary url.
        Fixture f=logged();f.http.reply(audioFixture(null,new JSONArray().put("https://sharefs.kugou.com/audio.flac")));
        check(f.client.resolve(track(),"flac").getString("url").startsWith("https://"),"backup-only source is available");
        check(f.http.count==1,"backup-only response does not incorrectly invoke authorization exchange");passed++;
    }

    private static void upgradesSameMediaHostAfterByteRangeVerification() throws Exception {
        Fixture f=logged();String http="http://fs.w.kugou.com/path%20space/song.flac?auth=a%2Bb&key=x%2Fy&empty=";
        f.http.reply(audioFixture(new JSONArray().put(http),null));f.http.rangeReply(206,"bytes 0-0/41000000",new byte[]{'f'});
        JSONObject result=f.client.resolve(track(),"flac");
        check(("https"+http.substring(4)).equals(result.getString("url")),"only scheme changes; host, raw path and signature query survive");
        check("GET".equals(f.http.lastMethod),"probe reads requested byte range");
        check("bytes=0-0".equals(f.http.lastHeaders.get("Range")),"probe only one media byte");
        check("identity".equals(f.http.lastHeaders.get("Accept-Encoding")),"byte offsets refer to uncompressed media");
        for(String name:f.http.lastHeaders.keySet())check(!Arrays.asList("cookie","authorization","dfid","mid","token","userid").contains(name.toLowerCase(java.util.Locale.ROOT)),"account and device headers absent on CDN");
        check(f.http.bodies.get(1)==null,"no account-bearing request body reaches CDN");
        check("flac".equals(result.getString("quality"))&&result.getLong("bitrate")==900000,"same source grade and bitrate retained");passed++;
    }

    private static void triesOtherMediaCandidateAfterFailedHttpsProbe() throws Exception {
        Fixture f=logged();String backup="http://fs.tx.kugou.com/audio.flac?key=server-backup";
        f.http.reply(audioFixture(new JSONArray().put("http://fs.w.kugou.com/audio.flac?key=server-primary"),new JSONArray().put(backup)));
        f.http.rangeReply(403,"",new byte[0]);f.http.rangeReply(206,"bytes 0-0/41000000",new byte[]{'f'});
        check(("https"+backup.substring(4)).equals(f.client.resolve(track(),"flac").getString("url")),"tries original backup host after failed primary upgrade");
        check(f.http.count==3,"only source discovery plus two media probes");passed++;
    }

    private static void refusesUnverifiedHttpsUpgrade() throws Exception {
        for(int kind=0;kind<3;kind++){
            Fixture f=logged();f.http.reply(audioFixture(new JSONArray().put("http://fs.w.kugou.com/audio.flac"),null));
            f.http.rangeReply(kind==0?200:206,kind==2?"bytes 1-1/41000000":"bytes 0-0/41000000",kind==1?new byte[0]:new byte[]{'f'});
            expectFailure(()->f.client.resolve(track(),"flac"),"HTTPS");
            check(f.http.count==2,"unverified HTTP source is never handed to player");
        }
        passed++;
    }

    private static void doesNotProbePrivateOrCredentialBearingAddresses() throws Exception {
        for(String address:new String[]{"http://127.0.0.1/song.flac","http://user:password@fs.w.kugou.com/song.flac",
                "http://fs.w.kugou.com:8080/song.flac","http://fs.w.kugou.com.evil.example/song.flac","http://gateway.kugou.com/v5/url"}){
            Fixture f=logged();f.http.reply(audioFixture(new JSONArray().put(address),null));
            expectFailure(()->f.client.resolve(track(),"flac"),"地址");check(f.http.count==1,"does not probe invalid or unrelated endpoint");
        }
        passed++;
    }

    private static void encryptedHttpMediaStopsBeforeProbe() throws Exception {
        Fixture f=logged();f.http.reply("{\"status\":1,\"url\":[\"http://fs.w.kugou.com/song.kgm\"],\"extName\":\"kgm\",\"q\":\"flac\"}");
        expectFailure(()->f.client.resolve(track(),"flac"),"加密");check(f.http.count==1,"encrypted file causes no media probe");passed++;
    }

    private static String audioFixture(JSONArray urls,JSONArray backup) throws Exception {
        JSONObject response=new JSONObject("{\"status\":1,\"q\":\"flac\",\"extName\":\"flac\",\"bitRate\":900000,\"timeLength\":205,\"is_free_part\":0}");
        if(urls!=null)response.put("url",urls);if(backup!=null)response.put("backup_url",backup);return response.toString();
    }

    private static void publicLyricsDoesNotRequireAccountOrDeviceRegistration() throws Exception {
        Fixture f=new Fixture();
        f.http.reply("{\"status\":200,\"candidates\":[{\"id\":\"456\",\"accesskey\":\"public-lyric-key\",\"song\":\"测试\",\"singer\":\"歌手\",\"duration\":205000}]}");
        f.http.reply(new JSONObject().put("status",200).put("fmt","lrc").put("content",
                java.util.Base64.getEncoder().encodeToString("[00:01.00]歌词".getBytes(java.nio.charset.StandardCharsets.UTF_8))).toString());
        JSONObject lyrics=f.client.lyrics(track());
        check(lyrics.getBoolean("available"),"Concept provider delegates to real lyric client");
        check("歌词".equals(lyrics.getJSONArray("lines").getJSONObject(0).getString("text")),"actual lyric text returned");
        for(String url:f.http.urls)check(url.startsWith("https://lyrics.kugou.com/"),"lyrics use only public official lyric host");
        check(f.store.values.isEmpty(),"public lyric retrieval does not read or create account state");passed++;
    }

    private static void explicitHttpDefaultPortUsesHttpsDefaultPort() throws Exception {
        Fixture f=logged();String http="http://fs.w.kugou.com:80/path%20space/song.flac?key=a%2Bb";
        f.http.reply(audioFixture(new JSONArray().put(http),null));f.http.rangeReply(206,"bytes 0-0/41000000",new byte[]{'f'});
        check("https://fs.w.kugou.com/path%20space/song.flac?key=a%2Bb".equals(f.client.resolve(track(),"flac").getString("url")),"explicit HTTP default port becomes HTTPS default port without changing signature");passed++;
    }

    private static void mediaUpgradeTriesAtMostThreeCandidates() throws Exception {
        Fixture f=logged();JSONArray urls=new JSONArray();
        for(int i=0;i<4;i++){urls.put("http://fs.backup"+i+".kugou.com/audio.flac?key="+i);f.http.rangeReply(403,"",new byte[0]);}
        f.http.responses.addFirst(new HttpTransport.Response(200,audioFixture(urls,null),null));
        expectFailure(()->f.client.resolve(track(),"flac"),"HTTPS");
        check(f.http.count==4,"at most three media probes plus one source request");passed++;
    }

    private static void mediaUpgradeStopsAfterTotalTimeBudget() throws Exception {
        Fixture f=logged();f.http.reply(audioFixture(new JSONArray().put("http://fs.a.kugou.com/audio.flac").put("http://fs.b.kugou.com/audio.flac"),null));
        f.http.rangeReply(403,"",new byte[0]);f.http.rangeReply(206,"bytes 0-0/41000000",new byte[]{'f'});
        f.http.delayAt=2;f.http.delayMillis=15100;
        expectFailure(()->f.client.resolve(track(),"flac"),"HTTPS");
        check(f.http.count==2,"expired total budget stops before another media request");passed++;
    }

    private static void cancelledResolutionDoesNotStartOrContinueMediaProbes() throws Exception {
        for(int interruptAt:new int[]{1,2}){
            Fixture f=logged();f.http.reply(audioFixture(new JSONArray().put("http://fs.a.kugou.com/audio.flac").put("http://fs.b.kugou.com/audio.flac"),null));
            f.http.rangeReply(403,"",new byte[0]);f.http.rangeReply(206,"bytes 0-0/41000000",new byte[]{'f'});f.http.interruptAt=interruptAt;
            try{
                expectFailure(()->f.client.resolve(track(),"flac"),"取消");
                check(f.http.count==interruptAt,"interrupted resolver never starts a further CDN probe");
                check(Thread.currentThread().isInterrupted(),"cancellation signal remains set");
            }finally{Thread.interrupted();}
        }
        passed++;
    }

    private static void usesOriginalOfficialYouthMediaAfterTlsFailure() throws Exception {
        for(String host:new String[]{"fs.youthandroid.kugou.com","fs.youthandroid2.kugou.com"}){
            Fixture f=logged();String original="http://"+host+"/path%20space/song.flac?auth=a%2Bb&key=x%2Fy&empty=";
            f.http.reply(audioFixture(new JSONArray().put(original),null));f.http.rangeReply(503,"",new byte[0]);f.http.tlsFailureAt=2;
            JSONObject result=f.client.resolve(track(),"flac");
            check(original.equals(result.getString("url")),"returns only exact server-provided youth media URL unchanged");
            check("flac".equals(result.getString("requestedQuality"))&&"flac".equals(result.getString("quality")),"original requested and actual quality are preserved");
            check("flac".equals(result.getString("format"))&&result.getLong("bitrate")==900000&&result.getLong("durationMs")==205000&&!result.getBoolean("trial"),"format, bitrate, duration and full-song evidence remain unchanged");
            check(f.http.count==2,"source discovery and attempted normal HTTPS only; no credential-bearing HTTP API call");
            for(String url:f.http.urls)check(url.startsWith("https://"),"API/probe transport never sends plaintext account data");
        }
        passed++;
    }

    private static void httpFallbackDoesNotIncludeOtherHostsOrNonMediaPaths() throws Exception {
        Fixture other=logged();other.http.reply(audioFixture(new JSONArray().put("http://fs.other.kugou.com/audio.flac"),null));other.http.rangeReply(503,"",new byte[0]);other.http.tlsFailureAt=2;
        expectFailure(()->other.client.resolve(track(),"flac"),"HTTPS");
        for(String address:new String[]{"http://fs.youthandroid.kugou.com/user/info","http://fs.youthandroid2.kugou.com:8080/audio.flac",
                "http://fs.youthandroid.kugou.com.evil.example/audio.flac","http://user:secret@fs.youthandroid2.kugou.com/audio.flac"}){
            Fixture f=logged();f.http.reply(audioFixture(new JSONArray().put(address),null));expectFailure(()->f.client.resolve(track(),"flac"),"地址");
            check(f.http.count==1,"unknown/credential-bearing/non-media address never gains HTTP fallback");
        }
        passed++;
    }

    private static void cancelledProbeCannotReturnOfficialHttpFallback() throws Exception {
        Fixture f=logged();f.http.reply(audioFixture(new JSONArray().put("http://fs.youthandroid.kugou.com/audio.flac"),null));
        f.http.rangeReply(503,"",new byte[0]);f.http.tlsFailureAt=2;f.http.interruptAt=2;
        try{expectFailure(()->f.client.resolve(track(),"flac"),"取消");check(f.http.count==2,"cancellation is checked before HTTP fallback");}
        finally{Thread.interrupted();}
        passed++;
    }

    private static void realConceptZeroGradeUsesExactReturnedResourceHash() throws Exception {
        Fixture f=logged();JSONObject song=qualityTrack();
        // Shape captured from the authorized real Concept API for a full track.
        // Public resource hashes are replaced with deterministic fixture values.
        f.http.reply(zeroGradeAudio(song.getString("highHash")).toString());
        JSONObject result=f.client.resolve(song,"highest");
        check("high".equals(result.optString("quality")),"server resource hash exactly matches explicit search HiRes resource");
        check("high".equals(result.getString("requestedQuality")),"requested source grade remains unchanged");
        check("resource_hash".equals(result.getJSONObject("sourceMetadata").optString("qualityEvidence")),"resource identity evidence is explicit");
        check(result.isNull("bitrate")&&result.isNull("trial"),"missing bitrate and trial remain unknown");
        check(result.getLong("durationMs")==269000&&"flac".equals(result.getString("format")),"captured source metadata retained");
        app.dualmusic.core.PlaybackPolicy.requirePlayable(result,"high",269000);
        passed++;
    }

    private static void resourceHashDoesNotUpgradeExplicitOrLowerQuality() throws Exception {
        JSONObject song=qualityTrack();
        Fixture lower=logged();lower.http.reply(zeroGradeAudio(song.getString("flacHash")).toString());
        JSONObject low=lower.client.resolve(song,"high");
        check("flac".equals(low.getString("quality")),"actual lower-grade resource hash stays lower than requested high");
        expectFailure(()->app.dualmusic.core.PlaybackPolicy.requirePlayable(low,"high",269000),"低于");
        Fixture explicit=logged();explicit.http.reply(zeroGradeAudio(song.getString("highHash")).put("q",128).put("extName","mp3").toString());
        JSONObject declared=explicit.client.resolve(song,"high");
        check("128".equals(declared.getString("quality")),"valid lower upstream grade is never raised by resource hash");
        expectFailure(()->app.dualmusic.core.PlaybackPolicy.requirePlayable(declared,"high",269000),"低于");
        passed++;
    }

    private static void unknownOrAmbiguousResourceHashRemainsConservative() throws Exception {
        for(String returned:new String[]{"44444444444444444444444444444444","abcdef0123456789abcdef0123456789","not-a-resource-hash",""}){
            Fixture f=logged();f.http.reply(zeroGradeAudio(returned).toString());
            check(f.client.resolve(qualityTrack(),"high").isNull("quality"),"extension, requested grade, base hash or unknown hash does not prove HiRes");
        }
        Fixture ambiguous=logged();JSONObject song=qualityTrack();song.put("flacHash",song.getString("highHash"));
        ambiguous.http.reply(zeroGradeAudio(song.getString("highHash")).toString());
        check("flac".equals(ambiguous.client.resolve(song,"high").getString("quality")),"shared catalog hashes support only the lower verified grade");
        passed++;
    }

    private static void validQualityFieldIsNotHiddenByZeroPlaceholder() throws Exception {
        Fixture f=logged();f.http.reply(zeroGradeAudio("").put("quality",0).put("q","flac").toString());
        check("flac".equals(f.client.resolve(qualityTrack(),"flac").getString("quality")),"zero placeholder cannot hide valid alternate grade field");passed++;
    }

    private static void highestUsesVerifiedActualGradeWithoutChangingFixedFloor() throws Exception {
        JSONObject song=qualityTrack();
        Fixture highest=logged();highest.http.reply(zeroGradeAudio(song.getString("flacHash")).toString());
        JSONObject automatic=highest.client.resolve(song,"highest");
        check("high".equals(highest.http.lastQuery().get("quality")),"highest still requests catalog maximum");
        check("high".equals(automatic.optString("catalogRequestedQuality")),"catalog maximum is retained separately");
        check("flac".equals(automatic.getString("requestedQuality"))&&"flac".equals(automatic.getString("quality")),"verified actual lossless participates in automatic mode");
        check(automatic.optString("qualityNotice").contains("无损")&&automatic.optString("qualityNotice").contains("Hi-Res"),"actual lower result is explained");
        app.dualmusic.core.PlaybackPolicy.requirePlayable(automatic,"highest",269000);
        Fixture fixed=logged();fixed.http.reply(zeroGradeAudio(song.getString("flacHash")).toString());
        JSONObject strict=fixed.client.resolve(song,"hires");
        check("high".equals(strict.getString("requestedQuality")),"fixed alias retains Hi-Res floor");
        expectFailure(()->app.dualmusic.core.PlaybackPolicy.requirePlayable(strict,"hires",269000),"低于");
        passed++;
    }

    private static void highestTriesAuthorizedLowerGrades() throws Exception {
        Fixture f=logged();
        JSONObject song=qualityTrack();
        for(String grade:new String[]{"high","flac","320"}){
            f.http.reply("{\"status\":2,\"priv_status\":0}");
            if("high".equals(grade))f.http.reply("{\"status\":1,\"data\":{\"auth\":\"account\"}}");
            f.http.reply("{\"status\":1,\"data\":{\"auth\":\"song\",\"open_time\":12345}}");
            f.http.reply("{\"status\":2}");
        }
        f.http.reply(standardAudio(song.getString("id")).put("timeLength",269).toString());
        JSONObject result=f.client.resolve(song,"highest");
        app.dualmusic.core.PlaybackPolicy.requirePlayable(result,"highest",269000);
        check("128".equals(result.optString("quality"))&&"high".equals(result.optString("catalogRequestedQuality")),"retains actual and catalog grades");
        check(result.optString("qualityNotice").contains("Hi-Res"),"explains why catalog grade was unavailable");
        Fixture improves=logged();
        improves.http.reply(standardAudio(song.getString("id")).put("timeLength",269).put("q","128").toString());
        improves.http.reply(zeroGradeAudio(song.getString("flacHash")).toString());
        check("flac".equals(improves.client.resolve(song,"highest").optString("quality")),"a playable standard response must not hide an available lossless grade");
        passed++;
    }

    private static void cloudLikeStandardEncodings() throws Exception {
        String returned="44444444444444444444444444444444";
        for(String format:new String[]{"ogg","mp3"}){
            int rate=format.equals("ogg")?96000:128000;
            JSONObject song=track().put("maxQuality","128").put("durationMs",240752);
            JSONObject audio=standardAudio(returned).put("extName",format).put("bitRate",rate)
                    .put("fileSize",rate*240L/8).put("trans_param",new JSONObject().put("ogg_128_hash",returned));
            Fixture f=logged();f.http.reply(audio.toString());
            JSONObject result=f.client.resolve(song,"highest");
            app.dualmusic.core.PlaybackPolicy.requirePlayable(result,"highest",song.optLong("durationMs"));
            check(result.getLong("bitrate")==rate&&"128".equals(result.optString("quality")),"confirmed cloud-like standard grade and real bitrate");
            if(format.equals("ogg"))audio.getJSONObject("trans_param").remove("ogg_128_hash");
            else audio.put("fileSize",10000);
            Fixture mismatch=logged();mismatch.http.reply(audio.toString());
            check(mismatch.client.resolve(song,"highest").isNull("quality"),"unconfirmed encoded resource rejected");
        }
        passed++;
    }

    private static void standardGradeNeedsAllReturnedResourceEvidence() throws Exception {
        for(String requested:new String[]{"highest","128"}) {
            Fixture f=logged();JSONObject song=track().put("maxQuality","128").put("durationMs",240000);
            f.http.reply(standardAudio(song.optString("id")).toString());
            JSONObject actual=f.client.resolve(song,requested);
            check("128".equals(actual.optString("quality")),"ordinary exact hash, explicit MP3 and 128000bps establish standard grade");
            check("standard_resource_hash".equals(actual.getJSONObject("sourceMetadata").optString("qualityEvidence")),"combined standard-grade evidence is recorded");
            check(actual.getLong("bitrate")==128000&&"mp3".equals(actual.optString("format")),"returned metadata stays unchanged");
            app.dualmusic.core.PlaybackPolicy.requirePlayable(actual,requested,240000);
            check(f.http.count==1,"no lower-quality retry or authorization workaround");
        }
        passed++;
    }

    private static void standardGradeRejectsMissingOrContradictoryEvidence() throws Exception {
        String[] cases={"missing_hash","wrong_hash","suffix_only","unknown_bitrate","higher_bitrate","higher_request","highHash","flacHash","320Hash","ogg320Hash"};
        for(String scenario:cases){
            Fixture f=logged();JSONObject song=track().put("maxQuality","128").put("durationMs",240000);
            JSONObject response=standardAudio(song.optString("id"));String requested="128";
            if("missing_hash".equals(scenario))response.remove("hash");
            else if("wrong_hash".equals(scenario))response.put("hash","44444444444444444444444444444444");
            else if("suffix_only".equals(scenario))response.remove("extName");
            else if("unknown_bitrate".equals(scenario))response.put("bitRate",0);
            else if("higher_bitrate".equals(scenario))response.put("bitRate",192000);
            else if("higher_request".equals(scenario))requested="320";
            else song.put(scenario,"11111111111111111111111111111111");
            f.http.reply(response.toString());
            if("higher_request".equals(scenario))f.http.reply(catalog(song,"128",song.optString("id")).toString());
            check(f.client.resolve(song,requested).isNull("quality"),"standard inference refuses "+scenario);
        }
        passed++;
    }

    private static void highestUnknownGradeAndTrialRemainBlocked() throws Exception {
        for(boolean trial:new boolean[]{false,true}) {
            Fixture f=logged();JSONObject song=qualityTrack();JSONObject response=zeroGradeAudio("");
            if(trial)response.put("q","flac").put("is_free_part",1);
            f.http.reply(response.toString());JSONObject result=f.client.resolve(song,"highest");
            if(!trial){check(result.isNull("quality"),"unknown actual grade stays unknown");check("high".equals(result.optString("requestedQuality")),"unknown result cannot invent an auto floor");}
            expectFailure(()->app.dualmusic.core.PlaybackPolicy.requirePlayable(result,"highest",269000),trial?"试听":"音质");
        }
        passed++;
    }

    private static JSONObject standardAudio(String hash) throws Exception {
        return new JSONObject("{\"status\":1,\"q\":0,\"bitRate\":128000,\"extName\":\"mp3\",\"timeLength\":240,\"is_free_part\":0,\"url\":[\"https://sharefs.kugou.com/source.mp3\"]}").put("hash",hash);
    }

    private static JSONObject qualityTrack() throws Exception {
        return track().put("durationMs",269000).put("highHash","11111111111111111111111111111111")
                .put("flacHash","22222222222222222222222222222222").put("320Hash","33333333333333333333333333333333");
    }
    private static JSONObject zeroGradeAudio(String resourceHash) throws Exception {
        return new JSONObject("{\"status\":1,\"q\":0,\"bitRate\":0,\"extName\":\"flac\",\"timeLength\":269,\"fileSize\":55397039,\"priv_status\":1,\"url\":[\"https://sharefs.kugou.com/source.flac\"]}")
                .put("hash",resourceHash);
    }

    private static void highestLegacyFavoriteRefreshesMissingGradeProof() throws Exception {
        for(boolean hasHash:new boolean[]{false,true}) {
            Fixture f=logged();JSONObject old=track().put("durationMs",269000);
            if(hasHash)old.put("hash",old.getString("id"));
            String before=old.toString();
            f.http.reply(catalog(old,"high","11111111111111111111111111111111").toString());
            f.http.reply(zeroGradeAudio("11111111111111111111111111111111").put("is_free_part",0).toString());
            JSONObject result=f.client.resolve(old,"highest");
            check(f.http.count==2&&f.http.urls.get(0).contains("/v2/get_res_privilege/lite"),"old favorite fetches one normal catalog before media");
            check("media.store.kugou.com".equals(f.http.headers.get(0).get("x-router")),"normal catalog router retained");
            JSONObject request=new JSONObject(new String(f.http.bodies.get(0),java.nio.charset.StandardCharsets.UTF_8));
            check(old.getString("id").equals(request.getJSONArray("resource").getJSONObject(0).getString("hash")),"metadata request uses original recording hash");
            check("high".equals(result.optString("quality"))&&"resource_hash".equals(result.getJSONObject("sourceMetadata").optString("qualityEvidence")),"fresh exact resource hash verifies unknown q response");
            app.dualmusic.core.PlaybackPolicy.requirePlayable(result,"highest",269000);
            check(before.equals(old.toString()),"resolving does not mutate stored favorite or queue metadata");
        }
        passed++;
    }

    private static void highestLegacyFavoriteRejectsUnknownCatalog() throws Exception {
        for(int scenario=0;scenario<3;scenario++) {
            Fixture f=logged();JSONObject old=track();JSONObject response;
            if(scenario==0)response=new JSONObject().put("status",1).put("data",new JSONArray());
            else response=catalog(old,scenario==1?"unknown":"high",scenario==1?"11111111111111111111111111111111":"invalid");
            f.http.reply(response.toString());
            expectFailure(()->f.client.resolve(old,"highest"),"音质资料");
            check(f.http.count==1,"unverified catalog never starts audio or tries a lower grade");
        }
        passed++;
    }

    private static void fixedLegacyFavoriteRefreshesUnverifiableResponse() throws Exception {
        for(String[] grade:new String[][]{{"hires","high"},{"lossless","flac"},{"exhigh","320"}}) {
            Fixture f=logged();JSONObject old=track().put("durationMs",269000);
            f.http.reply(zeroGradeAudio("11111111111111111111111111111111").put("is_free_part",0).toString());
            f.http.reply(catalog(old,grade[1],"11111111111111111111111111111111").toString());
            JSONObject result=f.client.resolve(old,grade[0]);
            check(f.http.count==2&&f.http.urls.get(0).contains("/v5/url")&&f.http.urls.get(1).contains("/v2/get_res_privilege/lite"),"fixed old favorite repairs only an unverifiable response");
            check(grade[1].equals(result.optString("requestedQuality"))&&grade[1].equals(result.optString("quality")),"fixed requested grade survives catalog repair");
            check(grade[1].equals(queryOf(f.http.urls.get(0)).get("quality")),"original audio request keeps fixed selected grade");
        }
        passed++;
    }

    private static void fixedLegacyFavoriteKeepsRequestedFloor() throws Exception {
        Fixture f=logged();JSONObject old=track().put("durationMs",269000);
        f.http.reply(zeroGradeAudio("22222222222222222222222222222222").put("is_free_part",0).toString());
        f.http.reply(catalog(old,"flac","22222222222222222222222222222222").toString());
        JSONObject result=f.client.resolve(old,"hires");
        check("high".equals(result.optString("requestedQuality"))&&"flac".equals(result.optString("quality")),"lower returned grade cannot rewrite fixed requested quality");
        expectFailure(()->app.dualmusic.core.PlaybackPolicy.requirePlayable(result,"hires",269000),"低于");
        check(f.http.count==2,"fixed mode does not request a lower quality audio retry");passed++;
    }

    private static void legacyFavoriteRefreshCannotContinueAfterLogout() throws Exception {
        Fixture f=logged();JSONObject old=track();f.http.reply(catalog(old,"high","11111111111111111111111111111111").toString());
        f.http.blockNext();java.util.concurrent.atomic.AtomicReference<Throwable> failure=new java.util.concurrent.atomic.AtomicReference<>();
        Thread request=worker(()->f.client.resolve(old,"highest"),failure);request.start();
        check(f.http.entered.await(2,java.util.concurrent.TimeUnit.SECONDS),"catalog repair entered");
        try{assertLogoutDoesNotWaitForNetwork(f.client);}finally{f.http.release.countDown();request.join(3000);}
        check(!request.isAlive()&&failure.get()!=null,"obsolete catalog repair rejected after logout");
        check(f.http.count==1,"late catalog result cannot start audio after logout");passed++;
    }

    private static void completeGradeProofDoesNotRefreshCatalog() throws Exception {
        Fixture f=logged();JSONObject complete=qualityTrack();
        f.http.reply(zeroGradeAudio(complete.getString("highHash")).put("is_free_part",0).toString());
        JSONObject result=f.client.resolve(complete,"highest");
        check("high".equals(result.optString("quality"))&&f.http.count==1,"complete quality metadata avoids extra catalog request");
        Fixture declared=logged();declared.http.reply(zeroGradeAudio("").put("q","flac").toString());
        check("flac".equals(declared.client.resolve(track(),"lossless").optString("quality"))&&declared.http.count==1,"explicit server grade does not need catalog repair in fixed mode");
        passed++;
    }

    private static JSONObject catalog(JSONObject old,String grade,String resourceHash) throws Exception {
        JSONObject item=new JSONObject().put("hash",old.optString("hash",old.optString("id")))
                .put("relate_goods",new JSONArray().put(new JSONObject().put("quality",grade).put("hash",resourceHash)));
        return new JSONObject().put("status",1).put("data",new JSONArray().put(item));
    }

    private static Map<String,String> queryOf(String url) throws Exception {
        Map<String,String> result=new HashMap<>();
        for(String pair:new URI(url).getRawQuery().split("&")) {String[] p=pair.split("=",2);result.put(URLDecoder.decode(p[0],"UTF-8"),URLDecoder.decode(p.length>1?p[1]:"","UTF-8"));}
        return result;
    }

    private static void rejectsEncryptedMusic() throws Exception {
        Fixture f = logged();
        f.http.reply("{\"status\":1,\"url\":[\"https://audio.kgimg.com/song.kgm\"],\"extName\":\"kgm\",\"q\":\"flac\"}");
        expectFailure(() -> f.client.resolve(track(), "flac"), "加密");
        check(f.http.count == 1, "no decryption requests");
        passed++;
    }

    private static void deniedMusicDoesNotTryPrivilegeChanges() throws Exception {
        Fixture f = logged();
        f.http.reply("{\"status\":0,\"error_code\":20010,\"error\":\"account not entitled\"}");
        expectFailure(() -> f.client.resolve(track(), "high"), "20010");
        check(f.http.count == 1, "no VIP or alternate authorization requests after denial");
        passed++;
    }

    private static void verificationStopsWithoutSyntheticFingerprint() throws Exception {
        Fixture f = logged();
        f.http.responses.add(new HttpTransport.Response(200, "{\"status\":0,\"error_code\":152}", Collections.singletonMap("ssa-code", Arrays.asList("verify-needed"))));
        expectFailure(() -> f.client.search("测试"), "验证");
        check(f.http.count == 1, "no automatic verification bypass");
        passed++;
    }

    private static void invalidQualityStopsBeforeNetwork() throws Exception {
        Fixture f = logged();
        expectFailure(() -> f.client.resolve(track(), "viper_tape"), "音质");
        check(f.http.count == 0, "unsupported quality has no network effects");
        passed++;
    }

    private static void emptySearchDoesNotCallNetwork() throws Exception {
        Fixture f = new Fixture();
        check(f.client.search("  ").length() == 0, "empty search");
        check(f.http.count == 0, "empty search no request");
        passed++;
    }

    private static void deviceRegistrationPrecedesSearch() throws Exception {
        Fixture f=logged();f.store.put(f.client.id(),"dfid","");
        f.http.reply("{\"status\":1,\"data\":{\"dfid\":\"server-registered-device\"}}");
        f.http.reply("{\"status\":1,\"data\":{\"lists\":[]}}");
        f.client.search("测试");
        check(f.http.urls.size()==2&&f.http.urls.get(0).contains("/risk/v2/r_register_dev"),"registration before search");
        check("server-registered-device".equals(f.store.get(f.client.id(),"dfid")),"server assigned device stored");
        check(f.http.bodies.get(0)!=null&&!new String(f.http.bodies.get(0),"UTF-8").contains("own-token"),"device request is encrypted");
        check("server-registered-device".equals(f.http.lastQuery().get("dfid")),"search uses registered device");
        passed++;
    }

    private static void registrationResponseDecryptsProtocolEnvelope() throws Exception {
        java.lang.reflect.Method method=KugouConceptClient.class.getDeclaredMethod("decryptDeviceResponse",byte[].class,String.class);
        method.setAccessible(true);
        // Golden fixture produced independently with Node.js createCipheriv (AES-128-CBC).
        byte[] cipher=java.util.Base64.getDecoder().decode("xGop/4PjsJcKjl7ieszfobiyRtd5IKy3G9uQ/JWUegwClpagd6q2ydwKY8lyzuPm");
        JSONObject r=(JSONObject)method.invoke(null,cipher,"abc123");
        check("fixture-dfid".equals(r.getJSONObject("data").getString("dfid")),"binary device response decoded");
        passed++;
    }

    private static void newConceptAuthorizationKeepsRequestedQuality() throws Exception {
        Fixture f=logged();
        f.http.reply("{\"status\":1,\"url\":[]}");
        f.http.reply("{\"status\":1,\"data\":{\"auth\":\"account-auth-fixture\"}}");
        f.http.reply("{\"status\":1,\"data\":{\"auth\":\"song-auth-fixture\",\"open_time\":12345}}");
        f.http.reply("{\"status\":1,\"url\":[\"https://audio.kgimg.com/song.flac\"],\"q\":\"high\",\"extName\":\"flac\",\"timeLength\":205,\"is_free_part\":0}");
        JSONObject r=f.client.resolve(track(),"high");
        check("high".equals(r.getString("quality")),"actual HiRes response preserved");
        check("high".equals(f.http.lastQuery().get("quality")),"auth route keeps requested HiRes");
        check("song-auth-fixture".equals(f.http.lastQuery().get("auth")),"upstream song auth used unchanged");
        check(f.http.lastUrl.contains("/tracker/v5/url"),"normal Concept authorization endpoint");
        for(String url:f.http.urls)check(!url.contains("vip/receive")&&!url.contains("upgrade"),"no membership changes");
        passed++;
    }

    private static void newAccountDiscardsOldAccountAuthorization() throws Exception {
        Fixture f=logged();f.store.put(f.client.id(),"vip_token","old-account-vip-token");f.store.put(f.client.id(),"auth","old-account-auth");
        beginQr(f,"qr-fixture");
        f.http.reply("{\"status\":1,\"data\":{\"status\":4,\"token\":\"new-token\",\"userid\":99}}");
        f.client.pollQr("qr-fixture");
        check(f.store.get(f.client.id(),"vip_token")==null,"old account membership token cleared");
        check(f.store.get(f.client.id(),"auth")==null||f.store.get(f.client.id(),"auth").isEmpty(),"old playback authorization cleared");
        check("99".equals(f.store.get(f.client.id(),"userid")),"new account stored");passed++;
    }

    private static void uiQualityAliasesMapToConceptValues() throws Exception {
        String[][] aliases={{"highest","high"},{"lossless","flac"},{"hires","high"},{"exhigh","320"}};
        for(String[] pair:aliases){
            Fixture f=logged();f.http.reply("{\"status\":1,\"url\":[\"https://audio.kgimg.com/song.flac\"],\"q\":\""+pair[1]+"\",\"timeLength\":205,\"is_free_part\":0}");
            JSONObject result=f.client.resolve(qualityTrack(),pair[0]);
            check(pair[1].equals(f.http.lastQuery().get("quality")),"UI alias mapped "+pair[0]);
            check(pair[1].equals(result.getString("requestedQuality")),"actual request grade retained "+pair[0]);
        }
        passed++;
    }

    private static void flacExtensionDoesNotProveActualQuality() throws Exception {
        for(boolean declared:new boolean[]{false,true}){
            Fixture f=logged();
            f.http.reply("{\"status\":1,\"url\":[\"https://audio.kgimg.com/song.flac\"],"+(declared?"\"extName\":\"flac\",":"")+"\"timeLength\":205,\"is_free_part\":0}");
            JSONObject result=f.client.resolve(qualityTrack(),"flac");
            check(result.isNull("quality"),"FLAC format or suffix does not prove actual source grade");
            check(result.getLong("durationMs")==205000,"complete duration does not prove quality");
        }
        passed++;
    }

    private static void oldQrResponseCannotRestoreAfterLogout() throws Exception { pendingQrRace("logout");passed++; }
    private static void oldQrResponseCannotRestoreAfterCancel() throws Exception { pendingQrRace("cancel");passed++; }
    private static void newQrSupersedesOldPendingResponse() throws Exception { pendingQrRace("replace");passed++; }
    private static void pendingQrRace(String action) throws Exception {
        Fixture f=new Fixture();beginQr(f,"qr-old");
        f.http.reply("{\"status\":1,\"data\":{\"status\":4,\"token\":\"late-token\",\"userid\":42,\"vip_token\":\"late-vip\"}}");
        f.http.blockNext();
        java.util.concurrent.atomic.AtomicReference<Throwable> failure=new java.util.concurrent.atomic.AtomicReference<>();
        Thread request=worker(()->f.client.pollQr("qr-old"),failure);request.start();
        check(f.http.entered.await(2,java.util.concurrent.TimeUnit.SECONDS),"old QR request entered");
        try{
            if("replace".equals(action)){beginQr(f,"qr-new");}
            else if("cancel".equals(action)){
                java.lang.reflect.Method cancel=KugouConceptClient.class.getMethod("cancelPendingLogin");cancel.invoke(f.client);
            }else assertLogoutDoesNotWaitForNetwork(f.client);
        }finally{f.http.release.countDown();request.join(3000);}
        check(!request.isAlive(),"old poll terminated");
        check(failure.get()!=null,"obsolete poll is rejected");
        check(f.store.get(f.client.id(),"token")==null,"obsolete poll cannot store token after "+action);
        check(f.store.get(f.client.id(),"vip_token")==null,"obsolete poll cannot store membership token");
    }

    private static void oldAccountAuthCannotRestoreAfterLogout() throws Exception {
        Fixture f=logged();
        f.http.reply("{\"status\":1,\"url\":[]}");f.http.reply("{\"status\":1,\"data\":{\"auth\":\"late-account-auth\"}}");
        f.http.blockAt(f.http.count+2);
        java.util.concurrent.atomic.AtomicReference<Throwable> failure=new java.util.concurrent.atomic.AtomicReference<>();
        Thread request=worker(()->f.client.resolve(track(),"high"),failure);request.start();
        check(f.http.entered.await(2,java.util.concurrent.TimeUnit.SECONDS),"old account authorization entered");
        try{assertLogoutDoesNotWaitForNetwork(f.client);}finally{f.http.release.countDown();request.join(3000);}
        check(f.store.get(f.client.id(),"auth")==null,"late auth cannot recreate logged-out session");
        check(f.http.count==2,"obsolete authorization stops subsequent requests");
        passed++;
    }

    private static void oldRegistrationCannotRestoreAfterLogout() throws Exception {
        Fixture f=logged();f.store.put(f.client.id(),"dfid","");
        f.http.reply("{\"status\":1,\"data\":{\"dfid\":\"late-device\"}}");f.http.blockNext();
        java.util.concurrent.atomic.AtomicReference<Throwable> failure=new java.util.concurrent.atomic.AtomicReference<>();
        Thread request=worker(()->f.client.search("测试"),failure);request.start();
        check(f.http.entered.await(2,java.util.concurrent.TimeUnit.SECONDS),"old device registration entered");
        try{assertLogoutDoesNotWaitForNetwork(f.client);}finally{f.http.release.countDown();request.join(3000);}
        check(f.store.get(f.client.id(),"dfid")==null,"late registration cannot restore session data");
        check(f.http.count==1,"obsolete registration stops search");passed++;
    }

    private static void oldQrCreationCannotSurviveLogout() throws Exception {
        Fixture f=new Fixture();f.http.reply("{\"status\":1,\"data\":{\"qrcode\":\"late-qr\"}}");f.http.blockNext();
        java.util.concurrent.atomic.AtomicReference<Throwable> failure=new java.util.concurrent.atomic.AtomicReference<>();
        Thread request=worker(()->f.client.createQr(),failure);request.start();
        check(f.http.entered.await(2,java.util.concurrent.TimeUnit.SECONDS),"QR creation entered");
        try{assertLogoutDoesNotWaitForNetwork(f.client);}finally{f.http.release.countDown();request.join(3000);}
        check(failure.get()!=null,"obsolete QR creation rejected");passed++;
    }

    private static void beginQr(Fixture f,String key) throws Exception {
        f.http.reply("{\"status\":1,\"data\":{\"qrcode\":\""+key+"\"}}");f.client.createQr();
    }
    private static Thread worker(Work work,java.util.concurrent.atomic.AtomicReference<Throwable> failure){
        return new Thread(()->{try{work.run();}catch(Throwable e){failure.set(e);}},"provider-race-test");
    }
    private static void assertLogoutDoesNotWaitForNetwork(KugouConceptClient client) throws Exception {
        java.util.concurrent.CountDownLatch done=new java.util.concurrent.CountDownLatch(1);
        Thread t=new Thread(()->{client.logout();done.countDown();},"provider-logout-test");t.start();
        check(done.await(500,java.util.concurrent.TimeUnit.MILLISECONDS),"logout must not wait for network");t.join(1000);
    }

    private static void publicEndpointSmoke() throws Exception {
        HttpTransport live=(method,url,headers,body)->{
            java.net.HttpURLConnection c=(java.net.HttpURLConnection)new java.net.URI(url).toURL().openConnection();
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(15000);c.setRequestMethod(method);
            for(Map.Entry<String,String> h:headers.entrySet())c.setRequestProperty(h.getKey(),h.getValue());
            if(body!=null){c.setDoOutput(true);try(java.io.OutputStream out=c.getOutputStream()){out.write(body);}}
            int status=c.getResponseCode();java.io.InputStream stream=status<400?c.getInputStream():c.getErrorStream();
            java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
            if(stream!=null)try(java.io.InputStream in=stream){byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1)bytes.write(buf,0,n);}
            Map<String,List<String>> responseHeaders=c.getHeaderFields();c.disconnect();
            return new HttpTransport.Response(status,bytes.toByteArray(),responseHeaders);
        };
        MemoryStore store=new MemoryStore();KugouConceptClient client=new KugouConceptClient(store,live);
        java.lang.reflect.Method register=KugouConceptClient.class.getDeclaredMethod("ensureDeviceRegistration");register.setAccessible(true);
        try{register.invoke(client);System.out.println("Concept official device registration smoke: dfidPresent="+(store.get(client.id(),"dfid")!=null));}
        catch(java.lang.reflect.InvocationTargetException failure){System.out.println("Concept official device registration smoke: "+failure.getCause().getMessage());}
        JSONObject qr=client.createQr();
        System.out.println("Concept official QR smoke: keyPresent="+!qr.optString("key").isEmpty()+", officialQrHost="+qr.optString("url").startsWith("https://h5.kugou.com/"));
        java.lang.reflect.Method params=KugouConceptClient.class.getDeclaredMethod("params");params.setAccessible(true);
        @SuppressWarnings("unchecked") Map<String,String> search=(Map<String,String>)params.invoke(client);
        search.put("keyword","莫扎特");search.put("page","1");search.put("pagesize","1");search.put("platform","AndroidFilter");search.put("clientver","201");search.put("area_code","1");search.put("dopicfull","1");
        java.lang.reflect.Method request=KugouConceptClient.class.getDeclaredMethod("request",String.class,String.class,String.class,Map.class,String.class,boolean.class,String.class);request.setAccessible(true);
        try{
            JSONObject result=(JSONObject)request.invoke(client,"GET","https://gateway.kugou.com","/v2/search/song",search,null,false,"complexsearch.kugou.com");
            JSONObject data=result.optJSONObject("data");JSONArray list=data==null?null:data.optJSONArray("lists");
            System.out.println("Concept official anonymous search smoke: results="+(list==null?0:list.length()));
        }catch(java.lang.reflect.InvocationTargetException failure){System.out.println("Concept official anonymous search smoke: "+failure.getCause().getMessage());}
    }

    private static Fixture logged() {
        Fixture f = new Fixture();
        f.store.put(f.client.id(), "token", "own-token");
        f.store.put(f.client.id(), "userid", "42");
        f.store.put(f.client.id(), "dfid", "registered-device-fixture");
        f.store.put("netease", "token", "keep-net");
        return f;
    }
    private static JSONObject track() throws Exception {
        return new JSONObject("{\"provider\":\"kugou-concept\",\"id\":\"abcdef0123456789abcdef0123456789\",\"title\":\"测试\",\"artist\":\"歌手\",\"albumId\":\"12\",\"albumAudioId\":\"34\",\"durationMs\":205000,\"maxQuality\":\"high\"}");
    }
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    private interface Work { void run() throws Exception; }
    private static void expectFailure(Work work, String text) throws Exception {
        try { work.run(); } catch (Exception failure) {
            check(failure.getMessage() != null && failure.getMessage().contains(text), "meaningful error expected: " + text);
            return;
        }
        throw new AssertionError("Expected failure containing " + text);
    }
    private static final class Fixture {
        final MemoryStore store = new MemoryStore();
        final FakeHttp http = new FakeHttp();
        final KugouConceptClient client = new KugouConceptClient(store, http);
    }
    private static final class MemoryStore implements SessionStore {
        final Map<String,String> values = new HashMap<>();
        public String get(String provider,String key) { return values.get(provider+":"+key); }
        public void put(String provider,String key,String value) { values.put(provider+":"+key,value); }
        public void clear(String provider) { values.keySet().removeIf(k -> k.startsWith(provider+":")); }
    }
    private static final class FakeHttp implements HttpTransport {
        final ArrayDeque<Response> responses = new ArrayDeque<>();
        int count;
        String lastUrl;
        String lastMethod;
        Map<String,String> lastHeaders;
        final java.util.ArrayList<String> urls=new java.util.ArrayList<>();
        final java.util.ArrayList<byte[]> bodies=new java.util.ArrayList<>();
        final java.util.ArrayList<Map<String,String>> headers=new java.util.ArrayList<>();
        java.util.concurrent.CountDownLatch entered,release;
        int blockAt=-1;
        int delayAt=-1,interruptAt=-1,tlsFailureAt=-1;
        long delayMillis;
        void blockNext(){blockAt(count+1);}
        void blockAt(int number){blockAt=number;entered=new java.util.concurrent.CountDownLatch(1);release=new java.util.concurrent.CountDownLatch(1);}
        public Response request(String method,String url,Map<String,String> headers,byte[] body) throws Exception {
            Response result;boolean wait;
            synchronized(this){
                count++; lastUrl=url;lastMethod=method;lastHeaders=headers;urls.add(url);bodies.add(body);this.headers.add(new HashMap<>(headers));
                if(responses.isEmpty())throw new AssertionError("Unexpected HTTP request");
                result=responses.remove();wait=count==blockAt;
            }
            if(wait){entered.countDown();if(!release.await(3,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("HTTP fixture release timed out");}
            if(count==delayAt)Thread.sleep(delayMillis);
            if(count==interruptAt)Thread.currentThread().interrupt();
            if(count==tlsFailureAt)throw new javax.net.ssl.SSLPeerUnverifiedException("Hostname is not verified by CDN certificate");
            return result;
        }
        void reply(String body) { responses.add(new Response(200,body,null)); }
        void rangeReply(int status,String range,byte[] bytes) {
            Map<String,List<String>> headers=new HashMap<>();headers.put("Content-Range",Collections.singletonList(range));
            headers.put("Content-Type",Collections.singletonList("application/octet-stream"));responses.add(new Response(status,bytes,headers));
        }
        Map<String,String> lastQuery() throws Exception {
            Map<String,String> map = new HashMap<>();
            for (String pair : new URI(lastUrl).getRawQuery().split("&")) {
                String[] p=pair.split("=",2);
                map.put(URLDecoder.decode(p[0],"UTF-8"),URLDecoder.decode(p.length>1?p[1]:"","UTF-8"));
            }
            return map;
        }
    }
}
