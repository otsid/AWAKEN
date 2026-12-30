package local.roaddeck;

import org.json.JSONObject;
import java.util.*;

/** Data from a single account vehicle. Never combine positions from different responses. */
final class VehicleProfile {
    String name="",model="",address="",datum="";
    double lat=Double.NaN,lon=Double.NaN,odometerKm=Double.NaN;
    double monthKm=Double.NaN;
    boolean locationAllowed=true,historyAllowed=true;
    long locatedAt;
    List<RideData> rides=Collections.emptyList();

    boolean located(){return RideData.valid(lat,lon);}
    private static String title(JSONObject obj,String id,String...keys){
        for(String k:keys){
            Object val=obj.opt(k);
            if(!(val instanceof String))continue;
            String s=RideFiles.value(obj,k).replaceAll("[\\p{Cc}\\p{Cf}]","").trim();
            if(s.length()>48||s.isEmpty()||!id.isEmpty()&&s.toUpperCase(Locale.ROOT).contains(id.toUpperCase(Locale.ROOT)))continue;
            return s;
        }
        return "";
    }
    static VehicleProfile read(String brand,String id,VehicleProfile base,JSONObject...rows){
        VehicleProfile data=new VehicleProfile();
        if(base!=null){
            data.name=base.name;data.model=base.model;data.odometerKm=base.odometerKm;
            data.monthKm=base.monthKm;
            data.locationAllowed=base.locationAllowed;data.historyAllowed=base.historyAllowed;
            data.lat=base.lat;data.lon=base.lon;data.locatedAt=base.locatedAt;
            data.address=base.address;data.datum=base.datum;data.rides=base.rides;
        }
        String key=RideFiles.vehicle(brand,id);
        for(JSONObject root:rows){
            if(root==null||!RideFiles.matches(root,brand,key))continue;
            if(root.optInt("allow_see_location",1)==0||!root.optBoolean("allow_see_location",true))data.locationAllowed=false;
            if(root.optInt("allow_see_history_travel",1)==0||!root.optBoolean("allow_see_history_travel",true))data.historyAllowed=false;
            List<JSONObject> parts=new ArrayList<>();
            parts.add(root);
            for(String k:new String[]{"vehicleInfo","vehicle_info","motoInfo","moto_info","scooterInfo","vehicle","carInfo",
                    "vehicleStatus","vehicle_status","status","statistics","rideStats","vehicleModel","vehicleBaseInfo"}){
                JSONObject part=root.optJSONObject(k);
                if(part!=null&&RideFiles.matches(part,brand,key))parts.add(part);
            }
            for(JSONObject obj:parts){
                String name=title(obj,id,"vehicleNickname","vehicleNickName","vehicleName","deviceName","nickName","nickname","nick_name",
                        "scooterName","scooter_name","motoName","moto_name","device_name","carName","ble_name","vehicle_name","name");
                String model=title(obj,id,"modelName","model_name","vehicleModelName","vehicleModel","vehicle_model","vehicle_type_name",
                        "vehicleTypeName","vehicle_name_zh","vehicle_name_en",
                        "scooter_model","sku_name","skuName","productName","product_name","seriesName","model","typeName","carModel");
                if(model.isEmpty()&&"niu".equals(brand))model=title(obj,id,"productType","featureName");
                if(!name.isEmpty()&&(obj==root||data.name.isEmpty()))data.name=name;
                if(!model.isEmpty())data.model=model;
                double km=RideFiles.number(obj,"totalMileageKm","total_mileage_km","odometerKm","odometer_km","totalDistanceKm","total_km");
                if(Double.isNaN(km))km=RideFiles.number(obj,"totalMileageM","total_mileage_m","odometer_m","distance_total_m","totalDistanceM")/1000;
                if(brand.equals("zeeho")){
                    if(Double.isNaN(km))km=RideFiles.kilometres(obj,"totalRideMile","hmiTotalMile","totalMileage","totalMile","odo");
                    double month=RideFiles.kilometres(obj,"rideMileageMonth");
                    if(month>=0&&month<=100000)data.monthKm=month;
                }
                if(Double.isNaN(km)&&brand.equals("niu"))km=RideFiles.number(obj,"totalMileage","total_mileage","totalKm");
                if(Double.isNaN(km)&&brand.equals("ninebot")){
                    // 九号 total_mileage 与 ninebot-connect 模型均按 km 返回；只有显式米制字段才除以 1000。
                    km=RideFiles.number(obj,"total_mileage");
                    if(Double.isNaN(km)){
                        double metres=RideFiles.number(obj,"total_distance_m","total_distance_meter",
                                "total_distance_meters","totalDistanceMeter","totalDistanceMeters");
                        if(!Double.isNaN(metres))km=metres/1000;
                    }
                }
                if(km>=0&&km<=2000000)data.odometerKm=km;
                if(data.locationAllowed)data.position(brand,obj,obj);
                for(String k:new String[]{"loc","location","gps","gpsInfo","gps_info","position","lastLocation","gpsLocation","locationInfo","vehicleLocation","track"}){
                    if(!data.locationAllowed)break;
                    JSONObject loc=RideFiles.object(obj,k);
                    if(loc!=null&&RideFiles.matches(loc,brand,key))data.position(brand,loc,obj);
                }
                if(data.historyAllowed&&!key.isEmpty()){
                    List<RideData> rides=RideFiles.cloud(obj,brand,key);
                    if(!rides.isEmpty())data.rides=RideData.merge(data.rides,rides);
                }
            }
        }
        if(!data.locationAllowed){
            data.lat=data.lon=Double.NaN;data.address="";data.locatedAt=0;
        }
        if(!data.historyAllowed)data.rides=Collections.emptyList();
        return data;
    }
    private static final String[] COORD_KEYS={"coordType","coord_type","coordinateType","coordSys","coordinateSystem","datum"};
    private static String coordinateType(JSONObject obj){
        String value=RideFiles.value(obj,COORD_KEYS);
        switch(value.toUpperCase(Locale.ROOT).replace("-","").replace("_","").replace(" ","")){
            case "GCJ02":case "AMAP":return "GCJ-02";
            case "WGS84":case "GPS":return "WGS-84";
            case "BD09":case "BD09LL":return "BD-09";
            default:return "";
        }
    }
    private static boolean coordinateDeclared(JSONObject obj){
        return obj!=null&&!RideFiles.value(obj,COORD_KEYS).isEmpty();
    }
    private void position(String brand,JSONObject obj,JSONObject parent){
        double y=RideFiles.number(obj,"latitude","lat","gpsLatitude","gpsLat","gps_lat","gps_latitude","vehicleLatitude");
        double x=RideFiles.number(obj,"longitude","lng","lon","gpsLongitude","gpsLng","gpsLon","gps_lng","gps_lon","gps_longitude","vehicleLongitude");
        String place=RideFiles.value(obj,"formattedAddress","formatted_address","gpsAddress","gps_address","locationAddress","addr","address");
        if(!RideData.valid(y,x)){
            if(!located()&&address.isEmpty())address=place;
            return;
        }
        String declared=RideFiles.value(obj,"gnss_time","gpsTime","gps_time","locationTime","location_time",
                "loc_time","positionTime","lastGpsTime","gpsTimestamp","lastupdatetime");
        long time=RideData.time(declared);
        // An invalid reported fix time must not promote old coordinates to a fresh fix.
        if(time==0&&!declared.isEmpty()&&locatedAt>0)return;
        if(time==0&&obj!=parent)time=RideData.time(RideFiles.value(obj,"time","timestamp","update_time"));
        if(time==0&&obj!=parent)time=RideData.time(RideFiles.value(parent,"gnss_time","lastupdatetime",
                "locationTime","gpsTime","gpsTimestamp"));
        boolean missingTime=time==0;
        if(!missingTime&&(time>System.currentTimeMillis()+300000||time<locatedAt))return;
        if(place.isEmpty())place=RideFiles.value(parent,"gpsAddress","locationAddress","formattedAddress","address");
        String type=coordinateType(obj);
        if(type.isEmpty()&&obj!=parent)type=coordinateType(parent);
        boolean explicitType=coordinateDeclared(obj)||obj!=parent&&coordinateDeclared(parent);
        if(type.isEmpty()&&!explicitType&&"ninebot".equals(brand))type="WGS-84";
        // ZEEHO parking endpoints report China basemap coordinates unless a field says otherwise.
        if(type.isEmpty()&&!explicitType&&"zeeho".equals(brand))type="GCJ-02";
        datum=type;
        lat=y;lon=x;locatedAt=missingTime?System.currentTimeMillis():time;address=place;
    }
}
