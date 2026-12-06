package app.dualmusic.providers;

import app.dualmusic.core.HttpTransport;
import app.dualmusic.core.MusicProvider;
import app.dualmusic.core.MediaSourcePolicy;
import app.dualmusic.core.PlaybackPolicy;
import app.dualmusic.core.SessionStore;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.spec.X509EncodedKeySpec;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.Clock;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONObject;

/** Independent Concept client; protocol adapted from MakcRe/KuGouMusicApi,
 * MIT, Copyright (c) 2023 MakcRe. Daily benefits use explicit requests or observed
 * real Concept playback; no synthetic listening or verification bypass. */
public final class KugouConceptClient implements MusicProvider {
    private static final String ID="kugou-concept", GATEWAY="https://gateway.kugou.com", LOGIN="https://login-user.kugou.com";
    private static final String APP_ID="3116", CLIENT_VERSION="11440";
    private static final String BENEFITS_NAMESPACE="kugou-concept-benefits";
    private static final ZoneId BENEFITS_ZONE=ZoneId.of("Asia/Shanghai");
    private static final String LITE_SIGN_SALT="LnT6xpN3khm36zse0QzvmgTZ3waWdRSA";
    private static final String WEB_SIGN_SALT="NVPh5oo715z5DIWAeQlhMDsWXXQV4hwt";
    private static final String LITE_TRACK_SALT="185672dd44712f60bb1736df5a377e82";
    private static final String LITE_RSA_PUBLIC_KEY="MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDECi0Np2UR87scwrvTr72L6oO01rBbbBPriSDFPxr3Z5syug0O24QyQO8bg27+0+4kBzTBTBOZ/WWU0WryL1JSXRTXLgFVxtzIY41Pe7lPOgsfTCn5kZcvKhYKJesKnnJDNr5/abvTGf+rHG3YRwsCHcQ08/q6ifSioBszvb3QiwIDAQAB";
    private final SessionStore sessions;
    private final HttpTransport transport;
    private final Clock clock;
    private final Object sessionLock=new Object();
    private long sessionEpoch;
    private final Object cloudIndexLock=new Object();
    private final List<JSONObject> cloudFiles=new ArrayList<>();
    private long cloudEpoch=-1,cloudIndexTime,cloudRetryAfter;
    private int cloudNextPage=1;
    private long authGeneration;
    private long strictAuthGeneration;
    private boolean dailyVipClaimInFlight;
    private String pendingQrKey;
    private long likedGeneration;
    private final LinkedHashMap<String,LikedCursor> likedCursors=new LinkedHashMap<>();
    public KugouConceptClient(SessionStore sessions,HttpTransport transport) {
        this(sessions,transport,Clock.systemUTC());
    }
    KugouConceptClient(SessionStore sessions,HttpTransport transport,Clock clock) {
        if(sessions==null||transport==null||clock==null)throw new IllegalArgumentException("会话、网络与时钟实现不能为空");
        this.sessions=sessions;this.transport=transport;this.clock=clock;
    }
    @Override public String id(){return ID;}
    @Override public String label(){return "酷狗概念版";}
    @Override public JSONObject lyrics(JSONObject track) throws Exception {return new KugouLyricsClient(transport).lyrics(track);}

    @Override public JSONArray search(String query) throws Exception {
        JSONArray result=new JSONArray();
        if(query==null||query.trim().isEmpty())return result;
        long epoch=accountEpoch();ensureDeviceRegistration(epoch);
        Map<String,String> p=params(epoch);
        p.put("keyword",query.trim());p.put("page","1");p.put("pagesize","30");
        p.put("platform","AndroidFilter");p.put("iscorrection","1");p.put("privilegefilter","0");
        p.put("area_code","1");p.put("dopicfull","1");
        // Young search uses its own version marker, while appid remains Concept 3116.
        p.put("clientver","201");
        JSONObject response=request("GET",GATEWAY,"/v2/search/song",p,null,false,"complexsearch.kugou.com");
        checkCurrent(epoch);
        JSONObject data=response.optJSONObject("data");
        JSONArray list=data==null?null:data.optJSONArray("lists");
        if(list==null&&data!=null)list=data.optJSONArray("info");
        if(list==null)return result;
        for(int i=0;i<list.length();i++){
            JSONObject s=list.optJSONObject(i);if(s==null)continue;
            String hash=text(s,"FileHash","hash","Hash").toLowerCase(Locale.ROOT);if(hash.isEmpty())continue;
            result.put(normalizeTrack(s,false));
        }
        return result;
    }

    /** Account-scoped read-only cloud library; cursors contain no session material. */
    @Override public JSONObject likedSongsPage(String cursor,int limit) throws Exception {
        requireMediaRequestActive();
        final long epoch=accountEpoch();
        int pageSize=Math.max(1,Math.min(limit<=0?100:limit,100));
        if(cursor==null||cursor.isEmpty()) {
            final long generation;
            synchronized(sessionLock){checkCurrentLocked(epoch);generation=++likedGeneration;likedCursors.clear();}
            ensureDeviceRegistration(epoch);
            JSONArray choices=new JSONArray();java.util.HashSet<String> seenLists=new java.util.HashSet<>();String defaultLiked="";int defaultCount=0;
            long expected=-1;
            for(int page=1;page<=100;page++) {
                checkLikedCurrent(epoch,generation);
                Map<String,String> p=params(epoch);p.put("plat","1");
                JSONObject body=new JSONObject().put("userid",p.get("userid")).put("token",p.get("token"))
                        .put("total_ver",979).put("type",2).put("page",page).put("pagesize",100);
                JSONObject reply=request("POST",GATEWAY,"/v7/get_all_list",p,body.toString(),false,"cloudlist.service.kugou.com");
                checkLikedCurrent(epoch,generation);
                JSONObject data=reply.optJSONObject("data");JSONArray lists=listArray(data,"info","lists","list");
                if(lists==null)throw new Exception("酷狗概念版未返回可识别的账户歌单，请稍后重试");
                expected=totalOf(data,expected,"list_count","total","count");int added=0;
                for(int i=0;i<lists.length();i++) {
                    JSONObject item=lists.optJSONObject(i);if(item==null)continue;
                    String listId=text(item,"listid","list_id");
                    if(!listId.matches("[0-9]{1,18}")||!seenLists.add(listId))continue;
                    String name=stripMarkup(text(item,"name","listname","list_name"));if(name.isEmpty())name="我的歌单";
                    int type=(int)number(item,"type");
                    long total=totalOf(item,-1,"count","total","song_count","songcount");
                    String next=saveLikedCursor(new LikedCursor(epoch,generation,listId,name,type,1,pageSize,total));
                    choices.put(new JSONObject().put("name",name).put("cursor",next).put("total",total));added++;
                    // Observed Concept account response: is_def=1 is a different
                    // default list; is_def=2/type=0 uniquely marks liked songs.
                    if(item.optInt("is_def",-1)==2&&type==0){defaultLiked=next;defaultCount++;}
                }
                if((expected>=0&&seenLists.size()>=expected)||lists.length()<100)break;
                if(added==0||page==100)throw new Exception("酷狗概念版歌单分页未完整返回，请重新刷新");
            }
            checkLikedCurrent(epoch,generation);
            if(defaultCount==1)return likedSongsPage(defaultLiked,pageSize);
            JSONObject result=likedPage("","",new JSONArray(),0,"",false);
            // No listid or array position is treated as proof of a default liked list.
            if(choices.length()>0)result.put("choices",choices);
            return result;
        }
        final LikedCursor selected;
        synchronized(sessionLock) {
            selected=likedCursors.get(cursor);
            if(selected==null||selected.epoch!=epoch||selected.generation!=likedGeneration)throw new Exception("酷狗概念版歌单游标已失效，请重新刷新");
            if(pageSize!=selected.pageSize)throw new Exception("酷狗概念版歌单分页大小已改变，请重新刷新");
        }
        Map<String,String> p=params(epoch);
        JSONObject body=new JSONObject().put("listid",selected.listId).put("userid",p.get("userid")).put("token",p.get("token"))
                .put("type",selected.type).put("page",selected.page).put("pagesize",selected.pageSize)
                .put("area_code",1).put("allplatform",1).put("show_cover",1);
        if(!selected.snap.isEmpty())body.put("snap",selected.snap);
        if(!selected.upstreamCursor.isEmpty())body.put("cursor",selected.upstreamCursor);
        JSONObject reply=request("POST",GATEWAY,"/v4/get_list_all_file_v3",p,body.toString(),false,"cloudlist.service.kugou.com");
        checkLikedCurrent(epoch,selected.generation);
        JSONObject data=reply.optJSONObject("data");JSONArray entries=listArray(data,"info","files","fileinfo","list");
        if(entries==null)throw new Exception("酷狗概念版未返回可识别的歌单歌曲，请重新刷新");
        long listVersion=totalOf(data,-1,"list_ver");
        if(selected.listVersion>=0&&listVersion>=0&&selected.listVersion!=listVersion)throw new Exception("酷狗概念版歌单已变化，请重新刷新以保持完整顺序");
        long total=totalOf(data,selected.total,"count","total","song_count","songcount");
        JSONArray tracks=new JSONArray();StringBuilder fingerprint=new StringBuilder();
        for(int i=0;i<entries.length();i++) {
            JSONObject song=entries.optJSONObject(i);
            if(song==null)throw new Exception("酷狗概念版歌单歌曲数据不完整，请重新刷新");
            JSONObject normalized=normalizeTrack(song,true);tracks.put(normalized);
            fingerprint.append(text(song,"fileid","id")).append(':').append(normalized.optString("id")).append(';');
        }
        boolean needsMetadata=false;for(int i=0;i<tracks.length();i++)if(tracks.getJSONObject(i).optBoolean("qualityNeedsRefresh")){needsMetadata=true;break;}
        if(needsMetadata)enrichResources(tracks,epoch);
        checkLikedCurrent(epoch,selected.generation);
        long loaded=(selected.page-1L)*selected.pageSize+entries.length();
        boolean more=total>=0?loaded<total:entries.length()==selected.pageSize;
        if(more&&entries.length()==0)throw new Exception("酷狗概念版歌单分页提前结束，请重新刷新");
        String next="";
        synchronized(sessionLock) {
            checkLikedCurrentLocked(epoch,selected.generation);
            String pageFingerprint=md5(fingerprint.toString());
            if(entries.length()>0&&selected.seenPages.contains(pageFingerprint))throw new Exception("酷狗概念版重复返回同一歌单页，请重新刷新");
            if(more) {
                LikedCursor following=new LikedCursor(epoch,selected.generation,selected.listId,selected.name,selected.type,selected.page+1,selected.pageSize,total);
                following.snap=boundedCursorValue(data,"snap",selected.snap);following.upstreamCursor=boundedCursorValue(data,"cursor",selected.upstreamCursor);following.listVersion=listVersion;
                following.seenPages.addAll(selected.seenPages);following.seenPages.add(pageFingerprint);next=saveLikedCursor(following);
            }
        }
        return likedPage(selected.listId,selected.name,tracks,total,next,more);
    }

