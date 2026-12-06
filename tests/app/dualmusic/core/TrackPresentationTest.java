package app.dualmusic.core;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Presentation-only track metadata rules shared by recycled Android rows. */
public final class TrackPresentationTest {
    public static void main(String[] args)throws Exception {
        Class<?> presentation;
        try{presentation=Class.forName("app.dualmusic.core.TrackPresentation");}
        catch(ClassNotFoundException missing){throw new AssertionError("TrackPresentation must describe Harbor row labels without mutating tracks",missing);}

        check("网易云".equals(call(presentation,"providerLabel",new Class<?>[]{String.class},"netease")),"NetEase label is readable");
        check("酷狗概念版".equals(call(presentation,"providerLabel",new Class<?>[]{String.class},"kugou-concept")),"Concept label is explicit");
        check("当前来源".equals(call(presentation,"providerLabel",new Class<?>[]{String.class},"")),"unknown provider has a neutral label");
        check("Hi-Res".equals(call(presentation,"qualityLabel",new Class<?>[]{String.class},"high")),"provider Hi-Res aliases share one label");
        check("可用无损".equals(call(presentation,"catalogQualityLabel",new Class<?>[]{String.class},"flac")),"catalog quality does not claim current playback quality");
        check("".equals(call(presentation,"catalogQualityLabel",new Class<?>[]{String.class},"")),"unknown catalog quality stays quiet");
        check((Boolean)call(presentation,"sameTrack",new Class<?>[]{String.class,String.class,String.class,String.class},"netease","42","netease","42"),"same provider and id mark the current row");
        check(!(Boolean)call(presentation,"sameTrack",new Class<?>[]{String.class,String.class,String.class,String.class},"netease","42","kugou-concept","42"),"provider remains part of row identity");
        check(!(Boolean)call(presentation,"sameTrack",new Class<?>[]{String.class,String.class,String.class,String.class},"","","",""),"empty identities never mark a current row");

        Class<?> theme=Class.forName("app.dualmusic.android.HarborTheme");
        check(theme.getField("ROW_COVER_DP").getInt(null)>=52,"row presentation uses the shared Harbor artwork scale");
        check(theme.getField("TOUCH_TARGET_DP").getInt(null)>=48,"row menu uses the shared accessible touch target");
        System.out.println("TrackPresentationTest: 11 scenarios passed");
    }
    private static Object call(Class<?> type,String name,Class<?>[] signature,Object...args)throws Exception{
        Method method=type.getMethod(name,signature);
        try{return method.invoke(null,args);}
        catch(InvocationTargetException wrapped){if(wrapped.getCause() instanceof Exception)throw(Exception)wrapped.getCause();throw new AssertionError(wrapped.getCause());}
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
