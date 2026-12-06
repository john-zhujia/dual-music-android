package app.dualmusic.providers;

import app.dualmusic.core.HttpTransport;
import app.dualmusic.core.MusicProvider;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;

/** Real WEAPI envelopes and synthetic account/library fixtures only. */
public final class NeteaseLikedSongsTest {
    public static void main(String[] args) throws Exception {
        choosesOwnedSpecialPlaylistAndKeepsOriginalOrder();
        readsEveryTrackBeyondOneThousandWithoutRefetchingSnapshot();
        preservesMissingDetailsAndMatchesPrivilegesById();
        emptyLibraryIsAValidSuccessfulPage();
        scansPlaylistPagesAndDoesNotGuessUnmarkedLists();
        invalidCursorAndPageSizeFailBeforeNetwork();
        refreshingInvalidatesPreviousCursors();
        logoutAndLoginSwitchInvalidateOldCursors();
        staleRefreshCannotReplaceNewSnapshot();
        staleDetailReplyCannotReturnAnOldAccountLibrary();
        errorsDoNotTurnIntoEmptyLibrariesOrLeakResponseBodies();
        incompleteTrackIdSnapshotsFailClearly();
        System.out.println("NeteaseLikedSongsTest: 12 tests passed");
    }

    static void choosesOwnedSpecialPlaylistAndKeepsOriginalOrder() throws Exception {
        LibraryHttp http = new LibraryHttp(3);
        http.playlists = new JSONArray()
                .put(list("88", "99", 0, "普通歌单"))
                .put(list("89", "111", 5, "别人的喜欢"))
                .put(list("90", "99", 5, "我喜欢的音乐"));
        http.reverseDetails = true;
        JSONObject page = client(http).likedSongsPage("", 2);
        eq("netease", page.getString("provider"), "provider");
        eq("90", page.getString("libraryId"), "owned special playlist chosen");
        eq("我喜欢的音乐", page.getString("libraryName"), "actual library label");
        eq(3, page.getInt("total"), "total includes unloaded items");
        JSONArray tracks = page.getJSONArray("tracks");
        eq("1000", tracks.getJSONObject(0).getString("id"), "playlist order before response order");
        eq("1001", tracks.getJSONObject(1).getString("id"), "second original ID");
        eq("hires", tracks.getJSONObject(0).getString("accountQuality"), "account privilege retained");
        eq("jymaster", tracks.getJSONObject(0).getString("maxQuality"), "catalog quality retained");
        Request playlist = http.requestFor("/user/playlist", 0);
        eq("99", playlist.payload.getString("uid"), "logged-in own uid");
        truth(playlist.payload.getBoolean("includeVideo"), "real user-playlist request shape");
        Request detail = http.requestFor("/v6/playlist/detail", 0);
        eq("90", detail.payload.getString("id"), "selected real playlist ID");
        truth(detail.payload.getInt("n") >= 1000, "full playlist detail requested");
        eq("https://music.163.com/weapi/v3/song/detail", http.requestFor("/v3/song/detail", 0).url, "detail uses direct WEAPI");
        truth(page.getBoolean("hasMore") && !page.getString("nextCursor").isEmpty(), "opaque continuation supplied");
    }

    static void readsEveryTrackBeyondOneThousandWithoutRefetchingSnapshot() throws Exception {
        LibraryHttp http = new LibraryHttp(1207);
        MusicProvider provider = client(http);
        String cursor = "";
        int seen = 0;
        do {
            JSONObject page = provider.likedSongsPage(cursor, 200);
            eq(1207, page.getInt("total"), "full total remains stable");
            JSONArray tracks = page.getJSONArray("tracks");
            truth(tracks.length() <= 200, "bounded song detail batches");
            for (int i = 0; i < tracks.length(); i++) eq(String.valueOf(1000 + seen++), tracks.getJSONObject(i).getString("id"), "no omissions across page boundary");
            cursor = page.getString("nextCursor");
            eq(!cursor.isEmpty(), page.getBoolean("hasMore"), "cursor and hasMore agree");
        } while (!cursor.isEmpty());
        eq(1207, seen, "not truncated at 100 or 1000");
        eq(1, http.count("/w/nuser/account/get"), "snapshot has one account lookup");
        eq(1, http.count("/v6/playlist/detail"), "track IDs fetched once per snapshot");
        eq(7, http.count("/v3/song/detail"), "seven bounded detail requests");
    }

