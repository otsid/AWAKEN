package local.roaddeck;

import android.content.Intent;
import android.graphics.*;
import android.hardware.Camera;
import android.net.Uri;
import android.view.*;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.RGBLuminanceSource;
import java.io.*;
import java.util.Locale;
import java.util.concurrent.*;

/** One-shot QR reader. The preview and decoded contents never leave the phone. */
@SuppressWarnings("deprecation")
final class CarScanner {
    static final int PHOTO=8741;
    private final Main a;
    private final CarLink owner;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private MotionDialog window;
    private Camera camera;
    private Exposure exposure;
    private int zoomRevision,decodeScale=1;
    private int generation;
    private final Runnable timeout=this::timedOut;
    private void timedOut(){
        if(window!=null){stop();a.tell("扫码已超时，请重新打开");}
    }
    private boolean destroyed;
    CarScanner(Main host,CarLink owner){a=host;this.owner=owner;}

    /** The camera uses integer compensation steps. Keep changes local to this preview. */
    private final class Exposure implements SeekBar.OnSeekBarChangeListener,Runnable {
        final LinearLayout row=a.box(true,0,0);
        final TextView label=a.label("相机亮度",16,Main.WHITE);
        final SeekBar slider=new SeekBar(a);
        final TextView reset=a.button("复位",0x18ffffff,Main.WHITE,v->reset());
        private float step;
        private int applied;
        private boolean queued;

