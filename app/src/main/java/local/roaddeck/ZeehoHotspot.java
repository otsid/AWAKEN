package local.roaddeck;

import java.util.Locale;

/** A name suggests a candidate. Only a rider-selected, pinned AP may be remembered. */
final class ZeehoHotspot {
    final String ssid,bssid;
    final boolean sae;
    private ZeehoHotspot(String name,String address,boolean wpa3){
        ssid=name;bssid=address.toLowerCase(Locale.ROOT);sae=wpa3;
    }
    private static boolean valid(String name,String address){
        return CarCode.validHotspotName(name)&&name.matches("(?i)ZEEHO[-_].+")&&
            CarPairing.usablePeer(address);
    }
    static ZeehoHotspot candidate(String name,String address,String caps,long ageMs,boolean supportsSae){
        if(!valid(name,address)||caps==null||ageMs<0||ageMs>30000)return null;
        String security=caps.toUpperCase(Locale.ROOT);
        if(security.contains("EAP")||security.contains("WEP")||security.contains("WAPI"))return null;
        boolean sae=security.contains("SAE")&&supportsSae;
        if(!sae&&!(security.contains("PSK")&&(security.contains("WPA2")||security.contains("RSN"))))return null;
        return new ZeehoHotspot(name,address,sae);
    }
    String label(){
        return ssid+" · "+bssid.substring(12).toUpperCase(Locale.ROOT)+" · "+(sae?"WPA3":"WPA2");
    }
    String record(CarCode credentials){
        if(credentials.kind!=CarCode.Kind.WPA||!ssid.equals(credentials.ssid))throw new IllegalArgumentException();
        return ssid+"\n"+bssid+"\n"+(sae?"SAE":"PSK")+"\n"+credentials.password;
    }
    static final class Saved {
        final ZeehoHotspot hotspot;
        final CarCode credentials;
        final String serial;
        private Saved(ZeehoHotspot ap,CarCode code,String sn){hotspot=ap;credentials=code;serial=sn;}
        boolean matches(ZeehoHotspot ap){
            return ap!=null&&hotspot.ssid.equals(ap.ssid)&&hotspot.bssid.equals(ap.bssid)&&hotspot.sae==ap.sae;
        }
        String withVerifiedSerial(String verified){
            if(!validSerial(verified))throw new IllegalArgumentException();
            return hotspot.record(credentials)+"\nsn:"+verified;
        }
    }
    private static boolean validSerial(String sn){
        return sn!=null&&!sn.trim().isEmpty()&&sn.length()<=128&&CarCode.safe(sn);
    }
    static Saved restore(String record){
        if(record==null)return null;
        String[] fields=record.split("\n",-1);
        // Old four-field records keep their Wi-Fi settings until the first verified scan.
        if((fields.length!=4&&fields.length!=5)||!valid(fields[0],fields[1])||
                !("SAE".equals(fields[2])||"PSK".equals(fields[2])))return null;
        String serial=null;
        if(fields.length==5){
            if(!fields[4].startsWith("sn:")||!validSerial(fields[4].substring(3)))return null;
            serial=fields[4].substring(3);
        }
        CarCode code=CarCode.manualHotspot(fields[0],fields[3]);
        if(code.kind!=CarCode.Kind.WPA)return null;
        return new Saved(new ZeehoHotspot(fields[0],fields[1],"SAE".equals(fields[2])),code,serial);
    }
}
