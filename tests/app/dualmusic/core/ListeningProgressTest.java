package app.dualmusic.core;

import java.lang.reflect.InvocationTargetException;

/** Real-time/media-position evidence only; no Android device or network required. */
public final class ListeningProgressTest {
    private static int passed;
    public static void main(String[] args) throws Exception {
        initialPositionIsNotEvidence();
        normalPlaybackTriggersExactlyOnce();
        pausedTimeNeverCounts();
        seekAndBufferingNeverCount();
        unannouncedForwardJumpsAreRejected();
        reversePositionCannotCount();
        stalledMediaCannotCount();
        backwardClockBreaksContinuity();
        longSamplingGapCannotCount();
        invalidSamplesBreakContinuity();
        explicitInterruptPreservesOnlyPastEvidence();
        resetSeparatesPlayers();
        creditsTheSmallerMeasuredDelta();
        exactThresholdIsRequired();
        extremeValuesCannotOverflow();
        System.out.println("ListeningProgressTest: " + passed + " scenarios passed");
    }
    private static void initialPositionIsNotEvidence() throws Exception {
        Probe p=new Probe();eq(0,p.sample(50000,80000,true,false),"first sample only establishes anchor");
        check(!p.consume(),"opening already advanced track is not listening");passed++;
    }
    private static void normalPlaybackTriggersExactlyOnce() throws Exception {
        Probe p=new Probe();p.sample(0,0,true,false);eq(500,p.sample(500,500,true,false),"first actual half second");
        check(!p.consume(),"half second is insufficient");eq(1000,p.sample(1000,1000,true,false),"one actual second");
        check(p.consume(),"threshold fires");check(!p.consume(),"threshold consumed once");
        p.sample(1500,1500,true,false);check(!p.consume(),"later playback cannot re-fire for player");passed++;
    }
    private static void pausedTimeNeverCounts() throws Exception {
        Probe p=new Probe();p.sample(0,0,true,false);p.sample(500,500,true,false);p.sample(600,500,false,false);
        eq(500,p.sample(3000,500,false,false),"pause has no credit");eq(500,p.sample(3500,500,true,false),"resume needs a new anchor");
        eq(1000,p.sample(4000,1000,true,false),"only new actual playback adds");check(p.consume(),"partial evidence can span a pause");passed++;
    }
    private static void seekAndBufferingNeverCount() throws Exception {
        for(boolean playing:new boolean[]{false,true}){
            Probe p=new Probe();p.sample(0,0,true,false);eq(0,p.sample(500,90000,playing,true),"seek/buffer clears anchor");
            eq(0,p.sample(1000,90500,true,false),"post interruption needs fresh anchor");
            eq(500,p.sample(1500,91000,true,false),"only post-interruption progress counts");check(!p.consume(),"not enough real evidence");
        }passed++;
    }
    private static void unannouncedForwardJumpsAreRejected() throws Exception {
        Probe p=new Probe();p.sample(0,0,true,false);
        eq(0,p.sample(500,60000,true,false),"large forward seek rejected");eq(0,p.sample(1000,90000,true,false),"repeated seeks rejected");
        check(!p.consume(),"jumping to high positions does not qualify");eq(500,p.sample(1500,90500,true,false),"normal progress after jump can count");passed++;
    }
    private static void reversePositionCannotCount() throws Exception {
        Probe p=new Probe();p.sample(0,20000,true,false);eq(0,p.sample(500,10000,true,false),"backward seek has no credit");
        eq(500,p.sample(1000,10500,true,false),"fresh progress after backward seek");passed++;
    }
    private static void stalledMediaCannotCount() throws Exception {
        Probe p=new Probe();p.sample(0,1000,true,false);p.sample(500,1000,true,false);eq(0,p.sample(1000,1000,true,false),"isPlaying without movement insufficient");
        eq(500,p.sample(1500,1500,true,false),"past stalled time excluded");check(!p.consume(),"no threshold from stalled time");passed++;
    }
    private static void backwardClockBreaksContinuity() throws Exception {
        Probe p=new Probe();p.sample(1000,0,true,false);eq(0,p.sample(500,500,true,false),"clock regression rejected");
        eq(500,p.sample(1000,1000,true,false),"new valid segment accepted");passed++;
    }
    private static void longSamplingGapCannotCount() throws Exception {
        Probe p=new Probe();p.sample(0,0,true,false);eq(0,p.sample(10000,10000,true,false),"unobserved long interval rejected");
        check(!p.consume(),"background scheduler delay not listening proof");eq(500,p.sample(10500,10500,true,false),"normal sampling can recover");passed++;
    }
    private static void invalidSamplesBreakContinuity() throws Exception {
        Probe p=new Probe();p.sample(0,0,true,false);p.sample(100,-1,true,false);eq(0,p.sample(500,500,true,false),"negative media clears anchor");
        p.sample(-1,600,true,false);eq(0,p.sample(1000,1000,true,false),"negative clock clears anchor");passed++;
    }
    private static void explicitInterruptPreservesOnlyPastEvidence() throws Exception {
        Probe p=new Probe();p.sample(0,0,true,false);p.sample(400,400,true,false);p.interrupt();eq(400,p.observed(),"interruption preserves already observed time");
        eq(400,p.sample(500,90000,true,false),"post seek first sample no credit");eq(1000,p.sample(1100,90600,true,false),"partial actual segments accumulate");check(p.consume(),"real aggregate reaches threshold");passed++;
    }
    private static void resetSeparatesPlayers() throws Exception {
        Probe p=new Probe();p.sample(0,0,true,false);p.sample(1000,1000,true,false);check(p.consume(),"first player qualifies");
        p.reset();eq(0,p.observed(),"new player starts at zero");check(!p.consume(),"old player evidence not reused");
        p.sample(2000,0,true,false);p.sample(3000,1000,true,false);check(p.consume(),"new player can independently qualify");passed++;
    }
    private static void creditsTheSmallerMeasuredDelta() throws Exception {
        Probe p=new Probe();p.sample(0,0,true,false);eq(420,p.sample(500,420,true,false),"media lags wall time");
        eq(870,p.sample(1000,870,true,false),"only actual media movement counts");check(!p.consume(),"wall clock alone cannot qualify");
        eq(1070,p.sample(1200,1070,true,false),"subsequent confirmed movement");check(p.consume(),"threshold after evidence");passed++;
    }
    private static void exactThresholdIsRequired() throws Exception {
        Probe p=new Probe();p.sample(0,0,true,false);p.sample(999,999,true,false);check(!p.consume(),"999 ms not enough");
        p.sample(1000,1000,true,false);check(p.consume(),"exact 1000 ms enough");passed++;
    }
    private static void extremeValuesCannotOverflow() throws Exception {
        Probe p=new Probe();p.sample(Long.MAX_VALUE-500,0,true,false);eq(0,p.sample(1,Long.MAX_VALUE,true,false),"clock wrap/jump discarded");
        check(!p.consume(),"no overflow threshold");p.reset();p.sample(0,0,true,false);eq(0,p.sample(Long.MAX_VALUE,Long.MAX_VALUE,true,false),"extreme gap discarded");passed++;
    }
    private static void check(boolean value,String label){if(!value)throw new AssertionError(label);}
    private static void eq(long expected,long actual,String label){if(expected!=actual)throw new AssertionError(label+": expected "+expected+", got "+actual);}
    private static final class Probe {
        final Class<?> type;final Object instance;
        Probe() throws Exception {
            try{type=Class.forName("app.dualmusic.core.ListeningProgress");instance=type.getConstructor().newInstance();}
            catch(ClassNotFoundException missing){throw new AssertionError("Missing real-listening progress gate",missing);}
        }
        long sample(long time,long position,boolean playing,boolean blocked) throws Exception {
            return (Long)invoke("sample",new Class<?>[]{long.class,long.class,boolean.class,boolean.class},time,position,playing,blocked);
        }
        boolean consume() throws Exception{return (Boolean)invoke("consumeThreshold",new Class<?>[0]);}
        long observed() throws Exception{return (Long)invoke("observedMs",new Class<?>[0]);}
        void interrupt() throws Exception{invoke("interrupt",new Class<?>[0]);}
        void reset() throws Exception{invoke("reset",new Class<?>[0]);}
        Object invoke(String name,Class<?>[] parameters,Object...args) throws Exception {
            try{return type.getMethod(name,parameters).invoke(instance,args);}
            catch(InvocationTargetException failure){if(failure.getCause() instanceof Exception)throw (Exception)failure.getCause();throw new AssertionError(failure.getCause());}
        }
    }
}
