package app.dualmusic.core;

import java.util.HashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Synthetic accounts only: never connects to a service or reads real sessions. */
public final class LikedLibraryCacheTest {
    public static void main(String[] args) throws Exception {
        fullSnapshotSurvivesNewCacheInstance();
        fingerprintsAreOpaqueAndAccountBound();
        accountSwitchAndLogoutHideOldLibrary();
        incompleteAndStaleUpdatesDoNotReplaceCompleteSnapshot();
        completedEmptyLibraryCanBeSaved();
        cacheWhitelistsMetadataWithoutCredentialsOrMediaUrls();
        clearRemovesOnlyRequestedLibrary();
        corruptOrUnownedSnapshotsAreIgnored();
        savesDetachedMetadataAndReturnsDetachedCopies();
        publicHttpArtworkIsRetainedAsHttpsWithoutQueryOrFragment();
        artworkRejectsCredentialsUnsupportedSchemesAndNonstandardHttpPorts();
        recordingVersionSurvivesCacheForStrictSourceMatching();
        System.out.println("LikedLibraryCacheTest: 12 scenarios passed");
    }

    private static void fullSnapshotSurvivesNewCacheInstance() throws Exception {
        Memory store = loggedIn();
        LikedLibraryCache cache = new LikedLibraryCache(store);
        JSONArray tracks = new JSONArray().put(song("netease", "1")).put(song("netease", "2"));
        check(cache.save("netease", cache.accountKey("netease"), tracks, 2), "complete snapshot should save");
        JSONObject loaded = new LikedLibraryCache(store).load("netease");
        check(loaded != null && loaded.getJSONArray("tracks").length() == 2 && loaded.getLong("total") == 2, "new app cache instance restores all liked tracks");
        check(loaded.getLong("syncedAt") > 0 && loaded.getLong("syncedAt") <= System.currentTimeMillis(), "snapshot stores successful sync time");
        JSONObject first = loaded.getJSONArray("tracks").getJSONObject(0);
        check("1".equals(first.getString("id")) && "hires".equals(first.getString("maxQuality")), "track order and original quality metadata survive");
        check(!loaded.has("owner"), "caller receives only library metadata, not private cache bookkeeping");
    }

    private static void fingerprintsAreOpaqueAndAccountBound() throws Exception {
        Memory store = loggedIn(); LikedLibraryCache cache = new LikedLibraryCache(store);
        String key = cache.accountKey("netease");
        check(key.matches("[a-f0-9]{64}") && !key.contains("synthetic"), "Netease identity is an opaque SHA-256 digest");
        store.put("netease", "cookies", cookies("synthetic-netease-a").put("MUSIC_A", new JSONObject().put("value", "irrelevant-cookie")).toString());
        check(key.equals(cache.accountKey("netease")), "unrelated cookie refresh does not invalidate a library");
        store.put("netease", "cookies", cookies("synthetic-netease-b").toString());
        check(!key.equals(cache.accountKey("netease")), "MUSIC_U changes account identity");
        String concept = cache.accountKey("kugou-concept");
        check(concept.matches("[a-f0-9]{64}") && !concept.equals(key), "Concept uses its own token and userid digest");
        store.put("kugou-concept", "userid", "99");
        check(!concept.equals(cache.accountKey("kugou-concept")), "Concept userid participates in identity");
        String moved = cache.accountKey("kugou-concept"); store.put("kugou-concept", "token", "synthetic-concept-b");
        check(!moved.equals(cache.accountKey("kugou-concept")), "Concept token participates in identity");
        check(cache.accountKey("unknown").isEmpty(), "unsupported namespaces do not have an account identity");
        store.clear("netease"); store.clear("kugou-concept");
        check(cache.accountKey("netease").isEmpty() && cache.accountKey("kugou-concept").isEmpty(), "missing credentials return no fingerprint");
    }