    static void preservesMissingDetailsAndMatchesPrivilegesById() throws Exception {
        LibraryHttp http = new LibraryHttp(3);
        http.missingId = "1001";
        http.reverseDetails = true;
        JSONArray tracks = client(http).likedSongsPage("", 3).getJSONArray("tracks");
        eq(3, tracks.length(), "missing detail retains a row");
        JSONObject missing = tracks.getJSONObject(1);
        eq("1001", missing.getString("id"), "missing original identity retained");
        truth(!missing.getBoolean("available"), "missing detail marked unavailable");
        truth(!missing.optString("unavailableReason").isEmpty(), "missing reason is visible");
        eq("lossless", tracks.getJSONObject(2).getString("accountQuality"), "privilege joined by ID not response position");
        eq("hires", tracks.getJSONObject(0).getString("accountQuality"), "first independent privilege");
    }

    static void emptyLibraryIsAValidSuccessfulPage() throws Exception {
        LibraryHttp http = new LibraryHttp(0);
        JSONObject page = client(http).likedSongsPage("", 100);
        eq(0, page.getInt("total"), "empty total");
        eq(0, page.getJSONArray("tracks").length(), "empty tracks");
        truth(!page.getBoolean("hasMore") && page.getString("nextCursor").isEmpty(), "empty has no continuation");
        eq(0, http.count("/v3/song/detail"), "empty list needs no song detail request");
    }

    static void scansPlaylistPagesAndDoesNotGuessUnmarkedLists() throws Exception {
        LibraryHttp http = new LibraryHttp(1);
        http.playlists = new JSONArray().put(list("88", "99", 0, "普通歌单"));
        http.likedOnSecondPlaylistPage = true;
        eq("90", client(http).likedSongsPage("", 100).getString("libraryId"), "follow more to find own likes");
        eq(1, http.requestFor("/user/playlist", 1).payload.getInt("offset"), "offset follows actual page length");
        LibraryHttp unmarked = new LibraryHttp(1);
        unmarked.playlists = new JSONArray().put(list("88", "99", 0, "我喜欢的音乐"));
        fails(() -> client(unmarked).likedSongsPage("", 100), "missing marker must not guess first list");
        eq(0, unmarked.count("/v6/playlist/detail"), "unverified list never fetched");
        LibraryHttp ambiguous = new LibraryHttp(1);
        ambiguous.playlists.put(list("91", "99", 5, "第二个喜欢标识"));
        fails(() -> client(ambiguous).likedSongsPage("", 100), "ambiguous markers cannot silently pick one");
    }

    static void invalidCursorAndPageSizeFailBeforeNetwork() throws Exception {
        LibraryHttp http = new LibraryHttp(3);
        MusicProvider provider = client(http);
        fails(() -> provider.likedSongsPage("not-a-issued-cursor", 100), "foreign cursor");
        fails(() -> provider.likedSongsPage("", 0), "zero limit");
        fails(() -> provider.likedSongsPage("", 201), "oversized limit");
        eq(0, http.requests.size(), "invalid page arguments rejected before network");
        String cursor = provider.likedSongsPage("", 1).getString("nextCursor");
        LibraryHttp otherHttp = new LibraryHttp(3);
        fails(() -> client(otherHttp).likedSongsPage(cursor, 1), "cursor belongs to its provider instance");
        eq(0, otherHttp.requests.size(), "foreign snapshot cannot make account requests");
    }

    static void refreshingInvalidatesPreviousCursors() throws Exception {
        LibraryHttp http = new LibraryHttp(3);
        MusicProvider provider = client(http);
        String old = provider.likedSongsPage("", 1).getString("nextCursor");
        provider.likedSongsPage("", 1);
        int count = http.requests.size();
        fails(() -> provider.likedSongsPage(old, 1), "refresh invalidates old continuation");
        eq(count, http.requests.size(), "stale refresh cursor rejected locally");
    }

