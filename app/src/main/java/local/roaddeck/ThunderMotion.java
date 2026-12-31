package local.roaddeck;

/** Smooth the ruler only. The numeric readout always uses the latest sample. */
final class ThunderMotion {
    static final int FPS=24,SHOT_MS=5000,LAST=SHOT_MS*FPS/1000-1;
    // The preview plays one take in each layout. Live telemetry has its own clock.
    static int frame(long elapsed,boolean preview){
        if(elapsed<0||elapsed>=(preview?2:1)*SHOT_MS)return -1;
        return (int)(elapsed%SHOT_MS)*FPS/1000;
    }
    // Light page transitions do not disable speed feedback. The full clip
    // is still reserved for a parked vehicle without active guidance.
    static boolean enabled(boolean themed,DeckTiming.Dial effects){
        return themed&&effects!=DeckTiming.Dial.OFF;
    }
    static boolean parked(int speed,boolean navigating,boolean riding){
        return speed<=2&&!navigating&&!riding;
    }
    static long delay(long elapsed){
        long next=elapsed*FPS/1000+1;
        return (next*1000+FPS-1)/FPS-elapsed;
    }
    static float previewLevel(long elapsed){
        return DeckTiming.resize((elapsed-SHOT_MS+200)/400f);
    }
    static int previewSpeed(long elapsed){
        // Keep both lightning peaks at the same speed for a side-by-side comparison.
        float km=68*DeckTiming.resize(elapsed/2100f)+40*DeckTiming.resize((elapsed-7800)/850f);
        return Math.round(km-40*DeckTiming.resize((elapsed-9100)/900f));
    }
    private float from;
    private int to=-1;
    private long start;
    void read(int km,long now){
        from=km<0||to<0?km:speed(now,true);
        to=km;start=now;
    }
    boolean changing(long now){return from!=to&&now-start<250;}
    float speed(long now,boolean moving){
        if(!moving||!changing(now))return to;
        float u=Math.max(0,now-start)/250f;
        return from+(to-from)*u*u*(3-2*u);
    }
    static float rulerX(float km){return 386+594*Math.max(0,Math.min(km,120))/120f;}
    static float rulerY(float x){
        return 430-102*(float)Math.pow(Math.max(0,(x-611)/550f),2.82);
    }
    static int ticks(float km){return km<=0?0:Math.min(61,1+(int)(km/2));}
    static int percent(String value){
        try{
            int n=Integer.parseInt(value.replace("%","").trim());
            return n>=0&&n<=100?n:-1;
        }catch(NumberFormatException bad){return -1;}
    }
    static int light(long elapsed,int km,boolean animate){
        if(!animate||km<=0&&elapsed>=2200)return 208;
        double cycle=km<=0?2200:2500-Math.min(km,120)*9;
        return 208-(int)(46*Math.sin(elapsed*2*Math.PI/cycle));
    }
}
