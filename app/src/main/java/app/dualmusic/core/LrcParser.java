package app.dualmusic.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Android-independent LRC parser. Positive LRC offsets make text appear sooner. */
public final class LrcParser {
    private static final Pattern TIME = Pattern.compile("\\[(\\d{1,4}):([0-5]?\\d)(?:[.:](\\d{1,3}))?\\]");
    private static final Pattern OFFSET = Pattern.compile("\\[offset\\s*:\\s*([+-]?\\d{1,9})\\]", Pattern.CASE_INSENSITIVE);
    private static final Pattern METADATA = Pattern.compile("\\[[A-Za-z][A-Za-z0-9_-]*:[^\\]]*\\]");
    private static final Pattern WORD_TIME = Pattern.compile("<\\d{1,4}:[0-5]?\\d(?:[.:]\\d{1,3})?>");
    private LrcParser() { }

    public static final class Line {
        public final long timeMs;
        public final String text;
        Line(long timeMs, String text) { this.timeMs = timeMs; this.text = text; }
    }

    public static List<Line> parse(String source) {
        String input = clean(source);
        long offset = 0;
        Matcher offsets = OFFSET.matcher(input);
        while (offsets.find()) offset = Long.parseLong(offsets.group(1));
        TreeMap<Long,String> ordered = new TreeMap<Long,String>();
        for (String raw : input.split("\\r?\\n")) {
            Matcher times = TIME.matcher(raw);
            List<Long> stamps = new ArrayList<Long>();
            while (times.find()) {
                String fraction = times.group(3);
                long millis = fraction == null ? 0 : Long.parseLong((fraction + "000").substring(0,3));
                long timestamp = Long.parseLong(times.group(1)) * 60000L + Long.parseLong(times.group(2)) * 1000L + millis;
                stamps.add(Math.max(0L, timestamp - offset));
            }
            if (stamps.isEmpty()) continue;
            String text = WORD_TIME.matcher(METADATA.matcher(TIME.matcher(raw).replaceAll("")).replaceAll("")).replaceAll("").trim();
            for (Long timestamp : stamps) {
                String existing = ordered.get(timestamp);
                if (existing == null || existing.isEmpty()) ordered.put(timestamp,text);
                else if (!text.isEmpty() && !existing.equals(text)) ordered.put(timestamp,existing + "\n" + text);
            }
        }
        List<Line> result = new ArrayList<Line>();
        for (Map.Entry<Long,String> entry : ordered.entrySet()) result.add(new Line(entry.getKey(),entry.getValue()));
        return result;
    }

    public static String plainText(String source) {
        StringBuilder result = new StringBuilder();
        for (String raw : clean(source).split("\\r?\\n")) {
            String text = WORD_TIME.matcher(METADATA.matcher(TIME.matcher(raw).replaceAll("")).replaceAll("")).replaceAll("").trim();
            if (text.isEmpty()) continue;
            if (result.length() > 0) result.append('\n');
            result.append(text);
        }
        return result.toString();
    }

    private static String clean(String source) { return source == null ? "" : source.replace("\uFEFF", "").replace('\r','\n').replace("\n\n","\n"); }
}
