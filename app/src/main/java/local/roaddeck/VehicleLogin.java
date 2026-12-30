package local.roaddeck;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.util.Arrays;
import java.util.Map;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Only an explicit sign-in can invoke the locally supplied account provider. */
final class VehicleLogin {
    interface Provider {
        boolean available();
        void sendCode(String phone) throws Exception;
        JSONObject authenticate(String brand,String account,String proof,boolean sms) throws Exception;
    }
    /** Optional first-party sign-in UI. The provider owns the interactive challenge and SMS.
     * Return only after the user completes the challenge, or on cancellation. */
    interface ZeehoPhone {
        void challenge(android.app.Activity host,String phone,java.util.function.Consumer<Boolean> sent);
        JSONObject loginByPhone(String phone,String code)throws Exception;
    }
    static final class Rejected extends Exception {}
    static final class Throttled extends Exception {}
    static final class StorageFailure extends Exception {}
    static boolean valid(String brand,String account,String proof,boolean sms){
        if(account==null||proof==null||proof.isEmpty()||proof.length()>256)return false;
        if(VehicleToken.NIU.equals(brand))return !sms&&account.matches("[^\\s\\p{Cc}]{1,254}");
        if(VehicleToken.ZEEHO.equals(brand))return sms&&phone(account)&&proof.matches("[0-9]{4,8}");
        return VehicleToken.NINEBOT.equals(brand)&&phone(account)&&(!sms||proof.matches("[0-9]{4,8}"));
    }
    static boolean phone(String account){return account!=null&&account.matches("1[0-9]{10}");}

    static void signIn(Provider provider,SecretStore store,String brand,String account,char[] proof,boolean sms)
            throws Exception {
        VehicleToken token=authenticate(provider,brand,account,proof,sms);
        try{store.saveImport(token);}catch(Exception e){throw new StorageFailure();}
    }

    // The public login flow checks the returned vehicle list before replacing any saved account.
    static VehicleToken authenticate(Provider provider,String brand,String account,char[] proof,boolean sms)
            throws Exception {
        try{
            // ZEEHO must use the separate vehicle selection flow before anything can be stored.
            if(!VehicleToken.NIU.equals(brand)&&!VehicleToken.NINEBOT.equals(brand))throw new Rejected();
            String value=new String(proof);
            if(!valid(brand,account,value,sms)||!provider.available())throw new Rejected();
            JSONObject result=provider.authenticate(brand,account,value,sms);
            if(result==null||!brand.equals(result.optString("app")))throw new Rejected();
            // Whitelist only the fields needed by the read-only vehicle client.
            boolean niu=VehicleToken.NIU.equals(brand);
            String access=niu?"token":"access_token";
            if(!(result.opt(access) instanceof String)||"null".equals(result.getString(access))
                    ||!result.getString(access).matches("[!-~]{1,8192}"))throw new Rejected();
            if(!niu){
                for(String key:new String[]{"uid","device_id"}){
                    Object raw=result.opt(key);
                    if(!(raw instanceof String)&&!("uid".equals(key)&&(raw instanceof Integer||raw instanceof Long)))
                        throw new Rejected();
                    String id=result.optString(key,"");
                    if(!VehicleInput.valid(id,128)||"0".equals(id))throw new Rejected();
                }
            }
            return VehicleToken.manual(brand,result.getString(access),result.optString("uid",""),
                    result.optString("device_id",""));
        }finally{Arrays.fill(proof,'\0');}
    }
    static String message(Exception e){
        if(e instanceof Throttled)return "请求过于频繁，请稍后再试";
        if(e instanceof StorageFailure)return "登录成功，但本机加密保存失败";
        if(e instanceof IOException)return "连接登录服务失败，请检查网络";
        return "登录未完成，请核对信息或在品牌应用中完成验证";
    }

    static boolean allowed(String endpoint){
        if(endpoint==null)return false;
        switch(endpoint){
            case "https://account.niu.com/v3/api/oauth2/token":
            case "https://api-passport-bj.ninebot.com/v6/user/login":
            case "https://api-passport-bj.ninebot.com/v6/user/phoneCodeLogin":
            case "https://api-passport-bj.ninebot.com/v4/code/phone":
            case "https://api-jhcx-v6-bj.ninebot.com/user/user/login":
            case "https://tapi.zeehoev.com/v1.0/mine/cfmotoservermine/authCode/code/generate":
            case "https://tapi.zeehoev.com/v1.0/mine/cfmotoservermine/authCode/V2":
            case "https://tapi.zeehoev.com/v1.0/mine/cfmotoservermine/user/loginByPhone":return true;
            default:return false;
        }
    }
    // Called only by the local provider. Never follow a redirect with account data.
    static String post(String endpoint,byte[] body,Map<String,String> headers) throws Exception {
        HttpsURLConnection c=null;
        try{
            if(!allowed(endpoint))throw new Rejected();
            c=(HttpsURLConnection)new URL(endpoint).openConnection();
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            c.setConnectTimeout(8000);c.setReadTimeout(12000);
            c.setRequestMethod("POST");c.setDoOutput(true);
            c.setFixedLengthStreamingMode(body.length);
            for(Map.Entry<String,String> h:headers.entrySet())c.setRequestProperty(h.getKey(),h.getValue());
            c.setRequestProperty("Cache-Control","no-store");
            try(OutputStream stream=c.getOutputStream()){stream.write(body);}
            int code=c.getResponseCode();
            if(code==429)throw new Throttled();
            if(code!=200)throw new Rejected();
            try(InputStream in=c.getInputStream()){return VehicleToken.read(in,256*1024);}
        }finally{
            Arrays.fill(body,(byte)0);
            if(c!=null)c.disconnect();
        }
    }
}
