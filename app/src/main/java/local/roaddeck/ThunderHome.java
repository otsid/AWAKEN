package local.roaddeck;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Thunder B1 and expanded cockpit. Drawing and hit areas use the same landscape coordinate space. */
final class ThunderHome extends ViewGroup {
    private static final int W=1584,H=720,WHITE=0xfffcfaf4,SOFT=0xffe1dcd2,BLACK=0xff0d0d0d;
    private static final int[] PAGES={0,1,2,4,5};
    private static final String[] LABELS={"桌面","导航","音乐","应用","设置"};
    private static final String[] MARKS={"0","20","40","60","80","100","120"};
    private static final String SAMPLE_DAY="12月25日 周五";
    private static final String[] SAMPLE={"86 %","80.0 V","2.8 kW","2.3 bar","2.4 bar"};
    private final Main a;
    private final VehicleStrip strip;
    private final View[] tabs=new View[5],metrics=new View[5];
    private View expand,play;
    private final java.util.ArrayList<Region> regions=new java.util.ArrayList<>();
    private static final class Region {
        final View view;
        final Rect standard,expanded;
        Region(View v,Rect box){view=v;standard=(Rect)v.getTag();expanded=box;}
    }
    private ModeBadge gearKey;
    private final TextPaint pen=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint photo=new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Drawable[] icons=new Drawable[16];
    private final Typeface numbers=ThemeType.face(Palette.THUNDER,2),small=ThemeType.face(Palette.THUNDER,0);
    private final RectF crop=new RectF(0,0,768,620),bounds=new RectF();
    private final Path speedPath=new Path(),wedge=new Path(),lit=new Path(),off=new Path();
    private final Path nav=new Path(),flag=new Path(),line=new Path();
    private static final int INK=0xff090a0b,GOLD=0xffecc587,GRAY=0xffb7b6b3;
    private final Path ruler=new Path(),major=new Path(),minor=new Path(),badge=new Path();
    private final RectF wideCrop=new RectF(720,0,W,620),trailCrop=new RectF(680,270,1200,490);
    private final Paint stroke=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader feather=new LinearGradient(720,0,808,0,INK,0x00090a0b,Shader.TileMode.CLAMP);
    private final Shader divider=new LinearGradient(0,129,0,601,
            new int[]{0x00ecc587,0x48ecc587,0x48ecc587,0x00ecc587},new float[]{0,.3f,.7f,1},Shader.TileMode.CLAMP);
    private final Shader goldBar=new LinearGradient(75,0,253,0,0xffbe8a46,0xffffdd9b,Shader.TileMode.CLAMP);
    private final Shader glow=new RadialGradient(0,0,1,0xffffd485,0x00ffd485,Shader.TileMode.CLAMP);
    private final Matrix digitMatrix=new Matrix();
    private final Shader enamel=new LinearGradient(0,0,0,1,
            new int[]{Color.WHITE,0xfffffefb,0xfff4ebdb},null,Shader.TileMode.CLAMP);
    private final Bitmap rest,strike,poster,trail;
    private boolean clipWide;
    private final SimpleDateFormat time=new SimpleDateFormat("HH:mm",Locale.CHINA);
    private final SimpleDateFormat day=new SimpleDateFormat("M月d日 EEE",Locale.CHINA);
    private final Date date=new Date();
    private final ThunderMotion motion=new ThunderMotion();
    private DialClip clip;
    private long shotStart=-1;
    private final Runnable tick=this::invalidate;
    private final String[] values=new String[5],labels=new String[5];
    private String clock="",calendar="",trip="—",duration="—",track="—",position="—";
    private int accent,speed=-1,previous=-2,cells=-1,charge=-1;
    private long minute=-1,sec=-1,start;
    private double meters=Double.NaN;
    private boolean wide;
    private Shader metal,scale;
    private final Shader ivory=new LinearGradient(0,0,0,230,0xffffffff,0xfff1e8d5,Shader.TileMode.CLAMP);
    static Bitmap load(Main host,String file){
        return asset(host,file+".jpg");
    }
    private static Bitmap asset(Main host,String file){
        return SourceArt.render("thunder/"+file,file.startsWith("strike")?.5f:0f);
    }
    ThunderHome(Main host,VehicleStrip rail,TopStrip.PhoneBattery battery){
        super(host);a=host;strip=rail;setWillNotDraw(false);
        for(int i=0;i<icons.length;i++)icons[i]=Studio.icon(i,WHITE,24);
        polygon(nav,0,620,405,620,353,720,0,720);
        polygon(flag,520,545,1584,545,1584,620,480,620);
        polygon(line,517,545,538,545,500,620,479,620);
        polygon(wedge,-57,620,101,620,49,720,-109,720);
        for(int side=-1;side<=1;side+=2)
            polygon(badge,side,-17,20*side,-17,16*side,-11,7*side,-11,3*side,-5,15*side,-5,4*side,9,8*side,-1,-side,-1);
        polygon(badge,0,-10,3,-4,1,-2,4,-2,-3,19,-2,4,-6,4);
        badge.setFillType(Path.FillType.WINDING);
        stroke.setStyle(Paint.Style.STROKE);stroke.setStrokeCap(Paint.Cap.ROUND);
        ruler.moveTo(386,430);
        for(int x=388;x<=980;x+=2)ruler.lineTo(x,ThunderMotion.rulerY(x));
        for(int i=0;i<=60;i++){
            float x=ThunderMotion.rulerX(2*i),y=ThunderMotion.rulerY(x)+10;
            float length=i%10==0?14:i%5==0?10:6;
            Path ticks=i%10==0?major:minor;
            ticks.moveTo(x,y);ticks.rLineTo(length*.12f,length);
        }
        poster=asset(host,"wide/w000.webp");trail=asset(host,"trail.webp");
        rest=load(host,"rest");strike=load(host,"strike");
        if(rail==null)return; // The preview has no controls or subscriptions.
        View portraitKey=new View(host);
        put(portraitKey,0,104,444,322);
        portraitKey.setContentDescription("雷霆 · 停车时长按重播");
        portraitKey.setOnLongClickListener(v->{
            if(!parked()){a.tell("请停车后预览");return true;}
            if(!motionEnabled()){a.tell("请在动效设置中开启主题动效，并检查低功耗与投屏动画设置");return true;}
            releaseShot();shotStart=SystemClock.uptimeMillis();invalidate();
            return true;
        });
        put(host.weather.thunder,318,8,156,88);
        put(battery,1261,26,113,52);
        View fix=key("定位",1090,5,170,93,host::enable);
        fix.setOnLongClickListener(v->{host.hub.details();return true;});
        expand=key("大仪表",1392,2,90,96,()->{
            host.prefs.edit().putBoolean("dashboard.expanded",!wide).apply();host.go(0);
        });
        key("控制中心",1482,2,102,96,host.desktop::controls);
        View speedKey=key("车速",552,210,589,318,()->host.go(12));
        View tripKey=key("本次行程，点击重置",535,537,490,83,host::resetTrip);
        for(int i=0;i<5;i++){
            int n=i;
            tabs[i]=key(LABELS[i],413+158*i,620,158,100,()->{if(n==0)host.showHome();else host.go(PAGES[n]);});
            metrics[i]=key(rail.mistLabel(i),i==0?1154:i<3?1154+(i-1)*215:1037+(i-3)*268,
                i==0?216:i<3?397:537,i==0?430:i<3?215:268,i==0?181:i<3?140:83,()->rail.openMetric(n));
        }
        gearKey=new ModeBadge(host);
        put(gearKey,(int)DriveMode.thunderX(0),(int)DriveMode.thunderY(0),146,68);
        region(portraitKey,1062,104,W,620);
        region(speedKey,312,104,1062,495);
        region(tripKey,0,305,312,620);
        region(metrics[0],0,104,312,305);
        for(int i=0;i<4;i++)region(metrics[i+1],354+i*177,495,531+i*177,620);
        region(host.weather.thunder,386,13,542,101);
        region(battery,1261,31,1374,83);
        for(int i=0;i<5;i++)region(tabs[i],407+153*i,620,560+153*i,720);
        tabs[0].setSelected(true);
        region(key("搜索目的地",0,620,190,100,()->host.search(null)),0,620,215,720);
        for(int i=0;i<2;i++){
            String place=i==0?"家":"公司";
            View shortcut=key(place,190+92*i,620,92,100,()->host.visit(place));
            shortcut.setOnLongClickListener(v->{host.search(place);return true;});
            region(shortcut,215+77*i,620,292+77*i,720);
        }
        region(key("打开音乐",1215,620,143,100,()->host.go(2)),1190,620,1353,720);
        region(key("上一首",1358,620,70,100,()->host.transport(KeyEvent.KEYCODE_MEDIA_PREVIOUS)),1353,620,1414,720);
        play=key("播放",1428,620,70,100,()->host.transport(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        region(play,1414,620,1477,720);
        region(key("下一首",1498,620,86,100,()->host.transport(KeyEvent.KEYCODE_MEDIA_NEXT)),1477,620,W,720);
    }
    private void put(View v,int x,int y,int w,int h){
        v.setTag(new Rect(x,y,x+w,y+h));addView(v);
    }
    private void region(View v,int l,int t,int r,int b){
        regions.add(new Region(v,new Rect(l,t,r,b)));
    }
    private View key(String label,int x,int y,int w,int h,Runnable run){
        View v=new View(a);v.setContentDescription(label);v.setOnClickListener(q->run.run());
        PressFeedback.attach(v);v.setFocusable(true);put(v,x,y,w,h);return v;
    }
    @Override protected void onMeasure(int width,int height){
        int w=MeasureSpec.getSize(width),h=MeasureSpec.getSize(height);setMeasuredDimension(w,h);
        for(int i=0;i<getChildCount();i++){
            View v=getChildAt(i);Rect r=(Rect)v.getTag();
            v.measure(MeasureSpec.makeMeasureSpec(r.width()*w/W,MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(r.height()*h/H,MeasureSpec.EXACTLY));
        }
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        for(int i=0;i<getChildCount();i++){
            View v=getChildAt(i);Rect box=(Rect)v.getTag();
            int x=box.left*getWidth()/W,y=box.top*getHeight()/H;
            v.layout(x,y,x+v.getMeasuredWidth(),y+v.getMeasuredHeight());
        }
    }
    View tab(int i){return tabs[i];}
    View castTarget(int focus){return focus==0?expand:focus==3?metrics[0]:tabs[focus];}
    void page(boolean expanded,DriveMode code){
        if(wide!=expanded){
            wide=expanded;
            for(Region region:regions)region.view.setTag(wide?region.expanded:region.standard);
            requestLayout();
        }
        gear(code);expand.setContentDescription(wide?"还原布局":"大仪表");
        if(start==0)shotStart=start=SystemClock.uptimeMillis();
        try{reading(Integer.parseInt(a.speed.getText().toString()));}catch(NumberFormatException e){reading(-1);}
        refresh();
    }
    void gear(DriveMode code){
        gearKey.bind(code);invalidate();
    }
    @Override protected void dispatchDraw(Canvas c){
        if(gearKey!=null&&gearKey.active()){
            float f=a.motion.level();
            gearKey.setTranslationX((DriveMode.thunderX(f)-DriveMode.thunderX(0))*getWidth()/W);
            gearKey.setTranslationY((DriveMode.thunderY(f)-DriveMode.thunderY(0))*getHeight()/H);
        }
        super.dispatchDraw(c);
        if(a.skins.colors.dim)c.drawColor(0x50000000);
    }
    void reading(int km){
        if(speed==km)return;
        speed=km;motion.read(km,SystemClock.uptimeMillis());invalidate();
    }
    void instruments(){
        for(int i=0;i<5;i++){
            String label=strip.mistLabel(i),value=strip.mistValue(i);
            if(!TextUtils.equals(labels[i],label)||!TextUtils.equals(values[i],value)){
                labels[i]=label;values[i]=value;metrics[i].setContentDescription(label+" "+value);
                if(i==0)charge=ThunderMotion.percent(value);
            }
        }
    }
    void refresh(){
        long now=System.currentTimeMillis();
        if(minute!=now/60000){
            minute=now/60000;date.setTime(now);clock=time.format(date);calendar=day.format(date);
        }
        if(meters!=a.meters){meters=a.meters;trip=String.format(Locale.ROOT,"%.2f km",meters/1000);}
        long elapsed=a.gauges.history().elapsed(SystemClock.elapsedRealtime());
        if(elapsed!=sec){
            sec=elapsed;duration=sec<0?"—":String.format(Locale.ROOT,"%02d:%02d:%02d",sec/3600,sec/60%60,sec%60);
        }
        position=a.status.getText().toString();
        play.setContentDescription(a.play.getContentDescription());
        track=a.sound.mistTitle();instruments();invalidate();
    }
    private void polygon(Path path,float... xy){
        path.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);path.close();
    }
    private void palette(int next){
        if(accent==next)return;
        accent=next;
        int light=Palette.mix(next,WHITE,.71f),deep=Palette.mix(next,0xff603304,.59f);
        metal=new LinearGradient(-170,490,520,765,new int[]{deep,next,light,next,deep,next,light},null,Shader.TileMode.CLAMP);
        scale=new LinearGradient(0,109,0,156,light,next,Shader.TileMode.CLAMP);
    }
    private void shape(Canvas c,Path p,int color,Shader shader){
        pen.setColor(color);pen.setShader(shader);c.drawPath(p,pen);pen.setShader(null);
    }
    private void text(Canvas c,CharSequence s,float x,float y,float size,float width,int color){
        if(TextUtils.isEmpty(s))return;
        pen.setTypeface(small);pen.setTextSize(size);pen.setColor(color);
        float measured=pen.measureText(s,0,s.length());
        if(measured>width)pen.setTextSize(Math.max(size*.76f,size*width/measured));
        if(measured>width/.76f)s=TextUtils.ellipsize(s,pen,width,TextUtils.TruncateAt.END);
        pen.setTextAlign(Paint.Align.CENTER);
        c.drawText(s,0,s.length(),x,y-(pen.ascent()+pen.descent())/2,pen);
    }
    private void icon(Canvas c,int id,int x,int y,int color){
        Drawable d=icons[id];d.setTint(color);d.setBounds(x-17,y-17,x+17,y+17);d.draw(c);
    }
    private void bar(Canvas c,int count){
        if(cells!=count){
            cells=count;lit.rewind();off.rewind();
            for(int i=0;i<=60;i++){
                float x=630+i*13.99f,y=176-31*Math.min(1,i/22f),h=12+Math.min(i,22)*1.14f;
                Path p=i<count?lit:off;
                p.moveTo(x,y);p.lineTo(x+h*.47f,y-h);p.rLineTo(9,0);p.lineTo(x+9,y);p.close();
            }
        }
        shape(c,off,0xff3c382f,null);shape(c,lit,WHITE,scale);
        for(int i=0;i<7;i++)text(c,MARKS[i],634+i*140,198-31*Math.min(1,i/2.2f),20,60,i*10<count?WHITE:SOFT);
    }
    private void digits(Canvas c,int km,float level){
        if(previous!=km){
            previous=km;speedPath.rewind();
            String n=km<0?"—":Integer.toString(km);
            pen.setTextAlign(Paint.Align.LEFT);pen.setTypeface(numbers);pen.setTextSize(316);
            pen.getTextPath(n,0,n.length(),0,0,speedPath);speedPath.computeBounds(bounds,true);
            digitMatrix.setScale(1,bounds.height());digitMatrix.postTranslate(0,bounds.top);
            enamel.setLocalMatrix(digitMatrix);
        }
        if(bounds.isEmpty())return;
        float h=km<0?24:232+level*6;
        float width=km<0?163:km<10?198+level*18:km<100?416+level*20:511-level*35;
        boolean badge=gearKey!=null&&gearKey.active();
        if(badge)width=Math.min(width,DriveMode.THUNDER_MAX);
        float sx=Math.min(width/bounds.width(),1.39f);
        float cx=badge?DriveMode.thunderCenter(level):814-190*level,cy=352-88*level;
        c.save();c.translate(cx,cy);c.skew(-.092f+.038f*level,0);
        c.scale(sx,h/bounds.height());c.translate(-bounds.centerX(),-bounds.centerY());
        shape(c,speedPath,WHITE,level<.5f?ivory:enamel);
        c.restore();
        // Move the unit around the lower right corner as the digits slide up.
        float unitX=badge?DriveMode.thunderX(level)+73:992-59*level+(km>=100?300:176)*level*(1-level);
        text(c,level<.5f?"KM/H":"km/h",unitX,502-144*level,30+level*5,115,level<.5f?accent:GOLD);
    }
    private void batteryIcon(Canvas c,float x,float y,int color){
        stroke.setColor(color);stroke.setStrokeWidth(2);
        c.drawRoundRect(x-12,y-7,x+10,y+7,2,2,stroke);
        stroke.setStrokeWidth(2.5f);c.drawLine(x+14,y-3,x+14,y+3,stroke);
        for(int i=-8;i<=2;i+=5)c.drawLine(x+i,y-3.5f,x+i,y+3.5f,stroke);
    }
    private void wideHeader(Canvas c,boolean demo){
        text(c,demo?"18:26":clock,126,57,40,113,WHITE);
        text(c,demo?SAMPLE_DAY:calendar,275,57,21,160,GRAY);
        pen.setColor(0x41ffffff);c.drawRect(378,46,379,68,pen);c.drawRect(1400,45,1401,69,pen);
        if(demo){
            stroke.setColor(GOLD);stroke.setStrokeWidth(1.9f);
            c.save();c.translate(427,57);c.drawCircle(0,0,6,stroke);
            for(int i=0;i<8;i++){c.drawLine(0,10,0,13,stroke);c.rotate(45);}
            c.restore();
            text(c,"18°C",484,57,25,72,WHITE);
            batteryIcon(c,1285,57,WHITE);text(c,"86%",1338,57,23,64,WHITE);
        }
        c.save();c.translate(676,57);shape(c,badge,GOLD,null);c.restore();
        pen.setLetterSpacing(.265f);text(c,"THUNDER",823,57,26,192,WHITE);pen.setLetterSpacing(0);
    }
    private void header(Canvas c,boolean demo,boolean expanded){
        if(expanded)wideHeader(c,demo);
        else{
            text(c,demo?"18:26":clock,98,53,42,113,WHITE);
            text(c,demo?SAMPLE_DAY:calendar,242,53,21,147,SOFT);
            if(demo){
                text(c,"18°C",397,53,26,132,accent);
                text(c,"86%",1320,53,25,108,WHITE);
            }
            pen.setTextSkewX(-.18f);
            text(c,"THUNDER",764,53,34,186,WHITE);pen.setTextSkewX(0);
            for(int i=0;i<3;i++){
                pen.setColor(Palette.alpha(accent,255-i*66));pen.setStrokeWidth(11);
                c.drawLine(872+i*16,65,884+i*16,38,pen);
            }
        }
        int y=expanded?57:53;
        icon(c,10,expanded?1115:1120,y,expanded?GOLD:accent);
        text(c,demo?"定位正常":position,expanded?1187:1197,y,20,114,expanded?WHITE:SOFT);
        pen.setColor(WHITE);pen.setStrokeWidth(2.6f);
        c.save();c.translate(expanded?1453:1437,y);
        for(int i=0;i<4;i++){
            float e=wide?6:12,d=wide?14:4;
            c.drawLine(e,e,d,e,pen);c.drawLine(e,e,e,d,pen);c.rotate(90);
        }
        c.restore();icon(c,5,1522,y,WHITE);
    }
    private void dock(Canvas c,boolean demo){
        pen.setColor(BLACK);c.drawRect(0,620,W,H,pen);
        shape(c,nav,WHITE,metal);
        icon(c,6,54,670,BLACK);text(c,"目的地",131,670,25,127,BLACK);
        icon(c,7,237,670,BLACK);icon(c,8,310,670,BLACK);
        float pos=demo?0:a.motion.position();
        c.save();c.translate(492+158*pos,0);
        shape(c,wedge,Palette.mix(BLACK,accent,.115f),null);
        pen.setColor(accent);c.drawRect(-107,716,50,720,pen);c.restore();
        for(int i=0;i<5;i++){
            int x=492+158*i,tint=Palette.mix(SOFT,accent,Math.max(0,1-Math.abs(pos-i)));
            icon(c,PAGES[i],x-31,670,tint);text(c,LABELS[i],x+25,670,22,91,tint);
        }
        icon(c,2,1243,670,accent);text(c,demo?"夜曲":track,1309,670,22,93,WHITE);
        icon(c,11,1392,670,WHITE);icon(c,12,1530,670,WHITE);
        if(demo)icon(c,14,1462,670,accent);
        else{
            c.save();c.translate(75,105);a.sound.mistIcon(c,accent);c.restore();
            pen.setColor(accent);c.drawRect(1225,709,1225+317*a.sound.mistProgress(),712,pen);
        }
    }
    private void telemetry(Canvas c,boolean demo){
        String[] data=demo?SAMPLE:values;
        pen.setColor(0x43ffffff);c.drawRect(1149,218,1151,510,pen);
        text(c,"车辆电量",1263,243,24,150,SOFT);
        int percent=demo?86:charge;
        text(c,percent<0?"—":data[0],1298,335,104,222,accent);
        pen.setStrokeWidth(5);
        for(int i=0;i<10;i++){
            pen.setColor(percent>10*i?accent:0xff453f35);
            c.drawLine(1431+i*8,364,1459+i*8,297,pen);
        }
        for(int i=1;i<=2;i++){
            int x=1265+188*(i-1);
            text(c,demo?(i==1?"电压":"功率"):labels[i],x,437,22,177,SOFT);
            text(c,data[i],x,486,37,166,WHITE);
        }
        shape(c,flag,0xff201e19,null);shape(c,line,accent,null);
        for(int i=0;i<4;i++){
            int x=588+i*248;
            String name=i==0?"行程":i==1?"用时":demo?(i==2?"前轮胎压":"后轮胎压"):labels[i+1];
            String value=i==0?(demo?"18.60 km":trip):i==1?(demo?"00:32:16":duration):data[i+1];
            text(c,name,x,582,21,89,accent);
            text(c,value,x+119,582,29,144,WHITE);
        }
    }
    private void flare(Canvas c,float x,float y,float rx,float ry,int alpha){
        c.save();c.translate(x,y);c.scale(rx,ry);
        pen.setColor(Color.WHITE);pen.setAlpha(alpha);pen.setShader(glow);
        c.drawCircle(0,0,1,pen);pen.setShader(null);pen.setAlpha(255);c.restore();
    }
    private void wideDock(Canvas c,boolean demo){
        pen.setColor(INK);c.drawRect(0,620,W,H,pen);
        pen.setColor(0x29ffffff);c.drawRect(70,618.5f,1520,619.5f,pen);
        icon(c,6,87,668,GOLD);text(c,"目的地",157,668,23,107,WHITE);
        icon(c,7,254,668,WHITE);icon(c,8,330,668,WHITE);
        pen.setColor(0x38ffffff);c.drawRect(391,653,392,684,pen);c.drawRect(1190,653,1191,684,pen);
        float pos=demo?0:a.motion.position(),x=484+153*pos;
        flare(c,x,622,85,27,46);
        pen.setColor(accent);c.drawRoundRect(x-49,617.5f,x+49,620.5f,1.5f,1.5f,pen);
        for(int i=0;i<5;i++){
            int center=484+153*i,tint=Palette.mix(0xffd4d3ce,accent,Math.max(0,1-Math.abs(pos-i)));
            icon(c,PAGES[i],center-30,668,tint);text(c,LABELS[i],center+25,668,22,91,tint);
        }
        icon(c,2,1240,668,GOLD);text(c,demo?"夜曲":track,1303,668,22,92,WHITE);
        icon(c,11,1384,668,WHITE);icon(c,12,1508,668,WHITE);
        pen.setColor(0xffffdaa0);c.drawCircle(1445,668,24,pen);
        if(demo){
            pen.setColor(INK);c.drawRoundRect(1440,661,1443,675,1,1,pen);c.drawRoundRect(1447,661,1450,675,1,1,pen);
        }else{
            c.save();c.translate(58,103);a.sound.mistIcon(c,INK);c.restore();
            pen.setColor(accent);c.drawRect(1225,709,1225+298*a.sound.mistProgress(),712,pen);
        }
    }
    private void ruler(Canvas c,float km,int light){
        float x=ThunderMotion.rulerX(km),y=ThunderMotion.rulerY(x);
        if(trail!=null){
            photo.setAlpha(Math.min(255,light+32));c.drawBitmap(trail,null,trailCrop,photo);
        }
        stroke.setColor(0xbd847a67);stroke.setStrokeWidth(2);c.drawPath(ruler,stroke);
        stroke.setColor(0x95c7c4bd);stroke.setStrokeWidth(1.5f);c.drawPath(minor,stroke);
        stroke.setStrokeWidth(2.3f);c.drawPath(major,stroke);
        if(km>0){
            flare(c,x,y,276,28,40);
            c.save();c.clipRect(376,380,x+1.5f,460);
            stroke.setColor(GOLD);c.drawPath(major,stroke);stroke.setStrokeWidth(1.5f);c.drawPath(minor,stroke);
            stroke.setStrokeWidth(10);stroke.setColor(0x28ffbd52);c.drawPath(ruler,stroke);
            stroke.setStrokeWidth(3.5f);stroke.setColor(0xffffd485);c.drawPath(ruler,stroke);
            stroke.setStrokeWidth(1.25f);stroke.setColor(0xffffefce);c.drawPath(ruler,stroke);
            c.restore();
            flare(c,x,y,92,3,light);flare(c,x,y,4,24,130);flare(c,x,y,13,10,250);
            pen.setColor(WHITE);c.drawCircle(x,y,2.6f,pen);
        }
        for(int i=0;i<MARKS.length;i++){
            float tick=ThunderMotion.rulerX(i*20);
            text(c,MARKS[i],tick,ThunderMotion.rulerY(tick)+45,17,49,km>=i*20?0xffdac7aa:0xffc2b7a6);
        }
    }
    // Lay out the number and its smaller unit as one run. Cloud status can be plain text.
    private void quantity(Canvas c,String value,float x,float y,float size,float width,int color){
        if(TextUtils.isEmpty(value))value="—";
        int split=value.lastIndexOf(' ');
        if(split<=0){text(c,value,x,y,size,width,color);return;}
        pen.setTypeface(numbers);pen.setTextAlign(Paint.Align.LEFT);pen.setTextSize(size);
        float number=pen.measureText(value,0,split);
        float unit=size*.56f;pen.setTextSize(unit);
        float total=number+12+pen.measureText(value,split+1,value.length());
        float scale=Math.min(1,width/total);
        c.save();c.translate(x,y);c.scale(scale,scale);
        pen.setTextSize(size);pen.setColor(color);
        c.drawText(value,0,split,-total/2,-(pen.ascent()+pen.descent())/2,pen);
        pen.setTextSize(unit);pen.setColor(GOLD);
        c.drawText(value,split+1,value.length(),number+12-total/2,size*.35f,pen);
        c.restore();
    }
    private void wideData(Canvas c,boolean demo){
        String[] data=demo?SAMPLE:values;
        pen.setColor(WHITE);pen.setShader(divider);c.drawRect(312,129,313.4f,601,pen);pen.setShader(null);
        batteryIcon(c,90,157,GOLD);text(c,"车辆电量",164,157,22,130,GRAY);
        int percent=demo?86:charge;
        quantity(c,percent<0?"—":data[0],155,219,92,178,GOLD);
        pen.setColor(0xff534939);c.drawRoundRect(75,274,253,278,2,2,pen);
        if(percent>0){
            pen.setColor(WHITE);pen.setShader(goldBar);
            c.drawRoundRect(75,274,75+1.78f*percent,278,2,2,pen);pen.setShader(null);
        }
        stroke.setColor(GOLD);stroke.setStrokeWidth(1.8f);
        // Keep the portrait and dock edge-to-edge. Move just the trip block
        // when the camera intersects the expanded instrument's left column.
        float shift=demo?0:Math.max(0,a.dialInset(this)*W/(float)getWidth()-53);
        c.save();c.translate(shift,0);
        c.drawLine(80,357,85,337,stroke);c.drawLine(98,357,93,337,stroke);
        c.drawLine(89,339,89,342,stroke);c.drawLine(89,347,89,353,stroke);
        text(c,"本次行程",164,347,22,130,GRAY);
        quantity(c,demo?"18.60 km":trip,158,400,46,190,WHITE);
        c.restore();
        c.drawCircle(89,504,10,stroke);c.drawLine(89,498,89,504,stroke);c.drawLine(89,504,94,507,stroke);
        text(c,"骑行用时",164,504,22,130,GRAY);text(c,demo?"00:32:16":duration,167,556,43,205,WHITE);
        for(int i=0;i<4;i++){
            int x=444+i*177;
            String label=demo?(i==0?"电压":i==1?"功率":i==2?"前轮胎压":"后轮胎压"):labels[i+1];
            text(c,label,x,521,22,158,GRAY);
            quantity(c,data[i+1],x,568,39,158,WHITE);
            if(i<3){pen.setColor(0x46ecc587);c.drawRect(x+91,534,x+92,568,pen);}
        }
    }
    private void guidance(Canvas c,boolean demo,float level){
        if(!demo&&a.guidePanel.getDisplayedChild()==1){
            int x=level>=.5f?1136:0;
            pen.setColor(0xe0080808);c.drawRect(x,430,x+448,609,pen);
            text(c,a.guideHead.getText(),x+224,482,33,395,accent);
            text(c,a.guideBody.getText(),x+224,553,25,390,WHITE);
        }
    }
    private Bitmap shot(View target,int frame,boolean expanded){
        if(clip!=null&&clipWide!=expanded){clip.close();clip=null;}
        if(frame>=0){
            if(clip==null){
                clipWide=expanded;
                String pattern=expanded?"wide/w%03d.webp":"motion/t%03d.webp";
                clip=new DialClip(a,"dials/thunder/"+pattern,ThunderMotion.LAST,4);
            }
            return clip.nearest(frame,target);
        }else if(clip!=null)releaseShot();
        return null;
    }
    private void portrait(Canvas c,Bitmap image,int alpha){
        photo.setAlpha(255);
        if(image!=null){c.drawBitmap(image,null,crop,photo);return;}
        if(rest!=null)c.drawBitmap(rest,null,crop,photo);
        if(strike!=null){
            photo.setAlpha(rest==null?255:alpha);
            c.drawBitmap(strike,null,crop,photo);
        }
    }
    void drawScene(Canvas c,int width,int height,Palette theme,int km,long timeMs,boolean moving,View target,int frame){
        boolean demo=strip==null;
        float level=demo?ThunderMotion.previewLevel(timeMs):a.motion.level();
        if(demo)wide=level>=.5f;
        palette(theme.accent);
        c.save();c.scale(width/(float)W,height/(float)H);
        boolean expanded=level>=.5f;
        Bitmap image=shot(target,frame,expanded);
        int alpha=ThunderMotion.light(timeMs,km,moving&&frame<0);
        float indicated=demo?km:motion.speed(SystemClock.uptimeMillis(),moving);
        c.drawColor(expanded?INK:BLACK);
        if(!expanded){
            portrait(c,image,alpha);bar(c,ThunderMotion.ticks(indicated));telemetry(c,demo);
        }else{
            if(image==null)image=poster;
            photo.setAlpha(255);
            if(image!=null)c.drawBitmap(image,null,wideCrop,photo);
            pen.setColor(WHITE);pen.setShader(feather);c.drawRect(720,0,808,620,pen);pen.setShader(null);
            ruler(c,indicated,alpha);wideData(c,demo);
        }
        // Never mix two telemetry readouts. The clock, speed and controls stay opaque.
        if(level>0&&level<1){
            pen.setColor(Palette.alpha(BLACK,Math.round(255*DeckTiming.resize(1-Math.abs(2*level-1)))));
            c.drawRect(0,0,W,620,pen);
        }
        guidance(c,demo,level);
        header(c,demo,expanded);
        digits(c,km,level);
        if(expanded)wideDock(c,demo);else dock(c,demo);
        c.restore();
    }
    void releaseShot(){
        removeCallbacks(tick);shotStart=-1;
        if(clip!=null){clip.close();clip=null;}
    }
    @Override protected void onDetachedFromWindow(){
        releaseShot();start=0;super.onDetachedFromWindow();
    }
    @Override public void onVisibilityAggregated(boolean visible){
        super.onVisibilityAggregated(visible);
        if(!visible)releaseShot();
        else invalidate();
    }
    private boolean motionEnabled(){
        return ThunderMotion.enabled(PressFeedback.themed(this),a.motion.dialEffects());
    }
    private boolean parked(){
        return ThunderMotion.parked(speed,a.roadMap.driving(),a.hub.riding());
    }
    @Override protected void onDraw(Canvas c){
        if(strip==null)return;
        long now=SystemClock.uptimeMillis();
        boolean animate=motionEnabled();
        removeCallbacks(tick);
        long elapsed=shotStart<0?-1:now-shotStart;
        int frame=animate&&elapsed>=0&&parked()?ThunderMotion.frame(elapsed,false):-1;
        if(frame<0)shotStart=-1;
        drawScene(c,getWidth(),getHeight(),a.skins.colors,speed,now-start,animate,this,frame);
        if(animate){
            if(motion.changing(now))postInvalidateOnAnimation();
            else if(frame>=0)postDelayed(tick,ThunderMotion.delay(elapsed));
            else if(speed>0||now-start<2200)postDelayed(tick,42);
        }
    }
}
