package local.roaddeck;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.URL;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import local.roaddeck.NiuClient.Bike;
import local.roaddeck.NiuClient.Result;
import local.roaddeck.NiuClient.Snapshot;

/** Manual read-only sync. Only the imported account's returned bikes can be selected. */
final class NinebotClient {
    private static final String VERSION="610063322";
    static boolean rejectReading(String reason){return AUTH.equals(reason)||MISSING.equals(reason)||MISMATCH.equals(reason);}
    private static final String AUTH="九号凭证失效，请重新导入";
    private static final String MISSING="九号凭证缺少账号或设备信息，请导入完整文件";
    private static final String INVALID="九号返回格式无法识别";
    private static final String MISMATCH="九号返回的车辆不匹配，已丢弃";
    private static final String BASE="https://ebike.ninebot.com";
    private static final String TRAVEL_BASE="https://cn-cbu-gateway.ninebot.com";
    enum Query {
        LIST(BASE+"/vehicle/binding/my-vehicle","vehicle_type"),
        STATUS(BASE+"/vehicle/vehicle/desktop-component","sn_str"),
        BATTERY("https://steeldust.ninebot.com/v6/vehicle/battery-info","wnumber");
        final String url,param;
        Query(String url,String param){this.url=url;this.param=param;}
    }
    static final class Failure extends Exception {
        Failure(String message){super(message);}
    }
    interface Reader {JSONObject get(Query query,String value) throws Exception;}
    private final Reader reader;
    private final VehicleToken token;
    NinebotClient(Reader reader){this(reader,null);}
    private NinebotClient(Reader reader,VehicleToken token){this.reader=reader;this.token=token;}
    static NinebotClient connect(VehicleToken token){
        return new NinebotClient((q,v)->post(token,q,v),token);
    }

    private static JSONObject post(VehicleToken token,Query query,String value) throws Exception {
        Credential c=credential(token);
        long now=System.currentTimeMillis();
        JSONObject params=common(c,now).put(query.param,value);
        return send(query.url,params,c,now,1024*1024);
    }

    private static JSONObject postTravel(VehicleToken token,String sn,String month,String travelId) throws Exception {
        Credential c=credential(token);
        long now=System.currentTimeMillis();
        JSONObject params=common(c,now).put("wnumber",sn).put("rnVersion","743")
                .put("vehicle_type","112").put("current_version",VERSION);
        String path;
        if(travelId==null||travelId.isEmpty()){
            path="/app-api/travel/v6/travel-list2";
            params.put("month",month).put("page","1");
        }else{
            path="/app-api/travel/v6/travel-info";
            params.put("travel_id",travelId);
        }
        return send(TRAVEL_BASE+path,params,c,now,4*1024*1024);
    }

