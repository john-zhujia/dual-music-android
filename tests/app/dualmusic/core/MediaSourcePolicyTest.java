package app.dualmusic.core;

public final class MediaSourcePolicyTest {
    public static void main(String[] args) {
        check(MediaSourcePolicy.isAllowed("https://cdn.example/song.flac?key=fixture"),"valid HTTPS media remains allowed");
        check(MediaSourcePolicy.isOfficialHttp("http://fs.youthandroid.kugou.com/a/song.flac?key=fixture"),"original Concept primary");
        check(MediaSourcePolicy.isOfficialHttp("http://fs.youthandroid2.kugou.com:80/a/song.mp3?key=fixture"),"original Concept backup default port");
        check(!MediaSourcePolicy.isAllowed("http://fs.youthandroid.kugou.com.evil.test/a.mp3"),"domain suffix spoof");
        check(!MediaSourcePolicy.isAllowed("http://sub.fs.youthandroid.kugou.com/a.mp3"),"no subdomain wildcard");
        check(!MediaSourcePolicy.isAllowed("http://fs.youthandroid.kugou.com:8080/a.mp3"),"no arbitrary ports");
        check(!MediaSourcePolicy.isAllowed("http://token@fs.youthandroid.kugou.com/a.mp3"),"no embedded credentials");
        check(!MediaSourcePolicy.isAllowed("http://fs.youthandroid.kugou.com/api/login"),"media paths only");
        check(!MediaSourcePolicy.isAllowed("http://fs.youthandroid.kugou.com/a.mp3#fragment"),"no fragments");
        check(!MediaSourcePolicy.isAllowed("http://gateway.kugou.com/a.mp3"),"account APIs remain HTTPS");
        check(!MediaSourcePolicy.isAllowed("file:///sdcard/a.mp3"),"no local media URI injection");
        check(!MediaSourcePolicy.isAllowed("https://user:password@cdn.example/song.mp3"),"HTTPS credentials rejected too");
        check(!MediaSourcePolicy.isAllowed(null),"null rejected");
        System.out.println("MediaSourcePolicyTest: 13 scenarios passed");
    }
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
