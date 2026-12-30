package local.roaddeck;

/** One session of the USB dashboard. Actions are local to the simulated display. */
final class CastKeys {
    static final String[] BUTTONS={"上","下","SET","BACK","星键"};
    // Keep existing action IDs stable in preferences and on the USB wire.
    static final int PREV=1,NEXT=2,OPEN=3,BACK=4,HOME=5,PLAY=6,PREV_TRACK=7,NEXT_TRACK=8,
        COLOR=9,UP=10,DOWN=11,SET=12,QUICK=13,NAV=14,MUSIC=15,VEHICLE=16,
        EXPAND=17,ZOOM_IN=18,ZOOM_OUT=19,OVERVIEW=20,PREV_DATA=21,NEXT_DATA=22,DETAIL=23,
        EXIT_CAST=24;
    static final String[] ACTIONS={"忽略","上一项","下一项","确认","返回","回桌面","播放 / 暂停","上一曲","下一曲","切换配色",
        "随页面 · 上","随页面 · 下","随页面 · 确认","控制中心","导航 / 仪表","打开音乐","打开车况",
        "全屏仪表","放大地图","缩小地图","全览 / 跟随","上组车况","下组车况","车况详情","退出 AWAKEN"};
    private static final int[] ORIGINAL={1,2,3,4,5,1,2,0,0,9,6};
    static final int[] DEFAULTS={UP,DOWN,SET,BACK,QUICK,PREV_TRACK,NEXT_TRACK,MUSIC,EXIT_CAST,NAV,PLAY,0,0,0,0};
    static final int LONG=450,DOUBLE=280,REPEAT=150;
    static final int DASH=0,MAP=1,PLAYER=2,CAR=3;
    static final String[] PAGES={"仪表","导航","音乐","车况"};
    static final String[] DATA={"保护板","控制器","车辆胎压","骑行记录"};
    static final int[] SHORTCUTS={NAV,MUSIC,VEHICLE,EXPAND,COLOR,PLAY};
    private final int[] map;
    private final Gesture gesture;
    int count,lastSlot=-1,lastAction,focus,page,track=1,quickFocus,data,zoom=15;
    boolean playing,alternate,quick,expanded,overview,detail;