        Exposure(boolean side){
            slider.setContentDescription("相机亮度，向左调暗，向右调亮");
            android.content.res.ColorStateList tint=android.content.res.ColorStateList.valueOf(a.skins.colors.settingsAccent());
            slider.setThumbTintList(tint);slider.setProgressTintList(tint);
            slider.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(
                Palette.alpha(a.skins.colors.muted,95)));
            slider.setEnabled(false);reset.setEnabled(false);
            reset.setFilterTouchesWhenObscured(true);
            if(side){
                row.setOrientation(LinearLayout.VERTICAL);
                LinearLayout values=a.box(true,0,0);
                a.add(values,label,1,0);a.add(values,reset,0,54);
                row.addView(values,new LinearLayout.LayoutParams(-1,a.dp(56)));
                row.addView(slider,new LinearLayout.LayoutParams(-1,a.dp(48)));
            }else{
                a.add(row,label,0,100);
                a.add(row,slider,1,0);
                a.add(row,reset,0,56);
            }
        }
        void setup(Camera.Parameters params){
            try{
                int min=params.getMinExposureCompensation(),max=params.getMaxExposureCompensation();
                step=params.getExposureCompensationStep();
                if(min>0||max<0||min==max||!(step>0)||Float.isInfinite(step)){
                    unavailable();return;
                }
                applied=params.getExposureCompensation();
                slider.setMin(min);slider.setMax(max);
                slider.setEnabled(true);reset.setEnabled(true);
                slider.setOnSeekBarChangeListener(this);
                reset();
            }catch(RuntimeException unsupported){unavailable();}
        }
        private void unavailable(){
            label.setText("亮度不可调");
            slider.setEnabled(false);reset.setEnabled(false);
        }
        private void display(int value){
            label.setText(value==0?"亮度 0 EV":String.format(Locale.ROOT,"亮度 %+.2f EV",value*step));
        }
        private void reset(){
            slider.setProgress(0);
            display(0);
            run();
        }
        @Override public void onProgressChanged(SeekBar bar,int value,boolean user){
            if(!user)return;
            display(value);
            // Coalesce drag events to avoid a camera transaction on every pixel.
            if(!queued){queued=true;a.timer.postDelayed(this,80);}
        }
        @Override public void onStartTrackingTouch(SeekBar bar){}
        @Override public void onStopTrackingTouch(SeekBar bar){run();}
        @Override public void run(){
            a.timer.removeCallbacks(this);queued=false;
            if(exposure!=this||camera==null||!slider.isEnabled())return;
            int value=slider.getProgress();
            if(applied==value)return;
            try{
                Camera.Parameters params=camera.getParameters();
                params.setExposureCompensation(value);
                camera.setParameters(params);
                applied=value;
            }catch(RuntimeException rejected){
                slider.setProgress(applied);
                display(applied);
                a.tell("相机未能调整亮度，请重试");
            }
        }
    }

    private final class Finder extends FrameLayout {
        final TextureView preview=new TextureView(a);
        final View guide;
        final TextView zoomHint=a.label("1× · 双击画面放大",15,Main.SOFT);
        private int cameraZoom;
        int sourceWidth,sourceHeight,rotation;
        Finder(){
            super(a);
            setBackgroundColor(Color.BLACK);
            preview.setContentDescription("车机扫码预览");
            preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            preview.setFilterTouchesWhenObscured(true);
            preview.setOnClickListener(v->toggleZoom());
            GestureDetector taps=new GestureDetector(a,new GestureDetector.SimpleOnGestureListener(){
                @Override public boolean onDown(MotionEvent e){return true;}
                @Override public boolean onDoubleTap(MotionEvent e){return preview.performClick();}
            });
            taps.setIsLongpressEnabled(false);
            preview.setOnTouchListener((v,event)->{taps.onTouchEvent(event);return true;});
            addView(preview,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
            guide=new View(a){
                final Paint line=new Paint(Paint.ANTI_ALIAS_FLAG);
                final Path corners=new Path();
                @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
                    float edge=Math.min(w,h)*.1f,pad=a.dp(4);
                    corners.rewind();
                    for(int i=0;i<4;i++){
                        int dx=(i&1)==0?1:-1,dy=i<2?1:-1;
                        float x=dx==1?pad:w-pad,y=dy==1?pad:h-pad;
                        corners.moveTo(x+dx*edge,y);corners.lineTo(x,y);corners.lineTo(x,y+dy*edge);
                    }
                }
                @Override protected void onDraw(Canvas canvas){
                    line.setStyle(Paint.Style.STROKE);line.setStrokeJoin(Paint.Join.ROUND);
                    line.setStrokeCap(Paint.Cap.ROUND);
                    line.setColor(0xb0000000);line.setStrokeWidth(a.dp(6));canvas.drawPath(corners,line);
                    line.setColor(a.skins.colors.accent);line.setStrokeWidth(a.dp(3));canvas.drawPath(corners,line);
                }
            };
            guide.setContentDescription("二维码对准框");
            addView(guide,new FrameLayout.LayoutParams(0,0,Gravity.CENTER));
        }
        private void toggleZoom(){
            if(camera==null||window==null||!window.acceptsInput()||!preview.isAvailable())return;
            boolean enlarge=cameraZoom==0&&decodeScale==1;
            int ratio=100;
            if(decodeScale==1)try{
                Camera.Parameters params=camera.getParameters();
                if(params.isZoomSupported()){
                    java.util.List<Integer> ratios=params.getZoomRatios();
                    int index=enlarge?ScanFit.zoomIndex(ratios,params.getMaxZoom()):0;
                    if(index!=cameraZoom){
                        params.setZoom(index);
                        camera.setParameters(params);
                        cameraZoom=index;
                        if(index>0)ratio=ratios.get(index);
                    }
                }
            }catch(RuntimeException unavailable){
                if(cameraZoom!=0){a.tell("相机未能恢复原倍率，请重试");return;}
            }
            if(!enlarge&&cameraZoom!=0){a.tell("相机未能恢复原倍率，请重试");return;}
            // Devices without a suitable zoom step use the same centered crop for display and ZXing.
            decodeScale=enlarge&&cameraZoom==0?ScanFit.ZOOM:1;
            Matrix matrix=new Matrix();
            if(decodeScale>1){
                matrix.setScale(decodeScale,decodeScale,preview.getWidth()/2f,preview.getHeight()/2f);
                ratio=100*decodeScale;
            }
            preview.setTransform(matrix);
            zoomRevision++;
            String factor=ratio%100==0?Integer.toString(ratio/100):String.format(Locale.ROOT,"%.2f",ratio/100f);
            zoomHint.setText(factor+"× · 双击画面"+(enlarge?"还原":"放大"));
        }
        @Override protected void onMeasure(int ws,int hs){
            if(sourceWidth>0&&sourceHeight>0){
                ScanFit fit=new ScanFit(MeasureSpec.getSize(ws),MeasureSpec.getSize(hs),
                    sourceWidth,sourceHeight,rotation);
                preview.getLayoutParams().width=fit.width;preview.getLayoutParams().height=fit.height;
                guide.getLayoutParams().width=guide.getLayoutParams().height=fit.guide;
            }
            super.onMeasure(ws,hs);
        }
    }
    private MotionDialog scanWindow(Finder finder){
        MotionDialog dialog=new MotionDialog(a,android.R.style.Theme_Material_NoActionBar_Fullscreen){
            @Override public void onWindowFocusChanged(boolean focused){
                super.onWindowFocusChanged(focused);
                if(focused)getWindow().getDecorView().setSystemUiVisibility(a.isInMultiWindowMode()?0:5894);
            }
        };
        Window w=dialog.getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        android.content.res.Configuration config=a.getResources().getConfiguration();
        boolean side=config.screenWidthDp>config.screenHeightDp;
        LinearLayout root=a.box(side,0,0);
        root.setBackgroundColor(a.skins.colors.base);
        root.setOnApplyWindowInsetsListener((v,in)->{
            int left=0,top=0,right=0,bottom=0;
            if(android.os.Build.VERSION.SDK_INT>=28&&in.getDisplayCutout()!=null){
                DisplayCutout cut=in.getDisplayCutout();
                left=cut.getSafeInsetLeft();right=cut.getSafeInsetRight();
                top=cut.getSafeInsetTop();bottom=cut.getSafeInsetBottom();
            }
            if(android.os.Build.VERSION.SDK_INT>=30){
                Insets bars=in.getInsets(WindowInsets.Type.systemBars());
                left=Math.max(left,bars.left);right=Math.max(right,bars.right);
                top=Math.max(top,bars.top);bottom=Math.max(bottom,bars.bottom);
            }
            v.setPadding(left,top,right,bottom);return in;
        });
        root.addView(finder,new LinearLayout.LayoutParams(side?0:-1,side?-1:0,1));
        LinearLayout tools=a.box(false,0,0);
        tools.setBackgroundColor(Palette.alpha(a.skins.colors.panel,255));
        tools.setPadding(a.dp(8),a.dp(4),a.dp(8),a.dp(4));
        TextView title=a.label("对准车机二维码",20,Main.WHITE);
        a.skins.font(title,1);
        if(side||config.screenHeightDp>=480)a.add(tools,title,0,32);
        a.add(tools,finder.zoomHint,0,22);
        exposure=new Exposure(side);
        tools.addView(exposure.row,new LinearLayout.LayoutParams(-1,a.dp(side?104:56)));
        LinearLayout actions=a.box(!side,0,0);
        TextView photo=a.button("从图片识别",Main.MINT,Main.INK,v->{stop();pick();});
        TextView cancel=a.button("取消",0xff29353a,Main.WHITE,v->stop());
        photo.setFilterTouchesWhenObscured(true);cancel.setFilterTouchesWhenObscured(true);
        a.add(actions,photo,side?0:1,48);a.add(actions,cancel,side?0:1,48);
        tools.addView(actions,new LinearLayout.LayoutParams(-1,a.dp(side?112:56)));
        if(side){
            android.widget.ScrollView rail=new android.widget.ScrollView(a);
            rail.setFillViewport(true);rail.addView(tools);
            int width=Math.min(216,Math.max(172,config.screenWidthDp/4));
            root.addView(rail,new LinearLayout.LayoutParams(a.dp(width),-1));
        }else root.addView(tools,new LinearLayout.LayoutParams(-1,-2));
        dialog.motion(root,null,0);
        dialog.setContentView(root);
        w.setLayout(-1,-1);w.getDecorView().setSystemUiVisibility(a.isInMultiWindowMode()?0:5894);
        return dialog;
    }
    void scan(){
        if(window!=null||destroyed)return;
        final int id=++generation;
        decodeScale=1;
        Finder finder=new Finder();
        TextureView preview=finder.preview;
        preview.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){
            public void onSurfaceTextureAvailable(SurfaceTexture texture,int w,int h){
                if(id!=generation||window==null||!window.acceptsInput())return;
                try{
                    Camera.CameraInfo info=new Camera.CameraInfo();
                    int back=0;
                    for(;back<Camera.getNumberOfCameras();back++){
                        Camera.getCameraInfo(back,info);
                        if(info.facing==Camera.CameraInfo.CAMERA_FACING_BACK)break;
                    }
                    camera=Camera.open(back);
                    Camera.Parameters params=camera.getParameters();
                    Camera.Size size=null;
                    for(Camera.Size s:params.getSupportedPreviewSizes()){
                        if(size==null||Math.abs(s.width-1280)<Math.abs(size.width-1280))size=s;
                    }
                    if(size==null)throw new IOException();
                    params.setPreviewSize(size.width,size.height);
                    params.setPreviewFormat(ImageFormat.NV21);
                    if(params.isZoomSupported()&&params.getZoom()!=0)params.setZoom(0);
                    String focus=Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE;
                    if(params.getSupportedFocusModes()!=null&&params.getSupportedFocusModes().contains(focus))
                        params.setFocusMode(focus);
                    camera.setParameters(params);
                    int rotation=(info.orientation+360-90*a.getWindowManager().getDefaultDisplay().getRotation())%360;
                    camera.setDisplayOrientation(rotation);
                    finder.sourceWidth=size.width;finder.sourceHeight=size.height;finder.rotation=rotation;
                    finder.requestLayout();
                    camera.setPreviewTexture(texture);
                    camera.startPreview();
                    exposure.setup(params);
                    next(id,size.width,size.height);
                }catch(IOException|RuntimeException failure){failed(id);}
            }
            public void onSurfaceTextureSizeChanged(SurfaceTexture t,int w,int h){}
            public boolean onSurfaceTextureDestroyed(SurfaceTexture texture){if(id==generation)stop();return true;}
            public void onSurfaceTextureUpdated(SurfaceTexture t){}
        });
        MotionDialog d=scanWindow(finder);
        window=d;
        d.setOnDismissListener(dialog->{if(window==d)stop();});
        d.show();
        a.timer.postDelayed(timeout,60000);
    }
    private void next(int id,int width,int height){
        if(id!=generation||camera==null||window==null||!window.acceptsInput())return;
        final int revision=zoomRevision,scale=decodeScale;
        try{
            camera.setOneShotPreviewCallback((bytes,c)->{
                if(id!=generation||camera!=c)return;
                if(bytes==null||bytes.length<width*height){failed(id);return;}
                worker.execute(()->{
                    int w=width/scale,h=height/scale;
                    CarCode code=CarCode.decode(new PlanarYUVLuminanceSource(bytes,width,height,
                        (width-w)/2,(height-h)/2,w,h,false));
                    a.timer.post(()->{
                        if(id!=generation||window==null||!window.acceptsInput())return;
                        if(revision!=zoomRevision)next(id,width,height);
                        else if(code==null)a.timer.postDelayed(()->next(id,width,height),120);
                        else{stop();owner.read(code,PxcPanel.CodeSource.CAMERA);}
                    });
                });
            });
        }catch(RuntimeException e){failed(id);}
    }
    private void failed(int id){
        if(id!=generation)return;
        stop();a.tell("相机暂不可用，可从图片识别");
    }
    void stop(){
        if(window==null)return;
        generation++;a.timer.removeCallbacks(timeout);
        if(exposure!=null){a.timer.removeCallbacks(exposure);exposure=null;}
        MotionDialog old=window;window=null;
        if(camera!=null){
            try{camera.stopPreview();}catch(RuntimeException ignored){}
            camera.release();camera=null;
        }
        old.dismiss();
    }
    void destroy(){destroyed=true;stop();generation++;worker.shutdownNow();}
    void pick(){
        try{
            a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),PHOTO);
        }catch(RuntimeException e){a.tell("无法打开图片选择器");}
    }
    void photo(Uri uri){
        if(uri==null||!"content".equals(uri.getScheme())||destroyed)return;
        int id=++generation;
        worker.execute(()->{
            CarCode code=decodeImage(uri);
            a.timer.post(()->{
                if(destroyed||generation!=id||a.isFinishing()||a.screen!=5)return;
                if(code==null)a.tell("未识别到二维码，请裁剪清晰的二维码再试");
                else owner.read(code,PxcPanel.CodeSource.IMAGE);
            });
        });
    }
    private CarCode decodeImage(Uri uri){
        Bitmap bitmap=null;
        try{
            BitmapFactory.Options opts=new BitmapFactory.Options();
            opts.inJustDecodeBounds=true;
            try(InputStream in=a.getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,opts);}
            if(opts.outWidth<16||opts.outHeight<16||Math.max(opts.outWidth,opts.outHeight)>32768)return null;
            opts.inJustDecodeBounds=false;
            opts.inSampleSize=1;
            while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>2048)opts.inSampleSize*=2;
            try(InputStream in=a.getContentResolver().openInputStream(uri)){bitmap=BitmapFactory.decodeStream(in,null,opts);}
            if(bitmap==null||bitmap.getWidth()>2048||bitmap.getHeight()>2048)return null;
            int w=bitmap.getWidth(),h=bitmap.getHeight();
            int[] pixels=new int[w*h];
            bitmap.getPixels(pixels,0,w,0,0,w,h);
            return CarCode.decode(new RGBLuminanceSource(w,h,pixels));
        }catch(IOException|RuntimeException failure){return null;}
        finally{if(bitmap!=null)bitmap.recycle();}
    }
}
