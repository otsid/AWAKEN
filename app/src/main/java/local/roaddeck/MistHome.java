package local.roaddeck;

import android.graphics.*;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.*;
import android.widget.LinearLayout;
import android.graphics.drawable.Drawable;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Artwork and touch targets share a 1584 by 720 design grid. Only the
 * portrait layer needs to redraw while a new speed sample settles. */
final class MistHome extends ViewGroup {
    private static final int DARK=0xff211e1b, PAPER=0xfff4f0e9, WHITE=0xfffffdf8;
    private final Main host;
    private final VehicleStrip strip;
    private final TextPaint pen=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Typeface label=Typeface.create("sans-serif-medium",0);
    private final Path tick=new Path(),digits=new Path(),butterfly=new Path();
    private final Paint speedInk=new Paint(Paint.ANTI_ALIAS_FLAG);
    private int outlinedSpeed=Integer.MIN_VALUE;
    private float advance;
    private double lastMeters=Double.NaN;
    private long lastSecond=-1;
    private String distanceText,elapsedText;
    private final RectF design=new RectF(0,0,1584,720);
    private final RectF photo=new RectF(0,0,655,720);
    private final MistMotion motion=new MistMotion();
    private final MistLight light=new MistLight();
    private final DialClip clip;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final View picture,display,flowBand;
    private final View speedArea,playArea,location,battery;
    private final ModeBadge gearButton;
    final LinearLayout content;
    private boolean wide,full;
    private static final int TAB_X=27,TAB_Y=119,TAB_W=125,TAB_H=91,TAB_RADIUS=26,TAB_STEP=113;
    private final View[] tabs=new View[5];
    private final String[] names={"桌面","导航","音乐","应用","设置"};
    private final int[] pages={0,1,2,4,5};
    private final Drawable[] icons=new Drawable[11];
    private final View expand,trip,control;
    private final View[] shortcuts=new View[3];
    private final Paint bg=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path trend=new Path();
    private final LinearGradient walnut=new LinearGradient(193,105,866,436,0xff433a32,DARK,Shader.TileMode.CLAMP);
    private final View[] metrics=new View[5];
    private Bitmap frame,rest,sleeve;
    private BitmapShader landscape;
    private final Paint mountainPaint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private long entrance=-1;
    private boolean closed,scheduled,intro=true;
    private int speed=-1;
    private long replayStart=-1;
    private final Rect coverCrop=new Rect();
    private final RectF coverBox=new RectF(1015,521,1113,619);
    private final Path coverClip=new Path();
    private final RectF musicBox=new RectF(995,504,1535,639);
    private final Path musicClip=new Path();
    private final Rect shadeStrip=new Rect();
    private final Paint imagePaint=new Paint(Paint.FILTER_BITMAP_FLAG);
    private final java.text.SimpleDateFormat clock=new java.text.SimpleDateFormat("HH:mm",Locale.CHINA);
    private final java.text.SimpleDateFormat date=new java.text.SimpleDateFormat("MM/dd",Locale.CHINA);
    private static Bitmap load(Main a,String file){
        return SourceArt.render("mist/"+file,0);
    }
    static void thumbnail(Main a,Canvas c){
        Bitmap b=load(a,"gallery.jpg");
        if(b!=null)c.drawBitmap(b,null,new RectF(0,30,460,240),new Paint(Paint.FILTER_BITMAP_FLAG));
    }
    MistHome(Main a,VehicleStrip rail,TopStrip.PhoneBattery phoneBattery){
        super(a);host=a;strip=rail;setBackgroundColor(PAPER);
        clip=new DialClip(a,"dials/mist/p%02d.jpg",MistMotion.LAST,5);
        coverClip.addRoundRect(coverBox,18,18,Path.Direction.CW);
        musicClip.addRoundRect(musicBox,18,18,Path.Direction.CW);
        tick.moveTo(0,8);tick.lineTo(5,-8);tick.lineTo(11,-8);tick.lineTo(6,8);tick.close();
        butterfly.moveTo(0,2);butterfly.cubicTo(-2,-8,-10,-13,-18,-13);
        butterfly.quadTo(-17,-1,-9,2);butterfly.cubicTo(-15,12,-3,19,0,2);butterfly.close();
        speedInk.setTypeface(ThemeType.face(Palette.MIST,2));
        speedInk.setTextSize(245);speedInk.setLetterSpacing(-.026f);
        speedInk.setColor(WHITE);speedInk.setSubpixelText(true);
        picture=new View(a){
            @Override protected void onDraw(Canvas c){
                if(closed||host.screen!=0)return;
                c.scale(getWidth()/655f,getHeight()/720f);
                drawPortrait(c);
            }
        };
        display=new View(a){
            @Override protected void onDraw(Canvas c){
                c.scale(getWidth()/1584f,getHeight()/720f);
                if(host.screen==0){
                    if(frame!=null)drawFrame(c);
                    drawRail(c,0);
                    float f=host.motion.level();
                    syncBand(f);dashboardCard(c,f);
                    if(f>.9f)restoreIcon(c);
                    status(c);drawReadings(c);drawPlayer(c);
                }else{
                    drawShell(c);
                    status(c);
                }
            }
        };
        put(picture,929,0,655,720);put(display,0,0,1584,720);
        // Only the narrow moving band needs repainting between telemetry samples.
        flowBand=new View(a){
            @Override protected void onDraw(Canvas c){
                c.scale(getWidth()/699f,getHeight()/72f);
                if(drawFlow(c,36))postInvalidateDelayed(42);
            }
        };
        put(flowBand,193,332,699,72);
        picture.setContentDescription("玄白 · 停车时长按重播");
        picture.setOnLongClickListener(v->{
            if(!PressFeedback.themed(v)){host.tell("请先开启主题动效");return true;}
            if(speed>2||host.roadMap.driving()){host.tell("请停车后预览");return true;}
            clip.detach(picture);motion.reset();replayStart=SystemClock.elapsedRealtime();picture.invalidate();
            return true;
        });
        io.execute(()->{
            Bitmap layer=load(host,"frame.png");
            Bitmap peaks=load(a,"mountains.webp"),cover=load(a,"sleeve.webp");
            if(layer!=null)layer.prepareToDraw();
            if(peaks!=null)peaks.prepareToDraw();
            host.timer.post(()->{
                if(closed)return;
                frame=layer;sleeve=cover;
                if(cover!=null)host.sound.mistSleeveReady(cover);
                if(peaks!=null){
                    landscape=new BitmapShader(peaks,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
                    Matrix landscapeMatrix=new Matrix();
                    landscapeMatrix.setScale(699f/peaks.getWidth(),699f/peaks.getWidth());
                    landscapeMatrix.postTranslate(193,105);landscape.setLocalMatrix(landscapeMatrix);
                    mountainPaint.setShader(landscape);
                }
                display.invalidate();
            });
        });
        content=new LinearLayout(a);
        content.setOrientation(LinearLayout.HORIZONTAL);
        put(content,184,95,1362,613);
        for(int i=0;i<icons.length;i++)icons[i]=Studio.icon(i,DARK,24);
        for(int i=0;i<5;i++){
            int page=pages[i];
            tabs[i]=button(names[i],10,108+i*TAB_STEP,167,TAB_STEP,()->{if(page!=a.screen)a.go(page);else if(page==0)a.showHome();});
            int ix=i;
            metrics[i]=button(rail.mistLabel(i),193+139*i,425,139,168,()->rail.openMetric(ix));
        }
        speedArea=button("车速",193,110,370,286,()->a.go(12));
        trip=button("本次行程，点击重置",570,110,318,286,a::resetTrip);
        shortcuts[0]=button("搜索目的地",193,602,366,103,()->a.search(null));
        for(int i=0;i<2;i++){
            String key=i==0?"家":"公司";
            shortcuts[i+1]=button(key,570+i*166,602,161,103,()->a.visit(key));
            shortcuts[i+1].setOnLongClickListener(v->{a.search(key);return true;});
        }
        gearButton=new ModeBadge(a);
        put(gearButton,DriveMode.MIST_X,DriveMode.MIST_Y,DriveMode.MIST_W,DriveMode.MIST_H);
        put(a.weather.mist,405,13,179,82);
        location=button("定位",584,10,226,82,a::enable);
        location.setOnLongClickListener(v->{a.hub.details();return true;});
        battery=phoneBattery;
        put(battery,828,36,104,38);
        expand=button("大仪表",1276,16,86,82,()->{
            a.prefs.edit().putBoolean("dashboard.expanded",!wide).apply();a.go(0);
        });
        control=button("控制中心",1364,16,182,82,a.desktop::controls);
        button("打开音乐",995,504,270,135,()->a.go(2));
        button("上一首",1265,504,80,135,()->a.transport(KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        playArea=button("播放",1345,504,82,135,()->a.transport(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        button("下一首",1427,504,108,135,()->a.transport(KeyEvent.KEYCODE_MEDIA_NEXT));
    }
    View tabView(int index){return tabs[index];}
    Bitmap sleeve(){return sleeve;}
    void musicGeometry(MusicReturn.Layout out){
        out.mist(display,musicBox,coverBox,label);
    }
    private void drawFrame(Canvas c){
        if(host.motion.cardPhase()>=1){c.drawBitmap(frame,null,design,imagePaint);return;}
        // The card is printed on the transparent frame. Extend its adjacent
        // shadow strip underneath so the portrait remains visible on entry.
        int saved=c.save();
        c.clipOutPath(musicClip);
        c.drawBitmap(frame,null,design,imagePaint);
        c.restoreToCount(saved);
        saved=c.save();
        c.clipPath(musicClip);
        int x=frame.getWidth()*1540/1584;
        shadeStrip.set(x,0,x+2,frame.getHeight());
        c.drawBitmap(frame,shadeStrip,design,imagePaint);
        c.restoreToCount(saved);
    }
    View castTarget(int focus){
        return focus==0?expand:focus==3?metrics[0]:tabs[focus];
    }
    boolean expanded(){return wide;}
    void page(int screen,boolean expanded){
        host.motion.select(screen,display);
        wide=expanded;
        full=false;
        for(int i=0;i<getChildCount();i++){
            View v=getChildAt(i);
            boolean shared=v==display||v==location||v==control||v==battery||v==host.weather.mist;
            for(View tab:tabs)if(v==tab)shared=true;
            boolean show=v==content?screen!=0:shared||screen==0;
            if(v==gearButton&&!gearButton.active())show=false;
            if(wide&&(v==shortcuts[0]||v==shortcuts[1]||v==shortcuts[2]))show=false;
            v.setVisibility(show?VISIBLE:GONE);
        }
        content.setTag(new Rect(184,95,1546,708));
        for(int i=0;i<5;i++){
            // The rail survives page changes, unlike the content it switches.
            tabs[i].setPressed(false);
            tabs[i].setSelected(pages[i]==(screen>=10?5:screen));
            int x=193+139*i,y=wide?518:425;
            metrics[i].setTag(new Rect(x,y,x+139,y+168));
        }
        expand.setContentDescription(wide?"还原布局":"大仪表");
        speedArea.setTag(new Rect(193,110,wide?602:563,wide?415:396));
        trip.setTag(new Rect(wide?603:570,110,888,wide?415:396));
        if(screen!=0)stopPortrait();else picture.invalidate();
        display.invalidate();requestLayout();
    }
    void fullMap(boolean value){
        if(host.screen!=1)return;
        page(1,false);full=value;
        if(value){
            for(int i=0;i<getChildCount();i++)if(getChildAt(i)!=content)getChildAt(i).setVisibility(GONE);
            content.setTag(new Rect(0,0,1584,720));
        }
        requestLayout();
    }
    @Override protected void dispatchDraw(Canvas c){
        super.dispatchDraw(c);
        if(!full&&host.skins.colors.dim)c.drawColor(0x50000000);
    }
    private void put(View v,int x,int y,int w,int h){
        v.setTag(new Rect(x,y,x+w,y+h));addView(v);
    }
    private View button(String name,int x,int y,int w,int h,Runnable action){
        View v=new View(host);v.setContentDescription(name);v.setFocusable(true);
        v.setOnClickListener(q->action.run());PressFeedback.attach(v);
        put(v,x,y,w,h);return v;
    }
    @Override protected void onMeasure(int w,int h){
        int width=MeasureSpec.getSize(w),height=MeasureSpec.getSize(h);
        setMeasuredDimension(width,height);
        for(int i=0;i<getChildCount();i++){
            View child=getChildAt(i);Rect r=(Rect)child.getTag();
            child.measure(MeasureSpec.makeMeasureSpec(Math.round(width*r.width()/1584f),MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.round(height*r.height()/720f),MeasureSpec.EXACTLY));
        }
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        for(int i=0;i<getChildCount();i++){
            View child=getChildAt(i);Rect box=(Rect)child.getTag();
            int x=Math.round(getWidth()*box.left/1584f),y=Math.round(getHeight()*box.top/720f);
            child.layout(x,y,x+child.getMeasuredWidth(),y+child.getMeasuredHeight());
        }
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        try{speed=Integer.parseInt(host.speed.getText().toString());}catch(NumberFormatException e){speed=-1;}
        post(this::refresh);
    }
    @Override protected void onDetachedFromWindow(){
        trim();super.onDetachedFromWindow();
    }
    @Override public void onVisibilityAggregated(boolean visible){
        super.onVisibilityAggregated(visible);
        if(visible){picture.invalidate();flowBand.invalidate();}else pausePortrait();
    }
    void release(){closed=true;stopPortrait();clip.close();io.shutdownNow();frame=rest=lastPortrait=sleeve=null;landscape=null;mountainPaint.setShader(null);}
    void trim(){stopPortrait();clip.trim();rest=lastPortrait=null;}
    void refreshPortrait(){
        if(closed||host.screen!=0)return;
        flowBand.invalidate();
        if(!PressFeedback.themed(picture)){
            pausePortrait();lit=false;
        }
        picture.invalidate();
    }
    private void pausePortrait(){removeCallbacks(step);scheduled=false;light.pause();}
    private void stopPortrait(){
        pausePortrait();replayStart=entrance=-1;motion.reset();clip.detach(picture);
    }
    private final Runnable step=this::tickPortrait;
    private void tickPortrait(){
        scheduled=false;
        if(!closed&&host.screen==0&&PressFeedback.themed(picture))picture.invalidate();
    }
    private void drawPortrait(Canvas c){
        boolean enabled=PressFeedback.themed(picture);
        if(rest==null){
            rest=enabled?clip.nearest(0,picture):clip.at(0,picture);
            if(rest==null)return;
        }
        long now=SystemClock.elapsedRealtime();
        if(intro&&host.visible){
            intro=false;
            if(enabled&&speed<=2&&!host.roadMap.driving()){
                replayStart=now;
                if(!host.motion.light()){
                    entrance=now;
                    display.invalidate();
                }
            }
        }
        if(!enabled||speed>2||now-replayStart>=5200)replayStart=-1;
        if(!enabled||speed>2||now-entrance>=1400)entrance=-1;
        // Preview drives the portrait alone. Never inject a simulated GPS speed.
        int index=motion.frame(now,replayStart>=0?50:speed,enabled);
        // Warm frames 1 and 2 while parked. Never flash the last cruising pose on restart.
        Bitmap decoded=enabled?clip.nearest(index,picture):null;
        lastPortrait=index==0||decoded==null?rest:decoded;lastPose=index;lit=enabled;
        c.drawBitmap(lastPortrait,null,photo,imagePaint);
        if(motion.restOpacity()>0){
            imagePaint.setAlpha(Math.round(255*motion.restOpacity()));
            c.drawBitmap(rest,null,photo,imagePaint);imagePaint.setAlpha(255);
        }
        if(enabled)light.draw(c,now,speed,index);
        if(entrance>=0)drawArrival(c,now);
        if(enabled&&!scheduled){
            scheduled=true;postOnAnimationDelayed(step,motion.delay(now));
        }
    }
    void reading(int value){
        if(host.screen!=0||!isAttachedToWindow())return;
        if(value!=speed){speed=value;display.invalidate();flowBand.invalidate();picture.invalidate();}
        speedArea.setContentDescription(speed<0?"暂无车速":"车速 "+speed+" km/h");
    }
    void refresh(){
        if(!isAttachedToWindow()||closed)return;
        if(host.screen==0)reading(speed);
        if(!TextUtils.equals(location.getContentDescription(),host.status.getText()))location.setContentDescription(host.status.getText());
        if(host.screen!=0){display.invalidate();return;}
        flowBand.invalidate();
        playArea.setContentDescription(host.play.getContentDescription());
        for(int i=0;i<5;i++)metrics[i].setContentDescription(strip.mistLabel(i)+" "+strip.mistValue(i));
        display.invalidate();
    }
    private void write(Canvas c,String s,float x,float y,float size,float limit,int color,int role,boolean center){
        pen.setColor(color);pen.setTextSize(size);pen.setTextScaleX(1);
        pen.setTypeface(role<0?label:ThemeType.face(Palette.MIST,role));
        pen.setTextAlign(center?Paint.Align.CENTER:Paint.Align.LEFT);
        pen.setLetterSpacing(role==2?-.026f:0);
        if(role<0)s=TextUtils.ellipsize(s,pen,limit,TextUtils.TruncateAt.END).toString();
        else{
            float width=pen.measureText(s);
            if(width>limit)pen.setTextScaleX(limit/width);
        }
        c.drawText(s,x,y,pen);
    }
    private void icon(Canvas c,int id,int x,int y,int side,int color){
        Drawable d=icons[id];d.setTint(color);d.setBounds(x,y,x+side,y+side);d.draw(c);
    }
    private void box(Canvas c,int l,int t,int r,int b,int radius,int color){
        bg.setColor(color);c.drawRoundRect(l,t,r,b,radius,radius,bg);
    }
    private void drawRail(Canvas c,int extra){drawRail(c,extra,false);}
    private void drawRail(Canvas c,int extra,boolean cast){
        int center=TAB_X+TAB_W/2;
        if(!cast&&getWidth()>0){
            int camera=Math.round(host.dialInset(this)*1584f/getWidth());
            center=Math.max(center,Math.min(112,camera+30));
        }
        box(c,ShellPolicy.MIST_RAIL_X,20,163,700+extra,38,DARK);
        icon(c,9,center-23,49,46,WHITE);
        float index=host.motion.position();
        int top=Math.round(TAB_Y+index*TAB_STEP+(2*index+1)*extra/10);
        float stretch=host.motion.stretch();
        int extraHeight=Math.round(stretch*TAB_H/2),inset=Math.round(stretch*TAB_W*.11f);
        box(c,TAB_X+inset,top-extraHeight,TAB_X+TAB_W-inset,top+TAB_H+extraHeight,TAB_RADIUS,0xff88634f);
        for(int i=0;i<5;i++){
            int y=TAB_Y+i*TAB_STEP+(2*i+1)*extra/10;
            float weight=DeckTiming.unit(1-Math.abs(index-i));
            int fg=Palette.mix(0xffded5ca,WHITE,weight);
            int size=Math.round(30+3*weight);
            icon(c,pages[i],center-size/2,y+28-size/2,size,fg);
            write(c,names[i],center,y+71,21,74,fg,-1,true);
        }
    }
    private void drawShell(Canvas c){
        drawRail(c,0);
        String title=host.screen==1?"导航":host.screen==2?"音乐":host.screen==4?"应用":host.screen==10?"主题与壁纸":host.screen==12?"车辆连接":"设置";
        write(c,"M I S T",1320-32*title.length()-120,63,21,96,0xff88634f,1,false);
        write(c,"/",1320-32*title.length()-27,63,20,19,0xffaa9988,0,false);
        write(c,title,1320-32*title.length(),64,26,32*title.length(),DARK,-1,false);
        controlButton(c);
    }
    void castShell(Canvas c,CastLayout layout){
        int save=c.save();
        float scale=layout.mistRailScale();
        c.scale(scale,scale);
        drawRail(c,layout.mistRailExtra(),true);
        c.restoreToCount(save);
        save=c.save();
        float button=layout.y/80f;
        c.translate(CastSize.WIDTH-24-1534*button,layout.y*.5f-56*button);
        c.scale(button,button);
        controlButton(c);
        c.restoreToCount(save);
    }
    private void controlButton(Canvas c){
        box(c,1368,27,1534,85,29,DARK);
        icon(c,5,1386,43,26,WHITE);
        write(c,"控制中心",1424,64,22,99,WHITE,-1,false);
    }
    // The standard frame has labels baked into its pixels. Always cover that
    // area and draw the same live type, icons and ticks, even at level zero.
    private void dashboardCard(Canvas c,float f){
        box(c,180,91,909,720,0,PAPER);
        if(frame!=null){
            artwork(c,181,418,906,595,103*f);
            if(f<1)artwork(c,181,595,906,720,112*f);
        }
        drawLandscape(c,406+94*f);
        identity(c);
        float divider=568+29*f;
        bg.setColor(0xff82756b);c.drawRoundRect(divider,144,divider+2,338+29*f,1,1,bg);
        float labelX=643-11*f,labelY=176-12*f;
        if(f<1){
            float x=labelX-26,y=labelY-10;
            bg.setColor(Palette.alpha(0xfff1daca,Math.round(255*(1-f))));
            bg.setStyle(Paint.Style.STROKE);bg.setStrokeWidth(1.8f);
            c.drawLine(x-9,y+9,x-3,y-9,bg);c.drawLine(x+9,y+9,x+3,y-9,bg);
            c.drawLine(x,y-2,x,y+2,bg);c.drawLine(x,y+5,x,y+8,bg);
            y+=113;c.drawCircle(x,y,10,bg);
            c.drawLine(x,y-7,x,y,bg);c.drawLine(x,y,x+5,y+3,bg);
            bg.setStyle(Paint.Style.FILL);
        }
        write(c,"本次里程",labelX,labelY,21,196,0xfff1daca,-1,false);
        write(c,"行程用时",labelX,labelY+113,21,196,0xfff1daca,-1,false);
        write(c,"km/h",458+30*f,320+20*f,28,93,WHITE,1,false);
        // Reveal the full text together once there is room below the tick marks.
        if(f>.6f){
            c.save();c.translate(0,-72*(1-f));drawTrend(c,DeckTiming.resize((f-.6f)/.4f));c.restore();
        }
    }
    private void drawLandscape(Canvas c,float bottom){
        bg.setShader(walnut);
        c.drawRoundRect(193,105,892,bottom,31,31,bg);
        bg.setShader(null);
        if(landscape==null)return;
        // Use uniform scaling for the moon and extend only the dark foreground.
        c.drawRoundRect(193,105,892,bottom,31,31,mountainPaint);
    }
    // A brief reveal inside the existing portrait mask. Never occlude readings,
    // directions, media controls or the five-key focus ring.
    private void drawArrival(Canvas c,long now){
        long age=now-entrance;
        if(age<0||age>=1400||speed>2||host.roadMap.driving()||!PressFeedback.themed(picture))return;
        float in=DeckTiming.ease(age,435),out=1-DeckTiming.ease(age-1000,400);
        int alpha=Math.round(255*in*out);
        int saved=c.save();c.clipRect(0,0,655,720);
        bg.setColor(Palette.alpha(DARK,Math.round(218*out)));c.drawRect(0,0,655,720,bg);
        c.save();c.translate(335,221+42*(1-in));c.scale(2.45f*(.74f+.26f*(float)Math.cos(age*.015)),2.45f);
        bg.setColor(Palette.alpha(0xffefceaa,alpha));c.drawPath(butterfly,bg);
        c.scale(-1,1);c.drawPath(butterfly,bg);c.restore();
        write(c,"A W A K E N",335,325,51,420,Palette.alpha(WHITE,alpha),1,true);
        write(c,"玄 白   /   M I S T",335,377,23,350,Palette.alpha(0xffefceaa,alpha),0,true);
        float width=180*DeckTiming.ease(age,1100);
        bg.setColor(Palette.alpha(0xffefceaa,alpha/2));bg.setStrokeWidth(1.5f);
        c.drawLine(335-width,418,335+width,418,bg);c.restoreToCount(saved);
    }
    private void identity(Canvas c){
        long age=SystemClock.elapsedRealtime()-entrance;
        boolean opening=entrance>=0&&age>=0&&age<1400&&speed<=2&&PressFeedback.themed(display);
        float phase=opening?age/1400f:1;
        float wing=opening?.76f+.24f*(float)Math.cos(phase*4*Math.PI):1;
        int saved=c.save();
        c.translate(240,141+8*(1-phase));c.scale(wing,1);
        bg.setColor(0xffefceaa);c.drawPath(butterfly,bg);c.scale(-1,1);c.drawPath(butterfly,bg);
        c.restoreToCount(saved);
        write(c,"A W A K E N",269,149,21,128,WHITE,1,false);
        if(opening){
            // Keep live readings legible throughout startup.
            int fade=Math.round(210*(float)Math.sin(Math.PI*phase));
            bg.setColor(Palette.alpha(0xffffe3b7,fade));bg.setStrokeWidth(2);
            c.drawLine(225,161,225+169*phase,161,bg);
            display.postInvalidateDelayed(32);
        }
    }
    private boolean drawFlow(Canvas c,float y){
        long now=SystemClock.elapsedRealtime();
        double watts=strip.signedPower(now);
        MistMotion.Flow flow=MistMotion.flow(watts,speed);
        boolean incoming=flow==MistMotion.Flow.RETURN||flow==MistMotion.Flow.INPUT;
        boolean moving=flow!=MistMotion.Flow.SPEED&&flow!=MistMotion.Flow.IDLE&&PressFeedback.themed(display);
        int ink=incoming?0xff94e8c4:flow==MistMotion.Flow.SPEED?0xffece2d8:0xfff0ceaa;
        int count=flow==MistMotion.Flow.SPEED?41:34;
        int bars=MistMotion.bars(watts,speed,count);
        float phase=MistMotion.phase(now,flow);
        int save=c.save();c.translate(0,y);
        if(flow!=MistMotion.Flow.SPEED){
            bg.setColor(ink);bg.setStyle(Paint.Style.STROKE);bg.setStrokeWidth(2.6f);
            c.drawRoundRect(35,-9,62,9,4,4,bg);c.drawLine(66,-4,66,4,bg);
            for(int x=42;x<=56;x+=7)c.drawLine(x,-4,x,4,bg);
            c.drawCircle(553,0,12,bg);c.drawLine(553,0,562,-9,bg);
            bg.setStyle(Paint.Style.FILL);
        }
        c.save();c.translate(flow==MistMotion.Flow.SPEED?35:82,0);
        for(int i=0;i<count;i++){
            int level=(incoming?count-i-1:i)<bars?183:48;
            if(moving){
                float d=Math.abs(i/17f%1-phase);
                float glow=Math.max(0,1-6*Math.min(d,1-d));
                level+=Math.round((255-level)*glow);
            }
            bg.setColor(Palette.alpha(ink,level));c.drawPath(tick,bg);c.translate(13,0);
        }
        c.restore();write(c,flow.label,620,7,20,114,ink,-1,true);
        c.restoreToCount(save);return moving;
    }
    private void drawTrend(Canvas c,float opacity){
        int alpha=Math.round(255*opacity);
        int labelInk=Palette.alpha(0xfff1daca,alpha),valueInk=Palette.alpha(WHITE,alpha);
        RideWindow history=host.gauges.history();
        long now=SystemClock.elapsedRealtime();
        write(c,"速度趋势",224,435,20,110,labelInk,-1,false);
        write(c,"60 s",224,472,22,104,valueInk,0,false);
        write(c,"最高车速",742,435,20,122,labelInk,-1,false);
        write(c,(history.peak()<0?"—":String.valueOf(history.peak()))+" km/h",742,472,23,124,valueInk,1,false);
        for(int y=420;y<477;y+=27)box(c,344,y,710,y+1,0,Palette.alpha(WHITE,Math.round(54*opacity)));
        int count=0;boolean last=false;trend.rewind();
        for(int i=0;i<60;i++){
            int v=history.speed(now,59-i);
            if(v<0){last=false;continue;}
            float x=344+i*366/59f,y=474-54f*v/Math.max(20,history.peak());
            if(last)trend.lineTo(x,y);else trend.moveTo(x,y);
            bg.setColor(Palette.alpha(0xffe9c8ac,alpha));c.drawCircle(x,y,2,bg);
            count++;last=true;
        }
        if(count==0)write(c,"等待 GPS",527,454,19,220,Palette.alpha(0xffe4d7cc,alpha),-1,true);
        else{
            bg.setStyle(Paint.Style.STROKE);bg.setStrokeWidth(3);c.drawPath(trend,bg);bg.setStyle(Paint.Style.FILL);
        }
    }
    private void restoreIcon(Canvas c){
        box(c,1285,27,1356,85,29,PAPER);
        bg.setColor(DARK);bg.setStrokeWidth(2.5f);
        for(int i=0;i<4;i++){
            c.drawLine(1307,50,1315,50,bg);c.drawLine(1315,42,1315,50,bg);c.rotate(90,1320,56);
        }
    }
    private void status(Canvas c){
        Date now=new Date();
        write(c,clock.format(now),198,67,42,126,DARK,1,false);
        write(c,date.format(now),328,62,22,70,0xff605953,-1,false);
        // Cover the fixed location and battery symbols baked into the home artwork.
        if(host.screen==0)box(c,675,32,884,78,0,PAPER);
        String fix=host.status.getText().toString();
        pen.setTypeface(ThemeType.face(Palette.MIST,0));pen.setTextSize(22);
        float width=pen.measureText(fix);
        int split=fix.indexOf(" · ");
        if(width>169&&split>0){
            icon(c,10,589,41,27,DARK);
            write(c,fix.substring(0,split),622,48,21,170,DARK,0,false);
            write(c,fix.substring(split+3),622,76,20,170,0xff605953,0,false);
        }else{
            int x=Math.round(792-Math.min(width,169));
            icon(c,10,x-36,41,27,DARK);
            write(c,fix,x,63,22,169,DARK,0,false);
        }
        box(c,810,43,812,67,1,0xffcbbfb3);
    }
    void gear(DriveMode mode){
        gearButton.bind(mode);
        if(host.screen!=0)gearButton.setVisibility(GONE);
        display.invalidate();
    }
    void refreshMetric(){display.postInvalidateDelayed(32);}
    private void syncBand(float level){
        flowBand.setTranslationY(20*level*getHeight()/720f);
        flowBand.invalidate();
    }
    void parallax(float depth){
        float zoom=1+.032f*depth;
        picture.setScaleX(zoom);picture.setScaleY(zoom);
        picture.setTranslationX(picture.getWidth()*.014f*depth);
    }
    void mediaChanged(){
        if(isAttachedToWindow()&&host.screen==0)display.invalidate();
    }
    // A separate design grid for the instrument. Never measure or lay out phone views here.
    private final LinearGradient shadow=new LinearGradient(0,540,0,719,0x00211e1b,DARK,Shader.TileMode.CLAMP);
    private Bitmap lastPortrait;
    private int lastPose;
    private boolean lit;
    boolean castHome(Canvas c){
        if(closed||frame==null||lastPortrait==null||!isShown()||host.screen!=0)return false;
        c.drawColor(PAPER);
        int save=c.save();
        int extra=CastSize.mistExtra(c.getHeight());
        float scale=CastSize.WIDTH/1584f;
        c.scale(scale,scale);
        box(c,929,0,1584,929,0,DARK);
        c.save();c.translate(929,0);
        c.drawBitmap(lastPortrait,null,photo,imagePaint);
        if(rest!=null&&motion.restOpacity()>0){
            imagePaint.setAlpha(Math.round(255*motion.restOpacity()));
            c.drawBitmap(rest,null,photo,imagePaint);imagePaint.setAlpha(255);
        }
        if(lit)light.render(c,lastPose);
        if(entrance>=0)drawArrival(c,SystemClock.elapsedRealtime());
        bg.setShader(shadow);c.drawRect(0,540,655,721,bg);bg.setShader(null);
        c.restore();
        // Preserve the curved mask, original top controls and player artwork at native proportions.
        artwork(c,918,0,1584,362,0);
        artwork(c,918,362,1584,720,extra);
        status(c);
        castHeader(c,host.weather.mist);castHeader(c,battery);
        drawRail(c,extra,true);
        if(c.getHeight()<CastSize.HEIGHT){
            // The compact instrument uses the original 720-unit gauge and
            // redistributes the additional room without scaling the digits.
            c.save();c.translate(0,extra/2);
            float level=host.motion.level();
            dashboardCard(c,level);drawReadings(c);
            c.save();c.translate(193,0);drawFlow(c,368+20*level);c.restore();
            gearButton.paintAt(c,DriveMode.MIST_X,DriveMode.MIST_Y,DriveMode.MIST_W,DriveMode.MIST_H);
            c.restore();
            // Only the instruments move. The header and its focus ring stay fixed.
            if(level>.9f)restoreIcon(c);
        }else{
            castGauge(c);
            int shift=182+Math.round(113*host.motion.level());
            artwork(c,181,419,906,599,shift);
            c.save();c.translate(0,shift);drawMetrics(c,0);c.restore();
            if(host.motion.level()<1)artwork(c,181,600,906,720,extra+shift-182);
            else restoreIcon(c);
        }
        c.save();c.translate(0,extra);drawPlayer(c);c.restore();
        c.restoreToCount(save);
        if(host.skins.colors.dim)c.drawColor(0x50000000);
        host.vehicle.assistant.drawCast(c);
        return true;
    }
    private void artwork(Canvas c,int l,int t,int r,int b,float offset){
        c.save();c.translate(0,offset);c.clipRect(l,t,r,b);
        c.drawBitmap(frame,null,design,imagePaint);c.restore();
    }
    private void castHeader(Canvas c,View v){
        if(v.getWidth()==0||v.getHeight()==0||!v.isShown())return;
        Rect rect=(Rect)v.getTag();
        float u=Math.min(rect.width()/(float)v.getWidth(),rect.height()/(float)v.getHeight());
        c.save();c.translate(rect.exactCenterX()-v.getWidth()*u/2,rect.exactCenterY()-v.getHeight()*u/2);
        c.scale(u,u);v.draw(c);c.restore();
    }
    private void castGauge(Canvas c){
        float level=host.motion.level();
        drawLandscape(c,582+112*level);identity(c);
        gearButton.paintAt(c,DriveMode.MIST_X,DriveMode.MIST_Y,DriveMode.MIST_W,DriveMode.MIST_H);
        box(c,583,151,585,475,1,0xff82756b);
        write(c,"本次里程",619,206,25,210,0xfff1daca,-1,false);
        write(c,"行程用时",619,370,25,210,0xfff1daca,-1,false);
        write(c,"km/h",389,466,30,122,WHITE,0,true);
        castNumber(c,speed<0?"—":Integer.toString(speed),389,394,
            242+Math.round(30*level),348,2,true);
        updateTripText();
        castNumber(c,distanceText,619,280,48,249,0,false);
        castNumber(c,elapsedText,619,443,46,249,0,false);
        c.save();c.translate(193,0);drawFlow(c,529);c.restore();
        if(level>0){c.save();c.clipRect(193,580,892,580+114*level);c.translate(0,179);drawTrend(c,1);c.restore();}
        trim(c,582+112*level);
    }
    private void castNumber(Canvas c,String value,int x,int y,int size,int limit,int role,boolean center){
        pen.setTypeface(ThemeType.face(Palette.MIST,role));pen.setTextSize(size);
        pen.setTextScaleX(1);pen.setLetterSpacing(0);
        float fitted=Math.min(size,size*limit/Math.max(1,pen.measureText(value)));
        write(c,value,x,y,fitted,limit+1,WHITE,role,center);
    }
    void castFocus(int focus,Rect r,int height){
        int extra=CastSize.mistExtra(height);
        if(focus==0)r.set(1276,16,1362,98);
        else if(focus==3){
            int top=425+(height<CastSize.HEIGHT?extra/2+(wide?103:0):(wide?295:182));
            r.set(193,top,892,top+168);
        }else{
            int index=CastMenu.tabIndex(focus);
            int y=TAB_Y+index*TAB_STEP+(2*index+1)*extra/10;
            r.set(TAB_X-8,y-8,TAB_X+TAB_W+8,y+99);
        }
        float u=CastSize.WIDTH/1584f;
        r.set(Math.round(r.left*u),Math.round(r.top*u),Math.round(r.right*u),Math.round(r.bottom*u));
    }
    Bitmap musicCover(boolean hardware){
        Bitmap cover=host.sound.mistCover();
        if(cover==null||cover.isRecycled()||(!hardware&&cover.getConfig()==Bitmap.Config.HARDWARE))return sleeve;
        return cover;
    }
    private void drawCover(Canvas c,float fraction){
        Bitmap cover=musicCover(c.isHardwareAccelerated());
        if(cover==null)return;
        int w=cover.getWidth(),h=cover.getHeight(),size=Math.min(w,h);
        int x=(w-size)/2,y=(h-size)/2;
        coverCrop.set(x,y,x+size,y+size);
        int saved=c.save();
        c.clipPath(coverClip);
        c.drawColor(PAPER);
        imagePaint.setAlpha(Math.round(255*fraction));c.drawBitmap(cover,coverCrop,coverBox,imagePaint);imagePaint.setAlpha(255);
        c.restoreToCount(saved);
    }
    private void trim(Canvas c,float bottom){
        c.save();c.translate(193,105);host.motion.trim(c,699,bottom-105);c.restore();
    }
    // Keep the outline and advance fixed throughout a resize. Scaling a single
    // outline avoids re-hinting and fitting a different type size every frame.
    private void drawSpeed(Canvas c,float f){
        if(outlinedSpeed!=speed){
            String text=speed<0?"—":Integer.toString(speed);
            digits.rewind();
            speedInk.getTextPath(text,0,text.length(),0,0,digits);
            advance=Math.max(1,speedInk.measureText(text));
            outlinedSpeed=speed;
        }
        float scale=(speed<0?142+20*f:201+22*f)/245f;
        c.save();c.translate(DriveMode.mistCenter(f),322+20*f);
        c.scale(Math.min(scale,DriveMode.mistSpeedWidth(f)/advance),scale);
        c.translate(-advance*.5f,0);c.drawPath(digits,speedInk);c.restore();
    }
    private void updateTripText(){
        if(lastMeters!=host.meters){
            lastMeters=host.meters;
            distanceText=String.format(Locale.ROOT,"%.2f km",lastMeters/1000);
        }
        long sec=Math.max(0,host.gauges.history().elapsed(SystemClock.elapsedRealtime()));
        if(lastSecond!=sec){
            lastSecond=sec;
            elapsedText=String.format(Locale.ROOT,"%02d:%02d:%02d",sec/3600,sec/60%60,sec%60);
        }
    }
    private void drawReadings(Canvas c){
        float f=host.motion.level();
        drawSpeed(c,f);updateTripText();
        write(c,distanceText,607+25*f,225-7*f,44,250-21*f,WHITE,0,false);
        write(c,elapsedText,606+26*f,339-8*f,41,250-21*f,WHITE,0,false);
        trim(c,406+94*f);
        drawMetrics(c,103*f);
    }
    private void drawMetrics(Canvas c,float offset){
        for(int i=0;i<5;i++){
            int x=263+139*i;
            write(c,strip.mistLabel(i),x,509+offset,22,130,0xff605953,-1,true);
            float pulse=strip.pulse(i);
            write(c,strip.mistValue(i),x,558+offset+3*pulse,29,124,Palette.mix(DARK,0xff996238,pulse),1,true);
            strip.trace(c,i,x-48,574+offset,96,3,0xff88634f);
        }
    }
    private void drawPlayer(Canvas c){
        float card=host.motion.cardPhase();
        int saved=c.getSaveCount();
        if(card<1){
            c.save();
            c.translate(0,9*(1-card));
            c.clipPath(musicClip);
            c.saveLayerAlpha(musicBox,Math.round(255*card));
            if(frame!=null)c.drawBitmap(frame,null,design,imagePaint);
        }
        float fraction=host.sound.trackPhase();
        if(fraction<1)display.postInvalidateDelayed(24);
        drawCover(c,fraction);
        c.save();c.translate(0,7*(1-fraction));
        write(c,host.sound.mistTitle(),1135,558,28,146,Palette.mix(0xff93847a,DARK,fraction),-1,false);
        write(c,host.sound.mistArtist(),1136,595,20,146,0xff5c4c41,-1,false);c.restore();
        pen.setColor(DARK);
        c.drawRoundRect(1137,614,1137+350*host.sound.mistProgress(),618,2,2,pen);
        host.sound.mistIcon(c,DARK);
        if(card<1)c.restoreToCount(saved);
        if(host.guidePanel.getDisplayedChild()==1){
            pen.setColor(0xeb211e1b);c.drawRoundRect(997,393,1535,488,20,20,pen);
            write(c,host.guideHead.getText().toString(),1017,433,28,494,WHITE,-1,false);
            write(c,host.guideBody.getText().toString(),1017,469,22,494,PAPER,-1,false);
        }

    }
}