    private static final class Credential {
        final String access,uid,device;
        Credential(String access,String uid,String device){this.access=access;this.uid=uid;this.device=device;}
    }
    private static Credential credential(VehicleToken token) throws Failure {
        if(!VehicleToken.NINEBOT.equals(token.brand))throw new Failure(MISSING);
        String access=token.ninebotField("access_token"),uid=token.ninebotField("uid"),device=token.ninebotField("device_id");
        if(!uid.matches("[!-~]{1,128}")||!device.matches("[!-~]{1,256}"))throw new Failure(MISSING);
        return new Credential(access,uid,device);
    }
    private static JSONObject common(Credential c,long now) throws Exception {
        return new JSONObject().put("sys_language","zh-hans-cn").put("client_ver",VERSION)
                .put("device_id",c.device).put("regionx","bj").put("language","zh").put("ostype","and")
                .put("lang","zh").put("platform_ver",android.os.Build.VERSION.RELEASE+" "+android.os.Build.MANUFACTURER)
                .put("platform","android").put("login_country","CN")
                .put("access_token",c.access).put("uid",c.uid)
                .put("serviceTime",now).put("nonce",NinebotWire.nonce());
    }
    private static JSONObject send(String url,JSONObject params,Credential c,long now,int maxBytes) throws Exception {
        NinebotWire wire=new NinebotWire();
        byte[] body=wire.encode(params,now);
        HttpsURLConnection conn=(HttpsURLConnection)new URL(url).openConnection();
        try{
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(15000);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type","text/html;charset=UTF-8");
            conn.setRequestProperty("Accept","application/json");
            conn.setRequestProperty("Cache-Control","no-store");
            conn.setRequestProperty("Business-Type","2");
            conn.setRequestProperty("Client-Ver",VERSION);
            conn.setRequestProperty("Debug","0");
            conn.setRequestProperty("Device-Id",c.device);
            conn.setRequestProperty("Language","zh");
            conn.setRequestProperty("Login-Country","CN");
            conn.setRequestProperty("Need_decrypt","1");
            conn.setRequestProperty("Ninebot-Version","2");
            conn.setRequestProperty("Platform","Android");
            conn.setRequestProperty("Platform-Ver",android.os.Build.VERSION.RELEASE);
            conn.setRequestProperty("Regionx","bj");
            conn.setRequestProperty("Request-Id",NinebotWire.requestId());
            conn.setRequestProperty("Service-Time",Long.toString(now));
            conn.setRequestProperty("Sys-Language","zh-hans-cn");
            conn.setRequestProperty("Access_token",c.access);
            conn.setRequestProperty("Access-Token",c.access);
            conn.setRequestProperty("Uid",c.uid);
            conn.setRequestProperty("Rn-Module","Track");
            conn.setRequestProperty("Rn-Ver","743");
            conn.setRequestProperty("Rn-Version","0");
            conn.setDoOutput(true);conn.setFixedLengthStreamingMode(body.length);
            try(OutputStream out=conn.getOutputStream()){out.write(body);}
            int code=conn.getResponseCode();
            if(code==401||code==403)throw new Failure(AUTH);
            if(code==429)throw new Failure("九号请求过于频繁，请稍后重试");
            if(code!=200)throw new Failure("九号服务异常 · HTTP "+code);
            try(InputStream in=conn.getInputStream()){
                return wire.decode(VehicleToken.read(in,maxBytes));
            }
        }finally{conn.disconnect();}
    }

    private Object data(Query q,String value) throws Exception {
        return payload(reader.get(q,value));
    }
    private static Object payload(JSONObject json) throws Failure {
        String code=json.optString("code","");
        if(!"0".equals(code)&&!"1".equals(code)&&!"200".equals(code)){
            if("401".equals(code)||"403".equals(code))throw new Failure(AUTH);
            if("429".equals(code))throw new Failure("九号请求过于频繁，请稍后重试");
            throw new Failure(code.matches("-?[0-9]{1,9}")?"九号查询失败 · "+code:INVALID);
        }
        return json.opt("data");
    }
    private static String reason(Exception e){
        if(e instanceof Failure)return e.getMessage();
        if(e instanceof IOException)return "九号网络请求失败，请稍后重试";
        return INVALID;
    }
    private static String id(JSONObject row){return NiuClient.text(row,"wnumber","sn","sn9bot","serial_num");}
    private static JSONArray rows(Object data){
        if(data instanceof JSONArray)return (JSONArray)data;
        if(data instanceof JSONObject)for(String key:new String[]{"list","items","vehicles","travel_list","travelList","travels","records"}){
            JSONArray list=((JSONObject)data).optJSONArray(key);
            if(list!=null)return list;
        }
        return null;
    }

    Result fetch(){
        try{
            JSONArray list=rows(data(Query.LIST,"64"));
            if(list==null)return Result.fail(INVALID);
            if(list.length()==0)return Result.fail("九号账号下没有车辆");
            List<Bike> bikes=new ArrayList<>();
            Set<String> seen=new HashSet<>();
            for(int i=0;i<list.length();i++){
                JSONObject row=list.optJSONObject(i);
                if(row==null)continue;
                String sn=id(row);
                if(!sn.matches("[a-zA-Z0-9_-]{1,48}")||!seen.add(sn.toUpperCase(Locale.ROOT)))continue;
                String name=NiuClient.text(row,"ble_name","device_name","name","vehicle_name","model_name");
                if(name.isEmpty()||name.toUpperCase(Locale.ROOT).contains(sn.toUpperCase(Locale.ROOT)))
                    name="九号 "+(bikes.size()+1);
                if(sn.length()>4)name+=" · 尾号 "+sn.substring(sn.length()-4);
                bikes.add(merge(new Bike(name,sn,null,null,"—"),row));
            }
            return bikes.isEmpty()?Result.fail(INVALID):new Result(bikes,"");
        }catch(Exception e){return Result.fail(reason(e));}
    }

