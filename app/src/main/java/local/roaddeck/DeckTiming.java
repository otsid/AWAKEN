package local.roaddeck;

/** UI only. Never scale vehicle, navigation, key or media clocks. */
final class DeckTiming {
    static int tab(int page){return page>=5?4:page==4?3:Math.max(0,page);}
    static int pageAt(int index){return index<3?index:index==3?4:5;}
    static float clampTab(float x){return Math.max(0,Math.min(4,x));}
    // Pull the leading edge forward and let the other edge catch up. Never
    // stretch past a neighbouring label, even when crossing all five tabs.
    static float swell(float t,float distance){
        float p=unit(t),bump=4*p*(1-p);
        return .22f*bump*bump*unit(Math.abs(distance)*1.5f);
    }
    static float follow(float x){
        float raw=clampTab(x),anchor=Math.round(raw),delta=raw-anchor;
        return anchor+delta*(.68f+.64f*Math.abs(delta));
    }
    static int snap(float raw,float tabsPerSecond){
        float lead=Math.max(-.26f,Math.min(.26f,tabsPerSecond*.045f));
        return Math.round(clampTab(raw+lead));
    }
    static boolean dismiss(float dx,float dy,float width,float velocity){
        if(dx<24||dx<Math.abs(dy)*1.35f||velocity< -450)return false;
        return dx>=Math.max(56,Math.min(160,width*.22f))||velocity>=680;
    }
    // A damped response with small overshoot. The endpoints are exact.
    static float spring(float t){
        if(t<=0)return 0;
        if(t>=1)return 1;
        double phase=6.2*t;
        return (float)(1-Math.exp(-phase)*(Math.cos(phase)+Math.sin(phase)));
    }
    // The triangle spans [-8,8] but its centroid is at -8/3. Pause is symmetric.
    static float playOffset(float phase){return (8f/3f)*(1-unit(phase));}
    // Both ends of a dashboard resize start at rest, including a reversal.
    static float resize(float time){
        float t=unit(time);
        return t*t*(3-2*t);
    }
    static boolean musicFade(int from,int to,boolean rich,boolean casting){
        return from==2&&to==0&&rich&&!casting;
    }
    static final int MUSIC_RETURN_MS=420;
    static boolean musicTarget(boolean mist,boolean thunder,boolean expanded){
        return mist||(!thunder&&!expanded);
    }
    static float collapse(float time){return resize(time/.94f);}
    static float sources(float time){return 1-resize(time/.21f);}
    static float dashboard(float time){return resize((time-.12f)/.36f);}
    static float progressOut(float travel){return 1-resize(travel/.35f);}
    static float progressIn(float travel){return resize((travel-.85f)/.15f);}
    static float musicCard(float time){
        // Ease out gently without spring overshoot or a pause at the end.
        float left=1-unit(time);
        return 1-left*left*left;
    }
    static float focus(float distance){
        float x=unit(1-Math.abs(distance));return x*x*(3-2*x);
    }
    static int direction(int from,int to){
        if(from==to)return 0;
        if(from>=10&&to<10)return -1;
        if(to>=10&&from<10)return 1;
        return Integer.compare(to,from);
    }
    static int duration(int base,int speed,boolean light){
        int ms=Math.round(base*(speed==0?.76f:speed==2?1.24f:1f));
        return light?Math.min(155,ms):ms;
    }
    static boolean allowed(boolean master,boolean low,boolean casting,int mode){
        return master&&!low&&(!casting||mode!=2);
    }
    enum Dial {OFF,ACCELERATION,FULL}
    // Smart casting keeps short speed-driven feedback, without animating an idle dial.
    static Dial dial(boolean master,boolean low,boolean theme,int style,boolean casting,int mode){
        if(!allowed(master,low,casting,mode)||!theme||style==0)return Dial.OFF;
        return casting&&mode==0?Dial.ACCELERATION:Dial.FULL;
    }
    static float mix(float a,float b,float t){return a+(b-a)*Math.max(0,Math.min(1,t));}
    static float ease(long age,int ms){
        float t=Math.min(1,Math.max(0,age/(float)Math.max(1,ms)));
        return 1-(1-t)*(1-t)*(1-t);
    }
    static float unit(float value){return Math.min(1,Math.max(0,value));}
    static float percent(float value){return Float.isFinite(value)?unit(value/100):0;}
}
