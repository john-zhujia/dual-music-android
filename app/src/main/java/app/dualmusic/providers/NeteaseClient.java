package app.dualmusic.providers;

import app.dualmusic.core.HttpTransport;
import app.dualmusic.core.LyricsRepository;
import app.dualmusic.core.MusicProvider;
import app.dualmusic.core.PlaybackPolicy;
import app.dualmusic.core.SessionStore;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Direct NetEase account-authorized requests. Protocol references:
 * NeteaseCloudMusicApi 4.32.0, Copyright (c) 2013-2022 Binaryify, MIT.
 * https://github.com/Binaryify/NeteaseCloudMusicApi
 * This client never changes account entitlements and never retries at a lower quality.
 */
public final class NeteaseClient implements MusicProvider {
    private static final String BASE = "https://music.163.com";
    private static final String EAPI_BASE = "https://interface.music.163.com";
    private static final String HOST = "music.163.com";
    private static final String PRESET_KEY = "0CoJUm6Qyw8W8jud";
    private static final String IV = "0102030405060708";
    private static final String BASE62 = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final String PUBLIC_KEY =
            "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDgtQn2JZ34ZC28NWYpAUd98iZ37BUrX/aKzmFbt7clFSs6sXqHauqKWqdtLkF2KexO40H1YTX8z2lSgBBOAxLsvaklV8k4cBFK9snQXE9/DDaFt6Rr7iVZMldczhC0JNgTz+SHXT6CBHuX3e9SdB1Ua44oncaTWz7OBGLbCiK45wIDAQAB";
    private final SessionStore sessions;
    private final HttpTransport http;
    private final SecureRandom random;
    private final Object sessionLock = new Object();
    private long sessionEpoch;
    private String activeQrKey;
    private long likedGeneration;
    private LikedSnapshot likedSnapshot;

    public NeteaseClient(SessionStore sessions, HttpTransport http) {
        this(sessions, http, new SecureRandom());
    }

    NeteaseClient(SessionStore sessions, HttpTransport http, SecureRandom random) {
        if (sessions == null || http == null || random == null) throw new IllegalArgumentException("Missing client dependency");
        this.sessions = sessions;
        this.http = http;
        this.random = random;
    }

    @Override public String id() { return "netease"; }
    @Override public String label() { return "网易云音乐"; }

    @Override public JSONArray search(String query) throws Exception {
        long epoch = currentEpoch();
        if (query == null || query.trim().isEmpty()) return new JSONArray();
        JSONObject response = post("/cloudsearch/pc", new JSONObject().put("s", query.trim())
                .put("type", 1).put("limit", 30).put("offset", 0).put("total", true), epoch);
        requireCode(response, 200);
        JSONObject result = response.optJSONObject("result");
        JSONArray songs = result == null ? null : result.optJSONArray("songs");
        JSONArray normalized = new JSONArray();
        if (songs != null) {
            for (int i = 0; i < songs.length(); i++) {
                JSONObject song = songs.optJSONObject(i);
                if (song != null && !song.optString("id").isEmpty()) normalized.put(normalizeTrack(song, song.optJSONObject("privilege")));
            }
        }
        return normalized;
    }

    @Override public JSONObject createQr() throws Exception {
        long epoch;
        synchronized (sessionLock) {
            epoch = ++sessionEpoch;
            activeQrKey = null;
            likedGeneration++;
            likedSnapshot = null;
        }
        JSONObject response = post("/login/qrcode/unikey", new JSONObject().put("type", 3), epoch);
        requireCode(response, 200);
        String key = response.optString("unikey");
        if (key.isEmpty()) throw new IllegalStateException("网易云未返回登录二维码，请重试");
        synchronized (sessionLock) {
            requireCurrentEpoch(epoch);
            activeQrKey = key;
        }
        return new JSONObject().put("key", key).put("url", BASE + "/login?codekey=" + encode(key));
    }