    private static void accountSwitchAndLogoutHideOldLibrary() throws Exception {
        Memory store = loggedIn(); LikedLibraryCache cache = new LikedLibraryCache(store);
        String oldOwner = cache.accountKey("netease");
        check(cache.save("netease", oldOwner, new JSONArray().put(song("netease", "old")), 1), "initial save");
        store.put("netease", "cookies", cookies("synthetic-different-account").toString());
        check(cache.load("netease") == null, "different account must not see old likes");
        check(!cache.save("netease", oldOwner, new JSONArray().put(song("netease", "late-response")), 1), "late old-account reply cannot overwrite after switching accounts");
        String current = cache.accountKey("netease");
        check(cache.save("netease", current, new JSONArray().put(song("netease", "new")), 1), "new account can establish its own snapshot");
        store.clear("netease");
        check(cache.load("netease") == null, "logged-out account cannot restore a prior cache");
    }

    private static void incompleteAndStaleUpdatesDoNotReplaceCompleteSnapshot() throws Exception {
        Memory store = loggedIn(); LikedLibraryCache cache = new LikedLibraryCache(store);
        String owner = cache.accountKey("netease"); JSONArray one = new JSONArray().put(song("netease", "good"));
        check(cache.save("netease", owner, one, 1), "initial full snapshot");
        String original = store.get("liked-library", "netease");
        check(!cache.save("netease", "", one, 1), "empty account owner is rejected");
        check(!cache.save("netease", "not-current", one, 1), "stale identity is rejected");
        check(!cache.save("netease", owner, null, 0), "null page is not an empty successful library");
        check(!cache.save("netease", owner, new JSONArray(), 1), "incomplete empty page cannot erase a complete list");
        check(!cache.save("netease", owner, one, -1), "unknown total is not a complete library");
        check(!cache.save("netease", owner, one, 2), "partial pagination cannot replace complete list");
        check(!cache.save("netease", owner, new JSONArray().put("not-a-track"), 1), "malformed entries are not silently dropped");
        check(!cache.save("netease", owner, new JSONArray().put(song("kugou-concept", "wrong-source")), 1), "a provider cache cannot contain another provider's library");
        check(original.equals(store.get("liked-library", "netease")), "every rejected update retains previous snapshot byte-for-byte");
    }

    private static void completedEmptyLibraryCanBeSaved() throws Exception {
        Memory store = loggedIn(); LikedLibraryCache cache = new LikedLibraryCache(store);
        check(cache.save("netease", cache.accountKey("netease"), new JSONArray(), 0), "a confirmed total-zero library is a valid complete snapshot");
        JSONObject loaded = cache.load("netease");
        check(loaded != null && loaded.getLong("total") == 0 && loaded.getJSONArray("tracks").length() == 0, "a valid empty library differs from cache failure");
    }

    private static void cacheWhitelistsMetadataWithoutCredentialsOrMediaUrls() throws Exception {
        Memory store = loggedIn(); LikedLibraryCache cache = new LikedLibraryCache(store);
        JSONObject track = song("kugou-concept", "abc").put("token", "super-secret-token")
                .put("cookie", "super-secret-cookie").put("url", "https://cdn.invalid/super-secret-media.flac")
                .put("backup_url", new JSONArray().put("https://cdn.invalid/super-secret-backup.flac"))
                .put("raw", new JSONObject().put("credentials", "super-secret-raw"))
                .put("albumId", "77").put("albumAudioId", "88").put("highHash", "aabbcc")
                .put("privilege", new JSONObject().put("st", 0).put("pl", 999000).put("maxBrLevel", "hires")
                        .put("token", "super-secret-privilege").put("nested", new JSONObject().put("url", "super-secret-nested")));
        check(cache.save("kugou-concept", cache.accountKey("kugou-concept"), new JSONArray().put(track), 1), "whitelisted metadata saves");
        String raw = store.get("liked-library", "kugou-concept");
        check(!raw.contains("super-secret") && !raw.contains("synthetic-concept-a") && !raw.contains("synthetic-netease-a"), "stored JSON has no credentials, raw response or playback URL");
        JSONObject loaded = cache.load("kugou-concept").getJSONArray("tracks").getJSONObject(0);
        check("77".equals(loaded.getString("albumId")) && "88".equals(loaded.getString("albumAudioId")), "Concept playback lookup identifiers are retained");
        check(loaded.getJSONObject("privilege").getLong("pl") == 999000 && !loaded.getJSONObject("privilege").has("token"), "only quality and account privilege fields survive");
        JSONObject unsafeArtwork = song("netease", "unsafe").put("artwork", "https://user:super-secret-password@images.invalid/cover.jpg?token=super-secret-query");
        check(cache.save("netease", cache.accountKey("netease"), new JSONArray().put(unsafeArtwork), 1), "unsafe artwork can be omitted without losing song metadata");
        check(!store.get("liked-library", "netease").contains("super-secret"), "artwork cannot smuggle URL credentials into a cache");
    }

