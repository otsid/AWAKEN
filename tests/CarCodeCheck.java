package local.roaddeck;

import java.util.Collections;
import static local.roaddeck.CarCode.Kind.*;

public final class CarCodeCheck {
    private static void savedDirect(){
        String peer="CA:12:34:56:78:90";
        CarCode saved=CarCode.savedDirect(peer+"\nfixture");
        assert saved!=null&&saved.kind==DIRECT&&saved.peer.equals(peer)&&saved.password.isEmpty()&&saved.ssid.isEmpty();
        saved=CarCode.savedDirect("p2p:"+peer);
        assert saved!=null&&saved.peer.equals(peer)&&saved.password.isEmpty()&&saved.ssid.isEmpty();
        assert CarCode.savedDirect("p2p:02:00:00:00:00:00")==null;
        assert CarCode.savedDirect("p2p:"+peer+"\nfixture")==null;
        for(String invalid:new String[]{null,"","02:00:00:00:00:00\nfixture",peer+"\n ",peer+"\nabc\nextra",peer+"?fixture"})
            assert CarCode.savedDirect(invalid)==null;
    }
    public static void main(String[] args)throws Exception{
        savedDirect();
        CarCode manual=CarCode.manualHotspot(" 仪表;01 ","lab:test 1");
        assert manual.kind==WPA&&manual.ssid.equals(" 仪表;01 ")&&manual.password.equals("lab:test 1");
        assert CarCode.manualHotspot("   ","lab:test 1").kind==INVALID;
        assert CarCode.manualHotspot("仪表\n1","lab:test 1").kind==INVALID;
        assert CarCode.manualHotspot("六个汉字一组六个汉字一组","lab:test 1").kind==INVALID;
        assert CarCode.manualHotspot("lab","1234567").kind==INVALID;
        assert CarCode.manualHotspot("lab",String.join("",Collections.nCopies(64,"a"))).kind==INVALID;
        assert CarCode.manualHotspot("lab","12345678").kind==WPA;
        System.out.println("Car credentials: saved peers and hotspot validation passed");
    }
}
