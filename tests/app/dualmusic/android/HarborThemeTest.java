package app.dualmusic.android;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** JVM checks for the Android-independent visual tokens used by every Harbor surface. */
public final class HarborThemeTest {
    private static final Class<?> THEME = loadTheme();

    public static void main(String[] args) throws Exception {
        foundationColorsAreOpaque();
        paletteHasSunsetAndHarborCharacter();
        textPairsRemainReadable();
        spacingScaleIsRegular();
        touchAndTypeTokensRemainAccessible();
        alphaUtilityPreservesRgb();
        blendUtilityClampsAndInterpolates();
        System.out.println("HarborThemeTest: 7 scenarios passed");
    }

    private static void foundationColorsAreOpaque() throws Exception {
        String[] names={"CANVAS","SURFACE","SURFACE_TINT","INK","MUTED","ACCENT","ACCENT_INK","ACCENT_SOFT",
                "SUNSET","SUNSET_SOFT","HARBOR","HARBOR_MID","SEA_GLASS","LINE","PLAYER_TEXT","PLAYER_MUTED"};
        for(String name:names)check((color(name)>>>24)==0xff,name+" must be an opaque reusable token");
    }

    private static void paletteHasSunsetAndHarborCharacter() throws Exception {
        int accent=color("ACCENT"),sunset=color("SUNSET"),harbor=color("HARBOR");
        check(red(accent)>green(accent)&&red(accent)>blue(accent),"accent must remain warm coral");
        check(red(sunset)>green(sunset)&&green(sunset)>blue(sunset),"sunset token must remain warm gold");
        check(blue(harbor)>green(harbor)&&green(harbor)>red(harbor),"harbor token must remain cool blue-black");
    }

    private static void textPairsRemainReadable() throws Exception {
        check(contrast(color("INK"),color("CANVAS"))>=7.0,"primary ink needs strong contrast on the warm canvas");
        check(contrast(color("MUTED"),color("CANVAS"))>=4.5,"metadata must remain readable on the warm canvas");
        check(contrast(color("PLAYER_TEXT"),color("HARBOR"))>=7.0,"player text needs strong contrast on the harbor background");
        check(contrast(0xffffffff,color("ACCENT"))>=4.5,"white labels on coral controls must meet normal-text contrast");
        check(contrast(color("ACCENT_INK"),color("ACCENT_SOFT"))>=4.5,"small coral labels need a darker accessible foreground on coral tint");
    }

    private static void spacingScaleIsRegular() throws Exception {
        int[] spaces={dimension("SPACE_1_DP"),dimension("SPACE_2_DP"),dimension("SPACE_3_DP"),dimension("SPACE_4_DP"),dimension("SPACE_5_DP"),dimension("SPACE_6_DP")};
        for(int i=0;i<spaces.length;i++)check(spaces[i]==(i+1)*4,"spacing tokens must follow a four-dp rhythm");
        check(dimension("RADIUS_SMALL_DP")<dimension("RADIUS_MEDIUM_DP")&&dimension("RADIUS_MEDIUM_DP")<dimension("RADIUS_LARGE_DP"),"corner radii must have a clear hierarchy");
    }

    private static void touchAndTypeTokensRemainAccessible() throws Exception {
        check(dimension("TOUCH_TARGET_DP")>=48,"interactive controls must keep a 48dp target");
        check(dimension("ROW_COVER_DP")>=52,"song artwork must remain visually useful");
        check(dimension("META_TEXT_SP")>=12,"metadata cannot return to unreadable 10sp labels");
        check(dimension("MINI_PLAYER_HEIGHT_DP")>=64,"mini player needs room for cover and controls");
    }

    private static void alphaUtilityPreservesRgb() throws Exception {
        int coral=color("ACCENT"),result=(Integer)method("withAlpha",int.class,int.class).invoke(null,coral,96);
        check((result>>>24)==96,"requested alpha is applied");
        check((result&0x00ffffff)==(coral&0x00ffffff),"changing alpha must preserve RGB");
        int clamped=(Integer)method("withAlpha",int.class,int.class).invoke(null,coral,999);
        check((clamped>>>24)==255,"alpha is clamped to the channel range");
    }

    private static void blendUtilityClampsAndInterpolates() throws Exception {
        Method blend=method("blend",int.class,int.class,float.class);int start=0xff000000,end=0xffffffff;
        check((Integer)blend.invoke(null,start,end,-1f)==start,"negative blend amounts clamp to the start");
        check((Integer)blend.invoke(null,start,end,2f)==end,"large blend amounts clamp to the end");
        int middle=(Integer)blend.invoke(null,start,end,.5f);
        check(Math.abs(red(middle)-128)<=1&&red(middle)==green(middle)&&green(middle)==blue(middle),"midpoint blend interpolates every channel");
    }

    private static Class<?> loadTheme(){
        try{return Class.forName("app.dualmusic.android.HarborTheme");}
        catch(ClassNotFoundException missing){throw new AssertionError("HarborTheme must provide the shared sunset-harbor design tokens",missing);}
    }
    private static int color(String name)throws Exception{return field(name).getInt(null);}
    private static int dimension(String name)throws Exception{return field(name).getInt(null);}
    private static Field field(String name)throws Exception{return THEME.getField(name);}
    private static Method method(String name,Class<?>...types)throws Exception{return THEME.getMethod(name,types);}
    private static double contrast(int foreground,int background)throws Exception{
        try{return((Double)method("contrastRatio",int.class,int.class).invoke(null,foreground,background)).doubleValue();}
        catch(InvocationTargetException wrapped){throw new AssertionError(wrapped.getCause());}
    }
    private static int red(int color){return(color>>>16)&255;}
    private static int green(int color){return(color>>>8)&255;}
    private static int blue(int color){return color&255;}
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
