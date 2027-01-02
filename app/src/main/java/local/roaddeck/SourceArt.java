package local.roaddeck;

import android.graphics.*;

/** Geometric artwork for the redistributable build. Coordinates are in design pixels. */
final class SourceArt {
    private SourceArt(){}
    static Bitmap render(String style,float t){
        if(style.endsWith("frame.png"))return frame();
        boolean mist=style.contains("mist"),gold=style.contains("thunder"),violet=style.contains("eva");
        boolean trail=style.contains("trail"),mountain=mist||style.contains("ridge")||style.contains("pass");
        int w=mist?480:violet?448:704,h=mist?528:violet?448:mountain?352:gold?525:418;
        boolean gauge=style.equals("mist/mountains.webp");
        if(gauge){w=700;h=600;}
        if(style.equals("mist/sleeve.webp"))w=h=320;
        Bitmap out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(out);
        canvas.scale(w/800f,h/600f);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        if(mountain){
            int sky=mist?0xfff4f0e9:0xff18354b;
            p.setShader(new LinearGradient(0,0,0,600,sky,mist?0xffd0ad86:0xff639897,Shader.TileMode.CLAMP));
            canvas.drawPaint(p);p.setShader(null);
            p.setColor(mist?0xfffffaf1:0xffd1f3ed);
            canvas.drawCircle(500,212-46*t,91,p);
            for(int row=0;row<6;row++){
                Path ridge=new Path();ridge.moveTo(0,600);
                for(int i=0;i<=100;i++){
                    double x=i*.07+row*2.7+t*.08*(row+1);
                    float y=(float)(293+row*46+57*Math.sin(x)+25*Math.cos(2.9*x)+6*Math.sin(x*8));
                    ridge.lineTo(8*i,y);
                }
                ridge.lineTo(800,600);ridge.close();
                p.setColor(Color.argb(75+row*26,mist?93:14,mist?64:45,mist?48:51));
                canvas.drawPath(ridge,p);
            }
            if(gauge){
                // The speed and trip readouts use light ink on this surface.
                p.setShader(new LinearGradient(0,0,0,600,0xe2211e1b,0xbd211e1b,Shader.TileMode.CLAMP));
                canvas.drawPaint(p);
            }
            return out;
        }
        int accent=gold?0xffffbf54:violet?0xffb69aff:0xff8efac5;
        if(!violet&&!trail)canvas.drawColor(gold?0xff100e0b:0xff051312);
        canvas.translate(400,275);
        p.setShader(new RadialGradient(0,0,290,Palette.alpha(accent,80),0,Shader.TileMode.CLAMP));
        canvas.drawCircle(0,0,290,p);p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        for(int i=0;i<24;i++){
            float r=110+6*i;
            p.setColor(Palette.alpha(accent,i%6==0?200:65));
            p.setStrokeWidth(i%6==0?3:1);
            canvas.drawArc(-r,-r,r,r,i*21+(i%2==0?1:-1)*360*t,50+i*5,false,p);
        }
        p.setColor(accent);p.setStyle(Paint.Style.FILL);
        Path mark=new Path();
        if(gold){
            mark.moveTo(91,-184);mark.lineTo(-113,18);mark.lineTo(-18,18);
            mark.lineTo(-76,175);mark.lineTo(117,-48);mark.lineTo(24,-48);
        }else{
            mark.moveTo(0,-145);mark.lineTo(130,92);mark.lineTo(69,92);
            mark.lineTo(0,-39);mark.lineTo(-68,92);mark.lineTo(-130,92);
        }
        mark.close();canvas.drawPath(mark,p);
        return out;
    }
    private static Bitmap frame(){
        Bitmap out=Bitmap.createBitmap(1584,720,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(out);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xfff4f0e9);c.drawRect(0,0,929,720,p);
        p.setColor(0xfffdfbf7);c.drawRoundRect(995,504,1535,639,18,18,p);
        p.setColor(0xff211e1b);c.drawRoundRect(1368,27,1534,85,29,29,p);
        p.setTextAlign(Paint.Align.CENTER);p.setTextSize(23);p.setColor(Color.WHITE);
        c.drawText("控制中心",1451,64,p);
        p.setColor(0xfffffdf8);c.drawRoundRect(1285,27,1356,85,29,29,p);
        p.setColor(0xff211e1b);p.setStrokeWidth(3);
        for(int i=0;i<4;i++){
            c.drawLine(1305,41,1315,41,p);c.drawLine(1305,41,1305,51,p);
            c.rotate(90,1320,56);
        }
        String[] titles={"搜索目的地","家","公司"};
        for(int i=0;i<3;i++){
            float x=i==0?193:570+(i-1)*166, width=i==0?360:155;
            p.setColor(0xffe6ddd1);c.drawRoundRect(x,611,x+width,694,25,25,p);
            p.setColor(0xff332823);c.drawText(titles[i],x+width/2,661,p);
        }
        for(int i=0;i<5;i++){
            int x=196+139*i;
            p.setColor(0xfffffdf8);c.drawRoundRect(x,430,x+132,585,17,17,p);
        }
        return out;
    }
}
