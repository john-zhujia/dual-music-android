package app.dualmusic.android;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import app.dualmusic.core.ClickBurstPolicy;

/**
 * A non-consuming dialog root that observes completed taps and paints the character effect
 * above the dialog. Child dispatch runs first so ordinary controls keep their exact behavior.
 */
public final class ClickBurstHostLayout extends FrameLayout {
    public interface Blocker { boolean blocked(); }
    public interface Fallback {
        void burstAfterWindowChange(ClickBurstHostLayout source, float rawX, float rawY, int variant);
    }

    private final ClickBurstPolicy policy;
    private final ClickBurstOverlay overlay;
    private final Blocker blocker;
    private final Fallback fallback;

    public ClickBurstHostLayout(Context context, View content, Blocker blocker, Fallback fallback) {
        super(context);
        this.blocker = blocker;
        this.fallback = fallback;
        policy = new ClickBurstPolicy(dp(12));
        overlay = new ClickBurstOverlay(context);
        setClipChildren(false);
        setClipToPadding(false);
        addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addView(overlay, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        // Let controls run first. A click may dismiss this window or open another dialog.
        boolean handled = super.dispatchTouchEvent(event);
        boolean blocked = (blocker != null && blocker.blocked()) || event.getPointerCount() != 1;
        long time = event.getEventTime();
        float x = event.getX(), y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                policy.onDown(x, y, time, blocked);
                break;
            case MotionEvent.ACTION_MOVE:
                policy.onMove(x, y, blocked);
                break;
            case MotionEvent.ACTION_UP:
                ClickBurstPolicy.Burst burst = policy.onUp(x, y, time, overlay.activeCount(),
                        getWidth(), getHeight(), overlay.effectSizePx(), blocked);
                if (burst != null) {
                    if (fallback != null) {
                        fallback.burstAfterWindowChange(this, event.getRawX(), event.getRawY(),
                                burst.characterIndex());
                    } else if (isAttachedToWindow()) {
                        overlay.burst(burst.centerX(), burst.centerY(), burst.characterIndex());
                    }
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_CANCEL:
                policy.onCancel();
                break;
            default:
                break;
        }
        return handled;
    }

    /** Paints a burst using screen coordinates, once this dialog has completed layout. */
    public void burstFromScreen(final float rawX, final float rawY, final int variant) {
        if (!isAttachedToWindow()) return;
        if (getWidth() <= 0 || getHeight() <= 0) {
            post(() -> burstFromScreen(rawX, rawY, variant));
            return;
        }
        int[] position = new int[2];
        getLocationOnScreen(position);
        overlay.burst(rawX - position[0], rawY - position[1], variant);
    }

    public ClickBurstOverlay overlay() { return overlay; }

    /** Cancels gesture state and releases every transient animation bitmap. */
    public void clearEffects() {
        policy.onCancel();
        overlay.clearEffects();
    }

    @Override protected void onDetachedFromWindow() {
        clearEffects();
        super.onDetachedFromWindow();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
