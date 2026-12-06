package app.dualmusic.android;

/** Android-independent sunset-harbor palette and sizing tokens. */
public final class HarborTheme {
    private HarborTheme() {}

    public static final int CANVAS = 0xfffff8f5;
    public static final int SURFACE = 0xffffffff;
    public static final int SURFACE_TINT = 0xffffeee9;
    public static final int INK = 0xff251f23;
    public static final int MUTED = 0xff70636a;
    public static final int ACCENT = 0xffd13b54;
    /** Dark coral for small text and icons shown on pale coral surfaces. */
    public static final int ACCENT_INK = 0xffa92c43;
    public static final int ACCENT_SOFT = 0xffffe5e7;
    public static final int SUNSET = 0xfff4ad55;
    public static final int SUNSET_SOFT = 0xffffddb0;
    public static final int HARBOR = 0xff173742;
    public static final int HARBOR_MID = 0xff315e68;
    public static final int SEA_GLASS = 0xff7eaaa7;
    public static final int LINE = 0xffeadfdd;
    public static final int PLAYER_TEXT = 0xfffffbfa;
    public static final int PLAYER_MUTED = 0xffd7c8ca;

    public static final int SPACE_1_DP = 4;
    public static final int SPACE_2_DP = 8;
    public static final int SPACE_3_DP = 12;
    public static final int SPACE_4_DP = 16;
    public static final int SPACE_5_DP = 20;
    public static final int SPACE_6_DP = 24;
    public static final int SCREEN_GUTTER_DP = 20;
    public static final int TOUCH_TARGET_DP = 48;
    public static final int ROW_COVER_DP = 54;
    public static final int MINI_PLAYER_HEIGHT_DP = 68;
    public static final int BOTTOM_NAV_HEIGHT_DP = 62;
    public static final int RADIUS_SMALL_DP = 10;
    public static final int RADIUS_MEDIUM_DP = 18;
    public static final int RADIUS_LARGE_DP = 28;
    public static final int META_TEXT_SP = 12;
    public static final int BODY_TEXT_SP = 15;
    public static final int SECTION_TEXT_SP = 22;
    public static final int HERO_TEXT_SP = 28;

    public static int withAlpha(int color, int alpha) {
        int bounded = Math.max(0, Math.min(255, alpha));
        return (bounded << 24) | (color & 0x00ffffff);
    }

    public static int blend(int start, int end, float amount) {
        float bounded = Math.max(0f, Math.min(1f, amount));
        int alpha = channel(start, 24, end, bounded);
        int red = channel(start, 16, end, bounded);
        int green = channel(start, 8, end, bounded);
        int blue = channel(start, 0, end, bounded);
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }

    public static double contrastRatio(int foreground, int background) {
        int opaqueBackground = composite(background, 0xffffffff);
        int opaqueForeground = composite(foreground, opaqueBackground);
        double light = luminance(opaqueForeground);
        double dark = luminance(opaqueBackground);
        if (light < dark) { double swap = light; light = dark; dark = swap; }
        return (light + .05d) / (dark + .05d);
    }

    private static int channel(int start, int shift, int end, float amount) {
        int first = (start >>> shift) & 255;
        int second = (end >>> shift) & 255;
        return Math.round(first + (second - first) * amount);
    }

    private static int composite(int foreground, int background) {
        int alpha = (foreground >>> 24) & 255;
        if (alpha == 255) return foreground;
        if (alpha == 0) return background | 0xff000000;
        float amount = alpha / 255f;
        int red = Math.round(((foreground >>> 16) & 255) * amount + ((background >>> 16) & 255) * (1f - amount));
        int green = Math.round(((foreground >>> 8) & 255) * amount + ((background >>> 8) & 255) * (1f - amount));
        int blue = Math.round((foreground & 255) * amount + (background & 255) * (1f - amount));
        return 0xff000000 | (red << 16) | (green << 8) | blue;
    }

    private static double luminance(int color) {
        return .2126d * linear((color >>> 16) & 255)
                + .7152d * linear((color >>> 8) & 255)
                + .0722d * linear(color & 255);
    }

    private static double linear(int value) {
        double channel = value / 255d;
        return channel <= .04045d ? channel / 12.92d : Math.pow((channel + .055d) / 1.055d, 2.4d);
    }
}
