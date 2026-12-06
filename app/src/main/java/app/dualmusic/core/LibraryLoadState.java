package app.dualmusic.core;
import java.util.HashMap;
import java.util.Map;
public final class LibraryLoadState {
    private final Map<String,Long> pending=new HashMap<String,Long>();
    private long sequence;
    public long begin(String source,boolean refresh) {
        if(!refresh&&isBusy(source))return -1;
        long request=++sequence;pending.put(source,request);return request;
    }
    public boolean finish(String source,long request) {
        Long current=pending.get(source);if(current==null||current.longValue()!=request)return false;
        pending.remove(source);return true;
    }
    public boolean isBusy(String source) { return pending.containsKey(source); }
    public void invalidate(String source) { pending.remove(source); }
}
