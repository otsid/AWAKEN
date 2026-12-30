package local.roaddeck;

import android.graphics.*;
import android.text.TextPaint;
import android.text.TextUtils;
import java.util.Locale;

/** Normalized height, with the straight portions of the rim absorbing width changes. */
final class DuskDial {
    private static final int WHITE=0xfffff8f0,ICE=0xff88eafb;
    private final DuskMotion motion=new DuskMotion();
    private final TextPaint pen=new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private static RadialGradient halo(int color){
        return new RadialGradient(0,0,1,color,Palette.alpha(color,0),Shader.TileMode.CLAMP);
    }
    private final RadialGradient haze=halo(0xff733641),sun=halo(0xffe77a43),edge=halo(0xffffdbac);
    private final Paint flare=new Paint(Paint.ANTI_ALIAS_FLAG);
    private Canvas c;
    private int gold,muted,previous=-2;
    private long meters=-1;
    private String digits="",trip="";
    private float cooling;
    private long lastFrame;
    private int previousPanel;
    void reset(){motion.reset();lastFrame=0;previousPanel=0;cooling=0;}
    void next(long now,boolean animate){
        previousPanel=motion.page;
        motion.next(now,animate);
    }
    private void ink(int color){pen.setColor(color);pen.setStyle(Paint.Style.FILL);pen.setTextSkewX(0);}
    private void label(String text,float x,float y,float size,float room,int color,int role){
        ink(color);pen.setTextAlign(Paint.Align.CENTER);
        pen.setTypeface(ThemeType.face(Palette.DUSK,role));pen.setTextSize(size);
        pen.setLetterSpacing(role==2?-.04f:.035f);
        if(role==2)pen.setTextSkewX(-.13f);
        float w=pen.measureText(text);
        if(w>room)pen.setTextSize(size*room/w);
        c.drawText(text,x,y-(pen.ascent()+pen.descent())*.5f,pen);
    }
    private void glow(float x,float y,float w,float h,RadialGradient shader,int alpha){
        c.save();c.translate(x,y);c.scale(w,h);
        flare.setShader(shader);flare.setAlpha(alpha);
        c.drawCircle(0,0,1,flare);c.restore();
    }
    private void landscape(float w){
        c.drawColor(0xff0a0911);
        glow(w*.5f,135,w*.63f,124,haze,166);
        glow(w*.5f,139,w*.49f,54,sun,196);
        glow(w*.5f,139,w*.31f,20,edge,171);
        for(int side=0;side<2;side++){
            c.save();if(side==1){c.translate(w,0);c.scale(-1,1);}
            for(int i=0;i<3;i++){
                path.rewind();path.moveTo(0,139);
                for(int j=0;j<=44;j++){
                    float x=j/44f;
                    float height=(1-x)*(36-10*i+6*(float)Math.sin(j*.39+i*7+side*8)+3*(float)Math.sin(j*.89));
                    path.lineTo(w*.49f*x,139-height);
                }
                path.close();ink(0x69080610);c.drawPath(path,pen);
            }
            c.restore();
        }
        glow(w*.5f,139,w*.34f,1.4f,edge,221);
    }
    // Each vane is drawn with a narrow bright ridge. No per-vane bitmap or shader allocations.
    private void rim(float w,float enter,float f,float cold,int color){
        float r=81,straight=Math.max(0,w*.5f-r-14)*enter;
        float len=straight*2+(float)Math.PI*r;
        int count=Math.max(56,Math.min(176,(int)(len/3.7f)));
        float step=len/count,front=.23f+.69f*f;
        for(int side=-1;side<=1;side+=2){
            for(int i=0;i<count;i++){
                float u=(i+.5f)/count;
                float strength=DuskMotion.ease((u-.085f*enter)/.055f);
                if(strength<=0)continue;
                float d=len*u,theta=Math.max(0,Math.min((float)Math.PI,(d-straight)/r));
                float nx=side*(float)Math.sin(theta),ny=(float)Math.cos(theta);
                float x=w*.5f+side*Math.min(straight,Math.min(d,len-d))+nx*r,y=97+ny*r;
                float hot=Math.max(0,1-Math.abs(u-front)*8);
                float flash=Math.max(0,1-Math.abs(u-(1-enter))*6);
                float blue=cold*Math.max(0,1-Math.abs(u-.53f)*3.4f);
                float shine=Math.min(1,.39f+.15f*(float)Math.cos(u*28-9*f)+.7f*hot+.6f*flash+.55f*blue);
                int tone=Palette.mix(Palette.mix(color,WHITE,hot*.85f),ICE,blue);
                float tx=side*ny,ty=-side*nx;
                float bend=3.4f*(float)Math.sin(3*u+f*4+side);
                float size=step*.31f,in=12+5*hot;
                path.rewind();
                path.moveTo(x+nx*10+tx*bend,y+ny*10+ty*bend);
                path.quadTo(x+tx*size*1.6f,y+ty*size*1.6f,x-nx*in-tx*bend,y-ny*in-ty*bend);
                path.quadTo(x-tx*size*1.6f,y-ty*size*1.6f,x+nx*10+tx*bend,y+ny*10+ty*bend);
                ink(Palette.alpha(tone,(int)(strength*shine*245)));c.drawPath(path,pen);
                pen.setStrokeWidth(Math.max(.55f,step*.21f));
                ink(Palette.alpha(WHITE,(int)(strength*shine*158)));
                c.drawLine(x+nx*4,y+ny*4,x-nx*3,y-ny*3,pen);
            }
        }
    }
    private void meter(float x,String title,String value,String unit,int tone,float room){
        label(title,x,67,11,room,muted,0);
        label(value,x,95,27,room,tone,1);
        label(unit,x,120,11,room,muted,0);
    }
    private void graph(float x,float w,long now,BatteryReadout data,boolean demo){
        label("实时功率  /  10 s",x,39,14,w,gold,1);
        boolean signed=demo||DuskMotion.signed(data.live,now);
        if(!signed){
            label(data.live==null?"等待保护板数据":"功率方向未知",x,99,15,w,muted,0);return;
        }
        label(demo?"2.4 kW":data.last+" "+data.lastUnit,x,75,24,w,WHITE,1);
        float max=1000;
        for(int i=0;i<DuskMotion.SLOTS;i++){
            float v=motion.value(now,i);if(Float.isFinite(v))max=Math.max(max,Math.abs(v));
        }
        ink(0x44ffffff);pen.setStrokeWidth(.7f);c.drawLine(x-w*.5f,134,x+w*.5f,134,pen);
        float prevX=0,prevY=0;int prev=-1;
        for(int i=0;i<DuskMotion.SLOTS;i++){
            float v=demo?(float)(.62*Math.sin(i*.21)+.24):motion.value(now,40-i)/max;
            if(!Float.isFinite(v))continue;
            float px=x-w*.5f+i*w/40,py=134-35*v;
            ink(v<0?ICE:gold);pen.setStrokeWidth(1.6f);
            if(prev>=0&&i-prev<=6)c.drawLine(prevX,prevY,px,py,pen);
            c.drawCircle(px,py,1.25f,pen);prevX=px;prevY=py;prev=i;
        }
    }
    private void media(Main a,float x,float w,boolean demo){
        label("音乐",x,45,14,w,gold,1);
        String title=demo?"落日公路":a.sound.mistTitle();
        String artist=demo?"DUSK DRIVE":a.sound.mistArtist();
        pen.setTextSize(19);pen.setTypeface(ThemeType.metric(Palette.DUSK,1));
        label(TextUtils.ellipsize(title,pen,w,TextUtils.TruncateAt.END).toString(),x,94,19,w,WHITE,1);
        pen.setTextSize(13);
        label(TextUtils.ellipsize(artist,pen,w,TextUtils.TruncateAt.END).toString(),x,120,13,w,muted,0);
        float f=demo?.42f:Math.max(0,Math.min(1,a.sound.mistProgress()));
        ink(0x44ffffff);pen.setStrokeWidth(1.6f);c.drawLine(x-w*.46f,157,x+w*.46f,157,pen);
        ink(gold);c.drawLine(x-w*.46f,157,x-w*.46f+w*.92f*f,157,pen);
    }
    boolean live(Main a,Canvas canvas,float w,float h,int speed,float fraction,long now,boolean animate,Palette theme){
        BatteryReadout data=a.vehicle.instrumentBattery();
        motion.record(data.live,now);
        float enter=motion.enter(now,animate,speed);
        float target=DuskMotion.recovery(speed,data.live,now)?1:0;
        float delta=lastFrame==0||!animate?1:Math.min(1,(now-lastFrame)/300f);
        lastFrame=now;
        cooling+=Math.max(-delta,Math.min(delta,target-cooling));
        boolean guide=a.hasGuidance();
        float split=guide?1:motion.split(now,animate);
        a.gauges.duskSplit(split);
        float reveal=motion.reveal(now,animate);
        int pane=guide?0:motion.page==0?previousPanel:motion.page;
        float transition=previousPanel==1&&pane==2?reveal:1;
        draw(a,canvas,w,h,speed,fraction,theme,now,data,enter,split,pane,cooling,false,guide,transition);
        return animate&&(enter<1||cooling!=target||reveal<1);
    }
    void draw(Main a,Canvas canvas,float w,float h,int speed,float f,Palette p,long now,BatteryReadout data,
              float enter,float split,int pane,float cold,boolean demo,boolean guide,float transition){
        if(w<1||h<1)return;
        c=canvas;gold=p.accent;muted=p.muted;
        float scale=Math.min(w/354f,h/200f),width=w/scale;
        c.save();c.clipRect(0,0,w,h);c.translate(0,(h-200*scale)*.5f);c.scale(scale,scale);
        landscape(width);
        float span=width*(1-.416f*split),x=span*.5f;
        if(speed!=previous){previous=speed;digits=speed<0?"—":String.valueOf(speed);}
        long m=demo?1238:Math.round(a.meters/10.);
        if(m!=meters){meters=m;trip=String.format(Locale.ROOT,"TRIP   %.2f km",m/100.);}
        if(split<1){
            int alpha=(int)(255*(1-split));
            if(alpha<255)c.saveLayerAlpha(0,0,width,200,alpha);
            rim(width,enter,f,cold,gold);
            if(enter>.58f){
                float room=width*.193f;
                float side=width*.204f;
                float left=demo?side:Math.max(side,a.dialInset(a.gauges)/scale+room*.5f);
                if(data.cloud||demo)meter(left,"预计续航",demo?"68":data.middle,demo?"km":data.middleUnit,WHITE,room);
                else meter(left,"电压",data.middle,data.middleUnit,WHITE,room);
                String name=demo?"实时功率":data==BatteryReadout.EMPTY?"功率":data.lastLabel;
                String value=demo?(cold>.5f?"-1.0":"3.6"):data.last;
                meter(width-side,name,value,demo?"kW":data.lastUnit,Palette.mix(WHITE,ICE,cold),room);
                for(int i=0;i<3;i++){
                    ink(i==0?gold:0x62ffffff);c.drawCircle(width-side+7*(i-1),134,1.6f,pen);
                }
            }
            if(alpha<255)c.restore();
        }
        if(split>0&&!guide){
            c.saveLayerAlpha(0,0,width,200,(int)(255*split));
            float side=width*.79f,room=width*.326f;
            ink(0x66ffffff);pen.setStrokeWidth(.65f);c.drawLine(width*.582f,28,width*.582f,170,pen);
            if(transition<1){
                c.saveLayerAlpha(0,0,width,200,(int)(255*Math.max(0,1-2*transition)));
                graph(side-room*.18f*transition,room,now,data,demo);c.restore();
                c.saveLayerAlpha(0,0,width,200,(int)(255*Math.max(0,2*transition-1)));
                media(a,side+room*.18f*(1-transition),room,demo);c.restore();
            }else if(pane==1)graph(side,room,now,data,demo);
            else media(a,side,room,demo);
            for(int i=0;i<3;i++){ink(i==pane?gold:0x62ffffff);c.drawCircle(side+7*(i-1),184,1.7f,pen);}
            c.restore();
        }
        // The actual speed remains legible throughout the entrance and panel transitions.
        int tint=Palette.mix(gold,ICE,cold);
        label(cold>.5f?"能量回收":speed<0?"等待 GPS":"D U S K",x,44,10.5f,span*.34f,tint,1);
        boolean badge=!demo&&a.lastGear!=null;
        label(digits,x,88,badge?72:78,span*(.34f+split*.35f),WHITE,2);
        label("km/h",badge?x-32:x,badge?133:128,13,badge?38:span*.27f,WHITE,0);
        label(trip,x,161,13,span*.31f,WHITE,1);
        ink(tint);pen.setStrokeWidth(.85f);c.drawLine(x-24,176,x+24,176,pen);
        if(p.dim)c.drawColor(0x38000000);
        c.restore();c=null;
    }
}
