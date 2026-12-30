package local.roaddeck;

/** Progress 0 -> 1 for ignition, 1 -> 0 for recovery. No frame counter or delayed audio. */
final class EvaTransition {
    static final int PREVIEW_MS=5000, RECOVER_MS=2400, DRIVE_MS=1600, LAST=71;
    static int pose(float p){return Math.max(0,Math.min(LAST,Math.round(p*LAST)));}
    private boolean ready,target;
    private long began,last;
    private int duration;
    private float origin,value;
    static float ease(float t){
        t=Math.min(1f,Math.max(0f,t));return t*t*(3f-2f*t);
    }
    static float range(float t,float lo,float hi){return ease((t-lo)/(hi-lo));}
    void reset(){ready=false;duration=0;}
    boolean running(){return duration>0;}
    float frame(long now,boolean burst,boolean play,boolean preview){
        float end=burst?1f:0f;
        if(!ready||!play||now<last||now-last>4500L&&!preview){
            target=burst;value=origin=end;duration=0;ready=true;last=now;return value;
        }
        last=now;
        if(duration>0){
            float f=(now-began)/(float)duration;
            if(f>=1f){value=target?1:0;duration=0;}
            else value=origin+((target?1:0)-origin)*Math.max(0,f);
        }
        if(target!=burst){
            target=burst;origin=value;began=now;
            duration=Math.round(Math.abs(end-origin)*(preview?(burst?PREVIEW_MS:RECOVER_MS):DRIVE_MS));
            if(duration<=0)value=end;
        }
        return value;
    }
    static int mix(int a,int b,float ratio){
        int k=Math.round(255*Math.max(0,Math.min(1,ratio))),j=255-k;
        return 0xff000000|(((a>>16&255)*j+(b>>16&255)*k+127)/255<<16)
            |(((a>>8&255)*j+(b>>8&255)*k+127)/255<<8)|((a&255)*j+(b&255)*k+127)/255;
    }
    static float bow(float p){return range(p,.015f,.32f)*(1-range(p,.39f,.58f));}
    static float strike(float p){return range(p,.36f,.505f)*(1-range(p,.52f,.77f));}
    static float flare(float p){return range(p,.22f,.43f)*(1-range(p,.52f,.86f));}
}