    private static void clearRemovesOnlyRequestedLibrary() throws Exception {
        Memory store = loggedIn(); LikedLibraryCache cache = new LikedLibraryCache(store);
        String cookies = store.get("netease", "cookies"), token = store.get("kugou-concept", "token");
        cache.save("netease", cache.accountKey("netease"), new JSONArray(), 0);
        cache.save("kugou-concept", cache.accountKey("kugou-concept"), new JSONArray(), 0);
        cache.clear("netease");
        check(cache.load("netease") == null && cache.load("kugou-concept") != null, "clear removes only that platform's cached library");
        check(cookies.equals(store.get("netease", "cookies")) && token.equals(store.get("kugou-concept", "token")), "clearing library never clears login credentials");
    }

    private static void corruptOrUnownedSnapshotsAreIgnored() throws Exception {
        Memory store = loggedIn(); LikedLibraryCache cache = new LikedLibraryCache(store);
        store.put("liked-library", "netease", "not-json"); check(cache.load("netease") == null, "corrupt JSON is not treated as a fresh empty library");
        store.put("liked-library", "netease", new JSONObject().put("tracks", new JSONArray()).put("total", 0).put("syncedAt", 10).toString());
        check(cache.load("netease") == null, "legacy unowned snapshot cannot appear under an arbitrary current account");
    }

    private static void savesDetachedMetadataAndReturnsDetachedCopies() throws Exception {
        Memory store = loggedIn(); LikedLibraryCache cache = new LikedLibraryCache(store);
        JSONObject track = song("netease", "1");
        check(cache.save("netease", cache.accountKey("netease"), new JSONArray().put(track), 1), "detached test save");
        track.put("title", "changed by caller");
        JSONObject first = cache.load("netease"); first.getJSONArray("tracks").getJSONObject(0).put("title", "changed after load");
        check("歌 1".equals(cache.load("netease").getJSONArray("tracks").getJSONObject(0).getString("title")), "caller mutations never modify persistent snapshot");
    }

    private static void publicHttpArtworkIsRetainedAsHttpsWithoutQueryOrFragment() throws Exception {
        String[] inputs = {
            "http://images.invalid/cover%20name.jpg?token=synthetic-signed#fragment",
            "http://images.invalid:80/cover%20name.jpg?token=synthetic-signed#fragment",
            "https://images.invalid/cover%20name.jpg?token=synthetic-signed#fragment"
        };
        for (String input : inputs) check("https://images.invalid/cover%20name.jpg".equals(cachedArtwork(input)),
                "public cover retains same host and raw path using HTTPS, with no credentials from query or fragment");
        String secureDefaultPort = cachedArtwork("https://images.invalid:443/cover.jpg");
        check(!secureDefaultPort.isEmpty() && secureDefaultPort.startsWith("https://images.invalid") && secureDefaultPort.endsWith("/cover.jpg"), "explicit HTTPS default port is accepted");
        check("https://images.invalid:8443/cover.jpg".equals(cachedArtwork("https://images.invalid:8443/cover.jpg")), "an existing explicit HTTPS port is preserved without broadening protocols");
    }