    private JSONObject likedPage(String id,String name,JSONArray tracks,long total,String next,boolean more) throws Exception {
        return new JSONObject().put("provider",ID).put("libraryId",id).put("libraryName",name).put("tracks",tracks)
                .put("total",total).put("nextCursor",next).put("hasMore",more);
    }
    private String saveLikedCursor(LikedCursor page) throws Exception {
        synchronized(sessionLock) {
            checkLikedCurrentLocked(page.epoch,page.generation);String token=UUID.randomUUID().toString();likedCursors.put(token,page);
            while(likedCursors.size()>1024)likedCursors.remove(likedCursors.keySet().iterator().next());return token;
        }
    }
    private void checkLikedCurrent(long epoch,long generation) throws Exception {requireMediaRequestActive();synchronized(sessionLock){checkLikedCurrentLocked(epoch,generation);}}
    private void checkLikedCurrentLocked(long epoch,long generation) throws Exception {
        checkCurrentLocked(epoch);if(generation!=likedGeneration)throw new Exception("酷狗概念版歌单读取已取消，请重新刷新");
    }
    private static final class LikedCursor {
        final long epoch,generation,total;final String listId,name;final int type,page,pageSize;
        String snap="",upstreamCursor="";long listVersion=-1;
        final java.util.HashSet<String> seenPages=new java.util.HashSet<>();
        LikedCursor(long epoch,long generation,String listId,String name,int type,int page,int pageSize,long total){this.epoch=epoch;this.generation=generation;this.listId=listId;this.name=name;this.type=type;this.page=page;this.pageSize=pageSize;this.total=total;}
    }
    private static String boundedCursorValue(JSONObject data,String key,String fallback) throws Exception {
        if(data==null||!data.has(key)||data.isNull(key))return fallback;Object value=data.opt(key);
        if(!(value instanceof String)||((String)value).length()>8192)throw new Exception("酷狗概念版歌单分页信息无法识别，请重新刷新");return (String)value;
    }
    private static JSONArray listArray(JSONObject data,String...keys) {
        if(data==null)return null;for(String key:keys){JSONArray values=data.optJSONArray(key);if(values!=null)return values;}return null;
    }
    private static long totalOf(JSONObject data,long fallback,String...keys) {
        if(data==null)return fallback;for(String key:keys)if(data.has(key)&&!data.isNull(key)){try{long value=Long.parseLong(String.valueOf(data.opt(key)));if(value>=0)return value;}catch(Exception ignored){}}return fallback;
    }
    private JSONObject normalizeTrack(JSONObject song,boolean library) throws Exception {
        String hash=text(song,"FileHash","hash","Hash").toLowerCase(Locale.ROOT);
        JSONObject track=new JSONObject().put("provider",ID).put("id",hash).put("hash",hash);
        String name=stripMarkup(text(song,"SongName","songname","songName","FileName","filename","name"));
        track.put("title",name.isEmpty()?"暂不可用的歌曲":name);
        String artist=stripMarkup(text(song,"SingerName","singername","singerName"));
        JSONArray singers=song.optJSONArray("singerinfo");if(artist.isEmpty()&&singers!=null){StringBuilder names=new StringBuilder();for(int i=0;i<singers.length();i++){JSONObject singer=singers.optJSONObject(i);if(singer!=null){String singerName=text(singer,"name","singername");if(!singerName.isEmpty()){if(names.length()>0)names.append(" / ");names.append(singerName);}}}artist=names.toString();}
        String album=stripMarkup(text(song,"AlbumName","album_name","albumName","albumname"));JSONObject albumInfo=song.optJSONObject("albuminfo");if(album.isEmpty()&&albumInfo!=null)album=stripMarkup(text(albumInfo,"name"));
        track.put("artist",artist).put("album",album);
        long duration=number(song,"durationMs");
        if(duration<=0){long raw=number(song,"timelen","timelength");if(raw>0)duration=library?libraryDurationMs(song,raw):raw;}
        if(duration<=0){long seconds=number(song,"Duration","duration");duration=seconds>0?seconds*1000L:0;}
        track.put("durationMs",duration>0?duration:JSONObject.NULL).put("artwork",text(song,"Image","img","sizable_cover","cover").replace("{size}","400"));
        track.put("albumId",text(song,"AlbumID","AlbumId","album_id")).put("albumAudioId",text(song,"MixSongID","mixsongid","album_audio_id"));
        String res=text(song,"ResFileHash","RESFileHash","res_hash"),sq=text(song,"SQFileHash","sqhash","sq_hash"),hq=text(song,"HQFileHash","hqhash","hq_hash");
        if(library){if(!res.matches("(?i)[a-f0-9]{32}"))res="";if(!sq.matches("(?i)[a-f0-9]{32}"))sq="";if(!hq.matches("(?i)[a-f0-9]{32}"))hq="";}
        if(!res.isEmpty())track.put("highHash",res);if(!sq.isEmpty())track.put("flacHash",sq);if(!hq.isEmpty())track.put("320Hash",hq);
        String maximum=!res.isEmpty()?"high":!sq.isEmpty()?"flac":!hq.isEmpty()?"320":library?"":"128";
        track.put("maxQuality",maximum);if(library&&maximum.isEmpty())track.put("qualityNeedsRefresh",true);
        if(!hash.matches("[a-f0-9]{32}"))track.put("unavailable",true);
        for(String field:new String[]{"version","versionName","versionType"}){
            Object value=song.opt(field);
            if(value instanceof String&&!((String)value).trim().isEmpty())track.put(field,value);
        }
        return track;
    }
    private static long libraryDurationMs(JSONObject song,long raw) {
        // The real cloud-list response mixes seconds and milliseconds in the
        // same timelen field. Cross-check size/bitrate before choosing units.
        long size=number(song,"size","filesize"),rate=number(song,"bitrate","bit_rate");if(rate>0&&rate<10000)rate*=1000L;
        if(size>0&&rate>0){double estimate=size*8000.0/rate;double msRatio=raw/estimate,secondsRatio=raw*1000.0/estimate;
            boolean milliseconds=msRatio>=0.2&&msRatio<=5,seconds=secondsRatio>=0.2&&secondsRatio<=5;
            if(milliseconds!=seconds)return seconds?raw*1000L:raw;
        }
        return raw<10000?raw*1000L:raw;
    }
    private void enrichResources(JSONArray tracks,long epoch) throws Exception {
        JSONArray resources=new JSONArray();
        for(int i=0;i<tracks.length();i++){JSONObject track=tracks.getJSONObject(i);if(track.optBoolean("qualityNeedsRefresh")&&!track.optBoolean("unavailable"))resources.put(new JSONObject().put("type","audio").put("page_id",0).put("hash",track.getString("hash")).put("album_id",track.optString("albumId","0")));}
        if(resources.length()==0)return;
        Map<String,String> p=params(epoch);JSONObject body=new JSONObject().put("appid",Integer.parseInt(APP_ID)).put("clientver",Integer.parseInt(CLIENT_VERSION))
                .put("area_code",1).put("behavior","play").put("need_hash_offset",1).put("relate",1).put("support_verify",1).put("resource",resources)
                .put("qualities",new JSONArray().put("128").put("320").put("flac").put("high"));
        JSONObject response=request("POST",GATEWAY,"/v2/get_res_privilege/lite",p,body.toString(),false,"media.store.kugou.com");checkCurrent(epoch);
        JSONArray data=response.optJSONArray("data");if(data==null)throw new Exception("酷狗概念版未返回歌曲音质资料，请稍后重试");
        for(int i=0;i<tracks.length();i++) {
            JSONObject track=tracks.getJSONObject(i);if(!track.optBoolean("qualityNeedsRefresh"))continue;
            JSONObject resource=null;for(int j=0;j<data.length();j++){JSONObject item=data.optJSONObject(j);if(item!=null&&track.optString("hash").equalsIgnoreCase(text(item,"hash"))){resource=item;break;}}
            if(resource==null)continue;JSONArray related=resource.optJSONArray("relate_goods");if(related==null)related=new JSONArray();
            // Concept's need_ogg=1 can return the separately published OGG
            // 320 resource. Keep both proofs: it is not the MP3 320 hash.
            JSONObject trans=resource.optJSONObject("trans_param");String ogg320=trans==null?"":text(trans,"ogg_320_hash").toLowerCase(Locale.ROOT);
            boolean validOgg320=ogg320.matches("[a-f0-9]{32}");if(validOgg320)track.put("ogg320Hash",ogg320);
            String maximum=validOgg320?"320":"";int rank=validOgg320?1:-1;
            for(int j=0;j<related.length();j++){JSONObject item=related.optJSONObject(j);if(item==null)continue;String grade=text(item,"quality"),hash=text(item,"hash").toLowerCase(Locale.ROOT);int n=Arrays.asList("128","320","flac","high").indexOf(grade);if(n<0||!hash.matches("[a-f0-9]{32}"))continue;if(n>0)track.put(grade.equals("high")?"highHash":grade.equals("flac")?"flacHash":"320Hash",hash);if(n>rank){rank=n;maximum=grade;}}
            if(!maximum.isEmpty()){track.put("maxQuality",maximum);track.remove("qualityNeedsRefresh");}
        }
    }

