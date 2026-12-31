package local.roaddeck;

import android.graphics.*;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import static local.roaddeck.CastKeys.*;

/** Main-thread input for the shared AWAKEN window. Never forward keys to other apps. */
final class DesktopControls {
    private final Main a;
    private final CastKeys.Gesture remote,local;
    private final Highlight highlight;
    private final CastMenu menu=new CastMenu();
    private String[] sources;
    private final Runnable timeout=this::hide;
    private int focus,shortcut,localKey;
    private boolean quick,showing,blocked,ready,acting;
    private long changed,confirmed;
    private int previousFocus=-1;
    private boolean wasQuick;
    private boolean animateKeys(){return a.motion.enabled()&&android.animation.ValueAnimator.areAnimatorsEnabled();}
    float confirmation(long now){
        return animateKeys()&&confirmed!=0?1-DeckTiming.ease(now-confirmed,a.motion.ms(145)):0;
    }
    private final Ae5Keys.PanelInput input;
    String feedback(){return input==null?null:input.feedback();}
    DesktopControls(Main main,int[] map,Ae5Keys.PanelInput input){
        a=main;this.input=input;
        remote=new CastKeys.Gesture(map,i->{
            if(input!=null)input.resolved(i,map[i]);
            perform(map[i]);
        });
        local=new CastKeys.Gesture(map,i->perform(map[i]));
        highlight=new Highlight();
    }
    private int page(){
        return focusPage(a.screen,a.vehicle.castPage());
    }
    private boolean interactive(){
        return ready&&a.settings.cast.active()&&a.dialogs.isEmpty()
            &&allowedPage(a.screen,a.vehicle.castPage())&&!a.isFinishing();
    }
    void pageChanging(int next){
        hide();
        if(!acting)reset();
        else if(input!=null){input.pageChanged();remote.reset();}
        int target=focusPage(next,a.vehicle.castPage());
        if(next!=0)focus=target<0?DASH:target;
        else if(!acting)focus=DASH;
        if(a.screen==12)a.vehicle.castDetail(false);
        sources=null;
        menu.enter(target,a.vehicle.castPage(),SystemClock.uptimeMillis(),RoadMap.EXTERNAL_ONLY);
    }
    void close(){
        ready=false;reset();hide();a.vehicle.castDetail(false);a.roadMap.forgetCastOverview();
    }
    private void reset(){
        if(input!=null)input.pageChanged();
        remote.reset();local.reset();localKey=0;blocked=input==null;menu.cancel();sources=null;
    }
    void dialogChanged(){if(input!=null){reset();hide();}}
    void cancelRemote(){remote.reset();blocked=true;hide();menu.cancel();sources=null;}
    void sample(int code){
        ready=true;
        if(!interactive()){reset();hide();return;}
        if(input!=null)code=input.deliver(code);
        if(code==Ae5Keys.INTERRUPT){remote.reset();return;}
        if(code==Ae5Keys.HOME){
            remote.reset();
            if(!blocked)perform(HOME);
            // The vehicle input already de-duplicates HOME. Switching pages can
            // discard its queued release, so never block the next physical key.
            blocked=input==null;
            return;
        }
        if(code==6)cancelRemote();
        if(code==0)blocked=false;
        long now=SystemClock.uptimeMillis();
        if(!blocked)remote.sample(code,input==null?now:input.time());
        if(a.visible&&a.hasWindowFocus())local.sample(localKey,now);
        else resetLocal();
    }
    void resetLocal(){local.reset();localKey=0;}
    static int button(KeyEvent event){
        int code;
        switch(event.getKeyCode()){
            case KeyEvent.KEYCODE_DPAD_UP:code=1;break;
            case KeyEvent.KEYCODE_DPAD_DOWN:code=2;break;
            case KeyEvent.KEYCODE_ENTER:case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_DPAD_CENTER:case KeyEvent.KEYCODE_BUTTON_A:code=3;break;
            case KeyEvent.KEYCODE_ESCAPE:case KeyEvent.KEYCODE_BUTTON_B:code=4;break;
            case KeyEvent.KEYCODE_STAR:case KeyEvent.KEYCODE_NUMPAD_MULTIPLY:
            case KeyEvent.KEYCODE_BUTTON_X:case KeyEvent.KEYCODE_MOVE_HOME:code=5;break;
            default:
                // Accept only explicit AE5 values. Never reinterpret Android BACK/HOME.
                code=Ae5Keys.button(event.getKeyCode()==KeyEvent.KEYCODE_UNKNOWN?
                    event.getScanCode():event.getKeyCode());
        }
        return code;
    }
    boolean key(KeyEvent event){
        if(!a.visible||!a.hasWindowFocus()||!interactive())return false;
        int code=button(event);
        if(code==0)return false;
        if(input!=null&&input.learning())return true;
        if(event.isCanceled()){local.reset();localKey=0;return true;}
        if(event.getAction()==KeyEvent.ACTION_DOWN){
            if(event.getRepeatCount()!=0||localKey!=0)return true;
            localKey=code;
        }else if(event.getAction()==KeyEvent.ACTION_UP&&localKey==code)localKey=0;
        else return true;
        local.sample(localKey,SystemClock.uptimeMillis());
        return true;
    }
    private void hide(){
        if(a.screen==0)focus=DASH;
        a.timer.removeCallbacks(timeout);
        if(showing)a.background.getOverlay().remove(highlight);
        showing=quick=false;wasQuick=false;previousFocus=-1;
        highlight.reset();
    }
    private void show(){
        a.timer.removeCallbacks(timeout);
        highlight.layout(0,0,a.background.getWidth(),a.background.getHeight());
        if(!showing)a.background.getOverlay().add(highlight);
        if(!showing||previousFocus!=focus||wasQuick!=quick){
            changed=SystemClock.uptimeMillis();
            highlight.start(!showing||wasQuick!=quick);
        }
        wasQuick=quick;previousFocus=focus;
        showing=true;highlight.invalidate();
        a.timer.postDelayed(timeout,quick?7000:4000);
    }
    private void perform(int mapped){
        if(!interactive()||mapped==0)return;
        if(mapped==EXIT_CAST){
            // End only the shared desktop. The panel receives STOP through GeometryLink.close().
            if(a.settings.cast.stopDesktop()&&a.visible)a.tell("已退出 AWAKEN 投屏");
            return;
        }
        if(mapped==SET||mapped==OPEN)confirmed=SystemClock.uptimeMillis();
        acting=true;
        try{apply(mapped);}finally{acting=false;}
    }
    private void subpage(int key,long now){
        CastMenu.Command chosen=menu.press(key,now);
        switch(chosen){
            case NONE:break;
            case DASHBOARD:a.go(0);break;
            case SONG_PAGE:a.go(2);break;
            case CAR_PAGE:a.vehicle.openMetric(0);break;
            case IN:case OUT:case ROUTE:case FULL:case CENTER:
                menu.message(a.roadMap.castPreview(chosen));break;
            case PREVIOUS:case TOGGLE:case NEXT_SONG:
                a.transport(chosen==CastMenu.Command.TOGGLE?KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                    chosen==CastMenu.Command.PREVIOUS?KeyEvent.KEYCODE_MEDIA_PREVIOUS:KeyEvent.KEYCODE_MEDIA_NEXT);
                break;
            case SOURCES:
                sources=a.sound.castSources(menu);break;
            case CHOOSE_SOURCE:
                boolean changed=sources!=null&&menu.index()<sources.length&&a.sound.castSelect(sources[menu.index()]);
                menu.closeSources();sources=null;
                menu.message(changed?"已选择播放来源":"来源已变化，请重选");break;
            case BATTERY:case CONTROLLER:
                int target=chosen==CastMenu.Command.BATTERY?0:1;
                a.vehicle.castDetail(false);
                if(a.vehicle.castPage()!=target)a.vehicle.castNext();
                menu.message(target==0?"当前 · 保护板":"当前 · 控制器");break;
            case DIAGNOSTICS:case ENERGY:
                a.vehicle.diagnostics(chosen==CastMenu.Command.ENERGY);break;
            case READINGS:
                a.vehicle.castDetail(!a.vehicle.castDetail());break;
        }
    }
    CastMenu visibleMenu(){
        return !quick&&page()>DASH&&interactive()&&!a.roadMap.driving()&&menu.visible(SystemClock.uptimeMillis())?menu:null;
    }
    private void openTile(CastMenu.Tile tile){
        hide();
        switch(tile){
            case APPS:a.go(4);break;
            case SETTINGS:a.go(5);break;
            case THEMES:a.go(10);break;
            case BIKES:a.vehicle.openMetric(VehicleCenter.VEHICLES);break;
            case PROFILE:a.vehicle.openMetric(VehicleCenter.PROFILE);break;
            case LOCATION:a.vehicle.openMetric(VehicleCenter.POSITION);break;
        }
    }
    private void browse(int mapped){
        if(mapped==SET||mapped==OPEN){
            if(a.screen==12&&a.vehicle.castPage()==VehicleCenter.VEHICLES)
                a.vehicle.openMetric(VehicleCenter.PROFILE);
            else{quick=true;shortcut=0;show();}
            return;
        }
        int step=mapped==UP||mapped==PREV?-1:1;
        if(a.screen==4)a.apps.castTurn(step);
        else if(a.screen==5)a.settings.castTurn(step);
        else if(a.screen==10){
            View gallery=((android.view.ViewGroup)a.motionContent()).getChildAt(0);
            if(gallery instanceof ThemeGallery)((ThemeGallery)gallery).castTurn(step);
        }else if(a.screen==12)a.vehicle.castTurn(step);
    }
    private void apply(int mapped){
        long now=SystemClock.uptimeMillis();
        if(!quick&&page()!=DASH&&(mapped==UP||mapped==DOWN||mapped==SET||
                mapped==PREV||mapped==NEXT||mapped==OPEN)){
            if(!a.roadMap.driving()){
                if(page()<0)browse(mapped);else subpage(mapped,now);
            }
            return;
        }
        int action;
        if(quick&&(mapped==SET||mapped==OPEN)){
            CastMenu.Tile tile=CastMenu.tiles[shortcut];
            if(tile.action==0){
                if(!a.roadMap.driving())openTile(tile);
                return;
            }
            action=tile.action;
        }else action=resolvePage(mapped,page(),quick,0,focus);
        if(action==PLAY||action==PREV_TRACK||action==NEXT_TRACK){
            hide();
            a.transport(action==PLAY?KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                action==PREV_TRACK?KeyEvent.KEYCODE_MEDIA_PREVIOUS:KeyEvent.KEYCODE_MEDIA_NEXT);
            return;
        }
        // Active turn-by-turn guidance stays in charge of the map and exit confirmation.
        if(a.roadMap.driving())return;
        if(action==QUICK){
            if(quick){hide();menu.reveal(now);}
            else{quick=true;shortcut=0;show();}
            return;
        }
        if(action==PREV||action==NEXT){
            int step=action==PREV?-1:1;
            if(quick)shortcut=CastMenu.moveTile(shortcut,step);
            else{
                int next=a.wingPage?LightwingMotion.move(focus,step):CastMenu.moveHome(focus,step);
                if(a.screen!=0)a.go(0);
                focus=next;
            }
            show();return;
        }
        if(action==BACK){
            if(quick){hide();menu.reveal(now);return;}
            if(page()<0){
                int previous=a.screen;
                a.backFromCastPage();
                if(a.screen==0&&(previous==4||previous==5)){
                    focus=previous==4?CastMenu.APPS_FOCUS:CastMenu.SETTINGS_FOCUS;show();
                }
                return;
            }
            if(menu.back(now)){sources=null;return;}
            if(a.screen==12&&a.vehicle.castDetail()){a.vehicle.castDetail(false);menu.reveal(now);return;}
            if(a.screen==1&&a.roadMap.leaveCastOverview()){menu.reveal(now);return;}
            if(a.screen==1&&a.fullMap){a.expandMap(false);menu.reveal(now);return;}
            if(a.screen!=0){focus=page();a.go(0);show();return;}
            if(showing){focus=0;hide();return;}
            if(a.prefs.getBoolean("dashboard.expanded",false))expand();
            return;
        }
        if(action==OPEN){
            CastMenu.Tile tile=CastMenu.homeTile(focus);
            if(tile!=null){openTile(tile);return;}
            action=focus==MAP?NAV:focus==PLAYER?MUSIC:focus==CAR?VEHICLE:EXPAND;
        }
        hide();
        switch(action){
            case HOME:focus=0;if(a.screen!=0)a.go(0);break;
            case NAV:focus=0;a.go(a.screen==1?0:1);break;
            case MUSIC:if(a.screen!=2)a.go(2);break;
            case VEHICLE:if(page()!=CAR)a.vehicle.openMetric(0);break;
            case EXPAND:expand();break;
            case COLOR:a.skins.dim();break;
            case PREV_DATA:case NEXT_DATA:
                if(page()==CAR)a.vehicle.castNext();
                else a.vehicle.openMetric(action==PREV_DATA?1:0);
                break;
            case DETAIL:
                if(page()!=CAR)a.vehicle.openMetric(0);
                a.vehicle.castDetail(!a.vehicle.castDetail());break;
            case ZOOM_IN:case ZOOM_OUT:case OVERVIEW:
                if(a.screen!=1)a.go(1);
                if(!a.roadMap.castCamera(action))a.tell(RoadMap.EXTERNAL_ONLY?"请在手机地图中操作":"内嵌地图尚未就绪");
                break;
        }
    }
    private void expand(){
        boolean wide=a.prefs.getBoolean("dashboard.expanded",false);
        a.prefs.edit().putBoolean("dashboard.expanded",!wide).apply();
        focus=0;a.go(0);
    }

