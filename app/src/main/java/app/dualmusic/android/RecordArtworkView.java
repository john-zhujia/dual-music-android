package app.dualmusic.android;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** Original native record artwork. The album rotates; the tonearm stays still. */
public final class RecordArtworkView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path arm = new Path();
    private final RectF arc = new RectF();
    private final float density;
    private Bitmap artwork;
    private Shader coverShader, discShader;
    private ValueAnimator rotation;
    private float angle, centerX, centerY, radius, coverRadius;
    private boolean playing, attached, released, aggregatedVisible = true;
    private int accent=HarborTheme.ACCENT;

    public RecordArtworkView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        setContentDescription("黑胶唱片");
        setClickable(true);
        setFocusable(true);
    }

    public void setArtwork(Bitmap bitmap) {
        if (released) return;
        artwork = bitmap != null && !bitmap.isRecycled() ? bitmap : null;
        accent=artwork==null?HarborTheme.ACCENT:sampleAccent(artwork);
        updateShaders();
        invalidate();
    }

    /** Optional future binding hook; existing callers can continue using only setArtwork. */
    public void setAccentColor(int color) {
        if(released)return;
        accent=color;updateShaders();invalidate();
    }

    public void setPlaying(boolean value) {
        if (released) return;
        playing = value;
        updateAnimation();
        invalidate();
    }

    /** This view belongs to a single player surface; release it when that surface closes. */
    public void release() {
        released = true;
        stopAnimation();
        artwork = null;
        coverShader = null;
        discShader = null;
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int desired = Math.round(320f * density);
        setMeasuredDimension(resolveSize(desired + getPaddingLeft() + getPaddingRight(), widthSpec),
                resolveSize(desired + getPaddingTop() + getPaddingBottom(), heightSpec));
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        float innerWidth = Math.max(0, width - getPaddingLeft() - getPaddingRight());
        float innerHeight = Math.max(0, height - getPaddingTop() - getPaddingBottom());
        centerX = getPaddingLeft() + innerWidth * .5f;
        centerY = getPaddingTop() + innerHeight * .55f;
        radius = Math.min(innerWidth * .405f, innerHeight * .37f);
        coverRadius = radius * (2f / 3f);
        updateShaders();
    }

    private void updateShaders() {
        if (radius <= 0) return;
        int warm=HarborTheme.blend(0xff1a171b,accent,.10f),mid=HarborTheme.blend(0xff242326,accent,.08f);
        discShader = new RadialGradient(centerX, centerY, radius,
                new int[] {0xff101113, warm, 0xff0b0d0f, mid, 0xff090a0c},
                new float[] {0f, .46f, .63f, .89f, 1f}, Shader.TileMode.CLAMP);
        coverShader = null;
        if (artwork != null && !artwork.isRecycled() && artwork.getWidth() > 0 && artwork.getHeight() > 0) {
            BitmapShader shader = new BitmapShader(artwork, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float scale = coverRadius * 2f / Math.min(artwork.getWidth(), artwork.getHeight());
            Matrix matrix = new Matrix();
            matrix.setScale(scale, scale);
            matrix.postTranslate(centerX - artwork.getWidth() * scale * .5f, centerY - artwork.getHeight() * scale * .5f);
            shader.setLocalMatrix(matrix);
            coverShader = shader;
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (radius <= 0 || released) return;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor(0x30000000);
        canvas.drawCircle(centerX, centerY + 6f * density, radius + 9f * density, paint);
        paint.setColor(HarborTheme.withAlpha(accent,30));
        canvas.drawCircle(centerX,centerY,radius+5f*density,paint);
        paint.setColor(HarborTheme.withAlpha(HarborTheme.SUNSET,52));
        canvas.drawCircle(centerX, centerY, radius + 2f * density, paint);
        int save = canvas.save();
        canvas.rotate(angle, centerX, centerY);
        paint.setShader(discShader);
        canvas.drawCircle(centerX, centerY, radius, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(.5f, density * .55f));
        float groove = Math.max(2f * density, radius / 48f);
        int line = 0;
        for (float r = coverRadius + groove * 2; r < radius - density * 3f; r += groove) {
            paint.setColor((line++ % 4 == 0) ? 0x24ffffff : 0x10ffffff);
            canvas.drawCircle(centerX, centerY, r, paint);
        }
        paint.setStrokeWidth(radius * .10f);
        paint.setColor(0x0cffffff);
        arc.set(centerX - radius * .78f, centerY - radius * .78f, centerX + radius * .78f, centerY + radius * .78f);
        canvas.drawArc(arc, 205f, 38f, false, paint);
        canvas.drawArc(arc, 25f, 38f, false, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(HarborTheme.withAlpha(HarborTheme.SUNSET,210));
        canvas.drawCircle(centerX,centerY,coverRadius+5f*density,paint);
        paint.setColor(HarborTheme.withAlpha(accent,230));
        canvas.drawCircle(centerX,centerY,coverRadius+3f*density,paint);
        paint.setColor(0xff08090a);canvas.drawCircle(centerX, centerY, coverRadius + density, paint);
        if (coverShader != null) paint.setShader(coverShader);
        else paint.setColor(HarborTheme.HARBOR_MID);
        canvas.drawCircle(centerX, centerY, coverRadius, paint);
        paint.setShader(null);
        if (coverShader == null) {
            paint.setColor(HarborTheme.PLAYER_TEXT);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(coverRadius * .8f);
            canvas.drawText("♪", centerX, centerY + coverRadius * .27f, paint);
        }
        paint.setColor(HarborTheme.SUNSET_SOFT);
        canvas.drawCircle(centerX, centerY, Math.max(1.5f * density, radius * .016f), paint);
        canvas.restoreToCount(save);
        drawTonearm(canvas);
    }

    private void drawTonearm(Canvas canvas) {
        float pivotX = centerX + radius * .25f;
        float pivotY = centerY - radius * 1.20f;
        int armSave = canvas.save();
        if (!playing) canvas.rotate(-22f, pivotX, pivotY);
        float elbowX = centerX + radius * .70f;
        float elbowY = centerY - radius * .72f;
        float tipX = centerX + radius * .48f;
        float tipY = centerY - radius * .55f;
        arm.reset();
        arm.moveTo(pivotX, pivotY);
        arm.lineTo(elbowX, elbowY);
        arm.lineTo(tipX, tipY);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(7f * density);
        paint.setColor(0x55000000);
        canvas.save(); canvas.translate(density, 3f * density); canvas.drawPath(arm, paint); canvas.restore();
        paint.setStrokeWidth(4.8f * density);
        paint.setColor(0xffb8c1c0);
        canvas.drawPath(arm, paint);
        paint.setStrokeWidth(1.1f * density);
        paint.setColor(HarborTheme.SUNSET_SOFT);
        canvas.drawPath(arm, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff525d5e);
        canvas.drawCircle(pivotX, pivotY, 10f * density, paint);
        paint.setColor(HarborTheme.SUNSET_SOFT);
        canvas.drawCircle(pivotX, pivotY, 5.5f * density, paint);
        int save = canvas.save();
        canvas.rotate(28f, tipX, tipY);
        paint.setColor(HarborTheme.PLAYER_TEXT);
        arc.set(tipX - 5f * density, tipY - 2f * density, tipX + 5f * density, tipY + 16f * density);
        canvas.drawRoundRect(arc, 2f * density, 2f * density, paint);
        paint.setColor(0xff8e9996);
        canvas.drawRect(tipX - 4f * density, tipY + 9f * density, tipX + 4f * density, tipY + 14f * density, paint);
        canvas.restoreToCount(save);
        paint.setStrokeCap(Paint.Cap.BUTT);
        canvas.restoreToCount(armSave);
    }

    private void updateAnimation() {
        boolean shouldRun = !released && playing && attached && aggregatedVisible && isShown() && getWindowVisibility() == VISIBLE;
        if (shouldRun && rotation == null) {
            rotation = ValueAnimator.ofFloat(angle, angle + 360f);
            rotation.setDuration(20000L);
            rotation.setInterpolator(new LinearInterpolator());
            rotation.setRepeatCount(ValueAnimator.INFINITE);
            rotation.addUpdateListener(animator -> { angle = ((Float) animator.getAnimatedValue()) % 360f; invalidate(); });
            rotation.start();
        } else if (!shouldRun) stopAnimation();
    }

    private void stopAnimation() {
        if (rotation != null) { rotation.cancel(); rotation.removeAllUpdateListeners(); rotation = null; }
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); attached = true; updateAnimation(); }
    @Override protected void onDetachedFromWindow() { attached = false; stopAnimation(); super.onDetachedFromWindow(); }
    @Override protected void onVisibilityChanged(View changedView, int visibility) { super.onVisibilityChanged(changedView, visibility); updateAnimation(); }
    @Override protected void onWindowVisibilityChanged(int visibility) { super.onWindowVisibilityChanged(visibility); updateAnimation(); }
    @Override public void onVisibilityAggregated(boolean isVisible) { super.onVisibilityAggregated(isVisible); aggregatedVisible = isVisible; updateAnimation(); }

    private int sampleAccent(Bitmap bitmap){
        try{
            long red=0,green=0,blue=0,count=0;int width=bitmap.getWidth(),height=bitmap.getHeight();
            for(int y=1;y<=3;y++)for(int x=1;x<=3;x++){
                int color=bitmap.getPixel(width*x/4,height*y/4);if(android.graphics.Color.alpha(color)<180)continue;
                red+=android.graphics.Color.red(color);green+=android.graphics.Color.green(color);blue+=android.graphics.Color.blue(color);count++;
            }
            if(count==0)return HarborTheme.ACCENT;
            int sampled=android.graphics.Color.rgb((int)(red/count),(int)(green/count),(int)(blue/count));
            return HarborTheme.blend(HarborTheme.ACCENT,sampled,.46f);
        }catch(RuntimeException ignored){return HarborTheme.ACCENT;}
    }
}