    static void logoutAndLoginSwitchInvalidateOldCursors() throws Exception {
        for (boolean logout : new boolean[] {false, true}) {
            LibraryHttp http = new LibraryHttp(3);
            MusicProvider provider = client(http);
            String cursor = provider.likedSongsPage("", 1).getString("nextCursor");
            if (logout) provider.logout(); else provider.cancelPendingLogin();
            int count = http.requests.size();
            fails(() -> provider.likedSongsPage(cursor, 1), "session epoch invalidates cursor");
            eq(count, http.requests.size(), "stale account cursor rejected before network");
        }
    }

    static void staleRefreshCannotReplaceNewSnapshot() throws Exception {
        LibraryHttp base = new LibraryHttp(3);
        BlockingHttp http = new BlockingHttp(base, "/v6/playlist/detail");
        MusicProvider provider = NeteaseClientTest.client(new NeteaseClientTest.MemoryStore(), http);
        AtomicReference<Throwable> error = new AtomicReference<>();
        Thread pending = NeteaseClientTest.start(error, () -> provider.likedSongsPage("", 1));
        truth(http.started.await(3, TimeUnit.SECONDS), "old snapshot is in transport");
        JSONObject fresh;
        try { fresh = provider.likedSongsPage("", 1); }
        finally { http.release.countDown(); }
        pending.join(3000);
        truth(error.get() instanceof IllegalStateException, "older refresh reports stale generation");
        eq("1001", provider.likedSongsPage(fresh.getString("nextCursor"), 1).getJSONArray("tracks").getJSONObject(0).getString("id"), "new snapshot remains usable");
    }

    static void staleDetailReplyCannotReturnAnOldAccountLibrary() throws Exception {
        LibraryHttp base = new LibraryHttp(3);
        BlockingHttp http = new BlockingHttp(base, "/v3/song/detail");
        MusicProvider provider = NeteaseClientTest.client(new NeteaseClientTest.MemoryStore(), http);
        AtomicReference<Throwable> error = new AtomicReference<>();
        Thread pending = NeteaseClientTest.start(error, () -> provider.likedSongsPage("", 1));
        truth(http.started.await(3, TimeUnit.SECONDS), "song detail blocked");
        try { NeteaseClientTest.completesWhileNetworkBlocked(provider::cancelPendingLogin); }
        finally { http.release.countDown(); }
        pending.join(3000);
        truth(error.get() instanceof IllegalStateException, "account switch rejects old account page");
    }

    static void errorsDoNotTurnIntoEmptyLibrariesOrLeakResponseBodies() throws Exception {
        for (String failure : new String[] {"logged-out", "playlist-denied", "detail-denied", "song-denied", "private-body"}) {
            LibraryHttp http = new LibraryHttp(3);
            http.failure = failure;
            try { client(http).likedSongsPage("", 1); throw new AssertionError("error must not be empty success: " + failure); }
            catch (IllegalStateException expected) { truth(!expected.getMessage().contains("private-token-fixture"), "redacted upstream failure"); }
        }
    }

    static void incompleteTrackIdSnapshotsFailClearly() throws Exception {
        LibraryHttp http = new LibraryHttp(2);
        http.expectedCount = 1207;
        fails(() -> client(http).likedSongsPage("", 100), "truncated server trackIds are not complete");
        eq(0, http.count("/v3/song/detail"), "do not present incomplete snapshot as complete");
    }

    static MusicProvider client(HttpTransport http) throws Exception { return NeteaseClientTest.client(new NeteaseClientTest.MemoryStore(), http); }
    static JSONObject list(String id, String uid, int special, String name) throws Exception {
        return new JSONObject().put("id", id).put("name", name).put("specialType", special).put("creator", new JSONObject().put("userId", uid));
    }
    static void fails(NeteaseClientTest.CheckedAction action, String message) throws Exception {
        try { action.run(); throw new AssertionError(message); }
        catch (IllegalArgumentException | IllegalStateException expected) { /* Expected local/protocol rejection. */ }
    }
    static void truth(boolean value, String message) { NeteaseClientTest.truth(value, message); }
    static void eq(Object expected, Object actual, String message) { NeteaseClientTest.eq(expected, actual, message); }

