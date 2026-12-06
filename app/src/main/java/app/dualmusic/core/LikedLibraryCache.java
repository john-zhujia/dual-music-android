package app.dualmusic.core;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Complete, account-bound liked-library snapshots in the encrypted SessionStore.
 * This cache never fetches or refreshes anything. Callers capture accountKey before
 * their manual sync and save only the assembled final page set with its full total.
 * A successful zero-total snapshot is valid; a failed/null/incomplete result is not.
 *
 * Only normalized metadata is persisted, including fields needed to look up the
 * original source at playback time. Credentials, raw replies, media URLs and
 * arbitrary nested objects are excluded. Public HTTP artwork on its default port
 * is upgraded on the same host; stored artwork is HTTPS-only, without userinfo,
 * query or fragment, so a signed URL cannot bring account material into this cache.
 * The enclosing owner value is a SHA-256 identity digest, never the credential.
 */
public final class LikedLibraryCache {
    private static final String NAMESPACE = "liked-library";
    private static final String[] TEXT_FIELDS = {"id", "hash", "title", "artist", "album", "albumId", "albumAudioId",
            "highHash", "flacHash", "320Hash", "ogg320Hash", "maxQuality", "accountQuality", "unavailableReason", "version", "versionName", "versionType"};
    private static final String[] BOOLEAN_FIELDS = {"qualityNeedsRefresh", "available", "unavailable"};
    private static final String[] PRIVILEGE_NUMBERS = {"st", "pl", "dl", "fl", "sp", "cp", "fee", "flag", "payed", "maxbr", "playMaxbr", "downloadMaxbr"};
    private static final String[] PRIVILEGE_LEVELS = {"maxBrLevel", "plLevel", "dlLevel", "flLevel"};
    private final SessionStore sessions;

    public LikedLibraryCache(SessionStore sessions) {
        if (sessions == null) throw new IllegalArgumentException("SessionStore is required");
        this.sessions = sessions;
    }

