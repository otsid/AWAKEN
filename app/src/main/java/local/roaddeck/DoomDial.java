package local.roaddeck;

import android.app.Dialog;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.os.SystemClock;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import java.io.IOException;
import java.io.InputStream;

/** Doom uses the same live reading and interpolated fraction as the other landscape dials. */
final class DoomDial {
    static final class Playback {
        final View target;
        final DoomMotion motion=new DoomMotion();
        Playback(View view){target=view;}
    }
    private static final float W=2128,H=592;
    private static final String[] LABELS={"0","20","40","60","80","100","120","140","160"};
    private static final Shader.TileMode CLAMP=Shader.TileMode.CLAMP;
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final RectF bounds=new RectF();
    private final Path path=new Path(),number=new Path(),crest=new Path(),eyes=new Path();
    private final Path[] digits=new Path[10];
    private final Shader shade=new LinearGradient(0,0,W,0,
        new int[]{0xff030e0e,0xff030e0e,0xe0030e0e,0x0a030e0e,0x00030e0e,0x1a030e0e},
        new float[]{0,.26f,.34f,.43f,.7f,1},CLAMP);
    private final Shader homeShade=new LinearGradient(664,0,1050,0,
        new int[]{0xff030d0e,0xda030d0e,0x00030d0e},new float[]{0,.46f,1},CLAMP);
    private final Shader fade=new LinearGradient(0,0,0,H,
        new int[]{0x24030e0e,0x00030e0e,0x00030e0e,0xf8030e0e},new float[]{0,.14f,.70f,1},CLAMP);
    private final Shader mist=new RadialGradient(314,283,540,0x2932f29c,0x0000d69d,CLAMP);
    private final Shader frost=new LinearGradient(0,0,0,245,
        new int[]{0xffffffff,0xfff1fff9,0xffd9f8ee,0xffbbfbe3,0xff77edbf},
        new float[]{0,.52f,.53f,.91f,1},CLAMP);
    private final Shader glow=new RadialGradient(0,0,54,0x9965ffb4,0x0065ffb4,CLAMP);
    private Bitmap armor;
    private int lastSpeed=Integer.MIN_VALUE;
    private float advance;

