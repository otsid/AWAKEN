package local.roaddeck;

import java.util.Locale;

public class DirectionsCheck {
    static int count;
    static void check(boolean result){if(!result) throw new AssertionError("case "+(count+1));count++;}
    public static void main(String[] args){
        Locale.setDefault(Locale.GERMANY);
        Directions.Mode car=Directions.Mode.CAR,bike=Directions.Mode.BIKE,electric=Directions.Mode.EBIKE;
        check(Directions.Mode.saved(null)==electric);
        check(Directions.Mode.saved("obsolete")==electric);
        for(Directions.Mode mode:Directions.Mode.values())check(Directions.Mode.saved(mode.name())==mode);
        String input=" 上海 &海+山#1? ";
        for(int i=0;i<4;i++){
            String url=Directions.search(i,input,false);
            check(url.contains("%E4%B8%8A%E6%B5%B7%20%26%E6%B5%B7%2B%E5%B1%B1%231%3F"));
            check(!url.contains(" ")&&!url.contains("#"));
        }
        check(Directions.address(1,"公司",car).startsWith("androidamap://keywordNavi?"));
        check(Directions.address(1,input,car).endsWith("&keyword=%E4%B8%8A%E6%B5%B7%20%26%E6%B5%B7%2B%E5%B1%B1%231%3F&style=0"));
        check(Directions.search(1,"服务区",true).startsWith("androidamap://arroundpoi?"));
        check(Directions.search(1,"地铁站",false).startsWith("androidamap://poi?"));
        check(!Directions.search(1,"停车场",true).contains("&lat="));
        check(!Directions.search(1,"充电站",true).contains("&lon="));
        check(Directions.address(3,"公司",car).contains("travelmode=driving"));
        check(Directions.search(2,"加油站",true).contains("/nearby?query="));
        check(Directions.search(2,"北站",false).contains("/search?query="));
        check(Directions.search(0,"车站",false).startsWith("geo:0,0?q="));
        check(Directions.route(1,30.3,120.4,"家",null,car).contains("dlat=30.300000&dlon=120.400000&dev=1&t=0"));
        check(Directions.route(2,30,120,"家",new double[]{31,121},car).contains("origin=31.000000,121.000000&destination=30.000000,120.000000&coord_type=wgs84&mode=driving"));
        check(Directions.route(2,30,120,"家",null,car).startsWith("baidumap://map/marker?"));
        check(Directions.route(3,30,120,"家",null,car).contains("destination=30.000000%2C120.000000"));
        check(Directions.route(0,-32,-70,"家",null,car).startsWith("geo:-32.000000,-70.000000?"));
        check(Directions.permissionDenied("引擎错误","服务错误:10012"));
        check(Directions.permissionDenied("INSUFFICIENT_PRIVILEGES",null));
        check(Directions.permissionDenied(null,"权限不足"));
        check(!Directions.permissionDenied("算路失败 (16)",null));
        check(!Directions.permissionDenied(null,null));
        check(!Directions.permissionDenied("1100123","31.10012"));
        String handoff=Directions.amapFromMap(30.123456,120.654321,electric);
        check(handoff.endsWith("dlat=30.123456&dlon=120.654321&dev=0&t=3&rideType=elebike"));
        check(!handoff.contains("slat=")&&!handoff.contains("slon=")&&!handoff.contains("key="));
        check(Directions.amapFromMap(30,120,bike).endsWith("&dev=0&t=3&rideType=bike"));
        check(Directions.amapFromMap(30,120,car).endsWith("&dev=0&t=0&m=0"));
        String target="?sourceApplication=AWAKEN&lat=30.123456&lon=120.654321&dev=0";
        check(Directions.amapNavigation(30.123456,120.654321,electric).equals("amapuri://rideNavi"+target+"&rideType=elebike"));
        check(Directions.amapNavigation(30.123456,120.654321,bike).equals("amapuri://rideNavi"+target+"&rideType=bike"));
        check(Directions.amapNavigation(30.123456,120.654321,car).equals("androidamap://navi"+target+"&style=0"));
        try{Directions.amapNavigation(Double.NaN,120,bike);throw new AssertionError("invalid coordinates");}
        catch(IllegalArgumentException expected){}
        double[] start={31,121};
        check(Directions.route(1,30,120,"家",null,electric).endsWith("&dev=1&t=3&rideType=elebike"));
        check(Directions.route(1,30,120,"家",null,bike).endsWith("&dev=1&t=3&rideType=bike"));
        check(Directions.route(2,30,120,"家",start,bike).contains("&mode=riding&"));
        check(Directions.route(2,30,120,"家",null,bike).contains("/marker?"));
        check(Directions.route(2,30,120,"家",start,electric).contains("/marker?"));
        check(Directions.route(3,30,120,"家",null,bike).contains("travelmode=bicycling"));
        check(Directions.route(3,30,120,"家",null,electric).contains("/search/?api=1&query=30.000000%2C120.000000"));
        check(Directions.address(3,input,bike).contains("travelmode=bicycling"));
        check(Directions.address(3,input,electric).equals(Directions.search(3,input,false)));
        for(Directions.Mode mode:new Directions.Mode[]{electric,bike}){
            check(Directions.address(1,input,mode).equals(Directions.search(1,input,false)));
            for(int i=0;i<4;i++){
                String route=Directions.route(i,30,120,"家",start,mode);
                check(!route.contains("driving")&&!route.contains("&t=0"));
                check(mode.manualPoint(i,true)==(route.startsWith("geo:")||route.contains("/marker?")||route.contains("/search/")));
                check(mode.manualAddress(i)==Directions.address(i,input,mode).equals(Directions.search(i,input,false)));
            }
        }
        check(!Directions.valid(Double.NaN,0));check(!Directions.valid(90,181));
        double[] overseas=Directions.gcj02ToWgs84(-32,-70);
        check(Math.abs(overseas[0]+32)<1e-9&&Math.abs(overseas[1]+70)<1e-9);
        double[] shanghai=Directions.gcj02ToWgs84(31.2304,121.4737);
        check(Directions.valid(shanghai[0],shanghai[1]));
        check(Math.abs(shanghai[0]-31.2304)>0.0001&&Math.abs(shanghai[0]-31.2304)<0.02);
        check(Math.abs(shanghai[1]-121.4737)>0.0001&&Math.abs(shanghai[1]-121.4737)<0.02);
        double[] bd=Directions.bd09ToWgs84(39.915,116.404);
        check(Directions.valid(bd[0],bd[1]));
        check(Math.abs(bd[0]-39.915)>0.001&&Math.abs(bd[0]-39.915)<0.02);
        check(Math.abs(bd[1]-116.404)>0.001&&Math.abs(bd[1]-116.404)<0.02);
        double[] rawForUnknown=Directions.geocodingWgs84(31.23,121.47,"");
        check(rawForUnknown[0]==31.23&&rawForUnknown[1]==121.47);
        try{Directions.route(1,91,100,"",null,car);throw new AssertionError();}catch(IllegalArgumentException expected){count++;}
        try{Directions.search(1," ",true);throw new AssertionError();}catch(IllegalArgumentException expected){count++;}
        System.out.println(count+" offline request checks passed");
    }
}
