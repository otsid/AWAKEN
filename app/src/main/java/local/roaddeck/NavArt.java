package local.roaddeck;

import android.graphics.*;
import static local.roaddeck.NavLayout.*;
import static local.roaddeck.Palette.*;
import static local.roaddeck.Studio.*;

/** The scene and controls are separate display lists, so telemetry never repaints the landscape. */
final class NavArt {
    private final Palette p;
    private final NavLayout layout;
    private final boolean light;
    private final int accent,fg,paper,lineColor,contrast;
    private final Paint text=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    private final Typeface label=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private final Typeface strong=Typeface.create("sans-serif",Typeface.BOLD);
    private final float scale;
    private final Typeface numbers,small;
    NavArt(NavLayout bounds,Palette palette,Typeface digits,Typeface metric){
        layout=bounds;p=palette;
        numbers=digits;small=metric;
        light=p.id==MIST;
        accent=p.settingsAccent();fg=p.tint(0xfffffaf1);
        paper=light?0xfffffcf6:mix(p.base,p.panel,.84f);
        lineColor=mix(paper,fg,light?.15f:.13f);
        contrast=Color.luminance(accent)>.18f?0xff121316:0xfffffdf7;
        scale=Math.min(bounds.density*1.16f,Math.min(bounds.nearby.w/292f,bounds.keys[MAP].h/43f));
    }
    private void panel(Canvas c,float w,float h,int fill,int radius){
        float r=Math.min(h*.5f,p.radius(radius)*scale);
        c.drawRoundRect(0,0,w,h,r,r,ink(fill));
        if(fill==accent)return;
        float stroke=Math.max(1,scale*.75f),m=stroke/2;
        Paint edge=ink(lineColor);edge.setStyle(Paint.Style.STROKE);edge.setStrokeWidth(stroke);
        c.drawRoundRect(m,m,w-m,h-m,r,r,edge);
    }
    void base(Canvas c){
        Box b=layout.hero;
        c.save();c.translate(b.x,b.y);
        NavScene.paint(c,p,b.w,b.h,p.radius(19)*scale);
        c.restore();
        b=layout.nearby;
        c.save();c.translate(b.x,b.y);
        panel(c,b.w,b.h,paper,16);
        Paint divider=ink(lineColor);divider.setStrokeWidth(Math.max(1,.7f*scale));
        for(int j=1;j<4;j++)c.drawLine(b.w*j/4f,b.h*.29f,b.w*j/4f,b.h*.71f,divider);
        c.restore();
    }
    private float fit(String value,float size,float limit,Typeface font){
        text.setTypeface(font);text.setTextSize(size);
        float w=text.measureText(value);
        if(w>limit)text.setTextSize(size*limit/w);
        return text.measureText(value);
    }
    private void write(Canvas c,String value,float x,float y,int color,boolean center){
        text.setColor(color);text.setTextAlign(center?Paint.Align.CENTER:Paint.Align.LEFT);
        c.drawText(value,x,y-(text.ascent()+text.descent())*.5f,text);
    }
    void readings(Canvas c,String speed){
        Box b=layout.hero;
        float x=b.w*.061f,h=b.h;
        float s=Math.min(h/167f,b.w/293f);
        c.save();c.translate(b.x,b.y);
        float tagY=h*.155f;
        int title=light?0xff734e3c:accent;
        icon(c,PROVIDER,x+8*s,tagY,16*s,title,"");
        String name=Palette.TAGS[p.id];
        text.setLetterSpacing(.12f);
        fit(name,12*s,b.w*.32f,small);
        write(c,name,x+22*s,tagY,title,false);text.setLetterSpacing(0);
        float speedY=h*.477f;
        if("—".equals(speed)){
            Paint dash=ink(fg);dash.setStrokeWidth(7*s);dash.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(x+5*s,speedY,x+27*s,speedY,dash);
            c.drawLine(x+41*s,speedY,x+63*s,speedY,dash);
        }else{
            text.setLetterSpacing(-.036f);
            fit(speed,Math.min(h*.51f,b.w*.31f),b.w*.384f,numbers);
            text.setTextSkewX(p.id==SPORT?-.075f:0);
            Rect bounds=new Rect();text.getTextBounds(speed,0,speed.length(),bounds);
            text.setColor(p.id==SPORT?accent:fg);text.setTextAlign(Paint.Align.LEFT);
            c.drawText(speed,x-bounds.left,speedY-bounds.exactCenterY(),text);
            text.setTextSkewX(0);text.setLetterSpacing(0);
        }
        fit("km/h",13*s,b.w*.2f,small);
        write(c,"km/h",x,h*.724f,title,false);
        c.restore();
    }
    void key(Canvas c,int id,String value){
        Box b=layout.keys[id];float w=b.w,h=b.h,y=h*.5f,u=scale;
        if(id==TRIP){
            float l=layout.hero.w*.061f;
            float part=fit("本次行程",12*u,w*.38f,label);
            write(c,"本次行程",l,h*.58f,light?0xff5f4a40:p.muted,false);
            float start=l+part+7*u;
            fit(value,15*u,w-start-4*u,small);
            write(c,value,start,h*.58f,fg,false);
        }else if(id>=PARK&&id<=REST){
            float d=Math.min(26*u,h*.39f);
            icon(c,id,w/2,h*.327f,d,accent,value);
            fit(value,14.5f*u,w*.92f,label);
            write(c,value,w/2,h*.735f,fg,true);
        }else if(id==SEARCH){
            panel(c,w,h,accent,16);
            float m=20*u;
            icon(c,SEARCH,m+10*u,y,22*u,contrast,value);
            fit(value,19*u,w*.6f,strong);write(c,value,m+33*u,y,contrast,false);
            Paint arrow=stroke(contrast,1.9f*u);
            float x=w-m;
            c.drawLine(x-19*u,y,x,y,arrow);
            c.drawPath(line(x-7*u,y-7*u,x,y,x-7*u,y+7*u),arrow);
        }else{
            boolean go=id==HOME||id==WORK;
            panel(c,w,h,go?(light?0xffebe2d7:mix(paper,accent,.076f)):paper,14);
            float m=Math.min(w*.1f,15*u),symbol=19*u;
            boolean status=id==GUIDE;
            float tail=status?("待授权".equals(value)?41:26)*u:12*u;
            float badge=tail;
            if(status&&w<133*u)symbol=0;
            if(symbol>0)icon(c,id,m+symbol/2,y,symbol,accent,value);
            String caption=status?"导航提示":value;
            float start=m+(symbol>0?symbol+7*u:0);
            fit(caption,(go?16:14.5f)*u,w-start-tail-m-5*u,label);
            write(c,caption,start,y,fg,false);
            if(status){
                float bh=Math.min(23*u,h*.63f);
                float bx=w-m-badge;
                boolean on="开".equals(value);
                c.drawRoundRect(bx,y-bh/2,bx+badge,y+bh/2,bh/2,bh/2,ink(on?accent:mix(paper,fg,.095f)));
                fit(value,11.5f*u,badge-5*u,label);write(c,value,bx+badge*.5f,y,on?contrast:p.muted,true);
            }else{
                c.save();c.translate(w-m-4*u,y);
                if(id==MODE||id==PROVIDER)c.rotate(90);
                else if(go){
                    c.rotate(-45);
                    c.drawLine(-9*u,0,2*u,0,stroke(accent,1.5f*u));
                }
                c.drawPath(line(-2*u,-4*u,2*u,0,-2*u,4*u),stroke(go?accent:p.muted,1.5f*u));
                c.restore();
            }
        }
    }
    private static Paint stroke(int color,float width){
        Paint pen=ink(color);pen.setStrokeWidth(width);pen.setStyle(Paint.Style.STROKE);return pen;
    }
    private void icon(Canvas c,int id,float x,float y,float d,int color,String state){
        c.save();c.translate(x-d/2,y-d/2);c.scale(d/24f,d/24f);
        Paint pen=stroke(color,1.72f);
        switch(id){
            case SEARCH:
                c.drawCircle(10,10,7.2f,pen);c.drawLine(15.3f,15.3f,21.5f,21.5f,pen);break;
            case HOME:
                c.drawPath(line(2,11,12,2.5f,22,11,20,11,20,21,14.5f,21,14.5f,14,9.5f,14,9.5f,21,4,21,4,11,2,11),pen);break;
            case WORK:
                c.drawRoundRect(2,7,22,21,2,2,pen);
                c.drawPath(line(8,7,8,3,16,3,16,7),pen);c.drawLine(2,13,22,13,pen);c.drawLine(12,12,12,15,pen);break;
            case PROVIDER:
                fill(c,color,2,10.6f,22,2,13,22,10.6f,13,2,10.6f);
                fill(c,alpha(paper,190),10.6f,13,19,5,13.2f,17);break;
            case MODE:
                if("汽车".equals(state)){
                    c.drawRoundRect(2,10,22,19,2,2,pen);c.drawPath(line(4,10,6,4,18,4,20,10),pen);
                    for(int k:new int[]{5,19}){c.drawLine(k,19,k,21,pen);c.drawCircle(k,14,1,ink(color));}
                }else{
                    c.drawCircle(5,16.5f,3.8f,pen);c.drawCircle(19,16.5f,3.8f,pen);
                    c.drawPath(line(5,16.5f,10,9,16,9,11,16.5f,5,16.5f),pen);
                    c.drawPath(line(19,16.5f,15,4,19,4),pen);c.drawLine(11,16.5f,8,7,pen);c.drawLine(6,7,10,7,pen);
                    if("电动车".equals(state))fill(c,color,4,1,1,5,3,5,2,8,7,3,4,3);
                }break;
            case MAP:
                c.drawPath(line(2,5,9,2.5f,15,5,22,2.5f,22,19,15,21.5f,9,19,2,21.5f,2,5),pen);
                c.drawLine(9,3,9,19,pen);c.drawLine(15,5,15,21,pen);break;
            case GUIDE:
                Path bell=new Path();bell.moveTo(3,18);bell.quadTo(5,16,5,11);
                bell.cubicTo(5,1,19,1,19,11);bell.quadTo(19,16,21,18);bell.close();
                c.drawPath(bell,pen);c.drawLine(10,21,14,21,pen);c.drawLine(12,2,12,4,pen);break;
            case PARK:
                c.drawRoundRect(2,2,22,22,5,5,pen);
                c.drawPath(line(9,17.5f,9,6.5f,13,6.5f),pen);
                c.drawArc(10,6.5f,16.5f,13,270,180,false,pen);c.drawLine(9,13,13,13,pen);break;
            case FUEL:
                c.drawRoundRect(3,2.5f,14,21,2,2,pen);c.drawLine(1.5f,21,16,21,pen);c.drawLine(3,10,14,10,pen);
                Path hose=line(17,5,21,9,21,17);hose.cubicTo(21,20,17.5f,20,17.5f,17);
                hose.lineTo(17.5f,15);hose.quadTo(17.5f,12,14,12);c.drawPath(hose,pen);
                c.drawLine(19,8,19,11,pen);break;
            case CHARGE:
                c.drawPath(line(13.5f,1.5f,4,14,11,14,10.5f,22.5f,20,9.5f,13,9.5f,13.5f,1.5f),pen);break;
            case REST:
                Path cup=line(2,9,18,9,18,13);cup.quadTo(18,19,12,19);cup.lineTo(8,19);
                cup.quadTo(2,19,2,13);cup.close();c.drawPath(cup,pen);c.drawLine(2,22,19,22,pen);
                c.drawArc(14,9,22,16,270,180,false,pen);
                for(int i=0;i<3;i++)c.drawLine(6+i*4,5,7+i*4,2,pen);break;
        }
        c.restore();
    }
}
