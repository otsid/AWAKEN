package local.roaddeck;

import android.graphics.*;

/** Only synthetic graphics and local test state are available to the encoder. */
final class CastFrame {
    private static final int WHITE=0xffeff8ff,MUTED=0xff9aafc5,INK=0xff08121e,
        CARD=0xff142538,LINE=0xff24374a;
    private static final String[] UNITS={"电池剩余电量","当前挡位","前轮胎压","本次里程"};
    private static final String[] VALUES={"82%","D2","2.3","18.6"};
    private static final String[] DETAILS={"76.8 V    /    12.4 A","1680 rpm    /    36 °C","后轮  2.5 bar","均速  31 km/h"};
    private static final String[] SYMBOLS={"↑","↓","SET","BACK","★"};
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arc=new RectF();
    private final Path path=new Path();
    private int accent;
    private void text(Canvas c,String s,int x,int y,int size,int color,boolean center){
        p.setStyle(Paint.Style.FILL);p.setColor(color);p.setTextSize(size);
        p.setTextAlign(center?Paint.Align.CENTER:Paint.Align.LEFT);
        c.drawText(s,x,y,p);
    }
    private void box(Canvas c,int x,int y,int w,int h,int color){
        p.setStyle(Paint.Style.FILL);p.setColor(color);
        c.drawRoundRect(x,y,x+w,y+h,15,15,p);
    }
    void draw(Canvas c,CastKeys k,long ms){
        accent=k.alternate?0xffffbb5c:0xff52ecd3;
        c.drawColor(INK);
        text(c,"ROADDECK",36,50,30,WHITE,false);
        text(c,"USB   /   模拟数据",245,48,20,MUTED,false);
        text(c,k.feedback(),698,48,21,accent,false);
        p.setColor(LINE);c.drawRect(36,76,988,78,p);
        if(k.quick)controls(c,k);
        else{
            if(!k.expanded)cards(c,k);
            switch(k.page){
                case CastKeys.MAP:map(c,k);break;
                case CastKeys.PLAYER:music(c,k,ms);break;
                case CastKeys.CAR:vehicle(c,k);break;
                default:dial(c,k,ms);
            }
        }
        p.setStyle(Paint.Style.FILL);p.setColor(LINE);c.drawRect(36,507,988,509,p);
        for(int i=0;i<5;i++){
            int x=112+i*200;
            text(c,SYMBOLS[i],x,541,19,accent,true);
            text(c,k.hint(i),x,578,22,WHITE,true);
        }
    }
    private void cards(Canvas c,CastKeys k){
        for(int i=0;i<4;i++){
            int y=102+i*99;
            boolean active=k.focus==i;
            box(c,36,y,288,82,active?accent:CARD);
            text(c,"0"+(i+1),60,y+50,20,active?INK:MUTED,false);
            text(c,CastKeys.PAGES[i],118,y+53,30,active?INK:WHITE,false);
            if(i==k.page){p.setColor(active?INK:accent);c.drawCircle(292,y+41,6,p);}
        }
    }
    private void controls(Canvas c,CastKeys k){
        text(c,"控制中心",40,131,32,WHITE,false);
        text(c,"曲目  0"+k.track+"    /    "+(k.playing?"播放中":"已暂停"),743,130,22,MUTED,false);
        for(int i=0;i<CastKeys.SHORTCUTS.length;i++){
            int x=36+i%2*485,y=158+i/2*110;
            boolean active=i==k.quickFocus;
            box(c,x,y,465,92,active?accent:CARD);
            String name=CastKeys.ACTIONS[CastKeys.SHORTCUTS[i]];
            if(i==0)name=k.page==CastKeys.MAP?"回到仪表":"打开导航";
            if(i==3&&k.expanded)name="退出全屏";
            if(i==5)name=k.playing?"暂停音乐":"播放音乐";
            text(c,"0"+(i+1),x+26,y+55,21,active?INK:MUTED,false);
            text(c,name,x+96,y+58,30,active?INK:WHITE,false);
        }
    }
    private void dial(Canvas c,CastKeys k,long ms){
        int x=k.expanded?512:670;
        int speed=(int)(42-32*Math.cos(ms/3400.0));
        arc.set(x-180,112,x+180,472);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(14);p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(LINE);c.drawArc(arc,137,266,false,p);
        p.setColor(accent);c.drawArc(arc,137,266*speed/90f,false,p);
        text(c,"D2",x,212,28,accent,true);
        text(c,String.valueOf(speed),x,348,138,WHITE,true);
        text(c,"km/h",x,394,25,MUTED,true);
        text(c,"电量 82%     /     曲目 0"+k.track+"  "+(k.playing?"播放中":"已暂停"),x,474,21,MUTED,true);
        if(k.expanded){
            text(c,"前轮胎压",158,247,24,MUTED,true);
            text(c,"2.3 bar",158,310,39,WHITE,true);
            text(c,"后轮胎压",866,247,24,MUTED,true);
            text(c,"2.5 bar",866,310,39,WHITE,true);
        }
    }
    private void map(Canvas c,CastKeys k){
        box(c,350,102,638,379,CARD);
        c.save();c.clipRect(357,108,980,474);
        float scale=k.overview?.60f:1+(k.zoom-15)*.12f;
        c.scale(scale,scale,653,394);
        p.setStrokeWidth(6);p.setColor(0xff2c4055);
        for(int i=-6;i<=6;i++){
            c.drawLine(653+i*115,-180,653+i*115,600,p);
            c.drawLine(-10,267+i*100,1350,267+i*100,p);
        }
        path.reset();path.moveTo(653,394);path.lineTo(653,267);path.lineTo(838,267);
        path.lineTo(838,67);path.lineTo(1030,67);
        p.setStyle(Paint.Style.STROKE);p.setColor(accent);p.setStrokeWidth(13);
        p.setStrokeJoin(Paint.Join.ROUND);c.drawPath(path,p);
        p.setStyle(Paint.Style.FILL);c.drawCircle(1030,67,16,p);
        c.restore();
        p.setColor(WHITE);c.drawCircle(653,394,14,p);
        box(c,369,119,250,70,INK);
        text(c,"300 m   右转",493,165,29,WHITE,true);
        box(c,805,405,162,56,INK);
        text(c,k.overview?"路线全览":"跟随  ·  "+k.zoom,886,442,21,accent,true);
    }
    private void music(Canvas c,CastKeys k,long ms){
        text(c,"模拟播放队列",670,156,24,MUTED,true);
        for(int i=0;i<25;i++){
            int h=k.playing?18+(int)(39*(1+Math.sin(i*1.8+ms/167.0))):10;
            box(c,470+16*i,240-h/2,8,h,k.playing?accent:LINE);
        }
        text(c,"曲目  0"+k.track,670,374,64,WHITE,true);
        text(c,k.playing?"正在播放":"已暂停",670,445,25,accent,true);
    }
    private void vehicle(Canvas c,CastKeys k){
        int n=k.data;
        text(c,CastKeys.DATA[n],670,161,28,accent,true);
        text(c,VALUES[n],670,302,98,WHITE,true);
        text(c,UNITS[n]+(n==2?"  /  bar":n==3?"  /  km":""),670,355,24,MUTED,true);
        if(k.detail)text(c,DETAILS[n],670,419,30,WHITE,true);
        for(int i=0;i<4;i++)box(c,588+i*44,459,30,6,i==n?accent:LINE);
    }
}
