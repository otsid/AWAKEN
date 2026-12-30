package local.roaddeck;

/** Only the initial route response may start a real GPS session. */
final class TripState {
    enum Phase { IDLE, INITIALIZING, ROUTING, STARTING, ACTIVE }
    private Phase phase=Phase.IDLE;
    private boolean rerouting;
    private boolean advance(Phase from,Phase to){
        if(phase!=from)return false;
        phase=to;return true;
    }
    boolean begin(){return advance(Phase.IDLE,Phase.INITIALIZING);}
    boolean initialized(){return advance(Phase.INITIALIZING,Phase.ROUTING);}
    boolean routeReady(){return advance(Phase.ROUTING,Phase.STARTING);}
    boolean started(){return advance(Phase.STARTING,Phase.ACTIVE);}
    boolean active(){return phase==Phase.ACTIVE;}
    boolean busy(){return phase!=Phase.IDLE;}
    void recalculate(){if(active())rerouting=true;}
    boolean recalculated(){
        if(!rerouting)return false;
        rerouting=false;return true;
    }
    boolean rerouting(){return rerouting;}
    boolean canDrawRoute(boolean resumed){return resumed&&active()&&!rerouting;}
    void close(){phase=Phase.IDLE;rerouting=false;}
    // Guidance display only. Keep routing and GPS state independent of the view.
    static String remaining(int seconds){
        if(seconds<0)return "—";
        if(seconds<60)return "不足 1 分钟";
        long minutes=(seconds+59L)/60L;
        return minutes<60?minutes+" 分钟":minutes/60+" 小时"+(minutes%60==0?"":" "+minutes%60+" 分");
    }
    static String distance(int metres){
        if(metres<0)return "—";
        return metres<1000?metres+" 米":String.format(java.util.Locale.CHINA,"%.1f 公里",metres/1000.0);
    }
    static int mediaKeys(int widthDp){
        return widthDp>=548?3:widthDp>=366?1:0;
    }
}
