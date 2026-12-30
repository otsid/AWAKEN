package local.roaddeck;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.URL;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

/** Read-only vehicle snapshots. No cookies, persisted response body or server-provided error text. */
final class NiuClient {
    static final class Bike {
        final String name,sn;
        final VehicleProfile profile;
        final Integer percent,second;
        final Double km;
        final String charging;
        Bike(String name,String sn,Integer percent,Double km,String charging){
            this(name,sn,percent,km,charging,new VehicleProfile());
        }
        Bike(String name,String sn,Integer percent,Double km,String charging,VehicleProfile profile){
            this.profile=profile;
            this.name=name;this.sn=sn;this.percent=percent;this.km=km;this.charging=charging;second=null;
        }
        Bike(JSONObject item,int number){this(item,number,null,null,null);}
        private Bike(JSONObject item,int number,Bike base,JSONObject index,JSONObject battery){
            if(base==null){
                String label=text(item,"sku_name","name","scooter_name","moto_name","model_name","model");
                sn=text(item,"sn_id","sn","snId");
                name=(label.isEmpty()?"小牛 "+number:label)+(sn.length()>4?" · 尾号 "+sn.substring(sn.length()-4):"");
            }else{
                name=base.name;sn=base.sn;
            }
            profile=VehicleProfile.read("niu",sn,base==null?null:base.profile,item,battery,index);
            ArrayList<JSONObject> sources=new ArrayList<>();
            for(JSONObject root:new JSONObject[]{index,battery,item}){
                if(root==null)continue;
                sources.add(root);
                for(String key:new String[]{"battery","battery_info","batteryInfo","status","moto_info","motoInfo","vehicle_status"}){
                    JSONObject nested=root.optJSONObject(key);
                    if(nested!=null)sources.add(nested);
                }
            }
            // NIU pack batteryCharging is a percentage, including 0 and 1, not a boolean.
            Integer a=packLevel(battery,"compartmentA"),b=packLevel(battery,"compartmentB");
            if(a==null)a=packLevel(index,"compartmentA");
            if(b==null)b=packLevel(index,"compartmentB");
            Integer soc=level(sources);
            percent=a!=null?a:b!=null?b:soc!=null?soc:base==null?null:base.percent;
            second=a!=null?b:null;
            Double range=number(sources,2000,"estimatedMileage","estimated_mileage","estimatedRange","estimated_range",
                    "remainMileage","remain_mileage","remainingMileage","remaining_mileage","leftMileage",
                    "left_mileage","rangeKm","range_km","remaining_range","remainingRange","range");
            km=range!=null||base==null?range:base.km;
            String state=charge(sources);
            charging="—".equals(state)&&base!=null?base.charging:state;
        }
        private static Integer level(List<JSONObject> rows){
            Double soc=number(rows,100,"batteryCharging","battery_charging","battery_level","batteryLevel",
                    "batteryCharge","battery_charge","battery_percent","batteryPercent","battery_percentage",
                    "batteryPercentage","soc","bmsSoc","SOC","battery","electricity","percentage");
            return soc==null?null:(int)Math.round(soc);
        }
        private static Integer packLevel(JSONObject data,String key){
            JSONObject packs=data==null?null:data.optJSONObject("batteries");
            JSONObject pack=packs==null?null:packs.optJSONObject(key);
            return pack==null?null:level(Collections.singletonList(pack));
        }
        String batteryText(){
            return percent==null?"—":second==null?percent+"%":"A "+percent+"% / B "+second+"%";
        }
        boolean complete(){return percent!=null&&km!=null&&!"—".equals(charging);}
        boolean empty(){return percent==null&&km==null&&"—".equals(charging);}
        String range(){
            if(km==null)return "—";
            return String.format(Locale.ROOT,km%1==0?"%.0f km":"%.1f km",km);
        }
    }

