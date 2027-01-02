package local.roaddeck;

import android.graphics.*;
import android.os.SystemClock;
import java.util.Locale;
import static local.roaddeck.CastSize.*;

/** Cast-only layers. Read views on the UI thread, then composite on the encoder thread. */
final class Ae5Frame {
    private final Rect src=new Rect(),dst=new Rect();
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final Paint filter=new Paint(Paint.FILTER_BITMAP_FLAG);
    private final int[] samples=new int[60];
    private final String[] names={"当前车速","本次里程","行程用时","最高车速"};
    private final String[] values=new String[4];
    private Bitmap home;
    private Canvas canvas;
    private boolean custom,recorded,recordFailed;
    private Picture picture;
    // Record on the UI thread and replay on the encoder's hardware canvas. A
    // software-only device keeps the original bitmap path for the entire session.
    private boolean compose(Main a,DesktopControls keys,Bitmap map,boolean fast){
        if(fast&&!recordFailed&&android.os.Build.VERSION.SDK_INT>=28){
            try{
                if(picture==null)picture=new Picture();
                Canvas recording=picture.beginRecording(WIDTH,panelHeight);
                try{
                    if(recording.getWidth()==WIDTH&&recording.getHeight()==panelHeight){
                        recorded=paintPage(recording,a,keys,map);
                        return recorded;
                    }
                    recordFailed=true;
                }finally{picture.endRecording();}
            }catch(RuntimeException unsupported){
                picture=null;recordFailed=true;recorded=false;
            }
        }
        buffer();
        int save=canvas.save();
        try{return custom=paintPage(canvas,a,keys,map);}
        finally{canvas.restoreToCount(save);}
    }
    private final CastPage data=new CastPage();
    private final CastRenderer renderer=new CastRenderer();
    private CastLayout layout;
    private void buffer(){
        if(home!=null&&home.getHeight()==panelHeight)return;
        home=Bitmap.createBitmap(WIDTH,panelHeight,Bitmap.Config.ARGB_8888);
        canvas=new Canvas(home);
    }
    private Palette theme;
    private int split,peak,panelHeight=HEIGHT;
    private long lastTime=-2,lastDistance=-1;
    private int lastPeak=-2;

