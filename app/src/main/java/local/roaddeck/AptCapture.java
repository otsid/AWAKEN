package local.roaddeck;

/** Foreground APT session. One outstanding fixed query. Structure checked, trailer unverified. */
final class AptCapture {
    private static final String HEX="0123456789ABCDEF";
    private static final int LIMIT=6;
    private final StringBuilder log=new StringBuilder();
    private final byte[] packet=new byte[50];
    // Per-session consistency check, not an independent checksum. Never learn
    // outside this capture or use a conflict as a dashboard speed observation.
    private final int[] tails=new int[256];
    private boolean live,dashboard;
    private int frames,removed;
    private Sample latest,peakCurrent,peakSpeed;
    static final class Sample {
        final long time;
        final int tenthsV,tenthsA,rpm,controlRaw,motorRaw,level,state;
        final int throttleCv,fault,tailMatch;
        Sample(long now,byte[] b){
            this(now,b,0);
        }
        Sample(long now,byte[] b,int match){
            time=now;
            tenthsV=(b[6]&255)|((b[7]&255)<<8);
            tenthsA=signed(b,8);rpm=signed(b,10);
            controlRaw=b[12]&255;motorRaw=b[13]&255;
            // Stationary F400 capture: byte 18 cycles 1/2/3 independently of direction.
            // Captures contain both numeric gear levels and ASCII '2'/'3'.
            int raw=b[18]&255;
            level=raw>='1'&&raw<='3'?raw-'0':raw;state=b[19]&255;
            throttleCv=signed(b,16);fault=signed(b,21)&65535;tailMatch=match;
        }
        int throttle(){
            if(throttleCv<50||throttleCv>500)return -1;
            return Math.max(0,Math.min(100,Math.round((throttleCv-85)*100f/335)));
        }
        int wheelSpeed(int circumferenceMm,float ratio){
            if(tailMatch<0||tenthsV<100||tenthsV>2000||circumferenceMm<500||circumferenceMm>3000||
                    !Float.isFinite(ratio)||ratio<1||ratio>30||Math.abs(rpm)>20000)return -1;
            double kmh=Math.abs(rpm)*.00006*circumferenceMm/ratio;
            return kmh<=300?(int)Math.round(kmh):-1;
        }
        private static int signed(byte[] b,int pos){
            return (short)((b[pos]&255)|((b[pos+1]&255)<<8));
        }
        private static String tenths(int n){
            return (n<0?"−":"")+Math.abs(n)/10+"."+Math.abs(n)%10;
        }
        // A new timestamp refreshes freshness even when all six labels stay the same.
        int changedFields(Sample old){
            if(old==null)return 63;
            return (tenthsV!=old.tenthsV?1:0)|(tenthsA!=old.tenthsA?2:0)|
                (rpm!=old.rpm?4:0)|(controlRaw!=old.controlRaw?8:0)|
                (motorRaw!=old.motorRaw?16:0)|(!gearCode().equals(old.gearCode())||mode()!=old.mode()?32:0);
        }
        String voltage(){return tenths(tenthsV)+" V";}
        String current(){return "≈ "+tenths(tenthsA)+" A";}
        String speed(){return "≈ "+rpm+" rpm";}
        String temperature(boolean control){
            int raw=control?controlRaw:motorRaw;
            return raw==255?"—":"≈ "+(raw-55)+" °C";
        }
        // Direction takes precedence. Never infer reverse from signed RPM.
        private static final String[] FORWARD={"D","D1","D2","D3"};
        String gearCode(){
            switch(state){
                case 0x02:case 0x12:return FORWARD[level<=3?level:0];
                case 0x04:case 0x14:return "R";
                default:return "—";
            }
        }
        DriveMode mode(){return tailMatch<0?null:DriveMode.from(gearCode());}
        String gear(){
            DriveMode current=mode();
            return current==null?"—":current.name();
        }
    }
    boolean continuous(){return live;}
    boolean dashboard(){return running&&dashboard;}
    DriveMode dashboardGear(long now){
        if(!dashboard())return null;
        Sample current=sample(now);
        return current==null?null:current.mode();
    }
    int frameCount(){return frames;}
    Sample sample(long now){
        return running&&latest!=null&&now>=latest.time&&now-latest.time<3000?latest:null;
    }
    private long start;
    private int requests,bytes,notifications;
    private boolean running,writing,completed;

