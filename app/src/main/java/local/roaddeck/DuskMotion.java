package local.roaddeck;

/** One-shot entrance, reversible split layout and a ten-second window of signed BLE samples. */
final class DuskMotion {
    static final int SLOTS=41;
    private final float[] watts=new float[SLOTS];
    private final long[] times=new long[SLOTS];
    private long started=-1,changed=-1;
    private boolean entered;
    private float from;
    int page;
    static float ease(float x){
        x=Math.max(0,Math.min(1,x));return x*x*(3-2*x);
    }
    float enter(long now,boolean animate,int speed){
        if(started<0)started=now;
        if(!animate||speed>2||now-started>=1150)entered=true;
        if(entered)return 1;
        return ease((now-started)/1150f);
    }
    void next(long now,boolean animate){
        from=split(now,animate);page=(page+1)%3;changed=now;
    }
    float split(long now,boolean animate){
        float target=page==0?0:1;
        if(!animate||changed<0)return target;
        return from+(target-from)*ease((now-changed)/310f);
    }
    float reveal(long now,boolean animate){
        return !animate||changed<0?1:ease((now-changed)/310f);
    }
    void reset(){page=0;entered=false;started=changed=-1;java.util.Arrays.fill(times,0);}
    static boolean signed(AntStatus b,long now){
        return b!=null&&!b.cloud&&b.fresh(now)&&!b.magnitudeOnly&&Double.isFinite(b.watts);
    }
    static boolean recovery(int speed,AntStatus b,long now){
        return speed>2&&signed(b,now)&&b.state==2&&b.watts<0;
    }
    void record(AntStatus b,long now){
        if(!signed(b,now)){java.util.Arrays.fill(times,0);return;}
        long tick=b.time/250;
        int slot=(int)(tick%SLOTS);
        times[slot]=tick+1;watts[slot]=(float)b.watts;
    }
    float value(long now,int age){
        long tick=now/250-age;
        if(tick<0||age<0||age>=SLOTS)return Float.NaN;
        int slot=(int)(tick%SLOTS);
        return times[slot]==tick+1?watts[slot]:Float.NaN;
    }
}
