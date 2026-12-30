package local.roaddeck;

import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Display-only conversion. Input is the RPM delivered by the protocol decoder. */
final class WheelSpeed {
    static final int GPS=0,MOTOR=1,AUTO=2;
    static final WheelSpeed OFF=new WheelSpeed(GPS,0,1,1);
    private static final Pattern METRIC=Pattern.compile("(\\d{2,3})/(\\d{2,3})(?:-|[rR])(\\d{1,2})");
    final int mode,mm,poles;
    final float ratio;
    WheelSpeed(int mode,int mm,float ratio,int poles){
        this.mm=mm;this.ratio=ratio;this.poles=poles;
        this.mode=(mode==MOTOR||mode==AUTO)&&valid()?mode:GPS;
    }
    boolean valid(){
        return mm>=500&&mm<=3000&&ratio>=1&&ratio<=30&&poles>=1&&poles<=100;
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
    int estimate(int rpm){
        if(!valid()||rpm<0||rpm>=65535||rpm>20000*poles)return -1;
        double kmh=rpm*.00006*mm/(ratio*(double)poles);
        return kmh<=300?(int)Math.round(kmh):-1;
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
        void observe(WheelSpeed profile,long now,long fixTime,float mps,float accuracy,float speedError,
                     long rpmTime,int rpm){
            if(suggested!=0||profile.mode==GPS||fixTime<=last||rpmTime<=lastRpm)return;
            if(!(accuracy>0&&accuracy<=12&&speedError>=0&&speedError<=1.0f&&mps>=4&&mps<=35)
                ||fixTime>now||now-fixTime>1500||rpmTime>now||now-rpmTime>1500
                ||Math.abs(rpmTime-fixTime)>1200||profile.estimate(rpm)<=0){
                count=0;return;
            }
            double mm=mps*60000.0*profile.ratio*profile.poles/rpm;
            if(mm<500||mm>3000||Math.abs(mm-profile.mm)>profile.mm*.15){count=0;return;}
            if(count>0&&fixTime-last<650)return;
            if(count>0&&(fixTime-last>6500||Math.abs(mps-initialSpeed)>initialSpeed*.06||
                Math.abs(mm-samples[0])>samples[0]*.04))count=0;
            if(count==0){first=fixTime;initialSpeed=mps;}
            samples[count++]=mm;last=fixTime;lastRpm=rpmTime;
            if(count==samples.length){
                Arrays.sort(samples);
                if(last-first>=6000&&samples[7]-samples[0]<=samples[3]*.05)
                    suggested=(int)Math.round((samples[3]+samples[4])/2);
                count=0;
            }
        }
    }
}
