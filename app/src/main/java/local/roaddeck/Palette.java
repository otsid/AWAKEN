package local.roaddeck;

/** Stable keys. Colors are opaque sRGB; photo dimming is independent of the map style. */
final class Palette {
    static final int RIDGE=0, SPORT=1, HALO=2, ICE=3, RUSH=4, PRISM=5, EVA=6, MIST=7, DOOM=8, DUSK=9, THUNDER=10, WING=11;
    // Stable IDs: earlier builds persisted 1, 4 and 6, not grid positions.
    private static final int[] AVAILABLE={SPORT,RUSH,EVA,MIST,DOOM,DUSK,THUNDER,WING};
    static int[] available(){return AVAILABLE.clone();}
    // Keep rows usable as the catalog grows. Extra entries scroll vertically.
    static int galleryRow(int height,int count,int gap,int min,int max){
        int n=Math.max(1,count);
        return Math.max(min,Math.min(max,(height-gap*(n-1))/n));
    }
    static int resolve(int saved){
        for(int id:AVAILABLE)if(id==saved)return id;
        return SPORT;
    }
    static final String[] NAMES={"","KTM风格","","","极速光轨","","初号机","玄白 MIST · 蝶影","Doom","暮光 DUSK","雷霆 THUNDER","SU7座舱"};
    static final String[] TAGS={"RIDGE","KTM","HALO","AURORA","RUSH","PRISM","EVA / 01","MIST","DOOM","DUSK","THUNDER","SU7"};
    static final int[] COLORS={0xffffc68a,0xffff651b,0xffffbd87,0xff61eddf,0xffe298ff,0xffbfafff,0xffceff60,0xff88634f,0xff65ffb4,0xffffbc82,0xffffcd5f,0xff57dce6,0xff81bfff,0xffc3a4ff,0xffff91a6,0xffb9ed7d,0xff82ff9a};
    static final String[] LABELS={"杏色","竞速橙","香槟金","薄荷青","霓虹紫","雾紫","荧光绿","暖棕","幽焰绿","暮光金","雷霆金","海湾青","冰川蓝","藤紫","蔷薇","青柠","幽绿"};
    static final int[] BASE={0xff0b191a,0xff08090b,0xff190f0e,0xff051323,0xff080611,0xff0c0b15,0xff100e1e,0xfff4f0e9,0xff030d0e,0xff090910,0xff0d0d0d,0xff06101a};
    static final int[] PANELS={0xf016292b,0xf0131519,0xee31201d,0xee0a243b,0xed191429,0xf51c1a2c,0xf126203c,0xffe9e2d8,0xff0c211e,0xff211b22,0xff211e18,0xff142535};
    static final int[] SUPPORT={0xffc5d2d6,0xffd0d2d6,0xffddcec2,0xffbad6e8,0xffddd3ef,0xffc7c2d8,0xffcdc5e5,0xff605953,0xffb2cac3,0xffd7c6bf,0xffded8cb,0xffb3c7d8};
    final int id,accent,base,panel,muted,ink;
    final boolean dim,photo;
    Palette(int theme,int override,boolean dark,boolean customPhoto){
        id=resolve(theme);
        accent=valid(override)?override:COLORS[id];
        base=BASE[id];panel=PANELS[id];muted=SUPPORT[id];
        ink=id==MIST&&accent==COLORS[MIST]?0xfffffdf8:id==SPORT?0xff120c08:0xff08131a;
        dim=dark;photo=customPhoto;
    }
    static int shift(int n){return Math.min(120,Math.max(20,Math.round(n/5f)*5));}
    static int sizePercent(int n){return Math.min(115,Math.max(80,Math.round(n/5f)*5));}
    static String rushSpeed(int km,boolean padded){
        if(km<0)return "—";
        return (padded&&km<10?"0":"")+km;
    }
    static int matrixCells(float speed){return Math.min(160,Math.max(0,Math.round(speed)));}
    static boolean red(float speed,int threshold){return speed>=shift(threshold);}
    static boolean energySide(int id,int width,int height,float density,boolean guide){
        return (id==SPORT||id==RUSH)&&density>0&&width>=density*(guide?680:550)&&height>=density*137;
    }
    static int energyWidth(int width,float density){
        return Math.round(Math.max(176*density,Math.min(width*.308f,282*density)));
    }
    static boolean valid(int color){
        for(int c:COLORS)if(color==c)return true;
        return false;
    }
    // Both endpoints are opaque theme colors.
    static int mix(int from,int to,float t){
        int r=Math.round((from>>16&255)*(1-t)+(to>>16&255)*t);
        int g=Math.round((from>>8&255)*(1-t)+(to>>8&255)*t);
        int b=Math.round((from&255)*(1-t)+(to&255)*t);
        return 0xff000000|r<<16|g<<8|b;
    }
    static int alpha(int color,int opacity){return (color&0xffffff)|(Math.max(0,Math.min(255,opacity))<<24);}
    int tint(int value){
        if(id==MIST){
            if(value==0xfffffaf1)return 0xff211e1b;
            if(value==0xffff8072||value==0xffff928c)return 0xffa03222;
            if(value==0xff64e9b1)return 0xff266347;
        }
        switch(value){
            case 0xff08151d:return base;
            case 0xffffc68a:case 0xffffc587:case 0xffffcd97:return accent;
            case 0xff26190e:return ink;
            case 0xffc5d2d6:return muted;
            case 0xf011252e:case 0xf010232a:return panel;
            case 0xd913252f:return alpha(panel,221);
            case 0xff1e3541:case 0xff213b43:case 0xff1d363e:case 0xff10242c:case 0xff152a31:return alpha(panel,255);
            case 0xf012242d:case 0xce203743:case 0xe1132530:case 0xe5122630:case 0xc410252e:return alpha(panel,value>>>24);
            case 0xff29353a:return alpha(accent,55);
            case 0x25ffbc77:case 0x40ffbe76:case 0x24ffc68a:case 0x45ffc68a:return alpha(accent,value>>>24);
            default:return value;
        }
    }
    // The warm brown preset and the brighter accents need different contrast on light paper.
    int settingsAccent(){
        if(id==MIST)return accent==COLORS[MIST]?accent:mix(accent,tint(0xfffffaf1),.59f);
        return accent==COLORS[MIST]?mix(accent,0xfffffaf1,.50f):accent;
    }
    boolean nightMap(){return dim||id==DUSK||id==THUNDER;}
    int radius(int requested){
        if(id==DUSK&&requested>=12)return Math.min(26,requested+4);
        if(requested<12)return requested;
        if(id==WING)return Math.min(28,requested+6);
        if(id==THUNDER)return 6;
        if(id==SPORT)return Math.max(6,requested-10);
        if(id==HALO)return requested+4;
        if(id==EVA)return Math.max(8,requested-7);
        if(id==PRISM)return Math.min(18,requested);
        if(id==ICE)return Math.max(10,requested-3);
        if(id==RUSH)return Math.max(8,requested-7);
        return requested;
    }
}
