package local.roaddeck;

import android.content.res.AssetManager;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import static local.roaddeck.LightwingMotion.*;

/**
 * Native Canvas interpretation of the owner's HyperMI 1.5.2 reference (zeewho-labs).
 * No script, image assets or external resources from that package are loaded.
 */
final class LightwingArt {
    static final class Data {
        int speed=-1,phone=-1,peak=-1,percent=-1;
        long seconds=-1;
        double watts=Double.NaN;
        DriveMode gear=DriveMode.MISSING;
        final Cue cue=new Cue();
        String odo="",temperature="",clock="",status="",trip="—",elapsed="—",middle="—",middleLabel="电池电压",
            power="—",powerLabel="实时功率",soc="—",front="—",rear="—",title="",artist="";
        Bitmap cover;
        float progress,selection;
        int page;
        boolean playing,map,day,single,dim,instant;
        DeckTiming.Dial effects=DeckTiming.Dial.FULL;
        int accent=0xff57dce6;
    }
    static Data demo(){
        Data d=new Data();d.temperature="26°";d.odo="1286.0";d.speed=46;d.phone=86;d.peak=68;
        d.percent=82;d.seconds=1296;d.gear=DriveMode.STREET;d.clock="14:28";d.status="示例数据";d.trip="12.6";d.elapsed="00:21:36";
        d.middle="79.4 V";d.power="1.35 kW";d.watts=1350;d.soc="82%";d.front="2.4 bar";d.rear="2.6 bar";
        d.title="追光而行";d.artist="极昼电台";d.progress=.38f;d.playing=true;
        d.cue.set("300 米后右转进入滨海大道","14:46 到达  ·  18 分钟  ·  6.2 km");
        return d;
    }
    // An original placeholder for the player. Live artwork always takes priority.
    static Bitmap record(){
        Bitmap disc=Bitmap.createBitmap(400,400,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(disc);
        Paint brush=Studio.ink(-1);
        brush.setShader(new LinearGradient(0,0,280,450,new int[]{0xffffca72,0xffff722e,0xffba3716},null,Shader.TileMode.CLAMP));
        c.drawPaint(brush);brush.setShader(null);
        c.save();c.rotate(-21,200,200);
        for(int i=0;i<7;i++){
            brush.setColor(0x33ffeeb0);c.drawRect(-120,67+i*19,525,78+i*19,brush);
        }
        c.restore();
        brush.setColor(0xff111821);c.drawCircle(238,251,168,brush);
        brush.setStyle(Paint.Style.STROKE);brush.setStrokeWidth(2);brush.setColor(0xff2f3641);
        for(int r=72;r<165;r+=6)c.drawCircle(238,251,r,brush);
        brush.setStyle(Paint.Style.FILL);brush.setColor(0xffff893d);c.drawCircle(238,251,64,brush);
        brush.setColor(0xff151920);c.drawCircle(238,251,11,brush);
        brush.setTypeface(Typeface.DEFAULT_BOLD);brush.setTextSize(19);c.drawText("AWAKEN    /    01",24,40,brush);
        brush.setTextSize(105);brush.setTextSkewX(-.16f);brush.setColor(0xfffff6e5);
        c.drawText("GT",18,151,brush);
        return disc;
    }
    private static final String[] DIGITS={"0","1","2","3","4","5","6","7","8","9"};
    private final String[] marks=new String[104];
    private final Paint p=Studio.ink(-1);
    private final TextPaint font=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    private final Typeface bold=Typeface.create("sans-serif",Typeface.BOLD);
    private final Typeface regular=Typeface.create("sans-serif",Typeface.NORMAL);
    private final Drawable[] glyph=new Drawable[16];
    private final Path path=new Path();
    private final Path[] digits=new Path[10];
    private final Ribbon backWave=new Ribbon(true),frontWave=new Ribbon(false);
    private final Path arc=new Path(),wake=new Path(),filaments=new Path(),strip=new Path();
    private final Matrix travel=new Matrix();
    private final Shader up=trail(0,-296),out=trail(512,0);
    private final RectF rect=new RectF();
    private final Rect coverCrop=new Rect();
    private final LightwingMotion motion=new LightwingMotion();
    private final Shader album=Studio.fade(0,420,0,480,0xff152546,0xfffa9f75,0xff281b42).getShader();
    private final Shader[] glows=new Shader[3];
    private final int[] tones={0xff0088e2,0xffff330c,0xff10c98c};
    private int ink,sub,accent,bg;
    private float stretch;
    private final LightwingCity city;
    LightwingArt(AssetManager assets){
        city=new LightwingCity();
        for(int i=0;i<glyph.length;i++)glyph[i]=Studio.icon(i,-1,24);
        for(int i=0;i<marks.length;i++)marks[i]=Integer.toString(i*10);
        for(int i=0;i<3;i++)glows[i]=new RadialGradient(512,574,525,tones[i],tones[i]&0xffffff,Shader.TileMode.CLAMP);
        p.setFilterBitmap(true);
        // One half, mirrored at the dial centre. Leave the gear and side readings clear.
        arc.moveTo(168,422);arc.quadTo(230,274,168,126);
        wake.moveTo(0,441);wake.cubicTo(155,441,262,501,526,447);
        filaments.moveTo(0,441);filaments.cubicTo(192,441,295,544,525,485);
        filaments.moveTo(0,441);filaments.cubicTo(140,441,272,475,525,404);
        strip.moveTo(0,0);strip.lineTo(512,0);
        // Use outlines with a fixed advance. A wide OEM font must never ellipsize a speed digit.
        font.setTypeface(bold);font.setTextSize(200);
        Matrix m=new Matrix();
        for(int i=0;i<10;i++){
            Path digit=digits[i]=new Path();
            font.getTextPath(DIGITS[i],0,1,0,0,digit);
            digit.computeBounds(rect,true);
            if(rect.isEmpty())continue;
            float scale=Math.min(144f/rect.height(),100f/rect.width());
            m.setTranslate(-rect.centerX(),-rect.bottom);m.postScale(scale,scale);digit.transform(m);
        }
    }
    boolean settling(){return motion.settling();}
    void draw(Canvas c,int width,int height,Data d,boolean wide,long now,boolean enabled){
        if(width<=0||height<=0)return;
        boolean standard=d.page==0&&!wide,light=d.page==0&&wide&&d.day;
        bg=standard?LightwingCity.NIGHT:light?0xfff5fafb:0xff04090f;
        ink=light?0xff0b2c3a:0xfff4f9ff;
        sub=light?0xff416370:standard?0xff9ab2ca:0xffadc4da;
        accent=light?0xff007d71:standard?0xff50f4bb:d.accent;
        int save=c.save();
        c.clipRect(0,0,width,height);
        c.scale(width/1024f,height/600f);
        stretch=aspect(width,height);
        c.drawRect(0,0,1024,600,fill(bg));
        motion.update(d.speed,now,enabled&&!d.instant);
        boolean animate=activeDial(enabled,d.effects,d.page);
        motion.drive(d.speed,d.watts,now,animate);
        motion.road(d.speed,now,animate&&standard);
        if(d.page==1&&d.map)navigation(c,d);
        else if(standard){
            city.draw(c,width,height,motion.roadPhase,motion.thrust,d.speed>0&&d.watts<0);
            standard(c,d);
        }
        else if(d.page==0)dial(c,d,animate?now:0,light);
        chrome(c,d,wide);
        c.restoreToCount(save);
    }
    private Paint fill(int color){p.setStyle(Paint.Style.FILL);p.setColor(color);return p;}
    private Paint stroke(int color,float size){
        p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(size);return p;
    }
    private void box(Canvas c,float x,float y,float r,float b,float radius,int color){
        c.drawRoundRect(x,y,r,b,radius*stretch,radius,fill(color));
    }
    private void glyph(Canvas c,int id,int x,int y,int radius,int color){
        c.save();c.scale(stretch,1,x,y);
        Drawable g=glyph[id];g.setTint(color);g.setBounds(x-radius,y-radius,x+radius,y+radius);g.draw(c);
        c.restore();
    }
    private void text(Canvas c,String s,float x,float y,float size,int color,float max,boolean strong,Paint.Align align){
        if(s==null||s.isEmpty())return;
        font.setTypeface(strong?bold:regular);font.setColor(color);font.setTextSize(size);
        font.setTextAlign(align);font.setTextScaleX(stretch);
        if(font.measureText(s)>max)s=TextUtils.ellipsize(s,font,max,TextUtils.TruncateAt.END).toString();
        c.drawText(s,x,y,font);
    }
    private void left(Canvas c,String s,float x,float y,float size,int color,float max,boolean strong){
        text(c,s,x,y,size,color,max,strong,Paint.Align.LEFT);
    }
    private void center(Canvas c,String s,float x,float y,float size,int color,float max,boolean strong){
        text(c,s,x,y,size,color,max,strong,Paint.Align.CENTER);
    }
    private void right(Canvas c,String s,float x,float y,float size,int color,float max,boolean strong){
        text(c,s,x,y,size,color,max,strong,Paint.Align.RIGHT);
    }
    private final GearArt gearArt=new GearArt();
    private void gear(Canvas c,DriveMode mode,float x,float y){
        if(DriveMode.dashboard(mode)==null)return;
        c.save();c.translate(x,y);c.scale(stretch,1);
        gearArt.draw(c,Palette.WING,mode,-57,-17,114,34,bold,bg==0xfff5fafb,0);
        c.restore();
    }
    private void chrome(Canvas c,Data d,boolean wide){
        c.save();c.scale(stretch,1,60,38);
        c.drawRoundRect(43,29,73,46,3,3,stroke(ink,2));c.drawLine(77,34,77,41,stroke(ink,2));
        if(d.percent>0)c.drawRoundRect(46,32,46+24*clamp(d.percent/100f),43,2,2,fill(accent));
        c.restore();
        left(c,d.soc,88,48,24,ink,116,true);
        boolean cityPage=d.page==0&&!wide;
        if(!cityPage)left(c,d.middle,185,47,19,sub,185,false);
        else{
            if("续航".equals(d.middleLabel))left(c,d.middle,164,48,19,0xffc4d5e7,102,true);
            if(!d.temperature.isEmpty())left(c,d.temperature,275,47,17,sub,88,true);
        }
        font.setTypeface(bold);font.setTextSize(18);font.setTextScaleX(stretch);
        float dot=512-Math.min(224,font.measureText(d.status))*.5f-13*stretch;
        c.drawOval(dot-3.5f*stretch,36.5f,dot+3.5f*stretch,43.5f,fill(accent));
        center(c,d.status,512,47,18,accent,224,true);
        c.save();c.scale(stretch,1,702,39);
        c.drawRoundRect(696,29,709,49,2,2,stroke(sub,1.7f));
        c.drawLine(701,45,704,45,stroke(sub,1.6f));
        c.restore();
        left(c,d.phone<0?"—":d.phone+"%",719,47,17,sub,54,true);
        c.save();c.scale(stretch,1,810,39);
        c.drawRoundRect(799,31,821,47,4,4,stroke(sub,2));
        if(!wide)c.drawLine(808,32,808,46,stroke(sub,2));
        c.restore();
        glyph(c,5,871,39,13,sub);
        right(c,d.clock,983,50,28,ink,84,true);
        c.drawLine(35,DOCK,989,DOCK,stroke((sub&0xffffff)|0x28000000,1));
        left(c,"前",42,562,16,sub,24,true);left(c,d.front,68,562,21,ink,93,true);
        left(c,"后",165,562,16,sub,24,true);left(c,d.rear,191,562,21,ink,100,true);
        float at=tab(0)+62*d.selection;
        box(c,at-26*stretch,MID-23,at+26*stretch,MID+23,16,ink);
        for(int i=0;i<6;i++){
            int x=tab(i),tone=Math.abs(at-x)<26*stretch?bg:sub;
            if(i==3){
                c.save();c.scale(stretch,1,x,MID);
                path.rewind();path.moveTo(x-11,MID);path.rLineTo(5,0);path.rLineTo(4,-9);path.rLineTo(5,17);
                path.rLineTo(3,-8);path.rLineTo(5,0);c.drawPath(path,stroke(tone,2));
                c.restore();
            }else glyph(c,i,x,MID,15,tone);
        }
        if(cityPage&&!d.odo.isEmpty()){
            right(c,"ODO",821,560,16,sub,88,true);
            right(c,d.odo+" km",983,563,23,ink,156,true);
            return;
        }
        if(cityPage){
            right(c,"最高车速",832,562,17,sub,106,false);
            right(c,d.peak<0?"—":d.peak+" km/h",984,563,23,ink,144,true);
            return;
        }
        right(c,wide?"最高车速":"本次里程",832,562,17,sub,106,false);
        right(c,wide?(d.peak<0?"—":d.peak+" km/h"):d.trip+" km",984,563,24,ink,144,true);
    }
    private void digit(Canvas c,int value,float x,float base,float size){
        if(digits[value].isEmpty()){
            font.setTextSize(size);font.setTextScaleX(stretch);font.setTypeface(regular);
            font.setTextAlign(Paint.Align.CENTER);font.setColor(ink);c.drawText(DIGITS[value],x,base,font);return;
        }
        c.save();c.translate(x,base);c.scale(size*stretch/200f,size/200f);c.drawPath(digits[value],fill(ink));c.restore();
    }
    private void speed(Canvas c,boolean wide){
        int n=motion.target,old=motion.previous;
        float size=wide?(n>=100?128:181):standardSize(n,stretch),base=wide?330:272;
        if(wide&&n>=100)size=Math.min(size,218/(1.68f*stretch));
        if(n<0){
            float l=wide?470:speedLeft(n,stretch);
            c.drawLine(l,base-46,l+(wide?84:speedSpan(n,stretch)),base-46,stroke(ink,10));return;
        }
        int digits=places(n);
        float step=size*.56f*stretch,x=wide?512-step*(digits-1)/2:speedLeft(n,stretch)+step/2;
        int divisor=digits==3?100:digits==2?10:1;
        for(int i=0;i<digits;i++,divisor/=10,x+=step){
            int v=n/divisor%10,prior=old/divisor%10;
            // Keep one complete, current digit visible even if the next sample arrives early.
            digit(c,v,x,base+(prior==v?0:motion.digitOffset(size)),size);
        }
    }
    private void standard(Canvas c,Data d){
        DriveMode g=DriveMode.dashboard(d.gear);
        if(g!=null){
            left(c,g==DriveMode.R?"R":"D",60,129,21,g==DriveMode.R?g.color:ink,26,true);
            if(g!=DriveMode.R){
                c.drawLine(89,114,89,130,stroke(0xff33465a,1));
                left(c,g.name(),109,129,18,g==DriveMode.STREET?0xff4adeff:g.color,153,true);
            }
        }
        speed(c,false);
        left(c,"km/h",unitLeft(d.speed,stretch),265,20,0xffc4d5e7,64,true);
        box(c,59,311,289,317,3,0xff344258);
        if(Double.isFinite(d.watts)){
            float end=59+230*power(d.watts);
            box(c,Math.min(211,end),311,Math.max(211,end),317,3,d.watts<0?0xff4df2ba:ink);
            c.drawOval(211-4*stretch,310,211+4*stretch,318,fill(ink));
        }
        if(motion.thrust>0){
            c.save();c.translate(59,314);c.scale(.45f,1);
            shiftTrail(out,512,0);streak(c,strip,out,3,motion.thrust,false);c.restore();
        }
        left(c,d.power,59,360,23,ink,132,true);
        if(!"续航".equals(d.middleLabel))right(c,d.middle,291,360,21,0xffc1d3e8,101,true);
        cue(c,d);
        nowPlaying(c,d);
        c.drawLine(714,429,714,470,stroke(0xff354359,1));
        left(c,"本次里程",752,457,18,sub,96,false);
        right(c,d.trip+" km",963,459,25,ink,118,true);
    }
    private void cue(Canvas c,Data d){
        Cue q=d.cue;
        if(q.turn!=0){
            c.save();c.translate(755,163);c.scale(stretch*(q.turn<0?-1:1),1);
            path.rewind();
            if(q.turn==2){
                path.moveTo(0,32);path.lineTo(0,-31);path.moveTo(-19,-12);path.lineTo(0,-31);path.lineTo(19,-12);
            }else{
                path.moveTo(-22,33);path.lineTo(-22,0);path.quadTo(-22,-12,-10,-12);path.lineTo(23,-12);
                path.moveTo(5,-30);path.lineTo(23,-12);path.lineTo(5,6);
            }
            stroke(0xff54f3c5,11);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            c.drawPath(path,p);p.setStrokeCap(Paint.Cap.BUTT);p.setStrokeJoin(Paint.Join.MITER);c.restore();
            float size=Math.min(64,110/(Math.max(1,q.value.length())*.6f*stretch));
            left(c,q.value,806,184,size,ink,115,true);
            left(c,q.unit,925,184,20,0xffc5d6e9,54,true);
            left(c,q.title,714,250,26,ink,269,true);
        }else if(!q.title.isEmpty()){
            glyph(c,1,742,147,21,0xff54f3c5);
            left(c,"导航提示",781,154,19,0xff54f3c5,197,true);
            lines(c,q.title,207,24,ink);
        }else{
            glyph(c,1,747,164,28,0xff54f3c5);
            left(c,"打开导航",796,174,28,ink,184,true);
            left(c,"轻触公路或导航键",714,233,19,sub,263,false);
        }
        c.drawLine(713,280,976,280,stroke(0xff1c2b3c,1));
        if(!q.detail.isEmpty())lines(c,q.detail,327,21,0xffc1d3e8);
        else{
            left(c,d.elapsed,714,330,28,ink,263,true);
            left(c,"本次行程用时",715,364,18,sub,255,false);
        }
    }
    private void lines(Canvas c,String text,float y,float size,int tone){
        font.setTypeface(bold);font.setTextSize(size);font.setTextScaleX(stretch);
        int end=font.breakText(text,true,265,null);
        if(end>0&&Character.isHighSurrogate(text.charAt(end-1)))end--;
        if(end>=text.length()){left(c,text,714,y,size,tone,267,true);return;}
        left(c,text.substring(0,end),714,y,size,tone,267,true);
        left(c,text.substring(end),714,y+34,size,tone,267,true);
    }
    private void nowPlaying(Canvas c,Data d){
        c.save();c.scale(stretch,1,86,450);
        rect.set(56,420,116,480);
        path.rewind();path.addRoundRect(rect,12,12,Path.Direction.CW);
        c.clipPath(path);
        if(d.cover!=null&&!d.cover.isRecycled()&&(c.isHardwareAccelerated()||d.cover.getConfig()!=Bitmap.Config.HARDWARE)){
            int w=d.cover.getWidth(),h=d.cover.getHeight(),side=Math.min(w,h);
            int x=(w-side)/2,y=(h-side)/2;
            coverCrop.set(x,y,x+side,y+side);c.drawBitmap(d.cover,coverCrop,rect,fill(-1));
        }else{
            fill(-1).setShader(album);c.drawRect(rect,p);p.setShader(null);
            c.drawCircle(86,442,9,fill(0xffffecd4));
            for(int j=0;j<7;j++)c.drawLine(66+j*2,450+j*3,106-j*2,450+j*3,stroke(0x77ffddaf,1));
        }
        c.restore();
        left(c,d.title.isEmpty()?"音乐":d.title,134,445,21,ink,124,true);
        left(c,d.artist,134,474,16,sub,124,false);
        c.drawOval(350-24*stretch,425,350+24*stretch,473,fill(ink));
        glyph(c,11,287,449,12,ink);glyph(c,d.playing?14:13,350,449,13,bg);glyph(c,12,413,449,12,ink);
        float end=478+187*clamp(d.progress);
        box(c,478,448,665,451,1.5f,0xff354358);
        box(c,478,448,end,451,1.5f,0xff50e6ff);
        c.drawOval(end-4*stretch,445.5f,end+4*stretch,453.5f,fill(ink));
    }
    private void navigation(Canvas c,Data d){
        c.save();c.translate(231,241);c.scale(.88f,.88f);c.translate(-512,-265);
        for(int side=-1;side<=1;side+=2){
            path.rewind();path.moveTo(512+side*172,118);path.quadTo(512+side*226,266,512+side*172,415);
            c.drawPath(path,stroke(sub,3));
            float reading=Math.max(0,motion.ruler);
            for(int i=Math.max(0,(int)reading-13);i<=reading+13;i++){
                float y=266-(i-reading)*10;
                c.drawLine(512+side*128,y,512+side*(i%10==0?146:138),y,stroke(sub,1.5f));
            }
            c.drawLine(512+side*198,266,512+side*121,266,stroke(accent,3));
        }
        speed(c,true);c.restore();
        center(c,"km/h",DriveMode.dashboard(d.gear)==null?231:231-65*stretch,359,20,accent,100,true);
        gear(c,d.gear,231+39*stretch,352);
        box(c,82,396,382,402,3,0xff37495c);
        float end=82+300*power(d.watts);
        if(Double.isFinite(d.watts))box(c,Math.min(280,end),396,Math.max(280,end),402,3,accent);
        c.drawCircle(280,399,4,fill(ink));
        left(c,d.power,80,460,24,ink,166,true);right(c,d.trip+" km",389,460,24,ink,134,true);
    }
    private static Shader trail(float dx,float dy){
        float y=dy==0?0:422;
        return new LinearGradient(0,y,dx,y+dy,
            new int[]{0x00ff2400,0x00ff2400,0x70ff2600,0xffff4010,0xffff9829,0xffffedbc,0x00ff6200,0x00ff6200},
            new float[]{0,.12f,.48f,.72f,.83f,.88f,.92f,1},Shader.TileMode.REPEAT);
    }
    private void shiftTrail(Shader shader,float dx,float dy){
        travel.setTranslate(dx*(motion.phase-.88f),dy*(motion.phase-.88f));
        shader.setLocalMatrix(travel);
    }
    private void streak(Canvas c,Path rail,Shader shader,float width,float force,boolean day){
        // Layer narrow strokes instead of allocating blur surfaces for every frame.
        int red=day?0xffd92305:0xffff3609;
        c.drawPath(rail,stroke(Palette.alpha(red,(int)(26*force)),width*4));
        c.drawPath(rail,stroke(Palette.alpha(red,(int)(76*force)),width*2));
        c.drawPath(rail,stroke(Palette.alpha(red,(int)(200*force)),width*.76f));
        stroke(-1,width).setShader(shader);p.setAlpha((int)(255*force));
        c.drawPath(rail,p);p.setShader(null);
    }
    private void floorGlow(Canvas c,int tone,float amount,boolean day){
        if(amount<=0)return;
        fill(-1).setShader(glows[tone]);p.setAlpha((int)((day?84:190)*amount));
        c.save();c.scale(1,.57f,512,574);c.drawRect(0,0,1024,DOCK,p);c.restore();p.setShader(null);
    }
    // Two offset ribbons stay below the readings. Split alternate strands once,
    // so smart casting can draw the same silhouette with fewer strokes.
    private static final class Ribbon {
        final Path core=new Path(),detail=new Path(),rim=new Path();
        Ribbon(boolean rear){
            for(int i=0;i<=12;i++){
                float t=i/12f;
                Path path=i==0?rim:(i&1)==0?core:detail;
                if(rear){
                    path.moveTo(-80,458+42*t);
                    path.cubicTo(164,339+95*t,327,493-54*t,523,479-34*t);
                    path.cubicTo(728,464-14*t,786,372+69*t,1104,419+44*t);
                }else{
                    path.moveTo(-80,392+56*t);
                    path.cubicTo(172,405+33*t,287,482-45*t,492,451+39*t);
                    path.cubicTo(744,413+128*t,900,517-96*t,1104,382+58*t);
                }
            }
        }
    }
    private void ribbon(Canvas c,Ribbon layer,float x,float y,int color,float strength,boolean full){
        c.save();c.translate(x,y);
        c.drawPath(layer.core,stroke(Palette.alpha(color,(int)((full?57:86)*strength)),1.1f));
        if(full)c.drawPath(layer.detail,stroke(Palette.alpha(color,(int)(48*strength)),.9f));
        c.drawPath(layer.rim,stroke(Palette.alpha(color,(int)(24*strength)),5));
        c.drawPath(layer.rim,stroke(Palette.alpha(color,(int)(171*strength)),1.5f));
        c.restore();
    }
    private void waves(Canvas c,Data d,long now,boolean day,boolean regen,float boost){
        float angle=LightwingMotion.wavePhase(now);
        float x=(float)Math.cos(angle),y=(float)Math.sin(angle);
        boolean full=d.effects!=DeckTiming.Dial.SMART;
        float strength=1-.78f*boost;
        int far=day?0xff2276b2:0xff3785ff;
        int near=day?0xff008692:0xff4ceaff;
        if(regen){far=day?0xff168774:0xff13b687;near=day?0xff00895f:0xff79ffbb;}
        ribbon(c,backWave,-46*x,10*y,Palette.mix(far,tones[1],boost),strength*.83f,full);
        ribbon(c,frontWave,36*y,-12*x,Palette.mix(near,tones[1],boost),strength,full);
    }
    private void dial(Canvas c,Data d,long now,boolean day){
        float boost=motion.thrust;
        boolean regen=d.speed>0&&d.watts<0;
        int tone=regen?2:0;
        int glow=regen?(day?0xff008458:0xff42efaf):Palette.mix(accent,day?0xffd62708:0xffff5526,boost);
        c.save();c.clipRect(0,0,1024,DOCK);
        floorGlow(c,tone,1-boost,day);floorGlow(c,1,boost,day);
        waves(c,d,now,day,regen,boost);
        if(boost>0){
            shiftTrail(up,0,-296);shiftTrail(out,512,0);
            c.save();c.translate(512,0);
            for(int side=0;side<2;side++){
                if(!d.single)streak(c,filaments,out,2.3f,boost*.8f,day);
                streak(c,wake,out,4+boost*2,boost,day);
                c.scale(-1,1);
            }
            c.restore();
        }
        c.restore();
        int mid=274;
        for(int side=-1;side<=1;side+=2){
            c.save();c.translate(512,0);c.scale(side,1);
            c.drawPath(arc,stroke(sub,3));
            if(boost>0)streak(c,arc,up,4+boost*3,boost,day);
            c.restore();
            float reading=Math.max(0,motion.ruler);
            for(int i=Math.max(0,(int)reading-14);i<=reading+14;i++){
                float y=mid-(i-reading)*9;
                int x=512+side*130;
                int color=(sub&0xffffff)|((int)(255*clamp((132-Math.abs(mid-y))/44))<<24);
                c.drawLine(x,y,x+side*(i%10==0?18:10),y,stroke(color,i%10==0?2.4f:1.4f));
                if(i%10==0&&i/10<marks.length&&Math.abs(y-mid)<105&&Math.abs(y-mid)>8)center(c,marks[i/10],512+side*168,y+6,15,color,45,true);
            }
            c.drawLine(512+side*197,mid,512+side*123,mid,stroke(glow,3));
            path.rewind();path.moveTo(512+side*118,mid);path.rLineTo(side*7,5);path.rLineTo(0,-10);c.drawPath(path,fill(glow));
        }
        speed(c,true);center(c,"km/h",512,374,21,sub,122,true);
        gear(c,d.gear,512,407);
        left(c,"本次里程",75,190,19,sub,204,false);left(c,d.trip+" km",75,252,d.trip.length()>5?31:d.trip.length()>4?39:44,ink,208,true);
        left(c,"骑行时间",75,328,18,sub,196,false);left(c,d.elapsed,75,373,32,ink,198,true);
        right(c,d.powerLabel,949,190,19,sub,205,false);right(c,d.power,949,252,d.power.length()>8?31:d.power.length()>7?37:42,ink,212,true);
        right(c,d.middleLabel,949,328,18,sub,196,false);right(c,d.middle,949,373,32,ink,204,true);
        box(c,75,274,273,280,3,0x60758eac);box(c,751,274,949,280,3,0x60758eac);
        if(d.seconds>=0){
            float f=(d.seconds%60)/60f;
            box(c,75,274,75+198*f,280,3,ink);
        }
        float zero=751+198*.66f,end=751+198*power(d.watts);
        if(Double.isFinite(d.watts)){
            box(c,Math.min(zero,end),274,Math.max(zero,end),280,3,glow);
            c.drawCircle(zero,277,4,fill(ink));
        }
    }
}