    static final class Result {
        final List<Bike> bikes;
        final String message;
        Result(List<Bike> bikes,String message){this.bikes=bikes;this.message=message;}
        static Result fail(String message){return new Result(Collections.emptyList(),message);}
    }
    static boolean rejectReading(String reason){return INVALID.equals(reason)||MISMATCH.equals(reason);}
    private static final String INVALID="小牛凭证无效或已过期，请重新导入";
    private static final String FORMAT="小牛未返回可识别的车辆列表";
    private static final String NETWORK="连接小牛服务失败，请检查网络后重试";

    static String text(JSONObject row,String... keys){
        for(String k:keys){
            Object value=row.opt(k);
            if(!(value instanceof String||value instanceof Number))continue;
            String s=value.toString().replaceAll("[\\p{Cc}\\p{Cf}]","").trim();
            if(!s.isEmpty()&&s.length()<=48)return s;
        }
        return "";
    }
    static Double number(List<JSONObject> sources,double max,String... keys){
        for(String key:keys)for(JSONObject row:sources){
            String value=text(row,key).toLowerCase(Locale.ROOT);
            if(max==100&&value.endsWith("%"))value=value.substring(0,value.length()-1).trim();
            if(max>100)value=value.replaceFirst("\\s*(km|公里)$","");
            if(!value.matches("[0-9]+(?:\\.[0-9]+)?"))continue;
            double n=Double.parseDouble(value);
            if(n<=max)return n;
        }
        return null;
    }
    static String charge(List<JSONObject> sources){
        for(String key:new String[]{"isCharging","is_charging",
                "charging","chargeStatus","charge_status","chargingStatus","charging_status","chargeState","charge_state"}){
            for(JSONObject row:sources){
                Object v=row.opt(key);
                if(v==null||v==JSONObject.NULL)continue;
                switch(String.valueOf(v).trim().toLowerCase(Locale.ROOT)){
                    case "true":case "1":case "charging":case "充电中":return "充电中";
                    case "false":case "0":case "not_charging":case "未充电":return "未充电";
                    case "full":case "charged":case "fully_charged":case "已充满":return "已充满";
                }
            }
        }
        for(JSONObject row:sources){
            Object flag=row.opt("batteryCharging");
            if(flag instanceof Boolean)return (Boolean)flag?"充电中":"未充电";
        }
        return "—";
    }

