package app.dualmusic;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewOutlineProvider;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Switch;
import android.widget.Toast;
import android.widget.BaseAdapter;
import android.view.ViewGroup;
import android.view.WindowManager;
import app.dualmusic.core.MusicProvider;
import app.dualmusic.core.PlaybackPolicy;
import app.dualmusic.core.LoginPollState;
import app.dualmusic.core.LibraryLoadState;
import app.dualmusic.core.ArtistLibrary;
import app.dualmusic.core.ClickBurstPolicy;
import app.dualmusic.core.FavoriteTrack;
import app.dualmusic.providers.KugouConceptClient;
import app.dualmusic.android.SongListAdapter;
import app.dualmusic.android.RecordArtworkView;
import app.dualmusic.android.ArtworkLoader;
import app.dualmusic.android.MusicIconView;
import app.dualmusic.android.AlbumBackgroundView;
import app.dualmusic.android.HarborBackdropView;
import app.dualmusic.android.HarborTheme;
import app.dualmusic.android.ClickBurstOverlay;
import app.dualmusic.android.ClickBurstHostLayout;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.concurrent.Future;
import org.json.JSONArray;
import org.json.JSONObject;

/** Native dual-account music client. All network and source resolution run off the UI thread. */
public final class MainActivity extends Activity {
    private static final int BG = HarborTheme.CANVAS, INK = HarborTheme.INK, MUTED = HarborTheme.MUTED;
    private static final int ACCENT = HarborTheme.ACCENT, ACCENT_INK = HarborTheme.ACCENT_INK, LINE = HarborTheme.LINE;
    private static final int PLAYER_TEXT=HarborTheme.PLAYER_TEXT, PLAYER_MUTED=HarborTheme.PLAYER_MUTED;
    private final Handler main = new Handler(Looper.getMainLooper());
    private AppGraph graph;
    private SharedPreferences library;
    private final List<JSONObject> results = new ArrayList<JSONObject>();
    private final List<JSONObject> displayed = new ArrayList<JSONObject>();
    private final Map<String,String> accountNames = new LinkedHashMap<String,String>();
    private final Set<String> accountBusy = new HashSet<String>();
    private final LoginPollState loginState = new LoginPollState();
    private final LibraryLoadState libraryState = new LibraryLoadState();
    private final Map<String,List<JSONObject>> cloudLikes = new LinkedHashMap<String,List<JSONObject>>();
    private final Map<String,String> cloudCursor = new LinkedHashMap<String,String>();
    private final Map<String,String> cloudErrors = new LinkedHashMap<String,String>();
    private final Map<String,Long> cloudTotal = new LinkedHashMap<String,Long>();
    private final Map<String,JSONArray> cloudChoices = new LinkedHashMap<String,JSONArray>();
    private final Set<String> cloudStarted = new HashSet<String>();
    private final Map<String,String> cloudOwners = new LinkedHashMap<String,String>();
    private final List<JSONObject> artistPlaylists = new ArrayList<JSONObject>();
    private List<JSONObject> librarySearchResults = new ArrayList<JSONObject>(), selectedArtistTracks = new ArrayList<JSONObject>();
    private String libraryQuery="",selectedArtistId="",selectedArtistName="";
    private boolean artistMode,indexLoading;
    private int artistIndexGeneration,cacheGeneration;
    private final Runnable libraryIndexJob=()->rebuildLibraryIndex();
    private String likedFilter = "", lastQueueId;
    private JSONArray favorites = new JSONArray();
    private String filter = "", query = "", quality = "highest";
    private String page = "search", status = "搜索两个平台，选你想听的版本。";
    private int searchGeneration, pendingSearches;
    private boolean resumed, destroyed, seeking;
    private LinearLayout moreRows;
    private ListView songList;
    private TextView emptyLibrary;
    private SongListAdapter songAdapter;
    private EditText searchInput,librarySearchInput;
    private TextView statusView, miniTitle, miniDetail, playerTitle, playerDetail, playerTime, playerDuration;
    private View miniProgress;
    private ClickBurstOverlay clickBurstOverlay;
    private ClickBurstPolicy clickBurstPolicy;
    private HarborBackdropView harborBackdrop;
    private final List<ClickBurstHostLayout> dialogBurstHosts = new ArrayList<ClickBurstHostLayout>();
    private final Set<View> burstBlockedByScrolling = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<View,Boolean>());
    private MusicIconView miniToggle, playerToggle;
    private ImageView miniArtwork;
    private String miniArtworkKey="";
    private AlbumBackgroundView playerBackground;
    private TextView queueHeading,queueNote;
    private AlertDialog queueDialog,queuePickerDialog;
    private String lastQueueProblem="";
    private BaseAdapter queueAdapter;
    private final List<JSONObject> queueRows=new ArrayList<JSONObject>();
    private String queueViewId="",queueViewCurrent="";
    private long queueViewRevision=-1;
    private SeekBar playerSeek;
    private ArtworkLoader artworkLoader;
    private RecordArtworkView playerDisc;
    private FrameLayout playerStage;
    private LinearLayout playerContent;
    private Button playerMode;
    private TextView playerArtist;
    private boolean lyricsShowing;
    private String artworkKey="";
    private int artworkGeneration;
    private ScrollView lyricsScroll;
    private LinearLayout lyricsRows;
    private TextView lyricSource;
    private Future<?> pendingLyrics;
    private JSONArray lyricLines = new JSONArray();
    private final List<TextView> lyricViews = new ArrayList<TextView>();
    private final Map<String,JSONObject> lyricsCache = new LinkedHashMap<String,JSONObject>();
    private String lyricsKey = "";
    private int highlightedLyric = -1, lyricsGeneration;
    private boolean timedLyrics;
    private long lyricsTouchUntil, previewPosition = -1, previewRequestId, previewStarted;
    private JSONArray lastQueue = new JSONArray();
    private AlertDialog playerDialog, loginDialog, accountsDialog;
    private MusicProvider activeLogin;
    private String loginKey;
    private long loginDeadline;
    private TextView loginStatus;
    private Bitmap loginBitmap;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!resumed || destroyed) return;
            updatePlayer();
            main.postDelayed(this, 700);
        }
    };
    private final Runnable loginPoll = new Runnable() {
        @Override public void run() { pollLogin(); }
    };

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        graph = AppGraph.get(this);
        clickBurstPolicy=new ClickBurstPolicy(dp(12));
        clickBurstOverlay=new ClickBurstOverlay(this);
        artworkLoader=new ArtworkLoader();
        library = getSharedPreferences("music_library", MODE_PRIVATE);
        quality = library.getString("quality", "highest");
        if(saved!=null){lastQueueId=saved.getString("queueId");if(lastQueueId!=null)try{lastQueue=graph.queues.get(lastQueueId);}catch(Exception expired){lastQueueId=null;}}
        try { favorites = new JSONArray(library.getString("favorites", "[]")); }
        catch (Exception invalid) { favorites = new JSONArray(); }
        render();
        loadCachedLikes();
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        out.putString("queueId",lastQueueId);
        super.onSaveInstanceState(out);
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration configuration){
        super.onConfigurationChanged(configuration);if(page.equals("search")&&searchInput!=null)query=searchInput.getText().toString();boolean reopen=playerDialog!=null&&playerDialog.isShowing(),lyrics=lyricsShowing;
        boolean queueOpen=queueDialog!=null&&queueDialog.isShowing();
        if(queueOpen)queueDialog.dismiss();if(queuePickerDialog!=null)queuePickerDialog.dismiss();
        if(reopen)playerDialog.dismiss();render();if(reopen){showPlayer();if(lyrics)switchPlayerMode();}if(queueOpen)showQueue();
    }
    @Override protected void onResume() {
        super.onResume(); resumed = true;
        main.removeCallbacks(ticker); main.post(ticker);
        if (activeLogin != null && loginKey != null) main.post(loginPoll);
    }
    @Override protected void onStop() {
        if(playerDisc!=null)playerDisc.setPlaying(false);
        if(clickBurstOverlay!=null)clickBurstOverlay.clearEffects();if(clickBurstPolicy!=null)clickBurstPolicy.onCancel();
        for(ClickBurstHostLayout host:new ArrayList<ClickBurstHostLayout>(dialogBurstHosts))host.clearEffects();
        burstBlockedByScrolling.clear();
        resumed = false; main.removeCallbacks(ticker); main.removeCallbacks(loginPoll);
        super.onStop();
    }
    @Override protected void onDestroy() {
        destroyed = true; loginState.cancel();
        if(pendingLyrics!=null)pendingLyrics.cancel(true);
        if(artworkLoader!=null)artworkLoader.close();if(playerDisc!=null)playerDisc.release();
        if(playerDialog!=null)playerDialog.dismiss();if(loginDialog!=null)loginDialog.dismiss();if(accountsDialog!=null)accountsDialog.dismiss();if(queueDialog!=null)queueDialog.dismiss();if(queuePickerDialog!=null)queuePickerDialog.dismiss();
        if(activeLogin!=null)activeLogin.cancelPendingLogin();
        if(loginBitmap!=null&&!loginBitmap.isRecycled())loginBitmap.recycle();loginBitmap=null;
        if(clickBurstOverlay!=null)clickBurstOverlay.clearEffects();
        for(ClickBurstHostLayout host:new ArrayList<ClickBurstHostLayout>(dialogBurstHosts))host.clearEffects();dialogBurstHosts.clear();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event){
        boolean handled=super.dispatchTouchEvent(event);ClickBurstOverlay overlay=clickBurstOverlay;ClickBurstPolicy policy=clickBurstPolicy;if(overlay==null||policy==null)return handled;
        boolean blocked=!resumed||seeking||!burstBlockedByScrolling.isEmpty()||event.getPointerCount()!=1||touchExplorationEnabled();long time=event.getEventTime();float x=event.getX(),y=event.getY();
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_DOWN:policy.onDown(x,y,time,blocked);break;
            case MotionEvent.ACTION_MOVE:policy.onMove(x,y,blocked);break;
            case MotionEvent.ACTION_UP:ClickBurstPolicy.Burst burst=policy.onUp(x,y,time,overlay.activeCount(),Math.max(overlay.getWidth(),getWindow().getDecorView().getWidth()),Math.max(overlay.getHeight(),getWindow().getDecorView().getHeight()),overlay.effectSizePx(),blocked);if(burst!=null)burstAboveDialogs(null,event.getRawX(),event.getRawY(),burst.characterIndex());break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_CANCEL:policy.onCancel();break;
        }
        return handled;
    }

    /** Sunset-harbor shell with the existing music actions kept intact. */
    private void render() {
        FrameLayout shell=new FrameLayout(this);shell.setBackgroundColor(BG);
        harborBackdrop=new HarborBackdropView(this);harborBackdrop.setVariant(displayed.isEmpty()?HarborBackdropView.VARIANT_EMPTY:HarborBackdropView.VARIANT_HOME);shell.addView(harborBackdrop,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout root=column();root.setBackgroundColor(Color.TRANSPARENT);shell.addView(root,new FrameLayout.LayoutParams(-1,-1));
        root.setOnApplyWindowInsetsListener((v,insets)->{
            if(Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars());v.setPadding(0,bars.top,0,bars.bottom);}
            else v.setPadding(0,insets.getSystemWindowInsetTop(),0,insets.getSystemWindowInsetBottom());return insets;
        });
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        getWindow().setStatusBarColor(Color.TRANSPARENT);getWindow().setNavigationBarColor(BG);
        LinearLayout body=column();body.setPadding(dp(HarborTheme.SCREEN_GUTTER_DP),dp(8),dp(HarborTheme.SCREEN_GUTTER_DP),0);

        LinearLayout hero=row();hero.setPadding(dp(12),dp(10),dp(8),dp(10));hero.setBackground(surface(HarborTheme.withAlpha(HarborTheme.SURFACE,238),22,HarborTheme.LINE));hero.setElevation(dp(3));
        ImageView avatar=new ImageView(this);avatar.setImageResource(R.drawable.john_harbor_icon);avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);avatar.setOutlineProvider(roundedOutline(15));avatar.setClipToOutline(true);hero.addView(avatar,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout brand=column();brand.setPadding(dp(12),0,dp(6),0);TextView brandTitle=text("John’s Music Harbor",18,INK,true);brandTitle.setSingleLine(true);brandTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);brand.addView(brandTitle);
        TextView subtitle=text(page.equals("likes")?"两份喜欢，停靠在同一个港湾":page.equals("favorites")?"留住常听的歌":"夕照、唱片和你的音乐",12,MUTED,false);subtitle.setPadding(0,dp(4),0,0);brand.addView(subtitle);hero.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        MusicIconView account=icon("menu",HarborTheme.HARBOR,"账号与登录",v->showAccounts());account.setBackground(round(HarborTheme.ACCENT_SOFT,22));hero.addView(account,new LinearLayout.LayoutParams(dp(48),dp(48)));body.addView(hero);body.addView(space(14));

        LinearLayout section=row();section.addView(text(page.equals("likes")?(!selectedArtistId.isEmpty()?selectedArtistName:"我喜欢"):page.equals("favorites")?"本机收藏":"发现音乐",HarborTheme.SECTION_TEXT_SP,INK,true),new LinearLayout.LayoutParams(0,-2,1));
        TextView qualityView=text(quality.equals("highest")?"最高可用  ›":PlaybackPolicy.qualityLabel(quality)+"  ›",12,ACCENT_INK,true);qualityView.setPadding(dp(12),dp(9),dp(12),dp(9));qualityView.setBackground(surface(HarborTheme.ACCENT_SOFT,18,HarborTheme.withAlpha(ACCENT,36)));qualityView.setOnClickListener(v->showQuality());section.addView(qualityView);body.addView(section);body.addView(space(10));
        if(page.equals("search")){
            LinearLayout search=row();search.setBackground(surface(HarborTheme.withAlpha(HarborTheme.SURFACE,246),24,HarborTheme.LINE));search.setPadding(dp(12),0,dp(4),0);search.setElevation(dp(2));
            MusicIconView searchIcon=icon("search",MUTED,"搜索歌曲",v->startSearch());searchIcon.setClickable(false);search.addView(searchIcon,new LinearLayout.LayoutParams(dp(32),dp(48)));
            searchInput=new EditText(this);searchInput.setText(query);searchInput.setSingleLine(true);searchInput.setTextColor(INK);searchInput.setHintTextColor(MUTED);searchInput.setTextSize(15);searchInput.setPadding(dp(6),0,dp(6),0);searchInput.setBackgroundColor(Color.TRANSPARENT);searchInput.setHint("搜索歌曲、歌手");searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            searchInput.setOnEditorActionListener((v,action,event)->{if(action==EditorInfo.IME_ACTION_SEARCH){startSearch();return true;}return false;});search.addView(searchInput,new LinearLayout.LayoutParams(0,dp(50),1));search.addView(button("搜索",Color.WHITE,ACCENT,v->startSearch()));body.addView(search);body.addView(space(10));
            LinearLayout filters=row();filters.addView(filterChip("全部", ""));for(MusicProvider provider:graph.providers.values()){filters.addView(spaceHorizontal(8));filters.addView(filterChip(provider.id().equals("netease")?"网易云":"酷狗概念版",provider.id()));}body.addView(filters);body.addView(space(12));
            if(results.isEmpty()&&query.isEmpty()){
                LinearLayout welcome=column();welcome.setPadding(dp(18),dp(16),dp(18),dp(16));GradientDrawable welcomeShape=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{HarborTheme.ACCENT_SOFT,HarborTheme.SURFACE_TINT,HarborTheme.SUNSET_SOFT});welcomeShape.setCornerRadius(dp(22));welcomeShape.setStroke(dp(1),HarborTheme.withAlpha(ACCENT,34));welcome.setBackground(welcomeShape);welcome.setElevation(dp(2));
                welcome.addView(text("欢迎回到音乐港湾",19,0xff65323b,true));TextView note=text("搜索两个平台，或从喜欢里继续上次的歌。",12,0xff7f5a60,false);note.setPadding(0,dp(7),0,0);welcome.addView(note);body.addView(welcome);body.addView(space(10));
            }
        }
        if(page.equals("likes")){
            LinearLayout filters=row();filters.addView(cloudFilterChip("全部", ""));filters.addView(spaceHorizontal(6));filters.addView(cloudFilterChip("网易云", "netease"));filters.addView(spaceHorizontal(6));filters.addView(cloudFilterChip("概念版", "kugou-concept"));filters.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));filters.addView(button("检测更新",ACCENT_INK,HarborTheme.ACCENT_SOFT,v->refreshLikes()));body.addView(filters);body.addView(space(10));
            librarySearchInput=new EditText(this);librarySearchInput.setText(libraryQuery);librarySearchInput.setSingleLine(true);librarySearchInput.setTextSize(15);librarySearchInput.setTextColor(INK);librarySearchInput.setHintTextColor(MUTED);librarySearchInput.setHint(artistMode&&selectedArtistId.isEmpty()?"搜索歌手歌单":"在喜欢中搜索歌名或歌手");librarySearchInput.setPadding(dp(16),0,dp(16),0);librarySearchInput.setBackground(surface(HarborTheme.withAlpha(HarborTheme.SURFACE,246),24,HarborTheme.LINE));body.addView(librarySearchInput,new LinearLayout.LayoutParams(-1,dp(48)));body.addView(space(10));
            librarySearchInput.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){libraryQuery=s.toString();requestLibraryIndex(250);}public void afterTextChanged(Editable text){}});
            LinearLayout modes=row();modes.addView(button(selectedArtistId.isEmpty()?(artistMode?"查看歌曲":"歌手歌单"):"‹ 全部歌手",INK,HarborTheme.SURFACE,v->{if(!selectedArtistId.isEmpty()){selectedArtistId="";selectedArtistName="";libraryQuery="";}else artistMode=!artistMode;render();requestLibraryIndex(0);}));TextView count=text("9 首起归类",12,MUTED,false);count.setGravity(Gravity.CENTER);modes.addView(count,new LinearLayout.LayoutParams(0,-2,1));if(!artistMode||!selectedArtistId.isEmpty())modes.addView(button("播放全部",Color.WHITE,ACCENT,v->{if(!displayed.isEmpty())playQueue(0);else toast("当前列表没有歌曲");}));body.addView(modes);body.addView(space(8));
        }
        statusView=text(page.equals("favorites")?"歌曲菜单可加入播放队列，安排接下来听什么。":status,12,MUTED,false);statusView.setPadding(dp(2),0,dp(2),dp(8));body.addView(statusView);root.addView(body);

        FrameLayout listFrame=new FrameLayout(this);songList=new ListView(this);guardClickBurstsDuringScroll(songList);songList.setDivider(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));songList.setDividerHeight(dp(6));songList.setSelector(android.R.color.transparent);songList.setClipToPadding(false);songList.setPadding(dp(12),0,dp(12),dp(8));
        moreRows=column();moreRows.setPadding(dp(8),dp(4),dp(8),dp(6));songList.addFooterView(moreRows,null,false);
        songAdapter=new SongListAdapter(this,displayed,new SongListAdapter.Actions(){public void play(JSONObject track){for(int i=0;i<displayed.size();i++)if(displayed.get(i)==track){if(track.optBoolean("artistPlaylist"))openArtistPlaylist(track);else playQueue(i);return;}toast("列表已更新，请重新选择");}public void menu(JSONObject track){showSongMenu(track);}public void favorite(JSONObject track){toggleFavorite(track);drawRows();}public boolean isFavorite(JSONObject track){return MainActivity.this.isFavorite(track);}},artworkLoader);
        songList.setAdapter(songAdapter);listFrame.addView(songList,new FrameLayout.LayoutParams(-1,-1));emptyLibrary=text("",14,MUTED,false);emptyLibrary.setGravity(Gravity.CENTER);emptyLibrary.setLineSpacing(dp(8),1);emptyLibrary.setPadding(dp(32),dp(18),dp(32),dp(18));emptyLibrary.setBackground(surface(HarborTheme.withAlpha(HarborTheme.SURFACE,214),24,HarborTheme.withAlpha(HarborTheme.LINE,180)));FrameLayout.LayoutParams emptyParams=new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER);emptyParams.setMargins(dp(28),0,dp(28),0);listFrame.addView(emptyLibrary,emptyParams);songList.setEmptyView(emptyLibrary);root.addView(listFrame,new LinearLayout.LayoutParams(-1,0,1));
        drawRows();root.addView(miniPlayer());

        FrameLayout navDock=new FrameLayout(this);navDock.setPadding(dp(12),dp(2),dp(12),dp(8));LinearLayout navigation=row();navigation.setBackground(surface(HarborTheme.withAlpha(HarborTheme.SURFACE,248),26,HarborTheme.LINE));navigation.setPadding(dp(8),dp(3),dp(8),dp(3));navigation.setElevation(dp(5));navigation.addView(bottomTab("发现","search","home"),new LinearLayout.LayoutParams(0,dp(HarborTheme.BOTTOM_NAV_HEIGHT_DP),1));navigation.addView(bottomTab("我喜欢","likes","heart"),new LinearLayout.LayoutParams(0,dp(HarborTheme.BOTTOM_NAV_HEIGHT_DP),1));navigation.addView(bottomTab("本机收藏","favorites","library"),new LinearLayout.LayoutParams(0,dp(HarborTheme.BOTTOM_NAV_HEIGHT_DP),1));navDock.addView(navigation,new FrameLayout.LayoutParams(-1,-2));root.addView(navDock);
        setContentView(shell);attachActivityBurstOverlay();root.requestApplyInsets();updatePlayer();
    }
    private View bottomTab(String title,String target,String symbol){
        boolean selected=page.equals(target);LinearLayout tab=column();tab.setGravity(Gravity.CENTER);tab.setPadding(dp(5),dp(3),dp(5),dp(3));if(selected)tab.setBackground(round(HarborTheme.ACCENT_SOFT,22));MusicIconView graphic=icon(symbol,selected?ACCENT_INK:MUTED,title,null);graphic.setClickable(false);graphic.setFocusable(false);graphic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);tab.addView(graphic,new LinearLayout.LayoutParams(dp(26),dp(28)));TextView label=text(title,11,selected?ACCENT_INK:MUTED,selected);label.setPadding(0,dp(2),0,0);tab.addView(label);tab.setContentDescription(title);tab.setOnClickListener(v->{if(searchInput!=null&&page.equals("search"))query=searchInput.getText().toString();page=target;render();if(page.equals("likes"))requestLibraryIndex(0);});return tab;
    }
    private View filterChip(String title,String value) {
        TextView view=text(title,12,filter.equals(value)?Color.WHITE:MUTED,filter.equals(value));
        view.setPadding(dp(13),dp(9),dp(13),dp(9));view.setBackground(surface(filter.equals(value)?ACCENT:HarborTheme.withAlpha(HarborTheme.SURFACE,238),16,filter.equals(value)?ACCENT:HarborTheme.LINE));
        view.setOnClickListener(v->{query=searchInput.getText().toString();filter=value;render();});return view;
    }
    private View cloudFilterChip(String title,String value){
        TextView view=text(title,12,likedFilter.equals(value)?Color.WHITE:MUTED,likedFilter.equals(value));view.setPadding(dp(11),dp(9),dp(11),dp(9));view.setBackground(surface(likedFilter.equals(value)?ACCENT:HarborTheme.withAlpha(HarborTheme.SURFACE,238),16,likedFilter.equals(value)?ACCENT:HarborTheme.LINE));
        view.setOnClickListener(v->{likedFilter=value;render();requestLibraryIndex(0);});return view;
    }
    private void refreshLikes(){++artistIndexGeneration;artistPlaylists.clear();indexLoading=true;for(MusicProvider provider:graph.providers.values())loadLikes(provider,"",true);}
    private void invalidateLikes(String source){libraryState.invalidate(source);cloudLikes.remove(source);cloudCursor.remove(source);cloudErrors.remove(source);cloudTotal.remove(source);cloudChoices.remove(source);cloudStarted.remove(source);cloudOwners.remove(source);graph.likedCache.clear(source);++cacheGeneration;++artistIndexGeneration;artistPlaylists.clear();librarySearchResults.clear();selectedArtistTracks.clear();selectedArtistId="";selectedArtistName="";if(page.equals("likes")){drawRows();requestLibraryIndex(0);}}
    private void loadCachedLikes(){final int generation=cacheGeneration;for(final MusicProvider provider:graph.providers.values())graph.io.execute(()->{final String owner=graph.likedCache.accountKey(provider.id());JSONObject cached=graph.likedCache.load(provider.id());if(cached==null||owner.isEmpty()||!owner.equals(graph.likedCache.accountKey(provider.id())))return;main.post(()->{if(destroyed||generation!=cacheGeneration||cloudStarted.contains(provider.id())||!owner.equals(graph.likedCache.accountKey(provider.id())))return;cloudLikes.put(provider.id(),trackList(cached.optJSONArray("tracks")));cloudTotal.put(provider.id(),cached.optLong("total"));cloudCursor.put(provider.id(),"");cloudOwners.put(provider.id(),owner);cloudStarted.add(provider.id());if(page.equals("likes"))drawRows();requestLibraryIndex(0);});});}
    private void loadLikes(final MusicProvider provider,final String cursor,final boolean refresh){
        if(accountBusy.contains(provider.id()))return;final long request=libraryState.begin(provider.id(),refresh);if(request<0)return;cloudStarted.add(provider.id());
        final String requestOwner=graph.likedCache.accountKey(provider.id());if(refresh){cloudOwners.put(provider.id(),requestOwner);cloudCursor.put(provider.id(),"");}cloudErrors.remove(provider.id());if(page.equals("likes"))drawRows();
        graph.io.execute(()->{
            JSONObject response=null,cached=null;String failure=null;
            try{response=provider.likedSongsPage(cursor,100);}catch(Exception e){
                failure=safe(e);
                if(!requestOwner.isEmpty()&&requestOwner.equals(graph.likedCache.accountKey(provider.id())))cached=graph.likedCache.load(provider.id());
            }
            final JSONObject result=response,fallback=cached;final String problem=failure;main.post(()->{
                if(destroyed||!libraryState.finish(provider.id(),request))return;
                if(problem!=null){
                    boolean restored=fallback!=null&&requestOwner.equals(cloudOwners.get(provider.id()))&&requestOwner.equals(graph.likedCache.accountKey(provider.id()));
                    if(restored){cloudLikes.put(provider.id(),trackList(fallback.optJSONArray("tracks")));cloudTotal.put(provider.id(),fallback.optLong("total"));cloudCursor.put(provider.id(),"");cloudChoices.remove(provider.id());}
                    cloudErrors.put(provider.id(),problem+(restored?" · 已显示上次完整列表":""));if(page.equals("likes"))drawRows();requestLibraryIndex(0);return;
                }
                JSONArray choices=result.optJSONArray("choices");
                if(choices!=null&&choices.length()>0){cloudChoices.put(provider.id(),choices);cloudErrors.put(provider.id(),"请选择喜欢歌单");if(page.equals("likes")){drawRows();chooseLikedList(provider,choices);}return;}
                cloudChoices.remove(provider.id());List<JSONObject> list=refresh?new ArrayList<JSONObject>():cloudLikes.get(provider.id());if(list==null)list=new ArrayList<JSONObject>();
                JSONArray tracks=result.optJSONArray("tracks");
                if(tracks!=null)for(int i=0;i<tracks.length();i++){JSONObject item=tracks.optJSONObject(i);if(item!=null&&provider.id().equals(item.optString("provider")))list.add(item);}
                cloudLikes.put(provider.id(),list);cloudTotal.put(provider.id(),result.optLong("total",list.size()));String next=result.optString("nextCursor");
                boolean more=result.optBoolean("hasMore")&&!next.isEmpty();cloudCursor.put(provider.id(),more?next:"");if(page.equals("likes"))drawRows();
                if(more){main.postDelayed(()->{if(!destroyed&&next.equals(cloudCursor.get(provider.id()))&&!cloudErrors.containsKey(provider.id())&&!libraryState.isBusy(provider.id()))loadLikes(provider,next,false);},120);}
                else{final JSONArray snapshot=new JSONArray();for(JSONObject item:list)snapshot.put(item);final long total=result.optLong("total",list.size());final String owner=cloudOwners.get(provider.id());graph.io.execute(()->graph.likedCache.save(provider.id(),owner,snapshot,total));}
                requestLibraryIndex(100);
            });
        });
    }
    private void chooseLikedList(MusicProvider provider,JSONArray choices){
        String[] labels=new String[choices.length()];for(int i=0;i<labels.length;i++){JSONObject c=choices.optJSONObject(i);labels[i]=c==null?"歌单":c.optString("name","歌单")+" · "+c.optLong("total",0)+" 首";}
        showBurstDialog(new AlertDialog.Builder(this).setTitle(provider.label()+" · 选择喜欢歌单").setItems(labels,(d,index)->{JSONObject selected=choices.optJSONObject(index);if(selected!=null)loadLikes(provider,selected.optString("cursor"),true);}).setNegativeButton("稍后",null));
    }
    private List<JSONObject> trackList(JSONArray array){List<JSONObject> list=new ArrayList<JSONObject>();if(array!=null)for(int i=0;i<array.length();i++){JSONObject t=array.optJSONObject(i);if(t!=null)list.add(t);}return list;}
    private boolean libraryLoading(){for(MusicProvider provider:graph.providers.values()){String next=cloudCursor.get(provider.id());if(libraryState.isBusy(provider.id())||(next!=null&&!next.isEmpty()&&!cloudErrors.containsKey(provider.id())))return true;}return false;}
    private List<JSONObject> librarySnapshot(){List<JSONObject> list=new ArrayList<JSONObject>();for(MusicProvider provider:graph.providers.values())if(likedFilter.isEmpty()||likedFilter.equals(provider.id())){List<JSONObject> source=cloudLikes.get(provider.id());if(source!=null)list.addAll(source);}for(int i=0;i<favorites.length();i++){JSONObject t=favorites.optJSONObject(i);if(t!=null&&(likedFilter.isEmpty()||likedFilter.equals(t.optString("provider"))))list.add(t);}return list;}
    private void requestLibraryIndex(long delay){++artistIndexGeneration;main.removeCallbacks(libraryIndexJob);indexLoading=true;main.postDelayed(libraryIndexJob,delay);}
    private void rebuildLibraryIndex(){
        if(destroyed)return;final int generation=artistIndexGeneration;final List<JSONObject> snapshot=librarySnapshot();final String queryText=libraryQuery,artistId=selectedArtistId;final boolean complete=!libraryLoading();
        graph.io.execute(()->{List<JSONObject> matches=new ArrayList<JSONObject>(),groups=new ArrayList<JSONObject>(),selected=new ArrayList<JSONObject>();String error=null;
            try{if(complete)groups=ArtistLibrary.playlists(snapshot,1);if(!artistId.isEmpty()){for(JSONObject group:groups)if(artistId.equals(group.optString("id"))){selected=trackList(group.optJSONArray("tracks"));break;}}matches=ArtistLibrary.search(artistId.isEmpty()?snapshot:selected,queryText);for(JSONObject group:groups)group.put("artistPlaylist",true);}
            catch(Exception failure){error=safe(failure);}final List<JSONObject> found=matches,allGroups=groups,artistTracks=selected;final String problem=error;
            main.post(()->{if(destroyed||generation!=artistIndexGeneration)return;librarySearchResults=found;artistPlaylists.clear();for(JSONObject group:allGroups)if(group.optInt("count")>=9)artistPlaylists.add(group);if(!artistId.isEmpty()&&complete)selectedArtistTracks=artistTracks;indexLoading=false;if(problem!=null)toast(problem);if(page.equals("likes"))drawRows();});
        });
    }
    private void openArtistPlaylist(JSONObject group){selectedArtistId=group.optString("id");selectedArtistName=group.optString("artist");selectedArtistTracks=trackList(group.optJSONArray("tracks"));libraryQuery="";artistMode=true;render();requestLibraryIndex(0);}
    private void startSearch() {
        String value=searchInput==null?query:searchInput.getText().toString().trim();
        if(value.isEmpty()){toast("先输入歌名或歌手");return;}
        query=value;results.clear();status="正在搜索两个平台…";final int generation=++searchGeneration;pendingSearches=graph.providers.size();render();
        for(final MusicProvider provider:graph.providers.values()) graph.io.execute(()->{
            JSONArray found=null;String failure=null;
            try{found=provider.search(value);}catch(Exception e){failure=safe(e);}
            final JSONArray captured=found;final String problem=failure;
            main.post(()->{
                if(destroyed||generation!=searchGeneration)return;
                if(captured!=null)for(int i=0;i<captured.length();i++){JSONObject track=captured.optJSONObject(i);if(track!=null)results.add(track);}
                pendingSearches--;
                if(problem!=null) toast(provider.label()+"："+problem);
                status=pendingSearches>0?"正在等待另一平台…":"找到 "+results.size()+" 个版本 · 歌曲菜单可安排待播";
                if(statusView!=null&&page.equals("search"))statusView.setText(status);drawRows();
            });
        });
    }
    private void drawRows() {
        if(songList==null)return;int visible=songList.getFirstVisiblePosition();JSONObject anchor=visible>=0&&visible<displayed.size()?displayed.get(visible):null;View first=songList.getChildAt(0);int top=first==null?0:first.getTop();displayed.clear();moreRows.removeAllViews();
        if(page.equals("favorites")){for(int i=0;i<favorites.length();i++){JSONObject t=favorites.optJSONObject(i);if(t!=null)displayed.add(t);}}
        else if(page.equals("likes")){
            StringBuilder summary=new StringBuilder();for(final MusicProvider provider:graph.providers.values()){
                if(!likedFilter.isEmpty()&&!likedFilter.equals(provider.id()))continue;List<JSONObject> songs=cloudLikes.get(provider.id());if(songs!=null)displayed.addAll(songs);
                if(summary.length()>0)summary.append('\n');summary.append(provider.id().equals("netease")?"网易云":"酷狗概念版").append("：");
                summary.append(songs==null?0:songs.size()).append(" / ").append(cloudTotal.containsKey(provider.id())?cloudTotal.get(provider.id()):"—").append(" 首");
                String error=cloudErrors.get(provider.id());if(error!=null)summary.append(" · ").append(error).append(" · 可手动重试");else if(libraryState.isBusy(provider.id()))summary.append(" · 加载中…");
                final String next=cloudCursor.get(provider.id());final JSONArray choices=cloudChoices.get(provider.id());
                if(choices!=null){moreRows.addView(button("选择"+provider.label()+"歌单",ACCENT_INK,0xffffeeee,v->chooseLikedList(provider,choices)));moreRows.addView(space(8));}
                else if(error!=null){Button retry=button("重试"+provider.label(),ACCENT_INK,0xffffeeee,v->loadLikes(provider,next==null?"":next,next==null||next.isEmpty()));retry.setEnabled(!libraryState.isBusy(provider.id()));moreRows.addView(retry);moreRows.addView(space(8));}
                else if(next!=null&&!next.isEmpty()){Button more=button(libraryState.isBusy(provider.id())?"正在加载…":"继续加载"+provider.label(),ACCENT_INK,0xffffeeee,v->loadLikes(provider,next,false));more.setEnabled(!libraryState.isBusy(provider.id()));moreRows.addView(more);moreRows.addView(space(8));}
            }
            if(artistMode&&selectedArtistId.isEmpty()){displayed.clear();displayed.addAll(libraryQuery.trim().isEmpty()?artistPlaylists:ArtistLibrary.search(artistPlaylists,libraryQuery));summary.insert(0,displayed.size()+" 个歌手歌单 · 去重后 9 首起\n");}
            else if(!selectedArtistId.isEmpty()){displayed.clear();displayed.addAll(libraryQuery.trim().isEmpty()?selectedArtistTracks:librarySearchResults);summary.insert(0,selectedArtistName+" · "+displayed.size()+" 首 · 去重顺序播放\n");}
            else if(!libraryQuery.trim().isEmpty()){displayed.clear();displayed.addAll(librarySearchResults);summary.insert(0,(indexLoading?"正在搜索喜欢…":displayed.size()+" 个去重结果")+"\n");}
            if(libraryLoading()&&(artistMode||!libraryQuery.trim().isEmpty()))summary.append("\n正在同步完整喜欢，结果会继续补齐");statusView.setText(summary.toString());
        }
        else for(JSONObject track:results)if(filter.isEmpty()||filter.equals(track.optString("provider")))displayed.add(track);
        if(harborBackdrop!=null)harborBackdrop.setVariant(displayed.isEmpty()?HarborBackdropView.VARIANT_EMPTY:HarborBackdropView.VARIANT_HOME);
        emptyLibrary.setText(page.equals("favorites")?"把常听的歌留在本机\n歌曲菜单可收藏或加入队列":page.equals("likes")?(libraryLoading()?"正在同步你的完整喜欢…":indexLoading?"正在整理歌手与歌曲…":artistMode&&selectedArtistId.isEmpty()?"去重后超过 8 首的歌手会出现在这里\n点击检测更新，整理全部喜欢":!libraryQuery.isEmpty()?"没有匹配的喜欢歌曲":"点击‘检测更新’，导入两个账号的喜欢\n上次完整列表会保留在本机") :"一个入口，两份喜欢\n搜索歌名或歌手开始听歌");songAdapter.notifyDataSetChanged();if(anchor!=null){int index=displayed.indexOf(anchor);if(index>=0)songList.setSelectionFromTop(index,top);}
    }
    private void playQueue(int index) {
        if(index<0||index>=displayed.size())return;
        if(displayed.get(index).optBoolean("artistPlaylist")){openArtistPlaylist(displayed.get(index));return;}
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},11);
        JSONArray queue=new JSONArray();for(JSONObject track:displayed)queue.put(track);
        lastQueue=queue;try{lastQueueId=graph.queues.put(queue);}catch(Exception e){toast(safe(e));return;}
        Intent intent=new Intent(this,PlaybackService.class).setAction(PlaybackService.ACTION_PLAY)
            .putExtra("queueId",lastQueueId).putExtra("index",index).putExtra("quality",quality);
        try{startForegroundService(intent);showPlayer();}catch(Exception e){toast(safe(e));}
    }
    private View miniPlayer() {
        FrameLayout dock=new FrameLayout(this);dock.setPadding(dp(12),dp(3),dp(12),dp(3));FrameLayout card=new FrameLayout(this);card.setBackground(surface(HarborTheme.withAlpha(HarborTheme.SURFACE,250),24,HarborTheme.LINE));card.setElevation(dp(6));
        LinearLayout mini=row();mini.setGravity(Gravity.CENTER_VERTICAL);mini.setPadding(dp(10),dp(7),dp(7),dp(7));mini.setMinimumHeight(dp(HarborTheme.MINI_PLAYER_HEIGHT_DP));
        miniArtwork=new ImageView(this);miniArtwork.setScaleType(ImageView.ScaleType.CENTER_CROP);miniArtwork.setOutlineProvider(roundedOutline(13));miniArtwork.setClipToOutline(true);miniArtwork.setBackground(round(HarborTheme.SURFACE_TINT,13));mini.addView(miniArtwork,new LinearLayout.LayoutParams(dp(48),dp(48)));miniArtworkKey="";
        LinearLayout info=column();info.setPadding(dp(11),0,dp(5),0);miniTitle=text("选一首，开始听",14,INK,true);miniTitle.setSingleLine(true);miniTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);miniDetail=text("你的音乐，都在这里",12,MUTED,false);miniDetail.setSingleLine(true);miniDetail.setEllipsize(android.text.TextUtils.TruncateAt.END);miniDetail.setPadding(0,dp(3),0,0);info.addView(miniTitle);info.addView(miniDetail);mini.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        miniToggle=icon("play",Color.WHITE,"播放或暂停",v->control(PlaybackService.ACTION_TOGGLE));miniToggle.setBackground(round(ACCENT,24));mini.addView(miniToggle,new LinearLayout.LayoutParams(dp(48),dp(48)));MusicIconView queue=icon("queue",HarborTheme.HARBOR,"当前播放队列",v->showQueue());mini.addView(queue,new LinearLayout.LayoutParams(dp(48),dp(48)));mini.setOnClickListener(v->showPlayer());card.addView(mini,new FrameLayout.LayoutParams(-1,-2));
        miniProgress=new View(this);miniProgress.setBackgroundColor(ACCENT);miniProgress.setPivotX(0);miniProgress.setScaleX(0f);FrameLayout.LayoutParams progressParams=new FrameLayout.LayoutParams(-1,dp(2),Gravity.TOP);progressParams.setMargins(dp(24),0,dp(24),0);card.addView(miniProgress,progressParams);dock.addView(card,new FrameLayout.LayoutParams(-1,-2));return dock;
    }
    /** Fullscreen record/lyrics layout adapted from PonyMusic, with original controls/art. */
    private void showPlayer() {
        if(playerDialog!=null&&playerDialog.isShowing())return;
        final boolean landscape=getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        final boolean compact=landscape||getResources().getConfiguration().screenHeightDp<580;
        seeking=false;previewPosition=-1;lyricsKey="";artworkKey="";lyricsShowing=false;
        FrameLayout surface=new FrameLayout(this);playerBackground=new AlbumBackgroundView(this);surface.addView(playerBackground,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout content=column();playerContent=content;content.setPadding(dp(20),dp(8),dp(20),dp(12));surface.addView(content,new FrameLayout.LayoutParams(-1,-1));
        content.setOnApplyWindowInsetsListener((v,insets)->{if(Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars());v.setPadding(dp(20),bars.top+dp(landscape?0:6),dp(20),bars.bottom+dp(landscape?0:10));}else v.setPadding(dp(20),insets.getSystemWindowInsetTop()+dp(landscape?0:6),dp(20),insets.getSystemWindowInsetBottom()+dp(landscape?0:10));return insets;});
        LinearLayout header=row();MusicIconView collapse=icon("down",PLAYER_TEXT,"收起播放器",v->playerDialog.dismiss());collapse.setBackground(round(0x20ffffff,22));header.addView(collapse,new LinearLayout.LayoutParams(dp(46),dp(compact?40:46)));TextView heading=text("正在播放",12,PLAYER_MUTED,true);heading.setGravity(Gravity.CENTER);header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));MusicIconView stop=icon("stop",PLAYER_TEXT,"停止播放",v->control(PlaybackService.ACTION_STOP));stop.setBackground(round(0x20ffffff,22));header.addView(stop,new LinearLayout.LayoutParams(dp(46),dp(compact?40:46)));content.addView(header);

        LinearLayout stageAndInfo=landscape?row():column();playerStage=new FrameLayout(this);playerStage.setBackground(surface(0x12ffffff,32,0x1fffffff));playerStage.setPadding(dp(4),dp(4),dp(4),dp(4));playerDisc=new RecordArtworkView(this);playerDisc.setOnClickListener(v->switchPlayerMode());playerStage.addView(playerDisc,new FrameLayout.LayoutParams(-1,-1));
        lyricsScroll=new ScrollView(this);lyricsScroll.setFillViewport(true);lyricsScroll.setVerticalScrollBarEnabled(false);lyricsScroll.setVerticalFadingEdgeEnabled(true);lyricsScroll.setFadingEdgeLength(dp(72));lyricsRows=column();lyricsRows.setGravity(Gravity.CENTER);lyricsRows.setPadding(dp(8),dp(56),dp(8),dp(56));lyricsScroll.addView(lyricsRows);final ScrollView guardedLyrics=lyricsScroll;lyricsScroll.setOnTouchListener((v,event)->{lyricsTouchUntil=SystemClock.uptimeMillis()+5000;int action=event.getActionMasked();if(action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_MOVE)burstBlockedByScrolling.add(guardedLyrics);else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)burstBlockedByScrolling.remove(guardedLyrics);return false;});lyricsScroll.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){@Override public void onViewAttachedToWindow(View view){}@Override public void onViewDetachedFromWindow(View view){burstBlockedByScrolling.remove(guardedLyrics);}});playerStage.addView(lyricsScroll,new FrameLayout.LayoutParams(-1,-1));lyricsScroll.setVisibility(View.GONE);

        LinearLayout info=column();if(landscape)info.setPadding(dp(22),0,0,0);playerMode=button("唱片  ·  歌词",PLAYER_MUTED,0x20ffffff,v->switchPlayerMode());playerMode.setContentDescription("切换唱片与歌词");info.addView(playerMode,new LinearLayout.LayoutParams(-1,dp(compact?40:44)));
        lyricSource=text("",12,PLAYER_MUTED,false);lyricSource.setGravity(Gravity.CENTER);lyricSource.setVisibility(View.GONE);info.addView(lyricSource,new LinearLayout.LayoutParams(-1,dp(22)));
        playerTitle=text("选择你想听的歌曲",compact?19:24,PLAYER_TEXT,true);playerTitle.setSingleLine(true);playerTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);playerTitle.setGravity(landscape?Gravity.START:Gravity.CENTER_HORIZONTAL);info.addView(playerTitle);
        playerArtist=text("",13,PLAYER_MUTED,false);playerArtist.setSingleLine(true);playerArtist.setEllipsize(android.text.TextUtils.TruncateAt.END);playerArtist.setGravity(landscape?Gravity.START:Gravity.CENTER_HORIZONTAL);playerArtist.setPadding(0,dp(5),0,0);info.addView(playerArtist);
        playerDetail=text("",12,PLAYER_MUTED,false);playerDetail.setMaxLines(compact?2:3);playerDetail.setEllipsize(android.text.TextUtils.TruncateAt.END);playerDetail.setGravity(landscape?Gravity.START:Gravity.CENTER_HORIZONTAL);playerDetail.setPadding(dp(12),dp(7),dp(12),dp(7));playerDetail.setBackground(surface(0x18ffffff,16,0x20ffffff));playerDetail.setOnClickListener(v->showQuality());LinearLayout.LayoutParams detailParams=new LinearLayout.LayoutParams(-1,-2);detailParams.setMargins(0,dp(8),0,0);info.addView(playerDetail,detailParams);
        playerSeek=new SeekBar(this);playerSeek.setMax(1000);playerSeek.setContentDescription("播放进度，拖动以快进或后退");playerSeek.setSplitTrack(false);playerSeek.setProgressTintList(android.content.res.ColorStateList.valueOf(HarborTheme.SUNSET_SOFT));playerSeek.setThumbTintList(android.content.res.ColorStateList.valueOf(PLAYER_TEXT));playerSeek.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x36ffffff));playerSeek.setPadding(dp(5),0,dp(5),0);
        playerSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            @Override public void onProgressChanged(SeekBar bar,int progress,boolean user){if(user){long duration=PlaybackService.snapshot().optLong("durationMs");previewPosition=duration*progress/1000L;playerTime.setText(time(previewPosition));playerDuration.setText(time(duration));highlightLyrics(previewPosition);}}
            @Override public void onStartTrackingTouch(SeekBar bar){seeking=true;}
            @Override public void onStopTrackingTouch(SeekBar bar){long duration=PlaybackService.snapshot().optLong("durationMs");seeking=false;if(duration<=0){previewPosition=-1;return;}previewPosition=duration*bar.getProgress()/1000L;previewStarted=SystemClock.uptimeMillis();previewRequestId=previewStarted;try{startService(new Intent(MainActivity.this,PlaybackService.class).setAction(PlaybackService.ACTION_SEEK).putExtra("positionMs",previewPosition).putExtra("requestId",previewRequestId));}catch(Exception e){previewPosition=-1;toast(safe(e));}}
        });info.addView(playerSeek,new LinearLayout.LayoutParams(-1,dp(48)));LinearLayout times=row();playerTime=text("0:00",12,PLAYER_MUTED,false);playerDuration=text("0:00",12,PLAYER_MUTED,false);times.addView(playerTime,new LinearLayout.LayoutParams(0,-2,1));playerDuration.setGravity(Gravity.END);times.addView(playerDuration,new LinearLayout.LayoutParams(0,-2,1));info.addView(times);info.addView(space(compact?0:8));
        LinearLayout controls=row();controls.setGravity(Gravity.CENTER);
        controls.addView(icon("heart",PLAYER_TEXT,"收藏当前歌曲",v->{try{toggleFavorite(FavoriteTrack.fromSnapshot(PlaybackService.snapshot(),graph.queues));drawRows();}catch(Exception problem){toast(safe(problem));}}),new LinearLayout.LayoutParams(0,dp(52),1));
        controls.addView(icon("prev",PLAYER_TEXT,"上一首",v->control(PlaybackService.ACTION_PREV)),new LinearLayout.LayoutParams(0,dp(52),1));
        playerToggle=icon("play",PLAYER_TEXT,"播放或暂停",v->control(PlaybackService.ACTION_TOGGLE));playerToggle.setCircle(true);playerToggle.setBackground(round(0x22ffffff,32));controls.addView(playerToggle,new LinearLayout.LayoutParams(dp(compact?54:64),dp(compact?54:64)));
        controls.addView(icon("next",PLAYER_TEXT,"下一首",v->control(PlaybackService.ACTION_NEXT)),new LinearLayout.LayoutParams(0,dp(52),1));controls.addView(icon("queue",PLAYER_TEXT,"当前播放队列",v->showQueue()),new LinearLayout.LayoutParams(0,dp(52),1));info.addView(controls);
        if(landscape){stageAndInfo.addView(playerStage,new LinearLayout.LayoutParams(0,-1,.94f));stageAndInfo.addView(info,new LinearLayout.LayoutParams(0,-1,1.06f));}
        else{stageAndInfo.addView(playerStage,new LinearLayout.LayoutParams(-1,0,1));stageAndInfo.addView(info,new LinearLayout.LayoutParams(-1,-2));}
        content.addView(stageAndInfo,new LinearLayout.LayoutParams(-1,0,1));
        final AlertDialog ownDialog=new AlertDialog.Builder(this).setView(surface).create();final RecordArtworkView ownDisc=playerDisc;playerDialog=ownDialog;
        android.content.DialogInterface.OnDismissListener playerCleanup=d->{ownDisc.release();if(playerDialog!=ownDialog)return;if(pendingLyrics!=null)pendingLyrics.cancel(true);playerDialog=null;playerDisc=null;playerStage=null;playerMode=null;playerContent=null;playerBackground=null;playerArtist=null;++artworkGeneration;playerTitle=null;playerDetail=null;playerSeek=null;playerTime=null;playerDuration=null;playerToggle=null;lyricsScroll=null;lyricsRows=null;lyricSource=null;lyricsKey="";++lyricsGeneration;lyricViews.clear();seeking=false;previewPosition=-1;};
        ownDialog.show();ownDialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);ownDialog.getWindow().setLayout(-1,-1);ownDialog.getWindow().getDecorView().setSystemUiVisibility(0);ownDialog.getWindow().setStatusBarColor(Color.TRANSPARENT);ownDialog.getWindow().setNavigationBarColor(HarborTheme.HARBOR);installDialogBurst(ownDialog,playerCleanup);content.requestApplyInsets();updatePlayer();
    }
    private void updatePlayer() {
        JSONObject snapshot=PlaybackService.snapshot();JSONObject track=snapshot.optJSONObject("track");JSONObject source=snapshot.optJSONObject("source");
        updateQueue(snapshot);
        String queueProblem=snapshot.optString("queueError");
        if(!queueProblem.equals(lastQueueProblem)){lastQueueProblem=queueProblem;if(!queueProblem.isEmpty()&&queueDialog==null)toast(queueProblem);}
        if(track==null)track=new JSONObject();if(source==null)source=new JSONObject();String state=snapshot.optString("state","idle");
        if(songAdapter!=null)songAdapter.setCurrentTrack(track.optString("provider"),track.optString("id"));
        JSONObject effective=snapshot.optJSONObject("effectiveTrack");if(effective==null||effective.optString("id").isEmpty())effective=track;
        String title=track.optString("title","选一首，开始听");String detail=track.optString("artist","");
        if(state.equals("error"))detail=snapshot.optString("error","暂时无法播放");
        else if(state.equals("stopped"))detail="已停止 · 进度已归零";
        else if(state.equals("loading"))detail="正在比较两平台的可用音质…";
        else if(state.equals("buffering"))detail="正在缓冲音源…";
        else if(!source.optString("quality").isEmpty()){String origin=providerLabel(source.optString("provider",effective.optString("provider")));detail=origin+" · "+PlaybackPolicy.qualityLabel(source.optString("quality"));long br=source.optLong("bitrate",0);if(br>0)detail+=" · "+(br/1000)+" kbps";String reason=source.optString("switchReason"),notice=source.optString("qualityNotice");if(!reason.isEmpty())detail+="\n"+reason;if(!notice.isEmpty())detail+="\n"+notice;}
        if(miniTitle!=null)miniTitle.setText(title);if(miniDetail!=null)miniDetail.setText(detail.isEmpty()?"你的音乐，都在这里":detail);
        String coverKey=identity(effective)+":"+effective.optString("artwork");
        if(miniArtwork!=null&&!coverKey.equals(miniArtworkKey)){miniArtworkKey=coverKey;final ImageView target=miniArtwork;target.setImageDrawable(null);artworkLoader.load(effective.optString("artwork"),(bitmap,accent)->{if(!destroyed&&miniArtwork==target&&coverKey.equals(miniArtworkKey))target.setImageBitmap(bitmap);});}
        boolean playing=state.equals("playing")||state.equals("loading")||state.equals("buffering");if(miniToggle!=null)miniToggle.setIcon(playing?"pause":"play");
        long duration=snapshot.optLong("durationMs"),position=snapshot.optLong("positionMs");if(miniProgress!=null)miniProgress.setScaleX(duration>0?Math.max(0f,Math.min(1f,(float)position/duration)):0f);
        if(playerTitle!=null){
            playerTitle.setText(title);playerArtist.setText(track.optString("artist"));playerDetail.setText(detail);playerToggle.setIcon(playing?"pause":"play");playerToggle.setContentDescription(playing?"暂停":state.equals("stopped")?"重新播放":"播放");
            playerDisc.setPlaying(state.equals("playing")&&resumed);loadArtwork(effective);
            playerSeek.setEnabled(snapshot.optBoolean("seekable",false));
            if(state.equals("stopped")||state.equals("error")||snapshot.optLong("seekRequestId")>=previewRequestId||SystemClock.uptimeMillis()-previewStarted>3000) {if(!seeking)previewPosition=-1;}
            if(previewPosition>=0)position=previewPosition;
            if(!seeking)playerSeek.setProgress(duration>0?(int)(position*1000/duration):0);
            playerTime.setText(time(position));playerDuration.setText(time(duration));
            loadLyrics(track);highlightLyrics(position);
        }
    }
    private void switchPlayerMode(){
        if(playerStage==null)return;lyricsShowing=!lyricsShowing;lyricsScroll.setVisibility(lyricsShowing?View.VISIBLE:View.GONE);playerDisc.setVisibility(lyricsShowing?View.GONE:View.VISIBLE);if(lyricSource!=null)lyricSource.setVisibility(lyricsShowing&&!lyricSource.getText().toString().isEmpty()?View.VISIBLE:View.GONE);playerMode.setText(lyricsShowing?"歌词  ·  点击切换唱片":"唱片  ·  点击切换歌词");lyricsTouchUntil=0;updatePlayer();
    }
    private void loadArtwork(JSONObject track){
        final String key=identity(track)+":"+track.optString("artwork");if(key.equals(artworkKey))return;artworkKey=key;final int request=++artworkGeneration;playerDisc.setArtwork(null);
        artworkLoader.load(track.optString("artwork"),(bitmap,accent)->{if(destroyed||playerContent==null||request!=artworkGeneration||!key.equals(artworkKey))return;playerDisc.setArtwork(bitmap);if(playerBackground!=null)playerBackground.setArtwork(bitmap,accent);});
    }
    private void control(String action) {
        JSONObject current=PlaybackService.snapshot();String state=current.optString("state","idle");
        if(action.equals(PlaybackService.ACTION_STOP)&&(state.equals("stopped")||state.equals("idle")||state.equals("error")))return;
        if(current.optInt("queueSize")==0&&!action.equals(PlaybackService.ACTION_STOP)){toast("先选择歌曲，或把歌曲加入播放队列");return;}
        try{Intent intent=new Intent(this,PlaybackService.class).setAction(action).putExtra("quality",quality);if(state.equals("stopped")||state.equals("idle")||state.equals("error"))startForegroundService(intent);else startService(intent);}catch(Exception e){toast(safe(e));}
    }
    private void showSongMenu(JSONObject track){
        String[] items={"下一首播放","加入播放队列",isFavorite(track)?"移出本机收藏":"收藏到本机"};
        showBurstDialog(new AlertDialog.Builder(this).setTitle(track.optString("title")).setItems(items,(dialog,which)->{if(which==2){toggleFavorite(track);drawRows();}else addToQueue(new JSONArray().put(track),which==0);}).setNegativeButton("取消",null));
    }
    private void addToQueue(JSONArray tracks,boolean next){
        if(tracks.length()==0){toast("先选择要加入的歌曲");return;}JSONObject snapshot=PlaybackService.snapshot();
        try{String additions=graph.queues.put(tracks),command=java.util.UUID.randomUUID().toString();Intent intent=new Intent(this,PlaybackService.class).setAction(next?PlaybackService.ACTION_QUEUE_NEXT:PlaybackService.ACTION_QUEUE_ADD).putExtra("queueId",snapshot.optString("queueId")).putExtra("queueRevision",snapshot.optLong("queueRevision")).putExtra("addQueueId",additions).putExtra("quality",quality).putExtra("queueCommandId",command);startForegroundService(intent);awaitQueueCommand(command,next?"已设为下一首播放":"已加入播放队列",SystemClock.uptimeMillis()+10000);}catch(Exception e){toast(safe(e));}
    }
    private void awaitQueueCommand(String command,String success,long deadline){
        if(destroyed)return;JSONObject result=PlaybackService.queueCommandResult(command);
        if(result!=null){String problem=result.optString("error");lastQueueProblem=problem;toast(result.optBoolean("success")?success:problem);updateQueue(PlaybackService.snapshot());}
        else if(SystemClock.uptimeMillis()>=deadline)toast("队列尚未确认更新，请打开播放队列检查后重试");
        else main.postDelayed(()->awaitQueueCommand(command,success,deadline),100);
    }
    private void queueAction(String action,String entryId,int toIndex,String expectedId,long expectedRevision){
        try{Intent intent=new Intent(this,PlaybackService.class).setAction(action).putExtra("queueId",expectedId).putExtra("queueRevision",expectedRevision).putExtra("entryId",entryId).putExtra("toIndex",toIndex);startForegroundService(intent);main.postDelayed(()->{if(!destroyed)updateQueue(PlaybackService.snapshot());},120);}catch(Exception e){toast(safe(e));}
    }
    private void showQueue(){
        if(queueDialog!=null&&queueDialog.isShowing())return;
        queueViewId="";queueViewRevision=-1;queueViewCurrent="";queueRows.clear();
        LinearLayout sheet=column();GradientDrawable shape=round(HarborTheme.CANVAS,28);shape.setCornerRadii(new float[]{dp(28),dp(28),dp(28),dp(28),0,0,0,0});sheet.setBackground(shape);sheet.setPadding(dp(16),dp(9),dp(16),dp(14));
        View handle=new View(this);handle.setBackground(round(HarborTheme.withAlpha(HarborTheme.MUTED,70),3));LinearLayout.LayoutParams handleParams=new LinearLayout.LayoutParams(dp(38),dp(4));handleParams.gravity=Gravity.CENTER_HORIZONTAL;sheet.addView(handle,handleParams);sheet.addView(space(7));
        LinearLayout header=row();LinearLayout heading=column();queueHeading=text("当前播放",20,INK,true);heading.addView(queueHeading);TextView harborHint=text("安排接下来在港湾里听什么",12,MUTED,false);harborHint.setPadding(0,dp(4),0,0);heading.addView(harborHint);header.addView(heading,new LinearLayout.LayoutParams(0,dp(56),1));MusicIconView addIcon=icon("add",HarborTheme.HARBOR,"向队列添加歌曲",v->showQueuePicker());addIcon.setBackground(round(HarborTheme.SURFACE_TINT,22));header.addView(addIcon,new LinearLayout.LayoutParams(dp(48),dp(48)));MusicIconView closeIcon=icon("close",MUTED,"关闭播放队列",v->queueDialog.dismiss());header.addView(closeIcon,new LinearLayout.LayoutParams(dp(48),dp(48)));sheet.addView(header);
        LinearLayout tools=row();TextView order=text("顺序播放 · 网易云和概念版可混排",12,MUTED,false);tools.addView(order,new LinearLayout.LayoutParams(0,-2,1));tools.addView(button("清空待播",ACCENT_INK,Color.TRANSPARENT,v->queueAction(PlaybackService.ACTION_QUEUE_CLEAR_UPCOMING,"",0,queueViewId,queueViewRevision)));sheet.addView(tools);
        queueNote=text("点击播放 · 更多可移动顺序 · 关闭可移除",12,MUTED,false);queueNote.setPadding(dp(2),dp(2),0,dp(10));sheet.addView(queueNote);
        ListView list=new ListView(this);guardClickBurstsDuringScroll(list);list.setDivider(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));list.setDividerHeight(dp(7));list.setSelector(android.R.color.transparent);list.setClipToPadding(false);list.setPadding(0,0,0,dp(5));
        queueAdapter=new BaseAdapter(){public int getCount(){return queueRows.size();}public JSONObject getItem(int position){return queueRows.get(position);}public long getItemId(int p){return p;}public View getView(int position,View recycled,ViewGroup parent){
            LinearLayout row;TextView title,detail,indicator,placeholder;ImageView cover;MusicIconView more,remove;
            if(recycled==null){row=MainActivity.this.row();row.setMinimumHeight(dp(70));row.setPadding(dp(8),dp(7),dp(4),dp(7));indicator=text("",11,MUTED,true);indicator.setGravity(Gravity.CENTER);row.addView(indicator,new LinearLayout.LayoutParams(dp(25),dp(44)));FrameLayout art=new FrameLayout(MainActivity.this);art.setBackground(round(HarborTheme.SURFACE_TINT,12));cover=new ImageView(MainActivity.this);cover.setScaleType(ImageView.ScaleType.CENTER_CROP);cover.setOutlineProvider(roundedOutline(12));cover.setClipToOutline(true);art.addView(cover,new FrameLayout.LayoutParams(-1,-1));placeholder=text("♪",18,HarborTheme.HARBOR_MID,true);placeholder.setGravity(Gravity.CENTER);art.addView(placeholder,new FrameLayout.LayoutParams(-1,-1));row.addView(art,new LinearLayout.LayoutParams(dp(46),dp(46)));LinearLayout info=column();info.setPadding(dp(10),0,dp(3),0);title=text("",14,INK,true);title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);detail=text("",12,MUTED,false);detail.setSingleLine(true);detail.setEllipsize(android.text.TextUtils.TruncateAt.END);detail.setPadding(0,dp(5),0,0);info.addView(title);info.addView(detail);row.addView(info,new LinearLayout.LayoutParams(0,-2,1));more=icon("menu",MUTED,"调整队列顺序",null);remove=icon("close",MUTED,"从播放队列移除",null);row.addView(more,new LinearLayout.LayoutParams(dp(44),dp(48)));row.addView(remove,new LinearLayout.LayoutParams(dp(44),dp(48)));row.setTag(new Object[]{indicator,cover,placeholder,title,detail,more,remove});}else{row=(LinearLayout)recycled;Object[] views=(Object[])row.getTag();indicator=(TextView)views[0];cover=(ImageView)views[1];placeholder=(TextView)views[2];title=(TextView)views[3];detail=(TextView)views[4];more=(MusicIconView)views[5];remove=(MusicIconView)views[6];}
            JSONObject track=getItem(position);final String entry=track.optString("queueEntryId"),owner=queueViewId;final long revision=queueViewRevision;boolean current=entry.equals(queueViewCurrent);indicator.setText(current?"♪":String.valueOf(position+1));indicator.setTextColor(current?ACCENT_INK:MUTED);title.setText(track.optString("title"));title.setTextColor(current?ACCENT_INK:INK);detail.setText(providerLabel(track.optString("provider"))+" · "+track.optString("artist"));row.setBackground(surface(current?HarborTheme.ACCENT_SOFT:HarborTheme.SURFACE,18,current?HarborTheme.withAlpha(ACCENT,60):HarborTheme.LINE));placeholder.setVisibility(View.VISIBLE);cover.setImageDrawable(null);String artKey=entry+":"+track.optString("artwork");cover.setTag(artKey);if(!track.optString("artwork").isEmpty()){final ImageView target=cover;final TextView empty=placeholder;artworkLoader.load(track.optString("artwork"),(bitmap,accent)->{if(artKey.equals(target.getTag())&&bitmap!=null&&!bitmap.isRecycled()){target.setImageBitmap(bitmap);empty.setVisibility(View.INVISIBLE);}});}row.setOnClickListener(v->queueAction(PlaybackService.ACTION_QUEUE_SELECT,entry,0,owner,revision));remove.setOnClickListener(v->queueAction(PlaybackService.ACTION_QUEUE_REMOVE,entry,0,owner,revision));more.setOnClickListener(v->showQueueItemMenu(track,position,owner,revision));return row;
        }};list.setAdapter(queueAdapter);sheet.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        Button add=button("＋ 添加歌曲",Color.WHITE,ACCENT,v->showQueuePicker());sheet.addView(add,new LinearLayout.LayoutParams(-1,dp(48)));
        AlertDialog own=new AlertDialog.Builder(this).setView(sheet).create();queueDialog=own;android.content.DialogInterface.OnDismissListener queueCleanup=d->{if(queueDialog==own){queueDialog=null;queueAdapter=null;queueHeading=null;queueNote=null;queueRows.clear();}};own.show();android.view.Window window=own.getWindow();window.setBackgroundDrawableResource(android.R.color.transparent);window.setGravity(Gravity.BOTTOM);window.setDimAmount(.4f);window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setLayout(-1,(int)(getResources().getDisplayMetrics().heightPixels*.75f));installDialogBurst(own,queueCleanup);updateQueue(PlaybackService.snapshot());
    }
    private void showQueueItemMenu(JSONObject track,int position,String owner,long revision){
        String[] labels={"移到下一首","上移一首","下移一首","从队列移除"};
        showBurstDialog(new AlertDialog.Builder(this).setTitle(track.optString("title")).setItems(labels,(d,which)->{String id=track.optString("queueEntryId");if(which==3)queueAction(PlaybackService.ACTION_QUEUE_REMOVE,id,0,owner,revision);else{JSONObject current=PlaybackService.snapshot();int target=which==0?current.optInt("index",-1)+1:which==1?Math.max(0,position-1):Math.min(queueRows.size()-1,position+1);if(which==0&&position<target)target--;queueAction(PlaybackService.ACTION_QUEUE_MOVE,id,target,owner,revision);}}).setNegativeButton("取消",null));
    }
    private void updateQueue(JSONObject snapshot){
        if(queueDialog==null||queueAdapter==null)return;String id=snapshot.optString("queueId"),current=snapshot.optString("entryId");long revision=snapshot.optLong("queueRevision");String problem=snapshot.optString("queueError");
        if(queueNote!=null)queueNote.setText(problem.isEmpty()?"点击播放 · ⋯ 调整顺序 · × 移除":problem);
        if(id.equals(queueViewId)&&revision==queueViewRevision&&current.equals(queueViewCurrent))return;
        queueViewId=id;queueViewRevision=revision;queueViewCurrent=current;queueRows.clear();try{if(!id.isEmpty())queueRows.addAll(trackList(graph.queues.get(id)));}catch(Exception expired){if(queueNote!=null)queueNote.setText("队列已失效，请重新添加歌曲");}queueHeading.setText("当前播放  ("+queueRows.size()+")");queueAdapter.notifyDataSetChanged();
    }
    private void showQueuePicker(){
        List<JSONObject> candidates=new ArrayList<JSONObject>();Set<String> seen=new HashSet<String>();List<JSONObject> pool=new ArrayList<JSONObject>(displayed);for(JSONObject track:librarySnapshot())pool.add(track);
        for(JSONObject track:pool)if(!track.optBoolean("artistPlaylist")&&!track.optString("id").isEmpty()&&seen.add(identity(track)))candidates.add(track);
        if(candidates.isEmpty()){toast("先搜索歌曲，或在我喜欢中点击检测更新，再添加到队列");return;}
        final List<JSONObject> visible=new ArrayList<JSONObject>(candidates);final Set<String> selected=new HashSet<String>();LinearLayout content=column();content.setPadding(dp(16),dp(9),dp(16),dp(14));content.setBackground(surface(HarborTheme.CANVAS,28,Color.TRANSPARENT));View handle=new View(this);handle.setBackground(round(HarborTheme.withAlpha(MUTED,70),3));LinearLayout.LayoutParams handleParams=new LinearLayout.LayoutParams(dp(38),dp(4));handleParams.gravity=Gravity.CENTER_HORIZONTAL;content.addView(handle,handleParams);content.addView(space(8));LinearLayout header=row();LinearLayout copy=column();copy.addView(text("添加到播放队列",20,INK,true));TextView pickerHint=text("从搜索、喜欢或本机收藏里挑选",12,MUTED,false);pickerHint.setPadding(0,dp(4),0,0);copy.addView(pickerHint);header.addView(copy,new LinearLayout.LayoutParams(0,dp(56),1));header.addView(icon("close",MUTED,"关闭添加歌曲",v->{if(queuePickerDialog!=null)queuePickerDialog.dismiss();}),new LinearLayout.LayoutParams(dp(48),dp(48)));content.addView(header);EditText search=new EditText(this);search.setSingleLine(true);search.setTextSize(14);search.setTextColor(INK);search.setHintTextColor(MUTED);search.setHint("搜索歌名或歌手");search.setPadding(dp(16),0,dp(16),0);search.setBackground(surface(HarborTheme.SURFACE,22,HarborTheme.LINE));content.addView(search,new LinearLayout.LayoutParams(-1,dp(48)));content.addView(space(10));ListView list=new ListView(this);guardClickBurstsDuringScroll(list);list.setDivider(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));list.setDividerHeight(dp(6));list.setSelector(android.R.color.transparent);list.setClipToPadding(false);final TextView selectedCount=text("已选 0 首",12,MUTED,false);
        BaseAdapter adapter=new BaseAdapter(){public int getCount(){return visible.size();}public JSONObject getItem(int p){return visible.get(p);}public long getItemId(int p){return p;}public View getView(int p,View old,ViewGroup parent){TextView label=old instanceof TextView?(TextView)old:text("",14,INK,false);JSONObject track=getItem(p);boolean checked=selected.contains(identity(track));label.setText((checked?"✓  ":"＋  ")+track.optString("title")+"\n    "+providerLabel(track.optString("provider"))+" · "+track.optString("artist"));label.setTextColor(checked?ACCENT_INK:INK);label.setPadding(dp(14),dp(10),dp(14),dp(10));label.setMinHeight(dp(58));label.setMaxLines(2);label.setEllipsize(android.text.TextUtils.TruncateAt.END);label.setBackground(surface(checked?HarborTheme.ACCENT_SOFT:HarborTheme.SURFACE,17,checked?HarborTheme.withAlpha(ACCENT,55):HarborTheme.LINE));label.setOnClickListener(v->{String key=identity(track);if(!selected.add(key))selected.remove(key);selectedCount.setText("已选 "+selected.size()+" 首");notifyDataSetChanged();});return label;}};list.setAdapter(adapter);content.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void afterTextChanged(Editable e){}public void onTextChanged(CharSequence s,int a,int b,int c){String query=s.toString().trim().toLowerCase(java.util.Locale.ROOT);visible.clear();for(JSONObject track:candidates)if((track.optString("title")+" "+track.optString("artist")).toLowerCase(java.util.Locale.ROOT).contains(query))visible.add(track);adapter.notifyDataSetChanged();}});
        LinearLayout footer=row();selectedCount.setPadding(dp(4),0,dp(8),0);footer.addView(selectedCount,new LinearLayout.LayoutParams(0,-2,1));Button confirm=button("加入队列",Color.WHITE,ACCENT,null);footer.addView(confirm,new LinearLayout.LayoutParams(dp(128),dp(48)));content.addView(footer);AlertDialog picker=new AlertDialog.Builder(this).setView(content).create();queuePickerDialog=picker;confirm.setOnClickListener(v->{JSONArray additions=new JSONArray();for(JSONObject track:candidates)if(selected.contains(identity(track)))additions.put(track);if(additions.length()==0){toast("先勾选歌曲");return;}addToQueue(additions,false);picker.dismiss();});android.content.DialogInterface.OnDismissListener pickerCleanup=d->{if(queuePickerDialog==picker)queuePickerDialog=null;};picker.show();android.view.Window window=picker.getWindow();window.setBackgroundDrawableResource(android.R.color.transparent);window.setGravity(Gravity.BOTTOM);window.setDimAmount(.4f);window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);window.setLayout(-1,(int)(getResources().getDisplayMetrics().heightPixels*.78f));installDialogBurst(picker,pickerCleanup);
    }
    private void loadLyrics(final JSONObject track) {
        JSONObject snapshot=PlaybackService.snapshot(),effective=snapshot.optJSONObject("effectiveTrack");if(effective==null||effective.optString("id").isEmpty())effective=track;
        final JSONObject requestedTrack=track,actualTrack=effective;final long actualDuration=snapshot.optLong("durationMs",effective.optLong("durationMs",0));
        final String key=identity(track)+":"+identity(effective)+":"+actualDuration;if(key.equals(lyricsKey))return;
        if(pendingLyrics!=null)pendingLyrics.cancel(true);
        final int request=++lyricsGeneration;
        lyricsKey=key;lyricLines=new JSONArray();timedLyrics=false;highlightedLyric=-1;lyricViews.clear();lyricsRows.removeAllViews();
        if(lyricSource!=null){lyricSource.setText("");lyricSource.setVisibility(View.GONE);}
        if(track.optString("id").isEmpty()){lyricsRows.addView(text("选择歌曲后显示歌词",15,PLAYER_MUTED,false));return;}
        JSONObject cached=lyricsCache.get(key);if(cached!=null){renderLyrics(cached);return;}
        lyricsRows.addView(text("正在加载歌词…",15,PLAYER_MUTED,false));
        pendingLyrics=graph.io.submit(()->{
            JSONObject result=null;String failure=null;try{result=graph.lyricsResolver.resolve(requestedTrack,actualTrack,actualDuration);}catch(Exception e){if(Thread.currentThread().isInterrupted())return;failure=safe(e);}
            final JSONObject lyrics=result;final String problem=failure;
            main.post(()->{if(destroyed||request!=lyricsGeneration)return;if(lyrics!=null&&lyrics.optBoolean("available")&&lyrics.optJSONArray("lines")!=null&&lyrics.optJSONArray("lines").length()>0){if(lyricsCache.size()>=20)lyricsCache.remove(lyricsCache.keySet().iterator().next());lyricsCache.put(key,lyrics);}
                if(lyricsRows==null||!key.equals(lyricsKey))return;
                if(lyrics!=null)renderLyrics(lyrics);else{lyricsRows.removeAllViews();lyricsRows.addView(text("歌词加载失败："+problem,14,PLAYER_MUTED,false));}
                if(lyrics==null||!lyrics.optBoolean("available"))lyricsRows.addView(button("重试歌词",PLAYER_TEXT,0x22ffffff,v->{lyricsKey="";loadLyrics(track);}));
            });
        });
    }
    private void renderLyrics(JSONObject lyrics) {
        lyricsRows.removeAllViews();lyricViews.clear();highlightedLyric=-1;timedLyrics=lyrics.optBoolean("timed");lyricLines=lyrics.optJSONArray("lines");if(lyricLines==null)lyricLines=new JSONArray();
        if(lyricSource!=null){lyricSource.setText(lyrics.optBoolean("available")?"歌词："+providerLabel(lyrics.optString("sourceProvider")):"");lyricSource.setVisibility(lyricsShowing&&!lyricSource.getText().toString().isEmpty()?View.VISIBLE:View.GONE);}
        if(!lyrics.optBoolean("available")||lyricLines.length()==0){TextView note=text(lyrics.optString("reason","暂无歌词"),15,PLAYER_MUTED,false);note.setGravity(Gravity.CENTER);lyricsRows.addView(note);return;}
        for(int i=0;i<lyricLines.length();i++){
            JSONObject line=lyricLines.optJSONObject(i);if(line==null)continue;String value=line.optString("text"),translation=line.optString("translation");if(!translation.isEmpty())value+="\n"+translation;
            TextView view=text(value,18,PLAYER_MUTED,false);view.setGravity(Gravity.CENTER);view.setLineSpacing(dp(3),1f);view.setPadding(dp(4),dp(12),dp(4),dp(12));view.setAlpha(timedLyrics?.42f:.86f);lyricsRows.addView(view,new LinearLayout.LayoutParams(-1,-2));lyricViews.add(view);
        }
        highlightLyrics(PlaybackService.snapshot().optLong("positionMs"));
    }
    private void highlightLyrics(long position) {
        if(!lyricsShowing||!timedLyrics||lyricsScroll==null||lyricViews.isEmpty())return;int selected=-1;
        for(int i=0;i<lyricLines.length();i++){JSONObject line=lyricLines.optJSONObject(i);if(line!=null&&line.optLong("timeMs",Long.MAX_VALUE)<=position)selected=i;else break;}
        if(selected==highlightedLyric)return;int previous=highlightedLyric;highlightedLyric=selected;
        if(previous>=0&&previous<lyricViews.size())styleLyricLine(lyricViews.get(previous),false);
        if(selected>=0&&selected<lyricViews.size())styleLyricLine(lyricViews.get(selected),true);
        if(selected>=0&&selected<lyricViews.size()&&SystemClock.uptimeMillis()>lyricsTouchUntil){
            final TextView active=lyricViews.get(selected);final ScrollView scroll=lyricsScroll;final int request=lyricsGeneration,lineIndex=selected;
            // Cached lyrics can be selected before their first layout; scroll only after line positions exist.
            final View owner=lyricsRows;final android.view.ViewTreeObserver observer=owner.getViewTreeObserver();
            observer.addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener(){
                @Override public boolean onPreDraw(){
                    android.view.ViewTreeObserver current=observer.isAlive()?observer:owner.getViewTreeObserver();
                    if(current.isAlive())current.removeOnPreDrawListener(this);
                    if(lyricsShowing&&lyricsScroll==scroll&&request==lyricsGeneration&&highlightedLyric==lineIndex&&SystemClock.uptimeMillis()>lyricsTouchUntil)
                        scroll.smoothScrollTo(0,Math.max(0,active.getTop()-scroll.getHeight()/2+active.getHeight()/2));
                    return true;
                }
            });
        }
    }
    private void styleLyricLine(TextView view,boolean active){view.animate().cancel();view.setTextColor(active?PLAYER_TEXT:PLAYER_MUTED);view.setTypeface(Typeface.create(active?"sans-serif-medium":"sans-serif",Typeface.NORMAL));view.animate().alpha(active?1f:.42f).scaleX(active?1.04f:1f).scaleY(active?1.04f:1f).setDuration(220).start();}

    private void showQuality() {
        String[] labels={"最高可用：比较两平台实际音质","至少无损：两边都不足则停止","至少 Hi-Res：两边都不足则停止","至少极高：两边都不足则停止"};
        String[] values={"highest","lossless","hires","exhigh"};int checked=0;for(int i=0;i<values.length;i++)if(values[i].equals(quality))checked=i;
        showBurstDialog(new AlertDialog.Builder(this).setTitle("播放音质").setSingleChoiceItems(labels,checked,(dialog,which)->{quality=values[which];library.edit().putString("quality",quality).apply();dialog.dismiss();render();})
            .setMessage("自动选择同一录音中实际音质更高的来源，同档优先网易云。最高可用会说明平台本次返回的档位；固定最低档位不足时停止。不做有损转码。").setNegativeButton("取消",null));
    }
    private String providerLabel(String id){return "netease".equals(id)?"网易云":"kugou-concept".equals(id)?"酷狗概念版":"当前来源";}
    private void showAccounts() {
        if(accountsDialog!=null)accountsDialog.dismiss();
        final List<Runnable> localBenefitLoads=new ArrayList<Runnable>();
        LinearLayout content=column();content.setPadding(dp(22),dp(12),dp(22),dp(6));
        content.addView(text("两个账号，各自登录",21,INK,true));content.addView(space(8));content.addView(text("播放使用对应账号的权益，概念版支持听歌后自动发放每日福利。",12,MUTED,false));
        for(final MusicProvider provider:graph.providers.values()){
            content.addView(space(20));content.addView(text(provider.label(),16,INK,true));
            TextView state=text(accountNames.containsKey(provider.id())?accountNames.get(provider.id()):"尚未检查登录状态",12,MUTED,false);state.setPadding(0,dp(5),0,dp(8));content.addView(state);
            final TextView[] benefitOwner=new TextView[2];final int[] benefitGeneration={0};
            Runnable resetBenefit=()->{benefitGeneration[0]++;for(TextView label:benefitOwner)if(label!=null)label.setText("账号已变化，请重新打开账号面板查看今日福利。");};
            Button login=button("扫码登录",Color.WHITE,ACCENT,v->{resetBenefit.run();beginLogin(provider);});
            Button check=button("检查",ACCENT_INK,0xffffeeee,v->checkAccount(provider,state));
            Button exit=button("退出",MUTED,Color.TRANSPARENT,v->{resetBenefit.run();logout(provider,state);});
            LinearLayout actions=row();actions.addView(login);actions.addView(spaceHorizontal(6));actions.addView(check);actions.addView(spaceHorizontal(6));actions.addView(exit);content.addView(actions);
            if(provider instanceof KugouConceptClient){
                content.addView(space(10));
                Switch automatic=new Switch(this);automatic.setText("听歌自动领 VIP");automatic.setTextSize(14);automatic.setTextColor(INK);automatic.setMinHeight(dp(48));
                automatic.setChecked(library.getBoolean("auto_concept_vip",true));
                automatic.setOnCheckedChangeListener((control,checked)->library.edit().putBoolean("auto_concept_vip",checked).apply());
                content.addView(automatic,new LinearLayout.LayoutParams(-1,-2));
                content.addView(text("酷狗音源实际播放后自动上报听歌任务，成功后刷新权益；每个账号每天尝试一次。暂停、缓冲和快进不算听歌。",12,MUTED,false));
                TextView autoResult=text("正在读取今日自动领取记录…",12,MUTED,false);benefitOwner[1]=autoResult;autoResult.setPadding(0,dp(6),0,dp(8));content.addView(autoResult);
                localBenefitLoads.add(()->loadAutomaticBenefit((KugouConceptClient)provider,autoResult,benefitGeneration));
                TextView benefit=text("今日福利尚未查询。领取条件由酷狗概念版决定。",12,MUTED,false);benefitOwner[0]=benefit;content.addView(benefit);content.addView(space(6));
                Button claim=button("备用领取",Color.WHITE,ACCENT,null),refresh=button("刷新权益",ACCENT_INK,0xffffeeee,null);
                Button[] controls={login,check,exit,claim,refresh};
                Runnable reloadLocal=()->loadAutomaticBenefit((KugouConceptClient)provider,autoResult,benefitGeneration);
                claim.setOnClickListener(v->requestConceptBenefit((KugouConceptClient)provider,true,benefit,controls,reloadLocal));
                refresh.setOnClickListener(v->requestConceptBenefit((KugouConceptClient)provider,false,benefit,controls,reloadLocal));
                LinearLayout benefits=row();benefits.addView(claim,new LinearLayout.LayoutParams(0,-2,1));benefits.addView(spaceHorizontal(6));benefits.addView(refresh,new LinearLayout.LayoutParams(0,-2,1));content.addView(benefits);
                content.addView(text("听歌任务成功后无需再领取。若 VIP 过期，先播一首当前可播的酷狗歌曲；备用活动单独判断资格，结果不代表上方听歌任务失败。",12,MUTED,false));
                content.addView(button("打开酷狗概念版",ACCENT_INK,Color.TRANSPARENT,v->openOfficial(provider)));
            }
        }
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(content);
        AlertDialog dialog=new AlertDialog.Builder(this).setView(scroll).setPositiveButton("完成",null).create();accountsDialog=dialog;
        dialog.show();installDialogBurst(dialog,d->{if(accountsDialog==dialog)accountsDialog=null;});
        for(Runnable load:localBenefitLoads)load.run();
    }
    private void loadAutomaticBenefit(KugouConceptClient provider,TextView view,int[] panelGeneration){
        final AlertDialog owner=accountsDialog;final int request=panelGeneration[0];
        graph.io.execute(()->{
            String message;try{message=provider.automaticVipStatus().optString("message","今日还没有自动领取记录。");}catch(Exception error){message=safe(error);}
            final String value=message;main.post(()->{if(!destroyed&&accountsDialog==owner&&owner!=null&&owner.isShowing()&&panelGeneration[0]==request)view.setText(value);});
        });
    }
    private void requestConceptBenefit(KugouConceptClient provider,boolean claim,TextView state,Button[] controls,Runnable reloadLocal){
        if(accountBusy.contains(provider.id())){toast("账号操作进行中，请稍候");return;}
        if(activeLogin!=null&&provider.id().equals(activeLogin.id())){toast("请先完成或关闭扫码登录");return;}
        final AlertDialog owner=accountsDialog;if(owner==null||!owner.isShowing())return;
        // Closing the panel before queued work begins cancels it. An already sent
        // request may still finish; its result must never update a different panel.
        final java.util.concurrent.atomic.AtomicBoolean cancelled=new java.util.concurrent.atomic.AtomicBoolean(false);
        final View.OnAttachStateChangeListener detach=new View.OnAttachStateChangeListener(){
            @Override public void onViewAttachedToWindow(View view){}
            @Override public void onViewDetachedFromWindow(View view){cancelled.set(true);}
        };
        state.addOnAttachStateChangeListener(detach);
        accountBusy.add(provider.id());for(Button control:controls)control.setEnabled(false);
        state.setText(claim?"正在申请备用 VIP 活动…":"正在重新查询会员权益…");
        graph.io.execute(()->{
            String message=null;
            try{if(!cancelled.get()){JSONObject result=claim?provider.claimTodayVip():provider.dailyVipStatus();message=result.optString("message","平台未返回明确结果，请刷新权益确认。");}}
            catch(Exception error){message=safe(error)+(claim?"\n备用活动未确认成功，听歌任务结果请查看上方记录。":"");}
            final String label=message;
            main.post(()->{
                accountBusy.remove(provider.id());state.removeOnAttachStateChangeListener(detach);
                if(destroyed||cancelled.get()||accountsDialog!=owner||!owner.isShowing())return;
                for(Button control:controls)control.setEnabled(true);
                if(label!=null)state.setText(label);
                reloadLocal.run();
            });
        });
    }
    private void checkAccount(MusicProvider provider,TextView view) {
        if(accountBusy.contains(provider.id())){toast("账号操作进行中，请稍候");return;}
        view.setText("正在检查…");graph.io.execute(()->{
            String value;try{JSONObject account=provider.account();value=account.optBoolean("loggedIn")?account.optString("displayName","已登录"):"未登录";}catch(Exception e){value=safe(e);}
            final String label=value;main.post(()->{if(destroyed)return;accountNames.put(provider.id(),label);view.setText(label);});
        });
    }
    private void logout(MusicProvider provider,TextView view) {
        if(accountBusy.contains(provider.id()))return;
        invalidateLikes(provider.id());
        accountBusy.add(provider.id());provider.cancelPendingLogin();view.setText("正在退出…");
        graph.io.execute(()->{String failure=null;try{provider.logout();graph.likedCache.clear(provider.id());stopAccountPlayback(provider.id());}catch(Exception e){failure=safe(e);}final String problem=failure;
            main.post(()->{accountBusy.remove(provider.id());if(destroyed)return;
                if(problem!=null){view.setText(problem);return;}accountNames.remove(provider.id());view.setText("已退出");
            });
        });
    }
    private void stopAccountPlayback(String providerId){
        JSONObject playback=PlaybackService.snapshot();String state=playback.optString("state");
        if("idle".equals(state)||"stopped".equals(state)||"error".equals(state)||"completed".equals(state))return;
        getApplicationContext().startService(new Intent(getApplicationContext(),PlaybackService.class).setAction(PlaybackService.ACTION_STOP).putExtra("accountProvider",providerId));
    }
    private void beginLogin(final MusicProvider provider) {
        if(accountBusy.contains(provider.id())){toast("账号操作进行中，请稍候");return;}
        invalidateLikes(provider.id());
        if(activeLogin!=null)activeLogin.cancelPendingLogin();loginState.cancel();
        if(loginDialog!=null)loginDialog.dismiss();final int generation=loginState.begin();activeLogin=provider;loginKey=null;loginBitmap=null;
        LinearLayout content=column();content.setPadding(dp(22),dp(18),dp(22),dp(8));content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.addView(text("登录"+provider.label(),20,INK,true));content.addView(space(10));
        final ImageView image=new ImageView(this);final Bitmap[] ownedLoginBitmap=new Bitmap[1];image.setBackgroundColor(Color.WHITE);content.addView(image,new LinearLayout.LayoutParams(dp(222),dp(222)));
        loginStatus=text("正在生成登录二维码…",13,MUTED,false);loginStatus.setGravity(Gravity.CENTER);loginStatus.setPadding(0,dp(12),0,dp(10));content.addView(loginStatus);
        TextView note=text("用对应官方 App 扫码确认。使用同一部手机时，可保存二维码后从相册识别。",12,MUTED,false);note.setGravity(Gravity.CENTER);content.addView(note);content.addView(space(12));
        LinearLayout actions=row();actions.setGravity(Gravity.CENTER);actions.addView(button("保存二维码",ACCENT_INK,0xffffeeee,v->saveQr()));actions.addView(spaceHorizontal(8));
        actions.addView(button("打开官方 App",Color.WHITE,ACCENT,v->openOfficial(provider)));content.addView(actions);
        loginDialog=new AlertDialog.Builder(this).setView(content).setNegativeButton("取消",null).create();
        android.content.DialogInterface.OnDismissListener loginCleanup=d->{if(loginState.isCurrent(generation)){provider.cancelPendingLogin();loginState.cancel();activeLogin=null;loginKey=null;main.removeCallbacks(loginPoll);}image.setImageDrawable(null);Bitmap owned=ownedLoginBitmap[0];ownedLoginBitmap[0]=null;if(owned!=null&&!owned.isRecycled())owned.recycle();if(loginBitmap==owned)loginBitmap=null;if(loginDialog==d){loginDialog=null;loginStatus=null;}};loginDialog.show();installDialogBurst(loginDialog,loginCleanup);
        graph.io.execute(()->{
            try{
                JSONObject qr=provider.createQr();String key=qr.optString("key"),url=qr.optString("url");if(key.isEmpty()||url.isEmpty())throw new IllegalStateException("没有获取到登录二维码");
                Bitmap bitmap=makeQr(url);main.post(()->{if(destroyed||!loginState.isCurrent(generation)){bitmap.recycle();return;}loginKey=key;loginBitmap=bitmap;ownedLoginBitmap[0]=bitmap;loginDeadline=System.currentTimeMillis()+180000;image.setImageBitmap(bitmap);loginStatus.setText("等待扫码确认");main.postDelayed(loginPoll,1800);});
            }catch(Exception e){final String failure=safe(e);main.post(()->{if(!destroyed&&loginState.isCurrent(generation))loginStatus.setText(failure+"\n可关闭后重试。");});}
        });
    }
    private void pollLogin() {
        if(!resumed||destroyed||activeLogin==null||loginKey==null)return;
        if(System.currentTimeMillis()>loginDeadline){loginStatus.setText("二维码已过期，请关闭后重试");return;}
        final int generation=loginState.generation();if(!loginState.start(generation))return;
        final MusicProvider provider=activeLogin;final String key=loginKey;
        graph.io.execute(()->{JSONObject response=null;String error=null;try{response=provider.pollQr(key);}catch(Exception e){error=safe(e);}final JSONObject result=response;final String failure=error;
            main.post(()->{if(!loginState.finish(generation)||destroyed)return;
                if(failure!=null){loginStatus.setText(failure);return;}
                String state=result.optString("status","waiting");
                if(state.equals("authorized")){accountNames.put(provider.id(),result.optString("displayName","已登录"));toast(provider.label()+"登录成功");loginDialog.dismiss();if(accountsDialog!=null&&accountsDialog.isShowing())showAccounts();}
                else if(state.equals("expired"))loginStatus.setText("二维码已过期，请关闭后重试");
                else{loginStatus.setText(state.equals("confirm")?"请在官方 App 中确认登录":"等待扫码确认");main.postDelayed(loginPoll,2200);}
            });
        });
    }
    private Bitmap makeQr(String url) throws Exception {
        Map<EncodeHintType,Object> hints=new EnumMap<EncodeHintType,Object>(EncodeHintType.class);hints.put(EncodeHintType.CHARACTER_SET,"UTF-8");hints.put(EncodeHintType.MARGIN,2);
        BitMatrix matrix=new MultiFormatWriter().encode(url,BarcodeFormat.QR_CODE,720,720,hints);int[] pixels=new int[720*720];for(int y=0;y<720;y++)for(int x=0;x<720;x++)pixels[y*720+x]=matrix.get(x,y)?0xff152b25:Color.WHITE;
        return Bitmap.createBitmap(pixels,720,720,Bitmap.Config.ARGB_8888);
    }
    private void saveQr() {
        if(loginBitmap==null){toast("二维码还没有生成");return;}
        if(Build.VERSION.SDK_INT<29){toast("请截图保存二维码，再到官方 App 从相册识别");return;}
        Uri created=null;
        try{
            ContentValues values=new ContentValues();values.put(MediaStore.Images.Media.DISPLAY_NAME,"双源音乐登录-"+System.currentTimeMillis()+".png");values.put(MediaStore.Images.Media.MIME_TYPE,"image/png");values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/双源音乐");values.put(MediaStore.Images.Media.IS_PENDING,1);
            created=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);if(created==null)throw new IllegalStateException("相册暂时不可写入");
            try(OutputStream stream=getContentResolver().openOutputStream(created)){if(stream==null||!loginBitmap.compress(Bitmap.CompressFormat.PNG,100,stream))throw new IllegalStateException("二维码保存失败");}
            ContentValues done=new ContentValues();done.put(MediaStore.Images.Media.IS_PENDING,0);getContentResolver().update(created,done,null,null);toast("二维码已保存到相册");
        }catch(Exception e){if(created!=null)getContentResolver().delete(created,null,null);toast(safe(e));}
    }
    private void openOfficial(MusicProvider provider) {
        String packageName=provider.id().equals("netease")?"com.netease.cloudmusic":"com.kugou.android.lite";
        Intent intent=getPackageManager().getLaunchIntentForPackage(packageName);if(intent==null){toast("请先安装"+provider.label()+"官方 App");return;}startActivity(intent);
    }

    private boolean isFavorite(JSONObject track) { for(int i=0;i<favorites.length();i++)if(identity(track).equals(identity(favorites.optJSONObject(i))))return true;return false; }
    private void toggleFavorite(JSONObject track) {
        JSONArray next=new JSONArray();boolean removed=false;
        for(int i=0;i<favorites.length();i++){JSONObject item=favorites.optJSONObject(i);if(identity(track).equals(identity(item))){removed=true;continue;}if(item!=null)next.put(item);}
        if(!removed)next.put(track);favorites=next;library.edit().putString("favorites",favorites.toString()).apply();toast(removed?"已移出收藏":"已加入收藏");requestLibraryIndex(100);
    }
    private String identity(JSONObject track){return track==null?"":track.optString("provider")+":"+track.optString("id");}
    private String safe(Exception failure) {String message=failure.getMessage();if(message==null||message.trim().isEmpty())return "连接暂时失败，请稍后重试";message=message.replaceAll("https?://[^\\s]+","[地址已隐藏]").replaceAll("(?i)(token|cookie|authorization|MUSIC_U|__csrf|encSecKey|params)\\s*[=:]\\s*[^\\s,;]+","$1=[已隐藏]");return message.length()>170?message.substring(0,170)+"…":message;}
    private String time(long value){long seconds=Math.max(0,value)/1000;return (seconds/60)+":"+String.format(java.util.Locale.ROOT,"%02d",seconds%60);}
    private void attachActivityBurstOverlay(){
        ViewGroup content=findViewById(android.R.id.content);if(content==null||clickBurstOverlay==null)return;
        android.view.ViewParent parent=clickBurstOverlay.getParent();if(parent instanceof ViewGroup&&parent!=content)((ViewGroup)parent).removeView(clickBurstOverlay);
        if(clickBurstOverlay.getParent()==null)content.addView(clickBurstOverlay,new ViewGroup.LayoutParams(-1,-1));
        clickBurstOverlay.bringToFront();
    }
    private void burstActivityFromScreen(final float rawX,final float rawY,final int variant){
        final ClickBurstOverlay overlay=clickBurstOverlay;if(overlay==null||destroyed)return;
        Runnable paint=()->{if(destroyed||!overlay.isAttachedToWindow()||overlay.getWidth()<=0||overlay.getHeight()<=0)return;int[] location=new int[2];overlay.getLocationOnScreen(location);overlay.burst(rawX-location[0],rawY-location[1],variant);};
        if(overlay.isAttachedToWindow()&&overlay.getWidth()>0&&overlay.getHeight()>0)paint.run();else overlay.post(paint);
    }
    private void burstAboveDialogs(ClickBurstHostLayout source,float rawX,float rawY,int variant){
        for(int i=dialogBurstHosts.size()-1;i>=0;i--)if(!dialogBurstHosts.get(i).isAttachedToWindow())dialogBurstHosts.remove(i);
        if(!dialogBurstHosts.isEmpty()){dialogBurstHosts.get(dialogBurstHosts.size()-1).burstFromScreen(rawX,rawY,variant);return;}
        burstActivityFromScreen(rawX,rawY,variant);
    }
    private void installDialogBurst(AlertDialog dialog){installDialogBurst(dialog,null);}
    private void installDialogBurst(AlertDialog dialog,android.content.DialogInterface.OnDismissListener cleanup){
        if(dialog==null||dialog.getWindow()==null)return;View decorView=dialog.getWindow().getDecorView();if(!(decorView instanceof ViewGroup))return;ViewGroup decor=(ViewGroup)decorView;
        View root=dialog.getWindow().findViewById(android.R.id.content);if(root==null)return;while(root.getParent() instanceof View&&root.getParent()!=decor)root=(View)root.getParent();if(root instanceof ClickBurstHostLayout)return;if(root.getParent()!=decor)return;
        int index=decor.indexOfChild(root);ViewGroup.LayoutParams original=root.getLayoutParams();decor.removeViewAt(index);ClickBurstHostLayout host=new ClickBurstHostLayout(this,root,()->!resumed||seeking||!burstBlockedByScrolling.isEmpty()||touchExplorationEnabled(),this::burstAboveDialogs);host.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){@Override public void onViewAttachedToWindow(View view){}@Override public void onViewDetachedFromWindow(View view){dialogBurstHosts.remove(host);}});if(original==null)original=new ViewGroup.LayoutParams(-1,-1);decor.addView(host,index,original);dialogBurstHosts.add(host);dialog.setOnDismissListener(d->{dialogBurstHosts.remove(host);host.clearEffects();if(cleanup!=null)cleanup.onDismiss(d);});
    }
    private AlertDialog showBurstDialog(AlertDialog.Builder builder){AlertDialog dialog=builder.create();dialog.show();installDialogBurst(dialog);return dialog;}
    private void guardClickBurstsDuringScroll(final ListView list){
        list.setOnScrollListener(new android.widget.AbsListView.OnScrollListener(){@Override public void onScrollStateChanged(android.widget.AbsListView view,int state){if(state==SCROLL_STATE_IDLE)burstBlockedByScrolling.remove(list);else burstBlockedByScrolling.add(list);}@Override public void onScroll(android.widget.AbsListView view,int first,int count,int total){}});
        list.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){@Override public void onViewAttachedToWindow(View view){}@Override public void onViewDetachedFromWindow(View view){burstBlockedByScrolling.remove(list);}});
    }
    private boolean touchExplorationEnabled(){Object service=getSystemService(ACCESSIBILITY_SERVICE);return service instanceof android.view.accessibility.AccessibilityManager&&((android.view.accessibility.AccessibilityManager)service).isTouchExplorationEnabled();}
    private void toast(String message){Toast.makeText(this,message,Toast.LENGTH_LONG).show();}
    private int dp(float value){return (int)(value*getResources().getDisplayMetrics().density+0.5f);}
    private LinearLayout column(){LinearLayout view=new LinearLayout(this);view.setOrientation(LinearLayout.VERTICAL);return view;}
    private LinearLayout row(){LinearLayout view=new LinearLayout(this);view.setOrientation(LinearLayout.HORIZONTAL);view.setGravity(Gravity.CENTER_VERTICAL);return view;}
    private TextView text(String value,int size,int color,boolean bold){TextView view=new TextView(this);view.setText(value);view.setTextSize(size);view.setTextColor(color);view.setIncludeFontPadding(false);if(bold)view.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return view;}
    private MusicIconView icon(String symbol,int color,String description,View.OnClickListener listener){MusicIconView view=new MusicIconView(this,symbol,color);view.setContentDescription(description);view.setOnClickListener(listener);return view;}
    private Button button(String label,int color,int background,View.OnClickListener listener){Button view=new Button(this);view.setText(label);view.setAllCaps(false);view.setTextSize(12);view.setTextColor(color);view.setMinWidth(0);view.setMinimumWidth(0);view.setMinHeight(dp(44));view.setPadding(dp(13),dp(5),dp(13),dp(5));view.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(HarborTheme.withAlpha(color,28)),surface(background,15,HarborTheme.withAlpha(background==Color.TRANSPARENT?HarborTheme.LINE:background,90)),null));view.setOnClickListener(listener);return view;}
    private GradientDrawable round(int color,int radius){GradientDrawable drawable=new GradientDrawable();drawable.setColor(color);drawable.setCornerRadius(dp(radius));return drawable;}
    private GradientDrawable surface(int color,int radius,int strokeColor){GradientDrawable drawable=round(color,radius);if(Color.alpha(strokeColor)>0)drawable.setStroke(Math.max(1,dp(1)),strokeColor);return drawable;}
    private ViewOutlineProvider roundedOutline(final int radiusDp){return new ViewOutlineProvider(){@Override public void getOutline(View view,android.graphics.Outline outline){outline.setRoundRect(0,0,view.getWidth(),view.getHeight(),dp(radiusDp));}};}
    private View space(int height){View view=new View(this);view.setLayoutParams(new LinearLayout.LayoutParams(1,dp(height)));return view;}
    private View spaceHorizontal(int width){View view=new View(this);view.setLayoutParams(new LinearLayout.LayoutParams(dp(width),1));return view;}
}
