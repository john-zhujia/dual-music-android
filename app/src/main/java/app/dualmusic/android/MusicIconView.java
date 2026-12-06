package app.dualmusic.android;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.StateListAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Original scalable line icons drawn in a 24-unit grid, without font glyphs or external assets. */
public final class MusicIconView extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final RectF rect=new RectF();
    private String icon;
    private int color;
    private boolean circle;

    public MusicIconView(Context context,String icon,int color){
        super(context);this.icon=icon==null?"play":icon;this.color=color;
        setMinimumWidth(dp(HarborTheme.TOUCH_TARGET_DP));setMinimumHeight(dp(HarborTheme.TOUCH_TARGET_DP));setClickable(true);setFocusable(true);
        setStateListAnimator(pressAnimator());
    }
    public void setIcon(String value){icon=value==null?"play":value;invalidate();}
    public void setColor(int value){color=value;invalidate();}
    /** Draws an outline circle around the icon; backgrounds remain controlled by the caller. */
    public void setCircle(boolean value){circle=value;invalidate();}
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int target=dp(HarborTheme.TOUCH_TARGET_DP),width=resolveSize(target,widthSpec),height=resolveSize(target,heightSpec);
        // Decorative child icons obey compact parent bounds; interactive icons retain their full hit area.
        if(isClickable()){width=Math.max(target,width);height=Math.max(target,height);}
        setMeasuredDimension(width,height);
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        float innerWidth=Math.max(0,getWidth()-getPaddingLeft()-getPaddingRight());
        float innerHeight=Math.max(0,getHeight()-getPaddingTop()-getPaddingBottom());
        float size=Math.min(innerWidth,innerHeight)*(circle?.88f:.52f);
        if(size<=0)return;
        int save=canvas.save();canvas.translate(getPaddingLeft()+(innerWidth-size)/2,getPaddingTop()+(innerHeight-size)/2);canvas.scale(size/24,size/24);
        paint.setColor(color);paint.setAlpha(isEnabled()?255:95);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.75f);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);path.reset();
        if(circle){
            paint.setStyle(Paint.Style.FILL);paint.setAlpha(isEnabled()?(isPressed()?42:24):12);canvas.drawCircle(12,12,11.25f,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setAlpha(isEnabled()?230:80);paint.setStrokeWidth(1.45f);canvas.drawCircle(12,12,10.7f,paint);
            paint.setAlpha(isEnabled()?255:95);canvas.translate(4.4f,4.4f);canvas.scale(.6333f,.6333f);
        }
        switch(icon){
            case "play": path.moveTo(8,4.8f);path.lineTo(19,12);path.lineTo(8,19.2f);path.close();paint.setStyle(Paint.Style.FILL);canvas.drawPath(path,paint);break;
            case "pause": paint.setStrokeWidth(3.4f);canvas.drawLine(8.3f,5,8.3f,19,paint);canvas.drawLine(15.7f,5,15.7f,19,paint);break;
            case "prev":case "previous": triangle(canvas,16.8f,5,6.5f,12,16.8f,19);canvas.drawLine(5,5,5,19,paint);break;
            case "next": triangle(canvas,7.2f,5,17.5f,12,7.2f,19);canvas.drawLine(19,5,19,19,paint);break;
            case "queue":case "playlist": canvas.drawLine(4,6,16,6,paint);canvas.drawLine(4,12,16,12,paint);canvas.drawLine(4,18,20,18,paint);path.moveTo(19,4.5f);path.lineTo(22,7);path.lineTo(19,9.5f);canvas.drawPath(path,paint);break;
            case "close": canvas.drawLine(6,6,18,18,paint);canvas.drawLine(18,6,6,18,paint);break;
            case "down": path.moveTo(5,9);path.lineTo(12,16);path.lineTo(19,9);canvas.drawPath(path,paint);break;
            case "up": path.moveTo(5,15);path.lineTo(12,8);path.lineTo(19,15);canvas.drawPath(path,paint);break;
            case "heart": path.moveTo(12,20);path.cubicTo(9,17.5f,3,13.4f,3,8.5f);path.cubicTo(3,3.3f,9,2.6f,12,7);path.cubicTo(15,2.6f,21,3.3f,21,8.5f);path.cubicTo(21,13.4f,15,17.5f,12,20);canvas.drawPath(path,paint);break;
            case "search": canvas.drawCircle(10.5f,10.5f,6.5f,paint);canvas.drawLine(15.5f,15.5f,20.5f,20.5f,paint);break;
            case "home": canvas.drawCircle(12,12,9,paint);path.moveTo(14.7f,6.3f);path.lineTo(14.7f,14.1f);path.cubicTo(14.7f,18,8,18,8,14.7f);path.cubicTo(8,12.5f,11,12,14.7f,13.5f);path.moveTo(14.7f,6.3f);path.lineTo(18,8);canvas.drawPath(path,paint);break;
            case "library": rect.set(3,5,17.5f,20);canvas.drawRoundRect(rect,2,2,paint);path.moveTo(7,2);path.lineTo(21,2);path.lineTo(21,16);path.moveTo(11,9);path.lineTo(11,16);path.cubicTo(6,19,5,13,11,14);path.moveTo(11,9);path.lineTo(14,10);canvas.drawPath(path,paint);break;
            case "menu":case "more": paint.setStyle(Paint.Style.FILL);canvas.drawCircle(12,5,1.4f,paint);canvas.drawCircle(12,12,1.4f,paint);canvas.drawCircle(12,19,1.4f,paint);break;
            case "stop": rect.set(6,6,18,18);canvas.drawRoundRect(rect,1.5f,1.5f,paint);break;
            case "add": canvas.drawLine(5,12,19,12,paint);canvas.drawLine(12,5,12,19,paint);break;
            case "trash": canvas.drawLine(4,6,20,6,paint);path.moveTo(6,6);path.lineTo(7,21);path.lineTo(17,21);path.lineTo(18,6);path.moveTo(9,6);path.lineTo(9,3);path.lineTo(15,3);path.lineTo(15,6);canvas.drawPath(path,paint);canvas.drawLine(10,10,10.5f,17,paint);canvas.drawLine(14,10,13.5f,17,paint);break;
            default: canvas.drawCircle(12,12,8,paint);
        }
        canvas.restoreToCount(save);
    }
    private StateListAnimator pressAnimator(){
        StateListAnimator states=new StateListAnimator();states.addState(new int[]{android.R.attr.state_pressed},scale(.94f,90));states.addState(new int[]{},scale(1f,150));return states;
    }
    private AnimatorSet scale(float value,long duration){
        AnimatorSet set=new AnimatorSet();ObjectAnimator x=ObjectAnimator.ofFloat(this,View.SCALE_X,value),y=ObjectAnimator.ofFloat(this,View.SCALE_Y,value);x.setDuration(duration);y.setDuration(duration);set.playTogether(x,y);return set;
    }
    private void triangle(Canvas canvas,float x1,float y1,float x2,float y2,float x3,float y3){path.moveTo(x1,y1);path.lineTo(x2,y2);path.lineTo(x3,y3);path.close();paint.setStyle(Paint.Style.FILL);canvas.drawPath(path,paint);paint.setStyle(Paint.Style.STROKE);}
    private int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}
}
