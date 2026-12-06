package app.dualmusic.android;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Soft album-color atmosphere. Only a private tiny copy is processed; shared covers stay untouched. */
public final class AlbumBackgroundView extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final RectF bounds=new RectF();
    private Bitmap source,softCover;
    private int accent=HarborTheme.ACCENT;
    public AlbumBackgroundView(Context context){super(context);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    public void setArtwork(Bitmap bitmap,int accentColor){
        accent=accentColor;
        Bitmap checked=bitmap!=null&&!bitmap.isRecycled()?bitmap:null;
        if(checked!=source){
            source=checked;Bitmap previous=softCover;softCover=null;if(previous!=null&&!previous.isRecycled())previous.recycle();
            if(checked!=null){
                try{
                    Bitmap tiny=Bitmap.createScaledBitmap(checked,24,24,true);
                    int[] pixels=new int[24*24],output=new int[pixels.length];tiny.getPixels(pixels,0,24,0,0,24,24);
                    for(int pass=0;pass<2;pass++){
                        for(int y=0;y<24;y++)for(int x=0;x<24;x++){
                            int red=0,green=0,blue=0,count=0;
                            for(int dy=-3;dy<=3;dy++)for(int dx=-3;dx<=3;dx++){
                                int p=pixels[Math.max(0,Math.min(23,y+dy))*24+Math.max(0,Math.min(23,x+dx))];
                                red+=Color.red(p);green+=Color.green(p);blue+=Color.blue(p);count++;
                            }
                            output[y*24+x]=Color.rgb(red/count,green/count,blue/count);
                        }
                        int[] swap=pixels;pixels=output;output=swap;
                    }
                    softCover=Bitmap.createBitmap(pixels,24,24,Bitmap.Config.ARGB_8888);
                    // A 24px source could be the shared image itself; never recycle it.
                    if(tiny!=checked)tiny.recycle();
                }catch(RuntimeException|OutOfMemoryError ignored){softCover=null;}
            }
        }
        invalidate();
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);float width=getWidth(),height=getHeight();if(width<=0||height<=0)return;
        int checked=Color.alpha(accent)<180?HarborTheme.ACCENT:accent;
        int dusk=HarborTheme.blend(HarborTheme.HARBOR,checked,.18f),warm=HarborTheme.blend(HarborTheme.HARBOR_MID,HarborTheme.SUNSET,.18f);
        paint.setShader(new LinearGradient(0,0,width,height,new int[]{dusk,HarborTheme.HARBOR,warm},new float[]{0,.58f,1},Shader.TileMode.CLAMP));
        canvas.drawRect(0,0,width,height,paint);paint.setShader(null);
        if(softCover!=null&&!softCover.isRecycled()){
            float edge=Math.max(width,height)*1.14f;bounds.set((width-edge)/2,(height-edge)/2,(width+edge)/2,(height+edge)/2);
            paint.setAlpha(150);canvas.drawBitmap(softCover,null,bounds,paint);paint.setAlpha(255);
        }
        float glow=Math.max(width,height)*.72f;
        paint.setShader(new RadialGradient(width*.84f,height*.08f,glow,new int[]{HarborTheme.withAlpha(HarborTheme.SUNSET,72),0x00e9a84b},null,Shader.TileMode.CLAMP));
        canvas.drawRect(0,0,width,height,paint);paint.setShader(null);
        paint.setShader(new RadialGradient(width*.08f,height*.72f,glow,new int[]{HarborTheme.withAlpha(checked,52),0x00f26674},null,Shader.TileMode.CLAMP));
        canvas.drawRect(0,0,width,height,paint);paint.setShader(null);
        paint.setShader(new LinearGradient(0,0,0,height,new int[]{0xb8191720,0x9c201a22,0xdc17171d},new float[]{0,.54f,1},Shader.TileMode.CLAMP));
        canvas.drawRect(0,0,width,height,paint);paint.setShader(null);
    }
}