    static final class Request { String url; JSONObject payload; }
    static final class LibraryHttp implements HttpTransport {
        final int count;
        final List<Request> requests = Collections.synchronizedList(new ArrayList<Request>());
        JSONArray playlists;
        boolean reverseDetails, likedOnSecondPlaylistPage;
        String missingId = "", failure = "";
        int expectedCount;
        LibraryHttp(int count) throws Exception { this.count = count; expectedCount = count; playlists = new JSONArray().put(list("90", "99", 5, "我喜欢的音乐")); }
        public Response request(String method, String url, Map<String,String> headers, byte[] body) throws Exception {
            eq("POST", method, "only normal read API calls");
            truth(url.startsWith("https://music.163.com/weapi/"), "only own provider HTTPS API");
            Request request = new Request(); request.url = url; request.payload = NeteaseClientTest.decrypt(url, body); requests.add(request);
            JSONObject reply;
            if ("private-body".equals(failure)) return new Response(403, "private-token-fixture", Collections.<String,List<String>>emptyMap());
            if (url.endsWith("/w/nuser/account/get")) reply = "logged-out".equals(failure) ? new JSONObject().put("code", 301).put("account", JSONObject.NULL)
                    : new JSONObject().put("code", 200).put("account", new JSONObject().put("id", 99));
            else if (url.endsWith("/user/playlist")) {
                boolean next = request.payload.optInt("offset") > 0;
                reply = new JSONObject().put("code", "playlist-denied".equals(failure) ? 403 : 200)
                        .put("playlist", likedOnSecondPlaylistPage && next ? new JSONArray().put(list("90", "99", 5, "我喜欢的音乐")) : playlists)
                        .put("more", likedOnSecondPlaylistPage && !next);
            } else if (url.endsWith("/v6/playlist/detail")) {
                JSONArray ids = new JSONArray(); for (int i = 0; i < count; i++) ids.put(new JSONObject().put("id", 1000 + i));
                reply = new JSONObject().put("code", "detail-denied".equals(failure) ? 403 : 200).put("playlist", list("90", "99", 5, "我喜欢的音乐").put("trackCount", expectedCount).put("trackIds", ids));
            } else if (url.endsWith("/v3/song/detail")) {
                JSONArray wanted = new JSONArray(request.payload.getString("c"));
                truth(wanted.length() <= 200, "bounded request count");
                JSONArray songs = new JSONArray(), privileges = new JSONArray();
                for (int step = 0; step < wanted.length(); step++) {
                    int i = reverseDetails ? wanted.length() - 1 - step : step;
                    String id = wanted.getJSONObject(i).optString("id");
                    if (!id.equals(missingId)) songs.put(new JSONObject().put("id", id).put("name", "合成测试曲目").put("dt", 240000)
                            .put("ar", new JSONArray().put(new JSONObject().put("name", "测试歌手"))).put("al", new JSONObject().put("name", "测试专辑")));
                    privileges.put(new JSONObject().put("id", id).put("plLevel", "1000".equals(id) ? "hires" : "lossless").put("maxBrLevel", "jymaster"));
                }
                reply = new JSONObject().put("code", "song-denied".equals(failure) ? 403 : 200).put("songs", songs).put("privileges", privileges);
            } else throw new AssertionError("unexpected endpoint");
            return new Response(200, reply.toString(), Collections.<String,List<String>>emptyMap());
        }
        int count(String suffix) { int result = 0; for (Request item : requests) if (item.url.endsWith(suffix)) result++; return result; }
        Request requestFor(String suffix, int index) { for (Request item : requests) if (item.url.endsWith(suffix) && index-- == 0) return item; throw new AssertionError("request missing"); }
    }
    static final class BlockingHttp implements HttpTransport {
        final LibraryHttp delegate;
        final String suffix;
        final CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        boolean blocked;
        BlockingHttp(LibraryHttp delegate, String suffix) { this.delegate = delegate; this.suffix = suffix; }
        public Response request(String method, String url, Map<String,String> headers, byte[] body) throws Exception {
            Response response;
            boolean block;
            synchronized (this) { response = delegate.request(method, url, headers, body); block = !blocked && url.endsWith(suffix); if (block) blocked = true; }
            if (block) { started.countDown(); if (!release.await(5, TimeUnit.SECONDS)) throw new AssertionError("test network gate timeout"); }
            return response;
        }
    }
}
