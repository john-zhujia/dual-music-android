package app.dualmusic.core;

public final class LoginPollStateTest {
    public static void main(String[] args) {
        LoginPollState state = new LoginPollState();
        int old = state.begin();
        check(state.start(old), "first session starts");
        int current = state.begin();
        check(state.start(current), "new QR must not be blocked by old in-flight request");
        check(!state.finish(old), "old response must be ignored");
        check(!state.start(current), "old response must not unlock the current request");
        check(state.finish(current), "current response releases current request");
        check(state.start(current), "current session can poll again");
        state.cancel();
        check(!state.finish(current), "cancelled response cannot commit");
        System.out.println("LoginPollStateTest: 7 scenarios passed");
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