    @Override public JSONObject pollQr(String key) throws Exception {
        if (key == null || key.isEmpty()) throw new IllegalArgumentException("Missing QR key");
        long epoch;
        synchronized (sessionLock) {
            requireActiveQr(key);
            epoch = sessionEpoch;
        }
        PendingReply reply = requestReply("/login/qrcode/client/login", new JSONObject().put("key", key).put("type", 3), epoch);
        JSONObject response = reply.body;
        int code = response.optInt("code", -1);
        String status;
        switch (code) {
            case 800: status = "expired"; break;
            case 801: status = "waiting"; break;
            case 802: status = "confirm"; break;
            case 803: status = "authorized"; break;
            default: throw new IllegalStateException("网易云登录状态暂不可用（" + code + "）");
        }
        JSONObject result = new JSONObject().put("status", status);
        String nickname = response.optString("nickname");
        if (!nickname.isEmpty()) result.put("displayName", nickname);
        synchronized (sessionLock) {
            requireCurrentEpoch(epoch);
            requireActiveQr(key);
            // Cookie installation and the account switch are one transaction. Any
            // request using the former account epoch must now fail before saving cookies.
            rememberCookiesLocked(reply.headers);
            if (code == 803) {
                sessionEpoch++;
                activeQrKey = null;
                likedGeneration++;
                likedSnapshot = null;
            }
        }
        return result;
    }

    @Override public JSONObject account() throws Exception {
        long epoch = currentEpoch();
        JSONObject response = post("/w/nuser/account/get", new JSONObject(), epoch);
        int code = response.optInt("code", -1);
        if (code != 200 && code != 301) requireCode(response, 200);
        JSONObject account = response.optJSONObject("account");
        JSONObject profile = response.optJSONObject("profile");
        boolean loggedIn = code == 200 && account != null && !account.isNull("id") && account.optLong("id") > 0;
        JSONObject result = new JSONObject().put("provider", id()).put("loggedIn", loggedIn);
        if (loggedIn) {
            result.put("userId", account.optString("id"));
            result.put("displayName", profile == null ? "网易云用户" : profile.optString("nickname", "网易云用户"));
            if (profile != null) result.put("avatar", profile.optString("avatarUrl"));
        }
        return result;
    }

    /** Read-only, account-scoped snapshot of the provider's actual liked playlist. */
    @Override public JSONObject likedSongsPage(String cursor, int limit) throws Exception {
        if (limit < 1 || limit > 200) throw new IllegalArgumentException("网易云喜欢歌单每页需为 1 至 200 首");
        if (cursor == null) cursor = "";
        LikedSnapshot snapshot;
        int offset;
        long epoch;
        long generation;
        synchronized (sessionLock) {
            epoch = sessionEpoch;
            if (cursor.isEmpty()) {
                generation = ++likedGeneration;
                likedSnapshot = null;
                snapshot = null;
                offset = 0;
            } else {
                snapshot = likedSnapshot;
                if (snapshot == null || snapshot.epoch != epoch || snapshot.generation != likedGeneration)
                    throw new IllegalStateException("网易云喜欢歌单已更新或账号已切换，请刷新");
                String prefix = snapshot.token + ":";
                if (!cursor.startsWith(prefix) || !cursor.substring(prefix.length()).matches("[1-9][0-9]{0,8}"))
                    throw new IllegalArgumentException("网易云喜欢歌单分页无效，请刷新");
                offset = Integer.parseInt(cursor.substring(prefix.length()));
                if (offset >= snapshot.ids.length) throw new IllegalArgumentException("网易云喜欢歌单分页已结束，请刷新");
                generation = snapshot.generation;
            }
        }
        if (snapshot == null) {
            snapshot = loadLikedSnapshot(epoch, generation);
            synchronized (sessionLock) {
                requireLikedGeneration(epoch, generation);
                likedSnapshot = snapshot;
            }
        }
        return likedPage(snapshot, offset, limit);
    }

