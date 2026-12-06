package app.dualmusic.core;

import java.lang.reflect.InvocationTargetException;
import org.json.JSONArray;
import org.json.JSONObject;

/** Deterministic lyric synchronization contracts, with original test text only. */
public final class LrcParserTest {
    public static void main(String[] args) throws Exception {
        JSONObject timed = parse("[ar:Tester]\n[00:02.45]Second\n[00:01.007]First\n[00:03.5]Third", "");
        truth(timed.getBoolean("available") && timed.getBoolean("timed"), "timed lyrics available");
        JSONArray lines = timed.getJSONArray("lines");
        eq(3, lines.length(), "metadata excluded");
        eq(1007L, lines.getJSONObject(0).getLong("timeMs"), "millisecond precision and sorting");
        eq(2450L, lines.getJSONObject(1).getLong("timeMs"), "centisecond precision");
        eq(3500L, lines.getJSONObject(2).getLong("timeMs"), "tenths precision");

        lines = parse("[00:10.00][00:20.00]Repeated\n[offset:+500]", "").getJSONArray("lines");
        eq(2, lines.length(), "multiple timestamps expanded");
        eq(9500L, lines.getJSONObject(0).getLong("timeMs"), "positive offset advances text globally");
        eq(19500L, lines.getJSONObject(1).getLong("timeMs"), "global offset applies to every timestamp");
        eq(0L, parse("[offset:1000]\n[00:00.50]Start", "").getJSONArray("lines").getJSONObject(0).getLong("timeMs"), "negative results clamped");
        eq(1500L, parse("[offset:-500]\n[00:01.00]Start", "").getJSONArray("lines").getJSONObject(0).getLong("timeMs"), "negative offset delays");

        JSONObject translated = parse("[00:01.00]Original\n[00:02.00]Next", "[00:01.00]译文\n[00:02.00]下一句");
        eq("译文", translated.getJSONArray("lines").getJSONObject(0).getString("translation"), "translation matched by time");
        eq("下一句", translated.getJSONArray("lines").getJSONObject(1).getString("translation"), "second translation");

        JSONObject plain = parse("[ti:Title]\nA plain line\nAnother line", "");
        truth(plain.getBoolean("available") && !plain.getBoolean("timed"), "plain lyrics explicitly unsynchronized");
        eq("A plain line\nAnother line", plain.getString("plainText"), "plain lyric text retained");
        eq(-1L, plain.getJSONArray("lines").getJSONObject(0).getLong("timeMs"), "plain text has no invented timestamp");
        truth(!parse("[ar:Tester]\n[offset:0]", "").getBoolean("available"), "metadata only is not a lyric");
        truth(!parse("", "").getBoolean("available"), "empty lyrics unavailable");
        JSONObject instrumental = normalize(new JSONObject().put("code", 200).put("nolyric", true));
        truth(!instrumental.getBoolean("available") && instrumental.getString("reason").contains("纯音乐"), "instrumental reason distinct");
        JSONObject uncollected = normalize(new JSONObject().put("code", 200).put("uncollected", true));
        truth(!uncollected.getBoolean("available") && !uncollected.getString("reason").isEmpty(), "uncollected reason");
        JSONObject instrumentalMarker = parse("[99:00.00]纯音乐，请欣赏", "");
        truth(!instrumentalMarker.getBoolean("available") && instrumentalMarker.getString("reason").contains("纯音乐"), "instrumental marker is not a lyric at 99 minutes");
        JSONObject normalized = normalize(new JSONObject().put("code", 200)
                .put("lrc", new JSONObject().put("lyric", "[00:01.00]Original"))
                .put("tlyric", new JSONObject().put("lyric", "[00:01.00]译文")));
        eq("译文", normalized.getJSONArray("lines").getJSONObject(0).getString("translation"), "NetEase payload normalized");
        System.out.println("LrcParserTest: 8 lyric scenarios passed");
    }
    static JSONObject parse(String original, String translated) throws Exception {
        return invoke("fromLrc", new Class<?>[]{String.class, String.class}, original, translated);
    }
    static JSONObject normalize(JSONObject payload) throws Exception {
        return invoke("normalizeNetease", new Class<?>[]{JSONObject.class}, payload);
    }
    static JSONObject invoke(String method, Class<?>[] types, Object... args) throws Exception {
        Class<?> type;
        try { type = Class.forName("app.dualmusic.core.LyricsRepository"); }
        catch (ClassNotFoundException missing) { throw new AssertionError("Lyric normalization and synchronization are missing", missing); }
        try { return (JSONObject) type.getMethod(method, types).invoke(null, args); }
        catch (InvocationTargetException wrapped) { throw new AssertionError("Lyric normalization failed", wrapped.getCause()); }
    }
    static void truth(boolean value, String message) { if (!value) throw new AssertionError(message); }
    static void eq(Object expected, Object actual, String message) { if (!expected.equals(actual)) throw new AssertionError(message + ": expected " + expected + ", got " + actual); }
}
