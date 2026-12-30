package local.roaddeck;

/** Monotonic timers. Movement inputs have already passed MotionGate and Main.record. */
final class RidePolicy {
    static final long STOP=180000,LOST=45000;
    private long lastPoint=-1,disconnected=-1,blockedUntil;
    private int count;
    private float distance;
    private boolean started;
    boolean paused(long now){return now<blockedUntil;}
    boolean interrupted(){return disconnected>=0;}
    static boolean canStart(int page,boolean dialog){
        return !dialog&&(page==0||page==1||page==2);
    }
    static boolean matches(String binding,String key){
        return binding!=null&&!key.isEmpty()&&binding.startsWith(key+"|");
    }
    static boolean confirmed(String binding,String address){
        return binding!=null&&!address.isEmpty()&&binding.contains("|"+address+"|");
    }
    int count(){return count;}
    void reset(long now,boolean manual){
        started=false;count=0;distance=0;lastPoint=disconnected=-1;
        if(manual)blockedUntil=now+STOP;
    }
    boolean movement(long now,float speed,float segment){
        if(started){lastPoint=now;return true;}
        if(now<blockedUntil||!Float.isFinite(speed)||speed<8f/3.6f||!Float.isFinite(segment)||segment<0){
            reset(now,false);return false;
        }
        if(lastPoint>=0&&now<=lastPoint)return false;
        if(lastPoint<0||now-lastPoint>12000||segment==0)reset(now,false);
        if(count>0)distance+=segment;
        count++;lastPoint=now;
        return started=count>=3&&distance>=20;
    }
    boolean shouldFinish(long now,boolean connected){
        if(!started){if(!connected)reset(now,false);return false;}
        if(now-lastPoint>=STOP||disconnected>=0&&now-disconnected>=LOST)return true;
        if(connected)disconnected=-1;
        else if(disconnected<0)disconnected=now;
        return false;
    }
    static boolean poll(boolean foreground,boolean visible,boolean cast,boolean enabled){
        return foreground&&enabled&&(visible||cast);
    }
    static final int LOW=1,HOT=2,SPREAD=4,FRONT=8,REAR=16;
    static boolean lowPressure(Double pressure,int limit){
        return limit>0&&pressure!=null&&pressure>=0&&pressure<limit/100.0;
    }
    static int alerts(int percent,Integer temp,int spread,Double front,Double rear,int[] limits){
        int flags=0;
        if(limits[0]>0&&percent>=0&&percent<=limits[0])flags|=LOW;
        if(limits[1]>0&&temp!=null&&temp>=limits[1])flags|=HOT;
        if(limits[2]>0&&spread>=limits[2])flags|=SPREAD;
        if(lowPressure(front,limits[3]))flags|=FRONT;
        if(lowPressure(rear,limits[4]))flags|=REAR;
        return flags;
    }
    private final long[] next=new long[5];
    private int last;
    int announce(int flags,long now){
        int result=0;
        for(int i=0;i<next.length;i++){
            int bit=1<<i;
            if((flags&bit)!=0&&(last&bit)==0&&now>=next[i]){
                next[i]=now+120000;result|=bit;
            }
        }
        last=flags;
        return result;
    }
}
