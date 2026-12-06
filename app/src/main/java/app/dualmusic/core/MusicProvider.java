package app.dualmusic.core;

import org.json.JSONArray;
import org.json.JSONObject;

public interface MusicProvider {
    String id();
    String label();
    JSONArray search(String query) throws Exception;
    default JSONObject likedSongsPage(String cursor, int limit) throws Exception {
        throw new UnsupportedOperationException("此音源暂未支持读取喜欢歌单");
    }
    JSONObject createQr() throws Exception;
    JSONObject pollQr(String key) throws Exception;
    JSONObject account() throws Exception;
    JSONObject resolve(JSONObject track, String requestedQuality) throws Exception;
    default JSONObject personalFile(JSONObject track,int currentRank) throws Exception {return null;}
    default JSONObject lyrics(JSONObject track) throws Exception {
        return LyricsRepository.unavailable("此音源暂未提供歌词");
    }
    default void cancelPendingLogin() {}
    void logout();
}