    private LikedSnapshot loadLikedSnapshot(long epoch, long generation) throws Exception {
        JSONObject response = post("/w/nuser/account/get", new JSONObject(), epoch);
        if (response.optInt("code", -1) == 301) throw new IllegalStateException("请先登录网易云账号，再同步喜欢歌单");
        requireCode(response, 200);
        JSONObject account = response.optJSONObject("account");
        String uid = account == null ? "" : account.optString("id");
        if (!validNumericId(uid)) throw new IllegalStateException("请先登录网易云账号，再同步喜欢歌单");
        JSONObject selected = null;
        int offset = 0;
        boolean more;
        do {
            requireLikedOperation(epoch, generation);
            JSONObject lists = post("/user/playlist", new JSONObject().put("uid", uid).put("limit", 100)
                    .put("offset", offset).put("includeVideo", true), epoch);
            requireCode(lists, 200);
            JSONArray playlists = lists.optJSONArray("playlist");
            if (playlists == null) throw new IllegalStateException("网易云未返回歌单列表，请重试");
            for (int i = 0; i < playlists.length(); i++) {
                JSONObject playlist = playlists.optJSONObject(i);
                if (playlist == null || playlist.optInt("specialType", -1) != 5 || !uid.equals(ownerId(playlist))) continue;
                if (!validNumericId(playlist.optString("id"))) throw new IllegalStateException("网易云喜欢歌单标识无效，请重试");
                if (selected != null && !selected.optString("id").equals(playlist.optString("id")))
                    throw new IllegalStateException("网易云返回了多个喜欢歌单标识，暂时无法确定，请重试");
                selected = playlist;
            }
            more = lists.optBoolean("more", false);
            if (more && playlists.length() == 0) throw new IllegalStateException("网易云歌单分页暂不可用，请重试");
            offset += playlists.length();
        } while (more);
        if (selected == null) throw new IllegalStateException("网易云未明确返回本账号的喜欢歌单，请在官方客户端确认后刷新");
        requireLikedOperation(epoch, generation);
        String libraryId = selected.optString("id");
        JSONObject detail = post("/v6/playlist/detail", new JSONObject().put("id", libraryId).put("n", 100000).put("s", 0), epoch);
        requireCode(detail, 200);
        JSONObject playlist = detail.optJSONObject("playlist");
        if (playlist == null || !libraryId.equals(playlist.optString("id"))) throw new IllegalStateException("网易云喜欢歌单详情暂不可用，请重试");
        String owner = ownerId(playlist);
        if (!owner.isEmpty() && !uid.equals(owner)) throw new IllegalStateException("网易云喜欢歌单账号不匹配，请重新登录");
        JSONArray trackIds = playlist.optJSONArray("trackIds");
        if (trackIds == null) throw new IllegalStateException("网易云未返回喜欢歌单的完整曲目列表，请重试");
        int total = playlist.optInt("trackCount", trackIds.length());
        if (total > trackIds.length()) throw new IllegalStateException("网易云返回的喜欢歌单曲目不完整，请重试");
        String[] ids = new String[trackIds.length()];
        for (int i = 0; i < ids.length; i++) {
            JSONObject entry = trackIds.optJSONObject(i);
            String id = entry == null ? "" : entry.optString("id");
            if (!validNumericId(id)) throw new IllegalStateException("网易云喜欢歌单包含无效曲目标识，请重试");
            ids[i] = id;
        }
        requireLikedOperation(epoch, generation);
        return new LikedSnapshot(epoch, generation, libraryId, playlist.optString("name", selected.optString("name", "我喜欢的音乐")), ids);
    }

    private JSONObject likedPage(LikedSnapshot snapshot, int offset, int limit) throws Exception {
        requireLikedOperation(snapshot.epoch, snapshot.generation);
        int end = Math.min(snapshot.ids.length, offset + limit);
        JSONArray tracks = new JSONArray();
        if (offset < end) {
            JSONArray wanted = new JSONArray();
            for (int i = offset; i < end; i++) wanted.put(new JSONObject().put("id", Long.parseLong(snapshot.ids[i])));
            JSONObject detail = post("/v3/song/detail", new JSONObject().put("c", wanted.toString()), snapshot.epoch);
            requireCode(detail, 200);
            JSONArray songs = detail.optJSONArray("songs");
            if (songs == null) throw new IllegalStateException("网易云未返回歌曲详情，请重试");
            for (int i = offset; i < end; i++) {
                String id = snapshot.ids[i];
                JSONObject song = findById(songs, id);
                if (song == null) {
                    tracks.put(new JSONObject().put("provider", id()).put("id", id).put("title", "歌曲暂不可用")
                            .put("artist", "").put("album", "").put("artwork", "").put("durationMs", 0)
                            .put("maxQuality", "").put("accountQuality", "").put("available", false)
                            .put("unavailableReason", "网易云未返回此曲详情"));
                } else {
                    JSONObject privilege = findById(detail.optJSONArray("privileges"), id);
                    if (privilege == null) privilege = song.optJSONObject("privilege");
                    tracks.put(normalizeTrack(song, privilege));
                }
            }
        }
        synchronized (sessionLock) {
            requireLikedGeneration(snapshot.epoch, snapshot.generation);
            if (likedSnapshot != snapshot) throw new IllegalStateException("网易云喜欢歌单已更新，请刷新");
            boolean hasMore = end < snapshot.ids.length;
            return new JSONObject().put("provider", id()).put("libraryId", snapshot.libraryId).put("libraryName", snapshot.libraryName)
                    .put("tracks", tracks).put("total", snapshot.ids.length).put("hasMore", hasMore)
                    .put("nextCursor", hasMore ? snapshot.token + ":" + end : "");
        }
    }

