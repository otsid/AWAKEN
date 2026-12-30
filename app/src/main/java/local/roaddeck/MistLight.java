package local.roaddeck;

import android.graphics.*;

/** Ivory butterfly in the shadow beside the portrait. Coordinates are local to the 655 x 720 crop. */
final class MistLight {
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wing=new Path(),veins=new Path(),feelers=new Path();
    private final Shader silk=new LinearGradient(2,10,51,-31,
        new int[]{0xff8e7869,0xfffff9ed,0xffe1d0c2,0xffffffff},
        new float[]{0,.35f,.78f,1},Shader.TileMode.CLAMP);
    private final Shader bloom=new RadialGradient(0,0,1,
        new int[]{0xfffff4da,0x66ffeacd,0x00ffecd6},new float[]{0,.32f,1},Shader.TileMode.CLAMP);
    private long last=-1;
    private float time,wind;

    MistLight(){
        wing.moveTo(0,0);
        wing.cubicTo(10,-22,38,-43,58,-45);
        wing.cubicTo(55,-37,60,-25,49,-16);
        wing.quadTo(45,-5,28,0);
        wing.cubicTo(47,1,41,17,32,19);
        wing.quadTo(30,31,20,25);
        wing.quadTo(18,38,10,42);
        wing.cubicTo(18,21,2,24,0,0);wing.close();
        veins.moveTo(1,1);veins.quadTo(23,-8,54,-40);
        veins.moveTo(2,1);veins.quadTo(30,-5,49,-16);
        veins.moveTo(1,2);veins.quadTo(18,1,31,1);
        veins.moveTo(4,3);veins.quadTo(19,7,32,18);
        veins.moveTo(5,5);veins.quadTo(14,11,20,25);
        veins.moveTo(26,-17);veins.quadTo(26,-23,36,-34);
        feelers.moveTo(0,-6);feelers.quadTo(-5,-21,-14,-22);
        feelers.moveTo(0,-6);feelers.quadTo(5,-21,14,-22);
    }
    private void glow(Canvas c,float x,float y,float radius,int alpha){
        c.save();c.translate(x,y);c.scale(radius,radius);
        ink.setShader(bloom);ink.setAlpha(alpha);c.drawCircle(0,0,1,ink);
        ink.setShader(null);c.restore();
    }
    private static float sin(float t){return (float)Math.sin(t);}
    private static float cos(float t){return (float)Math.cos(t);}
    private void butterfly(Canvas c,float x,float y,float scale,float angle,float phase){
        c.save();c.translate(x,y);c.rotate(angle);c.scale(scale,scale);
        float flap=.72f+.67f*sin(phase);
        glow(c,0,0,90,88);
        for(int side=-1;side<=1;side+=2){
            // Project two wings hinged around the body, with a small bank into the turn.
            float fold=flap+side*.12f;
            c.save();c.scale(side,1);c.skew(0,-.29f*sin(fold));c.scale(cos(fold),1);
            ink.setShader(silk);ink.setAlpha(236);c.drawPath(wing,ink);ink.setShader(null);
            ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(1.25f);
            ink.setColor(0xe0fffdf6);c.drawPath(wing,ink);
            ink.setStrokeWidth(.86f);ink.setColor(0x916a5648);c.drawPath(veins,ink);
            ink.setStyle(Paint.Style.FILL);ink.setColor(0xffa89480);
            c.drawCircle(47,-30,2.8f,ink);c.drawCircle(43,-23,1.7f,ink);
            c.drawCircle(28,13,2.6f,ink);
            ink.setColor(0xfffffff8);c.drawCircle(28,13,1.5f,ink);
            c.restore();
        }
        ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(1.15f);
        ink.setColor(0xeeffeecf);c.drawPath(feelers,ink);
        ink.setStyle(Paint.Style.FILL);ink.setColor(0xff705747);c.drawOval(-2,-8,2,16,ink);
        ink.setColor(0xfffff8e7);c.drawOval(-1.4f,-8,1,6,ink);c.drawCircle(0,-8,2.8f,ink);
        c.restore();
    }
    void pause(){last=-1;}
    void draw(Canvas c,long now,int speed,int pose){
        float dt=last<0?0:Math.min(80,Math.max(0,now-last))*.001f;
        last=now;time+=dt;
        wind+=(Math.max(0,Math.min(1,speed/65f))-wind)*dt*2;
        render(c,pose);
    }
    void render(Canvas c,int pose){
        float t=time;
        // A narrow current of pearl dust stays clear of the eyes and player.
        for(int i=0;i<36;i++){
            float f=(t*(.092f+.015f*(i%4))+i*.618034f)%1;
            float x=88+68*sin(6*f+i*.42f)+i%6*13+wind*38*f;
            float y=515-500*f;
            float r=(1+i%4*.56f)*sin(f*3.14159f);
            if(i%4==0)glow(c,x,y,8*r,86);
            ink.setColor(0xc0fff8e4);c.drawCircle(x,y,r,ink);
        }
        // The source provides its own butterflies once the actor turns.
        if(pose>=24)return;
        float elevation=.5f-.5f*cos(t*1.17f);
        float x=125+47*sin(2.34f*t)+21*wind;
        float y=404-(225+wind*50)*elevation+10*sin(4*t)-pose*pose;
        butterfly(c,x,y,.72f+.19f*cos(t*1.17f)+.16f*wind,25*cos(t*2.34f)-8,t*14+wind);
    }
}
