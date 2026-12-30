package local.roaddeck;

import static local.roaddeck.VehicleBinding.*;

public final class VehicleBindingCheck {
    private static final String FIRST="10:11:22:33:44:55",SAME_SUFFIX="20:11:22:33:44:55";
    private static void validateReplies(){
        for(boolean replyFirst:new boolean[]{false,true}){
            AntStatus.Poll poll=new AntStatus.Poll();
            VehicleBinding link=new VehicleBinding(ANT,"",false);
            assert link.select(FIRST,"")&&poll.begin();
            assert !poll.acceptReply(true);
            if(!replyFirst)assert !poll.written();
            boolean accepted=poll.acceptReply(false);
            assert accepted;
            assert link.validate(FIRST,"",accepted&&poll.idle())==!replyFirst;
            if(replyFirst)assert link.validate(FIRST,"",poll.written());
            assert link.bound()&&link.automatic();
        }
    }
    private static void automaticController(){
        VehicleBinding apt=new VehicleBinding(APT,"",true);
        assert !apt.canPollApt(true,true,true);
        assert apt.select(FIRST,"");
        assert apt.canPollApt(true,true,true);
        assert !apt.canPollApt(true,true,false)&&!apt.canPollApt(false,true,true);
        assert !apt.canPollApt(true,false,true);
        assert !apt.validate(SAME_SUFFIX,"",true);
        assert !apt.canPollApt(true,true,false);
        assert apt.validate(FIRST,"",true);
        VehicleBinding restored=new VehicleBinding(APT,apt.selected(),apt.automatic());
        for(boolean page:new boolean[]{true,false}){
            assert restored.canPollApt(true,true,page);
            assert !restored.canPollApt(true,false,page);
            assert !restored.canPollApt(false,true,page);
            assert !new VehicleBinding(ANT,FIRST,true).canPollApt(true,true,page);
        }
        restored.auto(false);
        assert !restored.canPollApt(true,true,true);
        restored.auto(true);
        assert restored.canPollApt(true,true,false);
        restored.clear();
        assert !restored.canPollApt(true,true,true);
    }
    private static void reconnect(){
        for(int role:new int[]{ANT,APT}){
            VehicleBinding trial=new VehicleBinding(role,"",false);
            assert trial.retrySeconds()==0;
            assert trial.select(FIRST,"");
            for(int delay:new int[]{3,6,12,0,0}){
                assert trial.retrySeconds()==delay;
                assert !trial.passive()&&trial.connectTimeoutMs()==14000;
            }
            VehicleBinding link=new VehicleBinding(role,FIRST,true);
            assert !link.passive()&&link.connectTimeoutMs()==14000;
            assert link.retrySeconds()==3&&!link.passive();
            assert link.retrySeconds()==6&&link.passive()&&link.connectTimeoutMs()==45000;
            assert link.retrySeconds()==12&&!link.passive()&&link.connectTimeoutMs()==14000;
            assert link.retrySeconds()==24&&link.passive();
            for(int i=0;i<1000;i++){
                assert link.retrySeconds()==30;
                assert link.passive()==(i%2==1);
                assert link.connectTimeoutMs()==(link.passive()?45000:14000);
            }
            link.recovered();
            assert !link.passive()&&link.retrySeconds()==3;
            link.auto(false);
            assert !link.automatic()&&link.retrySeconds()==0;
            link.auto(true);
            assert link.retrySeconds()==3;
            link.clear();
            assert !link.automatic()&&link.retrySeconds()==0;
        }
        VehicleBinding battery=new VehicleBinding(ANT,FIRST,true),controller=new VehicleBinding(APT,SAME_SUFFIX,true);
        for(int i=0;i<10;i++)battery.retrySeconds();
        assert controller.retrySeconds()==3&&battery.retrySeconds()==30;
        controller.auto(false);
        assert controller.retrySeconds()==0&&battery.retrySeconds()==30;
    }
    public static void main(String[] args){
        reconnect();
        automaticController();
        validateReplies();
        assert address(" ab-cd-ef-01-23-45 ").equals("AB:CD:EF:01:23:45");
        for(String value:new String[]{null,"","00:00:00:00:00:00","FF:FF:FF:FF:FF:FF",
                "02:00:00:00:00:00","44:55","AA:BB:CC:DD:EE:GG","112233445566"}){
            assert address(value).isEmpty();
            VehicleBinding invalid=new VehicleBinding(ANT,value,true);
            assert !invalid.bound()&&!invalid.automatic()&&!invalid.matches(value);
            assert !invalid.select(value,"")&&!invalid.accepts(value,"ANT-BMS","","");
        }
        for(String name:new String[]{"aptneopolo","APT_F400","APT F400-01","APT","APTNeoPolo_0001"})
            assert type(name)==APT:name;
        for(String name:new String[]{"ANT-BMS","ant_bms123","AntBMS_01","蚂蚁保护板","ANT-1234","BMS-ANT","ANT",
                "ANT@BLE24CBUB-0001"," ant@ble16cbub-0002 "})
            assert type(name)==ANT:name;
        for(String name:new String[]{null,"","Antenna","Plant","Adapter","AirPods","MyBMS","aptitude","FFE0","ANT@BLESS","ANT@DTU24","XANT@BLE24CBUB-0001"})
            assert type(name)==NONE:name;
        for(int role:new int[]{ANT,APT}){
            String own=role==ANT?"ANT@BLE24CBUB-0001":"APTNeoPolo",other=role==ANT?"APTNeoPolo":"ANT@BLE24CBUB-0001";
            VehicleBinding b=new VehicleBinding(role,"",false);
            assert b.accepts(FIRST,own,"","")&&!b.accepts(FIRST,other,"","");
            assert !b.accepts(FIRST,own,"",FIRST)&&!b.select(FIRST,FIRST);
            assert !b.accepts(FIRST,"renamed","","");
            assert b.accepts(FIRST,"renamed",FIRST,"")&&b.accepts(FIRST,null,FIRST,"");
            assert !b.accepts(FIRST,other,FIRST,"")&&!b.accepts(SAME_SUFFIX,own,FIRST,"");
            assert !b.validate(FIRST,"",true);
            assert b.select(FIRST,"")&&!b.automatic()&&!b.bound();
            assert !b.validate(FIRST,"",false)&&!b.validate(FIRST,FIRST,true);
            assert !b.validate(SAME_SUFFIX,"",true);
            assert b.select(SAME_SUFFIX,"")&&!b.validate(FIRST,"",true);
            assert b.validate(SAME_SUFFIX,"",true);
            assert b.automatic()&&b.bound()&&!b.validate(SAME_SUFFIX,"",true);
            VehicleBinding restored=new VehicleBinding(role,b.selected(),b.automatic());
            assert restored.bound()&&restored.automatic();
            assert restored.accepts(SAME_SUFFIX,null,"","")&&!restored.accepts(FIRST,own,"","");
            assert !restored.select(FIRST,"")&&!restored.accepts(FIRST,own,FIRST,"");
            assert !restored.accepts(SAME_SUFFIX,own,"",SAME_SUFFIX);
            restored.auto(false);
            VehicleBinding paused=new VehicleBinding(role,restored.selected(),restored.automatic());
            assert paused.bound()&&!paused.automatic()&&!paused.select(FIRST,"");
            paused.auto(true);assert paused.automatic();
            paused.clear();assert !paused.bound()&&!paused.automatic()&&paused.selected().isEmpty();
            assert paused.select(FIRST,"")&&paused.validate(FIRST,"",true);
        }
        System.out.println("BLE: APT foreground auto-read, role filters, exact search, validation, duplicates, restart, stop and unbind passed");
    }
}
