package local.roaddeck;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Typeface;

/** One renderer per dial. Draw in a 40-unit band, with no per-frame bitmaps. */
final class GearArt {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    private final Path shape=new Path();
    private final Rect bounds=new Rect();
    private final Typeface condensed=Typeface.create("sans-serif-condensed",Typeface.BOLD);
    private static final int WHITE=0xfff7fbff;
    private Paint fill(int color){
        p.setColor(color);p.setStyle(Paint.Style.FILL);return p;
    }
    private Paint stroke(int color,float width){
        p.setStyle(Paint.Style.STROKE);p.setColor(color);p.setStrokeWidth(width);return p;
    }
    private void label(Canvas c,String text,float l,float r,float mid,float size,int color,float skew){
        p.setTextSkewX(skew);p.setTextSize(size);
        float length=p.measureText(text);
        if(length>r-l)p.setTextSize(size*(r-l)/length);
        p.getTextBounds(text,0,text.length(),bounds);
        c.drawText(text,(l+r)/2-bounds.exactCenterX(),mid-bounds.exactCenterY(),fill(color));
    }
    private void slash(Canvas c,float x,float t,float b,float width,float lean,int color){
        shape.rewind();shape.moveTo(x,t);shape.rLineTo(width,0);shape.rLineTo(-lean,b-t);
        shape.rLineTo(-width,0);shape.close();c.drawPath(shape,fill(color));
    }
    void draw(Canvas c,int theme,DriveMode mode,float left,float top,float width,float height,
              Typeface face,boolean light,float offset){
        if(DriveMode.dashboard(mode)==null||width<=0||height<=0)return;
        int save=c.save();
        c.clipRect(left,top,left+width,top+height);
        float scale=Math.min(height/40f,width/88f);
        float w=Math.min(width/scale,mode.name().length()==1?80:148);
        c.translate(left+(width-w*scale)/2,top+(height-40*scale)/2);
        c.scale(scale,scale);
        String name=mode.name();
        int color=mode.color;
        int bright=mode==DriveMode.SPORT?0xffff565e:color;
        float y=20+40*offset;
        p.setTypeface(theme==Palette.EVA||theme==Palette.SPORT?condensed:face);
        p.setFakeBoldText(theme==Palette.DOOM||theme==Palette.THUNDER);
        switch(theme){
            case Palette.SPORT:
                // KTM: paired racing stripes and a forward-raked number plate.
                slash(c,10,3,37,4,9,0xffff671b);
                slash(c,17,3,37,3,9,WHITE);
                slash(c,23,3,37,w-24,9,color);
                label(c,name,22,w-11,y,27,mode==DriveMode.SPORT?WHITE:0xff130f0b,-.16f);
                break;
            case Palette.RUSH:
                // Staggered speed traces converge into the italic wordmark.
                slash(c,10,10,13,13,2,Palette.alpha(bright,155));
                slash(c,2,18,22,18,2,bright);
                slash(c,6,27,30,11,2,Palette.alpha(bright,190));
                slash(c,19,34,36,w-24,1,bright);
                label(c,name,26,w-4,y-1,26,WHITE,-.21f);
                break;
            case Palette.EVA:
                // Asymmetric instrument bezel and a short caution strip.
                shape.rewind();shape.moveTo(2,11);shape.lineTo(11,2);shape.lineTo(w-2,2);
                shape.lineTo(w-2,29);shape.lineTo(w-11,38);shape.lineTo(2,38);shape.close();
                c.drawPath(shape,fill(0xff221631));c.drawPath(shape,stroke(bright,2));
                for(int i=0;i<3;i++)slash(c,10,12+7*i,16+7*i,8,3,0xffd2fc67);
                label(c,name,21,w-8,y,25,bright,0);
                break;
            case Palette.MIST:
                int enamel=mode==DriveMode.SPORT?0xffff6956:bright;
                c.drawRoundRect(1,3,w-1,37,10,10,fill(0xe6211c18));
                c.drawRoundRect(1,3,w-1,37,10,10,stroke(Palette.alpha(enamel,135),1.2f));
                slash(c,15,13,27,4,5,enamel);
                slash(c,22,13,27,4,5,enamel);
                label(c,name,30,w-8,y,21,enamel,0);
                break;
            case Palette.DOOM:
                // Recessed metal plate with two pinned ends and an illuminated lower seam.
                shape.rewind();shape.moveTo(2,9);shape.lineTo(9,2);shape.lineTo(w-9,2);
                shape.lineTo(w-2,9);shape.lineTo(w-2,31);shape.lineTo(w-9,38);
                shape.lineTo(9,38);shape.lineTo(2,31);shape.close();
                c.drawPath(shape,fill(0xff0b191a));c.drawPath(shape,stroke(0xff78928e,2));
                c.drawCircle(9,20,2.3f,fill(0xffaec1bb));c.drawCircle(w-9,20,2.3f,p);
                c.drawRect(17,35,w-17,39,fill(bright));
                label(c,name,15,w-15,y-1,25,bright,0);
                break;
            case Palette.DUSK:
                // Sunset cut by the horizon, followed by the rounded dial lettering.
                c.drawArc(3,9,27,33,180,180,true,fill(bright));
                c.drawRect(2,23,28,25,fill(0xffffb985));c.drawRect(7,28,23,30,p);
                label(c,name,32,w-1,y,25,0xffffeee1,0);
                break;
            case Palette.THUNDER:
                // Gold lightning, with the lower tip tucked under the leading letter.
                shape.rewind();shape.moveTo(12,3);shape.lineTo(24,3);shape.lineTo(14,16);
                shape.lineTo(21,16);shape.lineTo(3,38);shape.lineTo(9,22);
                shape.lineTo(1,22);shape.close();c.drawPath(shape,fill(0xfff8ca62));
                if(name.length()>4){p.setTypeface(condensed);p.setFakeBoldText(false);}
                label(c,name,24,w-2,y+1,25,bright,-.10f);
                break;
            case Palette.WING:
                // SU7: an adaptive capsule with a single status lamp.
                int tint=light?0xff103142:0xffecf9ff;
                c.drawRoundRect(1,1,w-1,39,19,19,fill(light?0xffe2edf1:0xff122633));
                c.drawRoundRect(1,1,w-1,39,19,19,stroke(light?0xffb6cfd7:0xff325165,1.5f));
                c.drawCircle(18,20,8,fill(Palette.mix(0xff102736,color,.32f)));
                c.drawCircle(18,20,5.7f,fill(color));
                label(c,name,30,w-11,y,23,tint,0);
                break;
            default:
                label(c,name,4,w-4,y,24,bright,0);
        }
        c.restoreToCount(save);
    }
}
