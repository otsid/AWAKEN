package local.roaddeck;

import android.graphics.*;
import static local.roaddeck.LightwingMotion.*;

/** Standalone Canvas artwork for the source edition. */
final class LightwingCity {
    static final int NIGHT=0xff050b14;
    private final Path roadway=new Path(),windows=new Path(),skyline=new Path();
    private final Shader horizon=new RadialGradient(547,270,204,0xff36668a,NIGHT,Shader.TileMode.CLAMP);
    private final Shader asphalt=new LinearGradient(0,272,0,436,0xff354663,NIGHT,Shader.TileMode.CLAMP);
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Path marks=new Path(),rails=new Path();
    private final Matrix wave=new Matrix();
    private final Shader stripes=new LinearGradient(0,273,0,437,
        new int[]{0x008794a9,0xff8794a9,0xff8794a9,0x008794a9},
        new float[]{0,.12f,.72f,1},Shader.TileMode.CLAMP);
    private final Shader flare=new LinearGradient(0,0,0,143,
        new int[]{0x00ff6320,0xffff8545,0xffffeacf,0x00ff5e15},
        new float[]{0,.68f,.8f,1},Shader.TileMode.REPEAT);

    LightwingCity(){
        for(int i=0;i<36;i++){
            float x=308+i*11,h=12+(i*37%61)+(i==12?56:0);
            skyline.addRect(x,273-h,x+10,274,Path.Direction.CW);
            for(int j=0;j<h-5;j+=5)if((j+3*i)%7<4)
                windows.addRect(x+2,270-h+j+6,x+6,270-h+j+7,Path.Direction.CW);
        }
        for(int i=0;i<=128;i++){
            float t=(i<=64?i:128-i)/64f;
            float x=bridgeCenter(t)+(i<=64?-1:1)*bridgeWidth(t);
            if(i==0)roadway.moveTo(x,bridgeY(t));else roadway.lineTo(x,bridgeY(t));
        }
        roadway.close();
        for(int side=-1;side<=1;side+=2){
            for(int i=0;i<=64;i++){
                float t=i/64f;
                float x=bridgeCenter(t)+side*bridgeWidth(t)*.99f,y=bridgeY(t);
                if(i==0)rails.moveTo(x,y);else rails.lineTo(x,y);
            }
        }
    }

    void draw(Canvas c,int width,int height,float phase,float thrust,boolean regen){
        c.save();
        // Uniform scaling inside the dashboard's stretched coordinate space.
        float ratio=1024f*height/(600f*width);
        c.scale(Math.min(1,ratio),Math.min(1,1/ratio),512,260);
        paint.setShader(null);paint.setColor(-1);paint.setStyle(Paint.Style.FILL);
        c.clipRect(298,80,710,437);
        paint.setShader(horizon);c.drawRect(298,80,710,437,paint);
        paint.setShader(null);paint.setColor(0xff0c1c30);c.drawPath(skyline,paint);
        paint.setColor(0xff77abbf);c.drawPath(windows,paint);
        paint.setColor(0xfff5d49f);c.drawCircle(558,166,12,paint);
        paint.setColor(-1);paint.setShader(asphalt);c.drawPath(roadway,paint);
        paint.setShader(null);paint.setColor(0xff90c6ef);paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.4f);c.drawPath(rails,paint);
        paint.setStyle(Paint.Style.FILL);paint.setColor(0xff060c18);
        float rider=bridgeCenter(.78f);
        c.drawOval(rider-19,380,rider+19,386,paint);
        c.drawRoundRect(rider-5,361,rider+5,383,4,4,paint);
        paint.setColor(0xff8aa5be);c.drawRoundRect(rider-12,344,rider+12,364,8,8,paint);
        c.drawCircle(rider,339,8,paint);
        paint.setColor(0xff122337);c.drawCircle(rider,340,7,paint);
        c.drawRoundRect(rider-11,347,rider+11,366,7,7,paint);
        paint.setColor(0x44ff3344);c.drawOval(rider-12,358,rider+12,371,paint);
        paint.setColor(0xffff384d);c.drawRoundRect(rider-8,362,rider+8,366,2,2,paint);
        paint.setColor(-1);

        // The last stripe runs off the road before phase wraps back to zero.
        marks.rewind();
        for(int i=0;i<=9;i++){
            float a=stripeDepth(i+phase+.23f),b=stripeDepth(i+phase+.63f);
            if(b<.004f||a>=1.15f)continue;
            float xa=bridgeCenter(a),xb=bridgeCenter(b),ya=bridgeY(a),yb=bridgeY(b);
            float wa=bridgeWidth(a),wb=bridgeWidth(b);
            for(int side=-1;side<=1;side+=2){
                marks.moveTo(xa+side*.412f*wa,ya);
                marks.lineTo(xa+side*.438f*wa,ya);
                marks.lineTo(xb+side*.438f*wb,yb);
                marks.lineTo(xb+side*.412f*wb,yb);
                marks.close();
            }
        }
        paint.setShader(stripes);
        c.clipRect(288,273,712,437);
        c.drawPath(marks,paint);
        if(thrust>0||regen){
            paint.setShader(null);paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.2f);
            if(regen)paint.setColor(0xa045ffc0);
            else{
                wave.setTranslate(0,phase*143);flare.setLocalMatrix(wave);
                paint.setShader(flare);paint.setAlpha((int)(255*thrust));
            }
            c.drawPath(rails,paint);
        }
        c.restore();
    }
}
