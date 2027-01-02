package local.roaddeck;

import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import static local.roaddeck.CastLayout.*;
import static local.roaddeck.CastPage.*;

/** Native panel pixels. All drawing (including app icons) finishes on the UI thread. */
final class CastRenderer {
    interface Shell {void castHome(Canvas canvas,Bitmap map);}
    private final TextPaint pen=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint filter=new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF dst=new RectF();
    private final Path clip=new Path();
    private final Drawable[] symbols=new Drawable[16];
    private final String[] names={"桌面","导航","音乐","应用","设置"};
    private final int[] glyph={0,1,2,4,5};
    private final java.text.SimpleDateFormat time=new java.text.SimpleDateFormat("HH:mm",java.util.Locale.ROOT);
    private long minute=-1;
    private String clock;
    private Canvas c;
    private CastPage p;
    private Palette theme;
    private int w,h,fg,muted,paper,accent,wash;
    private Bitmap map;
    private NavLayout nav;
    private NavArt art;
    private Palette navTheme;
    private Bitmap landscape;

    void draw(Canvas canvas,CastLayout layout,CastPage data,Palette palette,Bitmap surface){
        draw(canvas,layout,data,palette,surface,null,null);
    }
    void draw(Canvas canvas,CastLayout layout,CastPage data,Palette palette,Bitmap surface,Shell wing,MistHome mist){
        c=canvas;p=data;theme=palette;map=surface;
        w=layout.w;h=layout.h;fg=theme.tint(0xfffffaf1);muted=theme.muted;accent=theme.settingsAccent();
        paper=theme.id==Palette.MIST?0xfffffcf7:Palette.alpha(theme.panel,255);
        wash=Palette.mix(paper,accent,.12f);
        int save=c.save();
        try{
            if(wing!=null&&!layout.fullscreen){
                wing.castHome(c,null);
                boolean mapPanel=p.kind==Kind.MAP;
                int x=mapPanel?432:32,y=LightwingMotion.y(mapPanel?72:76,layout.height);
                w=(mapPanel?998:992)-x;h=LightwingMotion.y(mapPanel?506:508,layout.height)-y;
                c.translate(x,y);
            }else{
                c.drawColor(theme.base);
                c.clipRect(0,0,WIDTH,layout.bottom);
                if(!layout.fullscreen)shell(layout,mist);
                c.translate(layout.x,layout.y);
            }
            c.clipRect(0,0,w,h);
            switch(p.kind){
                case NAV:navigation();break;
                case MAP:case DRIVE:mapPage();break;
                case MUSIC:music();break;
                case APPS:apps();break;
                case APP_INFO:info();break;
                case SETTINGS:settings();break;
                case GALLERY:gallery();break;
                case BOARD:case CONTROLLER:meters();break;
                case BIKES:case LOCATION:vehicles();break;
                case PROFILE:profile();break;
            }
        }finally{
            c.restoreToCount(save);
            if(theme.dim){c.save();c.clipRect(0,0,WIDTH,layout.bottom);c.drawColor(0x50000000);c.restore();}
            c=null;p=null;map=null;
        }
    }
    private void box(float x,float y,float width,float height,int color){
        pen.setColor(color);float r=Math.min(height*.42f,theme.radius(17));
        c.drawRoundRect(x,y,x+width,y+height,r,r,pen);
    }
    private void word(String s,float x,float y,float size,float width,int color,boolean bold){
        if(s==null||s.isEmpty()||width<1)return;
        pen.setColor(color);pen.setTextAlign(Paint.Align.CENTER);
        pen.setTypeface(ThemeType.metric(theme.id,bold?1:0));pen.setTextSize(size);
        float length=pen.measureText(s);
        if(length>width){
            pen.setTextSize(Math.max(size*.78f,size*width/length));
            s=TextUtils.ellipsize(s,pen,width,TextUtils.TruncateAt.END).toString();
        }
        c.drawText(s,x,y-(pen.ascent()+pen.descent())*.5f,pen);
    }
    private void symbol(int id,float x,float y,float size,int color){
        Drawable d=symbols[id];
        if(d==null){d=symbols[id]=Studio.icon(id,color,32);d.setBounds(0,0,32,32);}
        d.setTint(color);icon(d,x,y,size);
    }
    private boolean icon(Drawable d,float x,float y,float size){
        if(d==null)return false;
        if(d instanceof BitmapDrawable)return picture(((BitmapDrawable)d).getBitmap(),x-size/2,y-size/2,size,size,6);
        Rect b=d.getBounds();
        if(b.isEmpty())return false;
        float scale=size/Math.max(b.width(),b.height());
        int save=c.save();
        try{
            c.translate(x,y);c.scale(scale,scale);c.translate(-b.exactCenterX(),-b.exactCenterY());
            d.draw(c);return true;
        }catch(RuntimeException unsupported){return false;}
        finally{c.restoreToCount(save);}
    }
    private boolean picture(Bitmap b,float x,float y,float width,float height,int radius){
        if(b==null||b.isRecycled()||b.getConfig()==Bitmap.Config.HARDWARE)return false;
        float scale=Math.min(width/b.getWidth(),height/b.getHeight());
        float dx=(width-b.getWidth()*scale)/2,dy=(height-b.getHeight()*scale)/2;
        dst.set(x+dx,y+dy,x+width-dx,y+height-dy);
        if(radius>0){
            clip.rewind();clip.addRoundRect(dst,radius,radius,Path.Direction.CW);
            c.save();c.clipPath(clip);
        }
        c.drawBitmap(b,null,dst,filter);
        if(radius>0)c.restore();
        return true;
    }
    private void shell(CastLayout l,MistHome mist){
        if(mist!=null)mist.castShell(c,l);
        else rail(l);
        long now=System.currentTimeMillis();
        if(minute!=now/60000){minute=now/60000;clock=time.format(new java.util.Date(now));}
        float y=l.y*.49f;
        word(clock,45+l.x,y,26,90,fg,true);
        word(Palette.TAGS[theme.id],l.x+177,y,17,138,accent,true);
        word(p.fix,510,y,17,256,muted,false);
        word(p.speed+"  km/h",743,y,20,152,fg,true);
        if(mist==null){
            symbol(9,870,y,23,accent);
            word("控制中心",941,y,18,110,fg,true);
        }
    }
    private void rail(CastLayout l){
        int active;
        switch(p.kind){
            case NAV:case MAP:case DRIVE:active=1;break;
            case MUSIC:active=2;break;
            case APP_INFO:case APPS:active=3;break;
            default:active=4;
        }
        float slot=(l.bottom-20)/5f,x=l.rail/2f;
        for(int i=0;i<5;i++){
            boolean on=i==active;
            int color=on?theme.ink:muted;
            float y=10+(i+.5f)*slot;
            if(on)box(12,y-slot/2+3,l.rail-24,slot-6,theme.accent);
            symbol(glyph[i],x,y-11,slot*.31f,color);
            word(names[i],x,y+slot*.19f,17,70,color,on);
        }
    }
    private void row(Cells cells,int first,int count,int x,int y,int width,int height){
        for(int i=0;i<count&&first+i<cells.size;i++){
            int left=x+offset(i,width,count,7),size=extent(i,width,count,7);
            Cell item=cells.get(first+i);
            int color=item.selected?theme.ink:item.enabled?fg:muted;
            box(left,y,size,height,item.selected?theme.accent:item.enabled?wash:Palette.mix(paper,theme.base,.65f));
            word(item.text,left+size/2f,y+height/2f,Math.min(19,height*.44f),size-12,color,item.selected);
        }
    }
    private void row(Cells cells,int x,int y,int width,int height){
        row(cells,0,cells.size,x,y,width,height);
    }
    private void navigation(){
        if(nav==null||nav.width!=w||nav.height!=h||theme!=navTheme){
            nav=new NavLayout(w,h,Math.min(w/600f,h/230f));
            art=new NavArt(nav,theme,ThemeType.face(theme.id,2),ThemeType.metric(theme.id,1));
            landscape=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            art.base(new Canvas(landscape));navTheme=theme;
        }
        c.drawBitmap(landscape,0,0,null);art.readings(c,p.speed);
        for(int i=0;i<Math.min(p.items.size,nav.keys.length);i++){
            NavLayout.Box b=nav.keys[i];
            c.save();c.translate(b.x,b.y);c.clipRect(0,0,b.w,b.h);
            art.key(c,i,p.items.get(i).text);c.restore();
        }
        NavLayout.Box b=nav.cue;
        if(p.notes.size>0){
            box(b.x,b.y,b.w,b.h,paper);
            int slot=b.h/p.notes.size;
            for(int i=0;i<p.notes.size;i++){
                String label=p.notes.get(i).text;
                int size=i==1?22:17,color=i==1?fg:i==0?accent:muted;
                int y=b.y+i*slot+slot/2;
                pen.setTypeface(ThemeType.metric(theme.id,1));pen.setTextSize(size);
                int end=pen.breakText(label,true,b.w-18,null);
                if(end>0&&end<label.length()&&slot>size*2+6){
                    word(label.substring(0,end),b.cx(),y-size*.56f,size,b.w-14,color,true);
                    word(label.substring(end),b.cx(),y+size*.56f,size,b.w-14,color,true);
                }else word(label,b.cx(),y,size,b.w-14,color,true);
            }
        }else if(p.trail!=null){
            c.save();c.translate(b.x,b.y);c.clipRect(0,0,b.w,b.h);
            p.trail.castRoute(c,b.w,b.h);c.restore();
        }
    }
    private void controls(float x,float y,float size){
        symbol(11,x-size*1.34f,y,size*.55f,fg);
        pen.setColor(theme.accent);c.drawCircle(x,y,size*.5f,pen);
        symbol(p.playing?14:13,x,y,size*.52f,theme.ink);
        symbol(12,x+size*1.34f,y,size*.55f,fg);
    }
    private void player(int x,int width,int height,boolean small){
        box(x,0,width,height,paper);
        float cx=x+width*.5f,side=Math.min(height*.39f,width*.65f),top=height*.061f;
        float coverX=small?cx:x+width*.25f,mid=small?top+side/2:height*.36f;
        if(!small)side=Math.min(height*.50f,width*.39f);
        if(!picture(p.image,coverX-side/2,mid-side/2,side,side,theme.radius(18))){
            pen.setColor(wash);c.drawCircle(coverX,mid,side/2,pen);
            for(int j=1;j<5;j++){
                pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(1);pen.setColor(Palette.alpha(accent,72));
                c.drawCircle(coverX,mid,side*(.28f+.044f*j),pen);
            }
            pen.setStyle(Paint.Style.FILL);symbol(2,coverX,mid,side*.28f,accent);
        }
        float tx=small?cx:x+width*.72f,tw=small?width-28:width*.49f;
        word(p.title,tx,height*(small?.53f:.30f),small?23:30,tw,fg,true);
        word(p.subtitle,tx,height*(small?.62f:.42f),18,tw,muted,false);
        if(!small)word(p.provider,tx,height*.17f,17,tw,accent,true);
        float left=x+25,right=x+width-25,py=height*(small?.706f:.70f);
        box(left,py,right-left,5,wash);box(left,py,(right-left)*Math.max(0,Math.min(1,p.progress)),5,accent);
        word(p.elapsed,left+29,py+19,15,60,muted,false);word(p.duration,right-29,py+19,15,60,muted,false);
        controls(cx,height*.86f,Math.min(76,height*.19f));
    }
    private void mapPage(){
        boolean drive=p.kind==Kind.DRIVE,split=!drive&&p.split;
        int area=split?w*65/100:w,bar=drive?76:57,space=h-bar;
        box(0,0,area,space,paper);
        if(!picture(map,0,0,area,space,0))word("等待地图画面",area/2f,space/2f,20,area,muted,false);
        if(drive){
            word(p.title,w*.259f,h-51,23,w*.49f,fg,true);
            word(p.subtitle,w*.259f,h-22,18,w*.49f,muted,false);
            controls(w*.64f,h-38,52);
            row(p.actions,w-242,h-65,230,54);
        }else row(p.actions,0,h-49,area,48);
        if(split)player(area+12,w-area-12,h,true);
    }
    private void list(Cells cells,int index,int x,int y,int width,int height){
        int n=Math.min(cells.size,Math.max(1,height/52)),start=first(cells.size,n,index);
        for(int i=0;i<n;i++){
            int top=y+offset(i,height,n,6),size=extent(i,height,n,6);
            float cy=top+size/2f;
            Cell item=cells.get(start+i);
            int color=item.selected?theme.ink:fg;
            box(x,top,width,size,item.selected?theme.accent:paper);
            if(item.selected&&item.icon!=null){
                pen.setColor(paper);c.drawCircle(x+29,cy,19,pen);
            }
            boolean has=icon(item.icon,x+29,cy,31);
            int l=has?50:10,r=item.value.isEmpty()?10:73;
            word(item.text,x+(width+l-r)/2f,cy,19,width-l-r,color,true);
            word(item.value,x+width-37,cy,14,66,item.selected?color:accent,false);
        }
    }
    private void music(){
        if(theme.id==Palette.WING&&!theme.photo&&!p.split){
            float size=Math.min(w*.36f,h*.82f),x=w*.64f;
            int y=h/2;
            if(!picture(p.image,w*.208f-size/2,y-size/2,size,size,24)){
                box(w*.208f-size/2,y-size/2,size,size,wash);symbol(2,w*.208f,y,size*.4f,accent);
            }
            word(p.provider,x,h*.084f,18,w*.43f,accent,false);
            word(p.title,x,h*.23f,35,w*.46f,fg,true);word(p.subtitle,x,h*.37f,20,w*.44f,muted,false);
            controls(x,h*.55f,Math.min(74,h*.18f));
            box(x-146,h*.73f,292,6,wash);box(x-146,h*.73f,292*LightwingMotion.clamp(p.progress),6,accent);
            word(p.elapsed,x-186,h*.73f,16,75,muted,false);word(p.duration,x+186,h*.73f,16,75,muted,false);
            row(p.actions,(int)x-211,h-50,422,47);return;
        }
        int side=w*30/100;
        String count=p.items.size>(h-50)/52?"  "+(p.index+1)+" / "+p.items.size:"";
        word("播放来源"+count,side*.3f,23,21,side*.56f,fg,true);
        word("＋ 添加",side*.79f,23,17,side*.4f,accent,true);
        list(p.items,p.index,0,50,side,h-50);
        int x=side+13;
        player(x,w-x,h-(p.actions.size==0?0:59),false);
        row(p.actions,x,h-49,w-x,49);
    }
    private void apps(){
        if(theme.id==Palette.WING&&!theme.photo){
            word("应用",55,24,27,99,fg,true);
            for(int i=0;i<p.tabs.size;i++){
                Cell tab=p.tabs.get(i);
                float x=240+155*i;
                if(tab.selected)box(x-68,5,136,38,wash);
                word(tab.text,x,24,18,132,tab.selected?accent:muted,tab.selected);
            }
        }else row(p.tabs,0,0,w-182,48);
        if(!p.title.isEmpty())word("‹    "+p.title+"    ›",w-88,24,21,166,fg,true);
        if(p.items.size==0)word(p.status,w/2f,h*.54f,22,w-30,muted,false);
        for(int i=0;i<p.items.size;i++){
            int col=i%p.columns,r=i/p.columns;
            int x=offset(col,w,p.columns,10),y=60+offset(r,h-60,p.rows,10);
            int width=extent(col,w,p.columns,10),height=extent(r,h-60,p.rows,10);
            float cx=x+width*.5f,cy=y+height*.39f,size=Math.min(72,height*.54f);
            if(theme.id==Palette.WING&&!theme.photo){
                box(cx-size*.55f,cy-size*.55f,size*1.1f,size*1.1f,wash);
                size*=.86f;
            }else box(x,y,width,height,paper);
            Cell cell=p.items.get(i);
            if(!icon(cell.icon,cx,cy,size))symbol(4,cx,cy,size*.8f,accent);
            word(cell.text,cx,y+height*.815f,Math.min(19,height*.22f),width-12,fg,true);
        }
    }
    private void info(){
        int side=w*35/100;
        box(0,0,side,h,paper);icon(p.hero,side/2f,h*.40f,h*.33f);
        word(p.title,side/2f,h*.73f,25,side-20,fg,true);
        lines(p.actions,0,Math.min(2,p.actions.size),side+16,h/5,w-side-16,h/3);
        row(p.actions,2,p.actions.size-2,side+36,h*63/100,w-side-72,64);
    }
    private void lines(Cells cells,int start,int count,int x,int y,int width,int height){
        if(count==0)return;
        float slot=(float)height/count;
        for(int i=0;i<count;i++){
            String s=cells.get(start+i).text;
            word(s,x+width*.5f,y+(i+.5f)*slot,Math.min(slot*.7f,i==0?22:18),width-16,i==0?fg:muted,i==0);
        }
    }
    private void settings(){
        boolean wing=theme.id==Palette.WING&&!theme.photo;
        int side=wing?228:178,space=w-side-12,n=p.items.size;
        if(wing){
            word("设置",54,23,26,94,fg,true);
            pen.setColor(wash);c.drawRect(side,7,side+1,h-7,pen);
            for(int i=0;i<p.tabs.size;i++){
                Cell tab=p.tabs.get(i);
                float slot=(h-54f)/p.tabs.size,cy=54+slot*(i+.5f);
                int color=tab.selected?accent:muted;
                if(tab.selected){
                    box(5,cy-slot*.39f,side-25,slot*.78f,wash);
                    box(5,cy-slot*.2f,3,slot*.4f,accent);
                }
                symbol(i==0?0:i==1?1:i==2?5:4,39,cy,23,color);
                word(tab.text,122,cy,19,125,color,tab.selected);
            }
        }else for(int i=0;i<p.tabs.size;i++)row(p.tabs,i,1,0,offset(i,h,p.tabs.size,9),side,extent(i,h,p.tabs.size,9));
        boolean desktop=p.index==0;
        if(desktop&&wing){
            word(Palette.NAMES[Palette.WING],side+118,23,25,209,fg,true);
            for(int i=0;i<n;i++){
                float slot=(h-48f)/n,cy=48+slot*(i+.5f);
                Cell item=p.items.get(i);
                word(item.text,side+128,cy,19,212,fg,false);
                word(item.value,w-152,cy,18,285,accent,false);
                pen.setColor(wash);c.drawRect(side+30,cy+slot/2-1,w-24,cy+slot/2,pen);
            }
            return;
        }
        int bands=desktop?3:rows(n,2);
        for(int i=0;i<n;i++){
            boolean full=desktop?i<2:i==n-1&&n%2==1;
            int band=desktop?Math.min(2,i):i/2;
            int x=side+12+(full?0:offset(i%2,space,2,9)),y=offset(band,h,bands,8);
            int width=full?space:extent(i%2,space,2,9),height=extent(band,h,bands,8);
            Cell item=p.items.get(i);boolean hero=desktop&&i==0;
            box(x,y,width,height,hero?wash:paper);
            float cy=y+height*.5f;
            icon(item.icon,x+35,cy,hero?36:26);
            int l=x+59,room=width-77;
            int label=item.value.isEmpty()?Math.min(157,room):room/2;
            word(item.text,l+label*.5f,cy,hero?26:20,label,fg,true);
            word(item.value,l+(label+room)*.5f,cy,hero?20:17,room-label-4,accent,false);
        }
    }
    private void gallery(){
        int width=w*68/100,space=h-59;
        box(0,0,width,space,paper);
        if(p.hero instanceof BitmapDrawable)picture(((BitmapDrawable)p.hero).getBitmap(),8,8,width-16,space-75,12);
        word(p.title,width*.22f,space-33,21,width*.38f,fg,true);
        word(p.status,width*.49f,space-33,16,77,muted,false);
        row(p.actions,width-241,space-55,231,44);
        list(p.items,p.index,width+14,0,w-width-14,space);
        row(p.notes,0,h-49,w,49);
    }
    private void metrics(Cells cells,int first,int count,int columns,int x,int y,int width,int height){
        int bands=rows(count,columns);
        for(int i=0;i<count;i++){
            int col=i%columns,band=i/columns;
            int left=x+offset(col,width,columns,8),top=y+offset(band,height,bands,8);
            int cw=extent(col,width,columns,8),ch=extent(band,height,bands,8);
            float cx=left+cw*.5f;
            Cell item=cells.get(first+i);
            box(left,top,cw,ch,i==0?wash:paper);
            word(item.text,cx,top+ch*.28f,Math.min(18,ch*.23f),cw-12,muted,false);
            word(item.value,cx,top+ch*.64f,Math.min(p.detail?48:34,ch*.35f),cw-12,i==0?accent:fg,true);
        }
    }
    private void meters(){
        row(p.tabs,0,0,w,46);
        if(p.detail&&p.trail!=null){
            int saved=c.save();
            c.translate(0,54);
            p.trail.castRoute(c,w,h-54);
            c.restoreToCount(saved);
            return;
        }
        int y=59,area=p.detail?w:w*63/100,space=h-y-40;
        boolean battery=p.kind==Kind.BOARD;
        int gauge=battery?area*32/100:0;
        if(battery){
            float cx=gauge*.5f,cy=y+space*.5f,r=Math.min(gauge,space)*.43f;
            pen.setColor(wash);pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(r*.115f);
            c.drawArc(cx-r,cy-r,cx+r,cy+r,134,272,false,pen);
            pen.setColor(accent);
            if(p.progress>0)c.drawArc(cx-r,cy-r,cx+r,cy+r,134,272*Math.min(1,p.progress),false,pen);
            pen.setStyle(Paint.Style.FILL);
            word(p.title,cx,cy-r*.04f,r*.53f,r*1.6f,fg,true);
            word("剩余电量",cx,cy+r*.50f,17,r*1.35f,muted,false);
        }
        metrics(p.items,0,p.items.size,battery?2:3,gauge,y,area-gauge,space);
        if(!p.detail){
            int start=area+12;
            box(start,y,w-start,space,paper);
            word("蓝牙连接",start+53,y+26,17,88,fg,true);
            word(p.status,start+94+(w-start-94)*.5f,y+26,17,w-start-110,accent,true);
            int bands=rows(p.actions.size,2);
            for(int i=0;i<bands;i++){
                int top=y+51+offset(i,space-61,bands,6);
                row(p.actions,i*2,Math.min(2,p.actions.size-i*2),start+10,top,w-start-20,extent(i,space-61,bands,6));
            }
        }
        word(p.detail?p.status+"   "+p.subtitle:p.subtitle,w*.5f,h-17,17,w-18,muted,false);
    }
    private void vehicles(){
        row(p.tabs,0,0,w,46);
        int side=w*56/100,right=side+14,span=w-right;
        word(p.title,side*.5f,82,23,side-12,fg,true);
        row(p.brands,right,60,span,47);
        int space=h-205;
        if(p.kind==Kind.LOCATION){
            box(0,108,side,space,paper);
            if(!picture(map,0,108,side,space,0))word("等待地图画面",side*.5f,108+space*.5f,20,side,muted,false);
            lines(p.notes,0,p.notes.size,right,115,span,h-214);
            row(p.options,right,h-88,span,50);
        }else{
            int first=Math.min(3,p.items.size),top=p.items.size>3?space/2:space;
            metrics(p.items,0,first,3,0,108,side,top);
            if(p.items.size>3)metrics(p.items,3,p.items.size-3,2,0,116+top,side,space-top-8);
            for(int i=0;i<p.brands.size;i++){
                int y=117+offset(i,h-200,p.brands.size,7);
                row(p.options,i*2,2,right,y,span,extent(i,h-200,p.brands.size,7));
            }
            word(p.subtitle,right+span*.5f,h-60,17,span,accent,true);
        }
        row(p.actions,0,h-86,side,48);
        word(p.status,w*.5f,h-17,17,w-8,muted,false);
    }
    private void profile(){
        row(p.tabs,0,0,w,46);
        int count=p.notes.size;
        if(count<13){lines(p.notes,0,count,0,68,w,h-90);return;}
        int base=count-9;
        lines(p.notes,0,2,0,56,w,60);
        lines(p.notes,2,base-2,0,119,w,70);
        for(int i=0;i<4;i++){
            int x=offset(i,w,4,10),width=extent(i,w,4,10),height=h-242;
            box(x,196,width,height,i==0?wash:paper);
            word(p.notes.get(base+2*i).text,x+width*.5f,196+height*.30f,18,width-20,muted,false);
            word(p.notes.get(base+2*i+1).text,x+width*.5f,196+height*.65f,29,width-20,fg,true);
        }
        word(p.notes.get(count-1).text,w*.5f,h-22,17,w-18,muted,false);
    }
}