    boolean prepare(Main a,DesktopControls keys,int height,int panel,Bitmap map,boolean fast){
        panelHeight=panel;
        theme=a.skins.colors;
        custom=false;recorded=false;
        if(a.screen==0&&(a.wingPage&&a.wing!=null||
                theme.id==Palette.MIST&&!theme.photo&&a.mist!=null)){
            if(compose(a,keys,map,fast))return true;
        }
        snapshot(a,keys.visibleMenu(),keys);
        split=CastSize.split(height,a.background.getHeight(),a.castDockTop(),keys.quickOpen(),panelHeight);
        RideWindow ride=a.gauges.history();
        long now=SystemClock.elapsedRealtime(),time=ride.elapsed(now),distance=Math.round(a.meters/10);
        peak=ride.peak();
        for(int i=0;i<60;i++)samples[i]=ride.speed(now,59-i);
        values[0]=a.speed.getText().toString();
        if(lastDistance!=distance){
            lastDistance=distance;values[1]=String.format(Locale.ROOT,"%.2f",distance/100.0);
        }
        if(lastTime!=time){
            lastTime=time;values[2]=time<0?"—":String.format(Locale.ROOT,"%02d:%02d:%02d",time/3600,time/60%60,time%60);
        }
        if(lastPeak!=peak){lastPeak=peak;values[3]=peak<0?"—":String.valueOf(peak);}
        if(!CastLayout.secondary(a.screen,a.vehicle.castPage()))return false;
        try{
            if(!CastViews.read(a,data))return false;
            boolean full=data.kind==CastPage.Kind.DRIVE||data.kind==CastPage.Kind.MAP&&a.fullMap;
            if(layout==null||layout.height!=panelHeight||layout.fullscreen!=full||layout.menu!=(count>0))
                layout=new CastLayout(panelHeight,count>0,full);
            return compose(a,keys,map,fast);
        }finally{data.clear();}
    }
    private boolean paintPage(Canvas canvas,Main a,DesktopControls keys,Bitmap map){
        if(a.screen==0){
            if(a.wingPage)a.wing.castHome(canvas,map);
            else if(!a.mist.castHome(canvas))return false;
            a.messages.cast(canvas,WIDTH,panelHeight);
            keys.castOverlay(canvas);
            return true;
        }
        boolean full=layout.fullscreen;
        renderer.draw(canvas,layout,data,theme,map,a.wingPage?a.wing:null,a.mistPage?a.mist:null);
        if(a.wingPage&&!full){
            if(count>0){
                int save=canvas.save(),h=panelHeight-LightwingMotion.y(LightwingMotion.DOCK,panelHeight);
                try{canvas.translate(0,panelHeight-h);commands(canvas,h);}
                finally{canvas.restoreToCount(save);}
            }
        }else if(layout.footer>0){
            int save=canvas.save();
            try{
                canvas.translate(0,layout.bottom);
                if(count>0)commands(canvas,layout.footer);else row(canvas,layout.footer);
            }finally{canvas.restoreToCount(save);}
        }
        if(keys.quickOpen())keys.castOverlay(canvas);
        return true;
    }
    void draw(Canvas c,Bitmap window){
        if(recorded){
            int save=c.save();
            try{c.drawPicture(picture);}
            catch(RuntimeException unsupported){
                recordFailed=true;
                c.restoreToCount(save);
                c.drawColor(Color.BLACK);
                return;
            }
            c.restoreToCount(save);return;
        }
        if(custom){
            // Encoder coordinates are pixels, independent of the phone's display density.
            dst.set(0,0,WIDTH,panelHeight);
            c.drawBitmap(home,null,dst,null);return;
        }
        int w=window.getWidth(),h=window.getHeight(),extra=panelHeight-h;
        c.drawColor(theme.base);
        if(count>0&&extra<100&&panelHeight<HEIGHT){
            // Keep the entire secondary page visible above the compact key strip.
            int bar=CastSize.menuHeight(panelHeight,h),space=panelHeight-bar;
            int pageW=CastSize.span(w,h,WIDTH,space),pageH=CastSize.span(h,w,space,WIDTH);
            int x=(WIDTH-pageW)/2,y=(space-pageH)/2;
            dst.set(x,y,x+pageW,y+pageH);
            c.drawBitmap(window,null,dst,filter);
            c.save();c.translate(0,space);commands(c,bar);c.restore();
            return;
        }
        if(extra>=58){
            // Keep the whole page and move the bottom dock as one piece.
            src.set(0,0,w,split);c.drawBitmap(window,src,src,null);
            if(split<h){
                src.set(0,split,w,h);dst.set(0,split+extra,w,panelHeight);
                c.drawBitmap(window,src,dst,null);
            }
            c.save();c.translate(0,split);c.clipRect(0,0,WIDTH,extra);
            if(count>0&&extra>=100)commands(c,extra);else row(c,extra);
            c.restore();
        }else if(WIDTH-w>=110){
            c.drawBitmap(window,0,0,null);
            c.save();c.translate(w,0);c.clipRect(0,0,WIDTH-w,panelHeight);column(c,WIDTH-w);c.restore();
        }else{
            // Ratios already close to the panel only need a small theme-coloured inset.
            c.drawBitmap(window,(WIDTH-w)/2f,extra/2f,null);
        }
        if(count>0&&extra<100){
            c.save();c.translate(0,panelHeight-112);commands(c,112);c.restore();
        }
    }
    // Copy only labels on the UI thread. The video thread never reads the live menu or views.
    private final String[] items=new String[5];
    private String title;
    private int first,count,total,selected;
    private long moveStart;
    private int oldPage=-1,oldFocus=-1;
    private float startX,ring,shrink;
    private void snapshot(Main a,CastMenu menu,DesktopControls keys){
        count=0;
        if(menu==null){oldFocus=-1;return;}
        first=menu.first();total=menu.size();selected=menu.index();
        count=Math.min(total,items.length);title=menu.title();
        long now=SystemClock.uptimeMillis();
        int focus=selected-first;
        if(oldFocus!=focus||oldPage!=a.screen){
            startX=oldFocus<0||oldPage!=a.screen||ring>=count?focus:ring;
            oldFocus=focus;oldPage=a.screen;moveStart=now;
        }
        boolean animate=a.motion.enabled()&&android.animation.ValueAnimator.areAnimatorsEnabled();
        ring=animate?DeckTiming.mix(startX,focus,DeckTiming.ease(now-moveStart,a.motion.ms(145))):focus;
        shrink=keys.confirmation(now)*5;
        boolean playing="暂停".equals(a.play.getContentDescription());
        for(int i=0;i<count;i++){
            items[i]=menu.label(i+first,a.fullMap,a.vehicle.castDetail(),playing);
        }
    }
    private void commands(Canvas c,int h){
        float gap=10,cell=(WIDTH-40-(count-1)*gap)/count;
        int fg=theme.tint(Main.WHITE);
        pen.setStyle(Paint.Style.FILL);pen.setColor(theme.base);
        c.drawRect(0,0,WIDTH,h,pen);
        float top=h<100?31:44;
        float center=h<100?15.5f:23;
        text(c,title,149,center,h<100?17:20,260,fg,true);
        text(c,(selected+1)+" / "+total,329,center,17,82,theme.muted,false);
        text(c,"↑ ↓   选择      SET   确认      BACK   返回",786,center,17,400,theme.muted,false);
        float bottom=h-(h<100?6:11);
        for(int i=0;i<count;i++){
            boolean focused=i+first==selected;
            float l=20+i*(cell+gap),r=l+cell,rad=theme.radius(15);
            pen.setStyle(Paint.Style.FILL);pen.setColor(focused?theme.accent:theme.panel);
            c.drawRoundRect(l,top,r,bottom,rad,rad,pen);
            if(focused){
                pen.setColor(theme.accent);pen.setStrokeWidth(2);pen.setStyle(Paint.Style.STROKE);
                float x=20+ring*(cell+gap);
                c.drawRoundRect(x-3+shrink,top-3+shrink,x+cell+3-shrink,bottom+3-shrink,rad+3,rad+3,pen);
            }
            String label=items[i];
            if(label.length()>14)label=label.substring(0,label.offsetByCodePoints(0,Math.min(12,label.codePointCount(0,label.length()))))+"…";
            text(c,label,(l+r)/2,(top+bottom)/2,Math.min(24,(bottom-top)*.48f),cell-22,focused?theme.ink:fg,true);
        }
    }
    private void text(Canvas c,String value,float x,float y,float size,float limit,int color,boolean bold){
        pen.setStyle(Paint.Style.FILL);pen.setColor(color);pen.setTextAlign(Paint.Align.CENTER);
        pen.setTypeface(ThemeType.metric(theme.id,bold?1:0));pen.setTextSize(size);
        float width=pen.measureText(value);
        if(width>limit)pen.setTextSize(size*limit/width);
        c.drawText(value,x,y-(pen.ascent()+pen.descent())*.5f,pen);
    }
    private void metric(Canvas c,int index,float x,float y,float w,float h){
        String unit=index==2?"":index==1?"  km":"  km/h";
        text(c,names[index]+unit,x,y-h*.20f,Math.min(17,h*.22f),w-12,theme.muted,false);
        text(c,values[index],x,y+h*.15f,Math.min(34,h*.37f),w-14,
            index==0?theme.accent:theme.tint(Main.WHITE),true);
    }
    private void row(Canvas c,int h){
        int accent=theme.accent;
        float inset=Math.min(10,h*.07f),radius=theme.radius(17);
        pen.setStyle(Paint.Style.FILL);pen.setColor(theme.panel);
        c.drawRoundRect(16,inset,WIDTH-16,h-inset,radius,radius,pen);
        float y=h*.5f;
        metric(c,0,112,y,180,h);
        metric(c,1,291,y,178,h);
        metric(c,2,477,y,194,h);
        metric(c,3,664,y,180,h);
        pen.setStrokeWidth(1);pen.setColor(Palette.alpha(theme.muted,75));
        for(int x=201;x<755;x+=184)c.drawLine(x,h*.25f,x,h*.75f,pen);
        text(c,"速度趋势  60 s",880,h*.30f,Math.min(16,h*.21f),211,theme.muted,false);
        float base=h*.79f,span=h*.33f;
        pen.setColor(Palette.alpha(theme.muted,74));c.drawLine(778,base,982,base,pen);
        path.rewind();boolean connected=false,any=false;
        pen.setColor(accent);
        for(int i=0;i<60;i++){
            if(samples[i]<0){connected=false;continue;}
            float x=778+i*204f/59,py=base-span*samples[i]/Math.max(20,peak);
            if(connected)path.lineTo(x,py);else path.moveTo(x,py);
            c.drawCircle(x,py,1.45f,pen);any=connected=true;
        }
        if(any){
            pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(2.4f);c.drawPath(path,pen);
        }else text(c,"—",880,h*.63f,20,150,theme.muted,false);
        if(theme.dim)c.drawColor(0x50000000);
    }
    private void column(Canvas c,int w){
        pen.setStyle(Paint.Style.FILL);pen.setColor(theme.panel);
        c.drawRoundRect(6,12,w-6,panelHeight-12,theme.radius(16),theme.radius(16),pen);
        for(int i=0;i<4;i++)metric(c,i,w/2f,12+(i+.5f)*(panelHeight-24)/4,w-16,Math.min(125,(panelHeight-24)/4));
        if(theme.dim)c.drawColor(0x50000000);
    }
}
