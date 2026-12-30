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
    private static void zhikeChannels(){
        UUID service=EspModel.uuid("ffe0"),rx=EspModel.uuid("ffe1"),tx=EspModel.uuid("ffe2");
        EspModel zhike=EspModel.find(1,11);
        for(boolean first:new boolean[]{true,false}){
            Object poll=new Object(),init=new Object();
            EspModel.Channels<Object> c=new EspModel.Channels<>(zhike);
            if(first)c.offer(service,poll,rx,true,init,tx,false);
            c.offer(service,poll,rx,true,poll,rx,true);
            if(!first)c.offer(service,poll,rx,true,init,tx,false);
            assert c.unique()&&c.dualWrite()&&c.rx==poll&&c.tx==poll&&c.init==init;
            c.offer(service,poll,rx,true,new Object(),first?rx:tx,true);
            assert !c.unique();
            EspModel.Channels<Object> split=new EspModel.Channels<>(zhike);
            split.offer(service,poll,rx,true,poll,rx,true);
            assert split.unique()&&!split.dualWrite();
            split.offer(service,new Object(),rx,true,init,tx,true);
            assert !split.unique();
        }
    }
    private static void aptChannels(int id){
        UUID service=EspModel.uuid("ffe0"),rx=EspModel.uuid("ffe1"),tx=EspModel.uuid("ffe2");
        EspModel a8=EspModel.find(1,id);
        for(boolean first:new boolean[]{false,true}){
            EspModel.Channels<String> pair=new EspModel.Channels<>(a8);
            assert !pair.found()&&!pair.unique();
            if(first)pair.offer(service,"rx",rx,true,"tx",tx,true);
            pair.offer(service,"rx",rx,true,"shared",rx,true);
            if(!first)pair.offer(service,"rx",rx,true,"tx",tx,true);
            pair.offer(EspModel.uuid("fff0"),"other",rx,true,"other",tx,true);
            assert pair.unique()&&pair.aptPair()&&"rx".equals(pair.rx)&&"tx".equals(pair.tx);
            pair.offer(service,"duplicate",rx,true,"duplicate",tx,true);
            assert !pair.unique()&&!pair.aptPair();
        }
        for(int i=0;i<5;i++){
            EspModel.Channels<Integer> p=new EspModel.Channels<>(i==0?EspModel.find(1,7):a8);
            p.offer(service,1,rx,true,1,rx,true);
            assert p.unique()&&!p.aptPair();
            p.offer(i==1?EspModel.uuid("fff0"):service,2,i==2?tx:rx,i!=3,3,tx,i!=4);
            assert !p.unique()&&!p.aptPair();
        }
    }
    public static void main(String[] args)throws Exception{
        aptChannels(8);aptChannels(17);zhikeChannels();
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
        EspData motor=new EspData(6000);
        EspData.Snapshot fromHub=new EspData.Snapshot(STATUS.replace("\"controller_temp_c\":-1","\"controller_rpm\":400"));
        assert motor.merge(fromHub.motor,100)&&motor.get(EspData.RPM,100)==400;
        assert motor.merge(s.motor,2500)&&motor.stamp(EspData.RPM)==100;
        assert new WheelSpeed(1,1500,1,1).display(23,motor.get(EspData.RPM,3100),3100-motor.stamp(EspData.RPM),3000)==-1;
        motor.clear();
        assert motor.stamp(EspData.RPM)==0&&motor.get(EspData.RPM,3200)==EspData.NONE;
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
