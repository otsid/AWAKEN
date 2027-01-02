package local.roaddeck;

import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Display-only conversion. Input is the RPM delivered by the protocol decoder. */
final class WheelSpeed {
    static final int GPS=0,MOTOR=1,AUTO=2,DEVICE=3,LEARN=4;
    static final int NEUTRAL=1000,MIN=850,MAX=1150; // tenths of a percent
    static final WheelSpeed OFF=new WheelSpeed(GPS,0,1,1);
    private static final Pattern METRIC=Pattern.compile("(\\d{2,3})/(\\d{2,3})(?:-|[rR])(\\d{1,2})");
    final int mode,mm,poles,correction;
    final float ratio;
    WheelSpeed(int mode,int mm,float ratio,int poles){
        this(mode,mm,ratio,poles,NEUTRAL);
    }
    WheelSpeed(int mode,int mm,float ratio,int poles,int correction){
        this.mm=mm;this.ratio=ratio;this.poles=poles;
        this.correction=correction;
        this.mode=mode==DEVICE||mode==LEARN?mode:(mode==MOTOR||mode==AUTO)&&valid()?mode:GPS;
    }
    WheelSpeed withMode(int selected){
        return new WheelSpeed(selected,mm,ratio,poles,correction);
    }
    WheelSpeed corrected(int value){
        return new WheelSpeed(mode,mm,ratio,poles,value);
    }
    static int parseCorrection(String text){
        String s=text.trim().replace(',','.');
        if(!s.matches("[0-9]{1,3}(?:\\.[0-9])?"))return 0;
        int value=(int)Math.round(Double.parseDouble(s)*10);
        return value>=MIN&&value<=MAX?value:0;
    }
    boolean valid(){
        return mm>=500&&mm<=3000&&ratio>=1&&ratio<=30&&poles>=1&&poles<=100
            &&correction>=MIN&&correction<=MAX;
    }
    static int circumference(String input){
        String s=input.trim();
        Matcher m=METRIC.matcher(s);
        if(m.matches()){
            int width=Integer.parseInt(m.group(1)),aspect=Integer.parseInt(m.group(2)),rim=Integer.parseInt(m.group(3));
            if(width<40||width>350||aspect<20||aspect>100||rim<5||rim>30)return 0;
            return (int)Math.round(Math.PI*(rim*25.4+2*width*aspect/100.0));
        }
        return s.matches("[0-9]{3,4}")?Integer.parseInt(s):0;
    }
    private double base(int rpm){
        if(mode==LEARN||!valid()||rpm<0||rpm>=65535||rpm>20000*poles)return -1;
        return rpm*.00006*mm/(ratio*(double)poles);
    }
    double speed(int rpm){
        double kmh=base(rpm)*correction/NEUTRAL;
        return kmh>=0&&kmh<=300?kmh:-1;
    }
    int estimate(int rpm){return (int)Math.round(speed(rpm));}
    // Datai supplies speed in the RTD page. The other three decoders only produce
    // speed after receiving the device's own parameters. Never use default tires.
    static boolean hasDeviceSpeed(int id){return id==1||id==5||id==6||id==7;}
    static int deviceSpeed(int id,int deci,long age){
        if(!hasDeviceSpeed(id)||age<0||age>=3000||deci<0||deci>3000)return -1;
        return (deci+5)/10;
    }
    double errorPercent(int rpm,double gpsKmh,long skew){
        return deviation(speed(rpm),gpsKmh,skew);
    }
    static double deviation(double value,double gpsKmh,long skew){
        if(value<0||!(gpsKmh>=14.4&&gpsKmh<=126)||skew< -1200||skew>1200)return Double.NaN;
        return (value/gpsKmh-1)*100;
    }
    int display(int gps,int rpm,long age,long lifetime){
        if(mode==GPS||(mode==AUTO&&gps>=0)||age<0||age>=lifetime)return -1;
        return estimate(rpm);
    }

