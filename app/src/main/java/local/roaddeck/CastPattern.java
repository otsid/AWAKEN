package local.roaddeck;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

/** Draw directly on the encoder surface. No phone window, rider data or remote input. */
final class CastPattern {
    private static final int INK=0xff0b1018,WHITE=0xfff5f8fc,MINT=0xff56edc6;
    private static final int[] BARS={0xffe8e8e8,0xffe8e81b,0xff17e8e8,0xff17df37,
        0xffe018df,0xffe82626,0xff2145e8,0xff161820};
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    long sent;
    private void text(Canvas c,String value,float x,float y,int size,int color){
        p.setColor(color);p.setTextSize(size);
        c.drawText(value,x,y,p);
    }
    void draw(Canvas c,PxcWire.Profile profile){
        int h=profile.height;
        c.drawColor(INK);
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        text(c,"AWAKEN",44,64,32,WHITE);
        text(c,"VIDEO TEST",221,64,24,MINT);
        p.setTypeface(Typeface.MONOSPACE);
        text(c,CastSize.WIDTH+" × "+h+"  /  "+profile.fps+" FPS",644,63,26,WHITE);

        // The outer border shows cropping. The circular target reveals aspect ratio errors.
        float center=(92+h-170)/2f,radius=(h-262)*.39f;
        for(int i=0;i<BARS.length;i++){
            p.setColor(BARS[i]);
            c.drawRect(40+118*i,92,40+118*(i+1),h-170,p);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setColor(INK);p.setStrokeWidth(10);
        c.drawCircle(512,center,radius,p);
        p.setColor(WHITE);p.setStrokeWidth(4);
        c.drawCircle(512,center,radius,p);
        c.drawRect(8,8,1016,h-8,p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(INK);c.drawCircle(512,center,23,p);
        p.setColor(WHITE);c.drawCircle(512,center,8,p);

        // A round trip takes four seconds at the profile rate. Advance only on successful sends.
        float x=CastSize.patternX(sent,profile.fps);
        p.setColor(0xff243748);c.drawRoundRect(40,h-133,984,h-113,10,10,p);
        p.setColor(MINT);c.drawRoundRect(40,h-133,x,h-113,10,10,p);
        p.setColor(WHITE);c.drawCircle(x,h-123,22,p);
        text(c,"FRAME",42,h-44,25,MINT);
        text(c,Long.toString(sent+1),154,h-42,54,WHITE);
        text(c,"H.264  /  TEST ONLY",660,h-44,24,WHITE);
    }
}
