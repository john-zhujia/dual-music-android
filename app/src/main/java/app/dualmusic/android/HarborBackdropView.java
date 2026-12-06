package app.dualmusic.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/** Decorative local-only harbor atmosphere. It draws no artwork and performs no IO. */
public final class HarborBackdropView extends View {
    public static final int VARIANT_HOME = 0;
    public static final int VARIANT_EMPTY = 1;
    public static final int VARIANT_DARK = 2;

    private static final float[] LIGHT_X = {.08f,.17f,.31f,.48f,.63f,.79f,.91f};
    private static final float[] LIGHT_Y = {.20f,.32f,.16f,.27f,.12f,.29f,.19f};
    private static final float[] LIGHT_SIZE = {1.2f,1.8f,1.1f,1.5f,1.2f,1.7f,1.1f};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF arc = new RectF();
    private final float density;
    private int variant = VARIANT_HOME;

    public HarborBackdropView(Context context) { this(context, null); }
    public HarborBackdropView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(false);
        setFocusable(false);
    }

    public void setVariant(int value) {
        int checked = value == VARIANT_EMPTY || value == VARIANT_DARK ? value : VARIANT_HOME;
        if (variant == checked) return;
        variant = checked;
        invalidate();
    }

    public int getVariant() { return variant; }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth(), height = getHeight();
        if (width <= 0f || height <= 0f) return;
        drawAtmosphere(canvas, width, height);
        drawGlow(canvas, width, height);
        drawLights(canvas, width, height);
        drawWaves(canvas, width, height);
        if (variant == VARIANT_EMPTY) drawEmptyDecoration(canvas, width, height);
    }

    private void drawAtmosphere(Canvas canvas, float width, float height) {
        int[] colors = variant == VARIANT_DARK
                ? new int[]{HarborTheme.HARBOR, HarborTheme.blend(HarborTheme.HARBOR, HarborTheme.HARBOR_MID, .58f), 0xff102830}
                : new int[]{HarborTheme.CANVAS, HarborTheme.SURFACE_TINT, HarborTheme.blend(HarborTheme.SUNSET_SOFT, HarborTheme.CANVAS, .70f)};
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0f, 0f, width, height, colors, new float[]{0f,.58f,1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, width, height, paint);
        paint.setShader(null);
    }

    private void drawGlow(Canvas canvas, float width, float height) {
        float centerX = width * .84f, centerY = height * .15f;
        float radius = Math.max(width, height) * (variant == VARIANT_DARK ? .25f : .34f);
        int inner = HarborTheme.withAlpha(variant == VARIANT_DARK ? HarborTheme.SUNSET : HarborTheme.SUNSET_SOFT, variant == VARIANT_DARK ? 70 : 118);
        paint.setShader(new RadialGradient(centerX, centerY, radius,
                new int[]{inner, HarborTheme.withAlpha(HarborTheme.ACCENT_SOFT, 30), 0x00ffffff},
                new float[]{0f,.48f,1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(centerX, centerY, radius, paint);
        paint.setShader(null);
    }

    private void drawLights(Canvas canvas, float width, float height) {
        paint.setStyle(Paint.Style.FILL);
        int base = variant == VARIANT_DARK ? HarborTheme.SUNSET_SOFT : HarborTheme.ACCENT;
        for (int i=0;i<LIGHT_X.length;i++) {
            int alpha = variant == VARIANT_DARK ? 92 - i * 5 : 42 - i * 3;
            paint.setColor(HarborTheme.withAlpha(base, alpha));
            canvas.drawCircle(width * LIGHT_X[i], height * LIGHT_Y[i], LIGHT_SIZE[i] * density, paint);
        }
    }

    private void drawWaves(Canvas canvas, float width, float height) {
        float base = height * (variant == VARIANT_EMPTY ? .72f : .70f);
        wave(canvas, width, height, base, height * .035f,
                HarborTheme.withAlpha(variant == VARIANT_DARK ? HarborTheme.HARBOR_MID : HarborTheme.SUNSET_SOFT, variant == VARIANT_DARK ? 135 : 94), .05f);
        wave(canvas, width, height, base + height * .07f, height * .045f,
                HarborTheme.withAlpha(variant == VARIANT_DARK ? HarborTheme.SEA_GLASS : HarborTheme.ACCENT_SOFT, variant == VARIANT_DARK ? 88 : 145), .38f);
        wave(canvas, width, height, base + height * .14f, height * .03f,
                HarborTheme.withAlpha(variant == VARIANT_DARK ? 0xff0f2830 : HarborTheme.SEA_GLASS, variant == VARIANT_DARK ? 190 : 54), .70f);
    }

    private void wave(Canvas canvas, float width, float height, float baseline, float amplitude, int color, float phase) {
        path.reset();
        path.moveTo(-width * .08f, baseline);
        float quarter = width * .25f;
        float shift = phase * width;
        path.cubicTo(quarter * .35f + shift, baseline - amplitude,
                quarter * .75f + shift, baseline + amplitude, quarter + shift, baseline);
        path.cubicTo(quarter * 1.35f + shift, baseline - amplitude,
                quarter * 1.75f + shift, baseline + amplitude, quarter * 2f + shift, baseline);
        path.cubicTo(quarter * 2.35f + shift, baseline - amplitude,
                quarter * 2.75f + shift, baseline + amplitude, quarter * 3f + shift, baseline);
        path.cubicTo(quarter * 3.35f + shift, baseline - amplitude,
                quarter * 3.75f + shift, baseline + amplitude, width * 1.2f, baseline);
        path.lineTo(width * 1.2f, height);
        path.lineTo(-width * .08f, height);
        path.close();
        paint.setShader(null);paint.setStyle(Paint.Style.FILL);paint.setColor(color);canvas.drawPath(path, paint);
    }

    private void drawEmptyDecoration(Canvas canvas, float width, float height) {
        float centerX = width * .5f, centerY = height * .43f;
        float radius = Math.min(width, height) * .075f;
        radius = Math.max(radius, 30f * density);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(HarborTheme.withAlpha(HarborTheme.SUNSET, 48));
        canvas.drawCircle(centerX, centerY, radius * 1.55f, paint);
        paint.setColor(HarborTheme.withAlpha(HarborTheme.SURFACE, 190));
        canvas.drawCircle(centerX, centerY, radius, paint);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(Math.max(1.5f * density, radius * .045f));paint.setColor(HarborTheme.withAlpha(HarborTheme.HARBOR_MID, 142));
        arc.set(centerX-radius*.62f,centerY-radius*.27f,centerX+radius*.62f,centerY+radius*.97f);
        canvas.drawArc(arc,202f,136f,false,paint);
        canvas.drawLine(centerX-radius*.76f,centerY+radius*.34f,centerX+radius*.76f,centerY+radius*.34f,paint);
        path.reset();path.moveTo(centerX+radius*.12f,centerY-radius*.55f);path.lineTo(centerX+radius*.12f,centerY+radius*.14f);path.lineTo(centerX+radius*.52f,centerY+radius*.03f);path.moveTo(centerX+radius*.12f,centerY-radius*.55f);path.lineTo(centerX+radius*.48f,centerY-radius*.43f);canvas.drawPath(path,paint);
        paint.setStyle(Paint.Style.FILL);paint.setColor(HarborTheme.withAlpha(HarborTheme.ACCENT, 158));
        canvas.drawCircle(centerX-radius*.03f,centerY+radius*.27f,radius*.13f,paint);
        canvas.drawCircle(centerX+radius*.38f,centerY+radius*.15f,radius*.13f,paint);
        paint.setStrokeCap(Paint.Cap.BUTT);
    }
}