    @Override public JSONObject createQr() throws Exception {
        final long epoch;
        synchronized(sessionLock){epoch=++sessionEpoch;pendingQrKey=null;likedCursors.clear();likedGeneration++;}
        Map<String,String> p=params(epoch);
        // 1001 is the QR issuer, not the account platform. QR text and polling use 3116.
        p.put("appid","1001");p.put("type","1");p.put("plat","4");p.put("srcappid","2919");
        p.put("qrcode_txt","https://h5.kugou.com/apps/loginQRCode/html/index.html?appid=3116&");
        JSONObject response=request("GET",LOGIN,"/v2/qrcode",p,null,true,null);
        JSONObject data=response.optJSONObject("data");String key=data==null?"":text(data,"qrcode","key");
        if(key.isEmpty())throw new Exception("酷狗概念版没有返回二维码，请稍后重试");
        synchronized(sessionLock){checkCurrentLocked(epoch);pendingQrKey=key;}
        JSONObject result=new JSONObject();result.put("key",key);
        result.put("url","https://h5.kugou.com/apps/loginQRCode/html/index.html?qrcode="+enc(key));return result;
    }

    @Override public JSONObject pollQr(String key) throws Exception {
        if(key==null||key.isEmpty()||key.length()>2048)throw new Exception("二维码已失效，请重新生成");
        final long epoch;
        synchronized(sessionLock){epoch=sessionEpoch;checkPendingLocked(epoch,key);}
        Map<String,String> p=params(epoch);p.put("plat","4");p.put("srcappid","2919");p.put("qrcode",key);p.put("dev",p.get("mid"));
        JSONObject response=request("GET",LOGIN,"/v2/get_userinfo_qrcode",p,null,true,null);
        JSONObject data=response.optJSONObject("data");if(data==null)throw new Exception("酷狗概念版扫码状态缺失");
        int status=data.optInt("status",-1);JSONObject result=new JSONObject();String state;
        // Validation and every session write share the logout/cancellation lock.
        // No network operation runs while holding this lock.
        synchronized(sessionLock){
        checkPendingLocked(epoch,key);
        switch(status){
            case 0:pendingQrKey=null;sessionEpoch++;likedCursors.clear();likedGeneration++;state="expired";break;case 1:state="waiting";break;case 2:state="confirm";break;
            case 4:
                String token=text(data,"token"),userid=text(data,"userid","user_id");
                if(token.isEmpty()||userid.isEmpty()||"0".equals(userid))throw new Exception("酷狗概念版授权未返回完整会话");
                sessionEpoch++;pendingQrKey=null;likedCursors.clear();likedGeneration++;
                String installationId=p.get("mid");sessions.clear(ID);sessions.put(ID,"mid",installationId);
                sessions.put(ID,"token",token);sessions.put(ID,"userid",userid);
                for(String name:new String[]{"vip_type","vip_token","dfid"})if(data.has(name)&&!data.isNull(name))sessions.put(ID,name,String.valueOf(data.get(name)));
                String name=text(data,"nickname","nick_name","username");sessions.put(ID,"displayName",name);
                if(!name.isEmpty())result.put("displayName",name);state="authorized";break;
            default:throw new Exception("酷狗概念版返回未知扫码状态，请重新生成二维码");
        }
        }
        result.put("status",state);return result;
    }

    @Override public JSONObject account() throws Exception {
        long epoch=accountEpoch(),now=System.currentTimeMillis()/1000L;
        Map<String,String> p=params(epoch);p.put("plat","1");
        JSONObject privatePart=new JSONObject();privatePart.put("token",p.get("token"));privatePart.put("clienttime",now);
        JSONObject body=new JSONObject();
        body.put("visit_time",now);body.put("usertype",1);body.put("p",rsaRaw(privatePart.toString()));body.put("userid",Long.parseLong(p.get("userid")));
        JSONObject response=request("POST",GATEWAY,"/v3/get_my_info",p,body.toString(),false,"usercenter.kugou.com");
        JSONObject data=response.optJSONObject("data");if(data==null)throw new Exception("酷狗概念版未返回账号信息");
        synchronized(sessionLock){
            checkCurrentLocked(epoch);
            JSONObject result=new JSONObject();String name=text(data,"nickname","nick_name","username");if(name.isEmpty())name=value("displayName","");
            result.put("provider",ID);result.put("displayName",name);result.put("userId",p.get("userid"));result.put("loggedIn",true);
            if(data.has("vip_type"))result.put("vipType",data.opt("vip_type"));sessions.put(ID,"displayName",name);return result;
        }
    }

    /** One manual request for today's offered benefit; automatic listening has its own guard. */
    public JSONObject claimTodayVip() throws Exception {
        final long epoch;
        synchronized(sessionLock){
            epoch=accountEpoch();
            if(dailyVipClaimInFlight)throw new Exception("酷狗概念版今日福利正在领取，请稍候");
            dailyVipClaimInFlight=true;
        }
        try{return claimVipForCurrentDay(epoch,benefitsToday(),true);}
        finally{synchronized(sessionLock){dailyVipClaimInFlight=false;}}
    }

    private JSONObject claimVipForCurrentDay(long epoch,String day,boolean cancelPendingAuthorization) throws Exception {
        if(!day.equals(benefitsToday()))throw new Exception("上海日期已变化，请重新播放或手动领取今日福利");
        Map<String,String> p=params(epoch);p.put("source_id","90139");p.put("receive_day",day);
        JSONObject response=dailyVipRequest(true,p,epoch);
        boolean confirmed=confirmDailyVipResponse(response,"领取");
        String localNotice="";
        synchronized(sessionLock){
            checkCurrentLocked(epoch);
            if(confirmed)localNotice=recordConfirmedBenefitLocked(day,cancelPendingAuthorization);
        }
        JSONObject result=new JSONObject();result.put("provider",ID);result.put("date",day);
        result.put("claimStatus",confirmed?"accepted":"unconfirmed");
        String message=confirmed?"服务器已确认今日领取请求成功，是否已到账请刷新权益后播放确认。":"平台未明确确认领取结果，请在酷狗概念版查看今日福利。";
        result.put("message",message+localNotice);
        return result;
    }

    private String recordConfirmedBenefitLocked(String day,boolean cancelPendingAuthorization) throws Exception {
        boolean recordSaved=true,authorizationRefreshed=true;
        try{
            synchronized(sessions){
                String key="accepted_"+benefitAccountKeyLocked(),previous=sessions.get(BENEFITS_NAMESPACE,key);
                if(!benefitDateAtOrAfter(previous,day))sessions.put(BENEFITS_NAMESPACE,key,day);
            }
        }catch(Exception unavailable){recordSaved=false;}
        // Local receipt persistence and derived authorization are independent of the known
        // successful server result. Neither local failure may turn it into a failed claim.
        try{invalidatePlaybackAuthorizationLocked(cancelPendingAuthorization);}
        catch(Exception unavailable){authorizationRefreshed=false;}
        String notice="";
        if(!recordSaved)notice+="本地福利记录未能保存，请勿因状态未更新而反复领取。";
        if(!authorizationRefreshed)notice+="本地播放授权未能刷新，请稍后手动刷新权益。";
        return notice;
    }

    /** Captured when this account's actual audio starts; not an account identifier or token. */
    public long captureListeningSession() throws Exception {return accountEpoch();}

    /** Purely local, account-scoped status. This never reports listening or requests a reward. */
    public JSONObject automaticVipStatus() throws Exception {
        synchronized(sessionLock){
            accountEpoch();String day=benefitsToday(),accountKey=benefitAccountKeyLocked();
            synchronized(sessions){
                String accepted=sessions.get(BENEFITS_NAMESPACE,"accepted_"+accountKey);
                if(day.equals(accepted)){
                    // Only a new, explicit successful report receipt identifies the automatic
                    // listening flow. Older failed or generic accepted records prove no report.
                    JSONObject receipt=null;try{receipt=readAutomaticStateLocked(accountKey);}catch(Exception ignored){}
                    if(isConfirmedReportReceipt(receipt,day))return confirmedReportResult(day);
                    return automaticResult(day,"accepted","今日领取请求已获服务器确认，会员是否到账以实际播放或官方状态为准。");
                }
                if(benefitDateAtOrAfter(accepted,day))return automaticResult(day,"skipped","本地日期早于已处理的福利日期，已暂停重复自动操作；仍可手动检查权益。");
                JSONObject state=readAutomaticStateLocked(accountKey);
                if(day.equals(state.optString("date"))){
                    if(isConfirmedReportReceipt(state,day))return confirmedReportResult(day);
                    String status=state.optString("status","unconfirmed");
                    if(!Arrays.asList("pending","accepted","unconfirmed","failed","cancelled").contains(status))status="unconfirmed";
                    return automaticResult(day,status,automaticStatusMessage(status));
                }
                if(benefitDateAtOrAfter(state.optString("date"),day))return automaticResult(day,"skipped","本地日期早于已处理的福利日期，已暂停重复自动操作；仍可手动检查权益。");
            }
            return automaticResult(day,"waiting","等待酷狗概念版实际播放满一秒后自动尝试今日福利。");
        }
    }