    private void requireLikedOperation(long epoch, long generation) {
        synchronized (sessionLock) { requireLikedGeneration(epoch, generation); }
    }

    /** Must be called while holding sessionLock. */
    private void requireLikedGeneration(long epoch, long generation) {
        requireCurrentEpoch(epoch);
        if (generation != likedGeneration) throw new IllegalStateException("网易云喜欢歌单已更新，请刷新");
    }

    private static boolean validNumericId(String value) { return value.matches("[0-9]{1,18}") && Long.parseLong(value) > 0; }

    private static String ownerId(JSONObject playlist) {
        JSONObject creator = playlist.optJSONObject("creator");
        String value = creator == null ? "" : creator.optString("userId");
        return value.isEmpty() ? playlist.optString("userId") : value;
    }

    private static final class LikedSnapshot {
        final long epoch, generation;
        final String token = java.util.UUID.randomUUID().toString();
        final String libraryId, libraryName;
        final String[] ids;
        LikedSnapshot(long epoch, long generation, String libraryId, String libraryName, String[] ids) {
            this.epoch = epoch; this.generation = generation; this.libraryId = libraryId; this.libraryName = libraryName; this.ids = ids;
        }
    }

    @Override public JSONObject resolve(JSONObject track, String requestedQuality) throws Exception {
        long epoch = currentEpoch();
        if (track == null) throw new IllegalArgumentException("Missing track");
        String provider = track.optString("provider", id());
        if (!provider.isEmpty() && !id().equals(provider)) throw new IllegalArgumentException("Track belongs to another provider");
        String songId = track.optString("id");
        if (!songId.matches("[0-9]{1,18}") || Long.parseLong(songId) <= 0) throw new IllegalArgumentException("Invalid NetEase track ID");
        String wanted = requestedQuality == null ? "highest" : requestedQuality.trim().toLowerCase(Locale.ROOT);
        boolean highest = wanted.isEmpty() || "highest".equals(wanted) || "auto".equals(wanted) || "max".equals(wanted);
        if (!highest && !isQuality(wanted)) throw new IllegalArgumentException("Unsupported NetEase quality");

        if (highest) {
            JSONObject detail = post("/v3/song/detail", new JSONObject().put("c",
                    new JSONArray().put(new JSONObject().put("id", Long.parseLong(songId))).toString()), epoch);
            requireCode(detail, 200);
            JSONObject song = findById(detail.optJSONArray("songs"), songId);
            if (song == null) throw new IllegalStateException("网易云未返回歌曲详情，无法确认最高音质");
            JSONObject privilege = findById(detail.optJSONArray("privileges"), songId);
            if (privilege == null) privilege = song.optJSONObject("privilege");
            JSONObject current = normalizeTrack(song, privilege);
            wanted = current.optString("accountQuality");
            if (!isQuality(wanted)) wanted = current.optString("maxQuality");
            if (isSpatial(wanted)) wanted = ordinaryQuality(song);
            if (!isQuality(wanted)) throw new IllegalStateException("网易云未明确返回可用音质，请先登录或指定音质");
        }

        JSONObject response = post("/song/enhance/player/url/v1", new JSONObject()
                .put("ids", "[" + songId + "]").put("level", wanted).put("encodeType", "flac"), epoch);
        requireCode(response, 200);
        JSONArray data = response.optJSONArray("data");
        JSONObject media = data == null || data.length() == 0 ? null : data.optJSONObject(0);
        if (media == null || media.isNull("url") || media.optString("url").isEmpty()) {
            int code = media == null ? -1 : media.optInt("code", -1);
            throw new IllegalStateException("网易云当前账号无法播放此曲（" + code + "），请检查版权或账号权限");
        }
        if (media.has("code") && media.optInt("code") != 200) throw new IllegalStateException("网易云拒绝提供此曲音源");
        JSONObject trial = media.optJSONObject("freeTrialInfo");
        Object trialState = JSONObject.NULL;
        if (trial != null) trialState = Boolean.TRUE;
        else if (media.has("freeTrialInfo") && media.isNull("freeTrialInfo")) trialState = Boolean.FALSE;
        JSONObject result = new JSONObject().put("provider", id()).put("url", mediaUrl(media.optString("url")))
                .put("requestedQuality", wanted).put("quality", media.optString("level"))
                .put("bitrate", media.optLong("br", 0)).put("format", media.optString("type"))
                .put("durationMs", media.optLong("time", 0)).put("trial", trialState)
                .put("sourceCode", media.optInt("code", 200));
        if (trial != null) result.put("freeTrialInfo", trial);
        if (media.has("size")) result.put("size", media.optLong("size"));
        if (media.has("expi")) result.put("expiresInSeconds", media.optLong("expi"));
        if (highest) {
            result.put("catalogRequestedQuality", wanted);
            String actual = media.optString("level");
            int actualRank = PlaybackPolicy.qualityRank(actual);
            // A highest request is an account-authorized maximum query, not a
            // fixed minimum. Keep both the queried and verified returned grade.
            // Unknown grades still fail the normal playback gate.
            if (isQuality(actual) && actualRank > 0) {
                result.put("requestedQuality", actual);
                if (actualRank < PlaybackPolicy.qualityRank(wanted)) result.put("qualityNotice",
                        "网易云本次最高仅返回" + PlaybackPolicy.qualityLabel(actual)
                                + "（原查询 " + PlaybackPolicy.qualityLabel(wanted) + "）");
            }
        }
        return result;
    }

