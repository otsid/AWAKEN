package local.roaddeck;

import java.util.Locale;

/** ANT BLE status profile only. All values are discarded on disconnect or expiry.
 * Packet layout reference: syssi/esphome-ant-bms, components/ant_bms_ble. */
final class AntStatus {
    static final int TTL=6000;
    static final long CLOUD_TTL=30*60000L;
    final long time,ttlMs;
    final double volts,amps,watts;
    final int percent,state;
    final Integer temperature;
    final boolean cloud,magnitudeOnly;
    final int spreadMv;
    final Pack pack;
    final double displayAmps,displayWatts;
    private AntStatus(long at,double voltage,double rawCurrent,double declaredPower,int soc,int mode,
                      Integer temp,boolean fromCloud,long validMs,Pack pack,int powerMagnitude){
        time=at;volts=voltage;percent=soc;state=mode;temperature=temp;cloud=fromCloud;ttlMs=validMs;
        // Direction is derived only from the BMS operating state, never a GPS guess.
        // BLE 协议在空闲态的非零电流不可作为功率方向；云端读数没有该符号约束，保留接口值。
        double normalizedCurrent=fromCloud?rawCurrent:
            mode==2?-Math.abs(rawCurrent):mode==3?Math.abs(rawCurrent):rawCurrent==0?0:Double.NaN;
        amps=normalizedCurrent;
        double calculated=Double.isFinite(voltage)&&Double.isFinite(normalizedCurrent)?voltage*normalizedCurrent:Double.NaN;
        watts=Double.isFinite(declaredPower)&&declaredPower!=0?declaredPower:calculated;
        // Keep unsigned telemetry out of signed consumers, including any future energy totals.
        this.pack=pack;
        spreadMv=pack==null?-1:pack.spread;
        magnitudeOnly=powerMagnitude>0;
        displayAmps=magnitudeOnly?Math.abs(rawCurrent):amps;
        displayWatts=magnitudeOnly?powerMagnitude:watts;
    }
    // Extension data is display-only. Never infer a current direction for energy accounting.
    static AntStatus external(long now,int soc,int mv,int centiAmps){
        double voltage=mv>0?mv/1000.0:Double.NaN;
        double current=centiAmps==Integer.MIN_VALUE?Double.NaN:centiAmps/100.0;
        int magnitude=(int)Math.round(Math.abs(voltage*current));
        return new AntStatus(now,voltage,current,Double.NaN,soc<0?-1:soc,0,null,false,TTL,null,magnitude);
    }
    static AntStatus cloud(long at,Double voltage,Double current,Double power,int soc,
                           Integer temp,Integer chargeState){
        double v=voltage==null?Double.NaN:voltage;
        double declared=power==null?Double.NaN:power;
        double rawA=current==null?Double.NaN:current;
        boolean charging=chargeState!=null&&chargeState==1;
        int mode=charging?2:chargeState!=null&&chargeState==2?1:0;
        if(charging){
            // 云端充电电流/功率可能带负号，也可能只上报其中一个；充电卡统一展示输入幅值。
            double chargeW=chargePowerWatt(v,rawA,declared);
            double chargeA=chargeCurrentAmp(v,rawA,declared);
            int magnitude=Double.isFinite(chargeW)?(int)Math.round(chargeW):0;
            return new AntStatus(at,v,chargeA,chargeW,soc,mode,temp,true,CLOUD_TTL,null,magnitude);
        }
        if(!Double.isFinite(rawA)&&Double.isFinite(declared)&&Double.isFinite(v)&&v>0)rawA=declared/v;
        // 非充电态不推断电流方向，保留云端原始符号。
        return new AntStatus(at,v,rawA,declared,soc,mode,temp,true,CLOUD_TTL,null,0);
    }

    /** 充电功率：车端自报优先，缺失时用 |电压×电流|；输出为非负瓦数。 */
    static double chargePowerWatt(double voltage,double current,double declaredPower){
        if(Double.isFinite(declaredPower)&&Math.abs(declaredPower)>0)
            return Math.round(Math.abs(declaredPower));
        if(Double.isFinite(voltage)&&voltage>0&&Double.isFinite(current))
            return Math.round(voltage*Math.abs(current));
        return Double.NaN;
    }

