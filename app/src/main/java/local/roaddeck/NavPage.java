package local.roaddeck;

import android.graphics.Canvas;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import static local.roaddeck.NavLayout.*;

/** External navigation landing page. Keep the live gauge in its home view hierarchy. */
final class NavPage extends ScrollView {
    private final Main host;
    private final Body body;
    private final Key[] keys=new Key[COUNT];
    private final View reading;
    private final Main.Trail trail;
    private final LinearLayout hint;
    private final TextView source,head,detail;
    private final String[] labels={"搜索目的地","","","停车场","加油站","充电站","服务区","内嵌地图","关","回家","去公司",""};
    private String speed="—";
    private double distance=Double.NaN;
    private NavLayout layout;
    private NavArt art;
    private Palette theme;
    private static int exact(int n){return MeasureSpec.makeMeasureSpec(n,MeasureSpec.EXACTLY);}

    NavPage(Main a){
        super(a);host=a;
        setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        setVerticalScrollBarEnabled(false);
        body=new Body(a);addView(body,new FrameLayout.LayoutParams(-1,-2));
        reading=new View(a){
            @Override protected void onDraw(Canvas c){art.readings(c,speed);}
        };
        body.addView(reading);
        for(int i=0;i<COUNT;i++){
            keys[i]=new Key(i);
            body.addView(keys[i]);
        }
        trail=a.new Trail();body.addView(trail);
        hint=new LinearLayout(a);hint.setOrientation(LinearLayout.VERTICAL);
        int pad=a.dp(9);hint.setPadding(pad,pad,pad,pad);
        source=hintLine(13,1,1);head=hintLine(21,2,2);detail=hintLine(15,2,1.4f);
        body.addView(hint);
        keys[HOME].setOnLongClickListener(v->{a.search("家");return true;});
        keys[WORK].setOnLongClickListener(v->{a.search("公司");return true;});
        for(int i=0;i<COUNT;i++)describe(i);
        updateGuide();
    }
    private TextView hintLine(int size,int lines,float weight){
        TextView t=new TextView(host);
        t.setMaxLines(lines);t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        t.setAutoSizeTextTypeUniformWithConfiguration(10,size,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        hint.addView(t,new LinearLayout.LayoutParams(-1,0,weight));return t;
    }
    private void action(int id){
        switch(id){
            case SEARCH:host.search(null);break;
            case PROVIDER:host.mapPref();break;
            case MODE:host.chooseTravelMode();break;
            case PARK:case FUEL:case CHARGE:case REST:host.nearby(labels[id]);break;
            case MAP:host.roadMap.configure();break;
            case GUIDE:host.guidanceDialog();break;
            case HOME:host.visit("家");break;
            case WORK:host.visit("公司");break;
            case TRIP:host.resetTrip();break;
        }
    }
    private void describe(int id){
        String value=labels[id];
        if(id==GUIDE)value="导航提示 · "+value;
        if(id==PROVIDER)value="切换地图 · "+value;
        if(id==MODE)value="导航模式 · "+value;
        if(id==TRIP)value="本次行程 "+value+"，点击重置";
        if(id==HOME||id==WORK)value+="，长按设置地址";
        keys[id].setContentDescription(value);
    }
    private void value(int id,String next){
        if(!labels[id].equals(next)){labels[id]=next;describe(id);keys[id].invalidate();}
    }
    void provider(String name){value(PROVIDER,name);value(MODE,host.travelMode().label);}
    void guidance(String status){value(GUIDE,status);}
    void updateGuide(){
        boolean active=host.guidePanel.getDisplayedChild()==1;
        hint.setVisibility(active?VISIBLE:GONE);
        trail.setVisibility(!active&&host.hasGuidance()?VISIBLE:GONE);
        PressFeedback.text(source,host.guideSource.getText());
        PressFeedback.text(head,host.guideHead.getText());
        PressFeedback.text(detail,host.guideBody.getText());
        detail.setVisibility(detail.length()==0?GONE:VISIBLE);
    }
    void updateRide(){
        if(!speed.contentEquals(host.speed.getText())){
            speed=host.speed.getText().toString();reading.invalidate();
        }
        String description="—".equals(speed)?"暂无车速":speed+" km/h";
        if(!description.equals(reading.getContentDescription()))reading.setContentDescription(description);
        if(distance!=host.meters){
            distance=host.meters;
            value(TRIP,String.format(Locale.ROOT,"%.2f km",distance/1000));
        }
        boolean show=host.guidePanel.getDisplayedChild()!=1&&host.hasGuidance();
        if(show!=(trail.getVisibility()==VISIBLE))updateGuide();
        if(show)trail.invalidate();
    }
    void castPage(CastPage p){
        p.kind=CastPage.Kind.NAV;
        for(String s:labels)p.items.add(s);
        CastViews.labels(p.notes,hint);
        if(trail.getVisibility()==VISIBLE)p.trail=trail;
    }
    void enter(){
        value(MAP,RoadMap.EXTERNAL_ONLY?(host.activeMap()==Directions.SYSTEM?"选择地图":"打开地图"):host.roadMap.bundled()&&!host.roadMap.enabled()?"启用高德":"内嵌地图");
        scrollTo(0,0);updateRide();updateGuide();style();
    }
    void style(){
        theme=host.skins.colors;
        if(layout!=null)repaint();
        SettingsStyle ui=new SettingsStyle(host);
        ui.surface(hint,ui.paper,ui.line,14);
        source.setTextColor(ui.accent);head.setTextColor(ui.ink);detail.setTextColor(ui.muted);
        head.setTypeface(ThemeType.metric(theme.id,1));
        for(Key key:keys){
            GradientDrawable outline=new GradientDrawable();
            outline.setColor(0x00000000);outline.setCornerRadius(host.dp(theme.radius(14)));
            key.setBackground(outline);key.setClipToOutline(true);
        }
        updateGuide();
    }
    private void repaint(){
        art=new NavArt(layout,theme,ThemeType.face(theme.id,2),ThemeType.metric(theme.id,1));
        body.invalidate();reading.invalidate();trail.invalidate();
        for(Key key:keys)key.invalidate();
    }
    @Override protected void onMeasure(int width,int height){
        int w=MeasureSpec.getSize(width),h=MeasureSpec.getSize(height);
        if(layout==null||layout.width!=w||viewport!=h){
            viewport=h;layout=new NavLayout(w,h,getResources().getDisplayMetrics().density);
            if(theme==null)theme=host.skins.colors;
            repaint();
        }
        super.onMeasure(width,height);
    }
    private int viewport;
    private final class Key extends View {
        final int id;
        Key(int index){
            super(host);id=index;
            setOnClickListener(v->action(id));setFocusable(true);
            setForeground(PressFeedback.newLayer());
        }
        @Override public CharSequence getAccessibilityClassName(){return Button.class.getName();}
        @Override protected void onDraw(Canvas c){art.key(c,id,labels[id]);}
    }
    private final class Body extends ViewGroup {
        Body(Main a){super(a);setWillNotDraw(false);}
        private void place(View v,Box b,boolean position){
            if(position)v.layout(b.x,b.y,b.right(),b.bottom());
            else v.measure(exact(b.w),exact(b.h));
        }
        private void children(boolean position){
            for(Key key:keys)place(key,layout.keys[key.id],position);
            place(hint,layout.cue,position);place(trail,layout.cue,position);
            if(position)reading.layout(0,0,layout.width,layout.height);
            else reading.measure(exact(layout.width),exact(layout.height));
        }
        @Override protected void onMeasure(int width,int height){
            setMeasuredDimension(layout.width,layout.height);children(false);
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){children(true);}
        @Override protected void onDraw(Canvas c){art.base(c);}
    }
}
