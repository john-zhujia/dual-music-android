package app.dualmusic.core;

/** Text and identity rules for song rows. This class never reads or changes song JSON. */
public final class TrackPresentation {
    private TrackPresentation() {}

    public static String providerLabel(String provider) {
        if ("netease".equals(provider)) return "网易云";
        if ("kugou-concept".equals(provider)) return "酷狗概念版";
        return "当前来源";
    }

    public static String qualityLabel(String quality) {
        return PlaybackPolicy.qualityRank(quality)>0?PlaybackPolicy.qualityLabel(quality):"";
    }

    /** Catalog metadata says what may be available; it must not masquerade as current playback quality. */
    public static String catalogQualityLabel(String quality) {
        String label=qualityLabel(quality);
        return label.isEmpty()?"":"可用"+label;
    }

    public static boolean sameTrack(String firstProvider,String firstId,String secondProvider,String secondId) {
        return firstProvider!=null&&!firstProvider.isEmpty()&&firstId!=null&&!firstId.isEmpty()
            &&firstProvider.equals(secondProvider)&&firstId.equals(secondId);
    }
}