    /** Called only after a real Concept MediaPlayer has advanced for the observed duration. */
    public JSONObject processAutomaticListening(JSONObject actualTrack,long observedRealPlayMs,long expectedSession,String observedDay,BooleanSupplier enabled) throws Exception {
        if(enabled==null)throw new Exception("无法确认自动福利设置");
        if(actualTrack==null||!ID.equals(actualTrack.optString("provider")))throw new Exception("听歌福利需要实际播放酷狗概念版歌曲");
        if(observedRealPlayMs<1000)throw new Exception("尚未观察到一秒有效播放，请继续听歌");
        Object rawId=actualTrack.opt("albumAudioId");String mixsongid=rawId==null?"":String.valueOf(rawId);
        if(!(rawId instanceof String)&&!(rawId instanceof Number)||!mixsongid.matches("[1-9][0-9]{0,18}"))throw new Exception("当前歌曲缺少可确认的酷狗曲目标识");
        final long audioId;try{audioId=Long.parseLong(mixsongid);}catch(NumberFormatException invalid){throw new Exception("当前酷狗曲目标识超出支持范围");}
        final long epoch;final String day,accountKey;
        synchronized(sessionLock){
            epoch=accountEpoch();checkCurrentLocked(expectedSession);
            day=benefitsToday();accountKey=benefitAccountKeyLocked();
            if(!day.equals(observedDay))return automaticResult(day,"skipped","听歌观测日期已变化，等待今日新的实际播放。");
            if(!enabled.getAsBoolean())return automaticResult(day,"cancelled",automaticStatusMessage("cancelled"));
            if(dailyVipClaimInFlight)throw new Exception("酷狗概念版今日福利正在处理，请稍候");
            synchronized(sessions){
                String accepted=sessions.get(BENEFITS_NAMESPACE,"accepted_"+accountKey);
                if(benefitDateAtOrAfter(accepted,day))
                    return automaticResult(day,"skipped",day.equals(accepted)?"今日领取请求已经确认，已跳过自动上报和重复领取。":"本地日期早于已处理的福利日期，已跳过重复自动操作。");
                String attempted=readAutomaticStateLocked(accountKey).optString("date");
                if(benefitDateAtOrAfter(attempted,day))
                    return automaticResult(day,"skipped",day.equals(attempted)?"今日已自动尝试过一次；如未到账，可手动重试领取。":"本地日期早于已处理的福利日期，已跳过重复自动操作。");
                // A committed marker precedes every network request, including after process restart.
                sessions.put(BENEFITS_NAMESPACE,"auto_"+accountKey,automaticResult(day,"pending",automaticStatusMessage("pending")).toString());
            }
            dailyVipClaimInFlight=true;
        }
        try{
            JSONObject result;
            if(!enabled.getAsBoolean())result=automaticResult(day,"cancelled",automaticStatusMessage("cancelled"));
            else{
                JSONObject reportBody=new JSONObject();reportBody.put("mixsongid",audioId);
                JSONObject response=benefitRequest("POST",GATEWAY+"/youth/v2/report/listen_song",reportBody.toString(),"application/json; charset=utf-8","听歌上报",params(epoch),epoch);
                boolean reported=confirmDailyVipResponse(response,"听歌上报");
                if(!reported)result=automaticResult(day,"unconfirmed","平台未明确确认本次听歌任务，可在官方概念版查看今日福利条件。");
                else{
                    // In the inspected Concept listening workflow, a successful report is the
                    // completed daily-benefit operation. The separate manual day-claim endpoint
                    // is not a continuation and may reject an already completed listening task.
                    // A setting change or midnight after sending cannot revoke this receipt;
                    // it remains bound to the observed day and never initiates another request.
                    String notice;
                    synchronized(sessionLock){checkCurrentLocked(epoch);notice=recordConfirmedBenefitLocked(day,false);}
                    result=confirmedReportResult(day);result.put("message",result.optString("message")+notice);
                }
            }
            synchronized(sessionLock){
                checkCurrentLocked(epoch);
                try{synchronized(sessions){sessions.put(BENEFITS_NAMESPACE,"auto_"+accountKey,result.toString());}}
                catch(Exception unavailable){
                    if(!"accepted".equals(result.optString("status")))throw unavailable;
                    result.put("message",result.optString("message")+"本地自动操作结果未能保存，今日不会再次自动请求。");
                }
            }
            return result;
        }catch(Exception failure){
            synchronized(sessionLock){
                if(epoch==sessionEpoch){
                    try{synchronized(sessions){sessions.put(BENEFITS_NAMESPACE,"auto_"+accountKey,automaticResult(day,"failed",automaticStatusMessage("failed")).toString());}}
                    catch(Exception storageFailure){/* The initial durable marker still prevents a repeat request. */}
                }
            }
            throw failure;
        }finally{synchronized(sessionLock){dailyVipClaimInFlight=false;}}
    }

    private String benefitsToday(){return LocalDate.now(clock.withZone(BENEFITS_ZONE)).toString();}
    private static boolean benefitDateAtOrAfter(String previous,String day) throws Exception {
        if(previous==null||previous.isEmpty())return false;
        try{return !LocalDate.parse(previous).isBefore(LocalDate.parse(day));}
        catch(Exception malformed){throw new Exception("本地福利日期记录无法确认，请使用手动领取");}
    }
    private String benefitAccountKeyLocked() throws Exception {return md5(value("userid",""));}
    private JSONObject readAutomaticStateLocked(String accountKey) throws Exception {
        String value=sessions.get(BENEFITS_NAMESPACE,"auto_"+accountKey);if(value==null||value.isEmpty())return new JSONObject();
        try{return new JSONObject(value);}catch(Exception malformed){throw new Exception("本地听歌福利记录无法读取，请使用手动领取");}
    }
    private static JSONObject automaticResult(String day,String status,String message) throws Exception {JSONObject result=new JSONObject();result.put("provider",ID);result.put("date",day);result.put("status",status);result.put("message",message);return result;}
    private static boolean isConfirmedReportReceipt(JSONObject receipt,String day){
        return receipt!=null&&day.equals(receipt.optString("date"))&&"accepted".equals(receipt.optString("status"))
                &&"listen_report".equals(receipt.optString("stage"))&&Boolean.TRUE.equals(receipt.opt("reportConfirmed"));
    }
    private static JSONObject confirmedReportResult(String day) throws Exception {
        JSONObject result=automaticResult(day,"accepted","听歌任务已获服务器确认，播放授权已请求刷新；会员有效期以官方状态或实际播放为准。");
        result.put("stage","listen_report");result.put("reportConfirmed",true);return result;
    }
    private static String automaticStatusMessage(String status){
        if("pending".equals(status))return "今日自动福利操作已经启动；若未确认到账，可手动检查或领取。";
        if("accepted".equals(status))return "今日领取请求已获服务器确认，会员是否到账以实际播放或官方状态为准。";
        if("failed".equals(status))return "今日自动福利未获确认，已停止重试；可手动领取或在官方概念版查看条件。";
        if("cancelled".equals(status))return "自动福利已关闭，已停止后续请求；如有需要可手动领取。";
        return "平台未明确确认今日自动福利结果，可手动检查或在官方概念版查看。";
    }

    /** Reads entitlement status; successful refresh invalidates only derived audio authorization. */
    public JSONObject dailyVipStatus() throws Exception {
        long epoch=accountEpoch();Map<String,String> p=params(epoch);
        p.put("busi_type","concept");p.put("opt_product_types","dvip,qvip");p.put("product_type","svip");
        JSONObject response=dailyVipRequest(false,p,epoch);
        boolean confirmed=confirmDailyVipResponse(response,"查询");
        synchronized(sessionLock){checkCurrentLocked(epoch);if(confirmed)invalidatePlaybackAuthorizationLocked();}
        JSONObject result=new JSONObject();result.put("provider",ID);result.put("date",benefitsToday());
        result.put("querySucceeded",confirmed);
        // The public protocol reference specifies the request but no membership-data schema.
        // A successful HTTP/API request alone is not proof of an active VIP entitlement.
        result.put("membershipStatus","unconfirmed");
        result.put("message",confirmed?"权益查询已完成，播放授权已刷新；会员状态尚未确认，请重试歌曲或在酷狗概念版查看。":"平台未明确确认权益查询结果，请在酷狗概念版查看会员状态。");
        return result;
    }

    private void invalidatePlaybackAuthorizationLocked(){invalidatePlaybackAuthorizationLocked(true);}
    private void invalidatePlaybackAuthorizationLocked(boolean cancelPendingAuthorization){
        authGeneration++;if(cancelPendingAuthorization)strictAuthGeneration++;sessions.put(ID,"auth","");
    }

    private JSONObject dailyVipRequest(boolean claim,Map<String,String> p,long epoch) throws Exception {
        String action=claim?"领取":"查询",body=claim?"":null;
        String endpoint=claim?GATEWAY+"/youth/v1/recharge/receive_vip_listen_song":"https://kugouvip.kugou.com/v1/get_union_vip";
        return benefitRequest(claim?"POST":"GET",endpoint,body,claim?"application/x-www-form-urlencoded":null,action,p,epoch);
    }
    private JSONObject benefitRequest(String method,String endpoint,String body,String contentType,String action,Map<String,String> p,long epoch) throws Exception {
        p.put("signature",signature(p,body,false));Map<String,String> headers=new LinkedHashMap<>();
        headers.put("User-Agent","Android15-1070-11590-46-0-DiscoveryDRADProtocol-wifi");headers.put("Accept","application/json");
        headers.put("dfid",p.get("dfid"));headers.put("mid",p.get("mid"));headers.put("clienttime",p.get("clienttime"));
        if(contentType!=null)headers.put("Content-Type",contentType);
        checkCurrent(epoch);
        if(Thread.currentThread().isInterrupted())throw new Exception("酷狗概念版福利操作已取消");
        HttpTransport.Response response;
        try{response=transport.request(method,endpoint+"?"+query(p),headers,body==null?null:body.getBytes(StandardCharsets.UTF_8));}
        catch(Exception network){if(network instanceof InterruptedException)Thread.currentThread().interrupt();throw new Exception("酷狗概念版"+action+"网络请求失败，请稍后手动重试");}
        checkCurrent(epoch);
        for(String name:response.headers.keySet())if("ssa-code".equalsIgnoreCase(name))throw new Exception("酷狗概念版"+action+"需要额外验证，请在官方概念版完成");
        if(response.status<200||response.status>=300)throw new Exception("酷狗概念版"+action+"请求失败（HTTP "+response.status+"）");
        try{return response.json();}catch(Exception malformed){throw new Exception("酷狗概念版"+action+"响应无法识别，请在官方概念版确认");}
    }

