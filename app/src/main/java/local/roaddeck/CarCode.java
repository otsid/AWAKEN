package local.roaddeck;

import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Local-only recognition. Unknown payloads are discarded, never treated as launch intents. */
final class CarCode {
    enum Kind { OPEN, WPA, SAE, UNSUPPORTED, INVALID, DPP, EASYCONNECT, ZEEHO, LINK, OTHER }
    final Kind kind;
    final String ssid,password;
    final String peer,serial;
    final boolean hidden;

    private CarCode(Kind k){this(k,"","",false);}
    private CarCode(Kind k,String s,String p,boolean h){kind=k;ssid=s;password=p;hidden=h;peer=serial=null;}
    private CarCode(String address,String sn){
        kind=Kind.EASYCONNECT;ssid=password="";hidden=false;peer=address;serial=sn;
    }
    boolean canVerifyHotspot(){
        return kind==Kind.EASYCONNECT&&peer!=null&&serial!=null;
    }

    static CarCode savedDirect(String value){
        if(value!=null&&value.startsWith("p2p:")){
            String peer=value.substring(4);
            return CarPairing.usablePeer(peer)?new CarCode(peer,null):null;
        }
        // Legacy encrypted records also held a serial. Only restore the peer selector.
        if(value==null||value.length()<19||value.length()>146||value.charAt(17)!='\n')return null;
        String address=value.substring(0,17),sn=value.substring(18);
        return CarPairing.usablePeer(address)&&safe(sn)&&!sn.trim().isEmpty()?new CarCode(address,null):null;
    }

    // Keep only the peer selector and optional serial for this manual pairing.
    private static CarCode direct(String payload){
        if(!safe(payload)||payload.trim().isEmpty()||payload.contains("#"))return new CarCode(Kind.INVALID);
        String mode=null,mac=null,sn=null;
        try{
            for(String part:payload.substring(payload.indexOf('?')+1).split("[&;]")){
                int at=part.indexOf('=');
                if(at<=0)continue;
                String key=java.net.URLDecoder.decode(part.substring(0,at),"UTF-8").toLowerCase(Locale.ROOT);
                if(key.equals("p2pmac")||key.equals("p2p_mac"))key="mac";
                if(key.equals("mode"))key="action";
                if(key.equals("serial"))key="sn";
                if(!key.equals("mac")&&!key.equals("action")&&!key.equals("sn"))continue;
                String value=java.net.URLDecoder.decode(part.substring(at+1),"UTF-8");
                if(key.equals("action")){
                    if(mode!=null)return new CarCode(Kind.INVALID);
                    mode=value;
                }else if(key.equals("mac")){
                    if(mac!=null||!value.matches("(?i)([0-9a-f]{2}:){5}[0-9a-f]{2}|[0-9a-f]{12}"))
                        return new CarCode(Kind.INVALID);
                    mac=value.replace(":","").toUpperCase(Locale.ROOT).replaceAll("(..)(?!$)","$1:");
                    if((Integer.parseInt(mac.substring(0,2),16)&1)!=0||mac.equals("00:00:00:00:00:00"))
                        return new CarCode(Kind.INVALID);
                }else{
                    if(sn!=null||!safe(value)||value.trim().isEmpty()||value.length()>128)
                        return new CarCode(Kind.INVALID);
                    sn=value;
                }
            }
        }catch(java.io.IOException|IllegalArgumentException invalid){return new CarCode(Kind.INVALID);}
        if(!"9".equals(mode)||mac==null)return new CarCode(Kind.EASYCONNECT);
        return new CarCode(mac,sn);
    }