    boolean active(){return running;}
    boolean available(){return log.length()!=0;}
    int count(){return notifications;}
    // Keep the two independent extrema even when older raw lines have rolled off.
    String summary(){
        return frames==0?"未收到实时帧 · 可保存日志":
            frames+" 帧 · 候选峰值 "+Sample.tenths(Math.abs(peakCurrent.tenthsA))+
            " A / "+Math.abs(peakSpeed.rpm)+" rpm";
    }
    private String peakReport(){
        if(frames==0)return "";
        return "候选绝对峰值（未标定，帧尾未校验）\n"+
            "电流 "+peakCurrent.current()+" @ +"+(peakCurrent.time-start)+"ms\n"+
            "转速 "+peakSpeed.speed()+" @ +"+(peakSpeed.time-start)+"ms\n";
    }
    String text(){
        if(!available())return "";
        return "RoadDeck APT F400 | FFE0 | TX FFE2 WNR | RX FFE1\n"+
            "实时帧 "+frames+" · 通知 "+notifications+" · 已移除早期记录 "+removed+" 条\n"+peakReport()+log;
    }
    void clear(){
        java.util.Arrays.fill(tails,0);
        running=writing=completed=false;
        requests=bytes=notifications=frames=removed=0;
        latest=peakCurrent=peakSpeed=null;live=dashboard=false;
        log.setLength(0);
    }
    void begin(long now){begin(now,false);}
    void begin(long now,boolean continuous){begin(now,continuous,false);}
    void begin(long now,boolean continuous,boolean showOnDashboard){
        clear();
        start=now;
        running=true;
        live=continuous;dashboard=continuous&&showOnDashboard;
    }
    private void record(long now,String kind,byte[] payload){
        log.append('+').append(now-start).append("ms ").append(kind).append(' ')
           .append(payload.length).append("B");
        for(byte b:payload)log.append(' ').append(HEX.charAt((b&255)>>>4)).append(HEX.charAt(b&15));
        log.append('\n');
        // Retain whole lines in a bounded, clipboard-safe window on long monitoring runs.
        if(log.length()>128000){
            int cut=log.indexOf("\n",24000)+1;
            if(cut>0){
                for(int i=0;i<cut;i++)if(log.charAt(i)=='\n')removed++;
                log.delete(0,cut);
            }
        }
    }
    byte[] next(long now){
        if(!running||writing||(!live&&requests>=LIMIT)||(requests>0&&!completed))return null;
        byte[] packet=requests==0
            ?new byte[]{(byte)0xA8,2,1,0x22,0x0A,0x2A,(byte)0x95,(byte)0x8A}
            :new byte[]{(byte)0xA8,2,1,0x24,1,0x1B,(byte)0x8C,(byte)0x95};
        requests++;
        bytes=0;
        writing=true;
        completed=false;
        record(now,"TX_REQUEST",packet);
        return packet;
    }
    void written(){writing=false;}
    boolean ready(){return running&&completed&&!writing;}
    boolean last(){return !live&&requests==LIMIT;}
    void receive(long now,byte[] chunk){
        if(!running||chunk==null||chunk.length==0||requests==0)return;
        record(now,"RX",chunk);
        notifications++;
        if(completed)return;
        boolean init=requests==1;
        int[] header=init?new int[]{0xA8,1,2,0x22,0x0A,0x2A}:new int[]{0xA8,1,2,0x24,1,0x1F};
        // Response sizes observed in the supplied trace. Keep unexpected bytes for inspection.
        int expected=init?50:39;
        if(chunk.length>expected-bytes){finish(now,"响应过长");return;}
        for(byte b:chunk){
            if(bytes<header.length&&(b&255)!=header[bytes]){
                finish(now,"响应头与样例不符，已保留原始数据");return;
            }
            packet[bytes++]=b;
        }
        completed=bytes==expected;
        if(completed&&!init){
            int sum=0;
            for(int i=1;i<expected-2;i++)sum=(sum+(packet[i]&255))&255;
            int tail=1+((packet[37]&255)|((packet[38]&255)<<8));
            int previous=tails[sum];
            // A conflicting frame must not become the reference for the next reading.
            if(previous==0)tails[sum]=tail;
            latest=new Sample(now,packet,previous==0?0:previous==tail?1:-1);frames++;
            if(peakCurrent==null||Math.abs(latest.tenthsA)>Math.abs(peakCurrent.tenthsA))peakCurrent=latest;
            if(peakSpeed==null||Math.abs(latest.rpm)>Math.abs(peakSpeed.rpm))peakSpeed=latest;
        }
    }
    void finish(long now,String why){
        if(!running)return;
        running=false;latest=null;
        log.append('+').append(now-start).append("ms END ").append(why).append('\n');
    }
}
