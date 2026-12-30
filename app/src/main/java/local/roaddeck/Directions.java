package local.roaddeck;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Locale;

/** Build requests without Android dependencies so all providers can be tested offline. */
final class Directions {
    static final int SYSTEM=0, AMAP=1, BAIDU=2, GOOGLE=3;
    static final String[] NAMES={"系统地图", "高德地图", "百度地图", "Google 地图"};
    static final String[] PACKAGES={"", "com.autonavi.minimap", "com.baidu.BaiduMap", "com.google.android.apps.maps"};
    private static final String SRC="&src=andr.local.roaddeck";
    private Directions() {}
    enum Mode {
        EBIKE("电动车","电动车骑行"), BIKE("自行车","自行车骑行"), CAR("汽车","汽车驾车");
        final String label,title;
        Mode(String label,String title){this.label=label;this.title=title;}
        static Mode saved(String value){
            for(Mode mode:values())if(mode.name().equals(value))return mode;
            return EBIKE;
        }
        boolean manualAddress(int provider){
            return !(provider==AMAP&&this==CAR || provider==GOOGLE&&this!=EBIKE);
        }
        boolean manualPoint(int provider,boolean hasOrigin){
            return provider==SYSTEM || (provider==BAIDU&&(!hasOrigin||this==EBIKE)) || (provider==GOOGLE&&this==EBIKE);
        }
    }
    // A numeric SDK error alone does not establish a permission failure. Never display the raw request details.
    static boolean permissionDenied(String description,String detail){
        String message=String.valueOf(description)+" "+detail;
        return message.contains("INSUFFICIENT_PRIVILEGES")||message.contains("权限不足")
                ||java.util.regex.Pattern.compile("(?<![0-9.])10012(?![0-9.])").matcher(message).find();
    }
    private static String encode(String value) {
        try { return URLEncoder.encode(value, "UTF-8").replace("+", "%20"); }
        catch (UnsupportedEncodingException impossible) { throw new AssertionError(impossible); }
    }
    static String search(int provider, String input, boolean nearby) {
        String s=input.trim();
        if(s.isEmpty()) throw new IllegalArgumentException("Empty query");
        String q=encode(s);
        switch(provider){
            case AMAP:
                // "arroundpoi" is the provider's literal scheme, not a typo.
                return "androidamap://"+(nearby?"arroundpoi":"poi")+"?sourceApplication=RoadDeck&keywords="+q+"&dev=0";
            case BAIDU: return "baidumap://map/place/"+(nearby?"nearby":"search")+"?query="+q+SRC;
            case GOOGLE: return "https://www.google.com/maps/search/?api=1&query="+q;
            default: return "geo:0,0?q="+q;
        }
    }
    // A typed street name is not a verified coordinate. Don't silently geocode a duplicate name.
    static String address(int provider, String query, Mode mode) {
        if(query.trim().isEmpty()) throw new IllegalArgumentException("Empty destination");
        if(mode.manualAddress(provider))return search(provider,query,false);
        if(provider==AMAP)return "androidamap://keywordNavi?sourceApplication=RoadDeck&keyword="+encode(query.trim())+"&style=0";
        return googleRoute(query.trim(),mode);
    }
    private static String googleRoute(String dest,Mode mode){
        return "https://www.google.com/maps/dir/?api=1&travelmode="+(mode==Mode.BIKE?"bicycling":"driving")+"&destination="+encode(dest);
    }
    static boolean valid(double lat,double lon){
        return lat>=-90 && lat<=90 && lon>=-180 && lon<=180;
    }
    private static boolean outsideChina(double lat,double lon){
        return lon<72.004||lon>137.8347||lat<0.8293||lat>55.8271;
    }
    private static double transformLat(double x,double y){
        double result=-100+2*x+3*y+0.2*y*y+0.1*x*y+0.2*Math.sqrt(Math.abs(x));
        result+=(20*Math.sin(6*Math.PI*x)+20*Math.sin(2*Math.PI*x))*2/3;
        result+=(20*Math.sin(Math.PI*y)+40*Math.sin(Math.PI/3*y))*2/3;
        result+=(160*Math.sin(Math.PI/12*y)+320*Math.sin(Math.PI/30*y))*2/3;
        return result;
    }
    private static double transformLon(double x,double y){
        double result=300+x+2*y+0.1*x*x+0.1*x*y+0.1*Math.sqrt(Math.abs(x));
        result+=(20*Math.sin(6*Math.PI*x)+20*Math.sin(2*Math.PI*x))*2/3;
        result+=(20*Math.sin(Math.PI*x)+40*Math.sin(Math.PI/3*x))*2/3;
        result+=(150*Math.sin(Math.PI/12*x)+300*Math.sin(Math.PI/30*x))*2/3;
        return result;
    }
    /** AMap continuous location is GCJ-02; normalize the app's internal contract to WGS-84. */
    static double[] gcj02ToWgs84(double lat,double lon){
        if(!valid(lat,lon)||outsideChina(lat,lon))return new double[]{lat,lon};
        final double axis=6378245.0, eccentricitySquared=0.00669342162296594323;
        double wgsLat=lat,wgsLon=lon;
        for(int iteration=0;iteration<2;iteration++){
            double dLat=transformLat(wgsLon-105,wgsLat-35);
            double dLon=transformLon(wgsLon-105,wgsLat-35);
            double radLat=wgsLat/180*Math.PI;
            double magic=Math.sin(radLat);
            magic=1-eccentricitySquared*magic*magic;
            double sqrtMagic=Math.sqrt(magic);
            dLat=dLat*180/((axis*(1-eccentricitySquared))/(magic*sqrtMagic)*Math.PI);
            dLon=dLon*180/(axis/sqrtMagic*Math.cos(radLat)*Math.PI);
            wgsLat=lat-dLat;
            wgsLon=lon-dLon;
        }
        return new double[]{wgsLat,wgsLon};
    }
    /** Baidu BD-09LL first becomes GCJ-02, then follows the same WGS-84 normalization. */
    static double[] bd09ToWgs84(double lat,double lon){
        if(!valid(lat,lon)||outsideChina(lat,lon))return new double[]{lat,lon};
        double x=lon-0.0065,y=lat-0.006;
        double radius=Math.sqrt(x*x+y*y)-0.00002*Math.sin(y*Math.PI*3000.0/180.0);
        double angle=Math.atan2(y,x)-0.000003*Math.cos(x*Math.PI*3000.0/180.0);
        double gcjLon=radius*Math.cos(angle),gcjLat=radius*Math.sin(angle);
        return gcj02ToWgs84(gcjLat,gcjLon);
    }
    /** Android Geocoder expects WGS-84. Map display intentionally keeps GCJ/BD raw conversion elsewhere. */
    static double[] geocodingWgs84(double lat,double lon,String datum){
        if("GCJ-02".equals(datum))return gcj02ToWgs84(lat,lon);
        if("BD-09".equals(datum))return bd09ToWgs84(lat,lon);
        return new double[]{lat,lon};
    }
    static String point(double lat,double lon){
        if(!valid(lat,lon))throw new IllegalArgumentException("Invalid coordinate");
        return String.format(Locale.US,"%.6f,%.6f",lat,lon);
    }
    // Embedded map points are already GCJ-02. Saved raw GPS points still need conversion by AMap.
    static String amapFromMap(double lat,double lon,Mode mode){
        return amapRoute(point(lat,lon),true,mode);
    }
    // AMap Web geocoding already returns GCJ-02. Let the phone map determine the origin.
    static String amapNavigation(double lat,double lon,Mode mode){
        String[] point=point(lat,lon).split(",");
        String target="?sourceApplication=AWAKEN&lat="+point[0]+"&lon="+point[1]+"&dev=0";
        switch(mode){
            case EBIKE:return "amapuri://rideNavi"+target+"&rideType=elebike";
            case BIKE:return "amapuri://rideNavi"+target+"&rideType=bike";
            case CAR:return "androidamap://navi"+target+"&style=0";
            default:throw new IllegalArgumentException("Unsupported navigation mode");
        }
    }
    private static String amapRoute(String dest,boolean gcj,Mode mode){
        String[] parts=dest.split(",");
        return "amapuri://route/plan/?sourceApplication=RoadDeck&dlat="+parts[0]+"&dlon="+parts[1]
                +"&dev="+(gcj?"0":"1")+"&t="+(mode==Mode.CAR?"0&m=0":"3&rideType="+(mode==Mode.EBIKE?"elebike":"bike"));
    }
    /** Both point and optional origin use raw GPS (WGS84); do not convert twice. */
    static String route(int provider,double lat,double lon,String label,double[] origin,Mode mode){
        String dest=point(lat,lon);
        switch(provider){
            case AMAP:
                return amapRoute(dest,false,mode);
            case BAIDU:
                if(mode.manualPoint(provider,origin!=null))return "baidumap://map/marker?location="+dest+"&title="+encode(label)+"&coord_type=wgs84"+SRC;
                return "baidumap://map/direction?origin="+point(origin[0],origin[1])+"&destination="+dest+"&coord_type=wgs84&mode="+(mode==Mode.CAR?"driving":"riding")+SRC;
            case GOOGLE: return mode.manualPoint(provider,origin!=null)?search(provider,dest,false):googleRoute(dest,mode);
            default: return "geo:"+dest+"?q="+dest+"("+encode(label)+")";
        }
    }
}
