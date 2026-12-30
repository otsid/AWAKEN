package local.roaddeck;

import android.app.Dialog;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import java.util.Locale;

/** Prism. Draw type in undistorted device space, with angular geometry reserved for the wings. */
final class PrismDial {
    private static final int WHITE=0xfffaf9ff, DUST=0xffbebace, JADE=0xffbaffce;
    private static final String[] LABELS={"0","20","40","60","80","100","120","140","160"};
    private static final String[] STATS={"本次里程","行程用时","最高车速","速度趋势"};
    private final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect=new RectF();
    private final Path path=new Path();
    private final Typeface numerals=ThemeType.face(Palette.PRISM,2);
    private final Typeface regular=ThemeType.face(Palette.PRISM,0);
    private final Typeface strong=ThemeType.face(Palette.PRISM,1);
    private float u;
    private int tone;
    private static int fade(int color,int a){return Palette.alpha(color,Math.max(0,Math.min(255,a)));}
    private void ink(int color){
        brush.setShader(null);brush.setColor(color);brush.setStyle(Paint.Style.FILL);
        brush.setStrokeCap(Paint.Cap.ROUND);
    }
    private void stroke(int color,float width){
        ink(color);brush.setStyle(Paint.Style.STROKE);brush.setStrokeWidth(width);
    }
    private void line(Canvas c,float l,float t,float r,float b,int color,float size){
        stroke(color,size);c.drawLine(l,t,r,b,brush);
    }
    private void halo(Canvas c,float x,float y,float w,float h,int tint){
        c.save();c.translate(x,y);c.scale(w,h);ink(WHITE);
        brush.setShader(new RadialGradient(0,0,1,tint,fade(tint,0),Shader.TileMode.CLAMP));
        c.drawCircle(0,0,1,brush);c.restore();
    }
    private void type(Canvas c,String label,float x,float y,float size,float max,int color,Typeface face,float tracking){
        ink(color);brush.setTextAlign(Paint.Align.CENTER);brush.setTypeface(face);
        brush.setLetterSpacing(tracking);brush.setTextSize(size*u);
        float length=brush.measureText(label);
        if(length>max&&length>0)brush.setTextSize(brush.getTextSize()*max/length);
        c.drawText(label,x,y-(brush.ascent()+brush.descent())*.5f,brush);
    }
    private void wing(Canvas c,float w,float h,float pulse,boolean right){
        c.save();
        if(right){c.translate(w,0);c.scale(-1,1);}
        float ex=w*.34f,ey=h*.59f;
        path.reset();path.moveTo(0,h*.16f);path.lineTo(ex,ey);path.lineTo(w*.16f,h*.72f);
        path.lineTo(0,h*.69f);path.close();
        ink(WHITE);
        brush.setShader(new LinearGradient(0,h*.15f,ex,ey,fade(tone,6),fade(tone,72),Shader.TileMode.CLAMP));
        c.drawPath(path,brush);
        path.reset();path.moveTo(0,h*.16f);path.lineTo(w*.18f,h*.54f);path.lineTo(ex,ey);path.close();
        ink(WHITE);brush.setShader(new LinearGradient(0,h*.16f,w*.22f,h*.60f,0x20fbf9ff,fade(tone,24),Shader.TileMode.CLAMP));
        c.drawPath(path,brush);
        for(int i=0;i<9;i++){
            float y=h*(.15f+i*.049f);
            line(c,0,y,ex,ey,fade(tone,Math.max(13,68-8*i)),.58f*u);
        }
        line(c,0,h*.16f,ex,ey,fade(tone,126),.95f*u);
        line(c,w*.16f,h*.72f,ex,ey,fade(tone,80),.6f*u);
        float progress=.26f+.48f*pulse;
        float px=ex*progress,py=h*.16f+(ey-h*.16f)*progress;
        halo(c,px,py,w*.075f,h*.022f,fade(tone,95));
        line(c,px-w*.014f,py-h*.0177f,px+w*.014f,py+h*.0177f,fade(WHITE,207),.9f*u);
        c.restore();
    }
    private void scale(Canvas c,float w,float h,float value,int speed){
        float l=w*.056f,span=w-2*l,cy=h*.78f;
        int major=w/u<350?8:4;
        for(int i=0;i<=32;i++){
            float x=l+span*i/32f;
            boolean lit=speed>=0&&i<value*32;
            float len=(i%major==0?10:i%2==0?6:3.7f)*u;
            line(c,x,cy,x,cy-len,lit?fade(tone,235):i%major==0?0xffaaa5c2:0xff5c5873,i%major==0?1.6f*u:1.05f*u);
            if(i%major==0)type(c,LABELS[i/4],x,cy+12.5f*u,10,span/10,lit?WHITE:DUST,regular,.01f);
        }
        line(c,l,cy+2*u,l+span,cy+2*u,0x35ffffff,.8f*u);
        if(speed<0)return;
        float edge=l+span*value;
        if(value>0){
            stroke(WHITE,1.8f*u);
            brush.setShader(new LinearGradient(l,0,edge,0,tone,JADE,Shader.TileMode.CLAMP));
            c.drawLine(l,cy+2*u,edge,cy+2*u,brush);
        }
        halo(c,edge,cy-u,14*u,10*u,0x6abaffce);
        line(c,edge,cy-13*u,edge,cy+2*u,JADE,2.4f*u);
        ink(JADE);c.drawCircle(edge,cy-13*u,2.4f*u,brush);
    }
    void draw(Canvas c,int width,int height,int speed,float position,long now,boolean animate,
              boolean standard,boolean guide,Palette palette,RideWindow ride,double metres){
        if(width<1||height<1)return;
        float w=width*(guide?(standard?274f/456:482f/704):1f);
        float h=height*(standard?.695f:1f);
        u=Math.max(.1f,Math.min(w/322f,h/150f));tone=palette.accent;
        float pulse=animate&&!palette.dim&&speed<=0?.5f+.5f*(float)Math.cos((now%8200)*Math.PI/4100):.38f;
        c.save();c.clipRect(0,0,w,h);
        ink(WHITE);
        brush.setShader(new LinearGradient(0,0,0,h,new int[]{0xff0b0b15,0xff181626,0xff100f1b},null,Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,h,brush);
        halo(c,w*.5f,h*.58f,w*.46f,h*.75f,fade(tone,38+(int)(pulse*10)));
        halo(c,w*.5f,h*.006f,w*.29f,h*.03f,fade(tone,108));
        wing(c,w,h,pulse,false);wing(c,w,h,pulse,true);
        float cx=w*.5f;
        type(c,"P R I S M",cx,12*u,10,w*.38f,tone,strong,.11f);
        for(int i=0;i<2;i++){
            float sign=i==0?-1:1;
            line(c,cx+sign*43*u,12*u,cx+sign*69*u,12*u,fade(tone,89),.8f*u);
            ink(i==0?tone:JADE);c.drawCircle(cx+sign*43*u,12*u,1.45f*u,brush);
        }
        String value=speed<0?"—":String.valueOf(speed);
        type(c,value,cx,h*.345f,81,w*.42f,WHITE,numerals,-.045f);
        type(c,"km/h",cx,h*.594f,13,w*.23f,speed<0?DUST:JADE,strong,.085f);
        scale(c,w,h,Math.min(1,Math.max(0,position)),speed);
        c.restore();
        if(standard){
            u=Math.min(width/450f,height/200f);
            stats(c,width,height,now,ride,metres);
        }
    }
    private void stats(Canvas c,float w,float h,long now,RideWindow ride,double metres){
        float y=h*.707f,b=h*.986f,span=w*.25f;
        rect.set(2*u,y,w-2*u,b);ink(0xf31b192b);c.drawRoundRect(rect,12*u,12*u,brush);
        long sec=ride==null?-1:ride.elapsed(now);
        String clock=sec<0?"—":sec>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",sec/3600,sec/60%60,sec%60):
                String.format(Locale.ROOT,"%02d:%02d",sec/60,sec%60);
        for(int i=0;i<4;i++){
            float x=(i+.5f)*span;
            if(i>0)line(c,i*span,y+10*u,i*span,b-10*u,0x25d8ceff,.85f*u);
            type(c,STATS[i],x,y+(b-y)*.27f,12,span-9*u,DUST,regular,.02f);
            if(i==3&&ride!=null){
                int max=20;
                for(int j=0;j<60;j++)max=Math.max(max,ride.speed(now,j));
                float floor=b-10*u;
                line(c,x-span*.36f,floor,x+span*.36f,floor,fade(tone,59),.9f*u);
                path.reset();boolean open=false;float tx=0,ty=0;int count=0;
                for(int j=59;j>=0;j--){
                    int v=ride.speed(now,j);
                    if(v<0){open=false;continue;}
                    count++;tx=x+span*.36f-span*.72f*j/59f;ty=floor-(b-y)*.30f*v/max;
                    if(open)path.lineTo(tx,ty);else path.moveTo(tx,ty);open=true;
                }
                if(count>0){stroke(tone,1.45f*u);c.drawPath(path,brush);ink(JADE);c.drawCircle(tx,ty,2*u,brush);continue;}
            }
            String val=i==0?String.format(Locale.ROOT,"%.2f km",metres/1000):
                i==1?clock:i==2&&ride!=null&&ride.peak()>=0?ride.peak()+" km/h":"—";
            type(c,val,x,y+(b-y)*.69f,17,span-11*u,WHITE,strong,0);
        }
    }
    static void wallpaper(Canvas c,Palette p){
        Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);ink.setColor(p.base);c.drawPaint(ink);
        ink.setShader(new RadialGradient(350,207,550,fade(p.accent,38),fade(p.accent,0),Shader.TileMode.CLAMP));
        c.drawPaint(ink);ink.setShader(null);
        for(int i=0;i<8;i++){
            ink.setColor(fade(p.accent,11+i*2));ink.setStrokeWidth(.8f);
            c.drawLine(1000,200+i*17,400-i*27,450,ink);
        }
        ink.setColor(fade(p.accent,69));c.drawRect(23,62,975,63,ink);
    }
    static void preview(Main a){
        Dialog d=new Dialog(a,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        Palette p=new Palette(Palette.PRISM,0,false,false);
        d.getWindow().setBackgroundDrawable(new ColorDrawable(p.base));
        d.getWindow().getDecorView().setSystemUiVisibility(5894);
        LinearLayout root=new LinearLayout(a);root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(a.dp(24),a.dp(8),a.dp(24),a.dp(8));
        LinearLayout bar=new LinearLayout(a);root.addView(bar,new LinearLayout.LayoutParams(-1,a.dp(44)));
        TextView title=a.label("暮紫棱镜   /   样式预览 · 示例车速",16,Main.WHITE);
        title.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);title.setTextColor(WHITE);
        bar.addView(title,new LinearLayout.LayoutParams(0,-1,1));
        TextView close=a.button("关闭",0x18ffffff,Main.WHITE,v->d.dismiss());
        bar.addView(close,new LinearLayout.LayoutParams(a.dp(82),-1));
        PrismDial dial=new PrismDial();
        View art=new View(a){
            @Override protected void onDraw(Canvas c){
                dial.draw(c,getWidth(),getHeight(),68,68f/160,SystemClock.elapsedRealtime(),false,false,false,p,null,0);
            }
        };
        root.addView(art,new LinearLayout.LayoutParams(-1,0,1));d.setContentView(root);
        d.getWindow().setLayout(-1,-1);d.show();
    }
}
