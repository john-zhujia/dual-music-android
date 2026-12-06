package app.dualmusic.core;

import org.json.JSONArray;
import org.json.JSONObject;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Read-only views of the combined liked library; no network or playback calls.
 *
 * Recordings match by the full normalized title, explicit version metadata and
 * complete artist credits. Version words are never stripped. When both lengths
 * are known, a difference over three seconds keeps recordings separate; when
 * either is unknown the complete title and credits are sufficient. Incomplete
 * metadata matches only a repeated nonempty provider/id pair.
 *
 * All views keep the first liked position. A better available source may replace
 * its entry at that position: explicit restrictions lose to unknown access,
 * confirmed access beats unknown access, and Netease wins otherwise equal access
 * to preserve the user's preferred source. No metadata or quality is rewritten;
 * the normal playback authorization and quality checks still apply.
 *
 * Collaborators split only at a slash surrounded by spaces, a Chinese list
 * comma, or a semicolon. AC/DC, comma-containing names and ampersand band names
 * remain intact. A collaboration belongs to every clearly credited artist.
 */
public final class ArtistLibrary {
    // Android's ICU compilation is expensive: these fixed expressions are shared
    // across records and calls; every operation still uses its own Matcher.
    private static final Pattern WHITESPACE = Pattern.compile("[\\p{Z}\\s]+");
    private static final Pattern CREDIT_SEPARATOR = Pattern.compile("\\s+/\\s+|[、;；]");
    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");
    private static final Pattern NON_LETTERS_OR_NUMBERS = Pattern.compile("[^\\p{L}\\p{N}]+");
    private ArtistLibrary() {}

    /** Search title and artist with every whitespace-separated query term. */
    public static List<JSONObject> search(List<JSONObject> tracks, String query) {
        String queryText = compatibility(query);
        List<String> terms = new ArrayList<String>();
        for (String part : WHITESPACE.split(queryText)) {
            String term = normalize(part);
            if (!term.isEmpty()) terms.add(term);
        }
        List<JSONObject> result = new ArrayList<JSONObject>();
        for (Entry entry : unique(tracks)) {
            JSONObject track = entry.track;
            String title = normalize(track.optString("title"));
            String artist = normalize(track.optString("artist"));
            boolean matches = true;
            for (String term : terms) {
                if (!title.contains(term) && !artist.contains(term)) { matches = false; break; }
            }
            if (matches) result.add(track);
        }
        return result;
    }

    /** minimumCount=9 implements the user's strictly-more-than-eight rule. */
    public static List<JSONObject> playlists(List<JSONObject> tracks, int minimumCount) {
        Map<String, ArtistGroup> groups = new LinkedHashMap<String, ArtistGroup>();
        for (Entry entry : unique(tracks)) {
            for (Map.Entry<String, String> credit : artists(entry.track.optString("artist")).entrySet()) {
                ArtistGroup group = groups.get(credit.getKey());
                if (group == null) {
                    group = new ArtistGroup(credit.getKey(), credit.getValue());
                    groups.put(credit.getKey(), group);
                }
                group.tracks.put(entry.track);
            }
        }
        List<ArtistGroup> sorted = new ArrayList<ArtistGroup>();
        for (ArtistGroup group : groups.values()) if (group.tracks.length() >= Math.max(1, minimumCount)) sorted.add(group);
        Collections.sort(sorted, new Comparator<ArtistGroup>() {
            @Override public int compare(ArtistGroup a, ArtistGroup b) {
                int count = Integer.compare(b.tracks.length(), a.tracks.length());
                return count != 0 ? count : a.id.compareTo(b.id);
            }
        });
        List<JSONObject> result = new ArrayList<JSONObject>();
        for (ArtistGroup group : sorted) {
            try {
                result.add(new JSONObject().put("id", group.id).put("title", group.artist)
                        .put("artist", group.artist).put("count", group.tracks.length()).put("tracks", group.tracks));
            } catch (Exception invalidMetadata) {
                throw new IllegalStateException("Could not construct artist playlist", invalidMetadata);
            }
        }
        return result;
    }

