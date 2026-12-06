package app.dualmusic.providers;

import app.dualmusic.core.HttpTransport;
import app.dualmusic.core.SessionStore;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Synthetic account-library fixtures only; no user library data or credentials. */
public final class ConceptLikedSongsTest {
    private static int passed;
    public static void main(String[] args) throws Exception {
        requiresConceptLogin();
        ambiguousLibrariesRequireExplicitChoice();
        actualDefaultLikedMarkerDoesNotSelectFirstDefaultList();
        selectedLibraryPagesBeyondOneThousand();
        staleAndForgedCursorsCannotReadAnotherAccount();
        refreshInvalidatesPreviousCursor();
        unknownQualityIsEnrichedFromActualResources();
        malformedLibraryResponseIsNotAnEmptyLibrary();
        upstreamFailureDoesNotChangeMembership();
        highestQualityRefreshesUnknownCatalogBeforePlayback();
        missingQualityNeverDefaultsToStandard();
        inFlightResponseCannotCommitAfterAccountChange();
        interruptedReadStopsBeforeNextRequest();
        actualCloudShapeHandlesMixedDurationUnitsAndNestedNames();
        paginationReusesServerSnapshotAndCursor();
        changedLibraryVersionRequiresRefresh();
        emptyLibraryIsACompletedSuccess();
        invalidQualityHashesDoNotPretendToProveHighest();
        conceptOgg320ResourceRemainsIndependentQualityEvidence();
        explicitLowGradeWinsOverOggHashEvidence();
        unmatchedOggResourceRemainsUnknown();
        System.out.println("ConceptLikedSongsTest: " + passed + " passed");
    }
    private static void requiresConceptLogin() throws Exception {
        Fixture f=new Fixture(false);
        fails(()->f.client.likedSongsPage("",100),"登录");
        check(f.http.calls.isEmpty(),"logged-out read stops before HTTP");passed++;
    }
    private static void ambiguousLibrariesRequireExplicitChoice() throws Exception {
        Fixture f=new Fixture(true);
        JSONObject result=f.client.likedSongsPage("",100);
        JSONArray choices=result.getJSONArray("choices");
        check(choices.length()==2,"both own library choices exposed");
        check(result.getJSONArray("tracks").length()==0,"no arbitrary first library selected");
        String token=choices.getJSONObject(0).getString("cursor");
        check(token.matches("[a-f0-9-]{36}")&&!token.contains("own-token")&&!token.contains("listid"),"opaque selection cursor");
        check(f.http.calls.size()==1,"discovery does not read a library until chosen");
        Request request=f.http.calls.get(0);
        check(request.url.startsWith("https://gateway.kugou.com/v7/get_all_list?"),"official HTTPS account-list endpoint");
        check("3116".equals(request.query.get("appid")),"Concept app identity");
        check("cloudlist.service.kugou.com".equals(request.headers.get("x-router")),"cloud list route");
        check(request.json.getInt("type")==2,"normal user-list request type");passed++;
    }
    private static void selectedLibraryPagesBeyondOneThousand() throws Exception {
        Fixture f=new Fixture(true);String cursor=choice(f);
        int loaded=0,pages=0;
        do {
            JSONObject result=f.client.likedSongsPage(cursor,100);
            check(result.getInt("total")==1201,"real total retained");
            JSONArray songs=result.getJSONArray("tracks");
            for(int i=0;i<songs.length();i++) {
                JSONObject song=songs.getJSONObject(i);int ordinal=loaded+i;
                check(hash(ordinal+1).equals(song.getString("id")),"server list order kept");
                check(song.getLong("durationMs")==200000,"millisecond timelen is not multiplied");
                check("high".equals(song.getString("maxQuality")),"resource quality is retained");
                check("kugou-concept".equals(song.getString("provider")),"Concept source retained");
            }
            loaded+=songs.length();pages++;cursor=result.optString("nextCursor");
            check(result.getBoolean("hasMore")==!cursor.isEmpty(),"cursor and completion agree");
        } while(!cursor.isEmpty());
        check(loaded==1201&&pages==13,"all 1201 songs fetched through 13 pages");
        check(f.http.songPages==13,"real upstream pages advance");passed++;
    }
    private static void actualDefaultLikedMarkerDoesNotSelectFirstDefaultList() throws Exception {
        Fixture f=new Fixture(true);f.http.defaultLiked=true;f.http.total=1;
        JSONObject result=f.client.likedSongsPage("",100);
        check(!result.has("choices"),"unique server default-liked marker needs no chooser");
        check("12".equals(result.getString("libraryId")),"is_def=2 selected rather than first is_def=1");
        check(f.http.songPages==1,"default favorite opens first song page");passed++;
    }
    private static void staleAndForgedCursorsCannotReadAnotherAccount() throws Exception {
        Fixture f=new Fixture(true);String cursor=choice(f);int before=f.http.calls.size();
        fails(()->f.client.likedSongsPage("forged",100),"失效");
        check(f.http.calls.size()==before,"forged cursor does not call network");
        f.client.logout();f.login();
        fails(()->f.client.likedSongsPage(cursor,100),"失效");
        check(f.http.calls.size()==before,"old account cursor cannot read replacement account");passed++;
    }
    private static void refreshInvalidatesPreviousCursor() throws Exception {
        Fixture f=new Fixture(true);String old=choice(f);choice(f);
        fails(()->f.client.likedSongsPage(old,100),"失效");passed++;
    }
    private static void unknownQualityIsEnrichedFromActualResources() throws Exception {
        Fixture f=new Fixture(true);f.http.unknownQuality=true;f.http.total=1;
        JSONObject song=f.client.likedSongsPage(choice(f),100).getJSONArray("tracks").getJSONObject(0);
        check(f.http.metadataRequests==1,"unknown library quality triggers actual resource metadata");
        check("high".equals(song.getString("maxQuality")),"metadata establishes highest supported quality");
        check(hash(9001).equals(song.getString("highHash")),"exact high-grade resource hash retained");
        Request meta=f.http.calls.get(f.http.calls.size()-1);
        check(meta.url.startsWith("https://gateway.kugou.com/v2/get_res_privilege/lite?"),"actual metadata endpoint");
        check("3116".equals(meta.query.get("appid")),"metadata remains Concept");
        check(!meta.json.getJSONArray("resource").getJSONObject(0).has("album_audio_id"),"resource request does not suppress OGG metadata");passed++;
    }
    private static void malformedLibraryResponseIsNotAnEmptyLibrary() throws Exception {
        Fixture f=new Fixture(true);f.http.malformed=true;
        fails(()->f.client.likedSongsPage("",100),"歌单");passed++;
    }
    private static void upstreamFailureDoesNotChangeMembership() throws Exception {
        Fixture f=new Fixture(true);String cursor=choice(f);f.http.denied=true;
        fails(()->f.client.likedSongsPage(cursor,100),"拒绝");
        for(Request r:f.http.calls)check(!r.url.contains("vip")&&!r.url.contains("modify")&&!r.url.contains("add_"),"read-only operations only");
        check("own-token".equals(f.store.get("kugou-concept","token")),"membership/session is not replaced");passed++;
    }
    private static void highestQualityRefreshesUnknownCatalogBeforePlayback() throws Exception {
        Fixture f=new Fixture(true);JSONObject track=new JSONObject().put("provider","kugou-concept").put("id",hash(1)).put("hash",hash(1)).put("maxQuality","").put("qualityNeedsRefresh",true);
        JSONObject audio=f.client.resolve(track,"highest");
        check(f.http.metadataRequests==1,"playback refreshes unknown library metadata first");
        check("high".equals(audio.getString("requestedQuality")),"actual highest catalog resource chosen");passed++;
    }
    private static void missingQualityNeverDefaultsToStandard() throws Exception {
        Fixture f=new Fixture(true);f.http.emptyMetadata=true;JSONObject track=new JSONObject().put("provider","kugou-concept").put("id",hash(1)).put("hash",hash(1)).put("maxQuality","").put("qualityNeedsRefresh",true);
        fails(()->f.client.resolve(track,"highest"),"音质资料");
        check(f.http.calls.size()==1&&f.http.metadataRequests==1,"unknown catalog never reaches playback at 128");passed++;
    }
    private static void inFlightResponseCannotCommitAfterAccountChange() throws Exception {
        Fixture f=new Fixture(true);f.http.afterRequest=()->f.client.logout();
        fails(()->f.client.likedSongsPage("",100),"取消");
        check(f.http.calls.size()==1,"stale account stops before library read");passed++;
    }
    private static void interruptedReadStopsBeforeNextRequest() throws Exception {
        Fixture f=new Fixture(true);Thread.currentThread().interrupt();
        try{fails(()->f.client.likedSongsPage("",100),"取消");check(f.http.calls.isEmpty(),"cancelled job makes no request");}
        finally{Thread.interrupted();}passed++;
    }
    private static void actualCloudShapeHandlesMixedDurationUnitsAndNestedNames() throws Exception {
        Fixture f=new Fixture(true);f.http.actualCloudShape=true;f.http.unknownQuality=true;f.http.total=2;
        JSONArray tracks=f.client.likedSongsPage(choice(f),100).getJSONArray("tracks");
        check(tracks.getJSONObject(0).getLong("durationMs")==260000,"seconds timelen cross-checked with size and bitrate");
        check(tracks.getJSONObject(1).getLong("durationMs")==157000,"millisecond timelen remains in milliseconds");
        check("Synthetic album".equals(tracks.getJSONObject(0).getString("album")),"nested albuminfo name");
        check("Singer A / Singer B".equals(tracks.getJSONObject(0).getString("artist")),"nested singerinfo names");passed++;
    }
    private static void paginationReusesServerSnapshotAndCursor() throws Exception {
        Fixture f=new Fixture(true);f.http.requireSnapshot=true;
        JSONObject first=f.client.likedSongsPage(choice(f),100);
        JSONObject second=f.client.likedSongsPage(first.getString("nextCursor"),100);
        check(second.getJSONArray("tracks").length()==100,"server snapshot resumes the second page");passed++;
    }
    private static void changedLibraryVersionRequiresRefresh() throws Exception {
        Fixture f=new Fixture(true);JSONObject first=f.client.likedSongsPage(choice(f),100);f.http.listVersion=3;
        fails(()->f.client.likedSongsPage(first.getString("nextCursor"),100),"歌单已变化");passed++;
    }
    private static void emptyLibraryIsACompletedSuccess() throws Exception {
        Fixture f=new Fixture(true);f.http.total=0;JSONObject empty=f.client.likedSongsPage(choice(f),100);
        check(empty.getInt("total")==0&&empty.getJSONArray("tracks").length()==0&&!empty.getBoolean("hasMore"),"empty is completed, not a failed read");passed++;
    }
    private static void invalidQualityHashesDoNotPretendToProveHighest() throws Exception {
        Fixture f=new Fixture(true);f.http.total=1;f.http.invalidQualityHash=true;
        JSONObject track=f.client.likedSongsPage(choice(f),100).getJSONArray("tracks").getJSONObject(0);
        check(f.http.metadataRequests==1,"invalid catalog resource hash triggers real metadata");
        check(hash(9001).equals(track.getString("highHash")),"invalid supplied hash replaced with real metadata");passed++;
    }
    private static void conceptOgg320ResourceRemainsIndependentQualityEvidence() throws Exception {
        Fixture f=new Fixture(true);f.http.total=1;f.http.unknownQuality=true;f.http.oggMetadata=true;f.http.audioGrade="0";f.http.audioHash=hash(9301);
        JSONObject track=f.client.likedSongsPage(choice(f),100).getJSONArray("tracks").getJSONObject(0);
        check(hash(9201).equals(track.getString("320Hash")),"MP3 320 evidence is not overwritten");
        check(hash(9301).equals(track.getString("ogg320Hash")),"Concept OGG 320 evidence retained independently");
        JSONObject audio=f.client.resolve(track,"320");
        check("320".equals(audio.getString("quality")),"q0 OGG media matches explicit OGG-320 resource hash");
        check("resource_hash".equals(audio.getJSONObject("sourceMetadata").getString("qualityEvidence")),"grade provenance remains resource-hash evidence");passed++;
    }
    private static void explicitLowGradeWinsOverOggHashEvidence() throws Exception {
        Fixture f=new Fixture(true);f.http.total=1;f.http.unknownQuality=true;f.http.oggMetadata=true;f.http.audioGrade="128";f.http.audioHash=hash(9301);
        JSONObject track=f.client.likedSongsPage(choice(f),100).getJSONArray("tracks").getJSONObject(0);
        JSONObject audio=f.client.resolve(track,"320");check("128".equals(audio.getString("quality")),"explicit 128 does not get promoted by OGG hash");passed++;
    }
    private static void unmatchedOggResourceRemainsUnknown() throws Exception {
        Fixture f=new Fixture(true);f.http.total=1;f.http.unknownQuality=true;f.http.oggMetadata=true;f.http.audioGrade="0";f.http.audioHash=hash(9401);
        JSONObject track=f.client.likedSongsPage(choice(f),100).getJSONArray("tracks").getJSONObject(0);
        check(f.client.resolve(track,"320").isNull("quality"),"unknown resource cannot borrow requested OGG grade");passed++;
    }
    private static String choice(Fixture f) throws Exception {return f.client.likedSongsPage("",100).getJSONArray("choices").getJSONObject(0).getString("cursor");}
    private static String hash(int n){return String.format(java.util.Locale.ROOT,"%032x",n);}
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private interface Work{void run()throws Exception;}
    private static void fails(Work work,String message)throws Exception{try{work.run();}catch(Exception failure){check(failure.getMessage()!=null&&failure.getMessage().contains(message),"meaningful error: "+message+"; "+failure);return;}throw new AssertionError("Expected "+message);}
    private static final class Fixture {
        final MemoryStore store=new MemoryStore();final FakeHttp http=new FakeHttp();final KugouConceptClient client=new KugouConceptClient(store,http);
        Fixture(boolean logged){if(logged)login();}
        void login(){store.put("kugou-concept","token","own-token");store.put("kugou-concept","userid","42");store.put("kugou-concept","dfid","fixture-device");store.put("kugou-concept","mid","fixture-mid");}
    }
    private static final class MemoryStore implements SessionStore {
        final Map<String,String> values=new HashMap<>();
        public String get(String p,String k){return values.get(p+":"+k);}
        public void put(String p,String k,String v){values.put(p+":"+k,v);}
        public void clear(String p){values.keySet().removeIf(k->k.startsWith(p+":"));}
    }
    private static final class Request {
        final String url;final Map<String,String> headers,query=new HashMap<>();final JSONObject json;
        Request(String url,Map<String,String> headers,byte[] body)throws Exception {
            this.url=url;this.headers=new HashMap<>(headers);json=body==null?new JSONObject():new JSONObject(new String(body,StandardCharsets.UTF_8));
            for(String pair:new URI(url).getRawQuery().split("&")){String[] p=pair.split("=",2);query.put(URLDecoder.decode(p[0],"UTF-8"),URLDecoder.decode(p.length>1?p[1]:"","UTF-8"));}
        }
    }
    private static final class FakeHttp implements HttpTransport {
        final List<Request> calls=new ArrayList<>();int total=1201,songPages,metadataRequests,listVersion=2;boolean unknownQuality,malformed,denied,defaultLiked,emptyMetadata,actualCloudShape,requireSnapshot,invalidQualityHash,oggMetadata;String audioGrade="",audioHash="";Work afterRequest;
        public Response request(String method,String url,Map<String,String> headers,byte[] body)throws Exception {
            Request r=new Request(url,headers,body);calls.add(r);JSONObject response=new JSONObject().put("status",1);
            if(afterRequest!=null){Work action=afterRequest;afterRequest=null;action.run();}
            if(url.contains("/v7/get_all_list?")) {
                if(malformed)return new Response(200,response.put("data",new JSONObject()).toString(),null);
                JSONArray lists=new JSONArray().put(new JSONObject().put("listid",11).put("name","Fixture A").put("count",total)).put(new JSONObject().put("listid",12).put("name","Fixture B").put("count",2));
                if(defaultLiked){lists.getJSONObject(0).put("type",0).put("is_def",1);lists.getJSONObject(1).put("type",0).put("is_def",2);}
                return new Response(200,response.put("data",new JSONObject().put("info",lists).put("list_count",2)).toString(),null);
            }
            if(url.contains("/v4/get_list_all_file_v3?")) {
                if(denied)return new Response(200,new JSONObject().put("status",0).put("error_code",400).toString(),null);
                songPages++;int page=r.json.getInt("page"),size=r.json.getInt("pagesize");JSONArray songs=new JSONArray();
                if(requireSnapshot&&page>1){check("snapshot-fixture".equals(r.json.optString("snap")),"server snap must be preserved");check(("upstream-"+(page-1)).equals(r.json.optString("cursor")),"server cursor must be preserved");}
                for(int i=(page-1)*size;i<Math.min(total,page*size);i++) {
                    JSONObject song=new JSONObject().put("hash",hash(i+1)).put("name","Fixture "+i).put("timelen",200000).put("album_id",20).put("album_audio_id",i+100).put("fileid",i+500);
                    if(actualCloudShape)song.put("timelen",i==0?260:157000).put("size",i==0?4158366:2520118).put("bitrate",128).put("singerinfo",new JSONArray().put(new JSONObject().put("name","Singer A")).put(new JSONObject().put("name","Singer B"))).put("albuminfo",new JSONObject().put("name","Synthetic album"));
                    if(!unknownQuality)song.put("res_hash",invalidQualityHash?"invalid":hash(9001+i));songs.put(song);
                }
                return new Response(200,response.put("data",new JSONObject().put("info",songs).put("count",total).put("list_ver",listVersion).put("snap","snapshot-fixture").put("cursor","upstream-"+page)).toString(),null);
            }
            if(url.contains("/v2/get_res_privilege/lite?")) {
                metadataRequests++;JSONArray resources=new JSONArray();
                for(int i=0;i<r.json.getJSONArray("resource").length();i++) {
                    JSONObject item=r.json.getJSONArray("resource").getJSONObject(i);
                    JSONObject resource=new JSONObject().put("hash",item.getString("hash")).put("relate_goods",new JSONArray().put(new JSONObject().put("quality","128").put("hash",item.getString("hash"))).put(new JSONObject().put("quality","high").put("hash",hash(9001+i))));
                    if(oggMetadata){resource.getJSONArray("relate_goods").put(new JSONObject().put("quality","320").put("hash",hash(9201)));resource.put("trans_param",new JSONObject().put("ogg_320_hash",hash(9301)));}
                    resources.put(resource);
                }
                return new Response(200,response.put("data",emptyMetadata?new JSONArray():resources).toString(),null);
            }
            if(url.contains("/v5/url?"))return new Response(200,new JSONObject().put("status",1).put("url",new JSONArray().put("https://sharefs.kugou.com/fixture.ogg")).put("q",audioGrade.isEmpty()?r.query.get("quality"):audioGrade).put("hash",audioHash).put("extName","ogg").put("timeLength",200).put("is_free_part",false).toString(),null);
            throw new AssertionError("Unexpected endpoint: "+new URI(url).getPath());
        }
    }
}
