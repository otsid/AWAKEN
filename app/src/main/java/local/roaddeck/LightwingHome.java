package local.roaddeck;

import android.graphics.*;
import android.os.SystemClock;
import android.view.*;
import android.widget.LinearLayout;
import java.util.Locale;
import static local.roaddeck.LightwingArt.*;
import static local.roaddeck.LightwingMotion.*;

/** The phone, focus targets and the AE5 compositor share one coordinate space. */
final class LightwingHome extends ViewGroup implements CastRenderer.Shell {
    private final Main a;
    private final VehicleStrip rail;
    private final TopStrip header;
    private final LightwingArt art;
    private final Data data=new Data();
    final LinearLayout content;
    private final Rect inner=new Rect();
    private boolean full;
    private final View[] tabs=new View[6];
    private final View expand,play;
    private final Viewport scene=new Viewport();
    private final java.text.SimpleDateFormat clock=new java.text.SimpleDateFormat("HH:mm",Locale.CHINA);
    private boolean expanded;
    private final int common;
    LightwingHome(Main host,VehicleStrip strip,TopStrip top){
        super(host);art=new LightwingArt(host.getAssets());a=host;rail=strip;header=top;setWillNotDraw(false);
        content=host.box(true,0,0);
        key("车辆电量",20,0,314,76,()->rail.openMetric(0));
        key("定位状态",380,0,645,76,a::enable).setOnLongClickListener(v->{a.hub.details();return true;});
        expand=key("大仪表",778,0,840,76,this::toggle);
        key("控制中心",840,0,903,76,a.desktop::controls);
        key("主题",903,0,1024,76,()->a.go(10));
        key("前轮胎压",15,DOCK,155,600,()->rail.openMetric(3));
        key("后轮胎压",155,DOCK,302,600,()->rail.openMetric(4));
        String[] names={"切换仪表","导航","音乐","车况","应用","设置"};
        for(int i=0;i<6;i++){
            int n=i;
            tabs[i]=key(names[i],tab(i)-31,DOCK,tab(i)+31,600,()->{if(n==0&&a.screen==0)toggle();else if(a.screen!=LightwingMotion.page(n))a.go(LightwingMotion.page(n));});
        }
        key("本次行程",716,DOCK,1024,600,a::resetTrip);
        common=getChildCount();
        key("车速",22,76,311,295,()->a.go(12));
        key("电池数据",22,295,311,404,()->rail.openMetric(2));
        key("城市公路 · 打开导航",311,76,1004,404,()->a.go(1));
        key("打开音乐",24,404,257,DOCK,()->a.go(2));
        key("上一首",257,404,319,DOCK,()->a.transport(KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        play=key("播放",319,404,382,DOCK,()->a.transport(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        key("下一首",382,404,448,DOCK,()->a.transport(KeyEvent.KEYCODE_MEDIA_NEXT));
        key("音乐进度",448,404,698,DOCK,()->a.go(2));
        key("本次里程",698,404,1004,DOCK,a::resetTrip);
    }
    private View key(String title,int l,int t,int r,int b,Runnable action){
        View v=new View(a);v.setTag(new Rect(l,t,r,b));v.setContentDescription(title);
        v.setOnClickListener(q->action.run());PressFeedback.attach(v);
        v.setFocusable(true);addView(v);return v;
    }
    private void toggle(){
        if(a.screen!=0){a.go(0);return;}
        a.prefs.edit().putBoolean("dashboard.expanded",!expanded).apply();a.go(0);
    }
    void resetSlide(){slide(selectedTab(data.page));}
    void slide(float tab){data.selection=tab;invalidate();}
    View nav(int i){return tabs[i<3?i:i+1];}
    View focus(int i){return tabs[i>=0&&i<6?i:0];}
    float focusBounds(int i,Rect out,int panelHeight){
        boolean cast=panelHeight>0;
        int w=cast?1024:scene.width,h=cast?panelHeight:scene.height;
        int x=cast?tab(i):scene.px(tab(i)),cy=cast?y(MID,h):scene.py(MID);
        float unit=focusScale(w,h);
        int rx=Math.round(FOCUS_X*unit),ry=Math.round(FOCUS_Y*unit);
        out.set(x-rx,cy-ry,x+rx,cy+ry);
        return unit;
    }
    boolean wide(){return expanded;}
    void detachMap(){
        content.removeAllViews();
        if(content.getParent()==this)removeView(content);
    }
    void fullMap(boolean value){
        full=value;
        for(int i=0;i<common;i++)getChildAt(i).setVisibility(full?GONE:VISIBLE);
        placeContent();requestLayout();invalidate();
    }
    private void placeContent(){
        if(full)inner.set(0,0,1024,600);
        else if(data.page==1&&data.map)inner.set(432,72,998,506);
        else inner.set(32,76,992,508);
        content.setTag(inner);
    }
    void page(boolean wide,boolean embedded){
        expanded=wide;full=false;data.page=a.screen;resetSlide();
        expand.setContentDescription(wide?"还原标准页":"大仪表");
        for(int i=common;i<getChildCount();i++)getChildAt(i).setVisibility(wide?GONE:VISIBLE);
        data.map=data.page==1&&embedded;
        if(data.page!=0){
            for(int i=common;i<getChildCount();i++)getChildAt(i).setVisibility(GONE);
            placeContent();addView(content);
        }
        try{data.speed=Integer.parseInt(a.speed.getText().toString());}
        catch(NumberFormatException missing){data.speed=-1;}
        refresh();requestLayout();
    }
    void reading(int km){if(data.speed!=km){data.speed=km;invalidate();}}
    void music(){
        if(expanded||data.page!=0){data.cover=null;return;}
        data.title=a.sound.mistTitle();data.artist=a.sound.mistArtist();data.cover=a.sound.mistCover();
        data.playing="暂停".equals(a.play.getContentDescription());
        play.setContentDescription(data.playing?"暂停":"播放");
        data.progress=a.sound.mistProgress();invalidate();
    }
    void refresh(){
        long now=SystemClock.elapsedRealtime();
        data.clock=clock.format(new java.util.Date());data.phone=header.phoneLevel();
        data.dim=a.skins.colors.dim;data.accent=a.skins.colors.accent;
        data.day=!data.dim&&a.prefs.getBoolean("wing.day",false);
        data.single=a.prefs.getBoolean("wing.stars",false);
        data.status=a.status.getText().toString();
        data.gear=a.lastGear==null?DriveMode.MISSING:a.lastGear;
        data.percent=rail.wingPercent();data.soc=rail.mistValue(0);data.front=rail.mistValue(3);data.rear=rail.mistValue(4);
        data.middle=rail.mistValue(1);data.middleLabel=rail.mistLabel(1);
        data.power=rail.mistValue(2);data.powerLabel=rail.mistLabel(2);
        data.peak=a.gauges.history().peak();data.trip=String.format(Locale.ROOT,"%.1f",a.meters/1000);
        long t=a.gauges.history().elapsed(now);
        data.elapsed=t<0?"—":String.format(Locale.ROOT,"%02d:%02d:%02d",t/3600,t/60%60,t%60);
        data.seconds=t;
        double km=a.vehicle.imports.primaryOdometer();
        data.odo=Double.isFinite(km)&&km>=0?String.format(Locale.ROOT,"%.1f",km):"";
        data.temperature=a.weather.currentTemperature();
        boolean guidance=a.guidePanel!=null&&a.guidePanel.getDisplayedChild()==1;
        data.cue.set(guidance?a.guideHead.getText().toString():"",guidance?a.guideBody.getText().toString():"");
        music();invalidate();
    }
    private Rect box(View v){return (Rect)v.getTag();}
    private int safeLeft,safeRight;
    void safeContent(int left,int right){
        if(safeLeft==left&&safeRight==right)return;
        safeLeft=left;safeRight=right;requestLayout();
    }
    // Only inset secondary content. The header and dock never intersect a central cutout.
    private int left(View v,Rect rect){
        return v==content&&!full?Math.max(scene.px(rect.left),safeLeft):scene.px(rect.left);
    }
    private int right(View v,Rect rect){
        return v==content&&!full?Math.min(scene.px(rect.right),getMeasuredWidth()-safeRight):scene.px(rect.right);
    }
    @Override protected void onMeasure(int w,int h){
        setMeasuredDimension(MeasureSpec.getSize(w),MeasureSpec.getSize(h));
        scene.fit(getMeasuredWidth(),getMeasuredHeight());
        for(int i=0;i<getChildCount();i++){
            View v=getChildAt(i);if(v.getVisibility()==GONE)continue;
            Rect r=box(v);
            v.measure(MeasureSpec.makeMeasureSpec(Math.max(0,right(v,r)-left(v,r)),MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(scene.py(r.bottom)-scene.py(r.top),MeasureSpec.EXACTLY));
        }
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        for(int i=0;i<getChildCount();i++){
            View v=getChildAt(i);if(v.getVisibility()==GONE)continue;
            Rect q=box(v);v.layout(left(v,q),scene.py(q.top),right(v,q),scene.py(q.bottom));
        }
    }
    // Keep the speed response independent of decorative animation while riding.
    private boolean animated(){
        data.instant=!a.motion.telemetry();
        data.effects=a.motion.dialEffects();
        data.watts=rail.signedPower(SystemClock.elapsedRealtime());
        return PressFeedback.enabled(this);
    }
    @Override protected void onDraw(Canvas c){
        if(full)return;
        boolean motion=animated();
        art.draw(c,scene.width,scene.height,data,expanded,SystemClock.uptimeMillis(),motion);
        boolean moving=continuous(motion,data.effects,data.page,expanded,data.speed);
        boolean settling=motion&&art.settling()&&(data.page==0||data.page==1&&data.map);
        if(moving||settling)postInvalidateOnAnimation();
    }
    @Override public void castHome(Canvas c,Bitmap map){
        art.draw(c,c.getWidth(),c.getHeight(),data,expanded,SystemClock.uptimeMillis(),animated());
    }
    @Override protected void onDetachedFromWindow(){
        super.onDetachedFromWindow();data.cover=null;
    }
}
