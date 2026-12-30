package local.roaddeck;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.view.*;
import android.widget.TextView;
import static local.roaddeck.DeckTiming.*;

/** One short-lived layer. The live player is reparented normally, including its listeners. */
final class MusicReturn extends Drawable implements ViewTreeObserver.OnPreDrawListener {
    private final Main a;
    private final PlayerFace face;
    private final View side;
    private final Layout from,to;
    private final int revision;
    private final float initialAlpha;
    private final Picture extras;
    private final Drawable surface;
    private final PressFeedback.Tween tween;
    private final RectF sourcesBox=new RectF(),card=new RectF(),box=new RectF();
    private final Path clip=new Path();
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text=new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private View dashboard;
    private Runnable done;
    private float time;

    // Convert from child-local coordinates through the live swipe transform to the overlay.
    private static void bounds(View v,View root,RectF r){
        r.set(0,0,v.getWidth(),v.getHeight());
        while(v!=root){
            if(!(v.getParent() instanceof View)){r.setEmpty();return;}
            View parent=(View)v.getParent();
            v.getMatrix().mapRect(r);
            r.offset(v.getLeft()-parent.getScrollX(),v.getTop()-parent.getScrollY());
            v=parent;
        }
    }
    private static final class Line {
        float x,y,size,width;
        int color;
        Typeface font;
        void set(float left,float baseline,float pixels,float limit,int tint,Typeface face){
            x=left;y=baseline;size=pixels;width=limit;color=tint;font=face;
        }
        void read(TextView v,RectF card,float s){
            set(card.left+v.getLeft()*s,card.top+(v.getTop()+v.getBaseline())*s,
                v.getTextSize()*s,v.getWidth()*s,v.getCurrentTextColor(),v.getTypeface());
        }
    }
    static final class Layout {
        final View root;
        final RectF card=new RectF(),art=new RectF(),seek=new RectF(),screen=new RectF();
        final RectF[] keys={new RectF(),new RectF(),new RectF()};
        final Line title=new Line(),artist=new Line();
        View cover;
        View[] buttons;
        float radius,scale;
        Layout(View host){root=host;}
        void measure(PlayerFace face,View image,TextView song,TextView singer,View back,View play,View next,View progress){
            cover=image;buttons=new View[]{back,play,next};
            bounds(face,root,card);bounds(image,root,art);bounds(progress,root,seek);
            scale=card.width()/Math.max(1,face.getWidth());
            title.read(song,card,scale);artist.read(singer,card,scale);
            for(int i=0;i<3;i++)bounds(buttons[i],root,keys[i]);
            Main a=(Main)face.getContext();
            radius=a.dp(a.skins.colors.radius(15))*scale;
            seek.inset(progress.getPaddingLeft()*scale,0);
        }
        // The Mist frame has printed transport icons and uses its own 1584 x 720 grid.
        void mist(View display,RectF panel,RectF coverBox,Typeface label){
            bounds(display,root,screen);
            float x=screen.left,y=screen.top,sx=screen.width()/1584,sy=screen.height()/720;
            scale=Math.min(sx,sy);radius=18*scale;
            Matrix map=new Matrix();map.setScale(sx,sy);map.postTranslate(x,y);
            map.mapRect(card,panel);map.mapRect(art,coverBox);
            seek.set(1137,614,1487,618);map.mapRect(seek);
            title.set(x+1135*sx,y+558*sy,28*sy,146*sx,0xff211e1b,label);
            artist.set(x+1136*sx,y+595*sy,20*sy,146*sx,0xff5c4c41,label);
            for(int i=0;i<3;i++){
                float cx=1387+(i-1)*78;
                keys[i].set(cx-30,535,cx+30,595);map.mapRect(keys[i]);
            }
        }
        boolean valid(){return !card.isEmpty()&&!art.isEmpty()&&!keys[1].isEmpty();}
    }
    MusicReturn(Main host,PlayerFace player,View list){
        a=host;face=player;side=list;
        revision=a.sound.trackRevision();initialAlpha=a.motionContent().getAlpha();
        from=new Layout(a.background);to=new Layout(a.background);
        face.musicGeometry(from);bounds(side,a.background,sourcesBox);
        extras=face.outgoingControls();
        Palette p=a.skins.colors;
        surface=a.skins.surface(p.panel,Palette.alpha(p.accent,73),22,ThemeSurface.FEATURE);
        tween=new PressFeedback.Tween(a.background);
    }
    void start(View row,Runnable end){
        done=end;
        if(!a.mistPage)dashboard=row;
        a.background.getViewTreeObserver().addOnPreDrawListener(this);
    }
    private boolean eligible(){
        return a.screen==0&&!a.casting()&&a.motion.rich()&&revision==a.sound.trackRevision()
            &&PressFeedback.enabled(a.background)&&(a.mistPage||face.isShown());
    }
    private void unlisten(){
        ViewTreeObserver observer=a.background.getViewTreeObserver();
        if(observer.isAlive())observer.removeOnPreDrawListener(this);
    }
    @Override public boolean onPreDraw(){
        unlisten();
        if(done==null)return true;
        if(!eligible()||!from.valid()){done.run();return true;}
        if(a.mistPage)a.mist.musicGeometry(to);else face.musicGeometry(to);
        if(!to.valid()){done.run();return true;}
        if(to.artist.width<=0){
            to.artist.set(to.title.x,to.title.y+to.title.size,to.title.size*.75f,
                to.title.width,to.title.color,to.title.font);
        }
        setBounds(0,0,a.background.getWidth(),a.background.getHeight());
        a.background.getOverlay().add(this);
        tween.start(MUSIC_RETURN_MS,t->t,t->{
            if(!eligible()||getBounds().width()!=a.background.getWidth()||getBounds().height()!=a.background.getHeight()){
                tween.finish();return;
            }
            time=t;
            if(dashboard!=null)dashboard.setAlpha(DeckTiming.dashboard(t));
            if(collapse(t)==1)a.motion.landMusic();
            invalidateSelf();
        },done);
        return true;
    }
    void cancel(){
        done=null;unlisten();tween.stop();
        a.background.getOverlay().remove(this);
        if(dashboard!=null)dashboard.setAlpha(1f);
    }
    private static void interpolate(RectF out,RectF l,RectF r,float u){
        out.set(mix(l.left,r.left,u),mix(l.top,r.top,u),mix(l.right,r.right,u),mix(l.bottom,r.bottom,u));
    }
    private void view(Canvas c,View v,RectF area){
        if(v.getWidth()==0||v.getHeight()==0||area.isEmpty())return;
        int saved=c.save();
        c.translate(area.left,area.top);c.scale(area.width()/v.getWidth(),area.height()/v.getHeight());
        c.clipRect(0,0,v.getWidth(),v.getHeight());v.draw(c);
        c.restoreToCount(saved);
    }
    private void label(Canvas c,Line start,Line end,String value,float u,float lift,float right){
        float x=mix(start.x,end.x,u),y=mix(start.y,end.y,u)-lift;
        float width=Math.min(right-x,mix(start.width,end.width,u));
        if(width<=0)return;
        text.setTextSize(mix(start.size,end.size,u));text.setTypeface(u<.7f?start.font:end.font);
        text.setColor(Palette.mix(start.color,end.color,u));
        int saved=c.save();
        c.clipRect(x,card.top,x+width,card.bottom);
        c.drawText(value,x,y,text);c.restoreToCount(saved);
    }
    private void transport(Canvas c,float u,float arc){
        boolean mist=a.mistPage;
        for(int i=0;i<3;i++){
            interpolate(box,from.keys[i],to.keys[i],u);
            box.offset(arc*.75f,arc);
            if(i!=1){
                ink.setColor(a.skins.colors.id==Palette.MIST?0xbafffdf8:0x13ffffff);
                if(mist)ink.setAlpha(Math.round(ink.getAlpha()*(1-u)));
                c.drawCircle(box.centerX(),box.centerY(),Math.min(box.width(),box.height())*.44f,ink);
            }
            if(mist&&i==1){
                float fade=resize((u-.46f)/.29f);
                if(fade<1){
                    int saved=c.saveLayerAlpha(box,Math.round(255*(1-fade)));
                    view(c,from.buttons[i],box);c.restoreToCount(saved);
                }
                if(fade>0){
                    int saved=c.save();
                    c.translate(box.centerX(),box.centerY());
                    c.scale(box.width()/60,box.height()/60);c.translate(-1387,-565);
                    a.sound.mistIcon(c,Palette.alpha(0xff211e1b,Math.round(255*fade)));
                    c.restoreToCount(saved);
                }
            }else view(c,from.buttons[i],box);
        }
    }
    private void controls(Canvas c,float u){
        float out=progressOut(u),in=progressIn(u);
        if(out>0&&extras!=null){
            int saved=c.saveLayerAlpha(card,Math.round(255*out));
            c.drawPicture(extras,card);
            c.restoreToCount(saved);
        }
        if(in<=0)return;
        interpolate(box,from.seek,to.seek,u);
        float r=a.mistPage?to.seek.height()/2:a.dp(2);
        float x=box.left,y=box.centerY(),width=box.width()*in;
        ink.setColor(a.mistPage?0xffbbaea0:0x39ffffff);ink.setAlpha(Math.round(ink.getAlpha()*in));
        c.drawRoundRect(x,y-r,x+width,y+r,r,r,ink);
        ink.setColor(a.mistPage?0xff211e1b:a.skins.colors.accent);ink.setAlpha(Math.round(255*in));
        c.drawRoundRect(x,y-r,x+width*a.sound.mistProgress(),y+r,r,r,ink);
    }
    @Override public void draw(Canvas c){
        if(done==null)return;
        float u=collapse(time),list=sources(time),lift=(float)Math.sin(Math.PI*u);
        if(a.mistPage&&time<.48f){
            ink.setColor(0xfff4f0e9);ink.setAlpha(Math.round(255*(1-DeckTiming.dashboard(time))));
            c.drawRect(to.screen.left+to.screen.width()*180/1584,to.screen.top+to.screen.height()*90/720,
                to.screen.right,to.screen.bottom,ink);
        }
        if(list>0&&!sourcesBox.isEmpty()){
            box.set(sourcesBox);box.offset(-a.dp(18)*(1-list),0);
            int saved=c.saveLayerAlpha(box,Math.round(255*list*initialAlpha));
            view(c,side,box);c.restoreToCount(saved);
        }
        interpolate(card,from.card,to.card,u);
        int saved=c.save();
        float alpha=mix(initialAlpha,1,resize(time/.25f))*(1-resize((time-.94f)/.06f));
        if(alpha<1)c.saveLayerAlpha(card,Math.round(255*alpha));
        surface.setBounds(Math.round(card.left),Math.round(card.top),Math.round(card.right),Math.round(card.bottom));
        surface.draw(c);c.clipRect(card);
        controls(c,u);
        interpolate(box,from.art,to.art,u);
        float radius=mix(from.radius,to.radius,u);
        clip.rewind();clip.addRoundRect(box,radius,radius,Path.Direction.CW);
        int crop=c.save();c.clipPath(clip);view(c,from.cover,box);c.restoreToCount(crop);
        boolean bar=a.mistPage||a.skins.colors.id==Palette.DOOM;
        float arc=bar?lift*Math.min(a.dp(17),card.height()*.09f):0;
        float right=bar?mix(from.card.right,to.keys[0].left,u):card.right;
        label(c,from.title,to.title,a.sound.mistTitle(),u,arc*.7f,right);
        float artistAlpha=a.skins.colors.id==Palette.DOOM?progressOut(u):1;
        if(artistAlpha>0){
            int artistLayer=c.getSaveCount();
            if(artistAlpha<1)c.saveLayerAlpha(card,Math.round(255*artistAlpha));
            label(c,from.artist,to.artist,a.sound.mistArtist(),u,arc*.7f,right);
            c.restoreToCount(artistLayer);
        }
        transport(c,u,arc);
        if(a.mistPage&&a.skins.colors.dim)c.drawColor(0x50000000);
        c.restoreToCount(saved);
    }
    @Override public void setAlpha(int alpha){}
    @Override public void setColorFilter(ColorFilter filter){}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
