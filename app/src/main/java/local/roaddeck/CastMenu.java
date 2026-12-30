package local.roaddeck;

import static local.roaddeck.CastKeys.*;

/** Selection on real cast pages. These commands are not preference IDs or USB button codes. */
final class CastMenu {
    // Live shortcuts are separate from the saved action IDs and RDC1 simulator.
    enum Tile {
        ROUTE("导航",NAV), SONGS("音乐",MUSIC), METRICS("车况",VEHICLE),
        LAYOUT("仪表布局",EXPAND), SHADE("切换明暗",COLOR), TRANSPORT("播放 / 暂停",PLAY),
        APPS("应用"), SETTINGS("设置"), THEMES("主题与壁纸"),
        BIKES("车辆选择"), PROFILE("车辆详情"), LOCATION("车辆位置");
        final String label;
        final int action;
        Tile(String label){this(label,0);}
        Tile(String label,int action){this.label=label;this.action=action;}
    }
    static final Tile[] tiles=Tile.values();
    static int moveTile(int index,int step){return (index+step+tiles.length)%tiles.length;}
    // Follow the visible navigation rail, with the vehicle strip as one extra stop.
    // Keep the four simulated RDC1 pages and saved action IDs unchanged.
    static final int APPS_FOCUS=4,SETTINGS_FOCUS=5;
    private static final int[] HOME_ORDER={DASH,MAP,PLAYER,APPS_FOCUS,SETTINGS_FOCUS,CAR};
    static int moveHome(int focus,int step){
        for(int i=0;i<HOME_ORDER.length;i++)if(HOME_ORDER[i]==focus)
            return HOME_ORDER[(i+step+HOME_ORDER.length)%HOME_ORDER.length];
        return DASH;
    }
    static int tabIndex(int focus){return focus==APPS_FOCUS?3:focus==SETTINGS_FOCUS?4:focus;}
    static Tile homeTile(int focus){
        return focus==APPS_FOCUS?Tile.APPS:focus==SETTINGS_FOCUS?Tile.SETTINGS:null;
    }
    enum Command {
        NONE, DASHBOARD, SONG_PAGE, CAR_PAGE, FULL, IN, OUT, CENTER, ROUTE, PREVIOUS, TOGGLE, NEXT_SONG,
        SOURCES, CHOOSE_SOURCE, BATTERY, CONTROLLER, READINGS, DIAGNOSTICS, ENERGY
    }
    private static final Command[] EXTERNAL={Command.DASHBOARD,Command.SONG_PAGE,Command.CAR_PAGE};
    private boolean external;
    private static final Command[] NAVIGATION={Command.FULL,Command.IN,Command.OUT,Command.CENTER,Command.ROUTE};
    private static final Command[] MUSIC_KEYS={Command.PREVIOUS,Command.TOGGLE,Command.NEXT_SONG,Command.SOURCES};
    private static final Command[] VEHICLE_KEYS={Command.BATTERY,Command.CONTROLLER,Command.READINGS,
        Command.DIAGNOSTICS,Command.ENERGY};
    private static final long TIMEOUT=7000;
    private int page,index,parent;
    private long until;
    private String[] sources;
    private String feedback;

    void enter(int page,int tab,long now){enter(page,tab,now,false);}
    void enter(int page,int tab,long now,boolean external){
        this.external=external;
        this.page=page>=DASH&&page<=CAR?page:DASH;
        sources=null;
        index=page==PLAYER?1:page==CAR&&tab==1?1:0;
        reveal(now);
    }
    void reveal(long now){until=now+TIMEOUT;feedback=null;}
    void cancel(){closeSources();until=0;feedback=null;}
    void message(String text){feedback=text;}
    boolean visible(long now){return page!=DASH&&now<until;}
    boolean picking(){return sources!=null;}
    int index(){return index;}
    int size(){return picking()?sources.length:commands().length;}
    int first(){return Math.max(0,Math.min(index-2,size()-5));}
    private Command[] commands(){return page==MAP?(external?EXTERNAL:NAVIGATION):page==PLAYER?MUSIC_KEYS:VEHICLE_KEYS;}
    void openSources(String[] labels,int current){
        if(page!=PLAYER||picking()||labels.length==0)return;
        parent=index;sources=labels;index=current>=0&&current<labels.length?current:0;
    }
    boolean closeSources(){
        if(!picking())return false;
        sources=null;index=parent;return true;
    }
    boolean back(long now){
        if(!closeSources())return false;
        reveal(now);return true;
    }
    Command press(int key,long now){
        if(page==DASH)return Command.NONE;
        boolean armed=visible(now);
        reveal(now);
        if(key==UP||key==PREV||key==DOWN||key==NEXT){
            index=(index+(key==UP||key==PREV?-1:1)+size())%size();
        }else if(armed&&(key==SET||key==OPEN)){
            return picking()?Command.CHOOSE_SOURCE:commands()[index];
        }
        return Command.NONE;
    }
    String title(){
        if(feedback!=null)return feedback;
        return picking()?"播放来源":PAGES[page];
    }
    String label(int i,boolean full,boolean detail,boolean playing){
        if(picking())return sources[i];
        switch(commands()[i]){
            case DASHBOARD:return "返回仪表";
            case SONG_PAGE:return "音乐";
            case CAR_PAGE:return "车况";
            case FULL:return full?"退出全屏":"全屏地图";
            case IN:return "放大";
            case OUT:return "缩小";
            case CENTER:return "回到定位";
            case ROUTE:return "路线全览";
            case PREVIOUS:return "上一曲";
            case TOGGLE:return playing?"暂停":"播放";
            case NEXT_SONG:return "下一曲";
            case SOURCES:return "播放来源";
            case BATTERY:return "保护板";
            case CONTROLLER:return "控制器";
            case READINGS:return detail?"收起读数":"放大读数";
            case DIAGNOSTICS:return "设备诊断";
            case ENERGY:return "本次能耗";
            default:return "";
        }
    }
}
