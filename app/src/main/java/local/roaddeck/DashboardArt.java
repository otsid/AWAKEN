package local.roaddeck;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import java.util.Random;

import static local.roaddeck.Studio.ink;
import static local.roaddeck.Studio.fade;
import static local.roaddeck.Palette.alpha;

/** All meters use the current GPS reading; numbers in theme thumbnails are explicitly samples. */
final class DashboardArt {
    private final Main owner;
    final DoomDial doom=new DoomDial();
    private final Bitmap[] scenes=new Bitmap[2];
    DashboardArt(Main a){owner=a;}
    void close(){doom.clear();scenes[0]=scenes[1]=null;}
    private Bitmap scene(int n){
        if(scenes[n]==null)scenes[n]=SourceArt.render(n==0?"ridge":"pass",n);
        return scenes[n];
    }
    private float correction=1f;
    private void text(Canvas c,Palette theme,String str,float x,float y,float size,int color,int role,Paint.Align align){
        Paint p=ink(color);
        p.setTypeface(role==2?ThemeType.face(theme.id,role):ThemeType.metric(theme.id,role));
        p.setTextSize(size);p.setTextAlign(align);
        p.setLetterSpacing(role==2?-.022f:.015f);
        c.save();c.translate(x,y);c.scale(correction,1f);
        c.drawText(str,0,0,p);c.restore();
    }
    private static void glow(Canvas c,float x,float y,float rx,float ry,int color){
        c.save();c.translate(x,y);c.scale(rx,ry);
        Paint p=ink(color);p.setShader(new RadialGradient(0,0,1,color,alpha(color,0),Shader.TileMode.CLAMP));
        c.drawCircle(0,0,1,p);c.restore();
    }
    private static void cover(Canvas c,Bitmap b,float w,float h){
        float size=Math.max(w/b.getWidth(),h/b.getHeight());
        float x=(w-size*b.getWidth())/2,y=(h-size*b.getHeight())/2;
        c.drawBitmap(b,null,new RectF(x,y,w-x,h-y),new Paint(Paint.FILTER_BITMAP_FLAG));
    }
    private static void aurora(Canvas c,int light){
        c.drawPaint(fade(0,0,0,450,0xff031022,0xff11264c,0xff38609a,0xff0b2745,0xff061324));
        Random rand=new Random(415);
        for(int i=0;i<255;i++){
            float x=rand.nextInt(1000),y=rand.nextInt(192);
            c.drawCircle(x,y,.28f+rand.nextFloat()*.76f,ink(alpha(0xffedfbff,50+rand.nextInt(155))));
        }
        for(int k=0;k<3;k++){
            int color=k==0?0xff728aff:k==1?light:0xff74ffd6;
            for(int x=0;x<1000;x+=2){
                float y=(float)(130+38*k+31*Math.sin(x*.008+k*1.21)+16*Math.sin(x*.014-k*.4));
                float height=(float)(100+40*Math.cos(x*.024)+rand.nextInt(30));
                float drift=(float)(65+36*Math.cos(x*.012+k));
                Paint beam=fade(x,y-height,x,y+16,alpha(color,0),alpha(color,15),alpha(color,k==1?73:43),alpha(color,0));
                beam.setStrokeWidth(3);c.drawLine(x+drift,y-height,x,y+15,beam);
            }
        }
        glow(c,402,182,115,93,0x6685efff);
        c.drawCircle(403,174,23,ink(0xffd8f6ff));
        Studio.ridge(c,rand,0xff516a92,3,0,0,245,240,173,323,213,372,186,424,226,513,153,629,224,790,162,1000,217);
        Studio.fill(c,0xffa1ccde,438,213,513,153,561,181,516,165,534,186,506,167,475,198,491,175);
        Studio.ridge(c,rand,0xff213b63,2,0,0,170,205,127,250,170,318,221,368,214,450,246,532,206,612,137,700,251,1000,115);
        Studio.ridge(c,rand,0xff0f2843,1,6,0,210,220,214,290,232,395,254,489,244,623,200,735,178,930,235,1000,245);
        c.drawRect(0,255,1000,450,fade(0,255,0,430,0xff3f6485,0xff152f4a,0xff071326));
        glow(c,402,272,75,43,0x7098ffee);
        for(int i=0;i<375;i++){
            float x=rand.nextInt(970),y=256+rand.nextInt(135);
            c.drawRect(x,y,x+rand.nextInt(26)+3,y+rand.nextFloat()*1.5f,ink(0x2453ccdf));
        }
        for(int j=0;j<90;j++){float x=402+rand.nextInt(32)-16;float y=256+rand.nextInt(58);c.drawLine(x,y,x+rand.nextInt(10),y,ink(0x5ad8fffc));}
        for(int j=0;j<26;j++){float x=525+rand.nextInt(130);Studio.pine(c,x,284-(x-525)*.18f,rand.nextInt(77)+15,0xff071b2d);}
        c.drawPaint(fade(0,0,365,0,0xff051325,0xdc06152a,0x00051529));
        c.drawPaint(fade(524,0,950,0,0x00081827,0xcb0a1d32,0xff051323));
        c.drawPaint(fade(0,0,0,90,0xd6041120,0x00061227));
        c.drawPaint(fade(0,253,0,420,0x00061227,0xf6051224));
    }
    private void field(Canvas c,Palette p){
        if(p.id==Palette.DUSK){
            c.drawColor(p.base);
            glow(c,504,292,672,237,0x9c58314c);
            glow(c,500,313,576,97,alpha(p.accent,86));
            for(int i=0;i<3;i++){
                Path ridge=new Path();ridge.moveTo(0,338);
                for(int x=0;x<=1000;x+=4){
                    float u=Math.abs(x-500)/500f;
                    float y=316-u*(74-i*22+16*(float)Math.cos(.022*x+i*3)+6*(float)Math.sin(x*.07+i));
                    ridge.lineTo(x,y);
                }
                ridge.lineTo(1000,338);ridge.close();c.drawPath(ridge,ink(0x7b0c0813));
            }
            glow(c,500,316,435,2,alpha(p.accent,107));
            return;
        }
        if(p.id==Palette.WING||p.id==Palette.THUNDER||p.id==Palette.MIST||p.id==Palette.DOOM){c.drawColor(p.base);return;}
        if(p.id==Palette.EVA){
            c.drawPaint(fade(0,0,0,450,0xff131125,0xff0e0d18,0xff090912));
            glow(c,535,189,389,236,0x344c3097);
            line(c,0x4ca79acf,1,23,62,975,62);return;
        }
        if(p.id==Palette.PRISM){PrismDial.wallpaper(c,p);return;}
        if(p.id==Palette.RUSH){
            c.drawPaint(fade(0,0,0,450,0xff05050b,0xff0a0714,0xff180e2a,0xff06060d));
            glow(c,320,274,405,160,alpha(p.accent,40));
            for(int i=0;i<27;i++){
                float x=-340+i*55;
                line(c,alpha(p.accent,20+i%4*7),i%4==0?2:.8f,319,243,x,412);
            }
            line(c,alpha(p.accent,96),1,20,62,980,62);
            return;
        }
        if(p.id==Palette.ICE){aurora(c,p.accent);return;}
        if(p.id==Palette.RIDGE){
            Bitmap forest=scene(0);
            if(forest!=null){cover(c,forest,1000,450);c.drawColor(0x40122b2c);}else Studio.valley(c,false);
            c.drawPaint(fade(0,0,615,0,0xf5081618,0xbe0c191b,0x10091617));
            c.drawPaint(fade(0,0,0,450,0xf407161a,0x28061516,0x000e1a20,0xed081418));
            glow(c,372,140,258,176,alpha(p.accent,48));
            return;
        }
        if(p.id==Palette.SPORT){
            c.drawColor(0xff080a0c);
            Bitmap photo=scene(1);
            if(photo!=null){
                c.save();c.clipPath(Studio.line(298,330,496,64,798,64,596,330,298,330));
                cover(c,photo,1000,450);c.drawColor(0xb2090a10);c.restore();
            }
            for(int x=-200;x<1000;x+=15)Studio.draw(c,0x09ffffff,.7f,Studio.line(x,450,x+331,0));
            for(int i=0;i<3;i++){
                int x=452+i*16;Studio.fill(c,alpha(p.accent,45+i*47),x,66,x+10,66,x-186,331,x-196,331);
            }
            c.drawRect(32,62,965,63,ink(0x42ffffff));
            c.drawRect(32,62,217,64,ink(p.accent));
            glow(c,255,230,210,150,alpha(p.accent,24));return;
        }
        c.drawPaint(fade(0,0,0,450,0xff190e0c,0xff361f18,0xff0e0a0a));
        glow(c,302,124,364,248,alpha(p.accent,55));
        for(int j=0;j<7;j++){
            Path rim=new Path();rim.moveTo(-20,351+j*6);
            rim.cubicTo(335,346+j*4,465,316+j*7,1000,45+j*10);
            Studio.draw(c,alpha(p.accent,12+j),.8f,rim);
        }
    }
    Drawable wall(Palette theme,Bitmap custom){
        return new Drawable(){
            private Bitmap cache;
            @Override public void draw(Canvas c){
                Rect bounds=getBounds();if(bounds.isEmpty())return;
                if(cache==null){
                    cache=Bitmap.createBitmap(2000,900,Bitmap.Config.ARGB_8888);
                    Canvas layer=new Canvas(cache);layer.scale(2,2);
                    if(theme.photo&&custom!=null){
                        layer.drawColor(theme.base);cover(layer,custom,1000,450);
                        layer.drawPaint(fade(0,0,0,450,0xd208111b,0x5908111b,0x6008111b,0xe008111b));
                        layer.drawPaint(fade(0,0,560,0,0xa408111b,0x0008111b));
                    }else field(layer,theme);
                    if(theme.dim)layer.drawColor(0x73050b11);
                }
                c.drawBitmap(cache,null,bounds,new Paint(Paint.FILTER_BITMAP_FLAG));
            }
            public void setAlpha(int alpha){}
            public void setColorFilter(ColorFilter f){}
            public int getOpacity(){return PixelFormat.OPAQUE;}
        };
    }
    private static void line(Canvas c,int color,float w,float x,float y,float end,float bottom){
        Paint pen=ink(color);pen.setStrokeWidth(w);c.drawLine(x,y,end,bottom,pen);
    }
    private static void arc(Canvas c,int color,float width,float x,float y,float r,float angle,float length){
        Paint pen=ink(color);pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(width);
        c.drawArc(x-r,y-r,x+r,y+r,angle,length,false,pen);
    }
    private void dial(Canvas c,Palette p,float speed,boolean aside,float phase){
        int hot=p.accent;
        float value=Math.max(0,Math.min(1,speed/160f));
        float pulse=.5f+.5f*(float)Math.sin(2*Math.PI*phase);
        if(p.id==Palette.SPORT){
            int limit=aside?186:404;
            for(int j=0;j<3;j++){
                int x=4+j*10;
                Studio.fill(c,alpha(hot,150+35*j),x,16,x+7,4,x+14,4,x+7,16);
            }
            text(c,p,Palette.TAGS[p.id]+"   /   SPORT",44,16,12,0xfff8eae0,1,Paint.Align.LEFT);
            if(!aside)for(int side=0;side<2;side++){
                int x=side==0?12:326;
                for(int i=0;i<7;i++){
                    float left=x+i*10;
                    float intensity=(float)Math.pow(Math.max(0,Math.cos(phase*Math.PI*2-(side==0?i:6-i)*.62)),4);
                    Studio.fill(c,alpha(hot,26+(int)(intensity*88)),left,92,left+14,61,left+20,61,left+6,92);
                }
            }
            text(c,p,"GPS",limit,15,10,alpha(hot,232),1,Paint.Align.RIGHT);
            c.drawRoundRect(3,134,413,151,2,2,ink(0xff21242b));
            float edge=4+408*value;
            if(value>0)c.drawRect(4,135,edge,150,fade(4,0,edge,0,alpha(hot,120),hot));
            for(int i=0;i<=40;i++){
                float x=4+10.2f*i;
                line(c,i>34?0xffff5533:i%5==0?0xffc7cdd6:0xff727783,i%5==0?1.25f:.7f,x,135,x,i%5==0?147:141);
                if(i%5==0)text(c,p,""+i*4,Math.min(401,Math.max(10,x)),165,10,i>=35?0xffff794b:0xffdce1e8,1,Paint.Align.CENTER);
            }
            if(speed>=0){glow(c,edge,143,13,13,alpha(hot,130));line(c,0xfffff9e9,2,edge,132,edge,152);}
        }else if(p.id==Palette.HALO){
            float mid=aside?102:208;
            glow(c,mid,83,99,79,alpha(hot,21+(int)(pulse*17)));
            for(int i=0;i<3;i++)arc(c,alpha(hot,20+(int)(pulse*16)),.85f,mid,83,49+i*9,0,360);
            Path arch=new Path();arch.moveTo(4,24);arch.quadTo(208,-9,412,24);
            for(int i=9;i>0;i-=2)Studio.draw(c,alpha(hot,21),i,arch);
            Paint beam=fade(4,0,412,0,alpha(hot,0),hot,0xffffefd9,hot,alpha(hot,0));
            beam.setStyle(Paint.Style.STROKE);beam.setStrokeWidth(2.2f);c.drawPath(arch,beam);
            for(int j=0;j<=32;j++){
                float x=24+11.5f*j,y=13+14*(x-208)*(x-208)/33856f;
                line(c,alpha(hot,j%4==0?218:95),.92f,x,y,x,y+(j%4==0?5:2));
                if(j%8==0)text(c,p,""+5*j,x,y+15,9.3f,0xfff5dac2,0,Paint.Align.CENTER);
            }
            float spot=24+368*value,sy=8+16*(spot-208)*(spot-208)/41616f;
            if(speed>=0){glow(c,spot,sy,18,11,alpha(hot,185));c.drawCircle(spot,sy,2.4f,ink(0xfffff5e9));}
            line(c,alpha(hot,120),1,mid-80,164,mid+80,164);
            if(value>0)line(c,hot,2,mid-80,164,mid-80+value*160,164);
        }else if(p.id==Palette.ICE){
            float cx=aside?92:208,cy=74;
            glow(c,cx,cy,111,88,alpha(hot,29));
            arc(c,alpha(hot,61),1,cx,cy,62,128,284);
            arc(c,alpha(hot,42),5,cx,cy,72,128,284);
            for(int j=0;j<=64;j++){
                double rad=Math.toRadians(128+284*j/64f);float x=(float)Math.cos(rad),y=(float)Math.sin(rad);
                float inner=j%8==0?62:67;
                line(c,alpha(hot,j%8==0?255:121),j%8==0?1.9f:.9f,cx+x*inner,cy+y*inner,cx+x*72,cy+y*72);
            }
            if(value>0)arc(c,hot,4,cx,cy,72,128,284*value);
            for(int side:new int[]{-1,1}){
                if(aside&&side>0)continue;
                int samples=aside?7:45;
                for(int j=0;j<samples;j++){
                    float x=cx+side*(80+j*2.6f);
                    float y=cy+12*(float)Math.sin(j*.13+phase*6.283);
                    float h=2+13*(float)Math.pow(Math.cos(j*.125+phase*6.283),2);
                    line(c,alpha(hot,(int)(104*(1f-j/(float)samples))),1.2f,x,y-h,x,y+h);
                }
            }
        }else{
            text(c,p,"RIDGE",9,15,11,hot,1,Paint.Align.LEFT);
            line(c,alpha(hot,76),1,60,11,171,11);
            for(int j=0;j<33;j++){
                float x=9+j*5.1f;
                line(c,alpha(hot,j/32f<=value&&speed>=0?245:90),1.6f,x,151,x,j%4==0?140:146);
            }
            if(!aside){
                for(int j=0;j<6;j++){
                    Path path=new Path();
                    for(int x=202;x<414;x+=3){
                        float y=(float)(91+9*j+21*Math.sin(x*.025+j*.16+phase*6.28)+12*Math.sin(x*.043));
                        if(x==202)path.moveTo(x,y);else path.lineTo(x,y);
                    }
                    Studio.draw(c,alpha(hot,53-j*6),.8f,path);
                }
                glow(c,325,49,38,38,alpha(hot,76));c.drawCircle(325,49,14,ink(alpha(hot,205)));
            }
        }
    }
    // Native canvas adaptation of the user-supplied 极速光轨 reference.
    // Only speed and trip are real inputs; do not simulate BMS, gear or power.
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private void rush(Canvas c,Palette p,float smooth,int raw,boolean aside,float phase,boolean preview){
        Skins settings=owner.skins;
        boolean hot=Palette.red(raw,settings.rushShift);
        int color=hot?0xffff5024:p.accent;
        int tail=hot?0xffff2411:0xff9551ff;
        float vx=aside?105:207;
        int lit=Palette.matrixCells(smooth);
        c.save();c.clipRect(0,0,416,168);
        glow(c,vx,110,221,68,alpha(tail,115));
        for(int i=0;i<49;i++){
            float end=-380+(i*197%1176);
            float y=(i%4==0?32:146)+i%9*4;
            if(aside&&y<100&&end>204)continue;
            float u=(phase+i*.61803f)%1f;
            float start=.09f+u*u*.67f,stop=start+.15f+u*.24f;
            float x0=vx+(end-vx)*start,x1=vx+(end-vx)*stop;
            pen.setShader(null);pen.setStrokeWidth(i%9==0?1.55f:.65f);
            pen.setColor(alpha(i%8==0?color:tail,(int)((1-u)*110)+13));
            c.drawLine(x0,110+(y-110)*start,x1,110+(y-110)*stop,pen);
        }
        float width=aside?153:207,left=aside?8:15;
        String value=Palette.rushSpeed(raw,settings.rushZeros);
        pen.setShader(null);pen.setTypeface(ThemeType.face(Palette.RUSH,2));pen.setTextAlign(Paint.Align.LEFT);
        pen.setTextSize((aside?78f:99f)*settings.rushScale/100f);
        float measured=pen.measureText(value)*correction;
        if(measured>width)pen.setTextSize(pen.getTextSize()*width/measured);
        float base=aside?79:87;
        pen.setTextSkewX(-.085f);pen.setColor(0xfffffaff);c.save();c.translate(left,base);c.scale(correction,1f);c.drawText(value,0,0,pen);c.restore();pen.setTextSkewX(0);
        text(c,p,"km/h",left+pen.measureText(value)*correction+7,base,aside?13:16,0xfff8edff,1,Paint.Align.LEFT);
        if(!aside){
            line(c,color,1,312,23,408,23);line(c,color,1,408,23,408,52);
            line(c,color,1,408,52,362,52);line(c,color,1,362,52,355,46);
            line(c,color,1,355,46,312,46);
            text(c,p,"LIGHT",315,40,10,0xfffffaff,1,Paint.Align.LEFT);
            text(c,p,"RUSH",399,42,14,color,1,Paint.Align.RIGHT);
        }
        pen.setColor(0xaf080611);c.drawRoundRect(4,102,412,136,4,4,pen);
        for(int j=0;j<4;j++)for(int i=0;i<40;i++){
            int n=i*4+3-j;float x=8+10*i,y=105+j*7;
            int tint=n<lit?(i%3==0?color:tail):color;
            pen.setColor(alpha(tint,n<lit?245:55+j*8));
            c.drawRoundRect(x,y,x+8.55f,y+5.7f,1,1,pen);
        }
        line(c,alpha(color,128),1,8,136,408,136);
        if(lit>0)line(c,0xfffff9ff,1.4f,8,136,8+2.5f*lit,136);
        text(c,p,preview?"LIGHT RUSH":"GPS",405,158,10,color,1,Paint.Align.RIGHT);
        c.restore();
    }
    static final class Meter extends View {
        final Main a;
        float from=-1,to=-1;
        long changed;
        Meter(Main host){super(host);a=host;}
        private float readingAt(long now){
            float f=Math.max(0,Math.min(1,(now-changed)/290f));
            return from+(to-from)*(1-(1-f)*(1-f));
        }
        void reading(CharSequence value){
            int target=-1;try{target=Integer.parseInt(value.toString());}catch(NumberFormatException ignored){}
            long now=android.os.SystemClock.uptimeMillis();
            from=target<0||to<0?target:readingAt(now);to=target;changed=now;invalidate();
        }
        @Override protected void onDraw(Canvas c){
            if(a.skins==null||a.speed==null)return;
            Palette p=a.skins.colors;
            long now=android.os.SystemClock.uptimeMillis();
            boolean animate=PressFeedback.enabled(this);
            boolean moving=to>0;
            float phase=animate&&!moving?(now%9000)/9000f:0;
            a.skins.art.correction=DialTextFit.correction(getWidth()/416f,getHeight()/168f);
            c.save();c.scale(getWidth()/416f,getHeight()/168f);
            boolean rush=p.id==Palette.RUSH;
            boolean trails=rush&&animate&&a.skins.rushTrails&&!p.dim;
            if(rush)a.skins.art.rush(c,p,animate?readingAt(now):to,(int)to,a.hasGuidance(),trails?(now%4200)/4200f:.32f,false);
            else a.skins.art.dial(c,p,animate?readingAt(now):to,a.hasGuidance(),phase);
            c.restore();
            if(animate){
                if(now-changed<320&&from!=to)postInvalidateDelayed(33);
                else if(trails)postInvalidateDelayed(moving?84:66);
                else if(!rush&&!moving&&!p.dim)postInvalidateDelayed(100);
            }
        }
    }
    void thumbnail(Canvas c,Palette p){
        if(p.id==Palette.THUNDER){
            Bitmap b=ThunderHome.load(owner,"gallery");
            if(b!=null)c.drawBitmap(b,null,new RectF(0,30,460,240),new Paint(Paint.FILTER_BITMAP_FLAG));
            return;
        }
        if(p.id==Palette.DUSK||p.id==Palette.SPORT){
            c.save();c.translate(0,27);
            new DialPreview(owner,p).paint(c,460,216,4800,false);
            c.restore();return;
        }
        if(p.id==Palette.DOOM){
            c.drawColor(p.base);c.save();c.translate(0,48);
            doom.draw(owner,c,460,174,68,RideWindow.fraction(68),p,null);
            c.restore();
            return;
        }
        if(p.id==Palette.EVA){
            c.drawColor(p.base);
            c.save();c.translate(0,28);
            new EvaDial(owner).draw(null,c,460,214,68,68f/160,0,false,false,false,p,null,1);
            c.restore();return;
        }
        if(p.id==Palette.PRISM){
            c.drawColor(p.base);c.save();c.translate(0,13);
            new PrismDial().draw(c,460,245,68,68f/160,0,false,false,false,p,null,0);
            c.restore();return;
        }
        correction=1f;
        c.save();c.scale(.65f,.65f);c.translate(-40,-30);field(c,p);c.restore();
        c.drawColor(p.dim?0x60040914:0x22041118);
        if(p.id==Palette.RUSH){
            c.save();c.translate(22,45);rush(c,p,28,28,false,.28f,true);c.restore();return;
        }
        c.save();c.translate(22,45);dial(c,p,68,false,.25f);c.restore();
        float x=p.id==Palette.RIDGE?86:p.id==Palette.SPORT?214:230;
        float y=p.id==Palette.HALO?157:p.id==Palette.ICE?136:141;
        text(c,p,"68",x,y,72,p.id==Palette.SPORT?p.accent:0xfffffaf4,2,Paint.Align.CENTER);
        text(c,p,"km/h",x,y+21,13,p.accent,1,Paint.Align.CENTER);
        c.drawRoundRect(24,234,180,241,4,4,ink(p.accent));c.drawRoundRect(190,234,270,241,4,4,ink(0x64ffffff));
    }
}
