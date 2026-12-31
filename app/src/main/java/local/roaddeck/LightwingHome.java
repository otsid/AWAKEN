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
    private final LightwingArt art=new LightwingArt();
    private final Data data=new Data();
    final LinearLayout content;
    private final Rect inner=new Rect();
    private boolean full;
    private final View[] tabs=new View[6],camera=new View[3];
    private final View expand,play,nav,trip;
    private final Rect mapBox=new Rect(MAP_L,MAP_T,MAP_R,MAP_B);
    private final Viewport scene=new Viewport();
    private int mapPanel;
    boolean mapPanel(int height){
        if(mapPanel==height)return false;
        mapPanel=height;requestLayout();invalidate();return true;
    }
    private final Rect castBox=new Rect();
    private final Paint filter=new Paint(Paint.FILTER_BITMAP_FLAG);
    private final java.text.SimpleDateFormat clock=new java.text.SimpleDateFormat("HH:mm",Locale.CHINA);
    private final Layer trail;
    private boolean expanded;
    private final int common;
    LightwingHome(Main host,VehicleStrip strip,TopStrip top){
        super(host);a=host;rail=strip;header=top;setWillNotDraw(false);
        trail=(c,w,h)->a.track.castRoute(c,w,h);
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
        key("车速",28,78,338,309,()->a.go(12));
        trip=key("重置行程",28,299,335,414,()->{if(data.head.isEmpty())a.resetTrip();else a.go(1);});
        key("搜索目的地",TOOL_X-34,SEARCH_Y-32,TOOL_X+34,SEARCH_Y+32,()->a.search(null));
        nav=key("打开导航",345,180,909,414,()->a.go(1));
        for(int i=0;i<3;i++){
            int n=i,y=cameraY(i);
            camera[i]=key("导航",TOOL_X-34,y-32,TOOL_X+34,y+32,()->{
                if(!data.map){if(n==2)a.go(1);else a.visit(n==0?"家":"公司");}
                else if(n==2)a.roadMap.dashboardCenter();
                else if(!a.roadMap.castCamera(n==0?CastKeys.ZOOM_IN:CastKeys.ZOOM_OUT))a.tell("地图尚未就绪");
            });
        }
        key("打开音乐",49,416,264,506,()->a.go(2));
        key("上一首",264,416,324,506,()->a.transport(KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        play=key("播放",324,416,384,506,()->a.transport(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        key("下一首",384,416,464,506,()->a.transport(KeyEvent.KEYCODE_MEDIA_NEXT));
    }
    private View key(String title,int l,int t,int r,int b,Runnable action){
        View v=new View(a);v.setTag(new Rect(l,t,r,b));v.setContentDescription(title);
        v.setOnClickListener(q->action.run());v.setForeground(PressFeedback.newLayer());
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
    void castFocus(int i,Rect out,int h){
        Rect box=(Rect)focus(i).getTag();
        out.set(box.left,y(box.top,h),box.right,y(box.bottom,h));
    }
    boolean wide(){return expanded;}
    private int mapRevision;
    int mapRevision(){return mapRevision;}
    void detachMap(){
        mapRevision++;
        content.removeAllViews();
        if(content.getParent()==this)removeView(content);
        if(a.roadMap.page.getParent()!=this)return;
        a.roadMap.pause();removeView(a.roadMap.page);a.roadMap.dashboard(false);data.map=false;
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
        data.map=data.page==0?!wide&&a.useEmbeddedMap():embedded;
        nav.setVisibility(wide||data.map?GONE:VISIBLE);
        String[] labels=data.map?new String[]{"放大","缩小","定位"}:new String[]{"家","公司","导航"};
        for(int i=0;i<3;i++)camera[i].setContentDescription(labels[i]);
        if(data.page!=0){
            for(int i=common;i<getChildCount();i++)getChildAt(i).setVisibility(GONE);
            placeContent();addView(content);
        }else if(data.map){
            a.roadMap.dashboard(true);
            addView(a.roadMap.page,0,new LinearLayout.LayoutParams(-1,-1));
            if(a.dashboardActive())a.roadMap.activate();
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
        data.trail=!data.map&&a.skins.showTrail&&a.points.size()>1;
        boolean guidance=a.guidePanel!=null&&a.guidePanel.getDisplayedChild()==1;
        data.head=guidance?a.guideHead.getText().toString():"";
        data.body=guidance?a.guideBody.getText().toString():"";
        trip.setContentDescription(data.head.isEmpty()?"重置行程":"查看导航提示");
        music();invalidate();
    }
    private Rect box(View v){return v==a.roadMap.page?mapBox:(Rect)v.getTag();}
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
        scene.fit(getMeasuredWidth(),getMeasuredHeight(),data.page==0&&data.map?mapPanel:0);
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
        if(data.page==0&&data.map){
            if(scene.width!=getWidth()||scene.height!=getHeight())c.drawColor(data.dim?0xff04090f:0xfff5fafb);
            return;
        }
        paintScene(c,data.page==0&&data.trail?trail:null);
    }
    private void paintScene(Canvas c,Layer layer){
        boolean motion=animated();
        int save=c.save();
        c.translate(scene.left,scene.top);
        art.draw(c,scene.width,scene.height,data,expanded,SystemClock.uptimeMillis(),motion,layer);
        c.restoreToCount(save);
        boolean hasDial=data.page==0||data.page==1&&data.map;
        if(motion&&hasDial&&(expanded&&data.effects==DeckTiming.Dial.FULL||art.settling()))postInvalidateOnAnimation();
    }
    @Override protected boolean drawChild(Canvas canvas,View child,long time){
        boolean more=super.drawChild(canvas,child,time);
        if(child==a.roadMap.page&&data.page==0)paintScene(canvas,UNDERLAY);
        return more;
    }
    @Override public void castHome(Canvas c,Bitmap map){
        int height=c.getHeight();
        art.draw(c,c.getWidth(),height,data,expanded,SystemClock.uptimeMillis(),animated(),
            data.page==0&&data.trail?trail:null);
        if(data.page==0&&data.map&&map!=null){
            // The shared region is already sampled at the encoder's pixel dimensions.
            if(map.getWidth()==MAP_R-MAP_L&&map.getHeight()==mapHeight(height)){
                castBox.set(MAP_L,y(MAP_T,height),MAP_R,y(MAP_B,height));
                c.drawBitmap(map,null,castBox,filter);
            }
        }
    }
    @Override protected void onDetachedFromWindow(){
        super.onDetachedFromWindow();data.cover=null;
    }
}
