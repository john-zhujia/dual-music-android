package app.dualmusic.core;

/** Serializes asynchronous seeks and keeps stale positions from replacing a requested target. */
public final class SeekState {
    private long active = -1, queued = -1;
    public boolean pending() { return active >= 0; }
    public long request(long target,long duration) {
        target = Math.max(0,Math.min(target,Math.max(0,duration)));
        if(pending()) { queued=target; return -1; }
        active=target; return target;
    }
    public long position(long measured) { return queued >= 0 ? queued : pending() ? active : measured; }
    public long complete() {
        if(queued >= 0) { active=queued; queued=-1; return active; }
        active=-1; return -1;
    }
    public void clear() { active=-1; queued=-1; }
}
