package app.dualmusic.core;

import java.net.URI;
import java.util.Locale;

/** Media-only exception for original authorized Concept URLs, separate from HTTPS account APIs. */
public final class MediaSourcePolicy {
    private MediaSourcePolicy() { }
    public static boolean isOfficialHttp(String address) {
        URI uri = parse(address);
        if(uri==null || !"http".equalsIgnoreCase(uri.getScheme()) || (uri.getPort()!=-1 && uri.getPort()!=80))return false;
        String host=uri.getHost().toLowerCase(Locale.ROOT);
        if(!host.equals("fs.youthandroid.kugou.com")&&!host.equals("fs.youthandroid2.kugou.com"))return false;
        String path=uri.getPath();
        return path!=null&&path.toLowerCase(Locale.ROOT).matches(".*\\.(?:mp3|flac|wav|m4a|aac|ogg|opus|alac|aiff)");
    }
    public static boolean isAllowed(String address) {
        URI uri=parse(address);
        return uri!=null && ("https".equalsIgnoreCase(uri.getScheme()) || isOfficialHttp(address));
    }
    public static void requireAllowed(String address) {
        if(!isAllowed(address))throw new IllegalArgumentException("音源地址无效或不在允许的官方媒体域名内。");
    }
    private static URI parse(String address) {
        if(address==null)return null;
        try {
            URI uri=new URI(address);
            return uri.getHost()==null || uri.getRawUserInfo()!=null || uri.getRawFragment()!=null ? null : uri;
        } catch(Exception invalid) { return null; }
    }
}
