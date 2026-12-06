package app.dualmusic.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Bounded, read-only same-recording lookup combining complete account metadata and normal search. */
public final class TrackCandidates {
    private final Map<String,MusicProvider> providers;
    private final LikedLibraryCache cache;

    public TrackCandidates(Map<String,MusicProvider> providers, LikedLibraryCache cache) {
        if (providers == null) throw new IllegalArgumentException("Music providers are required");
        this.providers = providers;
        this.cache = cache;
    }

    public List<JSONObject> find(String providerId, JSONObject origin) throws Exception {
        return find(providerId,origin,false);
    }

    /** Public lyrics may use verified filename packaging and explicit feat/with credits. */
    public List<JSONObject> findLyrics(String providerId,JSONObject origin) throws Exception {
        return find(providerId,origin,true);
    }

    private List<JSONObject> find(String providerId,JSONObject origin,boolean lyrics) throws Exception {
        checkInterrupted();
        List<JSONObject> cached = new ArrayList<JSONObject>();
        MusicProvider provider = providers.get(providerId);
        if (provider == null || origin == null || !matches(origin,origin,lyrics)) return cached;
        if (cache != null) {
            JSONObject stored = cache.load(providerId);
            checkInterrupted();
            if (stored != null) collect(providerId, origin, stored.optJSONArray("tracks"), cached, 3,lyrics);
        }
        String query = lyrics?LyricsMatcher.searchQuery(origin):SongMatcher.recordingTitle(origin) + " " + origin.optString("artist").trim();
        JSONArray found;
        try { found = provider.search(query.trim()); }
        catch (Exception problem) {
            if (problem instanceof InterruptedException) throw problem;
            checkInterrupted();
            if (cached.isEmpty()) throw problem;
            return cached;
        }
        checkInterrupted();
        List<JSONObject> fresh = new ArrayList<JSONObject>();
        // Three cached identities can precede the new IDs in a search response.
        // Keep room to see three new ones before reducing the merged result.
        collect(providerId, origin, found, fresh, cached.isEmpty() ? 3 : 6,lyrics);
        List<JSONObject> result = new ArrayList<JSONObject>();
        Set<String> used = new LinkedHashSet<String>();
        Set<String> cachedIds = new LinkedHashSet<String>();
        for (JSONObject track : cached) cachedIds.add(identity(track));
        if (!cached.isEmpty()) {
            JSONObject first = cached.get(0);
            for (JSONObject track : fresh) if (identity(first).equals(identity(track))) { first = track; break; }
            append(first, result, used);
        }
        for (JSONObject track : fresh) if (!cachedIds.contains(identity(track))) append(track, result, used);
        for (JSONObject track : fresh) append(track, result, used);
        for (JSONObject track : cached) append(track, result, used);
        return result;
    }

    private static void collect(String providerId, JSONObject origin, JSONArray tracks,
            List<JSONObject> result, int maximum,boolean lyrics) throws Exception {
        if (tracks == null) return;
        Set<String> seen = new LinkedHashSet<String>();
        for (int i = 0; i < tracks.length() && result.size() < maximum; i++) {
            checkInterrupted();
            JSONObject candidate = tracks.optJSONObject(i);
            if (candidate == null || !providerId.equals(candidate.optString("provider"))
                    || !matches(origin,candidate,lyrics)) continue;
            String id = identity(candidate);
            if (id.isEmpty() || !seen.add(id)) continue;
            result.add(new JSONObject(candidate.toString()));
        }
    }

    private static boolean matches(JSONObject first,JSONObject second,boolean lyrics) {
        return lyrics?LyricsMatcher.sameRecording(first,second):SongMatcher.sameRecording(first,second);
    }

    private static void append(JSONObject track, List<JSONObject> result, Set<String> used) throws InterruptedException {
        checkInterrupted();
        if (result.size() < 3 && used.add(identity(track))) result.add(track);
    }

    private static String identity(JSONObject track) {
        String id = track.optString("id");
        return id.isEmpty() ? track.optString("hash") : id;
    }

    static void checkInterrupted() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException("查询已取消");
    }
}
