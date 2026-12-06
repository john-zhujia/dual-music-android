package app.dualmusic.core;
import org.json.JSONObject;

public final class SongMatcherTest {
    public static void main(String[] args) throws Exception {
        JSONObject a = song("晴天", "周杰伦", 269000);
        check(SongMatcher.sameRecording(a, song("晴天", "周杰伦", 270000)), "same recording across sources");
        check(!SongMatcher.sameRecording(a, song("晴天 Live", "周杰伦", 269000)), "live version must differ");
        check(!SongMatcher.sameRecording(a, song("晴天", "其他歌手", 269000)), "cover must differ");
        check(!SongMatcher.sameRecording(a, song("晴天", "周杰伦", 30000)), "preview cannot match full recording");
        check(!SongMatcher.sameRecording(a, song("晴天", "", 269000)), "unknown artist cannot auto-match");
        check(!SongMatcher.sameRecording(a, song("晴天", "周杰伦", 0)), "unknown duration cannot auto-match");
        check(SongMatcher.sameRecording(song("A Song", "A / B", 100000), song("A  Song", "B、A", 100000)), "credit order normalization");
                check(!SongMatcher.sameRecording(song("A Song", "Singer", 200000).put("version", "Studio"), song("A Song", "Singer", 200000).put("version", "Live")), "separate version metadata must differ");
        check(!SongMatcher.sameRecording(song("A Song", "AC/DC", 200000), song("A Song", "AC / DC", 200000)), "slash band must not become two singers");
        check(!SongMatcher.sameRecording(song("A Song", "Earth, Wind & Fire", 200000), song("A Song", "Earth / Wind / Fire", 200000)), "comma and ampersand band remains intact");
        check(SongMatcher.sameRecording(song("东风破", "周杰伦", 308043), song("东风破", "周杰伦", 304500)), "same recording can differ by 3543ms metadata tail");
        check(!SongMatcher.sameRecording(song("Song", "Singer", 100000), song("Song", "Singer", 103001)), "short songs keep minimum 3 second limit");
        check(SongMatcher.sameRecording(song("Song", "Singer", 200000), song("Song", "Singer", 204000)), "2 percent boundary is accepted");
        check(!SongMatcher.sameRecording(song("Song", "Singer", 200000), song("Song", "Singer", 204001)), "2 percent boundary cannot be exceeded");
        check(!SongMatcher.sameRecording(song("Song", "Singer", 600000), song("Song", "Singer", 605001)), "duration tolerance is capped at 5 seconds");
        check(!SongMatcher.sameRecording(song("Song", "Singer", 200000).put("versionName", "Remix"), song("Song", "Singer", 200000)), "missing version cannot match an explicit remix");
        check(!SongMatcher.sameRecording(song("Song", " / ", 200000), song("Song", " / ", 200000)), "empty artist separators are not an artist credit");
        System.out.println("SongMatcherTest: 17 scenarios passed");
    }
    private static JSONObject song(String title, String artist, long duration) throws Exception {
        return new JSONObject().put("title", title).put("artist", artist).put("durationMs", duration);
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
