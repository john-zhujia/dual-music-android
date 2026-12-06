package app.dualmusic.core;

import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/** Lyric-only presentation normalization. Audio matching keeps its original strict metadata. */
public final class LyricsMatcher {
    static final Pattern FILE_NAME=Pattern.compile("^(.+?)\\s+-\\s+(.+)\\.(?:mp3|flac|wav|m4a|aac|ogg|ape|wma|alac|aiff|opus)$",Pattern.CASE_INSENSITIVE);
    private static final Pattern PARENTHETICAL_CREDIT=Pattern.compile("^(.+?)\\s*\\(\\s*(?:with|feat\\.?|featuring)\\s+([^()]+?)\\s*\\)\\s*$",Pattern.CASE_INSENSITIVE);
    // Unparenthesized "with" is ordinary title text in names such as Stay With Me.
    private static final Pattern SUFFIX_CREDIT=Pattern.compile("^(.+?)\\s+(?:feat\\.?|featuring)\\s+([^()]+?)\\s*$",Pattern.CASE_INSENSITIVE);
    private static final Pattern CREDIT_SEPARATOR=Pattern.compile("\\s+/\\s+|[、;；]");
    private static final Pattern PUNCTUATION=Pattern.compile("[\\p{P}\\p{Z}\\s]+");
    private LyricsMatcher() {}

    public static boolean sameRecording(JSONObject first,JSONObject second) {
        if(first==null||second==null)return false;
        return SongMatcher.sameRecording(canonical(first),canonical(second));
    }
    public static String searchQuery(JSONObject track) {
        if(track==null)return "";
        JSONObject clean=canonical(track);
        return (clean.optString("title").trim()+" "+clean.optString("artist").trim()).trim();
    }
    private static JSONObject canonical(JSONObject track) {
        try {
            JSONObject clean=new JSONObject(track.toString());
            String title=nfkc(track.optString("title")),artist=nfkc(track.optString("artist"));
            Matcher file=FILE_NAME.matcher(title);
            if(file.matches()&&!artist.isEmpty()&&file.group(1).trim().equalsIgnoreCase(artist))title=file.group(2).trim();
            Matcher credit=PARENTHETICAL_CREDIT.matcher(title);
            if(!credit.matches())credit=SUFFIX_CREDIT.matcher(title);
            if(credit.matches()&&hasName(artist)) {
                String base=credit.group(1).trim(),featured=credit.group(2).trim();
                if(!base.isEmpty()&&hasName(featured)) {
                    Set<String> seen=new LinkedHashSet<String>();StringBuilder all=new StringBuilder();
                    appendCredits(artist,seen,all);appendCredits(featured,seen,all);
                    title=base;artist=all.toString();
                }
            }
            return clean.put("title",title).put("artist",artist);
        } catch(Exception invalid) { throw new IllegalArgumentException("歌曲歌词资料无效",invalid); }
    }
    private static void appendCredits(String value,Set<String> seen,StringBuilder result) {
        for(String part:CREDIT_SEPARATOR.split(value)) {
            String name=part.trim();String key=PUNCTUATION.matcher(name.toLowerCase(Locale.ROOT)).replaceAll("");
            if(!key.isEmpty()&&seen.add(key)){if(result.length()>0)result.append(" / ");result.append(name);}
        }
    }
    private static boolean hasName(String value){return !PUNCTUATION.matcher(value).replaceAll("").isEmpty();}
    private static String nfkc(String value){return Normalizer.normalize(value==null?"":value,Normalizer.Form.NFKC).trim();}
}