    @Override public JSONObject lyrics(JSONObject track) throws Exception {
        if (track == null) throw new IllegalArgumentException("Missing track");
        if (!id().equals(track.optString("provider",id()))) throw new IllegalArgumentException("Track belongs to another provider");
        String songId = track.optString("id");
        if (!songId.matches("[0-9]{1,18}") || Long.parseLong(songId) <= 0) throw new IllegalArgumentException("Invalid NetEase track ID");
        long epoch = currentEpoch();
        Map<String,String> headers = new LinkedHashMap<String,String>();
        headers.put("Accept","application/json");
        headers.put("Referer",BASE + "/");
        // Lyrics are publicly served by this official endpoint; never attach account cookies.
        HttpTransport.Response reply = http.request("GET",BASE + "/api/song/lyric?id=" + songId + "&lv=-1&tv=-1&kv=-1",headers,null);
        synchronized (sessionLock) { requireCurrentEpoch(epoch); }
        if (reply.status < 200 || reply.status >= 300) throw new IllegalStateException("网易云歌词请求失败（HTTP " + reply.status + "）");
        JSONObject response;
        try { response = reply.json(); }
        catch (Exception malformed) { throw new IllegalStateException("网易云歌词服务暂时不可用，请稍后重试"); }
        if (response.optInt("code",-1) != 200) throw new IllegalStateException("网易云暂未提供此曲歌词");
        return LyricsRepository.normalizeNetease(response);
    }

    @Override public void logout() {
        synchronized (sessionLock) {
            sessionEpoch++;
            activeQrKey = null;
            likedGeneration++;
            likedSnapshot = null;
            sessions.clear(id());
        }
    }

    @Override public void cancelPendingLogin() {
        synchronized (sessionLock) {
            sessionEpoch++;
            activeQrKey = null;
            likedGeneration++;
            likedSnapshot = null;
        }
    }

