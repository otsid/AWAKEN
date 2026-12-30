package local.roaddeck;

import java.io.DataOutputStream;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** The only output is CarLife's hardware key channel. Never inject a system key. */
final class CarPlusControls {
    // APP_SELECT is a local action, never a CarLife wire code.
    static final int APP_SELECT=1001,APP_HOME=0x1e;
    private static final int CONFIRM=20;
    static final long SELECTION_MS=12000;
    private long sampleAt;
    private String feedback="";
    String feedback(){return feedback;}
    private final int[] actions=CastMapping.PLUS.defaults();
    private final ArrayBlockingQueue<Press> queue=new ArrayBlockingQueue<>(8);
    private final CastKeys.Gesture gesture=new CastKeys.Gesture(actions,this::enqueue);
    CarPlusControls(int[] settings){
        for(int i=0;i<Math.min(actions.length,settings.length);i++){
            if(CastMapping.PLUS.index(settings[i])>=0)actions[i]=settings[i];
        }
    }
    private volatile int epoch;
    private boolean waitRelease;
    private static final class Press {
        final int epoch,code,slot;
        final long at=System.nanoTime();
        final long eventAt;
        Press(int epoch,int code,int slot,long eventAt){this.epoch=epoch;this.code=code;this.slot=slot;this.eventAt=eventAt;}
    }
    static boolean allowed(int code){
        return code!=0&&code!=APP_SELECT&&CastMapping.PLUS.index(code)>=0;
    }
    private void enqueue(int slot){
        if(actions[slot]!=0)queue.offer(new Press(epoch,actions[slot],slot,sampleAt));
    }
    // Only called on the encoder thread, once for each NEW video request.
    void sample(int code,long now){
        if(code<0)return;
        if(code==Ae5Keys.INTERRUPT){gesture.reset();return;}
        if(code>5){reset(true);return;}
        if(waitRelease){waitRelease=code!=0;return;}
        sampleAt=now;
        gesture.sample(code,now);
    }
    void reset(boolean wait){
        epoch++;queue.clear();gesture.reset();waitRelease=wait;
    }
    // Only the writer advances the selection after a successful HOME write.
    // The source sends video, not a focused-app callback. BACK and resets disarm SET.
    private int selectionEpoch=-1;
    private long selectionAt;
    boolean sendNext(CarPlusWire protocol,DataOutputStream out)throws Exception{
        Press key=queue.poll(100,TimeUnit.MILLISECONDS);
        if(key==null||epoch!=key.epoch)return false;
        if(System.nanoTime()-key.at>500000000L){selectionEpoch=-1;return false;}
        int code=key.code;
        boolean selecting=selectionEpoch==key.epoch&&key.eventAt>=selectionAt&&key.eventAt-selectionAt<SELECTION_MS;
        if(code==APP_SELECT)code=selecting?CONFIRM:APP_HOME;
        protocol.button(out,code);
        feedback="最近发送 "+CastKeys.title(key.slot)+" → "+CastMapping.PLUS.labels[CastMapping.PLUS.index(code)];
        // Only successful directional actions extend an active selection. A late
        // arrow, a track shortcut or a clock reset must not arm a blind confirm.
        boolean direction=code==6||code==7||code>=21&&code<=24;
        if(code==APP_HOME||selecting&&direction){
            selectionEpoch=key.epoch;selectionAt=key.eventAt;
        }else selectionEpoch=-1;
        return true;
    }
}
