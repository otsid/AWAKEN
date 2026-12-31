package local.roaddeck;

import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import java.util.Locale;

/** Wide mode draws a square dial in physical pixels and fits the two wings independently. */
final class WideDial extends View {
    private final Main a;
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path(),area=new Path();
    private final RectF rect=new RectF();
    private final RideWindow history;
    private final ThemeCluster cluster;
    private final DoomDial.Playback doom=new DoomDial.Playback(this);
    private int drawnDoom=-1;
    private boolean doomScheduled;
    private final Runnable doomTick=this::tickDoom;
    private final EvaDial eva;
    private final DuskDial dusk=new DuskDial();
    void nextPanel(){
        dusk.next(SystemClock.elapsedRealtime(),PressFeedback.themed(this));
        invalidate();
    }
    private final PrismDial prism=new PrismDial();
    private boolean standard;
    void setStandard(boolean value){
        standard=value;
        if(a.skins.colors.id!=Palette.DUSK)dusk.reset();
        boolean enabled=a.skins.colors.id==Palette.DOOM;
        if(enabled!=isLongClickable()){
            setOnLongClickListener(enabled?this::replayDoom:null);
            setLongClickable(enabled);
        }
        invalidate();
    }
    private int accent,fg,muted;
    private Palette theme;
    private int speed=-1;
    private long changed;
    private float old,current;
    private float w,h,u;
    private static final int NORMAL=0,EMPH=1,DISPLAY=2;
    WideDial(Main host,RideWindow model){
        super(host);a=host;history=model;cluster=new ThemeCluster(host,model,this);eva=new EvaDial(host);
        setDefaultFocusHighlightEnabled(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    private float progress(long now){
        float s=Math.max(0,Math.min(1,(now-changed)/310f));
        return old+(current-old)*(1-(1-s)*(1-s));
    }
    void reading(int next){
        if(next!=speed){
            long now=SystemClock.elapsedRealtime();
            current=RideWindow.fraction(speed);
            old=speed<0||next<0?RideWindow.fraction(next):progress(now);
            current=RideWindow.fraction(next);changed=now;speed=next;
        }
        invalidate();
    }
    private int alpha(int color,int opacity){return Palette.alpha(color,Math.max(0,Math.min(255,opacity)));}
    private void fill(int color){
        pen.setShader(null);pen.setStyle(Paint.Style.FILL);pen.setColor(color);
    }
    private void stroke(int color,float width){
        fill(color);pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(width);pen.setStrokeCap(Paint.Cap.ROUND);
    }
    private void line(Canvas c,float x,float y,float x1,float y1,int color,float width){
        stroke(color,width);c.drawLine(x,y,x1,y1,pen);
    }
    private void circle(Canvas c,float x,float y,float r,int color){
        fill(color);c.drawCircle(x,y,r,pen);
    }
    private void arc(Canvas c,float x,float y,float r,float start,float sweep,float size,int color){
        stroke(color,size);rect.set(x-r,y-r,x+r,y+r);c.drawArc(rect,start,sweep,false,pen);
    }
    private void text(Canvas c,String s,float x,float y,float size,float maxWidth,int color,int role,Paint.Align align){
        fill(color);pen.setTypeface(ThemeType.metric(theme.id,role));pen.setTextAlign(align);
        pen.setTextSize(size);pen.setLetterSpacing(role==DISPLAY?-.028f:.025f);
        float len=pen.measureText(s);
        if(len>maxWidth)pen.setTextSize(size*maxWidth/len);
        c.drawText(s,x,y-(pen.ascent()+pen.descent())*.5f,pen);
    }
    private void mid(Canvas c,String s,float x,float y,float size,float maxWidth,int color,int role){
        text(c,s,x,y,size,maxWidth,color,role,Paint.Align.CENTER);
    }
    private void tag(Canvas c,String s,float x,float y,float size,float maxWidth,int color){
        text(c,s,x,y,size,maxWidth,color,EMPH,Paint.Align.LEFT);
    }
    private void plate(Canvas c,float l,float t,float r,float b,float radius,int start,int end){
        rect.set(l,t,r,b);fill(Color.WHITE);
        pen.setShader(new LinearGradient(l,t,r,b,start,end,Shader.TileMode.CLAMP));
        c.drawRoundRect(rect,radius,radius,pen);
        stroke(alpha(accent,49),.6f*u);c.drawRoundRect(rect,radius,radius,pen);
    }
    private void wings(Canvas c,float cx,float cy,float radius,float f){
        boolean sport=theme.id==Palette.SPORT,rush=theme.id==Palette.RUSH;
        for(int side=0;side<2;side++){
            c.save();
            if(side==1){c.translate(w,0);c.scale(-1,1);}
            float edge=cx-radius;
            for(int j=0;j<3;j++){
                float shift=j*4*u;
                path.reset();path.moveTo(6*u,h*.12f+shift);
                path.lineTo(edge-19*u,h*.12f+shift);path.lineTo(edge+7*u,h*.28f+shift);
                stroke(alpha(accent,j==0?130:38-j*9),j==0?1.1f*u:.6f*u);c.drawPath(path,pen);
            }
            for(int j=0;j<6;j++){
                float x=edge-(16+j*7)*u;
                float len=(sport||rush?8:4)*u;
                line(c,x,h*.88f,x+len,h*.88f-10*u,alpha(accent,f*6>j?206:76-8*j),2.6f*u);
            }
            c.restore();
        }
    }
    private void dial(Canvas c,float x,float y,float r,float f){
        boolean sport=theme.id==Palette.SPORT,rush=theme.id==Palette.RUSH;
        boolean ice=theme.id==Palette.ICE,halo=theme.id==Palette.HALO;
        float start=134,sweep=272;
        fill(Color.WHITE);
        pen.setShader(new RadialGradient(x,y,r*1.3f,new int[]{alpha(theme.base,245),alpha(theme.base,239),alpha(accent,33),alpha(accent,0)},new float[]{0,.61f,.76f,1f},Shader.TileMode.CLAMP));
        c.drawCircle(x,y,r*1.30f,pen);
        arc(c,x,y,r*.74f,start,sweep,.7f*u,alpha(accent,74));
        arc(c,x,y,r*.99f,start,sweep,6*u,0x26ffffff);
        if(halo||ice)arc(c,x,y,r*1.045f,start,sweep,.8f*u,alpha(accent,130));
        if(f>0){
            arc(c,x,y,r*.99f,start,sweep*f,12*u,alpha(accent,40));
            arc(c,x,y,r*.99f,start,sweep*f,5.6f*u,accent);
        }
        for(int n=0;n<=80;n++){
            float angle=start+sweep*n/80f;
            double rad=Math.toRadians(angle);float dx=(float)Math.cos(rad),dy=(float)Math.sin(rad);
            boolean major=n%10==0;
            float end=r*.926f,begin=end-(major?7:n%5==0?4:2)*u;
            int color=n>65&&sport?0xffff6945:n/80f<=f?accent:alpha(fg,major?220:105);
            line(c,x+dx*begin,y+dy*begin,x+dx*end,y+dy*end,color,major?1.7f*u:.8f*u);
            if(major)mid(c,String.valueOf(n*2),x+dx*r*.795f,y+dy*r*.795f,8.3f*u,23*u,color,EMPH);
            if((rush||sport)&&n%2==0){
                float outer=r*1.055f;
                line(c,x+dx*outer,y+dy*outer,x+dx*(outer+2.6f*u),y+dy*(outer+2.6f*u),
                    alpha(accent,n/80f<=f?255:78),2.2f*u);
            }
        }
        if(speed>=0){
            double angle=Math.toRadians(start+sweep*f);
            float tx=x+(float)Math.cos(angle)*r*.99f,ty=y+(float)Math.sin(angle)*r*.99f;
            circle(c,tx,ty,8*u,alpha(accent,60));circle(c,tx,ty,4.8f*u,accent);circle(c,tx,ty,2*u,fg);
        }
        String display=speed<0?"—":rush?Palette.rushSpeed(speed,a.skins.rushZeros):Integer.toString(speed);
        float font=(rush?55f*a.skins.rushScale/100f:63f)*u;
        if(a.lastGear==null)mid(c,Palette.TAGS[theme.id],x,y-r*.49f,9*u,r*.92f,accent,EMPH);
        mid(c,display,x,y-r*.024f,font,r*1.33f,sport?accent:fg,DISPLAY);
        mid(c,"km/h",x,y+r*.403f,12*u,r*.80f,muted,EMPH);
        float foot=y+r*.742f;
        line(c,x-r*.51f,foot,x-r*.28f,foot,alpha(accent,126),u);
        line(c,x+r*.28f,foot,x+r*.51f,foot,alpha(accent,126),u);
        mid(c,"GPS",x,foot,9*u,r*.48f,speed<0?muted:accent,EMPH);
    }
    private static String duration(long seconds){
        if(seconds<0)return "—";
        if(seconds>=3600)return String.format(Locale.ROOT,"%d:%02d:%02d",seconds/3600,(seconds/60)%60,seconds%60);
        return String.format(Locale.ROOT,"%02d:%02d",seconds/60,seconds%60);
    }
    private void trip(Canvas c,float left,float width,long now){
        float x=left+12*u,inner=width-24*u;
        tag(c,"本次行程",x,h*.257f,12*u,inner,muted);
        String km=String.format(Locale.ROOT,"%.2f",a.meters/1000.0);
        text(c,km,x,h*.408f,28*u,inner-23*u,fg,DISPLAY,Paint.Align.LEFT);
        float span=pen.measureText(km);
        tag(c,"km",x+span+5*u,h*.433f,10*u,20*u,accent);
        line(c,x,h*.532f,x+inner,h*.532f,0x30ffffff,.7f*u);
        tag(c,"行程用时",x,h*.616f,10*u,inner,muted);
        text(c,duration(history.elapsed(now)),x,h*.728f,17*u,inner,fg,EMPH,Paint.Align.LEFT);
    }
    private void trend(Canvas c,float left,float width,long now){
        float x=left+12*u,inner=width-24*u;
        tag(c,"速度趋势",x,h*.257f,12*u,inner*.64f,muted);
        text(c,"60 s",x+inner,h*.257f,10*u,inner*.34f,accent,NORMAL,Paint.Align.RIGHT);
        float top=h*.343f,bottom=h*.572f;
        for(int i=0;i<=2;i++){
            float y=top+(bottom-top)*i/2;
            line(c,x,y,x+inner,y,0x29ffffff,.6f*u);
        }
        int max=20,valid=0;
        for(int i=0;i<60;i++){int km=history.speed(now,i);if(km>=0){max=Math.max(max,km);valid++;}}
        if(valid>0){
            boolean open=false;
            path.reset();area.reset();
            float lastX=x,lastY=bottom;
            for(int i=59;i>=0;i--){
                int km=history.speed(now,i);
                if(km<0){
                    if(open){area.lineTo(lastX,bottom);area.close();open=false;}
                    continue;
                }
                float tx=x+inner*(59-i)/59f,ty=bottom-(bottom-top)*km/max;
                if(!open){path.moveTo(tx,ty);area.moveTo(tx,bottom);open=true;}
                else path.lineTo(tx,ty);
                area.lineTo(tx,ty);lastX=tx;lastY=ty;
            }
            if(open){area.lineTo(lastX,bottom);area.close();}
            fill(Color.WHITE);pen.setShader(new LinearGradient(0,top,0,bottom,alpha(accent,92),alpha(accent,5),Shader.TileMode.CLAMP));
            c.drawPath(area,pen);stroke(accent,1.55f*u);c.drawPath(path,pen);
            circle(c,lastX,lastY,4*u,alpha(accent,68));circle(c,lastX,lastY,2*u,accent);
        }else mid(c,"等待 GPS",x+inner/2,(top+bottom)/2,11*u,inner,muted,NORMAL);
        tag(c,"最高",x,h*.705f,10*u,inner*.32f,muted);
        String peak=history.peak()<0?"—":history.peak()+" km/h";
        text(c,peak,x+inner,h*.702f,14*u,inner*.68f,fg,EMPH,Paint.Align.RIGHT);
    }
    private boolean replayDoom(View view){
        if(!canPlayDoom())return false;
        if(!PressFeedback.themed(view)){a.tell("请先开启主题动效");return true;}
        if(speed>2||a.roadMap.driving()){a.tell("请停车后预览");return true;}
        stopDoom();
        doom.motion.replay();
        invalidate();
        return true;
    }
    private void stopDoom(){
        if(doomScheduled)removeCallbacks(doomTick);
        doomScheduled=false;drawnDoom=-1;
        doom.motion.reset();a.skins.doomClip.detach(this);
    }
    @Override protected void onDetachedFromWindow(){
        stopDoom();
        a.skins.evaClip.detach(this);eva.resetTransition();super.onDetachedFromWindow();
    }
    @Override public void onVisibilityAggregated(boolean visible){
        super.onVisibilityAggregated(visible);
        if(visible)invalidate();else stopDoom();
    }
    private boolean canPlayDoom(){
        return a.skins.colors.id==Palette.DOOM&&a.screen==0&&!a.hasGuidance()&&a.dashboardActive()&&isShown();
    }
    private void scheduleDoom(long now){
        if(doomScheduled)return;
        doomScheduled=true;
        postOnAnimationDelayed(doomTick,doom.motion.delay(now));
    }
    private void tickDoom(){
        doomScheduled=false;
        if(!canPlayDoom()||!PressFeedback.themed(this)){stopDoom();return;}
        long now=SystemClock.elapsedRealtime();
        int index=doom.motion.frame(now,speed,true);
        if(index!=drawnDoom||doom.motion.restAlpha()>0||now-changed<360&&old!=current)invalidate();
        else scheduleDoom(now);
    }
    DoomDial.Playback doomFrame(long now,boolean motion){
        if(!motion||!canPlayDoom()){stopDoom();return null;}
        drawnDoom=doom.motion.frame(now,speed,true);
        scheduleDoom(now);
        return doom;
    }
    @Override protected void onDraw(Canvas c){
        if(getWidth()<=0||getHeight()<=0)return;
        theme=a.skins.colors;accent=theme.id==Palette.RUSH&&Palette.red(speed,a.skins.rushShift)?0xffff5532:theme.accent;
        fg=Main.WHITE;muted=theme.muted;
        w=getWidth();h=getHeight();u=Math.min(w/510f,h/190f);
        float cx=w*.5f,cy=h*.531f,r=88*u;
        long now=SystemClock.elapsedRealtime();
        boolean motion=PressFeedback.themed(this);
        float f=motion?progress(now):current;
        fill(alpha(theme.base,85));c.drawRect(0,0,w,h,pen);
        float gap=12*u,edge=8*u,wing=cx-r-gap-edge;
        if(theme.id==Palette.DUSK){
            boolean active=motion&&!theme.dim&&a.dashboardActive()&&isShown();
            if(dusk.live(a,c,w,h,speed,f,now,active,theme)||active&&now-changed<315&&old!=current)
                postInvalidateOnAnimation();
            return;
        }
        if(theme.id==Palette.EVA){
            eva.draw(this,c,getWidth(),getHeight(),speed,f,now,motion,standard,a.hasGuidance(),theme,history,-1);
            if(motion&&(eva.animating()||now-changed<315&&old!=current))postInvalidateDelayed(32);
            else if(motion&&!theme.dim&&speed<=0&&!a.hasGuidance())postInvalidateDelayed(85);
            return;
        }
        if(theme.id==Palette.PRISM){
            prism.draw(c,getWidth(),getHeight(),speed,f,now,motion,standard,a.hasGuidance(),theme,history,a.meters);
            if(motion){
                if(now-changed<315&&old!=current)postInvalidateDelayed(30);
                else if(!theme.dim&&speed<=0)postInvalidateDelayed(100);
            }
            return;
        }
        if(ThemeCluster.supports(theme.id)){
            if(standard)cluster.standard(c,getWidth(),getHeight(),speed,f,now,motion);
            else cluster.draw(c,getWidth(),getHeight(),speed,f,now,motion);
            if(motion){
                if(theme.id==Palette.DOOM&&doom.motion.active())return;
                if(now-changed<315&&old!=current)postInvalidateDelayed(30);
                else if(!theme.dim&&theme.id==Palette.RUSH&&a.skins.rushTrails)postInvalidateDelayed(speed>0?86:58);
                else if(!theme.dim&&theme.id==Palette.HALO&&speed<=0)postInvalidateDelayed(100);
            }
            return;
        }
        wings(c,cx,cy,r,f);
        float rad=theme.radius(16)*u;
        plate(c,edge,h*.175f,edge+wing,h*.816f,rad,alpha(theme.panel,243),alpha(theme.base,207));
        trip(c,edge,wing,now);
        if(!a.hasGuidance()){
            plate(c,w-edge-wing,h*.175f,w-edge,h*.816f,rad,alpha(theme.base,226),alpha(theme.panel,245));
            trend(c,w-edge-wing,wing,now);
        }
        dial(c,cx,cy,r,f);
        if(motion&&now-changed<315&&old!=current)postInvalidateDelayed(30);
    }
}
