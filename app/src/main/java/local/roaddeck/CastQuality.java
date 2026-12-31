package local.roaddeck;

/** Adapt the pull cadence without changing negotiated dimensions or creating extra frames. */
final class CastQuality {
    // Processing headroom only. Pull cadence, timestamps and the media offer stay unchanged.
    static int encoderRate(int fps,boolean desktop,boolean compatible){
        return desktop&&!compatible&&fps>30&&fps<=60?fps*2:0;
    }
    static boolean responsive(long elapsed,boolean settingUp){
        return elapsed<(settingUp?24000:10000);
    }
    // Time is measured from the last decoder callback, never from repeat draws.
    static final long PAUSE_MS=8000;
    enum Video { LIVE, WAIT, DECODER_STALLED, LOST }
    static Video video(long now,long decoded,long awaitingDecode,long packet,long control){
        long quiet=now-decoded;
        if(quiet<PAUSE_MS)return Video.LIVE;
        // Give new traffic a chance to reach the surface after an idle page.
        if(awaitingDecode>0&&now-awaitingDecode>=PAUSE_MS&&now-packet<3000)return Video.DECODER_STALLED;
        if(quiet>=60000||quiet>=30000&&now-control>=8000&&now-packet>=3000)return Video.LOST;
        return Video.WAIT;
    }
    private final int maxFps,maxRate;
    private final boolean priority;
    private int level,slow,fast,frames;
    private long work,window;
    CastQuality(int fps,int bitrate,long now){this(fps,bitrate,now,false);}
    CastQuality(int fps,int bitrate,long now,boolean preferFrames){
        maxFps=fps;maxRate=bitrate;window=now;priority=preferFrames;
    }
    private int step(int n){return Math.min(maxFps,Math.max(15,maxFps*(4-n)/4));}
    int fps(){return priority?maxFps:step(level);}
    int bitrate(){return Math.min(maxRate,Math.max(250000,maxRate*(4-level)/4));}
    boolean sample(long now,long costMs){
        work+=Math.max(0,costMs);
        frames++;
        if(now-window<1500)return false;
        // Exclude deliberate pacing and the receiver's idle time. Include blocked socket writes.
        boolean late=work*fps()>1050L*frames;
        // Probe the next tier after 3 s with headroom. Priority adjusts bitrate only.
        boolean spare=work*(priority?maxFps:step(level-1))<975L*frames;
        slow=late?slow+1:0;
        fast=spare?fast+1:0;
        window=now;work=0;frames=0;
        if(slow>=2&&level<2)level++;
        else if(fast>=2&&level>0)level--;
        else return false;
        slow=fast=0;
        return true;
    }
}