    static CarCode decode(LuminanceSource image){
        try{
            Map<DecodeHintType,Object> hints=new EnumMap<>(DecodeHintType.class);
            hints.put(DecodeHintType.TRY_HARDER,Boolean.TRUE);
            Result result=new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(image)),hints);
            return parse(result.getText());
        }catch(ReaderException|RuntimeException e){return null;}
    }
    static CarCode parse(String text){
        if(text==null||text.isEmpty()||text.length()>4096)return new CarCode(Kind.INVALID);
        if(!text.startsWith("WIFI:")){
            String prefix=text.toLowerCase(Locale.ROOT);
            if(prefix.startsWith("easyconnect://")){
                String payload=text.substring("easyconnect://".length());
                return direct(payload);
            }
            if(prefix.startsWith("dpp:"))return new CarCode(Kind.DPP);
            if(prefix.startsWith("zeeho:")||prefix.startsWith("zeewho:"))
                return new CarCode(Kind.ZEEHO);
            // AE5 wraps pairing fields in a download URL. Never navigate or use its credentials.
            if(prefix.startsWith("https://zhbackend.zeehoev.com/")){
                try{
                    java.net.URI url=new java.net.URI(text);
                    if("zhbackend.zeehoev.com".equalsIgnoreCase(url.getRawAuthority())
                            &&"/app_download/".equals(url.getRawPath())&&url.getRawFragment()==null
                            &&url.getRawQuery()!=null&&!url.getRawQuery().contains(";")){
                        CarCode pair=direct("?"+url.getRawQuery());
                        if(pair.peer!=null&&pair.serial!=null)return pair;
                    }
                }catch(java.net.URISyntaxException ignored){/* Treat malformed URLs as ordinary links. */}
            }
            if(prefix.startsWith("https://")||prefix.startsWith("http://"))return new CarCode(Kind.LINK);
            return new CarCode(Kind.OTHER);
        }
        Map<String,String> fields=new HashMap<>();
        StringBuilder field=new StringBuilder();
        for(int i=5;i<text.length();i++){
            char c=text.charAt(i);
            if(c=='\\'){
                if(field.length()<2||++i==text.length()||"\\;,:\"".indexOf(text.charAt(i))<0)
                    return new CarCode(Kind.INVALID);
                field.append(text.charAt(i));
            }else if(c==';'){
                if(field.length()==0){
                    if(i!=text.length()-1)return new CarCode(Kind.INVALID);
                    continue;
                }
                if(field.length()<2||field.charAt(1)!=':')return new CarCode(Kind.INVALID);
                String key=field.substring(0,1);
                if("STPH".indexOf(key)<0)return new CarCode(Kind.UNSUPPORTED);
                if(fields.put(key,field.substring(2))!=null)return new CarCode(Kind.INVALID);
                field.setLength(0);
            }else field.append(c);
        }
        if(field.length()!=0)return new CarCode(Kind.INVALID);
        String s=fields.get("S"),p=fields.getOrDefault("P",""),h=fields.getOrDefault("H","false");
        if(!validHotspotName(s)
                ||!("true".equalsIgnoreCase(h)||"false".equalsIgnoreCase(h)))return new CarCode(Kind.INVALID);
        boolean hidden=Boolean.parseBoolean(h);
        String type=fields.getOrDefault("T","nopass").toUpperCase(Locale.ROOT);
        if("NOPASS".equals(type)&&p.isEmpty())return new CarCode(Kind.OPEN,s,"",hidden);
        boolean sae="SAE".equals(type)||"WPA3".equals(type);
        if(!sae&&!"WPA".equals(type)&&!"WPA2".equals(type))return new CarCode(Kind.UNSUPPORTED);
        if(!p.matches("[ -~]{8,63}"))return new CarCode(Kind.UNSUPPORTED);
        return new CarCode(sae?Kind.SAE:Kind.WPA,s,p,hidden);
    }
    static boolean validHotspotName(String name){
        return name!=null&&!name.trim().isEmpty()&&safe(name)&&name.getBytes(StandardCharsets.UTF_8).length<=32;
    }
    static CarCode manualHotspot(String name,String pass){
        if(!validHotspotName(name)||pass==null||!pass.matches("[ -~]{8,63}"))
            return new CarCode(Kind.INVALID);
        return new CarCode(Kind.WPA,name,pass,false);
    }
    static boolean safe(String value){
        for(int i=0;i<value.length();i++){
            char c=value.charAt(i);
            if(Character.isISOControl(c)||Character.getType(c)==Character.FORMAT
                    ||c=='\ufffd'||c=='\u2028'||c=='\u2029')return false;
        }
        return true;
    }
}