    // Only use a single unlabelled response for a single requested bike.
    private static JSONObject selected(Object payload,String sn) throws Failure {
        JSONArray list=rows(payload);
        if(list==null){
            if(!(payload instanceof JSONObject))return null;
            list=new JSONArray().put(payload);
        }
        for(int i=0;i<list.length();i++){
            JSONObject row=list.optJSONObject(i);
            if(row==null)continue;
            String key=id(row);
            if(sn.equalsIgnoreCase(key)||(key.isEmpty()&&list.length()==1))return row;
        }
        if(list.length()>0)throw new Failure(MISMATCH);
        return null;
    }
    private static Bike merge(Bike bike,JSONObject row) throws Failure {
        List<JSONObject> sources=new ArrayList<>();
        sources.add(row);
        for(String key:new String[]{"loc","status","vehicle_status","battery_info"}){
            JSONObject part=row.optJSONObject(key);
            if(part==null)continue;
            String nested=id(part);
            if(!nested.isEmpty()&&!bike.sn.equalsIgnoreCase(nested))throw new Failure(MISMATCH);
            sources.add(part);
        }
        Double soc=NiuClient.number(sources,100,"dump_energy","electricity","soc","battery_percent");
        Double km=NiuClient.number(sources,2000,"estimate_mileage","ai_estimate_mileage","range_km");
        if(km==null){
            Double metres=NiuClient.number(sources,2000000,"range","range_m");
            if(metres!=null)km=metres/1000;
        }
        String charging=NiuClient.charge(sources);
        Integer percent=soc==null?bike.percent:Integer.valueOf((int)Math.round(soc));
        return new Bike(bike.name,bike.sn,percent,km==null?bike.km:km,
                "—".equals(charging)?bike.charging:charging,
                VehicleProfile.read("ninebot",bike.sn,bike.profile,row));
    }
    Snapshot details(Bike bike){return details(bike,true);}
    Snapshot details(Bike bike,boolean history){
        Bike result=bike;
        String warning="";
        for(Query query:new Query[]{Query.STATUS,Query.BATTERY}){
            if(query==Query.BATTERY&&result.complete())break;
            try{
                JSONObject row=selected(data(query,bike.sn),bike.sn);
                if(row!=null)result=merge(result,row);
            }catch(Exception e){
                warning=reason(e);
                break;
            }
        }
        if(history)result=attachRides(result);
        if(warning.isEmpty())warning=result.complete()?"":result.empty()?"暂无车况":"部分车况未上报";
        return new Snapshot(result,warning);
    }

    private Bike attachRides(Bike bike){
        if(token==null||bike==null||bike.profile==null)return bike;
        try{
            String month=java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMM",Locale.ROOT));
            Object listPayload=payload(postTravel(token,bike.sn,month,null));
            JSONArray rows=rows(listPayload);
            if(rows==null)return bike;
            List<RideData> rides=new ArrayList<>();
            int limit=Math.min(rows.length(),10);
            for(int i=0;i<limit;i++){
                JSONObject row=rows.optJSONObject(i);
                if(row==null)continue;
                String travelId=NiuClient.text(row,"travel_id","travelId","id");
                if(!travelId.isEmpty()){
                    try{
                        Object detailPayload=payload(postTravel(token,bike.sn,null,travelId));
                        if(detailPayload instanceof JSONObject){
                            JSONObject detail=(JSONObject)detailPayload;
                            JSONObject merged=new JSONObject(row.toString());
                            JSONArray nested=detail.optJSONArray("travel_details");
                            for(Iterator<String> it=detail.keys();it.hasNext();){
                                String key=it.next();
                                if(!merged.has(key))merged.put(key,detail.get(key));
                            }
                            if(nested!=null&&nested.length()>0&&!merged.has("points")&&!merged.has("track"))
                                merged.put("points",nested);
                            row=merged;
                        }
                    }catch(Exception detailFailed){
                        // 单条轨迹详情失败时，仍保留列表里程/时间记录。
                    }
                }
                RideData ride=RideFiles.cloudRow(row);
                if(ride!=null)rides.add(ride);
            }
            if(!rides.isEmpty())bike.profile.rides=rides;
            if(listPayload instanceof JSONObject){
                Double monthKm=NiuClient.number(Collections.singletonList((JSONObject)listPayload),100000,
                        "total_mileages","totalMileages","total_mileage","monthMileage","month_mileage");
                if(monthKm!=null&&monthKm>=0)bike.profile.monthKm=monthKm;
            }
        }catch(Exception ignored){
            // 骑行历史是增强信息，不能影响电量、定位和车况同步结果。
        }
        return bike;
    }
}
