package app.dualmusic.android;

import app.dualmusic.core.HttpTransport;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Bounded HTTPS API transport. Audio is streamed separately by Android MediaPlayer. */
public final class AndroidHttpTransport implements HttpTransport {
    public static final int MAX_RESPONSE_BYTES = 8 * 1024 * 1024;
    private static final int MAX_REDIRECTS = 5;

    @Override public Response request(String method, String address, Map<String, String> suppliedHeaders,
            byte[] body) throws Exception {
        URL current = checkedUrl(address);
        String currentMethod = method.toUpperCase(java.util.Locale.ROOT);
        byte[] currentBody = body;
        Map<String, String> headers = new LinkedHashMap<String, String>();
        if (suppliedHeaders != null) headers.putAll(suppliedHeaders);
        for (int redirect = 0; redirect <= MAX_REDIRECTS; redirect++) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("网络请求已取消。");
            HttpURLConnection connection = (HttpURLConnection) current.openConnection();
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(20000);
                connection.setUseCaches(false);
                connection.setRequestMethod(currentMethod);
                connection.setRequestProperty("Accept-Encoding", "identity");
                for (Map.Entry<String, String> header : headers.entrySet()) {
                    String name = header.getKey();
                    String value = header.getValue();
                    if (name == null || value == null || name.indexOf('\r') >= 0 || name.indexOf('\n') >= 0
                            || value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0) {
                        throw new IOException("无效的网络请求头。");
                    }
                    if (!"Host".equalsIgnoreCase(name) && !"Content-Length".equalsIgnoreCase(name)) {
                        connection.setRequestProperty(name, value);
                    }
                }
                if (currentBody != null && currentBody.length > 0) {
                    connection.setDoOutput(true);
                    connection.setFixedLengthStreamingMode(currentBody.length);
                    try (OutputStream output = connection.getOutputStream()) { output.write(currentBody); }
                }
                int status = connection.getResponseCode();
                if (isRedirect(status)) {
                    if (redirect == MAX_REDIRECTS) throw new IOException("服务器重定向次数过多。");
                    String location = connection.getHeaderField("Location");
                    if (location == null || location.length() == 0) throw new IOException("服务器重定向缺少目标。");
                    URL next = checkedUrl(new URL(current, location).toExternalForm());
                    boolean changeToGet = status == 303 || ((status == 301 || status == 302)
                            && "POST".equals(currentMethod));
                    if (!sameOrigin(current, next)) {
                        // Request bodies may contain tokens too; never replay them to a different origin.
                        if (!changeToGet && currentBody != null && currentBody.length > 0) {
                            throw new IOException("拒绝向其他站点转发登录请求。");
                        }
                        headers = publicRedirectHeaders(headers);
                    }
                    if (changeToGet && !"HEAD".equals(currentMethod)) {
                        currentMethod = "GET";
                        currentBody = null;
                        removeHeader(headers, "Content-Type");
                        removeHeader(headers, "Content-Length");
                    }
                    current = next;
                    continue;
                }
                if (connection.getContentLengthLong() > MAX_RESPONSE_BYTES) {
                    throw new IOException("服务器响应超过 8 MiB 限制。");
                }
                InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
                byte[] raw = stream == null ? new byte[0] : readBounded(stream);
                Map<String, List<String>> responseHeaders = new LinkedHashMap<String, List<String>>(connection.getHeaderFields());
                return new Response(status, raw, responseHeaders);
            } finally { connection.disconnect(); }
        }
        throw new IOException("服务器重定向次数过多。");
    }

    private static byte[] readBounded(InputStream source) throws IOException {
        try (InputStream input = source; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (Thread.currentThread().isInterrupted()) throw new IOException("网络请求已取消。");
                if (count > MAX_RESPONSE_BYTES - total) throw new IOException("服务器响应超过 8 MiB 限制。");
                total += count;
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        }
    }

    private static URL checkedUrl(String address) throws IOException {
        URL url = new URL(address);
        if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getHost().length() == 0
                || url.getUserInfo() != null) throw new IOException("仅允许无内嵌凭据的 HTTPS 请求。");
        return url;
    }
    private static boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }
    private static boolean sameOrigin(URL left, URL right) {
        int leftPort = left.getPort() == -1 ? left.getDefaultPort() : left.getPort();
        int rightPort = right.getPort() == -1 ? right.getDefaultPort() : right.getPort();
        return left.getProtocol().equalsIgnoreCase(right.getProtocol())
                && left.getHost().equalsIgnoreCase(right.getHost()) && leftPort == rightPort;
    }
    private static Map<String, String> publicRedirectHeaders(Map<String, String> supplied) {
        Map<String, String> result = new LinkedHashMap<String, String>();
        for (Map.Entry<String, String> header : supplied.entrySet()) {
            String name = header.getKey();
            if ("Accept".equalsIgnoreCase(name) || "Accept-Language".equalsIgnoreCase(name)
                    || "User-Agent".equalsIgnoreCase(name) || "Range".equalsIgnoreCase(name)) {
                result.put(name, header.getValue());
            }
        }
        return result;
    }
    private static void removeHeader(Map<String, String> headers, String name) {
        java.util.Iterator<String> names = headers.keySet().iterator();
        while (names.hasNext()) if (name.equalsIgnoreCase(names.next())) names.remove();
    }
}