    /** Learns km/h per reported revolution/minute, independent of manual wheel geometry.
     * Only the scale and a pending recheck flag survive restart. No coordinates are needed. */
    static final class Learning {
        private final double[] block=new double[5];
        private final float[] velocities=new float[block.length];
        private int count,groups,disagreements;
        private long first,last,lastRpm;
        private double initial,lowSpeed,highSpeed,lowScale,highScale;
        private float scale;
        Learning(float saved){this(saved,false);}
        Learning(float saved,boolean pending){
            if(plausible(saved)){
                scale=saved;
                if(pending)disagreements=3;
            }
        }
        private static boolean plausible(double factor){
            // Includes geared motors and electrical RPM. Reject near-zero and impossible ratios.
            return factor>=.0002&&factor<=.21;
        }
        float factor(){return scale;}
        boolean pending(){return scale>0&&disagreements>=3;}
        boolean ready(){return scale>0&&!pending();}
        String status(){
            if(ready())return "已学习 · 每 1000 rpm 约 "+String.format(java.util.Locale.ROOT,"%.2f",scale*1000)+" km/h";
            if(scale>0)return "转速偏差过大 · 已回退 GPS，等待复核";
            if(groups==2&&highSpeed-lowSpeed<1.5)return "已采集 2 组 · 等待另一速度区间";
            return "学习中 · 稳定路段 "+groups+"/3 · 当前采样 "+count+"/5";
        }
        double speed(int rpm){
            if(!ready()||rpm<0||rpm>=65535)return -1;
            double kmh=rpm*(double)scale;
            return kmh<=300?kmh:-1;
        }
        int display(int rpm,long age,long lifetime){
            return age<0||age>=lifetime?-1:(int)Math.round(speed(rpm));
        }
        void interrupt(){count=0;}
        void observe(long now,long time,float mps,float accuracy,float error,long rpmTime,int rpm){
            if(rpmTime<=0||rpm<0){interrupt();return;}
            if(time<=last||rpmTime<=lastRpm)return;
            if(!(mps>=4&&mps<=35&&accuracy>0&&accuracy<=12&&error>=0&&error<=Math.min(1,mps*.10))
                ||time>now||now-time>1500||rpmTime>now||now-rpmTime>1500||Math.abs(time-rpmTime)>1000
                ||rpm>=65535){interrupt();return;}
            if(time-last<650)return;
            if(time-last>6500){interrupt();if(disagreements<3)disagreements=0;}
            if(time-last>300000)groups=0;
            last=time;lastRpm=rpmTime;
            // Repeated large discrepancies suppress wheel display even before recalibration.
            if(scale>0){
                double delta=Math.abs(rpm*(double)scale-mps*3.6);
                if(delta>Math.max(5,mps*3.6*.18))disagreements=Math.min(3,disagreements+1);
                else if(disagreements<3)disagreements=0;
            }
            if(rpm==0){interrupt();return;}
            double ratio=mps*3.6/rpm;
            if(!plausible(ratio)){interrupt();return;}
            if(count>0&&(Math.abs(mps-initial)>.06*initial||Math.abs(ratio-block[0])>.04*block[0]))interrupt();
            if(count==0){first=time;initial=mps;}
            if(count==block.length-1&&time-first<3000)return;
            velocities[count]=mps;
            block[count++]=ratio;
            if(count<block.length)return;
            count=0;
            Arrays.sort(block);
            Arrays.sort(velocities);
            if(block[4]-block[0]<=.05*block[2]&&velocities[4]-velocities[0]<=.06*velocities[2])
                accept(velocities[2],block[2]);
        }
        private void accept(double velocity,double ratio){
            if(scale>0&&Math.abs(ratio-scale)<=.04*scale)disagreements=0;
            if(groups>0&&(Math.abs(ratio-lowScale)>.04*lowScale||Math.abs(ratio-highScale)>.04*highScale))groups=0;
            if(groups==0){
                lowSpeed=highSpeed=velocity;lowScale=highScale=ratio;groups=1;return;
            }
            if(groups==2&&Math.max(highSpeed,velocity)-Math.min(lowSpeed,velocity)>=1.5){
                double median=lowScale+highScale+ratio-Math.min(ratio,Math.min(lowScale,highScale))
                    -Math.max(ratio,Math.max(lowScale,highScale));
                groups=0;
                // Never make a large jump from a saved profile. Require a fresh learning cycle.
                if(scale>0&&Math.abs(median-scale)>.10*scale){scale=0;disagreements=0;return;}
                if(scale==0)scale=(float)median;
                else if(Math.abs(median-scale)>.002*scale){
                    double step=Math.max(-.005*scale,Math.min(.005*scale,(median-scale)*.25));
                    scale=(float)(scale+step);
                }
                disagreements=0;return;
            }
            // Keep both ends of the observed speed range during long constant-speed runs.
            if(velocity<=lowSpeed){lowSpeed=velocity;lowScale=ratio;}
            else if(velocity>=highSpeed){highSpeed=velocity;highScale=ratio;}
            groups=2;
        }
    }

    // No coordinates. Only distinct, contemporaneous GNSS and RPM pairs.
    static final class Calibration {
        private final double[] samples=new double[8];
        private int count;
        private long first,last,lastRpm;
        private double initialSpeed;
        int suggested;
        String status="等待稳定的 GPS 和转速";
        int progress(){return suggested>0?samples.length:count;}
        private void reset(String why){count=0;status=why;}
        void observe(WheelSpeed profile,long now,long fixTime,float mps,float accuracy,float speedError,
                     long rpmTime,int rpm){
            if(suggested!=0||profile.mode==GPS||!profile.valid()||fixTime<=last)return;
            if(rpmTime<=0||rpm<0){reset("等待有效转速");return;}
            if(rpmTime<=lastRpm)return;
            if(!(accuracy>0&&accuracy<=12&&speedError>=0&&speedError<=1.0f&&mps>=4&&mps<=35)
                ||fixTime>now||now-fixTime>1500||rpmTime>now||now-rpmTime>1500
                ||Math.abs(rpmTime-fixTime)>1200||profile.estimate(rpm)<=0){
                reset("等待稳定的 GPS 和转速");return;
            }
            // Use the uncorrected speed, never compound a previously saved correction.
            double factor=mps*3.6*NEUTRAL/profile.base(rpm);
            if(factor<MIN-.0001||factor>MAX+.0001){
                reset("所需修正超过 15%，请核对轮周、减速比和电转速");return;
            }
            if(count>0&&fixTime-last<650)return;
            if(count>0&&(fixTime-last>6500||Math.abs(mps-initialSpeed)>initialSpeed*.06||
                Math.abs(factor-samples[0])>samples[0]*.04))count=0;
            if(count==0){first=fixTime;initialSpeed=mps;}
            // A high-rate receiver may deliver eight samples in under six seconds.
            if(count==samples.length-1&&fixTime-first<6000)return;
            samples[count++]=factor;last=fixTime;lastRpm=rpmTime;
            status="正在采样，保持平稳行驶";
            if(count==samples.length){
                Arrays.sort(samples);
                if(samples[7]-samples[0]<=samples[3]*.05)
                    suggested=(int)Math.round((samples[3]+samples[4])/2);
                else reset("波动较大，重新采样");
            }
        }
    }
}
