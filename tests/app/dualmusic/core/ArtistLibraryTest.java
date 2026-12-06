package app.dualmusic.core;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class ArtistLibraryTest {
    public static void main(String[] args) throws Exception {
        thresholdUsesNineUniqueSongs();
        duplicateSourcesDoNotIncreaseCount();
        recordingVersionsStaySeparate();
        usableSourceWinsWithoutChangingOrder();
        unknownSourcesPreferNetease();
        explicitRestrictionsOverrideAvailability();
        searchUnderstandsTitlesAndArtists();
        searchNormalizesAccentsWidthCaseAndSpaces();
        artistCreditsAreSplitConservatively();
        collaboratorOrderingDoesNotCreateDuplicates();
        playlistsSortByCountThenArtist();
        inputMetadataIsNotModified();
        missingMetadataDoesNotMergeUnrelatedSongs();
        missingDurationCanStillIdentifyDuplicates();
        searchResultsCanBePlayedInOriginalLikedOrder();
        largeLibraryPreservesSourceReferencesAndOrder();
        System.out.println("ArtistLibraryTest: 16 scenarios passed");
    }

    private static void thresholdUsesNineUniqueSongs() throws Exception {
        List<JSONObject> tracks = songs("周杰伦", 8);
        check(ArtistLibrary.playlists(tracks, 9).isEmpty(), "eight songs must not form an automatic playlist");
        tracks.add(song("netease", "9", "第九首", "周杰伦", 100000));
        List<JSONObject> playlists = ArtistLibrary.playlists(tracks, 9);
        check(playlists.size() == 1 && playlists.get(0).optInt("count") == 9, "nine unique songs form one playlist");
        check(playlists.get(0).optJSONArray("tracks").length() == 9, "playlist count must equal playable queue length");
    }

    private static void duplicateSourcesDoNotIncreaseCount() throws Exception {
        List<JSONObject> tracks = songs("周杰伦", 8);
        tracks.add(song("kugou-concept", "duplicate", "歌曲 0", "周杰伦", 101000));
        check(ArtistLibrary.playlists(tracks, 9).isEmpty(), "duplicate platform entries cannot cross the nine-song threshold");
        check(ArtistLibrary.search(tracks, "").size() == 8, "merged search also shows one copy per recording");
    }

    private static void recordingVersionsStaySeparate() throws Exception {
        List<JSONObject> tracks = Arrays.asList(
                song("netease", "a", "晴天", "周杰伦", 270000),
                song("kugou-concept", "b", "晴天 (Live)", "周杰伦", 270000),
                song("kugou-concept", "c", "晴天 (Remix)", "周杰伦", 270000),
                song("kugou-concept", "d", "晴天", "其他歌手", 270000),
                song("netease", "e", "晴天", "周杰伦", 310000),
                song("netease", "f", "晴天", "周杰伦", 270000).put("version", "伴奏"));
        check(ArtistLibrary.search(tracks, "晴天").size() == 6, "live, remix, cover, different recording length and explicit versions remain distinct");
    }

    private static void usableSourceWinsWithoutChangingOrder() throws Exception {
        JSONObject denied = song("netease", "n", "晴天", "周杰伦", 270000)
                .put("privilege", new JSONObject().put("st", -200).put("pl", 0));
        JSONObject other = song("netease", "other", "夜曲", "周杰伦", 210000);
        JSONObject usable = song("kugou-concept", "k", "晴天", "周杰伦", 271000).put("available", true);
        List<JSONObject> result = ArtistLibrary.search(Arrays.asList(denied, other, usable), "");
        check(result.size() == 2 && "k".equals(result.get(0).optString("id")), "authorized Concept copy replaces restricted Netease at the original position");
        check("other".equals(result.get(1).optString("id")), "replacement preserves the remaining liked order");
    }

    private static void unknownSourcesPreferNetease() throws Exception {
        JSONObject concept = song("kugou-concept", "k", "晴天", "周杰伦", 270000);
        JSONObject netease = song("netease", "n", "晴天", "周杰伦", 270000);
        List<JSONObject> result = ArtistLibrary.search(Arrays.asList(concept, netease), "");
        check(result.size() == 1 && "n".equals(result.get(0).optString("id")), "unknown equal sources prefer Netease without changing requested quality");
        check("n".equals(ArtistLibrary.search(Arrays.asList(netease, concept), "").get(0).optString("id")), "source preference does not depend on input order");
    }

    private static void explicitRestrictionsOverrideAvailability() throws Exception {
        JSONObject concept = song("kugou-concept", "k", "晴天", "周杰伦", 270000);
        JSONObject[] denied = {
            song("netease", "n1", "晴天", "周杰伦", 270000).put("available", false),
            song("netease", "n2", "晴天", "周杰伦", 270000).put("unavailable", true),
            song("netease", "n3", "晴天", "周杰伦", 270000).put("available", true).put("privilege", new JSONObject().put("pl", 0)),
            song("netease", "n4", "晴天", "周杰伦", 270000).put("privilege", new JSONObject().put("st", -1)),
            song("netease", "n5", "晴天", "周杰伦", 270000).put("authorizationDenied", true)
        };
        for (JSONObject track : denied) check("k".equals(ArtistLibrary.search(Arrays.asList(track, concept), "").get(0).optString("id")), "explicit restrictions cannot win merely because provider is Netease");
        JSONObject confirmed = song("kugou-concept", "yes", "晴天", "周杰伦", 270000).put("available", true);
        check("yes".equals(ArtistLibrary.search(Arrays.asList(song("netease", "unknown", "晴天", "周杰伦", 270000), confirmed), "").get(0).optString("id")), "confirmed availability wins over an unverified source");
    }

    private static void searchUnderstandsTitlesAndArtists() throws Exception {
        List<JSONObject> tracks = Arrays.asList(song("netease", "a", "晴天", "周杰伦", 270000), song("netease", "b", "夜曲", "周杰伦", 210000), song("netease", "c", "晴天", "其他歌手", 270000));
        check(ArtistLibrary.search(tracks, "周杰伦").size() == 2, "artist query finds all liked songs by that artist");
        check(ArtistLibrary.search(tracks, "晴天").size() == 2, "title query searches both platforms and artists");
        List<JSONObject> both = ArtistLibrary.search(tracks, "周杰伦 晴天");
        check(both.size() == 1 && "a".equals(both.get(0).optString("id")), "mixed title and artist search applies every query term");
    }

    private static void searchNormalizesAccentsWidthCaseAndSpaces() throws Exception {
        List<JSONObject> tracks = Arrays.asList(song("netease", "a", "Ａ Ｓｏｎｇ", "Beyoncé", 100000));
        check(ArtistLibrary.search(tracks, "beyonce").size() == 1, "accent-insensitive artist search");
        check(ArtistLibrary.search(tracks, "asong").size() == 1, "full-width and whitespace insensitive song search");
        check(ArtistLibrary.search(tracks, "ＢＥＹＯＮＣＥ　song").size() == 1, "NFKC normalization happens before splitting full-width whitespace");
    }

    private static void artistCreditsAreSplitConservatively() throws Exception {
        List<JSONObject> tracks = Arrays.asList(song("netease", "a", "Song", "甲 / 乙、丙", 100000), song("netease", "b", "Thunder", "AC/DC", 100000), song("netease", "c", "September", "Earth, Wind & Fire", 100000));
        List<JSONObject> lists = ArtistLibrary.playlists(tracks, 1);
        check(lists.size() == 5, "clear collaborators each get a list but band punctuation is retained");
        check(find(lists, "AC/DC") != null && find(lists, "Earth, Wind & Fire") != null, "slash bands, comma names and ampersand bands are intact");
        check(find(lists, "甲") != null && find(lists, "乙") != null && find(lists, "丙") != null, "explicit collaborator separators are supported");
    }

    private static void collaboratorOrderingDoesNotCreateDuplicates() throws Exception {
        List<JSONObject> tracks = Arrays.asList(song("netease", "a", "合唱", "甲 / 乙", 100000), song("kugou-concept", "b", "合唱", "乙、甲", 101000));
        List<JSONObject> lists = ArtistLibrary.playlists(tracks, 1);
        check(lists.size() == 2 && lists.get(0).optInt("count") == 1 && lists.get(1).optInt("count") == 1, "collaborator credit order does not duplicate a recording");
    }

    private static void playlistsSortByCountThenArtist() throws Exception {
        List<JSONObject> tracks = new ArrayList<JSONObject>();
        tracks.addAll(songs("B", 2)); tracks.addAll(songs("A", 2)); tracks.addAll(songs("C", 3));
        List<JSONObject> lists = ArtistLibrary.playlists(tracks, 1);
        check("C".equals(lists.get(0).optString("artist")) && "A".equals(lists.get(1).optString("artist")) && "B".equals(lists.get(2).optString("artist")), "playlists sort by unique song count descending, then artist name");
        check(!lists.get(0).optString("id").isEmpty() && lists.get(0).optString("title").equals(lists.get(0).optString("artist")), "playlist shape includes stable artist id and title");
    }

    private static void inputMetadataIsNotModified() throws Exception {
        JSONObject input = song("netease", "a", "A Song", "Beyoncé", 100000).put("maxQuality", "hires");
        String before = input.toString();
        ArtistLibrary.playlists(Arrays.asList(input), 1); ArtistLibrary.search(Arrays.asList(input), "song");
        check(before.equals(input.toString()), "normalization must not rewrite original provider metadata or audio quality");
    }

    private static void missingMetadataDoesNotMergeUnrelatedSongs() throws Exception {
        List<JSONObject> tracks = Arrays.asList(song("netease", "a", "", "甲", 100000), song("netease", "b", "", "甲", 100000), song("netease", "c", "未知", "", 100000), song("kugou-concept", "d", "未知", "", 100000));
        check(ArtistLibrary.search(tracks, "").size() == 4, "missing title or artist cannot claim a cross-source duplicate");
        check(ArtistLibrary.playlists(tracks, 1).size() == 1, "unknown artists do not create misleading automatic playlists");
        check(ArtistLibrary.search(null, "").isEmpty() && ArtistLibrary.playlists(null, 9).isEmpty(), "empty libraries are safe");
    }

    private static void missingDurationCanStillIdentifyDuplicates() throws Exception {
        List<JSONObject> tracks = Arrays.asList(song("netease", "a", "夜曲", "周杰伦", 0), song("kugou-concept", "b", "夜曲", "周杰伦", 210000));
        check(ArtistLibrary.search(tracks, "").size() == 1, "identical full title and artist can deduplicate when one duration is unavailable");
    }

    private static void searchResultsCanBePlayedInOriginalLikedOrder() throws Exception {
        List<JSONObject> tracks = Arrays.asList(song("netease", "z", "Z Song", "Artist", 100000), song("kugou-concept", "a", "A Song", "Artist", 100000), song("netease", "m", "M Song", "Artist", 100000));
        List<JSONObject> found = ArtistLibrary.search(tracks, "artist");
        check("z".equals(found.get(0).optString("id")) && "a".equals(found.get(1).optString("id")) && "m".equals(found.get(2).optString("id")), "filtered sequential playback keeps the original liked order");
        JSONArray queue = ArtistLibrary.playlists(tracks, 1).get(0).optJSONArray("tracks");
        check("z".equals(queue.getJSONObject(0).optString("id")) && "a".equals(queue.getJSONObject(1).optString("id")), "artist queues also keep source liked order");
    }

    private static void largeLibraryPreservesSourceReferencesAndOrder() throws Exception {
        List<JSONObject> tracks = new ArrayList<JSONObject>();
        for (int i = 0; i < 1900; i++) tracks.add(song("netease", "synthetic-" + i, "曲目 " + i, "歌手 " + i % 19, 100000));
        JSONObject replacement = song("kugou-concept", "better-first", "曲目 0", "歌手 0", 100000).put("available", true);
        tracks.add(replacement);
        List<JSONObject> found = ArtistLibrary.search(tracks, "曲目");
        check(found.size() == 1900 && found.get(0) == replacement, "large merged library preserves chosen source object and original position");
        for (int i = 1; i < 1900; i++) check(found.get(i) == tracks.get(i), "large search returns original JSONObject references in liked order");
        List<JSONObject> lists = ArtistLibrary.playlists(tracks, 9);
        check(lists.size() == 19, "all nineteen artists have unique automatic playlists");
        JSONArray queue = find(lists, "歌手 0").getJSONArray("tracks");
        check(queue.length() == 100 && queue.getJSONObject(0) == replacement, "large artist list deduplicates without copying or reordering the selected source");
        for (int i = 1; i < 100; i++) check(queue.getJSONObject(i) == tracks.get(i * 19), "artist sequential queue keeps every original reference and liked position");
    }

    private static List<JSONObject> songs(String artist, int count) throws Exception {
        List<JSONObject> songs = new ArrayList<JSONObject>();
        for (int i = 0; i < count; i++) songs.add(song("netease", artist + i, "歌曲 " + i, artist, 100000));
        return songs;
    }
    private static JSONObject song(String provider, String id, String title, String artist, long duration) throws Exception {
        return new JSONObject().put("provider", provider).put("id", id).put("title", title).put("artist", artist).put("durationMs", duration);
    }
    private static JSONObject find(List<JSONObject> lists, String artist) {
        for (JSONObject list : lists) if (artist.equals(list.optString("artist"))) return list;
        return null;
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