    /** 自报功率与 V×A 偏差超过 20% 时，按功率/电压反推充电电流（保留一位小数）。 */
    static double chargeCurrentAmp(double voltage,double current,double declaredPower){
        double p=Double.isFinite(declaredPower)?Math.abs(declaredPower):Double.NaN;
        if(!Double.isFinite(p)||p<=0||!Double.isFinite(voltage)||voltage<=0){
            return Double.isFinite(current)?Math.abs(current):Double.NaN;
        }
        double measured=Double.isFinite(current)?voltage*Math.abs(current):Double.NaN;
        if(!Double.isFinite(measured)||Math.abs(measured-p)>Math.abs(p)*0.20){
            return Math.round(p/voltage*10.0)/10.0;
        }
        return Math.abs(current);
    }
    boolean fresh(long now){return now>=time&&now-time<ttlMs;}
    String direction(){
        if(cloud)return state==2?"云端充电中":state==1?"云端已充满":"云端上报";
        if(magnitudeOnly)return "方向未知";
        return state==2?"充入":state==3?"放电":state==1?"空闲":"方向未知";
    }
    String currentLabel(){
        if(cloud&&state==2)return "充电电流";
        return magnitudeOnly?"电流幅值":"电流";
    }
    String powerLabel(){
        if(cloud&&state==2)return "充电功率";
        return magnitudeOnly?"功率幅值":"功率";
    }
    boolean kilowatts(){return Double.isFinite(displayWatts)&&Math.abs(displayWatts)>=1000;}
    String powerNumber(boolean showPlus){
        if(!Double.isFinite(displayWatts))return "—";
        boolean kw=kilowatts(),signed=showPlus&&!magnitudeOnly;
        return String.format(Locale.US,kw?(signed?"%+.2f":"%.2f"):(signed?"%+.0f":"%.0f"),
            kw?displayWatts/1000:displayWatts);
    }
    static String format(double v,String unit){
        return Double.isFinite(v)?String.format(Locale.US,"%.1f %s",v,unit):"—";
    }
    static byte[] query(){return new byte[]{0x7e,(byte)0xa1,1,0,0,(byte)0xbe,0x18,0x55,(byte)0xaa,0x55};}
    /** One query at a time. Android can deliver the last notification before the write callback. */
    static final class Poll {
        private boolean writing,waiting,matched;
        private int failures,rejections;
        static final int QUIET_MS=1500, STOP=-1, RECONNECT=0;
        void reset(){cancel();matched=false;failures=0;}
        void cancel(){writing=waiting=false;rejections=0;}
        boolean idle(){return !writing&&!waiting;}
        // Only for synchronous rejection, never retry an accepted write on this GATT.
        // BluetoothStatusCodes from API 33. Earlier Android versions only return false.
        int rejected(int code){
            writing=waiting=false;
            rejections++;
            switch(code){
                case 201: // ERROR_GATT_WRITE_REQUEST_BUSY
                    return rejections==1?250:rejections==2?600:RECONNECT;
                case Integer.MAX_VALUE: // ERROR_UNKNOWN or legacy false
                    return rejections==1?400:RECONNECT;
                case 1:case 2:case 3:case 6:case 200: // disabled, denied, unpaired or not writable
                    return STOP;
                default:return RECONNECT;
            }
        }
        static String rejection(int code){
            switch(code){
                case 1:return "请开启蓝牙";
                case 2:case 6:return "请检查蓝牙权限";
                case 3:return "设备未配对";
                case 200:return "设备不允许写入";
                case 201:return "蓝牙写入忙";
                default:return "查询未提交";
            }
        }
        boolean begin(){
            if(writing||waiting)return false;
            writing=waiting=true;
            return true;
        }
        boolean writing(){return writing;}
        boolean waiting(){return waiting;}
        boolean matched(){return matched;}
        // Classify an incoming frame independently of the outstanding write callback.
        boolean acceptReply(boolean earlier){
            if(earlier||!waiting)return false;
            validated();
            return true;
        }
        // Return true exactly once, when both a successful write and a validated frame arrived.
        boolean written(){
            if(!writing)return false;
            writing=false;
            return complete();
        }
        boolean validated(){
            if(!waiting)return false;
            waiting=false;matched=true;
            return complete();
        }
        private boolean complete(){
            if(writing||waiting)return false;
            failures=rejections=0;
            return true;
        }
        int retrySeconds(){return failures<3?3<<failures++:0;}
    }
    static int crc(byte[] data,int start,int len){
        int crc=0xffff;
        for(int i=start;i<start+len;i++){
            crc^=data[i]&255;
            for(int n=0;n<8;n++)crc=(crc&1)==0?crc>>>1:(crc>>>1)^0xa001;
        }
        return crc;
    }
    private static int word(byte[] data,int at){
        return (data[at]&255)|((data[at+1]&255)<<8);
    }
    /** All fields belong to one CRC-checked response. Reject inconsistent groups independently. */
    static final class Pack {
        final int[] mv;
        final Integer[] probes;
        final int low,high,spread;
        final Integer hottest,temperatureDelta,mos,board;
        final double totalAh,leftAh,throughputAh;
        final long balancing;
        private static long uint(byte[] bytes,int offset){
            return word(bytes,offset)|((long)word(bytes,offset+2)<<16);
        }
        private static Integer temp(byte[] d,int at){
            int value=(short)word(d,at);
            return value>=-40&&value<=130?value:null;
        }
        Pack(byte[] d,int count,int sensors,int base,double volts,int pct){
            int[] cells=new int[count];
            int min=0,max=0,sum=0;
            boolean valid=true;
            for(int i=0;i<count;i++){
                int v=word(d,34+2*i)&0x1fff;
                cells[i]=v;sum+=v;
                if(v<1000||v>5000)valid=false;
                if(v<cells[min])min=i;
                if(v>cells[max])max=i;
            }
            valid&=Math.abs(sum-volts*1000)<=Math.max(500,volts*20);
            mv=valid?cells:new int[0];low=valid?min:-1;high=valid?max:-1;
            spread=valid?cells[max]-cells[min]:-1;
            probes=new Integer[sensors];
            Integer peak=null,cold=null;
            int available=0;
            for(int i=0;i<sensors;i++){
                Integer t=temp(d,34+2*(count+i));probes[i]=t;
                if(t!=null&&(peak==null||t>peak))peak=t;
                if(t!=null&&(cold==null||t<cold))cold=t;
                if(t!=null)available++;
            }
            hottest=peak;
            temperatureDelta=available>=2?peak-cold:null;
            boolean extended=d[6]==5&&valid&&word(d,base+44)==spread;
            mos=extended?temp(d,base-4):null;
            board=extended?temp(d,base-2):null;
            long mask=uint(d,base+32);
            balancing=extended&&(mask>>>count)==0?mask:-1;
            double total=uint(d,base+12)/1e6,left=uint(d,base+16)/1e6;
            boolean capacity=extended&&total>=1&&total<=1000&&left<=total&&Math.abs(left*100/total-pct)<=5;
            totalAh=capacity?total:Double.NaN;leftAh=capacity?left:Double.NaN;
            long cumulative=uint(d,base+20);
            throughputAh=capacity&&cumulative!=0xffffffffL?cumulative/1000d:Double.NaN;
        }
    }
    static AntStatus decode(byte[] d,long now){
        if(d==null||d.length<114||d.length!=10+(d[5]&255)||word(d,0)!=0xa17e||
            d[2]!=0x11||word(d,3)!=0||word(d,d.length-2)!=0x55aa||
            crc(d,1,d.length-5)!=word(d,d.length-4))return null;
        int count=d[9]&255,sensors=d[8]&255,mode=d[7]&255;
        if(count<1||count>32||sensors>4||mode>5||d.length<112+2*(count+sensors))return null;
        int base=38+2*(count+sensors);
        double volts=word(d,base)*.01,amps=(short)word(d,base+2)*.1;
        int pct=word(d,base+4);
        if(volts<count||volts>count*5.0||pct>100||Math.abs(amps)>1000)return null;
        Pack pack=new Pack(d,count,sensors,base,volts,pct);
        int spread=pack.spread,magnitude=0;
        // Only the captured 20S/4-probe layout is verified. The reported power and
        // current can change at different times, so do not infer a sign from V*I.
        if(d.length==178&&d[6]==5&&count==20&&sensors==4&&(mode==4||mode==1)
                &&amps!=0&&spread>=0&&word(d,base+44)==spread){
            int reported=word(d,base+24)|(word(d,base+26)<<16);
            if(reported>0&&reported<=count*5*1000)magnitude=reported;
        }
        return new AntStatus(now,volts,amps,Double.NaN,pct,mode,pack.hottest,false,TTL,pack,magnitude);
    }
    static final class Stream {
        interface Listener {void frame(AntStatus status,byte[] raw,boolean startedBeforeQuery);}
        private final Listener listener;
        private final byte[] buf=new byte[265];
        private int used;
        private long arrival;
        private boolean earlier;
        Stream(){this(null);}
        Stream(Listener listener){this.listener=listener;}
        void reset(){used=0;earlier=false;}
        // Keep a frame spanning a query for display, but never count it as the reply.
        void markQuery(){earlier=used>0;}
        AntStatus accept(byte[] bytes,long now){
            if(bytes==null)return null;
            if(now-arrival>1800||now<arrival)reset();
            arrival=now;
            AntStatus last=null;
            for(byte v:bytes){
                if(used==0&&v!=0x7e)continue;
                if((used==1&&(v&255)!=0xa1)||(used==2&&v!=0x11)){
                    reset();if(v==0x7e)buf[used++]=v;continue;
                }
                buf[used++]=v;
                if(used==6&&(buf[5]&255)<104){reset();continue;}
                if(used>=6&&used==10+(buf[5]&255)){
                    byte[] raw=java.util.Arrays.copyOf(buf,used);
                    AntStatus result=decode(raw,now);
                    boolean previous=earlier;
                    reset();
                    if(result!=null){
                        last=result;
                        if(listener!=null)listener.frame(result,raw,previous);
                    }
                }
            }
            return last;
        }
    }
}
