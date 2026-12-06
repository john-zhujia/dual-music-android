package app.dualmusic.core;
import org.json.JSONObject;

public final class PlaybackPolicyTest {
    public static void main(String[] args) throws Exception {
        JSONObject full = new JSONObject().put("url", "https://media.example/song.flac")
            .put("quality", "lossless").put("format", "flac").put("bitrate", 900000)
            .put("durationMs", 240000).put("trial", false);
        try { PlaybackPolicy.requirePlayable(full, "lossless", 240000); }
        catch (Exception failure) { throw new AssertionError("A verified full lossless source must be playable", failure); }
        reject(new JSONObject(full.toString()).put("quality", "exhigh").put("bitrate", 320000), "lossless", 240000);
        reject(new JSONObject(full.toString()).put("trial", true), "lossless", 240000);
        reject(new JSONObject(full.toString()).put("durationMs", 30000).put("trial", JSONObject.NULL), "lossless", 240000);
        reject(new JSONObject(full.toString()).put("quality", JSONObject.NULL), "lossless", 240000);
        reject(new JSONObject(full.toString()).put("url", "http://media.example/song.flac"), "lossless", 240000);
        PlaybackPolicy.requirePlayable(new JSONObject(full.toString()).put("url", "http://fs.youthandroid.kugou.com/a/song.flac?key=fixture"), "lossless", 240000);
        PlaybackPolicy.requirePlayable(new JSONObject(full.toString()).put("url", "http://fs.youthandroid2.kugou.com/a/song.flac?key=fixture"), "lossless", 240000);
        reject(new JSONObject(full.toString()).put("format", "kgm"), "lossless", 240000);
        reject(new JSONObject(full.toString()).put("trial", JSONObject.NULL).put("durationMs", 0), "lossless", 240000);
        PlaybackPolicy.requirePlayable(new JSONObject(full.toString()).put("quality", "flac"), "lossless", 240000);
        PlaybackPolicy.requirePlayable(new JSONObject(full.toString()).put("quality", "hires"), "lossless", 240000);
        System.out.println("PlaybackPolicyTest: 12 scenarios passed");
    }
    private static void reject(JSONObject source, String quality, long duration) {
        try { PlaybackPolicy.requirePlayable(source, quality, duration); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Source should be rejected: " + source.optString("quality"));
    }
}
