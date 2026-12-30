package local.roaddeck;

import android.util.JsonReader;
import android.util.JsonToken;
import org.json.JSONObject;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;

/** Accept only the fields used by the vehicle clients, never a user-supplied URL. */
final class VehicleToken {
    static final String NIU="niu", NINEBOT="ninebot", ZEEHO="zeeho";
    static final String PRIMARY="https://app-api.niu.com", ALTERNATE="https://app-api-fk.niu.com";
    static final int LIMIT=64*1024;
    final String brand;
    private final JSONObject values;
    // Optional import assertion. Never persisted with the vehicle.
    private final String owner;

    private VehicleToken(String brand,JSONObject values){
        this(brand,values,"");
    }
    private VehicleToken(String brand,JSONObject values,String owner){
        this.brand=brand;
        this.values=values;
        this.owner=owner;
    }
    String expectedOwner(){return owner;}

    static String read(InputStream stream,int max) throws IOException {
        if(stream==null)throw new IOException();
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buffer=new byte[4096];
        int n;
        while((n=stream.read(buffer))!=-1){
            if(out.size()+n>max)throw new IOException();
            out.write(buffer,0,n);
        }
        String text=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(out.toByteArray())).toString();
        return text.startsWith("\uFEFF")?text.substring(1):text;
    }

    static VehicleToken parse(String text) throws Exception {
        HashMap<String,String> fields=new HashMap<>();
        HashSet<String> seen=new HashSet<>();
        try(JsonReader reader=new JsonReader(new StringReader(text))){
            reader.beginObject();
            while(reader.hasNext()){
                String key=reader.nextName();
                if(!seen.add(key))throw new IOException();
                switch(key){
                    case "app": case "token": case "access_token": case "refresh_token":
                    case "device_id": case "uuid": case "uid": case "api_host": case "vin": case "sensor_type":
                        if(reader.peek()==JsonToken.NULL){reader.nextNull();break;}
                        if(reader.peek()!=JsonToken.STRING&&!("uid".equals(key)&&reader.peek()==JsonToken.NUMBER))
                            throw new IOException();
                        fields.put(key,reader.nextString());
                        break;
                    default: reader.skipValue();
                }
            }
            reader.endObject();
            if(reader.peek()!=JsonToken.END_DOCUMENT)throw new IOException();
        }
        String brand=fields.get("app");
        if(ZEEHO.equals(brand)){
            if(seen.contains("token")||seen.contains("api_host"))throw new IOException();
            VehicleToken candidate=zeeho(fields.get("vin"),fields.get("access_token"),fields.get("sensor_type"));
            String owner=fields.get("uid");
            if(owner==null)return candidate;
            if(!VehicleInput.valid(owner,128)||"0".equals(owner))throw new IOException();
            return new VehicleToken(ZEEHO,candidate.values,owner);
        }
        boolean niu=NIU.equals(brand);
        if(!niu&&!NINEBOT.equals(brand))throw new IOException();
        String key=niu?"token":"access_token";
        String access=fields.get(key);
        if(fields.containsKey(niu?"access_token":"token")||access==null||!access.matches("[!-~]{1,8192}"))
            throw new IOException();
        JSONObject values=new JSONObject().put("app",brand).put(key,access);
        if(niu){
            String host=fields.get("api_host");
            if(host!=null&&!host.isEmpty()&&!PRIMARY.equals(host)&&!ALTERNATE.equals(host))throw new IOException();
            if(ALTERNATE.equals(host))values.put("api_host",ALTERNATE);
        }else{
            for(String field:new String[]{"refresh_token","uuid","uid","device_id"}){
                String value=fields.get(field);
                if(value!=null&&!value.isEmpty())values.put(field,value);
            }
        }
        return new VehicleToken(brand,values);
    }

    static VehicleToken manual(String brand,String raw,String uid,String device) throws Exception {
        String access=VehicleInput.access(raw);
        if(access.isEmpty())throw new IOException();
        JSONObject data=new JSONObject().put("app",brand);
        if(NIU.equals(brand))data.put("token",access);
        else if(NINEBOT.equals(brand)&&VehicleInput.valid(uid,128)&&VehicleInput.valid(device,256)){
            data.put("access_token",access).put("uid",uid).put("device_id",device);
        }else throw new IOException();
        return new VehicleToken(brand,data);
    }

    static VehicleToken zeeho(String rawVin,String rawToken,String type) throws Exception {
        String vin=VehicleInput.vin(rawVin);
        String token=VehicleInput.access(rawToken);
        if(vin.isEmpty()||token.isEmpty())throw new IOException();
        if(type==null)type="AUTO";
        if(!"AUTO".equals(type)&&!"INTERNAL".equals(type)&&!"EXTERNAL".equals(type))throw new IOException();
        return new VehicleToken(ZEEHO,new JSONObject().put("app",ZEEHO).put("vin",vin)
                .put("access_token",token).put("sensor_type",type));
    }
    String zeehoField(String key){
        if(!ZEEHO.equals(brand))throw new IllegalStateException();
        return values.optString(key,"");
    }
    VehicleToken withSensor(String type)throws Exception{
        VehicleToken updated=zeeho(zeehoField("vin"),zeehoField("access_token"),type);
        return new VehicleToken(ZEEHO,updated.values,owner);
    }
    String encoded(){return values.toString();}
    String ninebotField(String name){
        if(!NINEBOT.equals(brand)||!("access_token".equals(name)||"uid".equals(name)||"device_id".equals(name)))
            throw new IllegalStateException();
        return values.optString(name,"");
    }
    String niuAccess(){
        if(!NIU.equals(brand))throw new IllegalStateException();
        return values.optString("token");
    }
    String niuHost(){return ALTERNATE.equals(values.optString("api_host"))?ALTERNATE:PRIMARY;}
}
