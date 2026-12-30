package local.roaddeck;

import android.content.Intent;
import android.graphics.Canvas;
import android.os.*;
import android.view.Surface;

/** Local-only AWAKEN/1. The panel owns the output Surface and the vehicle connection. */
final class GeometryLink {
    static final String ACTION="local.roaddeck.action.PANEL_V1";
    static final String PANEL="io.github.lswlc33.zeehocoui.test";
    static final String PARALLEL="io.github.lswlc33.zeehocoui.awaken";
    static boolean isPanel(String name){return PANEL.equals(name)||PARALLEL.equals(name);}
    private static final int HELLO=1,DISPLAY=2,KEY=3,STOP=4;
    private final Main a;
    private final Messenger peer,inbox;
    private final int uid;
    private volatile Ae5Keys.PanelInput keys=new Ae5Keys.PanelInput();
    private final Runnable timeout=this::end;
    private final IBinder.DeathRecipient death;
    private DriveDialog prompt;
    private volatile boolean closed,approved;
    private Surface target;
    private int fps=30;
    private boolean drawing;

    static boolean offer(Main a,Intent intent){
        if(intent==null||!ACTION.equals(intent.getAction()))return false;
        a.background.post(()->{
            try{
                Messenger peer=intent.getParcelableExtra("panel");
                if(peer==null||!a.visible||a.isFinishing())return;
                String panel=intent.getStringExtra("panelPackage");
                if(panel==null)panel=PANEL; // Original adapter did not identify the variant.
                if(!isPanel(panel))return;
                new GeometryLink(a,peer,a.getPackageManager().getPackageUid(panel,0));
            }catch(Exception unavailable){a.tell("请从几何面板适配版启动 AWAKEN");}
        });
        return true;
    }
    private GeometryLink(Main main,Messenger peer,int uid)throws RemoteException{
        a=main;this.peer=peer;this.uid=uid;
        inbox=new Messenger(new Handler(Looper.getMainLooper(),this::receive));
        death=()->a.timer.post(this::end);
        peer.getBinder().linkToDeath(death,0);
        a.timer.postDelayed(timeout,45000);
        Message hello=Message.obtain(null,HELLO,CastSize.WIDTH,CastSize.HEIGHT);
        hello.replyTo=inbox;
        try{peer.send(hello);}catch(RemoteException dead){close();throw dead;}
    }
    private boolean receive(Message msg){
        if(closed||msg.sendingUid!=uid)return true;
        if(msg.what==STOP){end();return true;}
        if(msg.what==KEY&&approved){
            long now=SystemClock.elapsedRealtime();
            // Legacy panels do not include the arrival time at the instrument
            // callback. At least exclude time spent waiting in our own UI queue.
            long queued=msg.getWhen();
            long fallback=queued>0?now-Math.max(0,SystemClock.uptimeMillis()-queued):now;
            Bundle data=msg.peekData();
            long at=data==null?fallback:data.getLong("awaken.keyAt",fallback);
            keys.panelEvent(msg.arg1,msg.arg2,at,now);
            return true;
        }
        if(msg.what!=DISPLAY||target!=null||!(msg.obj instanceof Surface))return true;
        target=(Surface)msg.obj;
        fps=msg.arg1==60?60:30;
        if(!target.isValid()||!a.visible||a.isFinishing()||!a.dialogs.isEmpty()||a.casting()||a.roadMap.driving()){
            end();return true;
        }
        prompt=new DriveDialog.Builder(a).setTitle("向几何面板共享 AWAKEN？")
            .setMessage("仅共享 AWAKEN 桌面，含车辆位置与行程。几何面板可预览、投放到仪表并转发五键。后台和息屏时继续，可从通知停止。")
            .setNegativeButton("取消",null)
            .setPositiveButton("共享桌面",(d,i)->{
                if(closed||!target.isValid())return;
                a.timer.removeCallbacks(timeout);
                approved=a.settings.cast.beginPanel(this);
                if(!approved)end();
            }).create();
        prompt.setOnDismissListener(d->{prompt=null;if(!approved)end();});
        prompt.show();
        return true;
    }
    long periodNanos(){return 1_000_000_000L/fps;}
    void input(Ae5Keys.PanelInput input){keys=input;}
    boolean render(DesktopFrame frame,long now){
        if(closed||!approved||!frame.copy(keys.sample(now)))return false;
        synchronized(this){
            if(closed||!target.isValid())return false;
            drawing=true;
        }
        try{
            Canvas canvas=target.lockCanvas(null);
            try{
                if(canvas.getWidth()!=CastSize.WIDTH||canvas.getHeight()!=CastSize.HEIGHT)return false;
                frame.draw(canvas);
            }finally{target.unlockCanvasAndPost(canvas);}
        }finally{
            synchronized(this){drawing=false;if(closed)target.release();}
        }
        return true;
    }
    private void end(){
        if(closed)return;
        a.settings.cast.endPanel(this);close();
    }
    void close(){
        if(closed)return;
        synchronized(this){
            closed=true;
            if(!drawing&&target!=null)target.release();
        }
        a.timer.removeCallbacks(timeout);
        if(approved)PxcLog.panelKeys(a,keys.summary());
        try{peer.getBinder().unlinkToDeath(death,0);}catch(java.util.NoSuchElementException dead){}
        try{peer.send(Message.obtain(null,STOP));}catch(RemoteException ignored){}
        if(prompt!=null&&prompt.isShowing())prompt.dismiss();
    }
}
