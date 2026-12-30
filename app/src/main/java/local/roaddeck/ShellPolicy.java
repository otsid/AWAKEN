package local.roaddeck;
import java.util.*;
final class ShellPolicy {
    static final String PLAYER_RETURN="local.roaddeck.action.RETURN_TO_MUSIC";
    static boolean musicReturn(String action,boolean fromHistory,boolean driving){
        return PLAYER_RETURN.equals(action)&&!fromHistory&&!driving;
    }
    static boolean canLaunch(boolean exported,boolean appEnabled,boolean manifestEnabled,
                             boolean useDefault,boolean explicitlyEnabled){
        return exported&&appEnabled&&(useDefault?manifestEnabled:explicitlyEnabled);
    }
    enum Destination { NAVIGATION, MUSIC, DETAILS }
    static Destination destination(boolean map,boolean music){
        if(map)return Destination.NAVIGATION;
        return music?Destination.MUSIC:Destination.DETAILS;
    }
    // Window dp rather than panel pixels: configuration changes rebuild Main with new bounds.
    static boolean stackHome(int width,int height){
        return height>=500&&width<height*1.32f;
    }
    static boolean shortWindow(int height){return height<300;}
    // A single central camera intersects the middle row only. Keep the full safe
    // inset for corner cameras, large notches and windows with ambiguous bounds.
    static boolean middleCamera(int w,int h,int left,int right,int y0,int y1){
        return w>h&&h>0&&(left>0 ^ right>0)&&Math.max(left,right)<=w/10
            &&y0<y1&&y0>=h*.4f&&y1<=h*.6f;
    }
    static int cameraGap(int safe,int occupied){
        return Math.max(0,safe-occupied);
    }
    static int dock(int height,boolean home){
        return shortWindow(height)?40:height<332?44:home?46:56;
    }
    static int gridColumns(int width){
        return width<340?2:width<470?3:width<620?4:width<960?5:6;
    }
    static int gridRows(int height){
        return height<322?1:height<460?2:height<600?3:4;
    }
    // In the 1584-unit artwork, a small central camera can sit on the rail
    // background or the portrait. Only reserve space for any excess depth.
    static final int MIST_RAIL_X=16,ART_CAMERA=80;
    static int artLeftPadding(int width,int safeLeft,int right,boolean middle){
        int edge=middle?ART_CAMERA:MIST_RAIL_X;
        int usable=width-safeLeft-right;
        if(usable<=0||safeLeft<=0)return safeLeft;
        return Math.max(0,safeLeft-usable*edge/(1584-edge));
    }
    // Full-bleed illustrated themes share one coordinate space for artwork and touch targets.
    // Bound deformation on foldables, narrow splits and ultrawide panels.
    static int artInsetX(int w,int h){return Math.max(0,(w-Math.round(h*2.45f))/2);}
    static int artInsetY(int w,int h){return Math.max(0,(h-Math.round(w/1.68f))/2);}
    // The header, dock and margins use about 136dp on the landscape home.
    static int doomBarHeight(int screenHeightDp){
        return Math.max(44,Math.min(80,Math.round((screenHeightDp-136)*.25f)));
    }
    static int railWidth(int screenDp){
        return Math.min(300,Math.max(194,Math.round(screenDp*.286f)));
    }
    // Leave at least 99dp for GPS with a short date and 114dp with a full date.
    static int dateWidth(int availablePx,float density){
        int room=availablePx-Math.round(114*density);
        if(room>=Math.round(110*density))return 105;
        return availablePx>=Math.round(148*density)?44:0;
    }
    static String wifiName(String ssid){
        if(ssid==null)return "Wi-Fi";
        if(ssid.length()>=2&&ssid.startsWith("\"")&&ssid.endsWith("\""))
            ssid=ssid.substring(1,ssid.length()-1);
        return ssid.trim().isEmpty()||"<unknown ssid>".equalsIgnoreCase(ssid)?"Wi-Fi":ssid;
    }
    static String wifiBand(int mhz){
        if(mhz>=2400&&mhz<=2500)return "2.4 GHz";
        if(mhz>=4900&&mhz<5925)return "5 GHz";
        if(mhz>=5925&&mhz<=7125)return "6 GHz";
        if(mhz>=57000&&mhz<=71000)return "60 GHz";
        return "—";
    }
    // Full preview paints the entire window. Only the controls need symmetric safe gutters.
    static int mapGutter(int width,int left,int right,int gap,int minButtons){
        int side=Math.max(left,right);
        int spare=Math.max(0,width-minButtons);
        return Math.min(side+gap,spare/2);
    }
    static boolean animatePage(int previous,int next,long interval,boolean embedded){
        return previous!=next&&interval>=120&&next!=0&&!embedded;
    }
    static boolean page(int id){return id==0||id==1||id==2||id==4||id==5||id==10||id==12;}
    static List<String> visible(Collection<String> all,Collection<String> order){
        LinkedHashSet<String> ids=new LinkedHashSet<>(order);
        ids.retainAll(all);return new ArrayList<>(ids);
    }
    static List<String> byLabel(Map<String,String> labels){
        List<String> ids=new ArrayList<>(labels.keySet());
        java.text.Collator collator=java.text.Collator.getInstance();
        ids.sort((left,right)->{
            int order=collator.compare(labels.get(left),labels.get(right));
            return order!=0?order:left.compareTo(right);
        });
        return ids;
    }
    static int limit(int page,int count,int size){
        return Math.max(0,Math.min(page,Math.max(0,count-1)/size));
    }
    // One page per drag. A short flick needs less travel than a slow drag.
    static int gridStep(int page,int pages,float dxDp,float dyDp,float widthDp,long elapsed){
        float distance=Math.abs(dxDp);
        float threshold=elapsed<=220?32:Math.max(36,Math.min(72,widthDp*.16f));
        if(distance<threshold||distance<Math.abs(dyDp)*1.2f)return 0;
        return dxDp<0?(page+1<pages?1:0):(page>0?-1:0);
    }
    // Manual browsing is scoped to the music page, never a global playback filter.
    static String filter(int screen,String browse){
        return screen==2&&browse!=null?browse:"";
    }
    static int rank(boolean playing,boolean buffering,boolean paused,boolean lastPlayed){
        if(playing)return 40;
        if(buffering)return 30;
        if(paused)return lastPlayed?21:20;
        return lastPlayed?11:10;
    }
    static long playbackPosition(long position,long duration,boolean playing,long updated,long now,float speed){
        if(position<0)return -1;
        double value=position;
        if(playing&&updated>0&&updated<now&&Float.isFinite(speed))
            value+=(now-updated)*(double)speed;
        return Math.max(0,Math.min(duration>0?duration:Long.MAX_VALUE,(long)value));
    }
    // Spotify exposes a browser entry, but not a usable car catalogue on this device.
    // Gate only MediaBrowser discovery; keep active media sessions and queue controls.
    static boolean directoryAllowed(String pkg){
        return pkg!=null&&!pkg.isEmpty()&&!"com.spotify.music".equals(pkg);
    }
    static boolean accept(String selected,String actual,boolean music){
        return music&&actual!=null&&(selected.isEmpty()||selected.equals(actual));
    }
}