    private static List<Entry> unique(List<JSONObject> tracks) {
        List<Entry> entries = new ArrayList<Entry>();
        Map<String, List<Entry>> recordings = new LinkedHashMap<String, List<Entry>>();
        if (tracks == null) return entries;
        for (JSONObject track : tracks) {
            if (track == null) continue;
            String key = recordingKey(track);
            long duration = Math.max(0, track.optLong("durationMs", 0));
            List<Entry> bucket = key.isEmpty() ? null : recordings.get(key);
            Entry duplicate = null;
            if (bucket != null) {
                for (Entry candidate : bucket) {
                    if (duration == 0 || candidate.duration == 0 || Math.abs(duration - candidate.duration) <= 3000) {
                        duplicate = candidate;
                        break;
                    }
                }
            }
            if (duplicate == null) {
                Entry entry = new Entry(track, duration);
                entries.add(entry);
                if (!key.isEmpty()) {
                    if (bucket == null) { bucket = new ArrayList<Entry>(); recordings.put(key, bucket); }
                    bucket.add(entry);
                }
            } else {
                if (duplicate.duration == 0 && duration > 0) duplicate.duration = duration;
                if (sourceScore(track) > sourceScore(duplicate.track)) duplicate.track = track;
            }
        }
        return entries;
    }

    private static String recordingKey(JSONObject track) {
        String title = normalize(track.optString("title"));
        TreeSet<String> credits = new TreeSet<String>(artists(track.optString("artist")).keySet());
        if (title.isEmpty() || credits.isEmpty()) {
            String provider = track.optString("provider"), id = track.optString("id");
            return provider.isEmpty() || id.isEmpty() ? "" : "id\u0000" + provider + "\u0000" + id;
        }
        String version = normalize(track.optString("version")) + "\u0000"
                + normalize(track.optString("versionName")) + "\u0000" + normalize(track.optString("versionType"));
        return "recording\u0000" + title + "\u0000" + credits.toString() + "\u0000" + version;
    }

    private static Map<String, String> artists(String value) {
        Map<String, String> result = new LinkedHashMap<String, String>();
        String text = compatibility(value);
        for (String name : CREDIT_SEPARATOR.split(text)) {
            String display = WHITESPACE.matcher(name.trim()).replaceAll(" ");
            String key = normalize(display);
            if (!key.isEmpty() && !result.containsKey(key)) result.put(key, display);
        }
        return result;
    }

    private static int sourceScore(JSONObject track) {
        boolean denied = (track.has("available") && !track.isNull("available") && !track.optBoolean("available", true))
                || track.optBoolean("unavailable", false) || track.optBoolean("authorizationDenied", false)
                || (track.has("playable") && !track.isNull("playable") && !track.optBoolean("playable", true));
        boolean confirmed = track.optBoolean("available", false) || track.optBoolean("playable", false);
        JSONObject privilege = track.optJSONObject("privilege");
        if (privilege != null) {
            if (privilege.has("st") && !privilege.isNull("st") && privilege.optLong("st", 0) < 0) denied = true;
            if (privilege.has("pl") && !privilege.isNull("pl")) {
                long playBitrate = privilege.optLong("pl", -1);
                if (playBitrate <= 0) denied = true;
                else confirmed = true;
            }
            String level = privilege.optString("plLevel");
            if ("none".equalsIgnoreCase(level)) denied = true;
        }
        int access = denied ? 0 : confirmed ? 2 : 1;
        return access * 10 + ("netease".equals(track.optString("provider")) ? 1 : 0);
    }

    private static String compatibility(String value) {
        return Normalizer.normalize(value == null ? "" : value, Normalizer.Form.NFKC);
    }

    private static String normalize(String value) {
        String decomposed = Normalizer.normalize(compatibility(value), Normalizer.Form.NFD);
        String unaccented = DIACRITICS.matcher(decomposed).replaceAll("").toLowerCase(Locale.ROOT);
        return NON_LETTERS_OR_NUMBERS.matcher(unaccented).replaceAll("");
    }

    private static final class Entry {
        JSONObject track;
        long duration;
        Entry(JSONObject track, long duration) { this.track = track; this.duration = duration; }
    }

    private static final class ArtistGroup {
        final String id, artist;
        final JSONArray tracks = new JSONArray();
        ArtistGroup(String id, String artist) { this.id = id; this.artist = artist; }
    }
}
