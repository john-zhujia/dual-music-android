package app.dualmusic.core;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;

public interface HttpTransport {
    Response request(String method, String url, Map<String,String> headers, byte[] body) throws Exception;

    final class Response {
        public final int status;
        public final String body;
        public final byte[] rawBody;
        public final Map<String,List<String>> headers;
        public Response(int status, String body, Map<String,List<String>> headers) {
            this.status = status;
            this.body = body;
            this.rawBody = body == null ? new byte[0] : body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            this.headers = headers == null ? Collections.<String,List<String>>emptyMap() : headers;
        }
        public Response(int status, byte[] rawBody, Map<String,List<String>> headers) {
            this.status = status;
            this.rawBody = rawBody == null ? new byte[0] : rawBody.clone();
            this.body = new String(this.rawBody, java.nio.charset.StandardCharsets.UTF_8);
            this.headers = headers == null ? Collections.<String,List<String>>emptyMap() : headers;
        }
        public JSONObject json() throws Exception { return new JSONObject(body); }
    }
}
