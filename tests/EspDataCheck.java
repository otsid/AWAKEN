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
    private static void bindings(){
        String[][] names={
            {"ANT-BMS","JK-B2A24S","JBD-SP04","DALY_BMS","彦阳","蓝宝","明唐","EM02","TianPower","HBB234SOC080","DL-BMS"},
            {"APTNeoPolo","FarDriver-1","BST-002","远驱 FOC","LBMC-2","Datai","速牛","VITMC","APT_A8","APT LEGACY",
             "Dunen","GEKOO","晶汇","AUSI","DS15","Xinda","Hobbywing SPD","APT_AUTO","APT AUSI"}
        };
        String addr="10:11:22:33:44:55",other="20:11:22:33:44:55";
        Set<String> keys=new HashSet<>();
        for(int page=0;page<2;page++){
            EspModel first=EspModel.list(page)[0];
            for(String unknown:new String[]{null,"","BLE","BMS","FFE0","FF00","faraway","MyJK","HBB123SOC101","APTitude",
                    "AirPods Pro","小米手环","JK-Headset","JH 运动手表","APT Watch","蓝宝音箱","远驱-耳机",
                    "APT-F400 Audio","ANT-7 TWS","JBD Buds","JK-Speaker","蓝石键盘","APT_1-BAND"}){
                assert EspModel.suggest(page,unknown)==null:unknown;
                assert !EspModel.ScanMode.AUTO.visible(null,first,false);
                assert !EspModel.ScanMode.MODEL.visible(null,first,false);
                assert EspModel.ScanMode.MANUAL.visible(null,first,false);
                assert !EspModel.ScanMode.MANUAL.visible(null,first,true);
            }
            for(int i=0;i<names[page].length;i++){
                EspModel model=EspModel.list(page)[i];
                String name=names[page][i];
                assert EspModel.suggest(page," "+name.toLowerCase(Locale.ROOT)+" ")==model:name;
                assert EspModel.suggest(1-page,name)==null:name;
                assert EspModel.ScanMode.AUTO.visible(model,first,false);
                assert EspModel.ScanMode.MODEL.visible(model,model,false);
                assert EspModel.ScanMode.MODEL.visible(model,first,false)==(i==0);
                for(EspModel.ScanMode mode:EspModel.ScanMode.values()){
                    assert !mode.visible(model,model,true);
                    assert mode.selection(model)==(mode==EspModel.ScanMode.MANUAL?null:model);
                }
                if(i==0)continue;
                assert keys.add(model.bindingKey());
                assert model.needsCode()==(model.id==105||model.id==7);
                VehicleBinding trial=new VehicleBinding(page,"",false);
                assert !trial.automatic()&&trial.select(addr,"");
                EspData data=new EspData(6000);
                int[] frame=new int[12];Arrays.fill(frame,EspData.NONE);
                frame[EspData.FAULT]=0;frame[EspData.GEAR]=1;
                assert data.merge(frame,100)&&!data.verifies(model.id,100);
                assert !trial.validate(addr,"",data.verifies(model.id,100))&&!trial.bound();
                frame[page==0?EspData.SOC:EspData.RPM]=0;
                assert data.merge(frame,200)&&data.verifies(model.id,200);
                assert !trial.validate(other,"",true)&&!trial.validate(addr,addr,true);
                assert trial.validate(addr,"",data.verifies(model.id,200));
                if(model.needsCode())trial.auto(false);
                VehicleBinding restored=new VehicleBinding(page,trial.selected(),trial.automatic());
                assert restored.matches(addr)&&!restored.select(other,"");
                assert restored.retrySeconds()==(model.needsCode()?0:3);
                assert !data.verifies(model.id,6200);
                data.clear();assert !data.verifies(model.id,400);
                restored.auto(false);assert restored.retrySeconds()==0;
                restored.clear();assert !restored.bound();
            }
        }
        assert keys.size()==28;
        System.out.println("BLE model hints: 30 sources, 28 separate extension bindings, live data, duplicate addresses and code-required reconnects passed");
    }
    private static void channels(){
        UUID other=EspModel.uuid("180f");
        for(int page=0;page<2;page++)for(EspModel m:EspModel.list(page)){
            assert !m.acceptsService(null)&&!m.acceptsService(other);
            if(m.id==0||m.id==109){
                assert !m.acceptsService(EspModel.uuid("ffe0"));
                continue;
            }
            if(m.service==null){
                assert page==1;
                for(String svc:new String[]{"ffe0","fff0","ff00","ffe5","6e400001-b5a3-f393-e0a9-e50e24dcca9e"})
                    assert m.acceptsService(EspModel.uuid(svc));
            }else assert m.acceptsService(m.service);
            UUID rx=m.notify==null?EspModel.uuid("ffe1"):m.notify;
            UUID tx=m.write==null?EspModel.uuid("ffe2"):m.write;
            assert m.acceptsNotify(rx,true,true)&&!m.acceptsNotify(rx,false,true)&&!m.acceptsNotify(rx,true,false);
            assert m.acceptsWrite(tx,true,false)&&!m.acceptsWrite(tx,false,false);
            assert m.acceptsWrite(tx,false,true)==(m.id!=107);
            if(m.notify!=null)assert !m.acceptsNotify(other,true,true);
            if(m.write!=null)assert !m.acceptsWrite(other,true,true);
            EspModel.Channels<Object> c=new EspModel.Channels<>(m);
            Object r=new Object(),w=rx.equals(tx)?r:new Object();
            UUID svc=m.service==null?EspModel.uuid("ffe0"):m.service;
            c.offer(svc,r,rx,true,w,tx,true);
            assert c.unique()&&c.rx==r&&c.tx==w;
            c.offer(svc,r,rx,true,w,tx,true);
            assert !c.unique();
        }
        assert !EspModel.HOTSPOT.acceptsService(EspModel.uuid("ffe0"));
    }
    private static void suniuChannels(){
        EspModel model=EspModel.find(1,6);
        int[] values=new int[12];
        Arrays.fill(values,EspData.NONE);
        values[EspData.GEAR]=3;
        assert !EspData.suniuRealtime(values);
        values[EspData.CURRENT]=500000;
        assert !EspData.suniuRealtime(values);
        values[EspData.CURRENT]=0;
        assert EspData.suniuRealtime(values);
        values[EspData.CURRENT]=EspData.NONE;
        values[EspData.RPM]=0;
        assert EspData.suniuRealtime(values);
        String nus="-b5a3-f393-e0a9-e50e24dcca9e";
        for(String[] profile:new String[][]{{"ffe0","ffe1","ffe2"},{"fff0","fff1","fff2"},
                {"ffe0","ffec","ffec"},{"6e400001"+nus,"6e400003"+nus,"6e400002"+nus}}){
            UUID svc=EspModel.uuid(profile[0]),rx=EspModel.uuid(profile[1]),tx=EspModel.uuid(profile[2]);
            Object input=new Object(),output=rx.equals(tx)?input:new Object();
            for(boolean reverse:new boolean[]{false,true}){
                EspModel.Channels<Object> c=new EspModel.Channels<>(model);
                if(reverse)c.offer(svc,input,rx,true,output,tx,true);
                c.offer(svc,input,rx,true,new Object(),EspModel.uuid("fffd"),true);
                if(!reverse)c.offer(svc,input,rx,true,output,tx,true);
                assert c.unique()&&c.rx==input&&c.tx==output&&!c.aptPair()&&!c.dualWrite():profile[0];
                c.offer(svc,input,rx,true,output,tx,true);
                assert !c.unique();
            }
        }
        UUID ffe0=EspModel.uuid("ffe0"),ffe1=EspModel.uuid("ffe1"),ffe2=EspModel.uuid("ffe2");
        Object rx=new Object();
        for(int id:new int[]{5,6,7}){
            EspModel.Channels<Object> c=new EspModel.Channels<>(EspModel.find(1,id));
            c.offer(ffe0,rx,ffe1,true,rx,ffe1,true);
            assert c.unique();
            c.offer(ffe0,rx,ffe1,true,new Object(),ffe2,true);
            assert !c.unique(); // Both the shared and split serial layouts are plausible.
        }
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
    private static void gears()throws Exception{
        EspData data=new EspData(6000);
        int[] page=new int[12];Arrays.fill(page,EspData.NONE);
        page[EspData.RPM]=800;
        for(EspModel model:EspModel.MOTORS){
            if(model.id==0)continue; // Dedicated F400 is exercised in AptCaptureCheck.
            data.clear();
            page[EspData.GEAR]=EspData.NONE;
            assert data.mergeController(model.id,page,50);
            assert data.gear(50)==DriveMode.MISSING&&"—".equals(data.text(EspData.GEAR,50));
            for(int n=1;n<=4;n++){
                page[EspData.GEAR]=n;
                assert data.mergeController(model.id,page,100);
                String label=new String[]{"","ECO","STREET","SPORT","4"}[n];
                assert data.text(EspData.GEAR,101).equals(label)&&data.gear(101)==DriveMode.level(n);
            }
            page[EspData.GEAR]=EspData.NONE;
            assert data.mergeController(model.id,page,5000);
            boolean complete=Arrays.asList(4,8,9,11,14,17,18).contains(model.id);
            assert data.gear(6099)==(complete?DriveMode.MISSING:DriveMode.level(4));
            assert data.gear(6100)==DriveMode.MISSING;
            for(int n:new int[]{0,255,-1,256,257}){
                page[EspData.GEAR]=n;
                assert data.mergeController(model.id,page,6200);
                boolean reverse=(model.id==8||model.id==17)&&n==256;
                assert data.gear(6200)==(reverse?DriveMode.R:DriveMode.MISSING);
            }
        }
        String key="\"controller_gear\":3";
        String hub=STATUS.replace("\"version\"",key+",\"version\"");
        data=new EspData(4000);
        assert data.merge(new EspData.Snapshot(hub).motor,10);
        assert data.gear(4009)==DriveMode.SPORT&&data.gear(4010)==DriveMode.MISSING;
        data.clear();assert data.gear(11)==DriveMode.MISSING;
        for(String bad:new String[]{STATUS,hub.replace("true","false"),hub.replace(key,key+",\"controller_gear_valid\":false"),
                hub.replace(key,"\"controller_gear\":256"),hub.replace(key,"\"controller_gear\":1.5")}){
            data.clear();data.merge(new EspData.Snapshot(bad).motor,100);
            assert data.gear(100)==DriveMode.MISSING;
        }
        System.out.println("Controller modes: all extension inputs, hotspot, full vs partial pages, reverse and expiry passed.");
    }
    public static void main(String[] args)throws Exception{
        gears();
        for(int model:new int[]{1,5,6,7}){
            EspData data=new EspData(6000);
            int[] page=new int[12];Arrays.fill(page,EspData.NONE);
            page[EspData.RPM]=600;page[EspData.SPEED]=509;
            assert data.mergeController(model,page,100);
            Arrays.fill(page,EspData.NONE);page[EspData.GEAR]=2;
            assert data.mergeController(model,page,900);
            assert data.stamp(EspData.SPEED)==100;
            page[EspData.RPM]=0;
            assert data.mergeController(model,page,1000);
            assert data.get(EspData.SPEED,1001)==EspData.NONE&&data.get(EspData.RPM,1001)==0;
            page[EspData.SPEED]=0;
            assert data.mergeController(model,page,1010)&&data.get(EspData.SPEED,1010)==0;
        }
        bindings();channels();aptChannels(8);aptChannels(17);zhikeChannels();suniuChannels();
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
        System.out.println("ESP32 status, BLE service and channel filters, profiles, units, fail-closed parsing and expiry passed.");
    }
}
