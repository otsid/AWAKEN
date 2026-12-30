package local.roaddeck;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import javax.net.ssl.HttpsURLConnection;

/** One foreground address lookup. Never pass the request URL or raw errors to the UI. */
final class AmapWeb {
    private static final String ENDPOINT="https://restapi.amap.com/v3/geocode/geo";
    static final String SAMPLE="北京市北京站";
    private static final int LIMIT=65536;
    interface Open { HttpsURLConnection connect(URL url) throws IOException; }
    private final Open open;
    private volatile HttpsURLConnection current;
    private volatile boolean cancelled;
    AmapWeb(){this(url->(HttpsURLConnection)url.openConnection());}
    AmapWeb(Open open){this.open=open;}
    void cancel(){
        cancelled=true;
        HttpsURLConnection connection=current;
        if(connection!=null)connection.disconnect();
    }
    static final class Place {
        final String label;
        final double lat,lon;
        Place(String label,double lat,double lon){this.label=label;this.lat=lat;this.lon=lon;}
        String route(Directions.Mode mode){return Directions.amapFromMap(lat,lon,mode);}
        String navigate(Directions.Mode mode){return Directions.amapNavigation(lat,lon,mode);}
    }
    static final class Result {
        final String error;
        final Place[] places;
        final boolean verified;
        Result(String error,Place... places){this(error,error==null&&places.length>0,places);}
        private Result(String error,boolean verified,Place... places){
            this.error=error;this.verified=verified;this.places=places;
        }
    }
    static boolean validAddress(String address){
        return address!=null&&!address.trim().isEmpty()&&address.length()<=120&&!address.contains("|");
    }
    Result verify(String key){return lookup(key,SAMPLE);}
    Result lookup(String key,String address){
        if(!MapAccess.valid(key))return new Result("请重新配置高德 Web 服务 Key");
        if(!validAddress(address))return new Result("请输入一个详细地址或地标，限 120 字");
        if(cancelled)return new Result("已取消");
        try{
            URL url=new URL(ENDPOINT+"?output=JSON&address="+URLEncoder.encode(address.trim(),"UTF-8")+"&key="+key);
            HttpsURLConnection c=open.connect(url);
            current=c;
            if(cancelled)return new Result("已取消");
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setRequestProperty("Cache-Control","no-store");
            int status=c.getResponseCode();
            if(status==429)return new Result("高德请求受限，请稍后再试");
            if(status!=200)return new Result("高德服务不可用，请检查网络和接口权限");
            try(InputStream in=c.getInputStream()){
                ByteArrayOutputStream data=new ByteArrayOutputStream();
                byte[] buf=new byte[4096];
                for(int n;!cancelled&&(n=in.read(buf))!=-1;){
                    if(data.size()+n>LIMIT)return new Result("高德返回数据过大");
                    data.write(buf,0,n);
                }
                if(cancelled)return new Result("已取消");
                return parse(data.toString("UTF-8"),key);
            }
        }catch(Exception ignored){
            return new Result("查询失败，请检查网络后重试");
        }finally{
            HttpsURLConnection c=current;
            current=null;
            if(c!=null)c.disconnect();
        }
    }
    private static Result parse(String body,String key){
        Result invalid=new Result("高德返回数据异常，请稍后再试");
        try{
            JSONObject root=new JSONObject(body);
            String code=root.optString("infocode","");
            if("0".equals(root.optString("status")))return new Result(message(code));
            if(!"1".equals(root.optString("status"))||(!code.isEmpty()&&!"10000".equals(code)))return invalid;
            JSONArray list=root.getJSONArray("geocodes");
            // A successful response with no matches still proves service access.
            if(list.length()==0)return new Result("未找到地址，请补充城市、街道或门牌号","10000".equals(code));
            ArrayList<Place> places=new ArrayList<>();
            for(int i=0;i<list.length()&&places.size()<5;i++){
                JSONObject item=list.optJSONObject(i);
                if(item==null||!(item.opt("formatted_address") instanceof String))continue;
                String label=item.getString("formatted_address").trim();
                if(label.isEmpty()||label.length()>160||label.contains(key)||label.matches("(?s).*\\p{Cntrl}.*"))continue;
                String point=item.optString("location","");
                if(!point.matches("[0-9]{1,3}(\\.[0-9]+)?,[0-9]{1,2}(\\.[0-9]+)?"))continue;
                String[] parts=point.split(",");
                double lon=Double.parseDouble(parts[0]),lat=Double.parseDouble(parts[1]);
                if(!Directions.valid(lat,lon)||lat==0||lon==0)continue;
                places.add(new Place(label,lat,lon));
            }
            return places.isEmpty()?invalid:new Result(null,places.toArray(new Place[0]));
        }catch(Exception ignored){return invalid;}
    }
    private static String message(String code){
        switch(code){
            case "10001":case "10013":return "Key 无效或已删除，请检查高德控制台";
            case "10009":return "平台不匹配，请使用 Web 服务 Key";
            case "10005":return "当前网络不在 Key 的 IP 白名单内";
            case "10007":return "此 Key 要求请求签名，手机端不支持填写签名密钥";
            case "10003":case "10029":case "10044":return "高德调用额度已用完，请检查配额";
            case "10004":case "10010":case "10014":case "10019":case "10020":case "10021":case "10045":return "高德请求受限，请稍后再试";
            case "10002":case "10012":case "10041":case "10042":return "未获高德接口权限，请检查服务授权";
            default:return "高德未能完成查询，请检查地址和服务配置";
        }
    }
}
