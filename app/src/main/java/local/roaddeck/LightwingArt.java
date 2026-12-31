package local.roaddeck;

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
    static final int MAP_L=MAP_LEFT,MAP_T=MAP_TOP,MAP_R=1024,MAP_B=DOCK;
    static final Layer UNDERLAY=(c,w,h)->{};
    interface Layer {void draw(Canvas c,int width,int height);}
    static final class Data {
        int speed=-1,phone=-1,peak=-1,percent=-1;
        long seconds=-1;
        double watts=Double.NaN;
        DriveMode gear=DriveMode.MISSING;
        String clock="",status="",trip="—",elapsed="—",middle="—",middleLabel="电池电压",
            power="—",powerLabel="实时功率",soc="—",front="—",rear="—",title="",artist="",head="",body="";
        Bitmap cover;
        float progress,selection;
        int page;
        boolean playing,trail,map,day,single,dim,instant;
        DeckTiming.Dial effects=DeckTiming.Dial.FULL;
        int accent=0xff57dce6;
        private boolean sample;
    }
    static Data demo(){
        Data d=new Data();d.sample=true;d.map=true;d.speed=46;d.phone=86;d.peak=68;
        d.percent=82;d.seconds=1296;d.gear=DriveMode.STREET;d.clock="14:28";d.status="示例数据";d.trip="12.6";d.elapsed="00:21:36";
        d.middle="79.4 V";d.power="1.35 kW";d.watts=1350;d.soc="82%";d.front="2.4 bar";d.rear="2.6 bar";
        d.title="追光而行";d.artist="极昼电台";d.progress=.38f;d.playing=true;
        d.head="300 米";d.body="右转进入滨海大道";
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
    private final Shader darkFog=Studio.fade(MAP_L,0,512,0,0xff04090f,0x0004090f).getShader();
    private final Path waves=new Path();
    private final Path arc=new Path(),wake=new Path(),filaments=new Path(),strip=new Path();
    private final Matrix travel=new Matrix();
    private final Shader up=trail(0,-296),out=trail(512,0);
    private final RectF rect=new RectF();
    private final Rect coverCrop=new Rect();
    private final LightwingMotion motion=new LightwingMotion();
    private final Shader fog=Studio.fade(MAP_L,0,518,0,0xfff5fafb,0x00f5fafb).getShader();
    private final Shader water=Studio.fade(0,80,0,500,0xffe7edee,0xffc9e5e5).getShader();
    private final Shader album=Studio.fade(0,431,0,484,0xff152546,0xfffa9f75,0xff281b42).getShader();
    private final Shader[] glows=new Shader[3];
    private final int[] tones={0xff0088e2,0xffff330c,0xff10c98c};
    private int ink,sub,accent,bg;
    private float stretch;
    LightwingArt(){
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
        for(int i=0;i<38;i++){
            float y=i*2.32f,crest=24*(float)Math.sin(i*.06);
            waves.moveTo(-10,355+y);waves.cubicTo(252,344+y+crest,270,531-y*.35f,512,528-y*.29f);
            waves.cubicTo(780,531-y*.35f,772,344+y-crest,1034,355+y);
        }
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
    void draw(Canvas c,int width,int height,Data d,boolean wide,long now,boolean enabled,Layer layer){
        if(width<=0||height<=0)return;
        boolean light=d.page==0&&(wide?d.day:!d.dim);
        bg=light?0xfff5fafb:0xff04090f;ink=light?0xff0b2c3a:0xfff4f9ff;
        sub=light?0xff416370:0xffadc4da;accent=light?0xff007d71:d.accent;
        int save=c.save();
        c.clipRect(0,0,width,height);
        c.scale(width/1024f,height/600f);
        stretch=aspect(width,height);
        if(layer==UNDERLAY)c.save();
        if(layer==UNDERLAY)c.clipOutRect(MAP_L,MAP_T,MAP_R,MAP_B);
        c.drawRect(0,0,1024,600,fill(bg));
        if(layer==UNDERLAY)c.restore();
        motion.update(d.speed,now,enabled&&!d.instant);
        motion.drive(d.speed,d.watts,now,enabled&&d.effects!=DeckTiming.Dial.OFF&&d.page==0);
        if(d.page==1&&d.map)navigation(c,d);
        else if(d.page==0){
            if(wide)dial(c,d,enabled&&d.effects==DeckTiming.Dial.FULL?now:0,light);else atlas(c,d,layer,light);
        }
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
        left(c,d.middle,185,47,19,sub,185,false);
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
    private void atlas(Canvas c,Data d,Layer layer,boolean light){
        if(d.sample)sampleMap(c,light);
        else if(layer!=null){
            int l=d.map?MAP_L:354,t=d.map?MAP_T:180,r=d.map?MAP_R:908,b=d.map?MAP_B:413;
            if(layer!=UNDERLAY){
                c.save();c.translate(l,t);c.clipRect(0,0,r-l,b-t);
                c.scale(stretch,1);
                layer.draw(c,Math.round((r-l)/stretch),b-t);
                c.restore();
            }
            if(d.map){
                fill(-1).setShader(light?fog:darkFog);
                c.drawRect(l,t,518,b,p);p.setShader(null);
            }
        }else if(!d.map||d.trail){
            c.save();c.clipRect(344,80,1024,502);
            for(int i=0;i<22;i++){
                path.rewind();path.moveTo(348,340+i*6);
                path.cubicTo(605,400+i*8,772,120+i*7,1060,210+i*8);
                c.drawPath(path,stroke((accent&0xffffff)|0x21000000,1.2f));
            }
            c.restore();
            glyph(c,1,661,282,37,accent);
            center(c,d.trail?"本次轨迹":"打开导航",661,362,22,ink,250,true);
        }else center(c,"等待地图画面",640,310,21,sub,270,false);
        gear(c,d.gear,65+57*stretch,123);
        speed(c,false);
        left(c,"km/h",unitLeft(d.speed,stretch),d.speed<0?234:268,22,sub,65,true);
        if(motion.thrust>0){
            c.save();c.translate(65,296);c.scale(.42f,1);
            shiftTrail(out,512,0);
            streak(c,strip,out,3,motion.thrust,light);
            c.restore();
        }
        if(d.head.isEmpty()){
            left(c,d.elapsed,65,351,39,ink,228,true);
            left(c,"本次行程用时",66,393,21,sub,225,false);
        }else{
            glyph(c,1,83,339,17,accent);
            left(c,d.head,110,349,28,accent,207,true);
            left(c,d.body,65,390,21,ink,273,false);
        }
        for(int i=-1;i<3;i++){
            int y=i<0?SEARCH_Y:cameraY(i);
            float radius=28*stretch;
            box(c,TOOL_X-radius,y-24,TOOL_X+radius,y+32,18,0x18062433);
            box(c,TOOL_X-radius,y-28,TOOL_X+radius,y+28,18,light?-1:0xff182f40);
            if(i<0)glyph(c,6,TOOL_X,y,16,accent);
            else if(!d.map)glyph(c,i==0?7:i==1?8:1,TOOL_X,y,16,ink);
            else if(i==2)glyph(c,10,TOOL_X,y,17,accent);
            else{
                c.drawLine(TOOL_X-9*stretch,y,TOOL_X+9*stretch,y,stroke(ink,2.2f));
                if(i==0)c.drawLine(TOOL_X,y-9,TOOL_X,y+9,stroke(ink,2.2f));
            }
        }
        box(c,50,425,465,502,25,0x0c052032);box(c,50,420,465,497,25,light?0xfffefefe:0xff172a3b);
        c.save();c.scale(stretch,1,89,458);
        rect.set(61,430,117,486);
        path.rewind();path.addRoundRect(rect,15,15,Path.Direction.CW);
        c.save();c.clipPath(path);
        if(d.cover!=null&&!d.cover.isRecycled()&&(c.isHardwareAccelerated()||d.cover.getConfig()!=Bitmap.Config.HARDWARE)){
            int w=d.cover.getWidth(),h=d.cover.getHeight(),side=Math.min(w,h);
            int x=(w-side)/2,y=(h-side)/2;
            coverCrop.set(x,y,x+side,y+side);
            c.drawBitmap(d.cover,coverCrop,rect,fill(-1));
        }else{
            fill(-1).setShader(album);c.drawRect(rect,p);p.setShader(null);
            c.drawCircle(89,457,9,fill(0xffffecd4));
            for(int j=0;j<6;j++)c.drawLine(75+j,469+j*3,103-j,469+j*3,stroke(0xaaffddaf,1));
        }
        c.restore();c.restore();
        float title=102+28*stretch;
        left(c,d.title.isEmpty()?"音乐":d.title,title,451,20,ink,264-title,true);
        left(c,d.artist,title,476,16,sub,264-title,false);
        box(c,title,485,264,488,1.5f,0x30488b90);
        box(c,title,485,title+(264-title)*clamp(d.progress),488,1.5f,accent);
        c.drawOval(354-25*stretch,434,354+25*stretch,484,fill(ink));glyph(c,11,294,459,13,ink);
        glyph(c,d.playing?14:13,354,459,13,bg);glyph(c,12,414,459,13,ink);
    }
    // The synthetic road and vehicle marker are reachable only from the sample factory.
    private void sampleMap(Canvas c,boolean light){
        c.save();c.clipRect(220,80,1024,512);
        fill(-1).setShader(water);c.drawRect(220,80,1024,512,p);p.setShader(null);
        c.save();c.rotate(-17,645,274);
        for(int x=200;x<1200;x+=45)for(int y=20;y<600;y+=40)box(c,x,y,x+34,y+29,4,0x14728f92);
        for(int x=288;x<1200;x+=135)c.drawLine(x,-90,x,690,stroke(-1,8));
        for(int y=95;y<600;y+=120)c.drawLine(200,y,1200,y,stroke(-1,10));
        c.restore();
        path.rewind();path.moveTo(330,500);path.cubicTo(653,241,755,541,1000,0);
        c.drawPath(path,stroke(0xffb8e7d3,160));c.drawPath(path,stroke(0xff9fdfed,130));
        path.rewind();path.moveTo(319,433);path.lineTo(536,227);path.lineTo(814,227);path.lineTo(1050,172);
        path.moveTo(403,466);path.lineTo(559,318);path.lineTo(736,318);path.lineTo(1030,385);
        path.moveTo(614,102);path.lineTo(614,516);
        c.drawPath(path,stroke(0xffbbcace,24));c.drawPath(path,stroke(-1,21));
        path.rewind();path.moveTo(614,354);path.lineTo(614,247);path.quadTo(614,227,635,227);
        path.lineTo(814,227);path.lineTo(1050,172);
        c.drawPath(path,stroke(0xff00756b,19));c.drawPath(path,stroke(0xff12bd94,14));
        for(int x=671;x<821;x+=47)center(c,"›",x,233,20,-1,19,true);
        left(c,"滨海大道",710,207,17,0xff566d78,122,false);left(c,"滨海公园",836,417,16,0xff247a6a,135,false);
        c.save();c.scale(stretch,1,614,350);
        c.drawCircle(614,350,48,fill(0x332b8dff));
        path.rewind();path.moveTo(614,310);path.lineTo(643,379);path.lineTo(614,367);path.lineTo(585,379);path.close();
        c.drawPath(path,stroke(-1,8));c.drawPath(path,fill(0xff2186ff));
        c.restore();
        fill(-1).setShader(fog);c.drawRect(220,80,518,512,p);p.setShader(null);
        if(!light)c.drawColor(0x98071829);
        c.restore();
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
    private void dial(Canvas c,Data d,long now,boolean day){
        float boost=motion.thrust;
        boolean regen=d.speed>0&&d.watts<0;
        int tone=regen?2:0;
        int glow=regen?(day?0xff008458:0xff42efaf):Palette.mix(accent,day?0xffd62708:0xffff5526,boost);
        float phase=now%6000*(float)(Math.PI/3000);
        c.save();c.clipRect(0,0,1024,DOCK);
        floorGlow(c,tone,1-boost,day);floorGlow(c,1,boost,day);
        c.save();c.translate(0,12*(float)Math.sin(phase));
        c.drawPath(waves,stroke(Palette.alpha(Palette.mix(tones[tone],tones[1],boost),(int)(81-60*boost)),1));
        c.restore();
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
