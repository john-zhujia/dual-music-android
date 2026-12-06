package app.dualmusic.core;
import org.json.JSONObject;
import java.text.Normalizer;
import java.util.Locale;
import java.util.TreeSet;
import java.util.regex.Pattern;

public final class SongMatcher {
    private static final Pattern PUNCTUATION = Pattern.compile("[\\p{P}\\p{Z}\\s]+");
    private static final Pattern CREDIT_SEPARATOR = Pattern.compile("\\s+/\\s+|[、;；]");
    private SongMatcher() {}
    public static boolean sameRecording(JSONObject first, JSONObject second) {
        if (first == null || second == null) return false;
        String title = normalize(recordingTitle(first));
        String otherTitle = normalize(recordingTitle(second));
        String artist = credits(first.optString("artist"));
        String otherArtist = credits(second.optString("artist"));
        long a = first.optLong("durationMs", 0), b = second.optLong("durationMs", 0);
        long tolerance = Math.max(3000L, Math.min(5000L, Math.round(Math.min(a, b) * 0.02)));
        return !title.isEmpty() && title.equals(otherTitle) && !artist.isEmpty() && artist.equals(otherArtist)
            && versions(first).equals(versions(second)) && a > 0 && b > 0 && Math.abs(a-b) <= tolerance;
    }
    static String recordingTitle(JSONObject track) {
        String title=track.optString("title").trim();
        if(!"kugou-concept".equals(track.optString("provider")))return title;
        java.util.regex.Matcher file=LyricsMatcher.FILE_NAME.matcher(title);
        String artist=credits(track.optString("artist"));
        return file.matches()&&!artist.isEmpty()&&artist.equals(credits(file.group(1)))?file.group(2).trim():title;
    }
    private static String normalize(String value) {
        return PUNCTUATION.matcher(Normalizer.normalize(value == null ? "" : value, Normalizer.Form.NFKC)
            .toLowerCase(Locale.ROOT)).replaceAll("");
    }
    private static String credits(String value) {
        if (value == null || value.trim().isEmpty()) return "";
        TreeSet<String> names = new TreeSet<String>();
        for (String name : CREDIT_SEPARATOR.split(Normalizer.normalize(value, Normalizer.Form.NFKC))) {
            String normalized = normalize(name);
            if (!normalized.isEmpty()) names.add(normalized);
        }
        return names.isEmpty() ? "" : names.toString();
    }
    private static String versions(JSONObject track) {
        return normalize(track.optString("version")) + "\u0000" + normalize(track.optString("versionName"))
            + "\u0000" + normalize(track.optString("versionType"));
    }
}