    public String accountKey(String provider) {
        if (!supported(provider)) return "";
        synchronized (sessions) {
            try {
                String identity;
                if ("netease".equals(provider)) {
                    String raw = sessions.get(provider, "cookies");
                    if (raw == null || raw.isEmpty()) return "";
                    JSONObject cookie = new JSONObject(raw).optJSONObject("MUSIC_U");
                    if (cookie == null) return "";
                    String value = cookie.optString("value");
                    long expiresAt = cookie.optLong("expiresAt", 0);
                    if (value.trim().isEmpty() || (expiresAt > 0 && expiresAt <= System.currentTimeMillis())) return "";
                    identity = provider + "\u0000" + value;
                } else {
                    String token = sessions.get(provider, "token"), user = sessions.get(provider, "userid");
                    if (token == null || token.trim().isEmpty() || user == null || user.trim().isEmpty() || "0".equals(user)) return "";
                    identity = provider + "\u0000" + token + "\u0000" + user;
                }
                byte[] digest = MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8));
                StringBuilder key = new StringBuilder(64);
                for (byte value : digest) key.append(Character.forDigit((value & 255) >>> 4, 16)).append(Character.forDigit(value & 15, 16));
                return key.toString();
            } catch (Exception unavailable) { return ""; }
        }
    }

    public JSONObject load(String provider) {
        if (!supported(provider)) return null;
        synchronized (sessions) {
            try {
                String owner = accountKey(provider);
                if (owner.isEmpty()) return null;
                String raw = sessions.get(NAMESPACE, provider);
                if (raw == null || raw.isEmpty()) return null;
                JSONObject stored = new JSONObject(raw);
                if (stored.optInt("version", -1) != 1 || !owner.equals(stored.optString("owner"))) return null;
                JSONArray tracks = stored.optJSONArray("tracks");
                long total = stored.optLong("total", -1), syncedAt = stored.optLong("syncedAt", -1);
                if (tracks == null || total < 0 || total != tracks.length() || syncedAt <= 0) return null;
                JSONArray safeTracks = sanitize(provider, tracks);
                if (safeTracks == null || !owner.equals(accountKey(provider))) return null;
                return new JSONObject().put("tracks", safeTracks).put("total", total).put("syncedAt", syncedAt);
            } catch (Exception unavailable) { return null; }
        }
    }

    public boolean save(String provider, String owner, JSONArray tracks, long total) {
        if (!supported(provider) || owner == null || owner.isEmpty() || tracks == null || total < 0 || total != tracks.length()) return false;
        try {
            JSONArray safeTracks = sanitize(provider, tracks);
            if (safeTracks == null) return false;
            synchronized (sessions) {
                if (!owner.equals(accountKey(provider))) return false;
                JSONObject stored = new JSONObject().put("version", 1).put("owner", owner).put("tracks", safeTracks)
                        .put("total", total).put("syncedAt", System.currentTimeMillis());
                sessions.put(NAMESPACE, provider, stored.toString());
                return true;
            }
        } catch (Exception unavailable) { return false; }
    }

    public void clear(String provider) {
        if (!supported(provider)) return;
        synchronized (sessions) { sessions.put(NAMESPACE, provider, ""); }
    }

    private static JSONArray sanitize(String provider, JSONArray tracks) throws Exception {
        JSONArray result = new JSONArray();
        for (int i = 0; i < tracks.length(); i++) {
            JSONObject track = tracks.optJSONObject(i);
            if (track == null || !provider.equals(track.optString("provider", provider))) return null;
            JSONObject safe = new JSONObject().put("provider", provider);
            for (String key : TEXT_FIELDS) {
                Object value = track.opt(key);
                if (value instanceof String) safe.put(key, value);
            }
            for (String key : BOOLEAN_FIELDS) {
                Object value = track.opt(key);
                if (value instanceof Boolean) safe.put(key, value);
            }
            if (track.has("durationMs")) {
                if (track.isNull("durationMs")) safe.put("durationMs", JSONObject.NULL);
                else copyNumber(track, safe, "durationMs");
            }
            String artwork = safeArtwork(track.optString("artwork"));
            if (!artwork.isEmpty()) safe.put("artwork", artwork);
            JSONObject privilege = track.optJSONObject("privilege");
            if (privilege != null) {
                JSONObject safePrivilege = new JSONObject();
                for (String key : PRIVILEGE_NUMBERS) copyNumber(privilege, safePrivilege, key);
                for (String key : PRIVILEGE_LEVELS) {
                    String value = privilege.optString(key);
                    if (value.matches("(?i)none|standard|higher|exhigh|lossless|hires|jyeffect|sky|jymaster|128|320|flac|high")) safePrivilege.put(key, value);
                }
                if (safePrivilege.length() > 0) safe.put("privilege", safePrivilege);
            }
            result.put(safe);
        }
        return result;
    }

    private static void copyNumber(JSONObject source, JSONObject destination, String key) throws Exception {
        Object value = source.opt(key);
        if (value instanceof Number) destination.put(key, ((Number) value).longValue());
        else if (value instanceof String && ((String) value).matches("-?[0-9]{1,18}")) destination.put(key, Long.parseLong((String) value));
    }

    private static String safeArtwork(String value) {
        try {
            URI uri = new URI(value);
            if (uri.getHost() == null || uri.getUserInfo() != null) return "";
            String authority = uri.getRawAuthority();
            if ("http".equalsIgnoreCase(uri.getScheme())) {
                if (uri.getPort() != -1 && uri.getPort() != 80) return "";
                // HTTP's explicit default port must not become HTTPS port 80.
                if (uri.getPort() == 80) authority = authority.substring(0, authority.length() - 3);
            } else if (!"https".equalsIgnoreCase(uri.getScheme())) return "";
            return "https://" + authority + (uri.getRawPath() == null ? "" : uri.getRawPath());
        } catch (Exception invalid) { return ""; }
    }

    private static boolean supported(String provider) { return "netease".equals(provider) || "kugou-concept".equals(provider); }
}