    boolean quickOpen(){return quick;}
    void castOverlay(Canvas c){
        if(!showing)return;
        int save=c.save();
        highlight.render(c,c.getWidth(),c.getHeight(),true);
        c.restoreToCount(save);
    }

    /** A temporary in-window focus ring or shortcut sheet. Never intercepts touch. */
    private final class Highlight extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect bounds=new Rect();
        private final RectF[] last={new RectF(),new RectF()},from={new RectF(),new RectF()};
        void reset(){for(RectF r:last)r.setEmpty();for(RectF r:from)r.setEmpty();}
        void start(boolean first){
            if(first)reset();
            else for(int i=0;i<2;i++)from[i].set(last[i]);
        }
        Highlight(){super(a);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas c){
            render(c,getWidth(),getHeight(),false);
        }
        private void render(Canvas c,int w,int h,boolean ae5){
            float u=Math.min(w/1024f,h/500f);
            long now=SystemClock.uptimeMillis();
            float t=animateKeys()?DeckTiming.ease(now-changed,a.motion.ms(158)):1;
            if(!ae5&&t<1)postInvalidateOnAnimation();
            if(quick){
                c.drawColor(0x8506090d);
                c.translate(w/2f,h/2f+(1-t)*38*u);c.scale(u,u);
                p.setStyle(Paint.Style.FILL);p.setColor(0xfa141a23);
                c.drawRoundRect(-390,-209,390,209,25,25,p);
                p.setTextAlign(Paint.Align.CENTER);p.setTextSize(23);p.setColor(Color.WHITE);
                c.drawText("控制中心",0,-165,p);
                for(int i=0;i<CastMenu.tiles.length;i++){
                    float x=(i%3-1)*246,y=(i/3)*71-114;
                    p.setColor(i==shortcut?a.skins.colors.accent:0xff303948);
                    c.drawRoundRect(x-116,y-29,x+116,y+29,14,14,p);
                    p.setColor(i==shortcut?a.skins.colors.ink:Color.WHITE);
                    CastMenu.Tile item=CastMenu.tiles[i];
                    c.drawText(item==CastMenu.Tile.ROUTE&&a.screen==1?"回到仪表":item.label,x,y+8,p);
                }
                p.setColor(0xffc5d2d6);p.setTextSize(19);
                c.drawText("↑ ↓  选择       SET  进入       BACK  返回",0,178,p);
            }else if(a.screen==0){
                if(a.wingPage){
                    u=a.wing.focusBounds(focus,bounds,ae5?h:0);
                    if(!ae5)a.background.offsetDescendantRectToMyCoords(a.wing,bounds);
                }else if(ae5)a.mist.castFocus(focus,bounds,h);
                else{
                    View v=a.castTarget(focus);
                    if(v==null||!v.isShown())v=a.background;
                    v.getDrawingRect(bounds);
                    if(v!=a.background)a.background.offsetDescendantRectToMyCoords(v,bounds);
                }
                if(!a.wingPage)bounds.inset((int)(2*u),(int)(2*u));
                p.setStyle(Paint.Style.STROKE);p.setColor(0xda141a23);p.setStrokeWidth(6*u);
                int slot=ae5?1:0;
                RectF box=last[slot],origin=from[slot];
                if(origin.isEmpty())box.set(bounds);
                else box.set(DeckTiming.mix(origin.left,bounds.left,t),DeckTiming.mix(origin.top,bounds.top,t),
                        DeckTiming.mix(origin.right,bounds.right,t),DeckTiming.mix(origin.bottom,bounds.bottom,t));
                c.drawRoundRect(box,13*u,13*u,p);
                p.setColor(Main.MINT);p.setStrokeWidth(3*u);c.drawRoundRect(box,13*u,13*u,p);
            }
        }
    }
}