    private static boolean confirmDailyVipResponse(JSONObject response,String action) throws Exception {
        boolean confirmed=Long.valueOf(1).equals(exactInteger(response.opt("status")));
        JSONObject[] envelopes={response,response.optJSONObject("data")};
        for(JSONObject envelope:envelopes){
            if(envelope==null)continue;
            for(String field:new String[]{"error_code","code","errcode","errorCode"})if(envelope.has(field)){
                Long value=exactInteger(envelope.opt(field));
                if(value==null)confirmed=false;
                else if(value.longValue()!=0)throw new Exception("酷狗概念版"+action+"未成功（错误码 "+value+"），请在官方概念版查看领取条件或账号状态");
            }
            if(envelope.has("status")){
                Long value=exactInteger(envelope.opt("status"));
                if(Long.valueOf(0).equals(value))throw new Exception("酷狗概念版"+action+"未成功（状态码 0），请在官方概念版查看领取条件或账号状态");
                if(!Long.valueOf(1).equals(value))confirmed=false;
            }
        }
        return confirmed;
    }

    private static Long exactInteger(Object value){
        if(!(value instanceof Number)&&!(value instanceof String))return null;
        String text=String.valueOf(value);if(!text.matches("-?[0-9]{1,18}"))return null;
        try{return Long.valueOf(text);}catch(NumberFormatException ignored){return null;}
    }

    @Override public JSONObject resolve(JSONObject track,String requestedQuality) throws Exception {
        if(track==null)throw new Exception("酷狗概念版歌曲信息缺失");
        if(!ID.equals(track.optString("provider",ID)))throw new Exception("歌曲来源不是酷狗概念版");
        long epoch=-1;
        String quality=requestedQuality==null?"128":requestedQuality.toLowerCase(Locale.ROOT);
        boolean highest="highest".equals(quality);
        boolean catalogRefreshed=false;
        if(highest) {
            quality=track.optString("maxQuality","");
            if(quality.isEmpty()||track.optBoolean("qualityNeedsRefresh")||needsGradeProof(track,quality)) {
                epoch=accountEpoch();requireMediaRequestActive();ensureDeviceRegistration(epoch);
                track=refreshPlaybackMetadata(track,epoch);catalogRefreshed=true;
                quality=track.optString("maxQuality","");
            }
        }
        if("lossless".equals(quality))quality="flac";
        else if("hires".equals(quality))quality="high";
        else if("exhigh".equals(quality))quality="320";
        if(!Arrays.asList("128","320","flac","high").contains(quality))throw new Exception("酷狗概念版首版暂不支持此音质");
        if(epoch<0)epoch=accountEpoch();else checkCurrent(epoch);ensureDeviceRegistration(epoch);
        String hash=track.optString("hash",track.optString("id","")).toLowerCase(Locale.ROOT);
        if(!hash.matches("[a-f0-9]{32}"))throw new Exception("酷狗概念版歌曲标识无效");
        String catalogQuality=quality;
        List<String> grades=Arrays.asList("high","flac","320","128");
        JSONObject response,audio,best=null;
        for(int index=grades.indexOf(quality);;index++){
            requireMediaRequestActive();checkCurrent(epoch);
            quality=grades.get(index);
            Map<String,String> p=playbackParams(track,quality,hash,epoch);
            p.put("key",md5(hash+LITE_TRACK_SALT+APP_ID+p.get("mid")+p.get("userid")));p.put("IsFreePart","0");
            response=request("GET",GATEWAY,"/v5/url",p,null,false,"trackercdn.kugou.com");
            checkCurrent(epoch);
            audio=response.optJSONObject("data");if(audio==null)audio=response;
            if(mediaUrls(audio).isEmpty()){
                response=authorizedPlayback(track,quality,hash,epoch);
                audio=response.optJSONObject("data");if(audio==null)audio=response;
            }
            if(mediaUrls(audio).isEmpty()){
                if(!highest||response.optInt("status")!=2)break;
            }else{
                JSONObject candidate=normalizePlaybackGrade(response,audio,quality,track,epoch,catalogRefreshed);
                if(!highest)return candidate;
                int rank=PlaybackPolicy.qualityRank(candidate.optString("quality"));
                if(rank>0)candidate.put("requestedQuality",candidate.optString("quality"));
                try{
                    PlaybackPolicy.requirePlayable(candidate,"highest",track.optLong("durationMs"));
                    if(best==null||rank>PlaybackPolicy.qualityRank(best.optString("quality")))best=candidate;
                }
                catch(IllegalArgumentException rejected){if(best==null)return candidate;}
            }
            if(index+1==grades.size()||best!=null&&PlaybackPolicy.qualityRank(best.optString("quality"))>=PlaybackPolicy.qualityRank(grades.get(index+1)))break;
        }
        checkCurrent(epoch);
        if(best==null)throw new Exception("酷狗概念版当前账号没有返回该音质的完整播放地址，请在官方概念版确认权限");
        best.put("catalogRequestedQuality",catalogQuality);
        String actual=best.optString("quality");
        if(PlaybackPolicy.qualityRank(actual)<PlaybackPolicy.qualityRank(catalogQuality))best.put("qualityNotice",
                "酷狗概念版本次最高仅返回"+PlaybackPolicy.qualityLabel(actual)+"（原查询 "+PlaybackPolicy.qualityLabel(catalogQuality)+"）");
        return best;
    }

    private JSONObject normalizePlaybackGrade(JSONObject response,JSONObject audio,String quality,JSONObject track,long epoch,boolean catalogRefreshed) throws Exception {
        // Old player snapshots kept maxQuality but omitted the grade-specific
        // resource hashes. A fixed-grade request can use an explicit server
        // grade as usual; repair metadata only when q=0 also needs hash proof.
        if(!catalogRefreshed&&needsGradeProof(track,quality)&&!mediaUrls(audio).isEmpty()
                &&declaredQuality(audio).isEmpty()&&qualityFromResourceHash(audio,track).isEmpty()
                &&!isTrue(audio,"is_encrypt","is_encrypted","encrypted","encrypt")
                &&!Arrays.asList("kgm","kgma","vpr","kgg").contains(text(audio,"extName","extname","format","fileType").toLowerCase(Locale.ROOT))) {
            track=refreshPlaybackMetadata(track,epoch);
        }
        JSONObject result=normalizeAudio(response,quality,track,epoch);
        checkCurrent(epoch);return result;
    }

