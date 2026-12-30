package local.roaddeck;

import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

/** A reader is scoped to one authorization and one refresh. No URLs come from vehicle files. */
final class ZeehoCloud {
    // A user's own application credentials are local to one verified binding.
    static final class Keys {
        final String id,secret;
        private Keys(String id,String secret){this.id=id;this.secret=secret;}
        static Keys supplied(String id,String secret){
            if(!VehicleInput.valid(id,128)||!id.matches("[A-Za-z0-9._-]+")
                    ||!VehicleInput.valid(secret,1024)||id.equals(secret))return null;
            return new Keys(id,secret);
        }
        boolean accepts(String token){
            return !token.isEmpty()&&!token.equals(id)&&!token.equals(secret);
        }
    }
    enum Item { HOME, BATTERY, MONTH, DAY, FEATURES, TIRES }
    interface Reader {
        Reply read(Item item, String vin, String option);
    }
    static final class Reply {
        final JSONObject json;
        final boolean auth;
        final String error;
        private Reply(JSONObject json, boolean auth, String error) {
            this.json=json; this.auth=auth; this.error=error;
        }
        static Reply expired(){return new Reply(null,true,"授权已失效");}
        static Reply failed(){return new Reply(null,false,"云服务暂不可用");}
        static Reply limited(){return new Reply(null,false,"请求过于频繁，请稍后再试");}
        static Reply checked(JSONObject json,String vin) {
            if (json==null || !ZeehoBatteryClient.validVin(vin)) return failed();
            if (!matches(json,vin,0)) return new Reply(null,false,"车架号不匹配，已丢弃");
            return new Reply(json,false,"");
        }
        // Reject conflicting vehicle identifiers, including nested battery, trip and wheel rows.
        private static boolean matches(Object value,String vin,int depth) {
            if (depth>32) return false;
            if (value instanceof JSONObject) {
                JSONObject obj=(JSONObject)value;
                for (java.util.Iterator<?> it=obj.keys();it.hasNext();) {
                    String key=(String)it.next();
                    Object field=obj.opt(key);
                    if (("vinNo".equals(key)||"vin".equals(key))&&!vin.equals(field)) return false;
                    if (!matches(field,vin,depth+1)) return false;
                }
            } else if (value instanceof JSONArray) {
                JSONArray rows=(JSONArray)value;
                for (int i=0;i<rows.length();i++) if (!matches(rows.opt(i),vin,depth+1)) return false;
            }
            return true;
        }
    }

    static boolean isAuthText(String text) {
        if (text == null) return false;
        String t = text.toLowerCase(Locale.US);
        return t.contains("未登录")
                || t.contains("请登录")
                || t.contains("登录已过期")
                || t.contains("登录已失效")
                || t.contains("登录状态失效")
                || t.contains("token过期")
                || t.contains("token失效")
                || t.contains("token无效")
                || t.contains("令牌过期")
                || t.contains("令牌失效")
                || t.contains("令牌无效")
                || t.contains("unauthorized")
                || t.contains("invalid token") || t.contains("invalid_token")
                || t.contains("token expired")
                || t.contains("login expired");
    }

