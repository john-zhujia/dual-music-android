package app.dualmusic.core;

public final class ClickBurstPolicyTest {
    public static void main(String[] args) {
        ClickBurstPolicy policy = new ClickBurstPolicy();

        ClickBurstPolicy.Burst first = policy.request(0, 0f, 0f, 100f, 80f, 20f);
        check(first != null, "an available slot creates a burst");
        check(first.characterIndex() == 1, "the first burst selects the first character");
        check(first.durationMs() >= 500L && first.durationMs() <= 600L, "animation stays within the requested duration");
        check(close(first.centerX(), 10f) && close(first.centerY(), 10f), "touches near the top-left stay fully visible");

        ClickBurstPolicy.Burst second = policy.request(1, 99f, 79f, 100f, 80f, 20f);
        check(second != null && second.characterIndex() == 2, "accepted bursts rotate character resources");
        check(close(second.centerX(), 90f) && close(second.centerY(), 70f), "touches near the bottom-right stay fully visible");

        check(policy.request(3, 50f, 40f, 100f, 80f, 20f) == null, "three active bursts is the hard limit");
        ClickBurstPolicy.Burst afterRejected = policy.request(2, 50f, 40f, 100f, 80f, 20f);
        check(afterRejected != null && afterRejected.characterIndex() == 3, "a rejected request does not consume a character");

        ClickBurstPolicy tinyPolicy = new ClickBurstPolicy();
        ClickBurstPolicy.Burst tiny = tinyPolicy.request(0, 2f, 3f, 12f, 8f, 20f);
        check(close(tiny.centerX(), 6f) && close(tiny.centerY(), 4f), "small containers center an oversized burst");

        ClickBurstPolicy cycling = new ClickBurstPolicy();
        ClickBurstPolicy.Burst thirteenth = null;
        for (int i = 0; i < 13; i++) thirteenth = cycling.request(0, 20f, 20f, 40f, 40f, 16f);
        check(thirteenth != null && thirteenth.characterIndex() == 1, "character selection wraps after all twelve resources");
        check(first.rotationDegrees() == -second.rotationDegrees() && first.rotationDegrees() != 0f,
                "successive bursts alternate their rotation direction");

        ClickBurstPolicy gestures = new ClickBurstPolicy(10f);
        gestures.onDown(20f, 20f, 100L, false);
        gestures.onMove(25f, 25f, false);
        ClickBurstPolicy.Burst tap = gestures.onUp(25f, 25f, 180L,
                0, 100f, 80f, 20f, false);
        check(tap != null, "a short stationary gesture is a tap");

        gestures.onDown(20f, 20f, 200L, false);
        check(gestures.onUp(20f, 20f, 250L, 0, 100f, 80f, 20f, false) == null,
                "bursts are throttled for 120 milliseconds");
        gestures.onDown(20f, 20f, 260L, false);
        check(gestures.onUp(20f, 20f, 300L, 0, 100f, 80f, 20f, false) != null,
                "a tap at the throttle boundary is accepted");

        gestures.onDown(20f, 20f, 400L, false);
        gestures.onMove(31f, 20f, false);
        check(gestures.onUp(31f, 20f, 450L, 0, 100f, 80f, 20f, false) == null,
                "movement past the configured slop is treated as scrolling");

        gestures.onDown(20f, 20f, 500L, false);
        gestures.onMove(21f, 21f, true);
        check(gestures.onUp(21f, 21f, 550L, 0, 100f, 80f, 20f, false) == null,
                "a gesture blocked during movement stays blocked");
        gestures.onDown(20f, 20f, 600L, true);
        check(gestures.onUp(20f, 20f, 650L, 0, 100f, 80f, 20f, false) == null,
                "seek and other excluded controls can block from ACTION_DOWN");
        gestures.onDown(20f, 20f, 700L, false);
        check(gestures.onUp(20f, 20f, 750L, 0, 100f, 80f, 20f, true) == null,
                "an excluded control can block on ACTION_UP");

        gestures.onDown(20f, 20f, 800L, false);
        check(gestures.onUp(20f, 20f, 1300L, 0, 100f, 80f, 20f, false) == null,
                "a long press never creates a burst");
        gestures.onDown(20f, 20f, 1400L, false);
        gestures.onCancel();
        check(gestures.onUp(20f, 20f, 1450L, 0, 100f, 80f, 20f, false) == null,
                "cancelled gestures cannot create a burst");

        System.out.println("ClickBurstPolicyTest: 20 scenarios passed");
    }

    private static boolean close(float left, float right) { return Math.abs(left - right) < 0.001f; }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
