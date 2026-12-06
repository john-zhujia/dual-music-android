package app.dualmusic.providers;

import app.dualmusic.core.HttpTransport;
import app.dualmusic.core.LyricsRepository;
import app.dualmusic.core.LyricsMatcher;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Official public lyric search/download protocol. Never receives account sessions.
 * Reference: MakcRe/KuGouMusicApi MIT modules search_lyric.js and lyric.js.
 * /search is the verified public route; /v1/search currently returns an empty body.
 */
public final class KugouLyricsClient {
    private static final String BASE = "https://lyrics.kugou.com";
    private final HttpTransport http;
    public KugouLyricsClient(HttpTransport http) {
        if (http == null) throw new IllegalArgumentException("Missing lyric transport");
        this.http = http;
    }
    public JSONObject lyrics(JSONObject track) throws Exception {
        checkCancelled();
        if (track == null || !"kugou-concept".equals(track.optString("provider","kugou-concept"))) throw new IllegalArgumentException("Track belongs to another provider");
        String hash = track.optString("hash",track.optString("id")).toLowerCase(Locale.ROOT);
        if (!hash.matches("[a-f0-9]{32}")) throw new IllegalArgumentException("Invalid Kugou track hash");
        String url = BASE + "/search?ver=1&client=pc&man=no&lrctxt=1&hash=" + hash
                + "&duration=" + Math.max(0L,track.optLong("durationMs",0))
                + "&keyword=" + encode(LyricsMatcher.searchQuery(track));
        String recordingId=track.optString("albumAudioId");
        if(recordingId.matches("[0-9]{1,18}")&&Long.parseLong(recordingId)>0)url+="&album_audio_id="+recordingId;
        JSONObject response = get(url);
        if (response.optInt("status",-1) != 200) throw new IllegalStateException("酷狗概念版歌词服务暂时不可用");
        JSONArray candidates = response.optJSONArray("candidates");
        JSONObject plain = null;int attempted=0;boolean downloadFailed=false;
        if (candidates != null) for (int i = 0; i < candidates.length(); i++) {
            checkCancelled();
            JSONObject candidate = candidates.optJSONObject(i);
            if (candidate == null || candidate.optString("id").isEmpty() || candidate.optString("accesskey").isEmpty()) continue;
            JSONObject recording = new JSONObject().put("title",candidate.optString("song"))
                    .put("artist",candidate.optString("singer")).put("durationMs",candidate.optLong("duration",0));
            for(String field:new String[]{"version","versionName","versionType"}) {
                Object value=candidate.opt(field);if(value instanceof String)recording.put(field,value);
            }
            if (!LyricsMatcher.sameRecording(track,recording))continue;
            if(attempted>=3)break;attempted++;
            try {
                JSONObject result=download(candidate);
                if(result.optBoolean("available")) {
                    if(result.optBoolean("timed"))return result;
                    if(plain==null)plain=result;
                }
            } catch(InterruptedException cancelled) { throw cancelled; }
            catch(Exception failure) { checkCancelled();downloadFailed=true; }
        }
        if(plain!=null)return plain;
        if(downloadFailed)throw new IllegalStateException("酷狗概念版歌词下载暂时失败，请重试");
        return LyricsRepository.unavailable("酷狗概念版暂未提供匹配此版本的歌词");
    }
    private JSONObject download(JSONObject candidate) throws Exception {
        JSONObject download = get(BASE + "/download?ver=1&client=pc&id=" + encode(candidate.optString("id"))
                + "&accesskey=" + encode(candidate.optString("accesskey")) + "&fmt=lrc&charset=utf8");
        if (download.optInt("status",-1) != 200) throw new IllegalStateException("酷狗概念版暂时无法下载此曲歌词");
        if (!"lrc".equalsIgnoreCase(download.optString("fmt"))) throw new IllegalStateException("酷狗概念版未提供可识别的LRC歌词");
        String encoded = download.optString("content");
        if (encoded.isEmpty()) return LyricsRepository.unavailable("酷狗概念版暂未收录此曲歌词");
        String lrc;
        try { lrc = new String(Base64.getMimeDecoder().decode(encoded),StandardCharsets.UTF_8); }
        catch (IllegalArgumentException malformed) { throw new IllegalStateException("酷狗概念版返回的歌词格式暂不支持"); }
        return LyricsRepository.fromLrc(lrc,"");
    }
    private JSONObject get(String url) throws Exception {
        checkCancelled();
        Map<String,String> headers = new LinkedHashMap<String,String>();
        headers.put("Accept","application/json");
        headers.put("User-Agent","Mozilla/5.0");
        HttpTransport.Response reply = http.request("GET",url,headers,null);
        checkCancelled();
        if (reply.status < 200 || reply.status >= 300) throw new IllegalStateException("酷狗概念版歌词请求失败（HTTP " + reply.status + "）");
        try { return reply.json(); }
        catch (Exception malformed) { throw new IllegalStateException("酷狗概念版歌词服务返回空数据或暂时不可用，请稍后重试"); }
    }
    private static void checkCancelled() throws InterruptedException {
        if(Thread.currentThread().isInterrupted())throw new InterruptedException("歌词查询已取消");
    }
    private static String encode(String value) throws Exception { return URLEncoder.encode(value,"UTF-8"); }
}
