package local.roaddeck;

import android.app.Presentation;
import android.graphics.ImageFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.view.*;
import android.widget.FrameLayout;

/** Move just the dashboard to a private, non-mirroring window while Main is stopped.
 * PixelCopy reads the app window directly. The display sink never supplies video. */
final class CastDisplay {
    private final Main a;
    private final ViewGroup phone;
    private final ViewGroup.LayoutParams params;
    private Presentation window;
    private VirtualDisplay display;
    private ImageReader sink;

    CastDisplay(Main host){
        a=host;
        phone=(ViewGroup)a.background.getParent();
        params=a.background.getLayoutParams();
    }
    Window source(){return window==null?a.getWindow():window.getWindow();}
    boolean hidePhone(){
        if(window!=null)return true;
        int w=a.background.getWidth(),h=a.background.getHeight();
        try{
            int[] fit=CastSize.fit(w,h);
            sink=ImageReader.newInstance(fit[0],fit[1],ImageFormat.PRIVATE,2);
            sink.setOnImageAvailableListener(reader->{
                if(reader!=sink)return;
                Image image=reader.acquireLatestImage();
                if(image!=null)image.close();
            },a.timer);
            display=a.getSystemService(DisplayManager.class).createVirtualDisplay("RoadDeck AE5",
                w,h,a.getResources().getDisplayMetrics().densityDpi,sink.getSurface(),
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY|DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION);
            if(display==null)throw new IllegalStateException();
            window=new Presentation(a,display.getDisplay(),android.R.style.Theme_Material_NoActionBar_Fullscreen);
            Window out=window.getWindow();
            out.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            out.getDecorView().setSystemUiVisibility(5894);
            FrameLayout container=new FrameLayout(window.getContext());
            window.setContentView(container);
            window.show();
            phone.removeView(a.background);
            container.addView(a.background,new FrameLayout.LayoutParams(w,h));
            a.background.requestApplyInsets();
            return true;
        }catch(RuntimeException unsupported){
            restore();return false;
        }
    }
    void restore(){
        if(window!=null){
            if(a.background.getParent()!=phone){
                ViewGroup parent=(ViewGroup)a.background.getParent();
                if(parent!=null)parent.removeView(a.background);
                phone.addView(a.background,params);
                a.background.requestApplyInsets();
            }
            window.dismiss();window=null;
        }
        if(display!=null){display.release();display=null;}
        if(sink!=null){sink.close();sink=null;}
    }
}
