package app.dualmusic.core;

public final class LoginPollState {
    private int generation;
    private boolean inFlight;
    public int begin() { inFlight = false; return ++generation; }
    public int generation() { return generation; }
    public void cancel() { inFlight = false; ++generation; }
    public boolean isCurrent(int value) { return value == generation; }
    public boolean start(int value) { if (!isCurrent(value) || inFlight) return false; inFlight = true; return true; }
    public boolean finish(int value) { if (!isCurrent(value)) return false; inFlight = false; return true; }
}