    private static void artworkRejectsCredentialsUnsupportedSchemesAndNonstandardHttpPorts() throws Exception {
        String[] unsafe = {
            "http://user:password@images.invalid/cover.jpg", "https://user:password@images.invalid/cover.jpg",
            "ftp://images.invalid/cover.jpg", "file:///cover.jpg", "javascript:cover.jpg", "//images.invalid/cover.jpg",
            "http://images.invalid:8080/cover.jpg", "http://images.invalid:443/cover.jpg"
        };
        for (String input : unsafe) check(cachedArtwork(input).isEmpty(), "unsafe artwork must not enter the encrypted metadata cache: " + input);
    }

    private static void recordingVersionSurvivesCacheForStrictSourceMatching() throws Exception {
        Memory store = loggedIn(); LikedLibraryCache cache = new LikedLibraryCache(store);
        JSONObject studio = song("netease", "versioned").put("version", "Studio").put("versionName", "Original").put("versionType", "studio");
        check(cache.save("netease", cache.accountKey("netease"), new JSONArray().put(studio), 1), "versioned recording saves");
        JSONObject restored = cache.load("netease").getJSONArray("tracks").getJSONObject(0);
        check("Studio".equals(restored.optString("version")) && "Original".equals(restored.optString("versionName"))
                && "studio".equals(restored.optString("versionType")), "complete version metadata survives restart");
        JSONObject live = new JSONObject(restored.toString()).put("provider", "kugou-concept").put("id", "another").put("version", "Live");
        check(!SongMatcher.sameRecording(restored, live), "cached studio cannot automatically switch to a separately tagged live version");
    }

    private static String cachedArtwork(String artwork) throws Exception {
        Memory store = loggedIn(); LikedLibraryCache cache = new LikedLibraryCache(store);
        JSONObject track = song("kugou-concept", "cover").put("artwork", artwork);
        check(cache.save("kugou-concept", cache.accountKey("kugou-concept"), new JSONArray().put(track), 1), "cover fixture saves without losing song metadata");
        String stored = store.get("liked-library", "kugou-concept");
        check(!stored.contains("http://") && !stored.contains("synthetic-signed"), "cache stores neither cleartext URLs nor signed query values");
        return cache.load("kugou-concept").getJSONArray("tracks").getJSONObject(0).optString("artwork");
    }

    private static JSONObject song(String provider, String id) throws Exception {
        return new JSONObject().put("provider", provider).put("id", id).put("title", "歌 " + id).put("artist", "歌手")
                .put("album", "专辑").put("artwork", "https://images.invalid/cover.jpg").put("durationMs", 210000)
                .put("maxQuality", "hires").put("accountQuality", "hires").put("available", true);
    }
    private static JSONObject cookies(String value) throws Exception { return new JSONObject().put("MUSIC_U", new JSONObject().put("value", value).put("expiresAt", 0)); }
    private static Memory loggedIn() throws Exception {
        Memory store = new Memory();
        store.put("netease", "cookies", cookies("synthetic-netease-a").toString());
        store.put("kugou-concept", "token", "synthetic-concept-a"); store.put("kugou-concept", "userid", "42");
        return store;
    }
    private static final class Memory implements SessionStore {
        final Map<String, Map<String, String>> values = new HashMap<String, Map<String, String>>();
        @Override public String get(String provider, String key) { Map<String, String> map = values.get(provider); return map == null || !map.containsKey(key) ? "" : map.get(key); }
        @Override public void put(String provider, String key, String value) { Map<String, String> map = values.get(provider); if (map == null) { map = new HashMap<String, String>(); values.put(provider, map); } if (value == null || value.isEmpty()) map.remove(key); else map.put(key, value); }
        @Override public void clear(String provider) { values.remove(provider); }
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
