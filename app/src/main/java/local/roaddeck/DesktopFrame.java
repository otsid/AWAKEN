package local.roaddeck;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Paint;
import android.view.PixelCopy;
import android.view.View;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Only the RoadDeck activity or its private presentation. No system capture, other windows or input injection. */
final class DesktopFrame {
    private final Main host;
    private final DesktopControls controls;
    private Bitmap pixels;
    private Bitmap staging,mapBuffer;
    private volatile Copy current;
    private volatile boolean fastDesktop;
    void fastDesktop(boolean value){fastDesktop=value;}
    void resetInput(){host.timer.post(()->{if(allowed())controls.cancelRemote();});}
    private int sourceWidth,sourceHeight;
    private int targetWidth,targetHeight;
    private int panelHeight=CastSize.HEIGHT;
    private volatile int requestedHeight=CastSize.HEIGHT;
    void panelHeight(int height){requestedHeight=height;}
    private final Paint filter=new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect destination=new Rect();
    int width(){return sourceWidth;}
    int height(){return sourceHeight;}
    // Called on the stream thread before the first capture. OEM keeps its AE5 composition.
    void linkSize(PxcWire.Profile profile){
        targetWidth=profile.width;targetHeight=profile.height;
        resize(sourceWidth,sourceHeight);
    }
    private void resize(int w,int h){
        sourceWidth=w;sourceHeight=h;
        int[] size=targetWidth==0?CastSize.fit(w,h,panelHeight):LinkSize.fit(w,h,targetWidth,targetHeight);
        pixels=Bitmap.createBitmap(size[0],size[1],Bitmap.Config.ARGB_8888);
        staging=null;
    }
    private final int[] origin=new int[2];
    private final Rect source=new Rect();
    private final Ae5Frame panel=new Ae5Frame();
    private volatile boolean closed;

