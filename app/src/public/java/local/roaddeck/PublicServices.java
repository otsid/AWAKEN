package local.roaddeck;

import android.content.Intent;
import android.location.Location;
import android.view.View;
import android.widget.*;

/** Public source set. No vendor SDK, map tiles, network weather or SDK location client. */
final class RoadMap {
    static final boolean EXTERNAL_ONLY=true;
    final LinearLayout page;
    private final Main a;
    RoadMap(Main host){a=host;page=new LinearLayout(a);}
    void configure(){
        int provider=a.activeMap();
        if(provider!=Directions.SYSTEM){
            Intent intent=a.getPackageManager().getLaunchIntentForPackage(Directions.PACKAGES[provider]);
            if(intent!=null){a.open(intent);return;}
        }
        a.mapPref();
    }
    boolean enabled(){return false;}
    boolean bundled(){return false;}
    boolean showing(){return false;}
    boolean driving(){return false;}
    MapAccess.Source source(){return MapAccess.Source.OFF;}
    String locationKey(){return null;}
    Directions.Mode mapMode(){return a.travelMode();}
    void modeChanged(Directions.Mode mode){}
    void search(String text,boolean nearby,boolean plan){
        int provider=a.activeMap();
        a.launchMap(provider,Directions.search(provider,text,nearby));
    }
    void search(String text,boolean nearby){search(text,nearby,false);}
    void saved(double lat,double lon,String name,boolean plan){
        int provider=a.activeMap();
        a.launchMap(provider,Directions.route(provider,lat,lon,name,null,a.travelMode()));
    }
    void ask(){a.searchFor(null,a.activeMap());}
    View castSurface(){return null;}
    void castPage(CastPage data){}
    String castPreview(CastMenu.Command action){return "请在手机地图中操作";}
    void dashboard(boolean on){}
    void dashboardCenter(){}
    boolean castCamera(int action){return false;}
    boolean leaveCastOverview(){return false;}
    void forgetCastOverview(){}
    void previewInsets(int left,int top,int right,int bottom){}
    void edgePreview(boolean full){}
    void layoutChanged(boolean full){}
    void fix(Location fix){}
    void forgetFix(){}
    void updateStyle(){}
    void foreground(boolean active){}
    void activate(){}
    void confirmStop(){}
    void pause(){}
    void stopForeground(){}
    void destroy(){}
}

final class AmapFix {
    AmapFix(PlatformHub owner){}
    boolean start(String key){return false;}
    void stop(){}
}

/** Reuse the header slot as a navigation shortcut. */
final class Weather {
    String currentTemperature(){return "";}
    final TextView normal,mist,thunder;
    Weather(Main a){normal=link(a);mist=link(a);thunder=link(a);}
    private TextView link(Main a){
        TextView t=a.label("导航",15,Main.WHITE);
        t.setContentDescription("打开导航页");
        t.setOnClickListener(v->a.go(1));
        return t;
    }
    void tick(){}
    void pause(){}
    void resume(){}
}

final class VehicleMap extends FrameLayout {
    private final Main a;
    VehicleMap(Main main){super(main);a=main;}
    void bind(VehicleProfile vehicle){
        removeAllViews();
        boolean allowed=vehicle.locationAllowed&&vehicle.located();
        String label=!vehicle.locationAllowed?"暂无位置权限":allowed?"在外部地图查看车辆位置":"暂无车辆坐标";
        TextView button=a.label(label,16,Main.WHITE);addView(button,new LayoutParams(-1,-1));
        if(!allowed)return;
        button.setOnClickListener(v->{
            int provider=a.mapIndex();
            new DriveDialog.Builder(a).setTitle("查看车辆位置")
                .setMessage("将上次上报的位置交给"+Directions.NAMES[provider]+"。坐标可能存在偏差，请核实后使用。")
                .setNegativeButton("取消",null).setPositiveButton("打开地图",(d,i)->{
                    if(button.getParent()!=this||!vehicle.locationAllowed||!vehicle.located())return;
                    double[] point=Directions.geocodingWgs84(vehicle.lat,vehicle.lon,vehicle.datum);
                    a.launchMap(provider,Directions.route(provider,point[0],point[1],"车辆位置",null,a.travelMode()));
                }).show();
        });
    }
    void foreground(boolean visible){}
    void close(){removeAllViews();}
}
