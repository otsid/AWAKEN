package local.roaddeck;

import android.util.Xml;
import org.json.*;
import org.xmlpull.v1.XmlPullParser;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

final class RideFiles {
    static final int MAX_FILE=4*1024*1024,MAX_RIDES=200;
    static String vehicle(String brand,String id){
        if(id==null||id.trim().isEmpty())return "";
        try{
            byte[] bytes=(brand+"|"+id.trim().toUpperCase(Locale.ROOT)).getBytes(StandardCharsets.UTF_8);
            StringBuilder key=new StringBuilder();
            for(byte b:MessageDigest.getInstance("SHA-256").digest(bytes))key.append(String.format(Locale.ROOT,"%02x",b&255));
            return key.toString();
        }catch(Exception e){throw new IllegalStateException(e);}
    }
    static String value(JSONObject row,String...keys){
        if(row!=null)for(String k:keys){
            Object value=row.opt(k);
            if(!(value instanceof String||value instanceof Number))continue;
            String s=value.toString().trim();
            if(!s.isEmpty()&&s.length()<=160&&!"null".equalsIgnoreCase(s))return s;
        }
        return "";
    }
    static double number(JSONObject row,String...keys){
        try{return Double.parseDouble(value(row,keys));}catch(NumberFormatException bad){return Double.NaN;}
    }
    static boolean matches(JSONObject obj,String brand,String key){
        String id=value(obj,"sn","sn_id","snId","sn_str","vin","vinNo","vehicleSn");
        return id.isEmpty()||vehicle(brand,id).equals(key);
    }
    static JSONObject object(JSONObject row,String key){
        Object v=row.opt(key);
        if(v instanceof JSONObject)return (JSONObject)v;
        if(v instanceof String&&((String)v).trim().startsWith("{")){
            try{return new JSONObject((String)v);}catch(JSONException ignored){}
        }
        return null;
    }
    static double kilometres(JSONObject obj,String...keys){
        for(String k:keys){
            String text=value(obj,k).toLowerCase(Locale.ROOT).replace(",","").trim();
            boolean metres=text.endsWith("m")&&!text.endsWith("km");
            try{
                double n=Double.parseDouble(text.replaceFirst("(km|公里|m)$","").trim());
                if(Double.isFinite(n)&&n>=0)return metres?n/1000:n;
            }catch(NumberFormatException ignored){}
        }
        return Double.NaN;
    }
    private static JSONArray array(JSONObject row,String...keys){
        for(String k:keys){
            Object v=row.opt(k);
            if(v instanceof JSONArray)return (JSONArray)v;
            if(v instanceof String&&((String)v).trim().startsWith("[")){
                try{return new JSONArray((String)v);}catch(JSONException ignored){}
            }
        }
        return null;
    }
    static List<RideData> cloud(JSONObject obj,String brand,String key){
        JSONArray rows=array(obj,"rides","rideRecords","ride_records","rideList","ride_list","tripList","trips","trip_list","travelList","historyTrips","ridingRecords","rideHistory","track");
        if(rows==null)for(String k:new String[]{"rideHistory","track"}){
            JSONObject parsed=object(obj,k);
            if(parsed==null||!matches(parsed,brand,key))continue;
            rows=array(parsed,"list","rides","trips","rideRecords","items");
            if(rows==null)rows=new JSONArray().put(parsed);
            break;
        }
        if(rows==null)return Collections.emptyList();
        List<RideData> result=new ArrayList<>();
        for(int i=0;i<Math.min(MAX_RIDES,rows.length());i++){
            JSONObject row=rows.optJSONObject(i);
            if(row==null||!matches(row,brand,key))continue;
            try{validate(row,brand,key);result.add(ride(row,RideData.CLOUD));}catch(Exception ignored){}
        }
        return result;
    }
    private static boolean brandDistance(JSONObject row){
        String distance=value(row,"distance","mileage").toLowerCase(Locale.ROOT);
        return distance.endsWith("m")||distance.endsWith("公里");
    }
    static RideData cloudRow(JSONObject row){
        try{return ride(row,RideData.CLOUD);}catch(Exception invalid){return null;}
    }
    static List<RideData> cloudRows(JSONArray rows){
        List<RideData> out=new ArrayList<>();
        if(rows==null)return out;
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            RideData ride=row==null?null:cloudRow(row);
            if(ride!=null)out.add(ride);
        }
        return out;
    }
    private static RideData ride(JSONObject row,String source)throws Exception{
        long start=RideData.time(value(row,"startTime","start_time","start_time_format","start","beginTime","begin_time","startedAt"));
        long end=RideData.time(value(row,"endTime","end_time","end_time_format","end","finishTime","endedAt"));
        double seconds=number(row,"durationSec","durationSeconds","duration_s","duration_sec","duration");
        if((Double.isNaN(seconds)||seconds<=0)){
            double minutes=number(row,"durationMin","duration_min","ridingTimeUnitMinute",
                    "ridingTimeDayUnitMinute","rideDurationMinute");
            if(!Double.isNaN(minutes)&&minutes>0&&minutes<525600)seconds=minutes*60;
        }
        if(end==0&&start>0&&seconds>0&&seconds<31536000)end=start+Math.round(seconds*1000);
        if(start==0&&end>0&&seconds>0&&seconds<31536000)start=end-Math.round(seconds*1000);
        double metres=number(row,"distanceM","distance_m","distanceMeters","meters","metres","mileage_m");
        if(Double.isNaN(metres))metres=number(row,"distanceKm","distance_km","mileageKm","mileage_km",
                "mileage","mileages","rideMileage","rideMileageKm","km")*1000;
        if(Double.isNaN(metres)&&RideData.CLOUD.equals(source)&&brandDistance(row))metres=kilometres(row,"distance","mileage")*1000;
        RideData.Path path=new RideData.Path();
        JSONArray points=array(row,"points","track","locations","trackPoints","path","travel_details","travelDetails");
        if(points==null)points=array(row,"trajectoryList","trackList","routePoints");
        if(points!=null)for(int i=0;i<points.length();i++){
            JSONObject point=points.optJSONObject(i);
            JSONArray pair=points.optJSONArray(i);
            if(point!=null){
                if(point.optBoolean("segment"))path.gap();
                double lat=number(point,"lat","latitude","latStr");
                double lon=number(point,"lng","lon","longitude","lngStr");
                if(Double.isNaN(lat)||Double.isNaN(lon)){
                    String encoded=value(point,"trajectory","track","path","points");
                    if(!encoded.isEmpty())appendEncoded(path,encoded);else path.gap();
                }else{
                    path.add(lat,lon);
                    long time=RideData.time(value(point,"time","timestamp","ts","loc_time","recordTime"));
                    if(start==0)start=time;
                    if(i==points.length()-1&&end==0)end=time;
                }
            }else if(pair!=null){
                if(pair.optBoolean(2))path.gap();
                path.add(pair.getDouble(1),pair.getDouble(0));
            }else throw new IOException();
        }
        if(path.finish().size()<2){
            appendEncoded(path,value(row,"trajectory","trackPolyline","polyline","track_points"));
        }
        if(path.finish().size()<2){
            double slat=number(row,"startLat","start_lat","start_latitude");
            double slon=number(row,"startLng","start_lng","start_lon","start_longitude");
            double elat=number(row,"endLat","end_lat","end_latitude");
            double elon=number(row,"endLng","end_lng","end_lon","end_longitude");
            if(!Double.isNaN(slat)&&!Double.isNaN(slon))path.add(slat,slon);
            if(!Double.isNaN(elat)&&!Double.isNaN(elon)){path.gap();path.add(elat,elon);}
        }
        if(start==0)throw new IOException("missing start time");
        if(end==0)end=start;
        return new RideData(source,start,end,Double.isNaN(metres)?path.metres:metres,path.finish());
    }
    private static void appendEncoded(RideData.Path path,String text){
        if(text==null||text.isEmpty())return;
        String[] segments=text.split("[;&\\n\\r]+");
        for(String segment:segments){
            String[] f=segment.split(",");
            if(f.length<2)continue;
            try{
                double lon=Double.parseDouble(f[0].trim());
                double lat=Double.parseDouble(f[1].trim());
                if(!RideData.valid(lat,lon))path.gap();else path.add(lat,lon);
            }catch(NumberFormatException invalid){path.gap();}
        }
    }
    static List<RideData> parse(String raw,String brand,String key)throws Exception{
        String text=raw.trim();
        if(text.startsWith("<"))return gpx(text);
        JSONArray rows;
        if(text.startsWith("["))rows=new JSONArray(text);
        else{
            JSONObject root=new JSONObject(text);
            validate(root,brand,key);
            rows=array(root,"rides","trips","rideRecords","ride_records","data","list");
            if(rows==null)rows=new JSONArray().put(root);
        }
        if(rows.length()==0||rows.length()>MAX_RIDES)throw new IOException();
        List<RideData> result=new ArrayList<>();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            validate(row,brand,key);
            result.add(ride(row,RideData.FILE));
        }
        return result;
    }
    private static void validate(JSONObject row,String brand,String key)throws IOException{
        String label=value(row,"brand");
        if(!matches(row,brand,key)||!label.isEmpty()&&!brand.equalsIgnoreCase(label)
                &&!(brand.equals("niu")?"小牛":brand.equals("ninebot")?"九号":"极核").equals(label))
            throw new IOException("vehicle");
    }
    private static List<RideData> gpx(String text)throws Exception{
        if(text.contains("<!DOCTYPE")||text.contains("<!ENTITY"))throw new IOException();
        XmlPullParser xml=Xml.newPullParser();
        xml.setInput(new StringReader(text));
        List<RideData> result=new ArrayList<>();
        RideData.Path path=null;
        long start=0,end=0;
        boolean point=false;
        for(int event=xml.next();event!=XmlPullParser.END_DOCUMENT;event=xml.next()){
            String tag=xml.getName();
            if(event==XmlPullParser.START_TAG){
                if(xml.getDepth()==1&&!"gpx".equals(tag)||xml.getDepth()>64)throw new IOException();
                if("trk".equals(tag)){
                    if(path!=null||result.size()>=MAX_RIDES)throw new IOException();
                    path=new RideData.Path();start=end=0;
                }else if(path!=null&&"trkseg".equals(tag))path.gap();
                else if(path!=null&&"trkpt".equals(tag)){
                    point=true;
                    path.add(Double.parseDouble(xml.getAttributeValue(null,"lat")),Double.parseDouble(xml.getAttributeValue(null,"lon")));
                }else if(point&&"time".equals(tag)){
                    long time=RideData.time(xml.nextText());
                    if(time==0||time<end)throw new IOException();
                    if(start==0)start=time;
                    end=time;
                }
            }else if(event==XmlPullParser.END_TAG){
                if("trkpt".equals(tag))point=false;
                if(path!=null&&"trk".equals(tag)){
                    result.add(new RideData(RideData.FILE,start,end,path.metres,path.finish()));
                    path=null;
                }
            }
        }
        if(result.isEmpty())throw new IOException();
        return result;
    }
    static String encode(List<RideData> list)throws Exception{
        JSONArray rows=new JSONArray();
        for(RideData r:list){
            JSONArray line=new JSONArray();
            for(RideData.Point p:r.points)line.put(new JSONArray().put(p.lon).put(p.lat).put(p.start));
            rows.put(new JSONObject().put("start",r.start).put("end",r.end).put("meters",r.metres)
                    .put("points",line).put("source",r.source).put("energy1",r.energy==null?null:r.energy.encode()));
        }
        return rows.toString();
    }
    static List<RideData> decode(String data)throws Exception{
        List<RideData> list=new ArrayList<>();
        JSONArray rows=new JSONArray(data);
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            RideData r=ride(row,row.getString("source"));
            RideEnergy.Report report=RideEnergy.Report.decode(row.optString("energy1",""));
            list.add(report==null?r:new RideData(r.source,r.start,r.end,r.metres,r.points,report));
        }
        return list;
    }
}