    DesktopFrame(Main a,DesktopControls controls){
        this.controls=controls;
        host=a;
        resize(a.background.getWidth(),a.background.getHeight());
    }
    void close(){closed=true;}
    private boolean allowed(){
        return !closed&&host.casting()&&CastKeys.allowedPage(host.screen,host.vehicle.castPage())
            &&!host.isFinishing()&&!host.isDestroyed();
    }
    // During the handoff both surfaces can briefly be unavailable. Retry the frame,
    // never the key, and never fall back to capturing the system display.
    private final class Copy implements Runnable {
        final CountDownLatch ready=new CountDownLatch(1);
        volatile boolean copied;
        boolean active(){return current==this&&allowed();}
        int code;
        Copy(int code){this.code=code;}
        void retry(){
            if(active())host.timer.postDelayed(this,32);
            else ready.countDown();
        }
        // Copy only the visible map from our own window. A map may be inside a scroll view.
        private boolean mapBounds(View map,Rect area){
            if(!map.isAttachedToWindow()||!map.isShown()||map.getRootView()!=host.background.getRootView()
                ||!map.getLocalVisibleRect(area))return false;
            map.getLocationInWindow(origin);area.offset(origin[0],origin[1]);
            host.background.getLocationInWindow(origin);
            return area.intersect(origin[0],origin[1],origin[0]+sourceWidth,origin[1]+sourceHeight);
        }
        private void compose(Bitmap map){
            if(!active()){ready.countDown();return;}
            if(!panel.prepare(host,controls,pixels.getHeight(),panelHeight,map,fastDesktop)){retry();return;}
            copied=true;ready.countDown();
        }
        private void copyMap(View map){
            int page=host.screen,vehicle=host.vehicle.castPage();
            boolean full=host.fullMap,drive=host.roadMap.driving();
            android.view.Window window=host.settings.cast.window();
            Rect bounds=new Rect(source);
            int w=CastSize.span(bounds.width(),bounds.height(),CastSize.WIDTH,panelHeight);
            int h=CastSize.span(bounds.height(),bounds.width(),panelHeight,CastSize.WIDTH);
            Bitmap target=mapBuffer!=null&&mapBuffer.getWidth()==w&&mapBuffer.getHeight()==h
                ?mapBuffer:Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            PixelCopy.request(window,source,target,result->{
                if(!active()){ready.countDown();return;}
                mapBuffer=target;
                try{
                    if(window!=host.settings.cast.window()||page!=host.screen||vehicle!=host.vehicle.castPage()
                        ||panelHeight!=requestedHeight
                        ||full!=host.fullMap||drive!=host.roadMap.driving()||map!=CastViews.map(host)
                        ||controls.quickOpen()||!mapBounds(map,source)||!bounds.equals(source)){retry();return;}
                    compose(result==PixelCopy.SUCCESS?target:null);
                }catch(RuntimeException failure){ready.countDown();}
            },host.timer);
            mapBuffer=null;
        }
        public void run(){
            if(!active()){ready.countDown();return;}
            View v=host.background;
            if(!v.isShown()||!v.isAttachedToWindow()||v.getWindowVisibility()!=View.VISIBLE
                ||v.getWidth()<=0||v.getHeight()<=0){retry();return;}
            int height=requestedHeight;
            if(v.getWidth()!=sourceWidth||v.getHeight()!=sourceHeight||height!=panelHeight){
                panelHeight=height;
                resize(v.getWidth(),v.getHeight());
            }
            if(code>=0){controls.sample(code);code=-1;}
            if(!active()){ready.countDown();return;}
            try{
                if(targetWidth==0){
                    if(host.wingPage||CastLayout.secondary(host.screen,host.vehicle.castPage())){
                        View map=CastViews.map(host);
                        if(map!=null&&!controls.quickOpen()&&mapBounds(map,source))copyMap(map);
                        else compose(null);
                        return;
                    }
                    if(panel.prepare(host,controls,pixels.getHeight(),panelHeight,null,fastDesktop)){
                        copied=true;ready.countDown();return;
                    }
                }
                int requestedPage=host.screen;
                v.getLocationInWindow(origin);
                source.set(origin[0],origin[1],origin[0]+sourceWidth,origin[1]+sourceHeight);
                android.view.Window window=host.settings.cast.window();
                if(staging==null)staging=Bitmap.createBitmap(pixels.getWidth(),pixels.getHeight(),Bitmap.Config.ARGB_8888);
                Bitmap target=staging;
                PixelCopy.request(window,source,target,result->{
                    if(!active()){ready.countDown();return;}
                    if(staging==null)staging=target;
                    if(window!=host.settings.cast.window()||requestedPage!=host.screen||result!=PixelCopy.SUCCESS){retry();return;}
                    staging=pixels;pixels=target;
                    copied=true;ready.countDown();
                },host.timer);
                staging=null;
            }catch(IllegalArgumentException unavailable){retry();}
            catch(RuntimeException failure){ready.countDown();}
        }
    }
    /** A failed capture may still be writing the panel. Draw only after a successful handoff. */
    boolean copy(int code){
        Copy request=new Copy(code);
        current=request;
        host.timer.post(request);
        try{
            if(!request.ready.await(3000,TimeUnit.MILLISECONDS))return false;
        }catch(InterruptedException e){
            Thread.currentThread().interrupt();
            closed=true;
        }finally{
            current=null;
            host.timer.removeCallbacks(request);
        }
        return request.copied&&!closed;
    }
    void draw(Canvas canvas){
        if(closed){canvas.drawColor(Color.BLACK);return;}
        if(targetWidth==0){
            panel.draw(canvas,pixels);
            String message=controls.feedback();
            if(message!=null)drawFeedback(canvas,message);
            return;
        }
        canvas.drawColor(Color.BLACK);
        Bitmap image=pixels;
        int w=image.getWidth(),h=image.getHeight();
        int x=(targetWidth-w)/2,y=(targetHeight-h)/2;
        destination.set(x,y,x+w,y+h);
        canvas.drawBitmap(image,null,destination,filter);
    }
    private final Paint bar=new Paint(Paint.ANTI_ALIAS_FLAG);
    private void drawFeedback(Canvas canvas,String message){
        int split=message.indexOf('\n');
        bar.setColor(0xee10151d);
        canvas.drawRoundRect(156,8,868,86,16,16,bar);
        bar.setTextAlign(Paint.Align.CENTER);
        bar.setTextSize(24);bar.setColor(Color.WHITE);
        canvas.drawText(message,0,split,512,39,bar);
        bar.setTextSize(21);bar.setColor(0xff86e1ff);
        canvas.drawText(message,split+1,message.length(),512,70,bar);
    }
}
