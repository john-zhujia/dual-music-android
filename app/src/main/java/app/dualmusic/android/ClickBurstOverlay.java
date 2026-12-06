package app.dualmusic.android;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.AttributeSet;
import android.util.SparseArray;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import app.dualmusic.R;
import app.dualmusic.core.ClickBurstPolicy;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Non-interactive animation layer for character click bursts.
 *
 * Integration: add this view as the last child of a FrameLayout, observe ACTION_DOWN on the
 * host without consuming it, then call {@link #burst(float, float, int)} with local coordinates.
 */
public final class ClickBurstOverlay extends FrameLayout {
    private static final int[] CHARACTERS = {
            R.drawable.chibi_1, R.drawable.chibi_2, R.drawable.chibi_3,
            R.drawable.chibi_4, R.drawable.chibi_5, R.drawable.chibi_6,
            R.drawable.chibi_7, R.drawable.chibi_8, R.drawable.chibi_9,
            R.drawable.chibi_10, R.drawable.chibi_11, R.drawable.chibi_12
    };

    private final Map<ImageView, Animator> active = new IdentityHashMap<ImageView, Animator>();
    private final SparseArray<Bitmap> bitmaps = new SparseArray<Bitmap>();
    private final int effectSize, riseDistance;

    public ClickBurstOverlay(Context context) { this(context, null); }
    public ClickBurstOverlay(Context context, AttributeSet attributes) { this(context, attributes, 0); }
    public ClickBurstOverlay(Context context, AttributeSet attributes, int style) {
        super(context, attributes, style);
        effectSize = dp(76);
        riseDistance = dp(52);
        setClipChildren(false);
        setClipToPadding(false);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setContentDescription("角色点击效果");
    }

    /** Starts one burst. Variant accepts any integer and wraps over the twelve resources. */
    public void burst(float x, float y, int variant) {
        if (!isAttachedToWindow() || getWidth() <= 0 || getHeight() <= 0
                || active.size() >= ClickBurstPolicy.MAX_ACTIVE) return;
        int normalized = ((variant - 1) % CHARACTERS.length + CHARACTERS.length) % CHARACTERS.length;
        final ImageView image = new ImageView(getContext());
        image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        image.setClickable(false);
        image.setFocusable(false);
        image.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        Bitmap bitmap = bitmap(CHARACTERS[normalized]);
        // Do not ask Resources to decode the same large image again after an OOM failure.
        if (bitmap == null) return;
        image.setImageBitmap(bitmap);

        float half = effectSize * .5f;
        float centerX = getWidth() <= effectSize ? getWidth() * .5f
                : Math.max(half, Math.min(getWidth() - half, x));
        float centerY = getHeight() <= effectSize ? getHeight() * .5f
                : Math.max(half, Math.min(getHeight() - half, y));
        LayoutParams params = new LayoutParams(effectSize, effectSize);
        params.leftMargin = Math.round(centerX - half);
        params.topMargin = Math.round(centerY - half);
        addView(image, params);

        float direction = (normalized & 1) == 0 ? -12f : 12f;
        image.setAlpha(0f);
        image.setScaleX(.68f);
        image.setScaleY(.68f);
        image.setRotation(-direction * .45f);
        ObjectAnimator animator = ObjectAnimator.ofPropertyValuesHolder(image,
                PropertyValuesHolder.ofFloat(View.ALPHA, 0f, 1f, 1f, 0f),
                PropertyValuesHolder.ofFloat(View.SCALE_X, .68f, 1.10f, .92f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, .68f, 1.10f, .92f),
                PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, 0f, -riseDistance),
                PropertyValuesHolder.ofFloat(View.ROTATION, -direction * .45f, direction));
        animator.setDuration(ClickBurstPolicy.DURATION_MS);
        animator.setInterpolator(new DecelerateInterpolator(1.15f));
        animator.addListener(new AnimatorListenerAdapter() {
            private boolean finished;
            @Override public void onAnimationEnd(Animator animation) { finish(); }
            @Override public void onAnimationCancel(Animator animation) { finish(); }
            private void finish() {
                if (finished) return;
                finished = true;
                active.remove(image);
                image.setImageDrawable(null);
                if (image.getParent() == ClickBurstOverlay.this) removeView(image);
            }
        });
        active.put(image, animator);
        animator.start();
    }

    public int activeCount() { return active.size(); }
    public int effectSizePx() { return effectSize; }

    /** Cancels animations and releases decoded character bitmaps. Safe to call repeatedly. */
    public void clearEffects() {
        for (Animator animator : new ArrayList<Animator>(active.values())) animator.cancel();
        for (ImageView image : new ArrayList<ImageView>(active.keySet())) image.setImageDrawable(null);
        active.clear();
        removeAllViews();
        for (int i = 0; i < bitmaps.size(); i++) {
            Bitmap bitmap = bitmaps.valueAt(i);
            if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
        }
        bitmaps.clear();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) { return false; }
    @Override public boolean onTouchEvent(MotionEvent event) { return false; }
    @Override protected void onDetachedFromWindow() { clearEffects(); super.onDetachedFromWindow(); }

    private Bitmap bitmap(int resource) {
        Bitmap cached = bitmaps.get(resource);
        if (cached != null && !cached.isRecycled()) return cached;
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap decoded = BitmapFactory.decodeResource(getResources(), resource, options);
            if (decoded != null) bitmaps.put(resource, decoded);
            return decoded;
        } catch (RuntimeException | OutOfMemoryError failure) {
            return null;
        }
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
