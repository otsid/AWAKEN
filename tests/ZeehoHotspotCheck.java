package local.roaddeck;

public final class ZeehoHotspotCheck {
    public static void main(String[] args){
        String name="ZEEHO-test",mac="C2:12:34:56:78:AB",other="C2:12:34:56:78:AC";
        String wpa="[WPA2-PSK-CCMP][ESS]",mixed="[RSN-PSK+SAE-CCMP][ESS]";
        ZeehoHotspot ap=ZeehoHotspot.candidate(name,mac,wpa,30000,true);
        assert ap!=null&&!ap.sae&&ap.ssid.equals(name)&&ap.label().contains("78:AB");
        assert !ap.label().contains("C2:12")&&!ap.label().contains("test-pass");
        assert ZeehoHotspot.candidate("zeeho_01",mac,mixed,1,true).sae;
        assert !ZeehoHotspot.candidate(name,mac,mixed,1,false).sae;
        assert ZeehoHotspot.candidate(name,mac,"[RSN-SAE-CCMP]",1,false)==null;
        for(String n:new String[]{null,"Home","ZEEHO-","Office-ZEEHO-1","DIRECT-ZEEHO-test","ZEEHO-a\nb","ZEEHO-\u202e12"})
            assert ZeehoHotspot.candidate(n,mac,wpa,0,true)==null;
        for(String caps:new String[]{null,"[ESS]","[WEP]","[WPA2-EAP-CCMP]","[WAPI-PSK]"})
            assert ZeehoHotspot.candidate(name,mac,caps,0,true)==null;
        for(String bad:new String[]{null,"","02:00:00:00:00:00","FF:FF:FF:FF:FF:FF"})
            assert ZeehoHotspot.candidate(name,bad,wpa,0,true)==null;
        assert ZeehoHotspot.candidate(name,mac,wpa,30001,true)==null;
        assert ZeehoHotspot.candidate(name,mac,wpa,-1,true)==null;
        for(String caps:new String[]{wpa,mixed}){
            ZeehoHotspot chosen=ZeehoHotspot.candidate(name,mac,caps,0,true);
            String plain=chosen.record(CarCode.manualHotspot(name,"test-pass : "));
            ZeehoHotspot.Saved saved=ZeehoHotspot.restore(plain);
            assert saved.serial==null&&saved.matches(chosen);
            ZeehoHotspot.Saved paired=ZeehoHotspot.restore(plain+"\nsn:fixture:serial");
            assert paired.matches(chosen)&&"fixture:serial".equals(paired.serial);
            assert paired.credentials.password.equals(saved.credentials.password);
            assert !paired.matches(null);
            assert !paired.matches(ZeehoHotspot.candidate(name,other,caps,0,true));
            assert !paired.matches(ZeehoHotspot.candidate("ZEEHO-another",mac,caps,0,true));
            assert !paired.matches(ZeehoHotspot.candidate(name,mac,caps.equals(wpa)?mixed:wpa,0,true));
            assert ZeehoHotspot.restore(plain+"\nsn:")==null;
            assert ZeehoHotspot.restore(plain+"\nsn:a\nsn:b")==null;
            assert ZeehoHotspot.restore(plain+"\nsn:\u202e123")==null;
            assert ZeehoHotspot.restore(plain+"\nsn:bad\nvalue")==null;
            assert ZeehoHotspot.restore(plain+"\nsn:    ")==null;
            assert saved.hotspot.bssid.equalsIgnoreCase(mac)&&saved.hotspot.sae==chosen.sae;
            assert !saved.hotspot.bssid.equals(ZeehoHotspot.candidate(name,other,caps,0,true).bssid);
            assert saved.credentials.ssid.equals(name)&&saved.credentials.password.equals("test-pass : ");
            assert ZeehoHotspot.restore(plain+"\nextra")==null;
            assert ZeehoHotspot.restore(plain.replace(name,"home"))==null;
            assert ZeehoHotspot.restore(plain.replace("test-pass : ","short"))==null;
        }
        assert ZeehoHotspot.restore(null)==null&&ZeehoHotspot.restore("")==null;
        try{ap.record(CarCode.manualHotspot("other","test-pass"));throw new AssertionError();}
        catch(IllegalArgumentException expected){}
        System.out.println("ZEEHO hotspot: SSID, pinned AP, freshness, security and saved settings passed");
    }
}