    static Result parse(String body){
        try{
            JSONObject json=new JSONObject(body);
            String reason=error(json);
            if(!reason.isEmpty())return Result.fail(reason);
            Object data=json.opt("data");
            JSONArray rows=data instanceof JSONArray?(JSONArray)data:
                    data instanceof JSONObject?((JSONObject)data).optJSONArray("items"):null;
            if(rows==null)return Result.fail(FORMAT);
            if(rows.length()==0)return Result.fail("该账号下没有车辆");
            List<Bike> bikes=new ArrayList<>();
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.optJSONObject(i);
                if(row!=null&&row.length()>0)bikes.add(new Bike(row,i+1));
            }
            if(bikes.isEmpty())return Result.fail(FORMAT);
            return new Result(bikes,"");
        }catch(Exception ignored){return Result.fail(FORMAT);}
    }

    private static final String LIST="/motoinfo/list";
    private static final String INDEX="/v5/scooter/motor_data/index_info";
    private static final String BATTERY="/v3/motor_data/battery_info";
    private static final String LIMIT="请求过于频繁，请稍后再同步";
    private static final String MISMATCH="返回的车辆不匹配，已丢弃车况";
    static final class Failure extends Exception {
        Failure(String reason){super(reason);}
    }
    private static String error(JSONObject json){
        String status=json.optString("status",json.optString("code",""));
        if("401".equals(status)||"403".equals(status)||"1010".equals(status))return INVALID;
        if("429".equals(status))return LIMIT;
        if(status.isEmpty()||"0".equals(status)||"200".equals(status)||"success".equalsIgnoreCase(status))return "";
        return status.matches("[0-9-]{1,8}")?"小牛服务返回错误 "+status:"小牛未接受请求";
    }
    static Result fetch(VehicleToken token){
        if(!VehicleToken.NIU.equals(token.brand))return Result.fail(INVALID);
        try{return parse(request(token,LIST,null));}
        catch(Failure e){return Result.fail(e.getMessage());}
    }

    static final class Snapshot {
        final Bike bike;
        final String warning;
        Snapshot(Bike bike,String warning){this.bike=bike;this.warning=warning;}
    }
    interface Read { String get(String path,String sn) throws Failure; }

    static Snapshot details(VehicleToken token,Bike bike){
        if(!VehicleToken.NIU.equals(token.brand))return new Snapshot(bike,INVALID);
        return details(bike,(path,sn)->request(token,path,sn),true);
    }
    // Only enrich a vehicle selected from this account's current list.
    static Snapshot details(Bike bike,Read read){return details(bike,read,false);}
    static Snapshot details(Bike bike,Read read,boolean vehicleInfo){
        if(bike.sn.isEmpty())return new Snapshot(bike,"车辆缺少序列号，无法读取车况");
        JSONObject index=null,battery=null;
        String error="";
        // The vehicle summary may carry a position even when battery data is complete.
        for(String path:new String[]{BATTERY,INDEX}){
            try{
                JSONObject json=new JSONObject(read.get(path,bike.sn));
                String reason=error(json);
                if(!reason.isEmpty())throw new Failure(reason);
                JSONObject row=json.optJSONObject("data");
                if(row==null)throw new Failure(BATTERY.equals(path)?"未收到电池详情":"未收到车况详情");
                String sn=text(row,"sn","sn_id","snId");
                if(!sn.isEmpty()&&!sn.equalsIgnoreCase(bike.sn))throw new Failure(MISMATCH);
                if(BATTERY.equals(path)){
                    battery=row;
                    Bike snapshot=new Bike(null,0,bike,null,battery);
                    if(snapshot.complete()&&!vehicleInfo)return new Snapshot(snapshot,"");
                }else index=row;
            }catch(Failure e){
                error=e.getMessage();
                if(INVALID.equals(error)||LIMIT.equals(error)||MISMATCH.equals(error))break;
            }catch(org.json.JSONException e){error="车况格式无法识别";}
        }
        Bike result=new Bike(null,0,bike,index,battery);
        if(result.complete()&&!INVALID.equals(error)&&!MISMATCH.equals(error)&&!LIMIT.equals(error))error="";
        else if(error.isEmpty())error=result.empty()?"暂无车况":"部分车况未上报";
        return new Snapshot(result,error);
    }

    private static String request(VehicleToken token,String path,String sn) throws Failure {
        HttpsURLConnection conn=null;
        try{
            String query=sn==null?"":"?sn="+java.net.URLEncoder.encode(sn,"UTF-8");
            conn=(HttpsURLConnection)new URL(token.niuHost()+path+query).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(10000);
            conn.setRequestMethod(sn==null?"POST":"GET");
            conn.setRequestProperty("token",token.niuAccess());
            conn.setRequestProperty("Accept-Language","zh-CN");
            conn.setRequestProperty("Accept","application/json");
            conn.setRequestProperty("Cache-Control","no-store");
            if(sn==null){
                conn.setDoOutput(true);
                conn.setFixedLengthStreamingMode(0);
                conn.getOutputStream().close();
            }
            int code=conn.getResponseCode();
            if(code==401||code==403)throw new Failure(INVALID);
            if(code==429)throw new Failure(LIMIT);
            if(code!=200)throw new Failure("小牛服务暂不可用 · HTTP "+code);
            try(InputStream in=conn.getInputStream()){
                return VehicleToken.read(in,1024*1024);
            }
        }catch(IOException|RuntimeException ignored){throw new Failure(NETWORK);}
        finally{if(conn!=null)conn.disconnect();}
    }
}