    private JSONObject personalCloudPage(int page,long epoch) throws Exception{
        Map<String,String> session=params(epoch),queryParams=new LinkedHashMap<>();
        if(!session.containsKey("token")||!session.containsKey("userid"))throw new Exception("云盘需要登录");
        for(String key:new String[]{"clienttime","mid","appid","clientver"})queryParams.put(key,session.get(key));
        String secret=UUID.randomUUID().toString().substring(0,6),digest=md5(secret);
        queryParams.put("key",md5(APP_ID+LITE_SIGN_SALT+CLIENT_VERSION+session.get("clienttime")));
        queryParams.put("p",rsaPkcs1(new JSONObject().put("aes",secret).put("uid",Long.parseLong(session.get("userid"))).put("token",session.get("token")).toString()));
        Cipher aes=Cipher.getInstance("AES/CBC/PKCS5Padding");
        aes.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(digest.substring(0,16).getBytes(StandardCharsets.UTF_8),"AES"),new IvParameterSpec(digest.substring(16).getBytes(StandardCharsets.UTF_8)));
        byte[] body=aes.doFinal(new JSONObject().put("page",page).put("pagesize",30).put("getkmr",1).toString().getBytes(StandardCharsets.UTF_8));
        HttpTransport.Response response=transport.request("POST","https://mcloudservice.kugou.com/v1/get_list?"+query(queryParams),java.util.Collections.singletonMap("Content-Type","application/octet-stream"),body);
        checkCurrent(epoch);requireMediaRequestActive();
        if(response.status!=200)throw new Exception("酷狗个人云盘暂不可用");
        JSONObject result=decryptDeviceResponse(response.rawBody,secret);checkResponse(result);return result.getJSONObject("data");
    }

    private List<JSONObject> ownedRecordings(JSONObject track,long epoch) throws Exception{
        String id=track.optString("albumAudioId"),hash=track.optString("hash",track.optString("id"));
        List<JSONObject> matches=new ArrayList<>();
        synchronized(cloudIndexLock){
            long now=System.nanoTime();
            if(epoch!=cloudEpoch||now-cloudIndexTime>java.util.concurrent.TimeUnit.MINUTES.toNanos(15)){
                cloudFiles.clear();cloudNextPage=1;cloudIndexTime=now;cloudEpoch=epoch;cloudRetryAfter=0;
            }
            while(cloudNextPage>0&&now>=cloudRetryAfter&&System.nanoTime()-now<java.util.concurrent.TimeUnit.SECONDS.toNanos(3)){
                requireMediaRequestActive();checkCurrent(epoch);
                JSONObject data;
                try{data=personalCloudPage(cloudNextPage,epoch);}
                catch(Exception unavailable){
                    requireMediaRequestActive();checkCurrent(epoch);cloudRetryAfter=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(30);break;
                }
                JSONArray rows=data.getJSONArray("list");
                for(int i=0;i<rows.length();i++)cloudFiles.add(rows.getJSONObject(i));
                cloudNextPage=rows.length()<30||cloudFiles.size()>=data.optInt("list_count",Integer.MAX_VALUE)||cloudFiles.size()>=20000?0:cloudNextPage+1;
            }
            for(JSONObject file:cloudFiles){
                String fileId=file.optString("album_audio_id");
                boolean sameId=id.matches("[1-9][0-9]*")&&id.equals(fileId);
                boolean sameHash=hash.matches("(?i)[0-9a-f]{32}")&&hash.equalsIgnoreCase(file.optString("hash"));
                if(sameId||sameHash)matches.add(file);
            }
        }
        return matches;
    }

    @Override public JSONObject personalFile(JSONObject track,int currentRank) throws Exception{
        final long epoch=accountEpoch(),expected=track.optLong("durationMs");
        if(expected<=0)return null;
        JSONObject best=null;
        List<JSONObject> files=ownedRecordings(track,epoch);
        files.sort((left,right)->Long.compare(right.optLong("size"),left.optLong("size")));
        for(JSONObject file:files){
            long duration=file.optLong("timelen"),size=file.optLong("size");
            if(size<=0||duration<=0||Math.abs(duration-expected)>Math.max(2500,expected*.02))continue;
            String ext=file.optString("ext").toLowerCase(Locale.ROOT);
            long rate=Math.round(size*8000.0/duration);
            String grade;
            if("mp3".equals(ext)&&file.optInt("bitrate")==3&&rate>=300000&&rate<=340000)grade="320";
            else if("flac".equals(ext))grade="flac";
            else continue;
            if(PlaybackPolicy.qualityRank(grade)<=currentRank&&!("flac".equals(ext)&&currentRank<5))continue;
            String hash=file.optString("hash").toLowerCase(Locale.ROOT);
            if(!hash.matches("[a-f0-9]{32}"))continue;
            if(file.optString("kv_id").isEmpty())continue;
            requireMediaRequestActive();checkCurrent(epoch);
            Map<String,String> p=params(epoch);p.put("hash",hash);p.put("ssa_flag","is_fromtrack");p.put("version","20102");p.put("ssl","1");
            p.put("album_audio_id",file.optString("album_audio_id","0"));p.put("pid","20026");p.put("audio_id",file.optString("audio_id","0"));p.put("kv_id",file.getString("kv_id"));
            p.put("bucket","musicclound");p.put("name",file.optString("name"));p.put("with_res_tag","0");p.put("key",md5("musicclound"+hash+"20026ebd1ac3134c880bda6a2194537843caa0162e2e7"));
            JSONObject reply;
            try{reply=request("GET",GATEWAY,"/bsstrackercdngz/v2/query_musicclound_url",p,null,false,null);}
            catch(Exception unavailable){requireMediaRequestActive();checkCurrent(epoch);continue;}
            JSONObject data=reply.optJSONObject("data");if(data==null)data=reply;
            if(!hash.equalsIgnoreCase(data.optString("hash"))||size!=data.optLong("fileSize")||!ext.equalsIgnoreCase(data.optString("extName")))continue;
            for(String address:mediaUrls(data)){
                URI uri=mediaUri(address);
                if(uri==null||!"https".equalsIgnoreCase(uri.getScheme())||!uri.getHost().toLowerCase(Locale.ROOT).endsWith(".kugou.com"))continue;
                JSONObject result=new JSONObject().put("provider",ID).put("url",address).put("format",ext).put("durationMs",duration).put("size",size).put("bitrate",rate);
                if("flac".equals(ext)){
                    HttpTransport.Response header;
                    try{header=transport.request("GET",address,java.util.Collections.singletonMap("Range","bytes=0-41"),null);}
                    catch(Exception unavailable){requireMediaRequestActive();checkCurrent(epoch);continue;}
                    byte[] b=header.rawBody;
                    if(header.status!=206||b.length!=42||b[0]!='f'||b[1]!='L'||b[2]!='a'||b[3]!='C'||(b[4]&127)!=0||b[5]!=0||b[6]!=0||b[7]!=34)continue;
                    int sample=((b[18]&255)<<12)|((b[19]&255)<<4)|((b[20]&255)>>4);
                    int bits=1+(((b[20]&1)<<4)|((b[21]&255)>>4));
                    if(sample<=0||bits<4)continue;
                    if(sample>=88200&&bits>=24)grade="high";
                    result.put("sampleRate",sample).put("bitDepth",bits);
                }
                int rank=PlaybackPolicy.qualityRank(grade);
                if(rank>currentRank){
                    best=result.put("quality",grade).put("requestedQuality",grade).put("qualityNotice","正在播放你酷狗个人云盘里的原文件");
                    currentRank=rank;
                }
                break;
            }
        }
        requireMediaRequestActive();checkCurrent(epoch);return best;
    }

    private static boolean needsGradeProof(JSONObject track,String quality) {
        String field="high".equals(quality)?"highHash":"flac".equals(quality)?"flacHash":"320".equals(quality)?"320Hash":"";
        if(field.isEmpty())return false;
        if(track.optString(field,"").matches("(?i)[a-f0-9]{32}"))return false;
        return !"320".equals(quality)||!track.optString("ogg320Hash","").matches("(?i)[a-f0-9]{32}");
    }

    private JSONObject refreshPlaybackMetadata(JSONObject track,long epoch) throws Exception {
        String hash=track.optString("hash",track.optString("id","")).toLowerCase(Locale.ROOT);
        if(!hash.matches("[a-f0-9]{32}"))throw new Exception("酷狗概念版歌曲标识无效");
        JSONObject fresh=new JSONObject(track.toString()).put("hash",hash).put("qualityNeedsRefresh",true);
        for(String field:new String[]{"maxQuality","highHash","flacHash","320Hash","ogg320Hash"})fresh.remove(field);
        enrichResources(new JSONArray().put(fresh),epoch);requireMediaRequestActive();checkCurrent(epoch);
        if(fresh.optString("maxQuality","").isEmpty()||fresh.optBoolean("qualityNeedsRefresh"))
            throw new Exception("酷狗概念版未明确返回歌曲音质资料，请稍后重试");
        return fresh;
    }
    @Override public void logout(){synchronized(sessionLock){sessionEpoch++;pendingQrKey=null;likedCursors.clear();likedGeneration++;sessions.clear(ID);}}
    @Override public void cancelPendingLogin(){synchronized(sessionLock){sessionEpoch++;pendingQrKey=null;likedCursors.clear();likedGeneration++;}}

    private Map<String,String> playbackParams(JSONObject track,String quality,String hash,long epoch) throws Exception {
        Map<String,String> p=params(epoch);p.put("album_id",track.optString("albumId","0"));p.put("album_audio_id",track.optString("albumAudioId","0"));
        p.put("area_code","1");p.put("hash",hash);p.put("ssa_flag","is_fromtrack");p.put("version","11430");p.put("page_id","967177915");p.put("quality",quality);
        p.put("behavior","play");p.put("pid","411");p.put("cmd","26");p.put("pidversion","3001");p.put("ppage_id","356753938,823673182,967485191");
        p.put("cdnBackup","1");p.put("module","");p.put("clientver","11430");return p;
    }

    private JSONObject normalizeAudio(JSONObject response,String requested,JSONObject track,long epoch) throws Exception {
        JSONObject data=response.optJSONObject("data");if(data==null)data=response;
        List<String> candidates=mediaUrls(data);
        if(candidates.isEmpty())throw new Exception("酷狗概念版当前账号没有返回该音质的完整播放地址，请在官方概念版确认权限");
        String declaredFormat=text(data,"extName","extname","format","fileType").toLowerCase(Locale.ROOT);
        String format=declaredFormat;
        if(isTrue(data,"is_encrypt","is_encrypted","encrypted","encrypt")||Arrays.asList("kgm","kgma","vpr","kgg").contains(format))throw new Exception("酷狗概念版返回加密音源，首版不能解密播放，请使用官方客户端");
        String url="";
        // cdnBackup=1 can return several URLs for the same audio resource. A
        // plaintext first entry must not hide an HTTPS entry or backup_url.
        for(String candidate:candidates){URI uri=mediaUri(candidate);if(uri!=null&&"https".equalsIgnoreCase(uri.getScheme())){url=candidate;break;}}
        if(url.isEmpty())for(String candidate:candidates)if(isUpgradeableMediaUrl(candidate)){url=candidate;break;}
        if(url.isEmpty())throw new Exception("酷狗概念版音源地址无效，未提供可验证的媒体地址");
        String path=new URI(url).getPath();
        if(format.isEmpty()&&path!=null&&path.lastIndexOf('.')>=0)format=path.substring(path.lastIndexOf('.')+1).toLowerCase(Locale.ROOT);
        if(Arrays.asList("kgm","kgma","vpr","kgg").contains(format))throw new Exception("酷狗概念版返回加密音源，首版不能解密播放，请使用官方客户端");
        if(!"https".equalsIgnoreCase(new URI(url).getScheme()))url=verifiedHttpsMediaUrl(candidates,epoch);
        long bitrate=number(data,"bitrate","bitRate","bit_rate");if(bitrate>0&&bitrate<10000)bitrate*=1000L;
        String actual=declaredQuality(data);
        // A container suffix and bitrate are not evidence of the source grade.
        // Some normal Concept responses use q=0 and bitRate=0. In that case,
        // verify the returned resource hash against explicit quality hashes
        // from search; a base recording ID alone proves no grade. The limited
        // standard case below also requires explicit format and bitrate.
        boolean hashEvidence=false;
        if(actual.isEmpty()){actual=qualityFromResourceHash(data,track);hashEvidence=!actual.isEmpty();}
        boolean standardEvidence=false;
        if(actual.isEmpty()&&isVerifiedStandardResource(data,track,requested,declaredFormat,bitrate)){
            actual="128";standardEvidence=true;
        }
        boolean encodedStandard=actual.isEmpty()&&isStandardCloudEncoding(data,track,requested,declaredFormat,bitrate);
        if(encodedStandard)actual="128";
        long duration=number(data,"durationMs","timelength");if(duration<=0){long seconds=number(data,"timeLength","duration");duration=seconds>0?seconds*1000L:0;}
        Object trial=explicitBoolean(data,"trial","is_free_part","isFreePart","IsFreePart","free_part");
        JSONObject out=new JSONObject();out.put("url",url);out.put("provider",ID);out.put("requestedQuality",requested);
        out.put("quality",actual.isEmpty()?JSONObject.NULL:actual);out.put("bitrate",bitrate>0?bitrate:JSONObject.NULL);out.put("format",format.isEmpty()?JSONObject.NULL:format);
        out.put("durationMs",duration>0?duration:JSONObject.NULL);out.put("trial",trial);
        JSONObject meta=new JSONObject();for(String key:new String[]{"q","quality","bitRate","bitrate","extName","extname","timeLength","timelength","durationMs","fileSize","priv_status","status","is_free_part","isFreePart","free_part","is_encrypt"})if(data.has(key))meta.put(key,data.opt(key));
        if(hashEvidence)meta.put("qualityEvidence","resource_hash");
        if(standardEvidence)meta.put("qualityEvidence","standard_resource_hash");
        if(encodedStandard)meta.put("qualityEvidence","verified_standard_encoding");
        out.put("sourceMetadata",meta);return out;
    }

    private static String declaredQuality(JSONObject data) {
        for(String field:new String[]{"quality","q"}){
            String declared=text(data,field).toLowerCase(Locale.ROOT);
            if(Arrays.asList("128","320","flac","high").contains(declared))return declared;
        }
        return "";
    }

    private static boolean isStandardCloudEncoding(JSONObject data,JSONObject track,String requested,String format,long bitrate){
        if(!"128".equals(requested)||bitrate<=0||bitrate>128000)return false;
        String returned=text(data,"hash");
        if(!returned.matches("(?i)[a-f0-9]{32}"))return false;
        long seconds=number(data,"timeLength","duration"),size=number(data,"fileSize"),expectedMs=track.optLong("durationMs");
        if(seconds<=0||size<=0||expectedMs<=0||Math.abs(seconds*1000.0-expectedMs)>Math.max(2500,expectedMs*.02))return false;
        double measured=size*8.0/seconds;
        if(Math.abs(measured-bitrate)>bitrate*.12)return false;
        if("mp3".equals(format))return true;
        JSONObject variants=data.optJSONObject("trans_param");
        return "ogg".equals(format)&&variants!=null&&returned.equalsIgnoreCase(variants.optString("ogg_128_hash"));
    }

    private static boolean isVerifiedStandardResource(JSONObject data,JSONObject track,String requested,String declaredFormat,long bitrate){
        if(!"128".equals(requested)||!"mp3".equals(declaredFormat)||bitrate<=0||bitrate>128000)return false;
        String returned=text(data,"hash").toLowerCase(Locale.ROOT);
        String ordinary=track.optString("hash",track.optString("id","")).toLowerCase(Locale.ROOT);
        if(!returned.matches("[a-f0-9]{32}")||!returned.equals(ordinary))return false;
        if(PlaybackPolicy.qualityRank(track.optString("maxQuality"))<=1)for(String field:new String[]{"320Hash","ogg320Hash","flacHash","highHash"})
            if(track.optString(field,"").toLowerCase(Locale.ROOT).matches("[a-f0-9]{32}"))return false;
        return true;
    }

    private static String qualityFromResourceHash(JSONObject data,JSONObject track){
        String resource=text(data,"hash").toLowerCase(Locale.ROOT);
        if(!resource.matches("[a-f0-9]{32}"))return "";
        // Choose conservatively if catalog metadata reuses a hash for grades.
        String[][] grades={{"320Hash","320"},{"ogg320Hash","320"},{"flacHash","flac"},{"highHash","high"}};
        for(String[] grade:grades){String known=track.optString(grade[0],"").toLowerCase(Locale.ROOT);if(resource.equals(known))return grade[1];}
        return "";
    }

    private static List<String> mediaUrls(JSONObject data){
        List<String> result=new ArrayList<>();
        for(String key:new String[]{"url","play_url","backup_url","backupUrl"})appendMediaUrls(result,data.opt(key));
        return result;
    }
    private static void appendMediaUrls(List<String> result,Object value){
        if(result.size()>=16)return;
        if(value instanceof String){String url=(String)value;if(!url.isEmpty()&&!result.contains(url))result.add(url);}
        else if(value instanceof JSONArray){JSONArray list=(JSONArray)value;for(int i=0;i<list.length()&&result.size()<16;i++)appendMediaUrls(result,list.opt(i));}
    }
    private static URI mediaUri(String address){
        try{
            URI uri=new URI(address);String scheme=uri.getScheme();
            if(!("https".equalsIgnoreCase(scheme)||"http".equalsIgnoreCase(scheme))||uri.getHost()==null
                    ||uri.getUserInfo()!=null||uri.getFragment()!=null)return null;
            return uri;
        }catch(Exception invalid){return null;}
    }
    private static boolean isUpgradeableMediaUrl(String address){
        URI uri=mediaUri(address);if(uri==null||!"http".equalsIgnoreCase(uri.getScheme())||(uri.getPort()!=-1&&uri.getPort()!=80))return false;
        String host=uri.getHost().toLowerCase(Locale.ROOT),path=uri.getPath();
        // Restrict protocol probing to Kugou media CDN names. API/login hosts,
        // loopback, credentials and arbitrary ports never receive a probe.
        boolean cdn=host.matches("(?:sharefs|webfs|fs)(?:\\.[a-z0-9-]+)*\\.kugou\\.com");
        return cdn&&path!=null&&path.toLowerCase(Locale.ROOT).matches(".*\\.(?:mp3|flac|wav|m4a|aac|ogg|opus|alac|aiff)");
    }
    private String verifiedHttpsMediaUrl(List<String> candidates,long epoch) throws Exception {
        final long started=System.nanoTime(),budget=java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
        int probes=0;
        for(String original:candidates){
            if(!isUpgradeableMediaUrl(original))continue;
            requireMediaRequestActive();checkCurrent(epoch);
            if(probes>=3||System.nanoTime()-started>=budget)break;
            ++probes;
            // Use the HTTPS default port for an explicit HTTP :80. Preserve
            // the host spelling, raw path and every signed query byte.
            URI uri=new URI(original);String authority=uri.getRawAuthority();
            if(uri.getPort()==80)authority=authority.substring(0,authority.lastIndexOf(':'));
            String https="https://"+authority+uri.getRawPath()+(uri.getRawQuery()==null?"":"?"+uri.getRawQuery());
            Map<String,String> headers=new LinkedHashMap<>();headers.put("Range","bytes=0-0");headers.put("Accept-Encoding","identity");
            try{
                HttpTransport.Response probe=transport.request("GET",https,headers,null);requireMediaRequestActive();checkCurrent(epoch);
                String range=responseHeader(probe,"Content-Range"),type=responseHeader(probe,"Content-Type").toLowerCase(Locale.ROOT);
                if(probe.status==206&&probe.rawBody.length==1&&range.matches("(?i)bytes 0-0/[1-9][0-9]*")
                        &&(type.startsWith("audio/")||type.startsWith("application/octet-stream")||type.startsWith("binary/octet-stream")))return https;
            }catch(Exception failed){if(failed instanceof InterruptedException)Thread.currentThread().interrupt();requireMediaRequestActive();checkCurrent(epoch);}
        }
        requireMediaRequestActive();checkCurrent(epoch);
        // These two official Concept media origins are returned by the normal
        // authenticated HTTPS API but currently have mismatched TLS hostnames.
        // Preserve the issued media URL; API/account requests stay HTTPS and no
        // account cookies or device headers are sent to the media player.
        for(String original:candidates)if(MediaSourcePolicy.isOfficialHttp(original))return original;
        throw new Exception("酷狗概念版音源的 HTTPS 连接或拖动支持验证失败，请重试或在官方概念版确认播放");
    }
    private static void requireMediaRequestActive() throws Exception {
        if(Thread.currentThread().isInterrupted())throw new Exception("酷狗概念版媒体请求已取消");
    }
    private static String responseHeader(HttpTransport.Response response,String name){
        for(Map.Entry<String,List<String>> entry:response.headers.entrySet())if(name.equalsIgnoreCase(entry.getKey())&&entry.getValue()!=null&&!entry.getValue().isEmpty())return entry.getValue().get(0).trim();
        return "";
    }

    private void ensureDeviceRegistration() throws Exception {
        long epoch;synchronized(sessionLock){epoch=sessionEpoch;}
        ensureDeviceRegistration(epoch);
    }
    private void ensureDeviceRegistration(long epoch) throws Exception {
        synchronized(sessionLock){checkCurrentLocked(epoch);if(!value("dfid","").isEmpty())return;}
        Map<String,String> p=params(epoch);
        String key=UUID.randomUUID().toString().replace("-","").substring(0,6);
        JSONObject facts=new JSONObject();
        // These are this application's own installation ID and available real
        // Android Build fields. No fabricated IMEI, sensor motion or captcha data.
        facts.put("uuid",p.get("mid"));facts.put("imei","");facts.put("imsi","");facts.put("buildSerial","unknown");
        for(String field:new String[]{"BRAND","DEVICE","MANUFACTURER"}){
            String actual="";try{actual=String.valueOf(Class.forName("android.os.Build").getField(field).get(null));}catch(Exception ignored){}
            facts.put("BRAND".equals(field)?"brand":"DEVICE".equals(field)?"device":"manufacturer",actual);
        }
        String digest=md5(key);
        Cipher aes=Cipher.getInstance("AES/CBC/PKCS5Padding");
        aes.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(digest.substring(0,16).getBytes(StandardCharsets.UTF_8),"AES"),new IvParameterSpec(digest.substring(16).getBytes(StandardCharsets.UTF_8)));
        String body=Base64.getEncoder().encodeToString(aes.doFinal(facts.toString().getBytes(StandardCharsets.UTF_8)));
        JSONObject portrait=new JSONObject();portrait.put("aes",key);portrait.put("uid",Long.parseLong(p.containsKey("userid")?p.get("userid"):"0"));portrait.put("token",p.containsKey("token")?p.get("token"):"");
        p.put("part","1");p.put("platid","1");p.put("p",rsaPkcs1(portrait.toString()));
        HttpTransport.Response raw=requestRaw("POST","https://userservice.kugou.com","/risk/v2/r_register_dev",p,body,false,null);
        JSONObject result=decryptDeviceResponse(raw.rawBody,key);checkResponse(result);
        JSONObject data=result.optJSONObject("data");String dfid=data==null?"":text(data,"dfid");
        if(dfid.isEmpty())throw new Exception("酷狗概念版没有完成设备登记，请在官方应用确认账号后重试");
        synchronized(sessionLock){checkCurrentLocked(epoch);sessions.put(ID,"dfid",dfid);}
    }
    private static JSONObject decryptDeviceResponse(byte[] bytes,String key) throws Exception {
        String plain=new String(bytes,StandardCharsets.UTF_8).trim();
        if(plain.startsWith("{"))return new JSONObject(plain);
        String digest=md5(key);Cipher aes=Cipher.getInstance("AES/CBC/PKCS5Padding");
        aes.init(Cipher.DECRYPT_MODE,new SecretKeySpec(digest.substring(0,16).getBytes(StandardCharsets.UTF_8),"AES"),new IvParameterSpec(digest.substring(16).getBytes(StandardCharsets.UTF_8)));
        try{return new JSONObject(new String(aes.doFinal(bytes),StandardCharsets.UTF_8));}
        catch(Exception failure){throw new Exception("酷狗概念版设备登记响应无法解析，请稍后重试");}
    }
    private JSONObject authorizedPlayback(JSONObject track,String quality,String hash,long epoch) throws Exception {
        String accountAuth;final long currentAuthGeneration,currentStrictGeneration;
        synchronized(sessionLock){checkCurrentLocked(epoch);accountAuth=value("auth","");currentAuthGeneration=authGeneration;currentStrictGeneration=strictAuthGeneration;}
        if(accountAuth.isEmpty()){
            Map<String,String> verify=params(epoch);verify.put("module_id","51");
            JSONObject response=request("GET","https://trackercdngz.kugou.com","/v1/user_verify",verify,null,false,null);
            JSONObject data=response.optJSONObject("data");accountAuth=data==null?"":text(data,"auth");
            if(accountAuth.isEmpty())throw new Exception("酷狗概念版未返回账号播放授权，请在官方应用确认权限");
            synchronized(sessionLock){
                checkPlaybackAuthorizationCurrent(epoch,currentStrictGeneration);
                // Automatic daily benefits refresh only the cache. Existing same-account
                // authorization exchanges may finish, without restoring stale cached auth.
                if(currentAuthGeneration==authGeneration)sessions.put(ID,"auth",accountAuth);
            }
        }
        checkPlaybackAuthorizationCurrent(epoch,currentStrictGeneration);
        Map<String,String> authorize=params(epoch);authorize.put("authorization",accountAuth);authorize.put("module_id","51");
        authorize.put("album_audio_id",track.optString("albumAudioId","0"));authorize.put("clientver","11561");authorize.put("hash",hash);
        JSONObject songResponse=request("GET","https://trackercdngz.kugou.com","/v1/authorization",authorize,null,false,null);
        checkPlaybackAuthorizationCurrent(epoch,currentStrictGeneration);
        JSONObject song=songResponse.optJSONObject("data");
        if(song==null||text(song,"auth").isEmpty()||number(song,"open_time")<=0)throw new Exception("酷狗概念版当前账号未获该歌曲播放授权");
        Map<String,String> p=playbackParams(track,quality,hash,epoch);
        p.put("auth",text(song,"auth"));p.put("open_time",text(song,"open_time"));p.put("module_id","51");p.put("need_m","0");p.put("need_ogg","128".equals(quality)?"0":"1");
        p.put("ptype","0");p.put("mtype","0");p.put("clientver","11561");p.put("key",md5(hash+LITE_TRACK_SALT+APP_ID+p.get("mid")+p.get("userid")));
        JSONObject result=request("GET",GATEWAY,"/tracker/v5/url",p,null,false,null);
        checkPlaybackAuthorizationCurrent(epoch,currentStrictGeneration);return result;
    }
    private void checkPlaybackAuthorizationCurrent(long epoch,long generation) throws Exception {
        synchronized(sessionLock){checkCurrentLocked(epoch);if(generation!=strictAuthGeneration)throw new Exception("酷狗概念版权益已刷新，请重新播放歌曲");}
    }
    private JSONObject request(String method,String host,String path,Map<String,String> p,String body,boolean web,String router) throws Exception {
        HttpTransport.Response r=requestRaw(method,host,path,p,body,web,router);
        JSONObject response;try{response=r.json();}catch(Exception malformed){throw new Exception("酷狗概念版返回了无法识别的响应");}
        checkResponse(response);return response;
    }
    private HttpTransport.Response requestRaw(String method,String host,String path,Map<String,String> p,String body,boolean web,String router) throws Exception {
        p.put("signature",signature(p,body,web));Map<String,String> headers=new LinkedHashMap<>();
        headers.put("User-Agent","Android15-1070-11590-46-0-DiscoveryDRADProtocol-wifi");headers.put("Accept","application/json");headers.put("dfid",p.get("dfid"));
        headers.put("mid",p.get("mid"));headers.put("clienttime",p.get("clienttime"));if(router!=null)headers.put("x-router",router);
        if(body!=null)headers.put("Content-Type","application/json; charset=utf-8");
        HttpTransport.Response r=transport.request(method,host+path+"?"+query(p),headers,body==null?null:body.getBytes(StandardCharsets.UTF_8));
        for(Map.Entry<String,List<String>> h:r.headers.entrySet())if("ssa-code".equalsIgnoreCase(h.getKey()))throw new Exception("酷狗概念版要求额外验证，请先在官方应用完成验证后重试");
        if(r.status<200||r.status>=300)throw new Exception("酷狗概念版网络请求失败（HTTP "+r.status+"）");
        return r;
    }
    private static void checkResponse(JSONObject r) throws Exception {
        int code=r.optInt("error_code",0);
        if(code!=0||(r.has("status")&&r.optInt("status",0)==0)){
            if(code==152||code==20028||code==20016)throw new Exception("酷狗概念版请求需要登录或验证（"+code+"），请在官方应用确认账号");
            throw new Exception("酷狗概念版拒绝请求（错误码 "+code+"），请确认账号权限");
        }
    }
    private Map<String,String> params() throws Exception {
        synchronized(sessionLock){return params(sessionEpoch);}
    }
    private Map<String,String> params(long epoch) throws Exception {
        synchronized(sessionLock){
        checkCurrentLocked(epoch);
        Map<String,String> p=new LinkedHashMap<>();p.put("dfid",value("dfid","-"));p.put("mid",deviceId());p.put("uuid","-");
        p.put("appid",APP_ID);p.put("clientver",CLIENT_VERSION);p.put("clienttime",String.valueOf(System.currentTimeMillis()/1000L));
        if(!value("token","").isEmpty())p.put("token",value("token",""));if(!value("userid","").isEmpty())p.put("userid",value("userid",""));return p;
        }
    }
    private String deviceId() throws Exception {synchronized(sessionLock){String id=value("mid","");if(id.isEmpty()){id=md5(UUID.randomUUID().toString());sessions.put(ID,"mid",id);}return id;}}
    private String value(String key,String fallback){String v=sessions.get(ID,key);return v==null||v.isEmpty()?fallback:v;}
    private long accountEpoch() throws Exception {
        synchronized(sessionLock){if(value("token","").isEmpty()||value("userid","").isEmpty())throw new Exception("请先登录酷狗概念版账号");return sessionEpoch;}
    }
    private void checkCurrent(long epoch) throws Exception {synchronized(sessionLock){checkCurrentLocked(epoch);}}
    private void checkCurrentLocked(long epoch) throws Exception {if(epoch!=sessionEpoch)throw new Exception("酷狗概念版登录或账号请求已取消，请重新操作");}
    private void checkPendingLocked(long epoch,String key) throws Exception {
        checkCurrentLocked(epoch);
        if(pendingQrKey==null||!pendingQrKey.equals(key))throw new Exception("酷狗概念版二维码已取消或失效，请重新生成");
    }
    private static String signature(Map<String,String> p,String body,boolean web) throws Exception {
        String salt=web?WEB_SIGN_SALT:LITE_SIGN_SALT;StringBuilder b=new StringBuilder(salt);
        for(Map.Entry<String,String> e:new TreeMap<>(p).entrySet())b.append(e.getKey()).append('=').append(e.getValue());if(body!=null)b.append(body);return md5(b.append(salt).toString());
    }
    private static String query(Map<String,String> p) throws Exception {StringBuilder b=new StringBuilder();for(Map.Entry<String,String> e:p.entrySet()){if(b.length()>0)b.append('&');b.append(enc(e.getKey())).append('=').append(enc(e.getValue()));}return b.toString();}
    private static String enc(String s) throws Exception{return URLEncoder.encode(s,"UTF-8");}
    private static String md5(String s) throws Exception{return hex(MessageDigest.getInstance("MD5").digest(s.getBytes(StandardCharsets.UTF_8)));}
    private static String hex(byte[] bytes){StringBuilder b=new StringBuilder();for(byte n:bytes)b.append(String.format(Locale.ROOT,"%02x",n&255));return b.toString();}
    private static String rsaRaw(String text) throws Exception {
        byte[] bytes=text.getBytes(StandardCharsets.UTF_8);if(bytes.length>128)throw new Exception("酷狗概念版会话信息过长，请重新登录");
        Cipher rsa=Cipher.getInstance("RSA/ECB/NoPadding");rsa.init(Cipher.ENCRYPT_MODE,KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(LITE_RSA_PUBLIC_KEY))));
        return hex(rsa.doFinal(Arrays.copyOf(bytes,128))).toUpperCase(Locale.ROOT);
    }
    private static String rsaPkcs1(String text) throws Exception {
        Cipher rsa=Cipher.getInstance("RSA/ECB/PKCS1Padding");rsa.init(Cipher.ENCRYPT_MODE,KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(LITE_RSA_PUBLIC_KEY))));
        return hex(rsa.doFinal(text.getBytes(StandardCharsets.UTF_8))).toUpperCase(Locale.ROOT);
    }
    private static String stripMarkup(String s){return s.replaceAll("<[^>]*>","");}
    private static String text(JSONObject o,String...keys){for(String k:keys){Object v=o.opt(k);if(v!=null&&v!=JSONObject.NULL&&!String.valueOf(v).isEmpty())return String.valueOf(v);}return "";}
    private static long number(JSONObject o,String...keys){for(String k:keys){Object v=o.opt(k);if(v!=null&&v!=JSONObject.NULL)try{return Long.parseLong(String.valueOf(v));}catch(NumberFormatException ignored){}}return 0;}
    private static Object explicitBoolean(JSONObject o,String...keys){for(String k:keys)if(o.has(k)&&!o.isNull(k)){Object v=o.opt(k);if(Boolean.TRUE.equals(v)||"1".equals(String.valueOf(v))||"true".equals(String.valueOf(v)))return true;if(Boolean.FALSE.equals(v)||"0".equals(String.valueOf(v))||"false".equals(String.valueOf(v)))return false;}return JSONObject.NULL;}
    private static boolean isTrue(JSONObject o,String...keys){return Boolean.TRUE.equals(explicitBoolean(o,keys));}
}
