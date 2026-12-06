package app.dualmusic.core;

public interface SessionStore {
    String get(String provider, String key);
    void put(String provider, String key, String value);
    void clear(String provider);
}
