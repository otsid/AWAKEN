package local.roaddeck;

import android.graphics.*;
import java.util.Locale;

/** Independent compositions in landscape coordinates, not reskins of a round dial.
 * Speed may come from GPS or a calibrated wheel. No simulated dashboard telemetry. */
final class ThemeCluster {
    private final Main a;
    private final RideWindow ride;
    private final WideDial host;
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final RectF box=new RectF();
    private static final int WHITE=0xfffffbf5,SOFT=0xffc9cbd5;
    private Palette p;
    private int accent,raw;
    private float fill,phase,width,clearance;
    private long now;
    private boolean aside;
    private Canvas c;
    private String distance="",duration="",peak="",digits="";
    private int lastPeak=-2,lastRaw=-2;
    private long lastTime=-2,lastMeters=-1;
    private boolean leading;
    ThemeCluster(Main main,RideWindow model,WideDial host){a=main;ride=model;this.host=host;}
    static boolean supports(int style){return style==Palette.SPORT||style==Palette.HALO||style==Palette.RUSH||style==Palette.PRISM||style==Palette.DOOM||style==Palette.DUSK;}
    private static int alpha(int color,int n){return Palette.alpha(color,Math.min(255,Math.max(0,n)));}
    private void solid(int color){
        pen.setShader(null);pen.setColor(color);pen.setStyle(Paint.Style.FILL);
        pen.setStrokeCap(Paint.Cap.BUTT);pen.setTextSkewX(0);pen.setLetterSpacing(0);
    }
    private void line(float x,float y,float x2,float y2,int col,float stroke){
        solid(col);pen.setStrokeWidth(stroke);c.drawLine(x,y,x2,y2,pen);
    }
    private void rect(float l,float t,float r,float b,int col,float radius){
        solid(col);box.set(l,t,r,b);c.drawRoundRect(box,radius,radius,pen);
    }
    private void gradient(float l,float t,float r,float b,int start,int end,boolean vertical){
        if(r<=l||b<=t)return;
        solid(WHITE);pen.setShader(new LinearGradient(l,t,vertical?l:r,vertical?b:t,start,end,Shader.TileMode.CLAMP));
        c.drawRect(l,t,r,b,pen);
    }
    private void glow(float x,float y,float rx,float ry,int col){
        c.save();c.translate(x,y);c.scale(rx,ry);solid(WHITE);
        pen.setShader(new RadialGradient(0,0,1,col,alpha(col,0),Shader.TileMode.CLAMP));
        c.drawCircle(0,0,1,pen);c.restore();
    }
    private float correction=1f;
    private boolean inData;
    private void text(String value,float x,float y,float size,float max,int col,int role,Paint.Align align){
        solid(col);
        boolean hero=role==2&&!inData;
        pen.setTypeface(hero?ThemeType.face(p.id,role):ThemeType.metric(p.id,role));
        pen.setTextSize(size);pen.setTextAlign(align);
        pen.setLetterSpacing(hero?-.025f:0f);
        pen.setTextSize(DialTextFit.fit(size,pen.measureText(value),max,correction));
        c.save();
        c.translate(x,y);
        c.scale(correction,1f);
        c.drawText(value,0,-(pen.ascent()+pen.descent())*.5f,pen);
        c.restore();
    }
    private float textWidth(String value){return pen.measureText(value)*correction;}
    private void left(String s,float x,float y,float size,float max,int col){text(s,x,y,size,max,col,1,Paint.Align.LEFT);}
    private void mid(String s,float x,float y,float size,float max,int col){text(s,x,y,size,max,col,1,Paint.Align.CENTER);}
    private void right(String s,float x,float y,float size,float max,int col){text(s,x,y,size,max,col,1,Paint.Align.RIGHT);}
    private void number(String s,float x,float y,float size,float max,int col,Paint.Align align){text(s,x,y,size,max,col,2,align);}
    private void readValues(){
        long seconds=ride.elapsed(now);
        if(seconds!=lastTime){
            lastTime=seconds;
            duration=seconds<0?"—":seconds>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60):
                String.format(Locale.ROOT,"%02d:%02d",seconds/60,seconds%60);
        }
        long meters=Math.round(a.meters/10.0);
        if(meters!=lastMeters){lastMeters=meters;distance=String.format(Locale.ROOT,"%.2f",meters/100.0);}
        if(ride.peak()!=lastPeak){lastPeak=ride.peak();peak=lastPeak<0?"—":String.valueOf(lastPeak);}
        boolean pad=p.id==Palette.RUSH&&a.skins.rushZeros;
        if(raw!=lastRaw||leading!=pad){lastRaw=raw;leading=pad;digits=Palette.rushSpeed(raw,pad);}
    }
    private void metric(float x,float y,float w,String label,String value,String unit,int fg){
        left(label,x,y,12,w-8,fg);
        number(value,x,y+25,23,w-(unit.isEmpty()?5:unit.length()>2?39:29),WHITE,Paint.Align.LEFT);
        float end=textWidth(value);
        if(!unit.isEmpty())left(unit,x+end+6,y+28,10,unit.length()>2?34:23,fg);
    }
    private void wave(float x,float y,float w,float height,int tint){
        int max=20,valid=0;
        for(int j=0;j<60;j++){int km=ride.speed(now,j);max=Math.max(km,max);if(km>=0)valid++;}
        for(int k=0;k<3;k++)line(x,y+height*k/2,x+w,y+height*k/2,alpha(tint,48),.65f);
        if(valid==0){mid("等待定位",x+w/2,y+height*.5f,11,w,SOFT);return;}
        path.reset();boolean open=false;float tx=x,ty=y;
        for(int j=59;j>=0;j--){
            int km=ride.speed(now,j);if(km<0){open=false;continue;}
            tx=x+w*(59-j)/59f;ty=y+height-height*km/max;
            if(open)path.lineTo(tx,ty);else path.moveTo(tx,ty);open=true;
        }
        solid(tint);pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(1.6f);c.drawPath(path,pen);
        solid(tint);c.drawCircle(tx,ty,2.4f,pen);
    }
    // Use a uniform dp coordinate space for glyphs and shapes. Only cards reflow.
    // The wave crest follows the interpolated GPS pointer. Leave the label band untouched.
    private void dotWave(float l,float r,float top,float base,float edge){
        int columns=Math.max(16,Math.round((r-l)/6f));
        float step=(r-l)/columns,dy=(base-top)/13f;
        for(int j=-5;j<=5;j++){
            if(Math.abs(j)<2)continue;
            float y=(top+base)*.5f+j*dy;
            for(int i=0;i<columns;i++){
                float x=l+(i+.5f)*step;
                float distance=(x-edge)/(r-l)+j*j*.0025f;
                float front=raw<=0?0:Math.max(0,1-Math.abs(distance)*7);
                float trail=raw<=0?0:Math.max(0,1-Math.abs(distance+.19f)*11);
                float wave=front+.3f*trail;
                int opacity=(int)((36+202*wave)*(Math.abs(j)==5?.55f:1));
                solid(alpha(accent,opacity));
                float size=step*(.115f+.27f*wave);
                c.drawOval(x-size*correction,y-size,x+size*correction,y+size,pen);
            }
        }
    }
    void preview(Canvas canvas,int pixels,int height,int speed,Palette palette){
        c=canvas;p=palette;accent=p.accent;raw=speed;fill=RideWindow.fraction(speed);
        width=704;aside=false;clearance=0;digits=Integer.toString(speed);
        correction=DialTextFit.correction(pixels/704f,height/151f);
        c.save();c.scale(pixels/704f,height/151f);sport();c.restore();c=null;
    }
    private boolean badge(){return host!=null&&a.lastGear!=null;}
    private void sport(){
        c.drawColor(0xef07090c);
        float end=width*.618f;
        gradient(0,0,end+40,152,0x26ffffff,0x00000000,true);
        for(int i=0;i<3;i++){
            int x=15+i*10;
            path.reset();path.moveTo(x,6);path.lineTo(x+7,6);path.lineTo(x+1,17);path.lineTo(x-6,17);path.close();
            solid(accent);c.drawPath(path,pen);
        }
        left(badge()?"KTM":Palette.TAGS[Palette.SPORT]+"   /   SPORT",48,12,12,134,WHITE);
        right(raw<0?"GPS  ·  —":"GPS  ·  km/h",end,12,11,110,accent);
        float l=Math.max(10,clearance),bar=end-l,top=31,base=119;
        // The same affine scale drives the tick marks, captions and live pointer.
        // Inset both extremes instead of pulling only the 160 label towards 140.
        float pad=DialTextFit.rulerPad(bar);
        float origin=l+pad,span=bar-2*pad;
        float edge=origin+span*fill;
        path.reset();path.moveTo(l,top);path.lineTo(end-14,top);path.lineTo(end,top+14);
        path.lineTo(end,base);path.lineTo(l,base);path.close();
        c.save();c.clipPath(path);
        gradient(l,top,end,base,0xff242832,0xff10131b,true);
        dotWave(l,end,top,base,edge);
        gradient(l,top,end,top+10,alpha(accent,78),alpha(accent,0),true);
        line(l,top,end,top,accent,3);
        if(raw>=0){
            glow(edge,top+10,15,22,alpha(accent,162));
            glow(edge,base-10,15,22,alpha(accent,162));
        }
        float labelSize=aside?13f:17f;
        pen.setTypeface(ThemeType.metric(p.id,1));pen.setTextSize(labelSize);pen.setLetterSpacing(0);
        float maxWidth=DialTextFit.rulerLabelWidth(bar);
        float longest=Math.max(pen.measureText("160"),Math.max(pen.measureText("140"),pen.measureText("120")));
        labelSize=DialTextFit.fit(labelSize,longest,maxWidth,correction);
        for(int i=0;i<=32;i++){
            float x=origin+span*i/32f;
            boolean major=i%4==0;
            int ink=x<edge?accent:i>=28?0xffff6339:0xff727886;
            line(x,top+1,x,top+(major?20:10),ink,major?1.65f:.7f);
            line(x,base,x,base-(major?18:7),ink,major?1.45f:.7f);
            if(major)mid(Integer.toString(i*5),x,74,labelSize,maxWidth,
                x<edge?WHITE:i>=28?0xffff7944:0xffe5e7ef);
        }
        if(raw>=0){
            line(edge,top,edge,55,WHITE,2.1f);
            line(edge,93,edge,base,WHITE,2.1f);
        }
        c.restore();
        for(int n=0;n<32;n++){
            float x=l+bar*n/32;int color=(n+.5f)/32<=fill?accent:n>=28?0xff703221:0xff343943;
            rect(x,127,x+bar/32-2,133,color,1);
        }
        float max=width-end-24;
        right("km/h",width-13,16,15,badge()?62:95,accent);
        String ghost=raw<0?"":raw<10?"00":raw<100?"0":"";
        String full=ghost+digits;
        float size=badge()?102:115;
        pen.setTypeface(ThemeType.face(p.id,2));pen.setTextSize(size);pen.setLetterSpacing(-.025f);
        float len=textWidth(full);
        if(len>max)size*=max/len;
        number(full,width-13,83,size,max,0xff282c34,Paint.Align.RIGHT);
        number(digits,width-13,83,size,max,WHITE,Paint.Align.RIGHT);
        line(10,146,width-12,146,alpha(accent,90),1);
        line(10,146,38+bar*fill,146,accent,2);

    }
    private void halo(){
        float cx=width/2;
        gradient(0,0,width,220,0xff2a1913,0xff0e0909,true);
        glow(cx,57,width*.51f,139,alpha(accent,59));
        path.reset();path.moveTo(14,38);path.quadTo(cx,-6,width-14,38);
        for(int i=11;i>0;i-=2){stroke(alpha(accent,17),i);c.drawPath(path,pen);}
        stroke(accent,2);pen.setShader(new LinearGradient(14,0,width-14,0,
            new int[]{alpha(accent,0),accent,0xfffff5dc,accent,alpha(accent,0)},null,Shader.TileMode.CLAMP));
        c.drawPath(path,pen);
        float scale=width-78;
        for(int i=0;i<=40;i++){
            float x=39+i*scale/40,y=24+18*(float)Math.pow((x-cx)/(scale/2),2);
            line(x,y,x,y+(i%5==0?6:3),alpha(accent,i%5==0?190:82),1);
            if(i%5==0)mid(String.valueOf(i*4),x,y+15,9,31,SOFT);
        }
        if(raw>=0){
            float x=39+scale*fill,y=16+22*(float)Math.pow((x-cx)/(cx-14),2);
            glow(x,y,25,12,alpha(accent,207));line(x,y-3,x,y+9,WHITE,1.7f);
        }
        float wave=.5f+.5f*(float)Math.sin(phase*6.283);
        for(int i=0;i<4;i++){
            stroke(alpha(accent,18+i*5+(int)(wave*12)),1);
            c.drawCircle(cx,97,39+i*7+wave*2,pen);
        }
        float unitX=cx+Math.min(111,width*.20f);
        mid("km/h",unitX,93,14,54,accent);
        number(digits,cx,92,92,Math.min(164,width*.31f),WHITE,Paint.Align.CENTER);
        mid("HALO",cx-Math.min(111,width*.20f),93,12,57,accent);
        gradient(32,147,width-32,149,alpha(accent,32),alpha(accent,73),false);
        if(fill>0)gradient(32,147,32+(width-64)*fill,149,alpha(accent,60),accent,false);
    }
    private void stroke(int color,float size){solid(color);pen.setStrokeWidth(size);pen.setStyle(Paint.Style.STROKE);}
    private void circle(float x,float y,float r,int color){solid(color);c.drawCircle(x,y,r,pen);}
    private void rush(){
        boolean hot=Palette.red(raw,a.skins.rushShift);
        int track=hot?0xffff4b17:0xffa145ff,light=hot?0xffffaf58:accent;
        float vx=width*.52f;
        gradient(0,0,width,219,0xff05060d,hot?0xff480e08:0xff20103e,true);
        glow(vx,114,width*.71f,87,alpha(track,153));
        for(int i=0;i<92;i++){
            float x=width*((i*67%97)/45f-.55f);
            float y=i%5==0?55+(i%7)*7:186+i%9*6;
            float t=(i*.618034f+phase)%1f;
            float begin=.06f+t*t*.65f,end=begin+.16f+t*.44f;
            line(vx,114,x,y,alpha(track,44),.75f);
            line(vx+(x-vx)*begin,114+(y-114)*begin,vx+(x-vx)*end,114+(y-114)*end,
                alpha(i%3==0?light:track,85+(int)(120*t)),i%7==0?2.3f:.9f);
        }
        line(9,115,width-9,115,alpha(light,152),1.6f);
        glow(vx,115,83,22,alpha(light,183));
        float start=Math.max(14,clearance),max=Math.min(width*.48f,width-210-start);
        float modeX=DriveMode.rushX(false,aside);
        if(badge())max=Math.min(max,modeX-start-7);
        number(digits,start,48,95*a.skins.rushScale/100f,max,WHITE,Paint.Align.LEFT);
        float len=textWidth(digits);
        left("km/h",badge()?modeX+24:start+6+len,74,15,55,WHITE);
        float rx=width-14;
        line(rx-137,14,rx,14,light,1);line(rx,14,rx,63,light,1);
        line(rx,63,rx-80,63,light,1);line(rx-80,63,rx-90,54,light,1);line(rx-90,54,rx-137,54,light,1);
        right("LIGHT",rx-15,27,12,114,light);right("RUSH",rx-14,45,20,110,WHITE);
        int lit=Palette.matrixCells(fill*160);
        float cell=(width-14-start)/40f;
        rect(10,96,width-10,136,0xaf0c0818,5);
        for(int i=0;i<40;i++)for(int j=0;j<4;j++){
            int k=i*4+3-j;
            float x=start+cell*i,y=100+j*8.2f;
            rect(x,y,x+cell-1.7f,y+6.8f,k<lit?(i%4==0?light:track):alpha(light,55+8*j),1.2f);
        }
        for(int i=0;i<=8;i++){
            float x=start+2+(width-start-18)*i/8;
            mid(""+(i*20),Math.max(start+8,Math.min(width-24,x)),144,9,32,WHITE);
        }

    }
    void draw(Canvas canvas,int pixels,int height,int speed,float fraction,long time,boolean animate){
        if(pixels<=0||height<=0)return;
        c=canvas;p=a.skins.colors;accent=p.accent;now=time;raw=speed;fill=fraction;aside=a.hasGuidance();
        width=aside?482:704;
        clearance=a.dialInset(host)*704f/pixels;
        if(p.id==Palette.DOOM){
            a.skins.art.doom.draw(a,c,pixels*width/704,height,raw,fill,p,host.doomFrame(time,animate),clearance/width);
            c=null;
            return;
        }
        phase=animate&&!p.dim&&(p.id!=Palette.RUSH||a.skins.rushTrails)?(time%6400)/6400f:.22f;
        readValues();
        inData=false;
        correction=DialTextFit.correction(pixels/704f,height/(p.id==Palette.SPORT?151f:153f));
        c.save();c.scale(pixels/704f,height/(p.id==Palette.SPORT?151f:153f));c.clipRect(0,0,width,p.id==Palette.SPORT?151:153);
        if(p.id==Palette.SPORT)sport();else if(p.id==Palette.HALO)halo();else rush();
        c.restore();

        c=null;
    }
    // The home cluster has its own 456 x 200 artboard. The bottom data rail always
    // spans the cluster; only the upper artwork yields space to a navigation cue.
    void standard(Canvas canvas,int pixels,int height,int speed,float fraction,long time,boolean animate){
        if(pixels<=0||height<=0)return;
        c=canvas;p=a.skins.colors;accent=p.accent;now=time;raw=speed;fill=fraction;aside=a.hasGuidance();
        width=aside?274:456;
        clearance=a.dialInset(host)*456f/pixels;
        phase=animate&&!p.dim&&(p.id!=Palette.RUSH||a.skins.rushTrails)?(time%6400)/6400f:.22f;
        readValues();
        inData=false;
        if(p.id==Palette.DOOM&&a.screen==0&&!aside){
            a.skins.art.doom.home(a,c,pixels,height,raw,fill,p,host.doomFrame(time,animate),clearance/width);
            doomTrip(pixels,height);
            c=null;
            return;
        }
        correction=DialTextFit.correction(pixels/456f,height/200f);
        if(p.id==Palette.DOOM)
            a.skins.art.doom.draw(a,c,pixels*width/456,height*.685f,raw,fill,p,host.doomFrame(time,animate),clearance/width);
        c.save();c.scale(pixels/456f,height/200f);
        if(p.id!=Palette.DOOM){
            float radius=p.id==Palette.HALO?20:p.id==Palette.RUSH?11:6;
            rect(0,0,456,200,alpha(p.base,225),radius);
            c.save();c.clipRect(0,0,width,139);
            if(p.id==Palette.SPORT)standardRace();
            else if(p.id==Palette.HALO)standardHalo();
            else standardRush();
            c.restore();
        }
        inData=true;
        standardData();
        inData=false;
        c.restore();c=null;
    }
    private void doomTrip(int pixels,int height){
        inData=true;
        float sx=pixels/568f,sy=height/151f;
        correction=DialTextFit.correction(sx,sy);
        c.save();c.scale(sx,sy);
        line(12,124,254,124,0xff30564b,.55f);
        for(int i=0;i<4;i++){
            float x=12+i*62;
            if(i>0)line(x-5,129,x-5,147,0xff2b4f45,.6f);
            left(i==0?"本次里程":i==1?"行程用时":i==2?"最高车速":"趋势 · 60s",x,130.5f,8.4f,55,p.muted);
            if(i==3){
                wave(x,137,47,9,accent);
            }else{
                String value=i==0?distance:i==1?duration:peak;
                String unit=i==0?"km":i==2?"km/h":"";
                float tail=i==0?14:i==2?22:0;
                number(value,x,143,12.2f,55-tail,WHITE,Paint.Align.LEFT);
                if(tail>0)left(unit,x+textWidth(value)+2,144,7.1f,tail-2,p.muted);
            }
        }
        c.restore();inData=false;
    }
    private void standardRace(){
        float l=Math.max(8,clearance),r=aside?139:261,span=r-l;
        for(int i=0;i<3;i++){
            float x=10+8*i;
            path.reset();path.moveTo(x,9);path.lineTo(x+6,9);path.lineTo(x+1,18);path.lineTo(x-5,18);path.close();
            solid(accent);c.drawPath(path,pen);
        }
        left(badge()?"KTM":Palette.TAGS[Palette.SPORT]+"   /   SPORT",39,14,10,96,WHITE);
        if(!aside)right("GPS",r,14,10,42,accent);
        path.reset();path.moveTo(l,30);path.lineTo(r-10,30);path.lineTo(r,40);path.lineTo(r,105);path.lineTo(l,105);path.close();
        c.save();c.clipPath(path);
        gradient(l,30,r,105,0xff252934,0xff10131b,true);
        float edge=l+10+fill*(span-26);
        dotWave(l,r,30,105,edge);
        gradient(l,30,r,56,alpha(accent,45),alpha(accent,0),true);
        line(l,30,r,30,accent,3);
        int divisions=aside?16:32;
        for(int i=0;i<=divisions;i++){
            float x=l+10+(span-26)*i/divisions;
            int color=x<edge?accent:i>divisions*.8f?0xffff6130:0xff858994;
            boolean big=i%4==0;
            line(x,31,x,big?45:38,color,big?1.2f:.7f);
            line(x,104,x,big?91:98,color,big?1.2f:.7f);
            if(big){
                float pos=x;
                mid(Integer.toString(160*i/divisions),pos,67,aside?10:12,21,
                    x<edge&&fill>0?WHITE:i>divisions*.8f?0xffff7944:WHITE);
            }
        }
        if(raw>=0){
            glow(edge,42,12,19,alpha(accent,155));glow(edge,94,12,19,alpha(accent,155));
            line(edge,30,edge,53,WHITE,2.1f);line(edge,81,edge,105,WHITE,2.1f);
        }
        c.restore();
        for(int i=0;i<24;i++){
            float x=l+span*i/24;
            rect(x,112,x+span/24-2,117,(i+.5f)/24<=fill?accent:i>=20?0xff89402d:0xff343844,.7f);
        }
        float x=width-8,max=width-r-19;
        right("km/h",x,19,14,badge()?48:65,accent);
        String ghost=raw<0?"":raw<10?"00":raw<100?"0":"";
        float size=Math.min(badge()?88:106,max/(1.59f*correction));
        if(!ghost.isEmpty())number(ghost+digits,x,75,size,max,0xff30333d,Paint.Align.RIGHT);
        number(digits,x,75,size,max,WHITE,Paint.Align.RIGHT);
        line(8,132,width-8,132,alpha(accent,90),1);
        line(8,132,24+fill*(width-32),132,accent,2);
    }
    private void standardHalo(){
        float cx=width*.5f;
        glow(cx,34,width*.66f,129,alpha(accent,59));
        path.reset();path.moveTo(7,25);path.quadTo(cx,-3,width-7,25);
        for(int i=11;i>1;i-=2){stroke(alpha(accent,16),i);c.drawPath(path,pen);}
        stroke(accent,1.65f);
        pen.setShader(new LinearGradient(6,0,width-6,0,
            new int[]{alpha(accent,0),accent,0xfffff3d9,accent,alpha(accent,0)},null,Shader.TileMode.CLAMP));
        c.drawPath(path,pen);
        for(int j=0;j<=32;j++){
            float x=24+(width-48)*j/32;
            float y=18+11*(x-cx)*(x-cx)/((cx-7)*(cx-7));
            line(x,y,x,y+(j%4==0?5:2),alpha(accent,j%4==0?215:99),.9f);
            if(j%(aside?8:4)==0)mid(Integer.toString(j*5),x,y+13,9,26,SOFT);
        }
        float fx=24+(width-48)*fill,fy=11+14*(fx-cx)*(fx-cx)/((cx-7)*(cx-7));
        if(raw>=0){glow(fx,fy,18,11,alpha(accent,190));line(fx,fy-3,fx,fy+5,WHITE,1.6f);}
        float pulse=.5f+.5f*(float)Math.sin(phase*6.283);
        glow(cx,83,86,58,alpha(accent,22+(int)(pulse*15)));
        number(digits,cx,79,79,aside?125:156,WHITE,Paint.Align.CENTER);
        float offset=aside?91:110;
        mid("km/h",cx+offset,86,13,48,accent);
        rect(cx-offset-23,70,cx-offset+23,91,alpha(accent,35),10);
        mid("GPS",cx-offset,81,10,37,accent);
        float l=width*.14f,r=width-l;
        rect(l,126,r,129,0x22ffffff,2);
        float edge=l+(r-l)*fill;
        if(fill>0)gradient(l,126,edge,129,alpha(accent,82),accent,false);
        if(raw>=0){glow(edge,127,18,6,alpha(accent,162));circle(edge,127,1.8f,WHITE);}
    }
    private void standardRush(){
        boolean red=Palette.red(raw,a.skins.rushShift);
        int color=red?0xffff471c:0xffa53dff,light=red?0xffffad62:accent;
        float vx=width*.50f;
        glow(vx,109,width*.73f,77,alpha(color,187));
        for(int j=0;j<69;j++){
            float x=width*((j*41%71)/33f-.57f),y=j%5==0?52+j%8*5:151+j%11*8;
            float time=(phase+j*.618034f)%1f;
            float p0=.065f+time*time*.8f,p1=p0+.13f+.31f*time;
            line(vx,109,x,y,alpha(color,54),.7f);
            line(vx+(x-vx)*p0,109+(y-109)*p0,vx+(x-vx)*p1,109+(y-109)*p1,
                alpha(j%4==0?light:color,76+(int)(111*time)),j%7==0?1.65f:.82f);
        }
        glow(vx,109,82,25,alpha(light,174));
        float start=Math.max(10,clearance),max=width-(aside?73:182)-start;
        float modeX=DriveMode.rushX(true,aside);
        if(badge())max=Math.min(max,modeX-start-7);
        number(digits,start,44,Math.min(100,86*a.skins.rushScale/100f),max,WHITE,Paint.Align.LEFT);
        float length=textWidth(digits);
        left("km/h",badge()?modeX+(aside?10:16):start+6+length,68,14,53,WHITE);
        float x=width-10;
        if(!aside){
            line(x-106,14,x,14,light,1);line(x,14,x,59,light,1);
            line(x,59,x-67,59,light,1);line(x-67,59,x-74,52,light,1);line(x-74,52,x-106,52,light,1);
            right("LIGHT",x-10,26,10,72,light);right("RUSH",x-10,43,18,92,WHITE);
        }
        float cell=(width-10-start)/40f;
        rect(7,87,width-7,123,0x940a0412,4);
        int lit=Palette.matrixCells(fill*160);
        for(int i=0;i<40;i++)for(int j=0;j<4;j++){
            float l=start+cell*i,t=90+7.7f*j;
            rect(l,t,l+cell-1.35f,t+6.3f,i*4+3-j<lit?(i%4==0?light:color):alpha(light,57+8*j),1);
        }
        for(int j=0;j<=8;j++)mid(Integer.toString(j*20),start+6+j*(width-start-22)/8,131,9,25,WHITE);
    }
    private void standardData(){
        boolean halo=p.id==Palette.HALO,rush=p.id==Palette.RUSH;
        int hue=rush&&Palette.red(raw,a.skins.rushShift)?0xffffaa62:accent;
        float radius=halo?10:rush?6:2;
        if(halo){
            rect(7,141,206,195,0x19ffffff,radius);
            rect(250,141,449,195,0x19ffffff,radius);
            line(20,142,192,142,alpha(hue,94),.8f);line(264,142,436,142,alpha(hue,94),.8f);
            for(int i=0;i<3;i++){stroke(alpha(hue,100-i*25),.9f);c.drawCircle(228,168,6+i*4,pen);}
            glow(228,168,11,11,alpha(hue,147));circle(228,168,2.9f,hue);
        }
        for(int i=0;i<4;i++){
            float x=halo?(i<2?7+i*99.5f:250+(i-2)*99.5f):6+i*112.5f;
            float span=halo?99.5f:106.5f;
            if(!halo){
                rect(x,141,x+span,195,p.id==Palette.DOOM?p.panel:rush?0x990e071c:0xff111419,radius);
                line(x+2,141,x+span-2,141,alpha(hue,i==0?232:96),1);
            }
            if(i==0&&clearance>x+8){
                span-=clearance-x-8;
                x=clearance-8;
            }
            String caption=i==0?"本次里程":i==1?"行程用时":i==2?"最高车速":"速度趋势";
            left(caption,x+8,154,12.4f,span-(i==3?39:16),hue);
            if(i==3){
                right("60s",x+span-8,154,10.5f,25,SOFT);
                wave(x+9,166,span-18,19,hue);
            }else{
                String val=i==0?distance:i==1?duration:peak;
                String unit=i==0?"km":i==2?"km/h":"";
                pen.setTypeface(ThemeType.metric(p.id,1));pen.setTextSize(11f);pen.setLetterSpacing(0);
                float reserve=unit.isEmpty()?0:DialTextFit.unitRoom(pen.measureText(unit),correction,5);
                number(val,x+8,178,21.5f,span-16-reserve,WHITE,Paint.Align.LEFT);
                float used=textWidth(val);
                if(reserve>0)left(unit,x+12+used,181,11f,reserve-4,SOFT);
            }
        }
    }
}
