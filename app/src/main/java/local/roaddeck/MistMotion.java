package local.roaddeck;

/** Only the portrait follows this clock. Speed, trip and GPS keep their real readings. */
final class MistMotion {
    // signedPower() has already discarded stale, cloud and unsigned samples.
    // An incoming current at rest can be a charger. Do not claim regenerative braking.
    enum Flow {
        SPEED("车速"), OUTPUT("动力输出"), RETURN("能量回收"), INPUT("电池充入"), IDLE("待机");
        final String label;
        Flow(String label){this.label=label;}
    }
    static Flow flow(double watts,int speed){
        if(!Double.isFinite(watts))return Flow.SPEED;
        if(watts<0)return speed>0?Flow.RETURN:Flow.INPUT;
        return watts>0?Flow.OUTPUT:Flow.IDLE;
    }
    static int bars(double watts,int speed,int count){
        if(!Double.isFinite(watts))return Math.round(RideWindow.fraction(speed)*count);
        double magnitude=Math.abs(watts);
        return magnitude==0?0:Math.max(1,(int)Math.round(count*(magnitude/(magnitude+1000))));
    }
    static float phase(long now,Flow flow){
        float t=(now%1600)/1600f;
        return flow==Flow.RETURN||flow==Flow.INPUT?1-t:t;
    }

    static final int LAST=119;
    private static final int FPS=24,CRUISE=99;
    private long last=-1,slowSince=-1;
    private boolean moving,returning;
    private float pose,fade;
    void reset(){
        last=slowSince=-1;moving=returning=false;pose=fade=0;
    }
    long delay(long now){
        return Math.max(0,((last+1)*1000+FPS-1)/FPS-now);
    }
    int frame(long now,int km,boolean enabled){
        if(!enabled){reset();return 0;}
        long tick=now*FPS/1000;
        if(tick<last)reset();
        if(km>=5){
            moving=true;slowSince=-1;
        }else if(km<=2&&moving){
            if(slowSince<0)slowSince=now;
            if(now-slowSince>=1500){moving=false;slowSince=-1;}
        }else slowSince=-1;
        // One full lift on departure, then stay in the moving section of the shot.
        // Never chase missed frames after the window has been hidden.
        int steps=last<0?0:(int)Math.min(2,tick-last);
        for(int i=0;i<steps;i++){
            if(moving&&fade==0){
                float rate=.72f+.28f*Math.min(1,Math.max(0,km)/50f);
                pose+=returning?-rate:rate;
                if(pose>=LAST){returning=true;pose=LAST;}
                if(returning&&pose<=CRUISE){returning=false;pose=CRUISE;}
            }else if(moving){
                fade=Math.max(0,fade-1/14f);
            }else if(pose>0){
                // Fade back to the resting portrait. Reversing the entire shot
                // would pull the released butterflies back into the sleeve.
                fade+=1/14f;
                if(fade>=1){pose=fade=0;returning=false;}
            }
        }
        last=tick;
        return Math.round(pose);
    }
    boolean active(){return moving||pose>0;}
    float restOpacity(){return fade*fade*(3-2*fade);}
}
