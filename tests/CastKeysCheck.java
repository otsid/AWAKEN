package local.roaddeck;

public final class CastKeysCheck {
    private static final int UP=1,DOWN=2,SET=3,BACK=4,STAR=5;
    private static long now;
    private static CastKeys k;
    private static void newSession(){k=new CastKeys(new int[0]);now=0;}
    private static void press(int code,int duration){
        k.sample(code,now);
        k.sample(0,now+=duration);
        now+=50;
    }
    private static void tap(int code){press(code,75);}
    private static void hold(int code){press(code,CastKeys.LONG);}
    private static void settle(){k.sample(0,now+=CastKeys.DOUBLE);}
    private static void pages(){
        newSession();
        tap(SET);assert k.expanded;
        tap(BACK);assert !k.expanded;
        tap(DOWN);assert k.focus==1&&k.page==0;
        tap(SET);assert k.page==1&&k.hint(0).equals("放大地图");
        for(int i=0;i<10;i++)tap(UP);
        assert k.zoom==18;
        for(int i=0;i<10;i++)tap(DOWN);
        assert k.zoom==12;
        tap(SET);assert k.overview;
        tap(BACK);assert !k.overview&&k.page==1;
        tap(BACK);assert k.page==0&&k.focus==1;
        tap(DOWN);tap(SET);assert k.page==2;
        tap(UP);assert k.track==9;
        tap(DOWN);tap(SET);assert k.track==1&&k.playing;
        tap(BACK);tap(DOWN);tap(SET);
        assert k.page==3;
        tap(UP);assert k.data==3;
        tap(SET);tap(DOWN);assert k.detail&&k.data==0;
        tap(BACK);assert k.page==3&&!k.detail;
        tap(SET);hold(BACK);assert !k.detail&&k.page==0&&k.focus==0;
    }
    private static void gestures(){
        newSession();
        k.sample(STAR,0);k.sample(0,50);k.sample(0,329);assert k.count==0;
        k.sample(0,330);assert k.quick&&k.count==1;
        now=400;
        tap(UP);assert k.quickFocus==5;
        tap(SET);assert !k.quick&&k.playing&&k.lastAction==CastKeys.PLAY;
        tap(STAR);tap(STAR);settle();assert !k.playing&&!k.quick&&k.lastSlot==10;
        hold(STAR);assert k.page==1&&k.lastSlot==9;
        hold(UP);hold(DOWN);assert k.track==1&&k.page==1;
        hold(STAR);assert k.page==0;
        hold(SET);assert k.page==2;
        tap(STAR);settle();tap(BACK);assert k.page==2&&!k.quick;
        tap(STAR);tap(DOWN);assert k.quick&&k.quickFocus==1;
        tap(SET);assert k.page==2&&!k.quick;
        k.sample(UP,now);k.sample(UP,now+449);int count=k.count;
        k.sample(UP,now+450);k.sample(UP,now+3200);k.sample(0,now+3300);
        assert k.count==count+1&&k.lastAction==CastKeys.PREV_TRACK;
    }
    private static void doubles(){
        for(int key=0;key<5;key++){
            int slot=CastKeys.doubleSlot(key);
            assert CastKeys.title(slot).equals(CastKeys.BUTTONS[key]+"双击");
            int[] custom=CastKeys.DEFAULTS.clone();
            custom[slot]=CastKeys.HOME;
            custom[key+5]=CastKeys.NEXT;
            java.util.List<Integer> events=new java.util.ArrayList<>();
            CastKeys.Gesture g=new CastKeys.Gesture(custom,events::add);
            g.sample(key+1,0);g.sample(0,45);g.sample(key+1,324);
            g.sample(key+1,900);g.sample(0,950);
            assert events.equals(java.util.Arrays.asList(slot)):events;
            g.sample(key+1,1000);g.sample(0,1050);g.sample(0,1330);
            g.sample(key+1,1400);g.sample(0,1850);
            assert events.equals(java.util.Arrays.asList(slot,key,key+5)):events;
            g.sample(key+1,2100);g.sample(0,2150);g.sample((key+1)%5+1,2220);
            assert events.size()==4&&events.get(3)==key;
            g.reset();g.sample(0,3000);assert events.size()==4;
        }
    }
    private static void mapping(){
        assert CastKeys.setting(0,1,true)==CastKeys.UP;
        assert CastKeys.setting(0,8,true)==8;
        assert CastKeys.setting(0,1,false)==1;
        assert CastKeys.setting(4,99,false)==CastKeys.QUICK;
        int[] custom=CastKeys.DEFAULTS.clone();
        custom[0]=8;custom[10]=0;custom[4]=5;custom[6]=2;
        k=new CastKeys(custom);now=0;
        tap(UP);assert k.track==2;
        tap(STAR);assert k.lastAction==5;
        k.sample(DOWN,now);for(int i=0;i<100;i++)k.sample(DOWN,now+500+160*i);
        assert k.count==33;
        try{k.sample(6,now+18000);throw new AssertionError();}catch(IllegalArgumentException expected){}
    }
    private static void liveInput(){
        for(int i=-1;i<15;i++)for(int tab=-1;tab<=5;tab++){
            assert CastKeys.allowedPage(i,tab)==(i==0||i==1||i==2||i==4||i==5||i==10||i==12&&tab>=0&&tab<=4);
            int focus=CastKeys.focusPage(i,tab);
            assert focus==(i>=0&&i<=2?i:i==12&&(tab==0||tab==1)?CastKeys.CAR:-1);
            CastMenu menu=new CastMenu();
            menu.enter(focus,tab,100);
            if(focus<0){
                assert !menu.visible(101);
                assert menu.press(CastKeys.SET,102)==CastMenu.Command.NONE;
            }
        }
        java.util.EnumSet<CastMenu.Tile> reached=java.util.EnumSet.noneOf(CastMenu.Tile.class);
        int current=CastKeys.DASH;
        for(int next:new int[]{1,2,4,5,3,0}){
            assert CastMenu.moveHome(current,1)==next&&CastMenu.moveHome(next,-1)==current;
            if(next==4||next==5){
                assert CastMenu.tabIndex(next)==next-1;
                assert CastKeys.resolvePage(CastKeys.SET,0,false,0,next)==CastKeys.OPEN;
                assert CastMenu.homeTile(next)==(next==4?CastMenu.Tile.APPS:CastMenu.Tile.SETTINGS);
            }else assert CastMenu.homeTile(next)==null;
            current=next;
        }
        int tile=0;
        for(int i=0;i<CastMenu.tiles.length;i++){
            assert reached.add(CastMenu.tiles[tile]);
            if(i<CastKeys.SHORTCUTS.length)assert CastMenu.tiles[tile].action==CastKeys.SHORTCUTS[i];
            int next=CastMenu.moveTile(tile,1);
            assert CastMenu.moveTile(next,-1)==tile;
            tile=next;
        }
        assert tile==0&&reached.size()==12&&reached.equals(java.util.EnumSet.allOf(CastMenu.Tile.class));
        java.util.List<Integer> slots=new java.util.ArrayList<>();
        CastKeys.Gesture g=new CastKeys.Gesture(CastKeys.DEFAULTS,slots::add);
        g.sample(1,0);g.reset();g.sample(0,1000);
        g.sample(5,1100);g.sample(0,1140);g.reset();g.sample(0,1500);
        assert slots.isEmpty();
        g.sample(3,1600);g.sample(0,1660);assert slots.size()==1&&slots.get(0)==2;
        assert CastKeys.resolvePage(CastKeys.SET,0,false,0,1)==CastKeys.OPEN;
        assert CastKeys.resolvePage(CastKeys.SET,1,false,0,1)==CastKeys.OVERVIEW;
        assert CastKeys.resolvePage(CastKeys.SET,2,false,0,2)==CastKeys.PLAY;
        assert CastKeys.resolvePage(CastKeys.DOWN,3,false,0,3)==CastKeys.NEXT_DATA;
        assert CastKeys.resolvePage(CastKeys.SET,3,true,0,3)==CastKeys.NAV;
    }
    private static void subpages(){
        CastMenu menu=new CastMenu();
        menu.enter(CastKeys.DASH,0,0);
        assert !menu.visible(0);
        assert menu.press(CastKeys.SET,1)==CastMenu.Command.NONE;
        menu.enter(CastKeys.MAP,0,2);
        assert menu.press(CastKeys.DOWN,5)==CastMenu.Command.NONE&&menu.index()==1;
        assert menu.press(CastKeys.SET,6)==CastMenu.Command.IN;
        assert menu.press(CastKeys.UP,7)==CastMenu.Command.NONE;
        assert menu.press(CastKeys.SET,8)==CastMenu.Command.FULL;
        menu.press(CastKeys.PREV,9);
        assert menu.press(CastKeys.OPEN,10)==CastMenu.Command.ROUTE;
        menu.enter(CastKeys.PLAYER,0,100);
        assert menu.index()==1&&menu.visible(7099)&&!menu.visible(7100);
        assert menu.press(CastKeys.SET,7100)==CastMenu.Command.NONE;
        assert menu.press(CastKeys.SET,7110)==CastMenu.Command.TOGGLE;
        assert menu.press(CastKeys.DOWN,7120)==CastMenu.Command.NONE;
        assert menu.press(CastKeys.SET,7130)==CastMenu.Command.NEXT_SONG;
        menu.press(CastKeys.DOWN,7140);
        assert menu.press(CastKeys.SET,7150)==CastMenu.Command.SOURCES;
        menu.openSources(new String[]{"A","B","C","D","E","F","G"},0);
        assert menu.picking()&&menu.index()==0;
        assert menu.press(CastKeys.UP,7160)==CastMenu.Command.NONE;
        assert menu.first()==2&&menu.index()==6;
        assert menu.press(CastKeys.SET,7170)==CastMenu.Command.CHOOSE_SOURCE;
        assert menu.back(7180)&&menu.index()==3&&!menu.back(7190);
        menu.openSources(new String[]{"A"},0);
        menu.cancel();
        assert !menu.picking()&&!menu.visible(7200)&&menu.press(CastKeys.OPEN,7200)==CastMenu.Command.NONE;
        menu.enter(CastKeys.CAR,0,7300);
        assert menu.press(CastKeys.DOWN,7310)==CastMenu.Command.NONE&&menu.index()==1;
        assert menu.press(CastKeys.SET,7320)==CastMenu.Command.CONTROLLER;
        menu.press(CastKeys.DOWN,7330);
        assert menu.press(CastKeys.SET,7340)==CastMenu.Command.READINGS;
        assert "收起读数".equals(menu.label(2,false,true,false));
        menu.press(CastKeys.DOWN,7350);
        assert menu.press(CastKeys.SET,7360)==CastMenu.Command.DIAGNOSTICS;
        menu.press(CastKeys.DOWN,7370);
        assert menu.press(CastKeys.SET,7375)==CastMenu.Command.ENERGY;
        menu.press(CastKeys.DOWN,7380);
        assert menu.press(CastKeys.SET,7390)==CastMenu.Command.BATTERY;
        menu.enter(CastKeys.CAR,1,7400);
        assert menu.index()==1;
    }
    public static void main(String[] args){
        liveInput();subpages();
        pages();gestures();mapping();doubles();
        for(int[] pair:new int[][]{{3168,1440},{1584,720},{1024,600},{1280,720},{1440,3168},{800,600}}){
            int[] size=CastSize.fit(pair[0],pair[1]);
            assert size[0]<=1024&&size[1]<=600&&(size[0]==1024||size[1]==600);
            assert size[0]%2==0&&size[1]%2==0;
            assert Math.abs(size[0]*pair[1]-size[1]*pair[0])<=Math.max(pair[0],pair[1]);
        }
        assert CastSize.WIDTH==1024&&CastSize.HEIGHT==600;
        for(int h:new int[]{480,488,600}){
            assert CastSize.panelHeight(1024,h,true)==h;
            assert CastSize.panelHeight(1024,h,false)==600;
            assert CastSize.panelHeight(1280,h,true)==600;
            assert CastSize.span(1024,h,1024,h)==1024&&CastSize.span(h,1024,h,1024)==h;
            assert CastSize.span(1024,600,1024,h)==Math.round(1024*h/600f);
            assert CastSize.span(600,1024,h,1024)==h;
            assert CastSize.span(h,1024,600,1024)==h;
            assert Math.abs((720+CastSize.mistExtra(h))*1024f/1584-h)<0.5;
            assert CastSize.mistExtra(h)==(h==600?208:h==480?23:35);
            for(int[] source:new int[][]{{3168,1440},{1920,1080},{1024,600},{1344,640},{800,600}}){
                int[] page=CastSize.fit(source[0],source[1],h);
                assert page[0]<=1024&&page[1]<=h;
                assert Math.abs(page[0]*source[1]-page[1]*source[0])<=Math.max(source[0],source[1]);
                int split=CastSize.split(page[1],source[1],source[1]*5/6,false,h);
                assert split<=page[1]&&split>0;
                if(h-page[1]<58)assert split==page[1];
                int bar=CastSize.menuHeight(h,page[1]);
                assert bar>=76&&h-bar>0;
                assert CastSize.span(page[1],page[0],h-bar,1024)<=h-bar;
            }
        }
        assert CastSize.fit(3168,1440)[1]==466;
        assert CastSize.split(466,1440,1200,false)==388;
        assert CastSize.split(466,1440,1200,true)==466;
        assert CastSize.split(466,1440,-1,false)==466;
        assert CastSize.split(576,1080,950,false)==576;
        for(int h=200;h<=600;h++){
            int split=CastSize.split(h,1440,1200,false);
            int dock=h-split,extra=CastSize.HEIGHT-h;
            assert split>0&&dock>=0&&split+extra+dock==600;
        }
        System.out.println("Cast: RoadDeck pages, quick controls, back stack, gestures and v1 migration passed");
    }
}
