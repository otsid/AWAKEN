package local.roaddeck;

import android.graphics.*;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import android.animation.ValueAnimator;
import static local.roaddeck.DeckTiming.*;

/** One owner per activity. No frame callbacks when nothing is changing. */
final class DeckMotion {
    final Main a;
    final DeckFlight flight;
    private static final String[] STYLE={"极简流畅","高级灵动","科技座舱"};
    private static final String[] SPEED={"快速","标准","舒缓"};
    private static final String[] CAST={"智能","完整","关闭"};
    private static final String[] KEYS={"skin.motion","deck.style","deck.speed","deck.theme","deck.layout","deck.data","deck.cast","deck.low"};
    private static final String[] LABEL={"界面动效","动效风格","动画速度","主题专属动效","仪表切换动画","车辆数据动画","投屏动画","低功耗模式"};
    private int style,speed,cast;
    private boolean low,layout,theme,data;
    DeckMotion(Main host){a=host;flight=new DeckFlight(host);load();}
    private int option(int index,int fallback){
        int x=a.prefs.getInt(KEYS[index],fallback);
        return x>=0&&x<3?x:fallback;
    }
    private void load(){
        style=option(1,1);speed=option(2,1);cast=option(6,0);
        theme=a.prefs.getBoolean(KEYS[3],true);
        layout=a.prefs.getBoolean(KEYS[4],true);
        data=a.prefs.getBoolean(KEYS[5],true);
        low=a.prefs.getBoolean(KEYS[7],false);
    }
    private String[] choices(int i){return i==1?STYLE:i==2?SPEED:i==6?CAST:null;}
    void reset(android.content.SharedPreferences.Editor editor){
        for(String key:KEYS)editor.remove(key);
        editor.apply();load();finish();
    }
    private boolean flag(int i){return a.prefs.getBoolean(KEYS[i],i!=7);}
    void show(){
        LinearLayout rows=a.box(false,0,0);
        DriveDialog panel=new DriveDialog.Builder(a).setTitle("动效设置")
            .setNeutralButton("使用说明",(dialog,index)->new DriveDialog.Builder(a).setTitle("动效说明")
                .setMessage("沿导航栏滑动，松手选页。音乐、主题页或设备详情向右滑动返回，地图及进度条保留原操作。\n智能投屏会缩短过渡，保留 SU7 大仪表流动波纹和加速拖尾。完整模式显示更细密的波纹。投屏期间手机和仪表共用动画设置。"
                    +"\n低功耗模式暂停界面与主题动画，保留即时按键反馈。关闭动效不影响速度、挡位和车辆提醒。")
                .setNegativeButton("返回",(d,i)->show()).show())
            .setView(rows).setNegativeButton("关闭",null).create();
        int columns=a.getResources().getConfiguration().screenWidthDp<540?1:2;
        LinearLayout row=null;
        for(int i=0;i<KEYS.length;i++){
            final int id=i;
            if(i%columns==0){row=a.box(true,0,0);a.add(rows,row,0,46);}
            String[] values=choices(i);
            if(values!=null){
                String value=values[option(i,i==6?0:1)];
                TextView button=a.button(LABEL[i]+"  ·  "+value+"  ›",0x22a1a1a1,Main.WHITE,v->{
                    if(!panel.acceptsInput())return;
                    panel.dismiss();
                    new DriveDialog.Builder(a).setTitle(LABEL[id]).setItems(values,(x,k)->change(id,k))
                        .setNegativeButton("返回",(x,k)->show()).show();
                });
                button.setTextSize(15);a.add(row,button,1,0);
            }else{
                Switch toggle=new Switch(a);
                toggle.setText(LABEL[i]);toggle.setTextSize(15);
                toggle.setTextColor(a.skins.colors.tint(Main.WHITE));
                toggle.setChecked(flag(i));toggle.setSwitchMinWidth(a.dp(40));
                int[][] states={{android.R.attr.state_checked},{}};
                int color=a.skins.colors.accent;
                toggle.setThumbTintList(new android.content.res.ColorStateList(states,new int[]{color,a.skins.colors.muted}));
                toggle.setTrackTintList(new android.content.res.ColorStateList(states,new int[]{Palette.alpha(color,92),0x557f8084}));
                toggle.setPadding(a.dp(12),0,a.dp(12),0);
                a.paint(toggle,0x22a1a1a1,13);
                toggle.setOnCheckedChangeListener((v,on)->{
                    a.prefs.edit().putBoolean(KEYS[id],on).apply();
                    load();a.skins.motion=flag(0);finish();
                    if(!enabled())toggle.jumpDrawablesToCurrentState();
                });
                a.add(row,toggle,1,0);
            }
        }
        panel.show();
    }
    private void change(int i,int value){
        a.prefs.edit().putInt(KEYS[i],value).apply();
        load();a.skins.motion=flag(0);finish();show();
    }
    String summary(){return !a.skins.motion?"已关闭":low?"低功耗":STYLE[style];}
    boolean enabled(){return allowed(a.skins.motion,low,a.casting(),cast);}
    boolean light(){
        return style==0||a.casting()&&cast==0||a.roadMap!=null&&a.roadMap.driving()
            ||a.hub!=null&&a.hub.riding();
    }
    DeckTiming.Dial dialEffects(){
        return DeckTiming.dial(a.skins.motion,low,theme,style,a.casting(),cast);
    }
    boolean tech(){return style==2&&!light();}
    boolean themes(){return theme&&enabled();}
    boolean telemetry(){return data&&enabled()&&ValueAnimator.areAnimatorsEnabled();}
    int ms(int base){return duration(base,speed,light());}
    private long touched;
    private float x,y;
    void touch(MotionEvent event){
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN&&(outgoing!=null||returning!=null))cancelMusic();
        if(event.getActionMasked()==MotionEvent.ACTION_UP){
            x=event.getRawX();y=event.getRawY();touched=SystemClock.uptimeMillis();
        }
    }
    void pivot(View panel){
        float px=.5f,py=.5f;
        if(!light()&&touched>0&&SystemClock.uptimeMillis()-touched<420){
            int[] pos=new int[2];panel.getLocationOnScreen(pos);
            px=unit((x-pos[0])/Math.max(1,panel.getWidth()));
            py=unit((y-pos[1])/Math.max(1,panel.getHeight()));
        }
        panel.setPivotX(panel.getWidth()*px);panel.setPivotY(panel.getHeight()*py);
    }
    private float tab,stretch;
    private boolean tracking;
    private static final android.animation.TimeInterpolator LINEAR=t->t;
    private int selected=-1;
    private PressFeedback.Tween nav;
    private View rail;
    float position(){return tab;}
    boolean rich(){return enabled()&&!light()&&ValueAnimator.areAnimatorsEnabled();}
    float stretch(){return stretch;}
    void drag(float raw){
        if(rail==null)return;
        if(!tracking&&nav!=null)nav.stop();
        tracking=true;
        tab=follow(raw);
        stretch=rich()?swell(tab-(float)Math.floor(tab),1):0;
        rail.invalidate();
    }
    void settle(){
        if(tracking&&selected>=0)select(pageAt(selected),rail);
    }
    void select(int page,View view){
        int dest=tab(page);
        if(!tracking&&rail==view&&selected==dest)return;
        tracking=false;
        boolean slide=rail==view&&selected>=0&&PressFeedback.enabled(view);
        if(nav!=null)nav.stop();
        rail=view;selected=dest;
        if(!slide){tab=dest;stretch=0;view.invalidate();return;}
        float start=tab,initial=stretch,delta=dest-start;
        boolean fluid=rich();
        nav=new PressFeedback.Tween(view);
        nav.start(fluid?236:160,LINEAR,t->{
            float p=fluid?t*t*(3-2*t):1-(1-t)*(1-t);
            stretch=fluid?Math.max(initial*(1-p),swell(t,delta)):0;
            tab=clampTab(mix(start,dest,p)+Math.signum(delta)*stretch*.18f);
            view.invalidate();
        },()->{tab=dest;stretch=0;view.invalidate();});
    }
    final class Dock extends LinearLayout {
        final BarSurface pill=new BarSurface(a,BarSurface.TAB);
        Dock(){super(a);setWillNotDraw(false);}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            if(getChildCount()<2)return;
            View first=getChildAt(0),last=getChildAt(getChildCount()-1);
            int l=Math.round(mix(first.getLeft(),last.getLeft(),tab/(getChildCount()-1)));
            // Transform the canvas so BarSurface reuses the same gradient while stretching.
            int w=first.getWidth(),h=first.getHeight(),save=c.save();
            c.translate(l,first.getTop());
            c.scale(1+stretch,1-stretch*.22f,w*.5f,h*.5f);
            pill.setBounds(0,0,w,h);pill.draw(c);c.restoreToCount(save);
        }
    }
    static void clear(View v){
        if(v==null)return;
        v.animate().cancel();v.setAlpha(1);v.setTranslationX(0);v.setTranslationY(0);
        v.setScaleX(1);v.setScaleY(1);
    }
    private PressFeedback.Tween musicFade;
    private MusicReturn returning;
    private View outgoing;
    private float card=1;
    float cardPhase(){return card;}
    void landMusic(){if(card!=1)cardPhase(1);}
    private void cardPhase(float value){
        card=value;
        if(a.mistPage)a.mist.mediaChanged();
        else if(player!=null){
            player.setAlpha(value);
            player.setTranslationY(returning==null?(1-value)*a.dp(5):0);
        }
    }
    private void cancelMusic(){
        if(returning!=null){returning.cancel();returning=null;}
        if(musicFade!=null){musicFade.stop();musicFade=null;}
        if(outgoing!=null){clear(outgoing);outgoing=null;}
        landMusic();
    }
    void switchPage(int next,java.util.function.IntConsumer show,java.util.function.BooleanSupplier expanded){
        if(outgoing!=null&&next==0)return;
        cancelMusic();
        if(!DeckTiming.musicFade(a.screen,next,rich(),a.casting())||!PressFeedback.enabled(a.motionContent())){
            show.accept(next);return;
        }
        int themeId=a.skins.colors.id;
        boolean customPlayer=(themeId==Palette.THUNDER||themeId==Palette.WING)&&!a.skins.colors.photo;
        if(musicTarget(a.mistPage,customPlayer,expanded.getAsBoolean())){
            returning=a.sound.captureReturn();
            if(returning!=null){show.accept(next);return;}
        }
        // A dashboard without a player has no landing position.
        outgoing=a.motionContent();
        outgoing.animate().cancel();
        float alpha=outgoing.getAlpha();
        musicFade=new PressFeedback.Tween(a.background);
        musicFade.start(110,DeckTiming::resize,t->outgoing.setAlpha(alpha*(1-t)),()->{
            cancelMusic();
            show.accept(next);
        });
    }
    void page(View row,int from,int to,boolean play){
        clear(row);
        if(flight.start(row))return;
        if(returning!=null){
            cardPhase(0);
            returning.start(row,this::cancelMusic);
            return;
        }
        if(DeckTiming.musicFade(from,to,rich(),a.casting())){
            if(a.mistPage||player.isShown()){
                cardPhase(0);
                musicFade=new PressFeedback.Tween(a.background);
                musicFade.start(225,DeckTiming::musicCard,this::cardPhase,()->cardPhase(1));
            }
            return;
        }
        if(from==0&&to==2&&rich()&&!a.casting()&&PressFeedback.enabled(row)){
            row.setAlpha(0);
            row.animate().alpha(1).setDuration(ms(170)).setInterpolator(PressFeedback.EASE).start();
            return;
        }
        if(!play)return;
        int dir=direction(from,to);
        row.setAlpha(light()?.94f:.87f);
        row.setTranslationX(dir*a.dp(light()?3:from>=10||to>=10?23:tech()?19:12));
        float scale=light()?1:tech()?.976f:.989f;
        row.setScaleX(scale);row.setScaleY(scale);
        row.animate().translationX(0).scaleX(1).scaleY(1).alpha(1)
            .setDuration(ms(from>=10||to>=10?250:220)).setInterpolator(PressFeedback.EASE).start();
    }
    // Apply focus to the canvas so recycled items keep their press and disabled states.
    void focusRow(Canvas c,AbsListView list,View child){
        if(list.getHeight()==0||!rich()||!list.canScrollVertically(-1)&&!list.canScrollVertically(1))return;
        float y=(child.getTop()+child.getBottom())*.5f;
        float scale=.973f+.027f*focus(2*y/list.getHeight()-1);
        c.scale(scale,scale,(child.getLeft()+child.getRight())*.5f,y);
    }
    void reveal(View v,boolean vertical){
        if(!PressFeedback.enabled(v))return;
        v.animate().cancel();
        v.setAlpha(.65f);
        if(vertical)v.setTranslationY(a.dp(4));else v.setTranslationX(a.dp(7));
        v.animate().alpha(1).translationX(0).translationY(0).setDuration(ms(180)).setInterpolator(PressFeedback.EASE).start();
    }

    private boolean wide,home;
    private int palette=-1,generation;
    private float level,entrance=1;
    private PressFeedback.Tween resize;
    private final RectF dial=new RectF(),strip=new RectF();
    private View meter,metrics,player;
    private final int[] location=new int[2];
    float level(){return level;}
    float depth(){return home&&entrance<1&&theme&&rich()?1-entrance:0;}
    private void capture(View v,RectF out){
        out.setEmpty();
        if(!v.isShown()||v.getWidth()==0)return;
        v.getLocationInWindow(location);
        out.set(location[0],location[1],location[0]+v.getWidth()*v.getScaleX(),location[1]+v.getHeight()*v.getScaleY());
    }
    private void move(View v,RectF old){
        if(old.isEmpty()||!v.isShown()||v.getWidth()==0||v.getHeight()==0)return;
        v.getLocationInWindow(location);
        float scale=Math.min(old.width()/v.getWidth(),old.height()/v.getHeight());
        // Uniform scale keeps portrait art and speed glyphs in proportion.
        v.setScaleX(scale);v.setScaleY(scale);
        v.setTranslationX(old.centerX()-location[0]-v.getWidth()/2f);
        v.setTranslationY(old.centerY()-location[1]-v.getHeight()/2f);
        v.animate().scaleX(1).scaleY(1).translationX(0).translationY(0)
            .setDuration(ms(320)).setInterpolator(PressFeedback.SPRING).start();
    }
    void before(int page,boolean expanded,View gauge,View row,View music){
        boolean same=home&&page==0&&palette==a.skins.colors.id;
        boolean morph=same&&wide!=expanded&&layout&&PressFeedback.enabled(a.background);
        boolean intro=page==0&&!same&&themes()&&PressFeedback.enabled(a.background)&&!light();
        boolean custom=(a.skins.colors.id==Palette.MIST||a.skins.colors.id==Palette.THUNDER||a.skins.colors.id==Palette.WING)&&!a.skins.colors.photo;
        if(morph&&!custom){capture(gauge,dial);capture(row,strip);}
        float start=level;
        finishLayout();
        palette=a.skins.colors.id;home=page==0;wide=expanded;
        meter=gauge;metrics=row;player=music;
        float target=wide?1:0;
        level=morph?start:target;
        if(!morph&&!intro)return;
        int ticket=generation;
        boolean animateEntrance=theme&&!light()&&!(custom&&morph);
        entrance=animateEntrance?0:1;
        if(morph&&wide&&!custom&&music.isShown()&&!light())depart(music);
        a.background.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
            public boolean onPreDraw(){
                a.background.getViewTreeObserver().removeOnPreDrawListener(this);
                if(ticket!=generation)return true;
                if(morph&&!custom&&light()){
                    gauge.setAlpha(.91f);
                    gauge.animate().alpha(1).setDuration(ms(155)).setInterpolator(PressFeedback.EASE).start();
                }else if(morph&&!custom){
                    move(gauge,dial);move(row,strip);
                    if(!wide&&music.isShown()){
                        music.setTranslationX(a.dp(36));music.setAlpha(.25f);
                        music.animate().alpha(1).translationX(0).setDuration(ms(280)).setInterpolator(PressFeedback.EASE).start();
                    }
                }
                if(!custom&&entrance==1&&leaving==null){level=target;return true;}
                resize=new PressFeedback.Tween(a.background);
                boolean card=custom&&morph;
                int duration=card?Math.max(100,Math.round(320*Math.abs(target-start))):morph?320:365;
                resize.start(duration,card?DeckTiming::resize:PressFeedback.EASE,t->{
                    level=morph?mix(start,target,t):target;
                    if(animateEntrance&&!light())entrance=t;
                    redraw();
                },()->{level=target;entrance=1;redraw();});
                return true;
            }
        });
    }
    private android.graphics.drawable.Drawable leaving;
    private void depart(View v){
        v.getLocationInWindow(location);
        int l=location[0],top=location[1];
        a.background.getLocationInWindow(location);
        leaving=new android.graphics.drawable.Drawable(){
            public void draw(Canvas c){
                if(v.isAttachedToWindow()||getAlpha()==0)return;
                int save=c.save();c.translate(getBounds().left+a.dp(48)*(1-getAlpha()/255f),getBounds().top);
                c.clipRect(0,0,getBounds().width(),getBounds().height());
                c.saveLayerAlpha(0,0,getBounds().width(),getBounds().height(),getAlpha());
                v.draw(c);c.restoreToCount(save);
            }
            int opacity=255;
            public void setAlpha(int n){opacity=n;invalidateSelf();}
            public int getAlpha(){return opacity;}
            public void setColorFilter(ColorFilter f){}
            public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        };
        l-=location[0];top-=location[1];
        leaving.setBounds(l,top,l+v.getWidth(),top+v.getHeight());
        a.background.getOverlay().add(leaving);
    }
    private void redraw(){
        if(leaving!=null){
            leaving.setAlpha(Math.round(255*unit((1-level)*1.45f-.45f)));
            if(leaving.getAlpha()==0)removeGhost();
        }
        if(a.wingPage)a.wing.invalidate();
        else if(a.thunderPage){a.thunder.invalidate();}
        else if(a.mistPage&&a.mist!=null){
            a.mist.parallax(depth());a.mist.mediaChanged();
        }else if(meter!=null){
            meter.invalidate();
            if(palette==Palette.EVA||palette==Palette.DOOM)a.gauges.invalidateArt();
        }
    }
    private void removeGhost(){
        if(leaving!=null){a.background.getOverlay().remove(leaving);leaving=null;}
    }
    private void finishLayout(){
        generation++;
        if(resize!=null){resize.stop();resize=null;}
        removeGhost();level=wide?1:0;entrance=1;
        if(a.mist!=null)a.mist.parallax(0);
        clear(meter);clear(metrics);clear(player);
    }
    // A child whose clock was stopped has no pending frame. Invalidating
    // the container alone can reuse its old display list indefinitely.
    void refreshDial(){
        if(a.screen!=0||!a.dashboardActive())return;
        if(a.wingPage)a.wing.invalidate();
        else if(a.thunderPage)a.thunder.invalidate();
        else if(a.mistPage&&a.mist!=null)a.mist.refreshPortrait();
        else if(a.gauges!=null)a.gauges.invalidateArt();
    }
    void finish(){
        cancelMusic();flight.cancel();finishLayout();
        if(nav!=null)nav.finish();
        tracking=false;stretch=0;if(selected>=0)tab=selected;
        if(rail!=null)rail.invalidate();
        redraw();refreshDial();
    }
    private final Paint accent=new Paint(Paint.ANTI_ALIAS_FLAG);
    void trim(Canvas c,float w,float h){
        float t=entrance;
        if(t>=1||!home||!theme||w<=0||h<=0||palette==Palette.DUSK)return;
        float u=Math.min(w/700f,h/230f),strength=tech()?1:.77f;
        int alpha=Math.round(235*strength*unit((1-t)*3));
        accent.setStyle(Paint.Style.STROKE);accent.setStrokeWidth(2*u);
        accent.setColor(Palette.alpha(a.skins.colors.accent,alpha));
        float edge=w*.045f,y=h-5*u;
        if(palette==Palette.SPORT){
            for(int i=0;i<32;i++){
                float x=edge+i*w*.028f;
                int n=Math.round(alpha*unit(1-Math.abs(i-32*t)/8));
                if(n==0)continue;
                accent.setAlpha(n);c.drawLine(x,y,x+4*u,y-(i%4==0?14:8)*u,accent);
            }
        }else if(palette==Palette.RUSH){
            for(int i=0;i<3;i++){
                float x=w*t-i*20*u;
                accent.setAlpha(alpha/(i+1));c.drawLine(x-w*.22f,y-i*4*u,x,y-i*4*u,accent);
            }
        }else if(palette==Palette.EVA){
            for(int i=0;i<2;i++){
                float x=i==0?edge:w-edge,sgn=i==0?1:-1;
                c.drawLine(x,5*u,x+sgn*t*w*.38f,5*u,accent);
                c.drawLine(x,5*u,x,y,accent);
                c.drawLine(x,y,x+sgn*t*w*.38f,y,accent);
            }
        }else if(palette==Palette.DOOM){
            float x=w*t;
            for(int i=0;i<7;i++){
                accent.setAlpha(alpha/(i+1));
                c.drawLine(x-i*5*u,6*u,x+edge-i*5*u,6*u,accent);
                c.drawLine(w-x+i*5*u,y,w-x-edge+i*5*u,y,accent);
            }
        }else{
            accent.setStrokeWidth(4*u);accent.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(edge,y,edge+(w-2*edge)*t,y,accent);accent.setStrokeCap(Paint.Cap.BUTT);
        }
    }
}