    private long currentEpoch() { synchronized (sessionLock) { return sessionEpoch; } }

    /** Must be called while holding sessionLock. */
    private void requireCurrentEpoch(long epoch) {
        if (epoch != sessionEpoch) throw new IllegalStateException("网易云操作已取消，请重新操作");
    }

    /** Must be called while holding sessionLock. */
    private void requireActiveQr(String key) {
        if (activeQrKey == null || !activeQrKey.equals(key)) throw new IllegalStateException("网易云登录二维码已取消或已更换");
    }

    private JSONObject normalizeTrack(JSONObject song, JSONObject privilege) throws Exception {
        JSONArray artists = song.optJSONArray("ar");
        if (artists == null) artists = song.optJSONArray("artists");
        StringBuilder artist = new StringBuilder();
        if (artists != null) {
            for (int i = 0; i < artists.length(); i++) {
                JSONObject item = artists.optJSONObject(i);
                if (item == null) continue;
                if (artist.length() > 0) artist.append(" / ");
                artist.append(item.optString("name"));
            }
        }
        JSONObject album = song.optJSONObject("al");
        if (album == null) album = song.optJSONObject("album");
        String catalogQuality = privilege == null ? "" : privilege.optString("maxBrLevel");
        if (!isQuality(catalogQuality)) catalogQuality = ordinaryQuality(song);
        JSONObject result = new JSONObject().put("provider", id()).put("id", song.optString("id"))
                .put("title", song.optString("name")).put("artist", artist.toString())
                .put("album", album == null ? "" : album.optString("name"))
                .put("artwork", album == null ? "" : album.optString("picUrl"))
                .put("durationMs", song.optLong("dt", song.optLong("duration", 0)))
                .put("maxQuality", catalogQuality)
                .put("accountQuality", privilege == null ? "" : privilege.optString("plLevel"));
        if (privilege != null) result.put("privilege", privilege);
        for (String field : new String[]{"version", "versionName", "versionType"}) {
            Object value = song.opt(field);
            if (value instanceof String && !((String) value).trim().isEmpty()) result.put(field, value);
        }
        return result;
    }

