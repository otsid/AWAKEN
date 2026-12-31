package local.roaddeck;

import android.graphics.*;
import java.util.Random;
import static local.roaddeck.Palette.*;
import static local.roaddeck.Studio.*;

/** Decorative horizon only. No location, map tiles or invented route instructions. */
final class NavScene {
    private final Random random=new Random(19);
    private final Canvas c;
    private final Palette p;
    private final float aspect;
    private final int hot;
    private NavScene(Canvas canvas,Palette theme,float ratio){
        c=canvas;p=theme;aspect=ratio;hot=p.settingsAccent();
    }
    static void paint(Canvas c,Palette p,int width,int height,float corner){
        if(width<=0||height<=0)return;
        c.save();
        Path edge=new Path();edge.addRoundRect(0,0,width,height,corner,corner,Path.Direction.CW);
        c.clipPath(edge);
        c.scale(width/600f,height/320f);
        NavScene scene=new NavScene(c,p,600f*height/(320f*width));
        scene.compose();
        c.restore();
    }
    private void disk(float x,float y,float radius,Paint brush){
        c.save();c.scale(aspect,1,x,y);c.drawCircle(x,y,radius,brush);c.restore();
    }
    private void halo(float x,float y,float r,int color){
        Paint brush=ink(color);
        brush.setShader(new RadialGradient(x,y,r,color,alpha(color,0),Shader.TileMode.CLAMP));
        disk(x,y,r,brush);
    }
    private void ring(float x,float y,float r,float w,int color){
        Paint line=ink(color);line.setStyle(Paint.Style.STROKE);line.setStrokeWidth(w);
        disk(x,y,r,line);
    }
    private void peaks(int color,float height,float noise,float trees){
        Path path=new Path();path.moveTo(-4,340);float drift=0;
        for(int x=-4;x<=604;x+=2){
            drift=drift*.73f+(random.nextFloat()-.5f)*noise;
            float y=height+(float)(18*Math.sin(.018*x+height)+7*Math.sin(.052*x+height)
                +10*Math.sin(.039*x-height)+12*Math.cos(.009*x))+drift;
            path.lineTo(x,y);
            if(trees>0&&random.nextFloat()>.42f)pine(c,x,y+4,trees*(.2f+random.nextFloat()*.8f),color);
        }
        path.lineTo(604,340);c.drawPath(path,ink(color));
    }
    private void stars(int count,int color){
        for(int i=0;i<count;i++){
            float x=random.nextInt(600),y=random.nextInt(170);
            disk(x,y,.45f+random.nextFloat()*.95f,ink(alpha(color,random.nextInt(145)+36)));
        }
    }
    private void mist(){
        c.drawPaint(fade(0,0,0,305,0xffdfd0be,0xfff8ecd9,0xffc9a888));
        halo(456,92,119,0xfffff9de);
        disk(456,92,43,fade(0,49,0,135,0xffca885d,0xffe5b387));
        for(int i=0;i<17;i++){
            float x=305+random.nextInt(315),y=57+random.nextInt(100);
            fill(c,0x55fffaf0,x,y,x+25,y-2,x+125,y,x+27,y+1);
        }
        peaks(0xffceb6a0,155,4,0);
        peaks(0xffbca18b,187,3,7);
        c.drawPaint(fade(0,152,0,221,0x00faf1dd,0xd8faf1dd));
        peaks(0xff957765,226,4,19);
        c.drawPaint(fade(0,199,0,257,0x00ebddcb,0xe2ebddcb));
        peaks(0xff755e51,278,3,34);
        for(int i=0;i<42;i++){
            float x=500+random.nextInt(110);
            pine(c,x,340,18+(x-500)*.5f+random.nextFloat()*67,0xff493f36);
        }
        for(int i=0;i<5;i++){
            float x=314+i*16,y=82-i*6+random.nextInt(18),s=i==2?9:5;
            Path bird=new Path();bird.moveTo(x-s,y);bird.quadTo(x-2,y,x,y+3);bird.quadTo(x+2,y-1,x+s,y-2);
            draw(c,0x99684b3a,1.3f,bird);
        }
        c.drawPaint(fade(96,0,423,0,0xfff0e7da,0xf4f0e7da,0x00f0e7da));
    }
    private void dusk(){
        c.drawPaint(fade(0,0,0,230,0xff231b3c,0xff774365,0xffdd7660,0xffffc382));
        stars(65,0xffffe3bd);halo(457,154,134,0xafffaa58);
        disk(457,154,59,fade(0,96,0,205,0xffffdeb0,0xfffe8447));
        for(int i=0;i<7;i++)c.drawRect(380,147+i*8,525,148+i*8+i*.48f,ink(0xffdf7356));
        peaks(0xff633247,202,4,0);
        c.drawRect(0,208,600,320,fade(0,207,0,320,0xffd87868,0xff643452,0xff211932));
        for(int i=0;i<150;i++){
            float y=208+random.nextFloat()*113,x=451+(random.nextFloat()-.5f)*(y-134);
            c.drawLine(x,y,x+random.nextFloat()*21,y,ink(alpha(0xffffca83,(int)(125-(y-208)*.77))));
        }
        fill(c,0xff291e32,0,120,322,203,420,242,326,249,408,293,512,320,0,320);
        fill(c,0xff171423,600,184,556,211,498,225,583,232,538,258,488,283,466,320,600,320);
        for(int i=0;i<19;i++){float x=540+random.nextInt(64);pine(c,x,284,20+(x-540)*.9f+random.nextInt(58),0xff171423);}
    }
    private void rush(){
        c.drawPaint(fade(0,0,0,270,0xff100d29,0xff422178,0xffce53db,0xff0f122f));
        halo(423,156,139,0xffea63ff);stars(72,0xffc8ecff);
        for(int i=0;i<2;i++)for(int x=216;x<612;){
            int w=7+random.nextInt(23),h=20+random.nextInt(24)+(int)(Math.abs(x-426)*random.nextFloat()*.74f);
            int y=190-h;
            c.drawRect(x,y,x+w,209,ink(i==0?0xff442361:0xff181331));
            c.drawRect(x,y,x+1,185,ink(0xa9e78dfa));
            if(h>83)c.drawLine(x+w*.5f,y,x+w*.5f,y-16,ink(0xffdb9cff));
            for(int j=y+5;j<183;j+=5)if(random.nextBoolean())
                c.drawRect(x+2,j,x+w*.78f,j+1.6f,ink(random.nextBoolean()?0x92ff89e2:0x7474dfff));
            x+=w+1;
        }
        fill(c,0xff100b24,0,190,600,190,600,320,0,320);
        for(int i=0;i<35;i++){
            float x=75+random.nextFloat()*760;
            if(Math.abs(x-435)<67)continue;
            Path lane=new Path();lane.moveTo(427,185);lane.cubicTo(330,215,570,215,x,332);
            int tint=i%4==0?0xff56eaff:i%3==0?hot:0xffe442ff;
            draw(c,alpha(tint,32),11,lane);draw(c,alpha(tint,95+random.nextInt(150)),.7f+random.nextFloat()*3,lane);
        }
    }
    private void track(){
        c.drawColor(0xff15181d);
        fill(c,hot,396,0,600,0,600,114,276,185);
        for(int i=0;i<4;i++)fill(c,0x990d0e11,411+i*42,0,426+i*42,0,319+i*42,151,303+i*42,151);
        fill(c,0xff20242b,208,103,405,80,447,113,557,68,600,108,600,250,174,240);
        for(int i=0;i<7;i++){
            float y=124+i*5;
            c.drawLine(268,y+32,600,y-22,ink(0x77938e85));
        }
        Path bend=new Path();bend.moveTo(242,170);bend.cubicTo(619,99,747,135,260,361);
        draw(c,0xff0e1013,119,bend);draw(c,hot,111,bend);draw(c,0xffe8e2d8,88,bend);
        draw(c,0xff2d3037,79,bend);
        for(int i=0;i<11;i++){
            float x=484-i*18,y=266+i*9.2f;
            fill(c,0xffe8e2d8,x,y,x+10,y-5,x+15,y+6,x+5,y+11);
        }
        for(int i=0;i<3;i++){
            float x=372+i*51,y=76-i*6;
            draw(c,0xff121316,9,line(x,y-17,x+22,y,x,y+17));
        }
    }
    private void eva(){
        c.drawPaint(fade(0,0,0,300,0xff201836,0xff503181,0xff161225));
        halo(449,126,141,0x826c39ff);
        for(int row=0;row<7;row++)for(int j=0;j<7;j++){
            float x=308+j*54+(row%2)*27,y=row*46.8f;
            Path tile=new Path();
            for(int i=0;i<6;i++){
                float u=x+(float)Math.sin(Math.PI*i/3)*30,v=y+30*(float)Math.cos(Math.PI*i/3);
                if(i==0)tile.moveTo(u,v);else tile.lineTo(u,v);
            }
            tile.close();draw(c,0x49b49bff,1.35f,tile);
        }
        ring(456,143,110,1.3f,alpha(hot,160));ring(456,143,101,5,0x68ac88ff);
        disk(456,143,86,fade(0,57,0,227,0xffc1a3ff,0xff744db5));
        Paint type=ink(0xff281c47);type.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
        type.setTextSkewX(-.16f);type.setTextSize(113);type.setTextAlign(Paint.Align.CENTER);
        c.save();c.scale(aspect,1,456,143);c.drawText("01",451,182,type);c.restore();
        fill(c,0xff1b172a,150,265,350,227,461,241,600,172,600,320,138,320);
        for(int i=0;i<15;i++){float x=303+i*22;fill(c,hot,x,296,x+11,296,x+21,274,x+10,274);}
        draw(c,0xffef8138,3,line(283,241,393,241,423,260,600,260));
    }
    private void doom(){
        c.drawPaint(fade(0,0,0,320,0xff041c1e,0xff0c4039,0xff031412));
        stars(90,hot);halo(448,146,140,alpha(hot,159));
        for(int i=0;i<7;i++)ring(448,146,77+i*8,i==4?3:1.2f,alpha(hot,214-i*18));
        disk(448,146,76,fade(0,70,0,224,0xff081518,0xff0c3028));
        c.save();c.scale(aspect,1,448,146);
        for(int i=0;i<60;i++){
            c.rotate(6,448,146);c.drawLine(448,21,448,i%5==0?38:27,ink(hot));
        }
        for(int i=0;i<6;i++){
            draw(c,alpha(hot,185),1.3f,line(448,47,534,196,362,196,448,47));c.rotate(60,448,146);
        }
        fill(c,hot,448,95,463,133,491,147,463,158,448,196,433,158,405,147,433,133);
        fill(c,0xff0e322b,448,119,455,146,448,171,441,146);
        c.restore();
        peaks(0xff082321,270,5,35);peaks(0xff031313,312,6,54);
    }
    private void thunder(){
        c.drawPaint(fade(0,0,0,320,0xff151314,0xff675139,0xff151213));
        halo(473,162,144,0x8bffbc36);stars(70,hot);
        for(int i=0;i<6;i++){
            float x=400+random.nextInt(155),y=-8;
            Path bolt=new Path();bolt.moveTo(x,y);
            for(int j=0;j<23;j++){
                x+=random.nextFloat()*33-19;y+=11;
                bolt.lineTo(x,y);
            }
            draw(c,alpha(hot,48),7,bolt);draw(c,alpha(hot,140),1.2f,bolt);
        }
        Path fork=line(536,-5,436,104,471,98,398,187,434,177,359,297);
        for(int i=1;i<=6;i++)draw(c,alpha(hot,26),i*6,fork);
        draw(c,hot,6,fork);draw(c,0xfffff8d6,2.6f,fork);
        peaks(0xff382b20,265,11,0);peaks(0xff141315,300,9,0);
    }
    private void compose(){
        if(p.id==MIST){mist();return;}
        switch(p.id){
            case SPORT:track();break;
            case EVA:eva();break;
            case DOOM:doom();break;
            case WING:
                c.drawColor(p.base);halo(442,314,243,0xbf007ab8);
                for(int i=0;i<36;i++){
                    Path wave=new Path();wave.moveTo(0,180+i*3);
                    wave.cubicTo(292,112+i*5,386,387-i*2,620,111+i*3);
                    draw(c,alpha(hot,80),1,wave);
                }
                break;
            case THUNDER:thunder();break;
            case RUSH:rush();break;
            default:dusk();
        }
        c.drawPaint(fade(0,0,390,0,p.base,alpha(p.base,247),alpha(p.base,199),alpha(p.base,0)));
    }
}
