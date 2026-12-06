package app.dualmusic.core;

/** Pure-Java admission, placement and character selection for click-burst animations. */
public final class ClickBurstPolicy {
    public static final int MAX_ACTIVE = 3;
    public static final int CHARACTER_COUNT = 12;
    public static final long DURATION_MS = 560L;
    public static final long THROTTLE_MS = 120L;
    public static final long LONG_PRESS_MS = 500L;

    private int nextCharacter = 1;
    private final float movementSlopSquared;
    private boolean tracking, blocked, moved;
    private float downX, downY;
    private long downTimeMs, lastBurstTimeMs = Long.MIN_VALUE;

    public ClickBurstPolicy() { this(12f); }
    public ClickBurstPolicy(float movementSlop) {
        float safeSlop = Math.max(0f, movementSlop);
        movementSlopSquared = safeSlop * safeSlop;
    }

    public void onDown(float x, float y, long eventTimeMs, boolean interactionBlocked) {
        tracking = true;
        blocked = interactionBlocked;
        moved = false;
        downX = x;
        downY = y;
        downTimeMs = eventTimeMs;
    }

    public void onMove(float x, float y, boolean interactionBlocked) {
        if (!tracking) return;
        blocked |= interactionBlocked;
        float deltaX = x - downX, deltaY = y - downY;
        if (deltaX * deltaX + deltaY * deltaY > movementSlopSquared) moved = true;
    }

    public Burst onUp(float x, float y, long eventTimeMs, int activeCount,
                      float viewportWidth, float viewportHeight, float burstSize,
                      boolean interactionBlocked) {
        if (!tracking) return null;
        onMove(x, y, interactionBlocked);
        boolean accepted = !blocked && !moved && eventTimeMs >= downTimeMs
                && eventTimeMs - downTimeMs < LONG_PRESS_MS
                && (lastBurstTimeMs == Long.MIN_VALUE
                    || eventTimeMs - lastBurstTimeMs >= THROTTLE_MS);
        tracking = false;
        blocked = false;
        moved = false;
        if (!accepted) return null;
        Burst burst = request(activeCount, x, y, viewportWidth, viewportHeight, burstSize);
        if (burst != null) lastBurstTimeMs = eventTimeMs;
        return burst;
    }

    public void onCancel() {
        tracking = false;
        blocked = false;
        moved = false;
    }

    public Burst request(int activeCount, float touchX, float touchY,
                         float viewportWidth, float viewportHeight, float burstSize) {
        if (activeCount >= MAX_ACTIVE) return null;
        int character = nextCharacter;
        nextCharacter = character == CHARACTER_COUNT ? 1 : character + 1;
        return new Burst(character,
                visibleCenter(touchX, viewportWidth, burstSize),
                visibleCenter(touchY, viewportHeight, burstSize),
                DURATION_MS,
                (character & 1) == 1 ? -12f : 12f);
    }

    private static float visibleCenter(float coordinate, float extent, float size) {
        float safeExtent = Math.max(0f, extent);
        float safeSize = Math.max(0f, size);
        if (safeExtent <= safeSize) return safeExtent * .5f;
        float half = safeSize * .5f;
        if (Float.isNaN(coordinate) || Float.isInfinite(coordinate)) return safeExtent * .5f;
        return Math.max(half, Math.min(safeExtent - half, coordinate));
    }

    public static final class Burst {
        private final int characterIndex;
        private final float centerX, centerY;
        private final long durationMs;
        private final float rotationDegrees;

        private Burst(int characterIndex, float centerX, float centerY,
                      long durationMs, float rotationDegrees) {
            this.characterIndex = characterIndex;
            this.centerX = centerX;
            this.centerY = centerY;
            this.durationMs = durationMs;
            this.rotationDegrees = rotationDegrees;
        }

        public int characterIndex() { return characterIndex; }
        public float centerX() { return centerX; }
        public float centerY() { return centerY; }
        public long durationMs() { return durationMs; }
        public float rotationDegrees() { return rotationDegrees; }
    }
}
