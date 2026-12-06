package app.dualmusic.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Normalizes provider lyrics into the same timing contract used by the player. */
public final class LyricsRepository {
    private LyricsRepository() { }

    public static JSONObject fromLrc(String original, String translated) throws Exception {
        String plain = LrcParser.plainText(original);
        if (plain.isEmpty()) return unavailable("暂无歌词");
        if ("纯音乐请欣赏".equals(plain.replaceAll("[\\p{P}\\p{Z}\\s]+", ""))) return unavailable("纯音乐，请欣赏");
        List<LrcParser.Line> originals = LrcParser.parse(original);
        Map<Long,String> translations = new LinkedHashMap<Long,String>();
        for (LrcParser.Line line : LrcParser.parse(translated)) translations.put(line.timeMs,line.text);
        JSONArray lines = new JSONArray();
        if (originals.isEmpty()) {
            for (String text : plain.split("\n")) lines.put(new JSONObject().put("timeMs",-1L).put("text",text).put("translation",""));
        } else {
            for (LrcParser.Line line : originals) {
                String translation = translations.get(line.timeMs);
                if (translation == null || line.text.equals(translation)) translation = "";
                lines.put(new JSONObject().put("timeMs",line.timeMs).put("text",line.text).put("translation",translation));
            }
        }
        return new JSONObject().put("available",true).put("timed",!originals.isEmpty())
                .put("lines",lines).put("plainText",plain).put("reason","");
    }

    public static JSONObject normalizeNetease(JSONObject response) throws Exception {
        if (response == null) return unavailable("网易云暂未提供歌词");
        if (response.optBoolean("nolyric",false)) return unavailable("纯音乐，请欣赏");
        if (response.optBoolean("uncollected",false)) return unavailable("网易云暂未收录此曲歌词");
        JSONObject original = response.optJSONObject("lrc"), translated = response.optJSONObject("tlyric");
        return fromLrc(original == null ? "" : original.optString("lyric"),translated == null ? "" : translated.optString("lyric"));
    }

    public static JSONObject unavailable(String reason) throws Exception {
        return new JSONObject().put("available",false).put("timed",false).put("lines",new JSONArray())
                .put("plainText","").put("reason",reason == null || reason.isEmpty() ? "暂无歌词" : reason);
    }
}
