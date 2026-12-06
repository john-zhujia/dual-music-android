package app.dualmusic.core;

import java.lang.reflect.InvocationTargetException;
import org.json.JSONObject;

/** Real cloud metadata regression plus conservative bounds against wrong lyric recordings. */
public final class LyricsMatcherTest {
    private static int passed;
    public static void main(String[] args) throws Exception {
        JSONObject cloud=song("周杰伦 - 等你下课 (with 杨瑞代).mp3","周杰伦",270000);
        JSONObject duet=song("等你下课 (with 杨瑞代)","周杰伦 / 杨瑞代",270153);
        check(match(cloud,duet),"reported filename and explicit duet credits match");
        check(match(cloud,song("等你下课 (with 杨瑞代)","周杰伦",270153)),"official KG lyric candidate with credit only in title matches");
        check(!SongMatcher.sameRecording(cloud,duet),"audio recording matching remains unchanged");
        check(match(song("Example (feat. B)","A",200000),song("Example","B / A",200000)),"parenthetical feat becomes full credits");
        check(match(song("Example featuring B","A",200000),song("Example","A / B",200000)),"explicit featuring suffix becomes full credits");
        check(match(song("Example feat. B","A",200000),song("Example (with B)","B / A",200000)),"explicit feat suffix normalized");
        check(!match(cloud,song("等你下课 (with 其他人)","周杰伦 / 其他人",270000)),"a shared lead singer cannot substitute another collaborator");
        check(!match(cloud,song("等你下课","周杰伦",270000)),"a duet cannot substitute missing collaborator credits");
        check(!match(song("A - Example.mp3","B",200000),song("Example","B",200000)),"unverified filename performer prefix is retained");
        check(!match(song("A - Example","A",200000),song("Example","A",200000)),"a literal title prefix without file extension is retained");
        check(!match(song("Example.mp3","A",200000),song("Example","A",200000)),"file extension alone cannot rewrite a title");
        check(!match(song("Stay With Me","A",200000),song("Stay","A / Me",200000)),"ordinary English with text remains title content");
        check(!match(song("Example (Live)","A",200000),song("Example","A",200000)),"live title suffix retained");
        check(!match(song("Example (Remix)","A",200000),song("Example","A",200000)),"remix title suffix retained");
        check(!match(song("Example (翻唱)","A",200000),song("Example","A",200000)),"cover title suffix retained");
        check(!match(song("Example","A",200000).put("version","Studio"),song("Example","A",200000).put("version","Live")),"explicit versions remain strict");
        check(!match(song("Example","A",200000).put("versionName","Remix"),song("Example","A",200000)),"missing separate remix version is not assumed");
        check(!match(song("Example (with B)","A",200000),song("Example","A / C",200000)),"partial artist credits rejected");
        check(!match(song("Example","AC/DC",200000),song("Example","AC / DC",200000)),"slash band names preserved");
        check(!match(song("Example","Earth, Wind & Fire",200000),song("Example","Earth / Wind / Fire",200000)),"comma ampersand band names preserved");
        check(!match(song("Example","A",0),song("Example","A",200000)),"unknown duration is not guessed");
        check(!match(song("Example","",200000),song("Example","A",200000)),"unknown primary artist is not invented");
        check(!match(song("Example (with B)"," / ",200000),song("Example","B",200000)),"separator-only primary artist cannot be replaced by featured credit");
        check(!match(song("Example (with ;)","A",200000),song("Example","A",200000)),"empty featured credit cannot erase title content");
        check(!match(song("Example","A",200000),song("Example","A",204001)),"existing two-percent duration boundary retained");
        check(!match(song("Example","A",600000),song("Example","A",605001)),"duration tolerance remains capped at five seconds");
        String before=cloud.toString();match(cloud,duet);check(before.equals(cloud.toString()),"original metadata is never mutated");
        System.out.println("LyricsMatcherTest: "+passed+" scenarios passed");
    }
    private static boolean match(JSONObject first,JSONObject second)throws Exception {
        try {return (Boolean)Class.forName("app.dualmusic.core.LyricsMatcher").getMethod("sameRecording",JSONObject.class,JSONObject.class).invoke(null,first,second);}
        catch(ClassNotFoundException missing){throw new AssertionError("Lyric-only canonical matching is missing",missing);}
        catch(InvocationTargetException failed){if(failed.getCause() instanceof Exception)throw(Exception)failed.getCause();throw(Error)failed.getCause();}
    }
    private static JSONObject song(String title,String artist,long duration)throws Exception{return new JSONObject().put("title",title).put("artist",artist).put("durationMs",duration);}
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);passed++;}
}
