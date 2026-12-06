package app.dualmusic.core;

public final class SeekStateTest {
    public static void main(String[] args) {
        SeekState state = new SeekState();
        check(state.position(1200) == 1200, "normal position follows player");
        check(state.request(8000,16000) == 8000, "first seek dispatches");
        check(state.position(1300) == 8000, "old player position cannot snap the thumb back");
        check(state.request(11000,16000) == -1, "rapid second seek waits for completion");
        check(state.request(12000,16000) == -1, "latest drag replaces queued target");
        check(state.position(8000) == 12000, "latest target stays visible");
        check(state.complete() == 12000 && state.pending(), "dispatch queued target after first completion");
        check(state.complete() == -1 && !state.pending(), "last completion releases preview");
        check(state.position(12040) == 12040, "confirmed player position is used again");
        check(state.request(-40,16000) == 0, "seek clamps below zero");
        state.clear();
        check(!state.pending() && state.position(0) == 0, "stop clears pending and queued seeks");
        check(state.request(20000,16000) == 16000, "seek clamps to duration");
        state.clear();
        check(state.complete() == -1 && !state.pending(), "late completion after release is harmless");
        System.out.println("SeekStateTest: 13 scenarios passed");
    }
    private static void check(boolean condition,String message) { if(!condition)throw new AssertionError(message); }
}
