package local.roaddeck;

import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Display-only conversion. Input is the RPM delivered by the protocol decoder. */
final class WheelSpeed {
    static final int GPS=0,MOTOR=1,AUTO=2,DEVICE=3;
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
        this.mode=mode==DEVICE?DEVICE:(mode==MOTOR||mode==AUTO)&&valid()?mode:GPS;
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
        if(!valid()||rpm<0||rpm>=65535||rpm>20000*poles)return -1;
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
        double value=speed(rpm);
        if(value<0||!(gpsKmh>=14.4&&gpsKmh<=126)||skew< -1200||skew>1200)return Double.NaN;
        return (value/gpsKmh-1)*100;
    }
    int display(int gps,int rpm,long age,long lifetime){
        if(mode==GPS||(mode==AUTO&&gps>=0)||age<0||age>=lifetime)return -1;
        return estimate(rpm);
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
