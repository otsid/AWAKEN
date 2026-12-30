package local.roaddeck;

/** GPS-only motion gate. A timer repaint is never another GPS observation.
 * Distances are metres from the independent motion anchor, not cumulative jitter. */
final class MotionGate {
    private long last=-1,anchorAt=-1;
    private int count,low,display=-1;
    private float originAccuracy,previous;
    private boolean moving,replace;
    boolean replaceAnchor(){return replace;}
    boolean moving(){return moving;}
    void reset(){
        last=anchorAt=-1;display=-1;count=low=0;previous=0;moving=replace=false;
    }
    private void anchor(long at,float accuracy){
        anchorAt=at;originAccuracy=accuracy;replace=true;count=0;
    }
    private int stationary(long at,float accuracy){
        anchor(at,accuracy);low=0;moving=false;previous=0;return display=0;
    }
    int observe(long at,float speed,float error,float accuracy,float distance){
        replace=false;
        if(at<=0||!Float.isFinite(speed)||speed<0||speed>=100||
                !Float.isFinite(accuracy)||accuracy<=0||accuracy>30||
                !Float.isFinite(distance)||distance<0){
            reset();return -1;
        }
        if(at<=last||last>=0&&at-last<350)return display;
        boolean gap=last<0||at-last>4500;
        float delta=gap?0:(at-last)*.001f;
        last=at;
        if(gap){
            moving=false;low=0;previous=0;anchor(at,accuracy);distance=0;
        }
        boolean known=Float.isFinite(error)&&error>0;
        float noise=known?error:0;
        float start=Math.max(1.05f,noise*1.8f);
        float stop=Math.max(.55f,noise*1.05f);
        if(speed<=stop)return stationary(at,accuracy);
        if(!moving&&speed<start)return stationary(at,accuracy);
        if(moving&&speed<start){
            if(++low>=2)return stationary(at,accuracy);
        }else low=0;
        float elapsed=(at-anchorAt)*.001f;
        float uncertainty=Math.max(accuracy,originAccuracy);
        if(!moving){
            count++;
            if(elapsed>8){anchor(at,accuracy);count=1;return display=0;}
            boolean strong=known&&noise<=.7f&&speed>=2.6f&&accuracy<=15;
            float needed=strong?1.4f:Math.max(2.3f,Math.min(8f,uncertainty*.35f));
            boolean plausible=distance>=needed&&distance>=speed*elapsed*.26f
                &&distance<=speed*elapsed*2.1f+Math.min(8f,uncertainty*.55f);
            boolean consistent=previous>0&&Math.abs(speed-previous)<=Math.max(2.6f,previous*.75f);
            previous=speed;
            if(!consistent||count<(strong?2:3)||elapsed<(strong?.7f:1.5f)||!plausible)return display=0;
            moving=true;anchor(at,accuracy);
        }else{
            // Ignore a single implausible upward spike. Do not turn it into a trip peak.
            if(speed>previous+Math.max(5f,delta*8f))return stationary(at,accuracy);
            if(elapsed>=3.5f){
                if(distance<Math.max(1.45f,elapsed*speed*.20f))return stationary(at,accuracy);
                anchor(at,accuracy);
            }
        }
        previous=speed;
        return display=Math.round(speed*3.6f);
    }
    static boolean reasonableDistance(float metres,double seconds,float mps){
        return seconds>0&&seconds<12&&metres>=0&&metres/seconds<85
            &&metres<=Math.max(6.0,mps*seconds*2.0+3.0);
    }
}
