package local.roaddeck;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import java.util.Random;

/** Ridge at dusk. Dimensionless paths; no tile or location data. */
final class Studio {
    static Paint ink(int argb){Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(argb);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);return p;}
    static Paint fade(float x,float y,float X,float Y,int... colors){Paint p=ink(-1);p.setShader(new LinearGradient(x,y,X,Y,colors,null,Shader.TileMode.CLAMP));return p;}
    static Path line(float... xy){Path p=new Path();p.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)p.lineTo(xy[i],xy[i+1]);return p;}
    static void fill(Canvas c,int color,float... xy){c.drawPath(line(xy),ink(color));}
    static void draw(Canvas c,int color,float size,Path path){Paint p=ink(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(size);c.drawPath(path,p);}
    static void pine(Canvas c,float x,float y,float h,int color){
        Paint p=ink(color);c.drawRect(x-h*.017f,y-h*.86f,x+h*.017f,y,p);
        for(int j=0;j<5;j++){float a=y-h+j*h*.14f,d=h*(.072f+j*.024f);c.drawPath(line(x,a,x+d,a+h*.31f,x,a+h*.265f,x-d,a+h*.31f),p);}
    }
    static void ridge(Canvas c,Random random,int color,float noise,float trees,float... profile){
        Path path=new Path();path.moveTo(0,450);int i=2;float n=0;
        for(int x=0;x<=1000;x+=2){
            while(i+2<profile.length&&profile[i]<x)i+=2;
            float y=profile[i-1]+(profile[i+1]-profile[i-1])*(x-profile[i-2])/(profile[i]-profile[i-2]);
            n=n*.65f+(random.nextFloat()-.5f)*noise;path.lineTo(x,y+n);
            if(trees>0&&random.nextFloat()>.25)pine(c,x,y+n+1,trees*(.25f+random.nextFloat()),color);
        }
        path.lineTo(1000,450);path.close();c.drawPath(path,ink(color));
    }
    private static Path ribbon(float offset){
        Path q=new Path();q.moveTo(487,249);q.cubicTo(466,253,417,251,422+offset*.03f,260);
        q.cubicTo(436,274,570+offset*.2f,262,536+offset*.17f,288);
        q.cubicTo(500,315,263+offset*.38f,300,287+offset*.55f,356);
        q.cubicTo(310+offset*.61f,397,483+offset,380,489+offset*1.9f,464);
        return q;
    }
    static void valley(Canvas c,boolean night){
        Random r=new Random(503);
        c.drawPaint(fade(0,0,0,254,0xff08181f,0xff254555,0xff647782,0xffeba37c,0xffffdc98));
        Paint haze=ink(-1);haze.setShader(new RadialGradient(442,173,206,new int[]{0xc5ffb477,0x70ffb067,0x00ffc397},null,Shader.TileMode.CLAMP));c.drawPaint(haze);
        for(int j=0;j<90;j++)c.drawCircle(r.nextInt(999),r.nextInt(110),.25f+r.nextFloat()*.65f,ink(0x5fffffff));
        c.drawCircle(442,161,38,fade(442,123,442,202,0xfffff9d1,0xffffcc85));
        for(int i=0;i<22;i++){float x=258+r.nextInt(402),y=103+r.nextInt(78);float d=6+r.nextInt(45);fill(c,0x27ffddbf,x,y,x+d,y-1.2f,x+1.5f*d,y+1);}
        ridge(c,r,0xffbd8676,3,0,0,96,212,158,284,122,319,169,353,145,400,183,431,175,475,194,569,117,622,176,764,123,1000,160);
        ridge(c,r,0xff865f63,3.2f,0,0,115,259,201,315,151,356,179,384,171,421,209,475,202,516,167,541,180,615,105,680,134,1000,60);
        fill(c,0x90ffd1a3,266,194,315,151,352,178,320,165,332,178,307,164,309,170);
        fill(c,0xa6ffd1a3,543,178,615,105,658,126,616,117,599,144,605,125,569,168,578,153);
        ridge(c,r,0xff47505e,3,0,0,160,210,204,261,176,323,216,375,200,433,226,480,232,541,197,588,182,638,132,696,161,860,100,1000,99);
        c.drawRect(0,215,1000,257,fade(0,215,0,257,0x00ffba7e,0xb1ffb387));
        ridge(c,r,0xff304553,1.7f,7,0,140,185,144,241,205,318,224,378,239,467,248,529,232,575,204,623,178,780,130,1000,148);
        ridge(c,r,0xff1a323f,1,15,0,116,135,183,225,212,311,253,378,257,420,265,485,251,542,238,628,202,774,157,1000,208);
        ridge(c,r,0xff10252f,1,4,0,200,194,261,320,272,420,255,499,250,547,263,612,228,702,182,1000,139);
        for(int i=0;i<46;i++){float x=364+r.nextInt(224);c.drawCircle(x,246+r.nextInt(9)-(x-469)*.025f,r.nextFloat()+.18f,ink(0xbbffce8b));}
        for(int j=0;j<3;j++){
            Path q=ribbon(0);draw(c,0xff303744,17-j*4,q);
        }
        for(int i=-46;i<=46;i+=2)draw(c,0xff464a50,2.4f,ribbon(i));
        draw(c,0xffffbe77,1.8f,ribbon(-44));draw(c,0xfff5ab67,1.3f,ribbon(45));
        draw(c,0x5dff7437,6,ribbon(21));draw(c,0xfffa5c26,2.4f,ribbon(21));draw(c,0xffffbb59,1.3f,ribbon(14));
        draw(c,0x55fffcd0,6,ribbon(-21));draw(c,0xffffedb8,2.4f,ribbon(-21));draw(c,0xffffdc9a,1.1f,ribbon(-14));
        ridge(c,r,0xff0d2029,1,23,0,190,180,227,260,274,335,287,429,313,516,321,596,269,716,235,1000,199);
        Path lake=new Path();lake.moveTo(0,257);lake.lineTo(0,450);lake.lineTo(1000,450);lake.lineTo(1000,285);lake.lineTo(583,277);lake.lineTo(515,310);lake.lineTo(384,325);lake.lineTo(268,288);lake.close();c.drawPath(lake,ink(0xff0b1a21));
        for(int j=0;j<100;j++){float x=530+r.nextFloat()*166;pine(c,x,348-(x-530)*.52f,r.nextFloat()*66,0xff0b1a21);}
        for(int i=-33;i<=33;i+=2)draw(c,0xff33383f,2.2f,ribbon(i));
        draw(c,0x68ff6527,7,ribbon(18));draw(c,0xffff662b,2.4f,ribbon(18));draw(c,0xffffc05d,1.2f,ribbon(11));draw(c,0xffffe2ab,2.3f,ribbon(-19));
        pine(c,307,290,78,0xff0d2029);pine(c,286,279,96,0xff0d2029);pine(c,597,299,73,0xff0d2029);
        c.drawPaint(fade(0,0,390,0,0xff07151d,0xf108161d,0xb607151d,0x0007151d));
        c.drawPaint(fade(527,0,846,0,0x0004111b,0xc80a141b,0xff08161e));
        c.drawPaint(fade(0,0,0,108,0xd30c1922,0x000b171e));c.drawPaint(fade(0,292,0,417,0x00071319,0xff08151d));
        if(night)c.drawColor(0x80030d1a);
    }
    static Drawable icon(int index,int initialColor,int size){return new Drawable(){
        private int color=initialColor;
        @Override public void setTint(int tint){
            if(color!=tint){color=tint;invalidateSelf();}
        }
        public void draw(Canvas c){Rect b=getBounds();c.save();c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);
            Paint p=ink(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.85f);
            switch(index){
            case 0: c.drawArc(2,4,22,24,154,232,false,p);c.drawLine(12,14,17,8,p);c.drawCircle(12,14,1.6f,ink(color));break;
            case 1: Studio.draw(c,color,1.85f,line(21,3,14,21,10,14,3,10,21,3));break;
            case 2: for(int j=0;j<5;j++){int h=new int[]{3,7,10,5,2}[j];c.drawLine(3+j*4.5f,12-h,3+j*4.5f,12+h,p);}break;
            case 3: Path phone=new Path();phone.moveTo(3,4);phone.quadTo(1,15,16,21);phone.quadTo(22,23,21,16);phone.lineTo(16,14);phone.lineTo(13,16);phone.lineTo(8,11);phone.lineTo(10,8);phone.lineTo(8,3);phone.close();c.drawPath(phone,p);break;
            case 4: for(int x:new int[]{3,14})for(int y:new int[]{3,14})c.drawRoundRect(x,y,x+7,y+7,2,2,p);break;
            case 5: for(int i=0;i<2;i++){int y=7+10*i,x=i==0?9:16;c.drawLine(3,y,x-3,y,p);c.drawLine(x+3,y,21,y,p);c.drawCircle(x,y,3,p);}break;
            case 6:c.drawCircle(10,10,6.7f,p);c.drawLine(15,15,21,21,p);break;
            case 7:Studio.draw(c,color,1.85f,line(3,11,12,3,21,11,21,21,15,21,15,15,9,15,9,21,3,21,3,11));break;
            case 8:c.drawRoundRect(2,7,22,21,2,2,p);Studio.draw(c,color,1.8f,line(8,7,8,3,16,3,16,7));c.drawLine(2,13,22,13,p);c.drawLine(12,12,12,15,p);break;
            case 9:
                    fill(c,color,4,11,10,1,14,1,20,11,14,9.5f,12,6,10,9.5f);
                    fill(c,color,0,20,3.5f,12.5f,7,16.5f,5,21,1,21);
                    fill(c,color,24,20,20.5f,12.5f,17,16.5f,19,21,23,21);
                    fill(c,color,5.5f,12.3f,11,13.8f,12,12.6f,13,13.8f,18.5f,12.3f,15,16,12,17.3f,9,16);
                    break;
            case 10:c.drawCircle(12,12,8,p);c.drawCircle(12,12,2,ink(color));for(int k=0;k<4;k++){c.drawLine(12,1,12,5,p);c.rotate(90,12,12);}break;
            case 11:case 12:if(index==11)c.scale(-1,1,12,12);fill(c,color,5,4,17,12,5,20);c.drawRoundRect(17,4,20,20,1,1,ink(color));break;
            case 13:fill(c,color,6,3,21,12,6,21);break;
            case 14:c.drawRoundRect(5,4,10,20,1,1,ink(color));c.drawRoundRect(14,4,19,20,1,1,ink(color));break;
            case 15:Studio.draw(c,color,1.7f,line(6,7,20,7));Studio.draw(c,color,1.7f,line(6,12,20,12));Studio.draw(c,color,1.7f,line(6,17,15,17));for(int j:new int[]{7,12,17})c.drawCircle(2,j,1,ink(color));break;
            }
            c.restore();
        }
        public int getIntrinsicWidth(){return size;}public int getIntrinsicHeight(){return size;}
        public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    };}
}
