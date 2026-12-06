package app.dualmusic.core;

/**
 * Conservative progress evidence for one MediaPlayer/recording. Call on one owner
 * thread with a monotonic clock and the player's actual position, never a seek
 * target or UI preview. This measures observed progress, not audio output volume.
 */
public final class ListeningProgress {
    public static final long THRESHOLD_MS=1000;
    private static final long MAX_SAMPLE_GAP_MS=2000;
    private long observed,previousTime,previousPosition;
    private boolean anchored,consumed;

    /** Paused/loading/seeking/buffering samples break continuity without erasing prior evidence. */
    public long sample(long monotonicMs,long mediaPositionMs,boolean isPlaying,boolean seekingOrBuffering){
        if(!isPlaying||seekingOrBuffering||monotonicMs<0||mediaPositionMs<0){interrupt();return observed;}
        if(!anchored){anchor(monotonicMs,mediaPositionMs);return observed;}
        long timeDelta=monotonicMs-previousTime,positionDelta=mediaPositionMs-previousPosition;
        anchor(monotonicMs,mediaPositionMs);
        if(timeDelta<=0||timeDelta>MAX_SAMPLE_GAP_MS||positionDelta<=0)return observed;
        // Position reads can jitter slightly around the wall-clock interval. Large
        // forward jumps must never count as playback, even if a seek flag was lost.
        long tolerance=Math.max(40,timeDelta/10);
        if(positionDelta>timeDelta+tolerance)return observed;
        long confirmed=Math.min(timeDelta,positionDelta);
        observed=observed>Long.MAX_VALUE-confirmed?Long.MAX_VALUE:observed+confirmed;
        return observed;
    }

    /** Returns true at most once until reset; caller still validates player/account lifetime. */
    public boolean consumeThreshold(){
        if(consumed||observed<THRESHOLD_MS)return false;
        consumed=true;return true;
    }

    public long observedMs(){return observed;}

    /** Call at the beginning of seeks, pauses, buffering, and any unobserved playback gap. */
    public void interrupt(){anchored=false;}

    /** Required for every new player, source, or recording. */
    public void reset(){observed=0;consumed=false;interrupt();}

    private void anchor(long time,long position){previousTime=time;previousPosition=position;anchored=true;}
}