    // v1 saved the whole grid even for a one-cell edit. Upgrade only unchanged defaults.
    static int setting(int slot,int value,boolean legacy){
        if(value<0||value>=ACTIONS.length||(legacy&&(slot>=ORIGINAL.length||value==ORIGINAL[slot])))return DEFAULTS[slot];
        return value;
    }
    CastKeys(int[] settings){
        map=DEFAULTS.clone();
        gesture=new Gesture(map,this::fire);
        for(int i=0;i<Math.min(settings.length,map.length);i++)map[i]=setting(i,settings[i],false);
    }
    // Keep the original star double-tap at index 10 in preferences and on RDC1.
    static int doubleSlot(int key){return key==4?10:11+key;}
    static int[] buttonOrder(){
        int[] order=new int[DEFAULTS.length];
        for(int i=0;i<BUTTONS.length;i++){
            order[3*i]=i;order[3*i+1]=i+BUTTONS.length;order[3*i+2]=doubleSlot(i);
        }
        return order;
    }
    static String title(int slot){
        if(slot>=10)return BUTTONS[slot==10?4:slot-11]+"双击";
        return BUTTONS[slot%5]+(slot>=5?"长按":"短按");
    }
    String feedback(){
        return lastSlot<0?"等待按键":title(lastSlot)+"  ·  "+ACTIONS[lastAction];
    }
    void sample(int code,long now){gesture.sample(code,now);}
    /** Shared only at the input layer. Never turn a lost key-up into a press. */
    static final class Gesture {
        private final java.util.function.IntConsumer emit;
        private final int[] map;
        Gesture(int[] map,java.util.function.IntConsumer emit){this.map=map;this.emit=emit;}
        private int epoch;
        void reset(){epoch++;held=-1;repeats=0;pending=-1;longFired=false;}
        private int held=-1,repeats,pending=-1;
        private long pressedAt,nextRepeat,singleAt;
        private boolean longFired;
        // 0 = released, 1..5 = one held key. Resolve context when the gesture fires.
        void sample(int code,long now){
            if(code<0||code>5)throw new IllegalArgumentException("key");
            // A callback can change pages and synchronously cancel this gesture.
            // Do not restore the old hold or arm another tap on the new page.
            int entry=epoch;
            int key=code-1;
            if(pending>=0&&(now>=singleAt||key>=0&&key!=pending)){
                int previous=pending;pending=-1;emit.accept(previous);
                if(entry!=epoch)return;
            }
            if(held>=0&&!longFired&&now-pressedAt>=LONG){
                longFired=true;emit.accept(held+5);
                if(entry!=epoch)return;
                nextRepeat=now+REPEAT;
            }
            if(key==held){
                if(held>=0&&held<2&&longFired&&now>=nextRepeat&&repeats<30){
                    int action=map[held+5];
                    if(action==PREV||action==NEXT){emit.accept(held+5);repeats++;nextRepeat=now+REPEAT;}
                }
                return;
            }
            if(held>=0&&!longFired){
                if(key<0&&map[doubleSlot(held)]!=0){pending=held;singleAt=now+DOUBLE;}
                else {emit.accept(held);if(entry!=epoch)return;}
            }
            held=key;pressedAt=now;repeats=0;longFired=false;
            if(key>=0&&key==pending){
                pending=-1;longFired=true;nextRepeat=Long.MAX_VALUE;emit.accept(doubleSlot(key));
            }
        }
    }
    static boolean allowedPage(int screen,int vehiclePage){
        return ShellPolicy.page(screen)&&(screen!=12||vehiclePage>=0&&vehiclePage<=4);
    }
    // Only these four pages have instrument focus rings and contextual commands.
    static int focusPage(int screen,int vehiclePage){
        if(screen==12&&(vehiclePage==0||vehiclePage==1))return CAR;
        return screen==0||screen==1||screen==2?screen:-1;
    }
    static int resolvePage(int action,int page,boolean quick,int quickFocus,int focus){
        if(action!=UP&&action!=DOWN&&action!=SET)return action;
        boolean up=action==UP,ok=action==SET;
        if(quick)return ok?SHORTCUTS[quickFocus]:up?PREV:NEXT;
        switch(page){
            case MAP:return ok?OVERVIEW:up?ZOOM_IN:ZOOM_OUT;
            case PLAYER:return ok?PLAY:up?PREV_TRACK:NEXT_TRACK;
            case CAR:return ok?DETAIL:up?PREV_DATA:NEXT_DATA;
            default:return ok?(focus==DASH?EXPAND:OPEN):up?PREV:NEXT;
        }
    }
    // RDC1 only simulates pages. Keep its original HOME response and action range.
    private int resolve(int action){return action==EXIT_CAST?HOME:resolvePage(action,page,quick,quickFocus,focus);}
    String hint(int slot){
        int action=resolve(map[slot]);
        if(action==OPEN&&quick)action=SHORTCUTS[quickFocus];
        switch(action){
            case OPEN:return PAGES[focus];
            case PLAY:return playing?"暂停":"播放";
            case QUICK:return quick?"收起":"控制中心";
            case NAV:return page==MAP?"回仪表":"导航";
            case OVERVIEW:return overview?"跟随":"全览";
            case DETAIL:return detail?"概览":"详情";
            case EXPAND:return expanded?"退出全屏":"全屏";
            default:return ACTIONS[action];
        }
    }
    private void enter(int target){
        page=focus=target;expanded=detail=overview=false;
    }
    private void fire(int slot){
        int action=resolve(map[slot]);
        if(quick&&action==OPEN)action=SHORTCUTS[quickFocus];
        lastAction=action;lastSlot=slot;count++;
        if(action==0)return;
        if(action==QUICK){
            quick=!quick;
            if(quick)quickFocus=0;
            return;
        }
        if(action==PREV||action==NEXT){
            int step=action==PREV?-1:1;
            if(quick)quickFocus=(quickFocus+step+SHORTCUTS.length)%SHORTCUTS.length;
            else{
                int next=(focus+step+PAGES.length)%PAGES.length;
                enter(DASH);focus=next;
            }
            return;
        }
        if(action==BACK){
            if(quick)quick=false;
            else if(detail)detail=false;
            else if(overview)overview=false;
            else if(expanded)expanded=false;
            else if(page!=DASH){int previous=page;enter(DASH);focus=previous;}
            else focus=DASH;
            return;
        }
        quick=false;
        switch(action){
            case OPEN:enter(focus);break;
            case HOME:enter(DASH);break;
            case PLAY:playing=!playing;break;
            case PREV_TRACK:track=track==1?9:track-1;break;
            case NEXT_TRACK:track=track%9+1;break;
            case COLOR:alternate=!alternate;break;
            case NAV:enter(page==MAP?DASH:MAP);break;
            case MUSIC:enter(PLAYER);break;
            case VEHICLE:enter(CAR);break;
            case EXPAND:boolean next=!expanded;enter(DASH);expanded=next;break;
            case ZOOM_IN:case ZOOM_OUT:
                if(page!=MAP)enter(MAP);
                overview=false;zoom=Math.max(12,Math.min(18,zoom+(action==ZOOM_IN?1:-1)));break;
            case OVERVIEW:if(page!=MAP)enter(MAP);overview=!overview;break;
            case PREV_DATA:case NEXT_DATA:
                if(page!=CAR)enter(CAR);
                data=(data+DATA.length+(action==PREV_DATA?-1:1))%DATA.length;break;
            case DETAIL:if(page!=CAR)enter(CAR);detail=!detail;break;
        }
    }
}
