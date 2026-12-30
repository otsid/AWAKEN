package local.roaddeck;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class EspDataCheck {
    private static final String STATUS="{\"version\":\"fixture\",\"bms\":\"online\",\"controller_online\":true,"+
        "\"gps_fix\":true,\"gps_satellite_info_valid\":true,\"gps_satellites_used\":8,\"gps_satellites_visible\":14,"+
        "\"controller_speed_deci_units\":100,\"speed\":\"12.5\",\"speed_unit\":\"mph\",\"controller_temp_c\":-1,"+
        "\"soc_percent\":0,\"pack_voltage_mv\":72340,\"current_deci_amps\":-123,\"bms_temperatures_c\":[null,-3,31]}";
    private static EspData.Snapshot response(String s)throws Exception{
        return EspData.read(new ByteArrayInputStream(s.getBytes(StandardCharsets.US_ASCII)));
    }
    private static void reject(String s){
        try{response(s);throw new AssertionError();}catch(Exception expected){}
    }
    public static void main(String[] args)throws Exception{
        assert EspModel.BOARDS.length==11&&EspModel.MOTORS.length==19;
        for(int i=0;i<2;i++){
            Set<Integer> ids=new HashSet<>();
            for(EspModel m:EspModel.list(i)){
                assert ids.add(m.id)&&m.note.length()>8&&EspModel.find(i,m.id)==m;
                if(m.id>0)assert i==0?m.id>=101&&m.id<=110:m.id<=18;
            }
            assert EspModel.find(i,-1)==EspModel.HOTSPOT;
            assert EspModel.find(i,500).id==0;
        }
        String head="HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ";
        String http=head+STATUS.length()+"\r\n\r\n"+STATUS;
        EspData.Snapshot s=response(http);
        assert s.gps.contains("8/14")&&s.gps.contains("12.5 mph");
        assert s.motor[EspData.SPEED]==161&&s.motor[EspData.MV]==EspData.NONE&&s.motor[EspData.TEMP]==-1;
        assert s.board[EspData.SOC]==0&&s.board[EspData.TEMP]==31&&s.board[EspData.CURRENT]==-1230;
        EspData b=new EspData(4000);
        assert b.merge(s.board,100)&&"72.34 V".equals(b.text(EspData.MV,101));
        int[] partial=new int[12];Arrays.fill(partial,EspData.NONE);partial[EspData.SOC]=77;
        assert b.merge(partial,500);
        assert b.get(EspData.MV,4099)==72340&&b.get(EspData.MV,4100)==EspData.NONE;
        assert b.get(EspData.SOC,4100)==77&&b.get(EspData.SOC,4500)==EspData.NONE;
        assert !b.merge(new EspData.Snapshot(STATUS.replace("\"online\"","\"offline\"")).board,9999);
        assert !b.merge(new EspData.Snapshot(STATUS.replace("true","false")).motor,9999);
        partial[EspData.SOC]=101;assert !b.merge(partial,9999);
        assert new EspData.Snapshot(STATUS.replace("mph","unknown")).motor[EspData.SPEED]==EspData.NONE;
        assert new EspData.Snapshot(STATUS.replace("mph","km/h")).motor[EspData.SPEED]==100;
        reject(http.replace("200 OK","302 Found"));reject(http.substring(0,http.length()-2));
        reject(http.replace("application/json","text/html"));reject(head+"2\r\n\r\n{}");
        reject(head+"17000\r\n\r\n");reject(http.replace("OK\r\n","OK\r\nContent-Length: 1\r\n"));
        reject(http.replace("OK\r\n","OK\r\nTransfer-Encoding: chunked\r\n"));
        AntStatus ext=AntStatus.external(1,80,60000,-1234);
        assert ext.magnitudeOnly&&Double.isNaN(ext.watts)&&ext.displayWatts==740;
        System.out.println("ESP32 status, profiles, units, fail-closed parsing and expiry passed.");
    }
}
