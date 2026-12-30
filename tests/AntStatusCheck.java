package local.roaddeck;
import java.util.Arrays;
public class AntStatusCheck {
 static int checks;
 static void ok(boolean b){if(!b)throw new AssertionError("BMS "+(checks+1));checks++;}
 static void put(byte[] b,int off,int x){b[off]=(byte)x;b[off+1]=(byte)(x>>8);}
 static void seal(byte[] b){put(b,b.length-4,AntStatus.crc(b,1,b.length-5));}
 static byte[] test(int mode,int current){
  byte[] b=new byte[200];put(b,0,0xa17e);b[2]=17;b[5]=(byte)190;
  b[7]=(byte)mode;b[8]=2;b[9]=20;
  put(b,74,23);put(b,82,7200);put(b,84,current);put(b,86,72);put(b,198,0x55aa);seal(b);return b;
 }
 static void pollChecks(){
  AntStatus.Poll p=new AntStatus.Poll();
  ok(!p.written()&&!p.validated()&&!p.matched());
  ok(p.begin()&&!p.begin()&&p.writing()&&p.waiting());
  ok(!p.written()&&!p.written()&&!p.begin()&&p.waiting());
  ok(p.validated()&&p.matched()&&!p.validated()&&!p.written());
  ok(p.begin()&&!p.validated()&&!p.validated()&&!p.begin()&&p.writing());
  ok(p.written()&&!p.written());
  // A valid response without a write callback must not replenish retries.
  for(int seconds:new int[]{3,6,12,0}){
   ok(p.begin()&&!p.validated());
   p.cancel();
   ok(p.matched()&&!p.written()&&p.retrySeconds()==seconds);
  }
  ok(p.begin()&&!p.written()&&p.validated()&&p.retrySeconds()==3);
  ok(p.begin()&&!p.written());
  p.cancel();
  ok(!p.validated()&&p.retrySeconds()==6);
  p.reset();
  ok(!p.matched()&&!p.writing()&&!p.waiting()&&p.retrySeconds()==3);
 }
 static void extraFrames(){
  AntStatus.Poll poll=new AntStatus.Poll();
  int[] counts=new int[2];
  AntStatus.Stream parser=new AntStatus.Stream((s,raw,earlier)->{
   counts[poll.acceptReply(earlier)?0:1]++;
  });
  byte[] frame=test(4,46);
  parser.accept(Arrays.copyOf(frame,80),100);
  ok(poll.begin());parser.markQuery();
  parser.accept(Arrays.copyOfRange(frame,80,frame.length),120);
  ok(counts[0]==0&&counts[1]==1&&poll.waiting()&&!poll.matched());
  byte[] pair=Arrays.copyOf(frame,frame.length*2);
  System.arraycopy(frame,0,pair,frame.length,frame.length);
  parser.accept(pair,180);
  ok(counts[0]==1&&counts[1]==2&&!poll.waiting()&&!poll.idle());
  ok(poll.written()&&poll.idle());
  parser.accept(frame,300);
  ok(counts[0]==1&&counts[1]==3&&poll.idle());
  ok(poll.begin());parser.markQuery();ok(!poll.written());
  frame[91]^=1;parser.accept(frame,500);
  ok(counts[0]==1&&counts[1]==3&&poll.waiting());
  frame[91]^=1;parser.accept(frame,600);
  ok(counts[0]==2&&counts[1]==3&&poll.idle());
 }
 static void rejectionChecks(){
  AntStatus.Poll p=new AntStatus.Poll();
  for(int delay:new int[]{250,600,0}){
   ok(p.begin()&&p.rejected(201)==delay&&p.idle()&&!p.written());
  }
  p.cancel();
  ok(p.begin()&&p.rejected(Integer.MAX_VALUE)==400);
  ok(p.begin()&&p.rejected(Integer.MAX_VALUE)==AntStatus.Poll.RECONNECT);
  p.cancel();
  ok(p.begin()&&p.rejected(201)==250);
  ok(p.begin()&&!p.written()&&p.validated());
  ok(p.begin()&&p.rejected(201)==250&&p.matched());
  ok(p.begin()&&p.rejected(9)==AntStatus.Poll.RECONNECT);
  for(int code:new int[]{1,2,3,6,200}){
   p.reset();
   ok(p.begin()&&p.rejected(code)==AntStatus.Poll.STOP&&p.idle());
  }
 }
 static void magnitudeChecks(){
  byte[] frame=new byte[178];
  put(frame,0,0xa17e);frame[2]=17;frame[5]=(byte)168;
  frame[6]=5;frame[7]=4;frame[8]=4;frame[9]=20;
  for(int i=0;i<20;i++)put(frame,34+2*i,i==0?4010:4000);
  put(frame,86,8001);put(frame,88,1590);put(frame,90,99);
  put(frame,110,12685);put(frame,130,10);put(frame,176,0x55aa);seal(frame);
  AntStatus s=AntStatus.decode(frame,500);
  ok(s.magnitudeOnly&&s.displayAmps==159&&s.displayWatts==12685&&s.spreadMv==10);
  ok(Double.isNaN(s.amps)&&Double.isNaN(s.watts)&&s.direction().equals("方向未知"));
  ok(s.powerLabel().equals("功率幅值")&&s.currentLabel().equals("电流幅值"));
  ok(s.kilowatts()&&s.powerNumber(true).equals("12.69")&&!s.fresh(6500));
  for(int[] pair:new int[][]{{34,0},{34,5001},{86,7200},{88,0},{110,0},{112,2},{112,65535},{130,11}}){
   byte[] bad=frame.clone();put(bad,pair[0],pair[1]);seal(bad);
   AntStatus r=AntStatus.decode(bad,500);
   ok(r!=null&&!r.magnitudeOnly);
   if(pair[0]==34||pair[0]==86)ok(r.spreadMv<0);
   if(pair[0]!=88)ok(Double.isNaN(r.displayWatts)&&r.powerNumber(true).equals("—"));
  }
  for(int at:new int[]{6,7}){
   byte[] bad=frame.clone();bad[at]=0;seal(bad);
   ok(!AntStatus.decode(bad,500).magnitudeOnly);
  }
  frame[7]=1;put(frame,88,-120);put(frame,110,987);seal(frame);
  s=AntStatus.decode(frame,500);
  ok(s.magnitudeOnly&&s.displayAmps==12&&s.powerNumber(true).equals("987")&&!s.kilowatts());
  ok(s.direction().equals("方向未知")&&Double.isNaN(s.watts));
  frame[7]=2;seal(frame);s=AntStatus.decode(frame,500);
  ok(!s.magnitudeOnly&&s.powerNumber(true).equals("-960")&&s.displayAmps==-12);
  frame[7]=3;seal(frame);s=AntStatus.decode(frame,500);
  ok(!s.magnitudeOnly&&s.powerNumber(true).equals("+960")&&s.powerNumber(false).equals("960"));
  s=AntStatus.cloud(1,80.0,null,-1600.0,80,20,1);
  ok(s.cloud&&s.magnitudeOnly&&s.spreadMv<0&&s.displayAmps==20&&s.displayWatts==1600);
  ok(s.powerNumber(false).equals("1.60")&&s.powerLabel().equals("充电功率")&&s.currentLabel().equals("充电电流"));
  ok(s.direction().equals("云端充电中"));
  // 自报功率与 V×A 偏差超过 20% 时，按功率/电压反推电流。
  s=AntStatus.cloud(1,80.0,10.0,1600.0,80,20,1);
  ok(s.displayAmps==20&&s.displayWatts==1600);
  // 没有自报功率时，用电压和带负号的充电电流计算正向充电功率。
  s=AntStatus.cloud(1,72.0,-12.0,null,80,20,1);
  ok(s.displayAmps==12&&s.displayWatts==864&&s.powerLabel().equals("充电功率"));
  // 非充电云端读数不强制取幅值，保留原始方向。
  s=AntStatus.cloud(1,80.0,-20.0,-1600.0,80,20,0);
  ok(!s.magnitudeOnly&&s.displayAmps==-20&&s.displayWatts==-1600);
 }
 public static void main(String[] args){
  magnitudeChecks();
  extraFrames();rejectionChecks();
  pollChecks();
  ok(AntStatus.crc("123456789".getBytes(),0,9)==0x4b37);
  ok(AntStatus.crc(AntStatus.query(),1,5)==0x5518);
  byte[] b=test(3,-120);AntStatus x=AntStatus.decode(b,5000);
  ok(x!=null&&x.percent==72&&x.volts==72&&x.amps==12&&x.watts==864&&x.temperature==23);
  ok(x.fresh(10999)&&!x.fresh(11000)&&!x.fresh(4999));
  ok(AntStatus.decode(test(2,50),1).watts==-360);
  ok(Double.isNaN(AntStatus.decode(test(1,7),1).watts));
  AntStatus unknown=AntStatus.decode(test(4,30),1);
  ok(Double.isNaN(unknown.amps)&&Double.isNaN(unknown.watts)&&unknown.direction().equals("方向未知"));
  ok(AntStatus.decode(test(1,0),1).watts==0);
  ok(AntStatus.decode(null,1)==null);
  for(int cut=1;cut<200;cut++){
   AntStatus.Stream stream=new AntStatus.Stream();
   ok(stream.accept(Arrays.copyOf(b,cut),1)==null);
   ok(stream.accept(Arrays.copyOfRange(b,cut,200),2)!=null);
  }
  byte[] bad=b.clone();bad[90]^=1;ok(AntStatus.decode(bad,1)==null);
  for(int pos:new int[]{0,2,3,5,7,8,9,86,198}){
   bad=b.clone();bad[pos]=(byte)254;seal(bad);ok(AntStatus.decode(bad,1)==null);
  }
  AntStatus.Stream stream=new AntStatus.Stream();
  stream.accept(Arrays.copyOf(b,90),100);ok(stream.accept(Arrays.copyOfRange(b,90,200),4000)==null);
  ok(stream.accept(b,4001)!=null);
  stream.accept(Arrays.copyOf(b,90),5000);stream.reset();
  ok(stream.accept(Arrays.copyOfRange(b,90,200),5100)==null);
  System.out.println(checks+" ANT synthetic frame checks passed");
 }
}