    // The existing direct brand transport stays independent of any public service adapter.
    static Reader direct(String token,String secret) {
        return direct(token,new Keys(APP_ID,secret));
    }
    static Reader direct(String token,Keys keys) {
        return direct(token,keys,()->true);
    }
    static Reader direct(String token,Keys keys,java.util.function.BooleanSupplier current) {
        String access=VehicleInput.access(token);
        return (item,vin,option)->{
            if (!current.getAsBoolean()) return Reply.failed();
            if (keys==null||keys.secret.isEmpty()||!ZeehoBatteryClient.validVin(vin)) return Reply.failed();
            if (access.isEmpty()) return Reply.expired();
            if (!keys.accepts(access)) return Reply.failed();
            String path,query="";
            switch(item) {
                case HOME: path="vehicleHomePageV2/"+vin; break;
                case BATTERY: path="batteryInfo/"+vin; break;
                case FEATURES: path="vehicleSet/items"; query="homepageInvoke=1&vinNo="+vin; break;
                case TIRES:
                    if (!"INTERNAL".equals(option)&&!"EXTERNAL".equals(option)) return Reply.failed();
                    path="app/vehicle/tire/monitoring"; query="sensorType="+option+"&vinNo="+vin; break;
                case MONTH:
                    if (option==null||!option.matches("[0-9]{4}[.][0-9]{2}")) return Reply.failed();
                    path="myRideInfo"; query="month="+option+"&vinNo="+vin; break;
                case DAY:
                    if (option==null||!option.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) return Reply.failed();
                    path="ridetrack_v2";
                    query="endDate=&page=1&pageSize=50&startDate=&startDateTime="+option
                            +"&startTime="+option.substring(0,7)+"&vinNo="+vin; break;
                default: return Reply.failed();
            }
            return get(access,keys,vin,path,query);
        };
    }
    private static final String BASE = "https://tapi.zeehoev.com";
    private static final String APP_ID = "";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] NONCE_CHARS =
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".toCharArray();

    // A list can contain multiple VINs. Only the account verifier may select one.
    static Reply vehicles(String raw,String secret) {
        return vehicles(raw,new Keys(APP_ID,secret));
    }
    static Reply vehicles(String raw,Keys keys) {
        String token=VehicleInput.access(raw);
        if(token.isEmpty())return Reply.expired();
        if(keys==null||keys.secret.isEmpty()||!keys.accepts(token))return Reply.failed();
        return get(token,keys,null,"vehicle/list","");
    }

    private static Reply get(String token,Keys keys,String vin,String path,String query) {
        HttpsURLConnection conn=null;
        try {
            String url=BASE+"/v1.0/app/cfmotoserverapp/"+path+(query.isEmpty()?"":"?"+query);
            long ts = System.currentTimeMillis();
            StringBuilder nonce = new StringBuilder(Long.toString(ts));
            for (int i = 0; i < 16; i++) nonce.append(NONCE_CHARS[RANDOM.nextInt(NONCE_CHARS.length)]);
            String param = "appId=" + keys.id + "&nonce=" + nonce + "&timestamp=" + ts;
            String sign = md5(sha1(query + param + keys.secret));

            conn = (HttpsURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setRequestProperty("Cache-Control", "no-store");
            conn.setRequestProperty("Content-Type", "application/json;charset=UTF-8");
            conn.setRequestProperty("Accept-Language", "zh-CN");
            conn.setRequestProperty("interfaceversion", "2");
            conn.setRequestProperty("cfmoto-x-param", param);
            conn.setRequestProperty("cfmoto-x-sign", sign);
            conn.setRequestProperty("cfmoto-x-sign-type", "0");
            conn.setRequestProperty("Authorization", "Bearer " + token);

            int code=conn.getResponseCode();
            if (code==401) return Reply.expired();
            if (code==403&&vin==null) return new Reply(null,false,"极核拒绝访问，请核对接口授权和应用 ID");
            if (code==429) return Reply.limited();
            if (code!=200) return Reply.failed();
            try (InputStream in=conn.getInputStream()) {
                JSONObject json=new JSONObject(VehicleToken.read(in,vin==null?512*1024:RideFiles.MAX_FILE));
                return vin==null?new Reply(json,false,""):Reply.checked(json,vin);
            }
        } catch(Exception ignored) {
            return Reply.failed();
        } finally {
            if(conn!=null) conn.disconnect();
        }
    }

    private static String sha1(String s) throws Exception {
        return hex(MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8)));
    }

    private static String md5(String s) throws Exception {
        return hex(MessageDigest.getInstance("MD5").digest(s.getBytes(StandardCharsets.UTF_8)));
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes)
            sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        return sb.toString();
    }
}
