package local.roaddeck;

/** Play the wind-up and strike once per departure, independent of GPS cadence. */
final class DoomMotion {
    // The exported tail dissolves into frames 97..101, so frame 102 follows 120.
    static final int LAST=120,IDLE=8,CRUISE=102;
    private static final int FPS=24,FADE=15;
    private long last=-1,slowSince=-1;
    private boolean moving,replay,reverse;
    private float pose;
    private int blend;

    void reset(){
        last=slowSince=-1;moving=replay=reverse=false;pose=blend=0;
    }
    void replay(){reset();replay=true;}
    boolean active(){return last>=0;}
    long delay(long now){return Math.max(0,((last+1)*1000+FPS-1)/FPS-now);}
    int index(){return Math.round(pose);}
    int restAlpha(){
        float t=blend/(float)FADE;
        return Math.round(255*t*t*(3-2*t));
    }
    int frame(long now,int speed,boolean enabled){
        if(!enabled){reset();return -1;}
        long tick=now*FPS/1000;
        if(tick<last)reset();
        if(speed>=5){
            moving=true;replay=false;slowSince=-1;
        }else if(moving&&speed<=2){
            if(slowSince<0)slowSince=now;
            if(now-slowSince>=1500){moving=false;slowSince=-1;blend=1;}
        }else slowSince=-1;

        // Decodes can also invalidate the view. Advance at most once per tick
        // and never skip a whole gesture after a delayed draw.
        int steps=last<0?0:(int)Math.min(2,tick-last);
        for(int i=0;i<steps;i++){
            if(blend>0){
                // Dissolve on stopping. Never pull the shock wave back into the hand.
                blend+=moving?-1:1;
                if(blend>=FADE){blend=0;pose=0;reverse=false;}
            }else if(replay||moving){
                pose+=replay?1:.80f+.20f*Math.min(1,Math.max(0,speed)/50f);
                if(index()>LAST)pose-=LAST-CRUISE+1;
                if(replay&&index()==LAST){replay=false;blend=1;}
            }else{
                pose+=reverse?-.5f:.5f;
                if(pose>=IDLE||pose<=0)reverse=!reverse;
            }
        }
        last=tick;
        return index();
    }
    static int previewSpeed(long ms){
        long t=ms%15000;
        if(t<2500)return Math.round(35*t/2500f);
        if(t<5500)return 35;
        if(t<8000)return 35+Math.round(35*(t-5500)/2500f);
        if(t<10000)return 70;
        if(t<12500)return Math.round(70*(12500-t)/2500f);
        return 0;
    }
}
