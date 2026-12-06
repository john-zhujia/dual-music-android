package app.dualmusic.core;
import org.json.JSONObject;
import java.util.Locale;

public final class PlaybackPolicy {
    private PlaybackPolicy() {}
    public static void requirePlayable(JSONObject source, String requestedQuality, long expectedDurationMs) {
        if (source == null) fail("没有可用音源");
        String url = source.optString("url", "");
        MediaSourcePolicy.requireAllowed(url);
        if (source.optBoolean("authorizationDenied", false)) fail("当前账号没有这首歌的播放权限");
        String format = source.optString("format", "").toLowerCase(Locale.ROOT);
        if (source.optBoolean("encrypted", false) || format.matches("ncm|kgm|kgg|mgg|qmc.*"))
            fail("该音源需要官方客户端解码，不能直接播放");
        if (Boolean.TRUE.equals(source.opt("trial")) || "true".equals(source.optString("trial")) || "1".equals(source.optString("trial")))
            fail("平台只提供了试听片段，已停止播放");
        String expected = requestedQuality;
        if (expected == null || expected.isEmpty() || expected.equals("highest") || expected.equals("auto") || expected.equals("max"))
            expected = source.optString("requestedQuality", "");
        int floor = qualityRank(expected);
        int actual = qualityRank(source.optString("quality", ""));
        if (floor == 0) fail("无法确认本次要求的音质档位");
        if (actual == 0) fail("平台没有返回可核验的音质信息");
        if (actual < floor) fail("实际音质低于要求，已阻止自动降级");
        if (actual >= 4 && !(format.equals("flac") || format.equals("wav") || format.equals("alac") || format.equals("aiff")
                || (format.equals("m4a") && "alac".equalsIgnoreCase(source.optString("codec")))))
            fail("无损档位与返回格式不一致，已停止播放");
        long duration = source.optLong("durationMs", 0);
        long tolerance = Math.max(2500, Math.round(expectedDurationMs * 0.02));
        if (duration > 0 && expectedDurationMs > 0 && duration < expectedDurationMs - tolerance)
            fail("音源时长不足，可能只有试听片段");
        boolean explicitlyFull = source.has("trial") && !source.isNull("trial") && !source.optBoolean("trial", true);
        boolean durationMatches = duration > 0 && expectedDurationMs > 0 && Math.abs(duration - expectedDurationMs) <= tolerance;
        if (!explicitlyFull && !durationMatches) fail("还不能确认音源为完整歌曲");
    }
    public static int qualityRank(String level) {
        if (level == null) return 0;
        switch (level.toLowerCase(Locale.ROOT)) {
            case "128": case "standard": case "mp3": return 1;
            case "192": case "higher": return 2;
            case "320": case "exhigh": case "hq": return 3;
            case "flac": case "lossless": case "sq": return 4;
            case "hires": case "hi-res": case "high": return 5;
            case "jymaster": case "master": return 6;
            default: return 0;
        }
    }
    public static String qualityLabel(String level) {
        switch (qualityRank(level)) {
            case 1: return "标准";
            case 2: return "较高";
            case 3: return "极高";
            case 4: return "无损";
            case 5: return "Hi-Res";
            case 6: return "母带";
            default: return "音质待确认";
        }
    }
    private static void fail(String message) { throw new IllegalArgumentException(message); }
}