    private static void polygon(Path out,int... xy){
        out.moveTo(xy[0],xy[1]);
        for(int i=2;i<xy.length;i+=2)out.lineTo(xy[i],xy[i+1]);
        out.close();
    }
    DoomDial(){
        polygon(crest,0,-31,24,-16,34,15,16,7,14,-9,0,-19,-14,-9,-16,7,-34,15,-24,-16);
        polygon(crest,-24,17,-14,14,0,24,14,14,24,17,0,32);
        polygon(eyes,-14,-3,-2,2,-4,7,-12,4);
        polygon(eyes,14,-3,2,2,4,7,12,4);
        polygon(eyes,-4,12,0,7,4,12,0,18);

        // Bevels and counters share a 245-unit cap height. Only the assembled number changes.
        for(int i=0;i<digits.length;i++)digits[i]=new Path();
        polygon(digits[0],40,0,154,0,194,40,194,205,154,245,40,245,0,205,0,40);
        polygon(digits[0],63,40,131,40,146,55,146,190,131,205,63,205,48,190,48,55);
        polygon(digits[1],0,44,52,0,100,0,100,245,52,245,52,53,0,93);
        polygon(digits[2],0,40,40,0,154,0,194,40,194,104,156,142,62,142,48,156,48,205,194,205,180,245,0,245,0,140,38,102,132,102,146,88,146,54,132,40,62,40,48,54,48,72,0,72);
        polygon(digits[3],14,0,155,0,193,38,193,91,167,117,196,146,196,207,158,245,14,245,0,205,134,205,148,191,148,152,133,137,46,137,46,97,132,97,145,84,145,54,131,40,0,40);
        polygon(digits[4],105,0,163,0,163,144,199,144,199,184,163,184,163,245,115,245,115,184,0,184,0,142);
        polygon(digits[4],115,57,115,144,51,144);
        polygon(digits[5],0,0,193,0,179,40,48,40,48,97,155,97,194,136,194,206,155,245,14,245,0,205,132,205,146,191,146,151,132,137,0,137);
        polygon(digits[6],49,0,193,0,178,38,62,38,48,52,48,89,65,74,154,74,191,110,191,207,153,245,39,245,0,206,0,49);
        polygon(digits[6],48,129,48,190,63,205,130,205,144,191,144,128,130,114,63,114);
        polygon(digits[7],0,0,194,0,194,40,92,245,38,245,142,40,0,40);
        polygon(digits[8],41,0,157,0,195,38,195,91,169,117,198,146,198,208,160,245,37,245,0,208,0,146,29,117,3,91,3,38);
        polygon(digits[8],62,40,49,53,49,83,63,97,135,97,149,83,149,53,136,40);
        polygon(digits[8],62,137,47,152,47,190,62,205,136,205,151,190,151,152,136,137);
        Matrix turn=new Matrix();
        turn.setRotate(180,95.5f,122.5f);
        digits[6].transform(turn,digits[9]);
    }
    void clear(){armor=null;}
    private void paint(int color){
        ink.setShader(null);ink.setStyle(Paint.Style.FILL);ink.setColor(color);
    }
    private void stroke(int color,float width){
        paint(color);ink.setStrokeWidth(width);ink.setStyle(Paint.Style.STROKE);
    }
    private void label(Canvas c,String text,float x,float y,float size,float max,int color){
        paint(color);ink.setTypeface(ThemeType.face(Palette.DOOM,1));
        ink.setTextAlign(Paint.Align.CENTER);ink.setTextSize(size);
        float width=ink.measureText(text);
        if(width>max)ink.setTextSize(size*max/width);
        c.drawText(text,x,y-(ink.ascent()+ink.descent())*.5f,ink);
    }
    private void background(Main a,Canvas c,float aspect,Palette p,Playback shot,boolean home){
        c.drawColor(p.base);
        Bitmap frame=shot==null?null:a.skins.doomClip.nearest(shot.motion.index(),shot.target);
        if(frame==null&&armor==null)armor=SourceArt.render("doom",0);
        if(frame==null)frame=armor;
        if(frame!=null){
            float left=home?664:536;
            float height=Math.max(H+2,(W-left)*aspect*frame.getHeight()/frame.getWidth());
            float depth=a.motion.depth();
            bounds.set(left-(W-left)*.03f*depth,-2-height*.015f*depth,W,height-2+height*.015f*depth);
            paint(Color.WHITE);c.drawBitmap(frame,null,bounds,ink);
            if(shot!=null&&shot.motion.restAlpha()>0){
                Bitmap still=a.skins.doomClip.first();
                if(still!=null){
                    ink.setAlpha(shot.motion.restAlpha());
                    c.drawBitmap(still,null,bounds,ink);
                }
            }
        }
        paint(Color.WHITE);ink.setShader(home?homeShade:shade);c.drawRect(0,0,W,H,ink);
        ink.setShader(fade);c.drawRect(0,0,W,H,ink);
        ink.setShader(mist);c.drawRect(0,0,860,H,ink);
        stroke(0x08abffd6,1);
        for(int i=0;i<37;i++){
            float x=-336+26*i;c.drawLine(x,H,x+365,0,ink);
        }
        for(int i=0;i<95;i++){
            int x=434+i*433%590,y=24+i*109%476;
            if(x<714&&y<387)continue;
            paint(Palette.alpha(p.accent,36+33*(i%5)));
            c.drawCircle(x,y,i%5==0?2.1f:1.2f,ink);
        }
    }
    private void corner(Canvas c,int color){
        path.rewind();path.moveTo(1,190);path.lineTo(1,24);path.lineTo(24,1);path.lineTo(284,1);
        stroke(0xff51bf94,2);c.drawPath(path,ink);
        path.rewind();path.moveTo(2,89);path.lineTo(2,24);path.lineTo(24,2);path.lineTo(100,2);
        stroke(color,4);c.drawPath(path,ink);
    }
    private void heading(Canvas c,Palette p){
        c.save();c.translate(76,60);
        paint(p.accent);c.drawPath(crest,ink);
        paint(0xffc4ffe5);c.drawPath(eyes,ink);c.restore();
        ink.setLetterSpacing(.18f);
        label(c,"DOOM",204,63,41,160,p.accent);
        ink.setLetterSpacing(0);
        stroke(0xff507f72,2);c.drawLine(306,61,351,61,ink);
        label(c,"幽 焰",417,60,30,90,p.muted);
    }
    private void reading(Canvas c,int speed,float aspect,Palette p){
        if(lastSpeed!=speed){
            number.rewind();number.setFillType(Path.FillType.EVEN_ODD);
            if(speed<0){
                number.addRect(0,103,192,143,Path.Direction.CW);advance=192;
            }else{
                String value=Integer.toString(speed);advance=0;
                for(int i=0;i<value.length();i++){
                    int d=value.charAt(i)-'0';
                    number.addPath(digits[d],advance,0);
                    advance+=DialTextFit.doomAdvance(d);
                }
                advance-=20;
            }
            lastSpeed=speed;
        }
        float sx=DialTextFit.doomScale(advance,aspect);
        float left=306-advance*sx/2;
        c.save();c.translate(left,130);c.skew(-.1763f,0);c.scale(sx,1);
        ink.setStrokeJoin(Paint.Join.ROUND);
        stroke(0x0c25ff92,31);c.drawPath(number,ink);
        stroke(0x1425ff92,15);c.drawPath(number,ink);
        c.save();c.translate(0,6);paint(0xff074b3f);c.drawPath(number,ink);c.restore();
        paint(Color.WHITE);ink.setShader(frost);c.drawPath(number,ink);
        stroke(0xffd6fff1,1.2f);c.drawPath(number,ink);
        c.restore();
        ink.setTextSkewX(-.1763f);
        label(c,"km/h",left+advance*sx+79,337,57,154,p.accent);
        ink.setTextSkewX(0);
    }
    private void ruler(Canvas c,boolean valid,float part,Palette p){
        final float start=73,span=746;
        float edge=start+part*span;
        for(int i=0;i<48;i++){
            float x=start-6+span*i/48;
            path.rewind();path.moveTo(x,485);path.lineTo(x+12,456);
            path.lineTo(x+23,456);path.lineTo(x+11,485);path.close();
            boolean lit=valid&&(i+.5f)/48<=part;
            if(lit){
                stroke(Palette.alpha(p.accent,50),7);c.drawPath(path,ink);
                paint(Palette.mix(0xff087f5a,p.accent,.36f+.64f*(i+.5f)/(48*part)));
            }else paint(0xff28453f);
            c.drawPath(path,ink);
        }
        if(valid){
            c.save();c.translate(edge,470);
            paint(Color.WHITE);ink.setShader(glow);c.drawCircle(0,0,54,ink);c.restore();
            stroke(p.accent,11);c.drawLine(edge-6,493,edge+12,447,ink);
            stroke(0xffedfff7,4);c.drawLine(edge-6,493,edge+12,447,ink);
            path.rewind();path.moveTo(edge+4,432);path.lineTo(edge+25,432);path.lineTo(edge+10,445);path.close();
            paint(p.accent);c.drawPath(path,ink);
        }
        stroke(0xff426e5c,1.5f);c.drawLine(start-6,501,start+span+3,501,ink);
        for(int i=0;i<=32;i++){
            float x=start+span*i/32;
            boolean major=i%4==0,lit=valid&&x<=edge;
            stroke(lit?p.accent:0xff86a9a1,major?2:1);
            c.drawLine(x,501,x,major?514:507,ink);
            if(major)label(c,LABELS[i/4],x,543,29,76,lit?0xfff1fcfa:p.muted);
        }
    }
    void draw(Main a,Canvas c,float w,float h,int speed,float part,Palette p,Playback shot){
        draw(a,c,w,h,speed,part,p,shot,0);
    }
    void draw(Main a,Canvas c,float w,float h,int speed,float part,Palette p,Playback shot,float clearance){
        if(w<=0||h<=0)return;
        // Keep the portrait and type legible when a navigation cue takes the right column.
        float height=Math.min(h,w/2.5f);
        float aspect=(w/W)/(height/H);
        c.save();c.translate(0,(h-height)/2);c.scale(w/W,height/H);c.clipRect(0,0,W,H);
        background(a,c,aspect,p,shot,false);
        corner(c,p.accent);
        c.save();c.rotate(180,W/2,H/2);corner(c,p.accent);c.restore();
        heading(c,p);
        // The first numeral and ruler tick already leave about 50 design units.
        c.translate(Math.max(0,clearance*W-50),0);
        reading(c,speed,aspect,p);
        ruler(c,speed>=0,part,p);
        c.restore();
    }
    // The ordinary home keeps the portrait full height and reserves the lower
    // left for live trip data. The expanded dial keeps its original geometry.
    void home(Main a,Canvas c,float w,float h,int speed,float part,Palette p,Playback shot,float clearance){
        float aspect=(w/W)/(h/H);
        c.save();c.scale(w/W,h/H);c.clipRect(0,0,W,H);
        background(a,c,aspect,p,shot,true);
        corner(c,p.accent);
        c.save();c.rotate(180,W/2,H/2);corner(c,p.accent);c.restore();
        c.save();c.scale(.9f,.86f);heading(c,p);c.restore();
        c.translate(Math.max(0,clearance*W-35),0);
        c.save();c.translate(-6,1);c.scale(.85f,.87f);
        reading(c,speed,aspect*.85f/.87f,p);c.restore();
        c.save();c.translate(-6,-10);c.scale(.855f,.875f);
        ruler(c,speed>=0,part,p);c.restore();
        c.restore();
    }
    static void preview(Main a){
        Dialog dialog=new Dialog(a,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        Window window=dialog.getWindow();
        Palette palette=new Palette(Palette.DOOM,0,false,false);
        window.setBackgroundDrawable(new ColorDrawable(palette.base));
        window.getDecorView().setSystemUiVisibility(5894);
        LinearLayout root=a.box(false,0,0),row=a.box(true,0,0);
        root.setPadding(a.dp(24),a.dp(5),a.dp(24),a.dp(9));
        a.add(root,row,0,46);
        boolean enabled=a.motion.themes()&&android.animation.ValueAnimator.areAnimatorsEnabled();
        a.add(row,a.label(enabled?"Doom  /  幽焰 · 模拟车速":"Doom  /  动效已关闭",16,Main.WHITE),1,0);
        final long[] start={SystemClock.elapsedRealtime()};
        View scene=new View(a){
            private final Playback shot=new Playback(this);
            private final Runnable tick=this::invalidate;
            @Override protected void onDetachedFromWindow(){
                removeCallbacks(tick);super.onDetachedFromWindow();
            }
            @Override protected void onDraw(Canvas c){
                removeCallbacks(tick);
                boolean play=PressFeedback.themed(this);
                long now=SystemClock.elapsedRealtime();
                int sample=play?DoomMotion.previewSpeed(now-start[0]):0;
                shot.motion.frame(now-start[0],sample,play);
                a.skins.art.doom.draw(a,c,getWidth(),getHeight(),sample,RideWindow.fraction(sample),palette,play?shot:null);
                if(play)postOnAnimationDelayed(tick,shot.motion.delay(now-start[0]));
            }
        };
        if(enabled)a.add(row,a.button("重新播放",0x2465ffb4,Main.MINT,v->{
            start[0]=SystemClock.elapsedRealtime();scene.invalidate();
        }),0,105);
        if(a.skins.colors.id!=Palette.DOOM)a.add(row,a.button("应用主题",Main.MINT,Main.INK,v->{
            dialog.dismiss();a.skins.theme(Palette.DOOM);
        }),0,102);
        a.add(row,a.button("关闭",0x18ffffff,Main.WHITE,v->dialog.dismiss()),0,76);
        a.add(root,scene,1,0);
        dialog.setOnDismissListener(d->{
            a.skins.doomClip.detach(scene);
            if(a.skins.colors.id!=Palette.DOOM)a.skins.doomClip.trim();
        });
        dialog.setContentView(root);window.setLayout(-1,-1);dialog.show();
    }
}
