package local.roaddeck;

import java.nio.charset.StandardCharsets;

/** Validated credentials for a selected hotspot or a remembered Wi-Fi Direct peer. */
final class CarCode {
    enum Kind { WPA, DIRECT, INVALID }
    final Kind kind;
    final String ssid,password,peer;

    private CarCode(Kind kind,String ssid,String password,String peer){
        this.kind=kind;this.ssid=ssid;this.password=password;this.peer=peer;
    }

    static CarCode savedDirect(String value){
        if(value!=null&&value.startsWith("p2p:")){
            String peer=value.substring(4);
            return CarPairing.usablePeer(peer)?new CarCode(Kind.DIRECT,"","",peer):null;
        }
        // Legacy encrypted records also held a serial. Only restore the peer selector.
        if(value==null||value.length()<19||value.length()>146||value.charAt(17)!='\n')return null;
        String address=value.substring(0,17),sn=value.substring(18);
        return CarPairing.usablePeer(address)&&safe(sn)&&!sn.trim().isEmpty()?new CarCode(Kind.DIRECT,"","",address):null;
    }

    static boolean validHotspotName(String name){
        return name!=null&&!name.trim().isEmpty()&&safe(name)&&name.getBytes(StandardCharsets.UTF_8).length<=32;
    }
    static CarCode manualHotspot(String name,String pass){
        if(!validHotspotName(name)||pass==null||!pass.matches("[ -~]{8,63}"))
            return new CarCode(Kind.INVALID,"","",null);
        return new CarCode(Kind.WPA,name,pass,null);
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
