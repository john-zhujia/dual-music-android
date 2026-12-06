package app.dualmusic.android;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.dualmusic.core.TrackPresentation;
import java.util.List;
import org.json.JSONObject;

/** Recycled, flat music rows. Cover requests follow each row's current identity. */
public final class SongListAdapter extends BaseAdapter {
    public interface Actions {
        void play(JSONObject track);
        void favorite(JSONObject track);
        boolean isFavorite(JSONObject track);
        void menu(JSONObject track);
    }
    private final Context context;
    private final List<JSONObject> tracks;
    private final Actions actions;
    private final ArtworkLoader artworkLoader;
    private String currentProvider="",currentId="";
    public SongListAdapter(Context context,List<JSONObject> tracks,Actions actions){this(context,tracks,actions,null);}
    public SongListAdapter(Context context,List<JSONObject> tracks,Actions actions,ArtworkLoader artworkLoader){
        this.context=context;this.tracks=tracks;this.actions=actions;this.artworkLoader=artworkLoader;
    }
    /** Optional playback marker. Identity stays outside the song JSON so binding never mutates business data. */
    public void setCurrentTrack(String provider,String id){
        String nextProvider=provider==null?"":provider,nextId=id==null?"":id;
        if(currentProvider.equals(nextProvider)&&currentId.equals(nextId))return;
        currentProvider=nextProvider;currentId=nextId;notifyDataSetChanged();
    }
    @Override public int getCount(){return tracks.size();}
    @Override public JSONObject getItem(int position){return tracks.get(position);}
    @Override public long getItemId(int position){return position;}
    @Override public View getView(final int position,View recycled,ViewGroup parent){
        Holder holder;
        if(recycled==null){
            LinearLayout row=new LinearLayout(context);row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12),dp(8),dp(8),dp(8));row.setMinimumHeight(dp(HarborTheme.ROW_COVER_DP+HarborTheme.SPACE_6_DP));
            holder=new Holder();holder.indicator=new View(context);holder.indicator.setBackground(round(HarborTheme.ACCENT,2));row.addView(holder.indicator,new LinearLayout.LayoutParams(dp(3),dp(HarborTheme.ROW_COVER_DP)));
            FrameLayout cover=new FrameLayout(context);cover.setBackground(round(HarborTheme.SURFACE_TINT,HarborTheme.RADIUS_SMALL_DP));
            cover.setOutlineProvider(new ViewOutlineProvider(){@Override public void getOutline(View view,Outline outline){outline.setRoundRect(0,0,view.getWidth(),view.getHeight(),dp(HarborTheme.RADIUS_SMALL_DP));}});cover.setClipToOutline(true);
            holder.placeholder=text(18,HarborTheme.MUTED,true);holder.placeholder.setGravity(Gravity.CENTER);cover.addView(holder.placeholder,new FrameLayout.LayoutParams(-1,-1));
            holder.cover=new ImageView(context);holder.cover.setScaleType(ImageView.ScaleType.CENTER_CROP);holder.cover.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);cover.addView(holder.cover,new FrameLayout.LayoutParams(-1,-1));row.addView(cover,new LinearLayout.LayoutParams(dp(HarborTheme.ROW_COVER_DP),dp(HarborTheme.ROW_COVER_DP)));
            LinearLayout info=new LinearLayout(context);info.setOrientation(LinearLayout.VERTICAL);info.setGravity(Gravity.CENTER_VERTICAL);info.setPadding(dp(12),0,dp(4),0);
            holder.title=text(16,HarborTheme.INK,true);holder.title.setSingleLine(true);holder.title.setEllipsize(TextUtils.TruncateAt.END);info.addView(holder.title);
            holder.detail=text(HarborTheme.META_TEXT_SP,HarborTheme.MUTED,false);holder.detail.setSingleLine(true);holder.detail.setEllipsize(TextUtils.TruncateAt.END);holder.detail.setPadding(0,dp(3),0,0);info.addView(holder.detail);
            LinearLayout badges=new LinearLayout(context);badges.setOrientation(LinearLayout.HORIZONTAL);badges.setGravity(Gravity.CENTER_VERTICAL);badges.setPadding(0,dp(5),0,0);
            holder.source=badge(HarborTheme.ACCENT,HarborTheme.ACCENT_SOFT,true);badges.addView(holder.source);
            holder.quality=badge(HarborTheme.MUTED,HarborTheme.SURFACE_TINT,false);LinearLayout.LayoutParams qualityParams=new LinearLayout.LayoutParams(-2,-2);qualityParams.leftMargin=dp(6);badges.addView(holder.quality,qualityParams);info.addView(badges);
            row.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            holder.menu=new MusicIconView(context,"menu",HarborTheme.MUTED);holder.menu.setContentDescription("歌曲菜单");row.addView(holder.menu,new LinearLayout.LayoutParams(dp(HarborTheme.TOUCH_TARGET_DP),dp(HarborTheme.TOUCH_TARGET_DP)));
            row.setTag(holder);recycled=row;
        }else holder=(Holder)recycled.getTag();
        final Holder current=holder;final JSONObject track=getItem(position);final long binding=++holder.binding;
        holder.track=track;holder.cover.setImageDrawable(null);String provider=track.optString("provider");boolean cloud="netease".equals(provider);
        boolean playing=TrackPresentation.sameTrack(currentProvider,currentId,provider,track.optString("id"));holder.indicator.setVisibility(playing?View.VISIBLE:View.INVISIBLE);
        recycled.setBackground(rowBackground(playing));holder.title.setTextColor(HarborTheme.INK);
        if(track.optBoolean("artistPlaylist")){
            holder.indicator.setVisibility(View.INVISIBLE);holder.placeholder.setText("辑");holder.placeholder.setTextColor(HarborTheme.ACCENT);holder.title.setText(track.optString("title"));holder.title.setTextColor(HarborTheme.INK);holder.detail.setText("去重后顺序播放");
            styleBadge(holder.source,"歌手歌单",HarborTheme.INK,HarborTheme.ACCENT_SOFT);holder.quality.setVisibility(View.VISIBLE);styleBadge(holder.quality,track.optInt("count")+" 首",HarborTheme.HARBOR_MID,HarborTheme.blend(HarborTheme.SURFACE,HarborTheme.SEA_GLASS,.20f));
            holder.menu.setVisibility(View.GONE);recycled.setBackground(rowBackground(false));recycled.setOnClickListener(v->actions.play(track));recycled.setOnLongClickListener(null);return recycled;
        }
        holder.menu.setVisibility(View.VISIBLE);holder.placeholder.setText("♪");holder.placeholder.setTextColor(HarborTheme.MUTED);
        holder.title.setText(track.optString("title","歌曲暂不可用"));holder.detail.setText(track.optString("artist","未知歌手")+(track.optString("album").isEmpty()?"":" · "+track.optString("album")));
        int sourceColor=cloud?HarborTheme.INK:HarborTheme.HARBOR_MID;int sourceFill=cloud?HarborTheme.ACCENT_SOFT:HarborTheme.blend(HarborTheme.SURFACE,HarborTheme.SEA_GLASS,.20f);
        styleBadge(holder.source,TrackPresentation.providerLabel(provider),sourceColor,sourceFill);
        boolean unavailable=track.optBoolean("unavailable")||!track.optBoolean("available",true);String quality=unavailable?"暂不可用":TrackPresentation.catalogQualityLabel(track.optString("maxQuality"));
        if(quality.isEmpty())holder.quality.setVisibility(View.GONE);else{holder.quality.setVisibility(View.VISIBLE);styleBadge(holder.quality,quality,unavailable?HarborTheme.INK:HarborTheme.MUTED,unavailable?HarborTheme.ACCENT_SOFT:HarborTheme.SURFACE_TINT);}
        holder.menu.setOnClickListener(v->actions.menu(track));recycled.setOnClickListener(v->actions.play(track));recycled.setOnLongClickListener(v->{actions.menu(track);return true;});
        String artwork=track.optString("artwork");if(artworkLoader!=null&&!artwork.isEmpty())artworkLoader.load(artwork,(bitmap,accent)->{if(current.binding==binding&&current.track==track&&bitmap!=null&&!bitmap.isRecycled())current.cover.setImageBitmap(bitmap);});
        return recycled;
    }
    private static final class Holder{View indicator;ImageView cover;TextView placeholder,title,detail,source,quality;MusicIconView menu;JSONObject track;long binding;}
    private int dp(float value){return Math.round(value*context.getResources().getDisplayMetrics().density);}
    private TextView text(int size,int color,boolean bold){TextView view=new TextView(context);view.setTextSize(size);view.setTextColor(color);view.setIncludeFontPadding(false);if(bold)view.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return view;}
    private TextView badge(int color,int fill,boolean bold){TextView view=text(HarborTheme.META_TEXT_SP,color,bold);view.setSingleLine(true);view.setPadding(dp(8),dp(2),dp(8),dp(2));view.setBackground(round(fill,10));return view;}
    private void styleBadge(TextView view,String label,int color,int fill){view.setText(label);view.setTextColor(color);view.setBackground(round(fill,10));}
    private RippleDrawable rowBackground(boolean current){GradientDrawable content=round(current?HarborTheme.ACCENT_SOFT:HarborTheme.SURFACE,HarborTheme.RADIUS_MEDIUM_DP);content.setStroke(dp(1),current?HarborTheme.blend(HarborTheme.LINE,HarborTheme.ACCENT,.35f):HarborTheme.LINE);return new RippleDrawable(ColorStateList.valueOf(HarborTheme.withAlpha(HarborTheme.ACCENT,30)),content,null);}
    private GradientDrawable round(int color,float radius){GradientDrawable shape=new GradientDrawable();shape.setColor(color);shape.setCornerRadius(dp(radius));return shape;}
}