    private static JSONObject findById(JSONArray array, String id) {
        if (array == null) return null;
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item != null && id.equals(item.optString("id"))) return item;
        }
        return null;
    }

    private static String ordinaryQuality(JSONObject song) {
        String[] fields = {"hr", "sq", "h", "m", "l"};
        String[] levels = {"hires", "lossless", "exhigh", "higher", "standard"};
        for (int i = 0; i < fields.length; i++) {
            JSONObject data = song.optJSONObject(fields[i]);
            if (data != null && data.optLong("br", 0) > 0) return levels[i];
        }
        return "";
    }

    private static boolean isSpatial(String value) {
        return "jyeffect".equals(value) || "sky".equals(value) || "dolby".equals(value);
    }

    private static boolean isQuality(String value) {
        return "standard".equals(value) || "higher".equals(value) || "exhigh".equals(value)
                || "lossless".equals(value) || "hires".equals(value) || "jymaster".equals(value) || isSpatial(value);
    }

    private JSONObject post(String path, JSONObject payload, long epoch) throws Exception {
        PendingReply reply = requestReply(path, payload, epoch);
        synchronized (sessionLock) {
            requireCurrentEpoch(epoch);
            rememberCookiesLocked(reply.headers);
        }
        return reply.body;
    }

    private static final class PendingReply {
        final JSONObject body;
        final Map<String,List<String>> headers;
        PendingReply(JSONObject body, Map<String,List<String>> headers) { this.body = body; this.headers = headers; }
    }

    /** Performs network I/O without mutating the session from the response. */
    private PendingReply requestReply(String path, JSONObject payload, long epoch) throws Exception {
        boolean nativeQr = path.startsWith("/login/qrcode/");
        JSONObject cookies;
        JSONObject nativeHeader = null;
        synchronized (sessionLock) {
            requireCurrentEpoch(epoch);
            cookies = loadCookiesLocked();
            if (nativeQr) nativeHeader = nativeHeaders(cookies);
        }
        JSONObject csrf = cookies.optJSONObject("__csrf");
        payload.put("csrf_token", csrf == null ? "" : csrf.optString("value"));
        Map<String,String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/x-www-form-urlencoded");
        headers.put("Accept", "application/json");
        headers.put("Referer", BASE + "/");
        headers.put("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36");
        headers.put("Cookie", cookieHeader(cookies));
        // Current native QR endpoints require the EAPI protocol used by the reference client.
        // This is selected directly, never as a retry around an authorization rejection.
        byte[] body;
        String url;
        if (nativeQr) {
            headers.put("User-Agent", "NeteaseMusicDesktop/3.1.17.204416");
            headers.put("Cookie", cookieHeader(cookies) + "; appver=3.1.17.204416");
            payload.put("header", nativeHeader).put("e_r", false);
            body = encryptedNativeForm("/api" + path, payload);
            url = EAPI_BASE + "/eapi" + path;
        } else {
            body = encryptedForm(payload);
            url = BASE + "/weapi" + path;
        }
        HttpTransport.Response response = http.request("POST", url, headers, body);
        synchronized (sessionLock) { requireCurrentEpoch(epoch); }
        if (response.status < 200 || response.status >= 300) throw new IllegalStateException("网易云网络请求失败（HTTP " + response.status + "）");
        JSONObject result;
        try { result = response.json(); }
        catch (Exception invalidJson) { throw new IllegalStateException("网易云返回了无法识别的数据，请稍后重试"); }
        synchronized (sessionLock) { requireCurrentEpoch(epoch); }
        return new PendingReply(result, response.headers);
    }

    private byte[] encryptedForm(JSONObject payload) throws Exception {
        StringBuilder secret = new StringBuilder();
        for (int i = 0; i < 16; i++) secret.append(BASE62.charAt(random.nextInt(BASE62.length())));
        String key = secret.toString();
        String params = aes(aes(payload.toString(), PRESET_KEY), key);
        PublicKey publicKey = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(PUBLIC_KEY)));
        Cipher rsa = Cipher.getInstance("RSA/ECB/NoPadding");
        rsa.init(Cipher.ENCRYPT_MODE, publicKey);
        byte[] encryptedKey = rsa.doFinal(secret.reverse().toString().getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder();
        for (byte value : encryptedKey) {
            int unsigned = value & 0xff;
            hex.append(Character.forDigit(unsigned >>> 4, 16)).append(Character.forDigit(unsigned & 15, 16));
        }
        return ("params=" + encode(params) + "&encSecKey=" + hex).getBytes(StandardCharsets.UTF_8);
    }

    private static String aes(String text, String key) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "AES"),
                new IvParameterSpec(IV.getBytes(StandardCharsets.UTF_8)));
        return Base64.getEncoder().encodeToString(cipher.doFinal(text.getBytes(StandardCharsets.UTF_8)));
    }

    private JSONObject nativeHeaders(JSONObject cookies) throws Exception {
        String deviceId = sessions.get(id(), "deviceId");
        if (deviceId == null || deviceId.isEmpty()) {
            deviceId = java.util.UUID.randomUUID().toString();
            sessions.put(id(), "deviceId", deviceId);
        }
        JSONObject header = new JSONObject().put("os", "pc").put("appver", "3.1.17.204416")
                .put("osver", "Microsoft-Windows-10-Professional-build-19045-64bit")
                .put("deviceId", deviceId).put("channel", "netease")
                .put("requestId", System.currentTimeMillis() + "_" + random.nextInt(10000));
        String[] names = {"__csrf", "MUSIC_U", "MUSIC_A"};
        for (String name : names) {
            JSONObject cookie = cookies.optJSONObject(name);
            if (cookie != null) header.put(name, cookie.optString("value"));
        }
        if (!header.has("__csrf")) header.put("__csrf", "");
        return header;
    }

    private static byte[] encryptedNativeForm(String path, JSONObject payload) throws Exception {
        String json = payload.toString();
        String digest = hex(MessageDigest.getInstance("MD5").digest(
                ("nobody" + path + "use" + json + "md5forencrypt").getBytes(StandardCharsets.UTF_8)));
        String envelope = path + "-36cd479b6b5-" + json + "-36cd479b6b5-" + digest;
        Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec("e82ckenh8dichen8".getBytes(StandardCharsets.UTF_8), "AES"));
        return ("params=" + hex(cipher.doFinal(envelope.getBytes(StandardCharsets.UTF_8))).toUpperCase(Locale.ROOT))
                .getBytes(StandardCharsets.UTF_8);
    }

    private static String hex(byte[] bytes) {
        StringBuilder value = new StringBuilder();
        for (byte item : bytes) value.append(Character.forDigit((item & 255) >>> 4, 16)).append(Character.forDigit(item & 15, 16));
        return value.toString();
    }

    private static String encode(String text) throws Exception { return URLEncoder.encode(text, "UTF-8"); }

    private JSONObject loadCookiesLocked() {
        String value = sessions.get(id(), "cookies");
        if (value == null || value.isEmpty()) return new JSONObject();
        try { return new JSONObject(value); }
        catch (Exception invalid) { return new JSONObject(); }
    }

    private String cookieHeader(JSONObject cookies) {
        StringBuilder result = new StringBuilder("os=pc");
        long now = System.currentTimeMillis();
        Iterator<String> keys = cookies.keys();
        while (keys.hasNext()) {
            String name = keys.next();
            JSONObject cookie = cookies.optJSONObject(name);
            if (cookie == null || !safeCookieName(name)) continue;
            long expiry = cookie.optLong("expiresAt", 0);
            String value = cookie.optString("value");
            if ((expiry != 0 && expiry <= now) || value.matches(".*[\\r\\n;].*")) continue;
            result.append("; ").append(name).append("=").append(value);
        }
        return result.toString();
    }

    private void rememberCookiesLocked(Map<String,List<String>> headers) throws Exception {
        JSONObject cookies = loadCookiesLocked();
        boolean changed = false;
        for (Map.Entry<String,List<String>> entry : headers.entrySet()) {
            if (entry.getKey() == null || !"set-cookie".equalsIgnoreCase(entry.getKey()) || entry.getValue() == null) continue;
            for (String raw : entry.getValue()) {
                try {
                    for (HttpCookie cookie : HttpCookie.parse(raw)) {
                        String domain = cookie.getDomain();
                        if (domain != null) {
                            domain = domain.toLowerCase(Locale.ROOT);
                            if (domain.startsWith(".")) domain = domain.substring(1);
                            if (!HOST.equals(domain)) continue;
                        }
                        if (!safeCookieName(cookie.getName())) continue;
                        if (cookie.getMaxAge() == 0 || cookie.getValue().isEmpty()) cookies.remove(cookie.getName());
                        else {
                            long age = cookie.getMaxAge();
                            long expires = age < 0 ? 0 : System.currentTimeMillis() + Math.min(age, 315360000L) * 1000L;
                            cookies.put(cookie.getName(), new JSONObject().put("value", cookie.getValue()).put("expiresAt", expires));
                        }
                        changed = true;
                    }
                } catch (IllegalArgumentException malformed) { /* Ignore malformed upstream cookie only. */ }
            }
        }
        if (changed) sessions.put(id(), "cookies", cookies.toString());
    }

    private static boolean safeCookieName(String name) { return name != null && name.matches("[A-Za-z0-9_.$-]+"); }

    private static void requireCode(JSONObject response, int expected) {
        int code = response.optInt("code", -1);
        if (code != expected) throw new IllegalStateException("网易云请求未成功（" + code + "），请检查登录与账号权限");
    }

    private static String mediaUrl(String url) throws Exception {
        URI parsed = new URI(url);
        String host = parsed.getHost();
        if ("http".equalsIgnoreCase(parsed.getScheme()) && host != null
                && (host.equals("music.126.net") || host.endsWith(".music.126.net"))) {
            url = "https" + url.substring(4);
            parsed = new URI(url);
        }
        if (!"https".equalsIgnoreCase(parsed.getScheme()) || parsed.getHost() == null || parsed.getUserInfo() != null) {
            throw new IllegalStateException("网易云未提供可安全播放的 HTTPS 音源");
        }
        return url;
    }
}
