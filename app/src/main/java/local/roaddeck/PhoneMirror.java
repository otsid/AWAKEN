package local.roaddeck;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Point;
import android.hardware.display.*;
import android.media.projection.*;
import android.os.*;
import android.view.Display;
import android.view.Surface;
import java.io.IOException;

/** One explicit system grant, one virtual display. Keep frames in GPU memory. */
final class PhoneMirror {
    private final CarPlusRenderer renderer=new CarPlusRenderer();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final MediaProjection projection;
    private final DisplayManager displays;
    private final Display phone;
    private final Runnable stopped;
    private final int density;
    private VirtualDisplay output;
    private int width,height,limitW,limitH;
    private boolean pending,received,closed;

    private final MediaProjection.Callback callback=new MediaProjection.Callback(){
        @Override public void onStop(){revoked();}
        @Override public void onCapturedContentResize(int w,int h){resize(w,h);}
    };
    private final DisplayManager.DisplayListener rotation=new DisplayManager.DisplayListener(){
        public void onDisplayAdded(int id){}
        public void onDisplayRemoved(int id){}
        public void onDisplayChanged(int id){
            if(id==phone.getDisplayId()){
                Point size=new Point();phone.getRealSize(size);resize(size.x,size.y);
            }
        }
    };
    PhoneMirror(Main a,Intent consent,Runnable stopped){
        this.stopped=stopped;
        displays=a.getSystemService(DisplayManager.class);
        phone=a.getWindowManager().getDefaultDisplay();
        density=a.getResources().getDisplayMetrics().densityDpi;
        projection=a.getSystemService(MediaProjectionManager.class)
            .getMediaProjection(Activity.RESULT_OK,consent);
        if(projection==null)throw new IllegalStateException("projection unavailable");
    }
    synchronized void open(PxcWire.Profile target)throws IOException{
        if(closed)throw new IOException("stopped");
        limitW=target.width;limitH=target.height;
        Surface input=renderer.create(this::available);
        Point size=new Point();phone.getRealSize(size);
        resize(size.x,size.y);
        projection.registerCallback(callback,main);
        if(Build.VERSION.SDK_INT<34)displays.registerDisplayListener(rotation,main);
        output=projection.createVirtualDisplay("AWAKEN Mirror",width,height,density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,input,null,main);
        if(output==null)throw new IllegalStateException("virtual display unavailable");
    }
    private synchronized void resize(int w,int h){
        if(closed||w<=0||h<=0)return;
        int[] fit=LinkSize.fit(w,h,limitW,limitH);
        if(width==fit[0]&&height==fit[1])return;
        width=fit[0];height=fit[1];
        try{
            renderer.bufferSize(width,height);
            if(output!=null)output.resize(width,height,density);
        }catch(RuntimeException failed){main.post(this::revoked);}
    }
    private synchronized void available(){pending=true;notifyAll();}
    void attach(Surface encoder){renderer.attach(encoder);}
    void detach(){renderer.detach();}
    void draw(int w,int h)throws IOException{
        boolean update;
        int sourceW,sourceH;
        synchronized(this){
            long until=SystemClock.elapsedRealtime()+3500;
            while(!closed&&!pending&&!received){
                long left=until-SystemClock.elapsedRealtime();
                if(left<=0)throw new IOException("mirror timeout");
                try{wait(left);}catch(InterruptedException e){throw new IOException("stopped");}
            }
            if(closed)throw new IOException("stopped");
            update=pending;pending=false;received=true;
            sourceW=width;sourceH=height;
        }
        renderer.draw(update,sourceW,sourceH,w,h);
    }
    private void revoked(){
        synchronized(this){if(closed)return;}
        stopped.run();
    }
    synchronized void stop(){
        if(closed)return;
        closed=true;notifyAll();
        if(Build.VERSION.SDK_INT<34)displays.unregisterDisplayListener(rotation);
        projection.unregisterCallback(callback);
        if(output!=null)output.release();
        projection.stop();
    }
    void release(){try{stop();}finally{renderer.release();}}
}
