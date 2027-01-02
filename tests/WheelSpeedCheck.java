package local.roaddeck;

public final class WheelSpeedCheck {
    private static final WheelSpeed DIRECT=new WheelSpeed(1,1500,1,1);
    private static void block(WheelSpeed.Learning l,int start,float mps,int rpm){
        for(int i=0;i<5;i++){
            long t=(start+i)*1000L;
            l.observe(t,t-50,mps,6,.3f,t-100,rpm);
            l.observe(t,t-50,mps,6,.3f,t-100,rpm);
        }
    }
    private static void learning(){
        WheelSpeed smart=WheelSpeed.OFF.withMode(WheelSpeed.LEARN);
        assert smart.mode==WheelSpeed.LEARN&&!smart.valid();
        assert DIRECT.withMode(WheelSpeed.LEARN).display(30,400,100,3000)==-1;
        assert DIRECT.withMode(WheelSpeed.LEARN).withMode(WheelSpeed.MOTOR).estimate(400)==36;
        for(float bad:new float[]{0,-1,Float.NaN,Float.POSITIVE_INFINITY,2})assert !new WheelSpeed.Learning(bad).ready();
        WheelSpeed.Learning l=new WheelSpeed.Learning(0);
        for(int i=1;i<=21;i+=5)block(l,i,5,360);
        assert !l.ready()&&l.display(360,0,3000)==-1; // one range cannot validate a ratio
        block(l,26,10,720);
        assert l.ready()&&l.display(600,2999,3000)==30;
        assert l.display(0,0,3000)==0&&l.display(600,3000,3000)==-1;
        assert l.display(600,-1,3000)==-1&&l.display(600,6999,7000)==30;
        for(int bad:new int[]{-1,65535,10000})assert l.display(bad,0,3000)==-1;
        l=new WheelSpeed.Learning(l.factor());
        assert l.display(900,0,3000)==45;
        float original=l.factor();
        block(l,31,5.1f,360);block(l,36,10.2f,720);block(l,41,5.1f,360);
        assert l.factor()>original&&l.factor()<=original*1.00501;
        block(l,46,10,1200);assert !l.ready()&&l.pending(); // large repeated disagreement -> GPS
        l=new WheelSpeed.Learning(l.factor(),l.pending());
        assert l.pending()&&l.display(1200,0,3000)==-1;
        l.observe(50500,50500,10,40,.3f,50500,720);
        assert l.pending();
        block(l,51,10,720);assert l.ready()&&!l.pending();
        block(l,56,5,600);block(l,61,10,1200);block(l,66,5,600);
        assert !l.ready()&&!l.pending()&&l.factor()==0; // never jump directly to a different scale
        // A transient at the start of each group cannot impersonate two speed ranges.
        l=new WheelSpeed.Learning(0);
        for(int i=0;i<15;i++){
            long t=(i+1)*1000L;
            float mps=i%5==0?(i<10?28.8f:31.2f):30;
            l.observe(t,t,mps,4,.3f,t,Math.round(mps*72));
        }
        assert !l.ready();
        block(l,16,10,720);assert l.ready();
        // A stop, signal loss or disconnect invalidates the partial group.
        l=new WheelSpeed.Learning(0);
        block(l,1,5,360);block(l,6,10,720);
        for(int i=11;i<=15;i++){
            long t=i*1000L;
            if(i==14)l.interrupt();
            l.observe(t,t,10,5,.3f,t,720);
        }
        assert !l.ready();
        block(l,16,10,720);assert l.ready();
        l=new WheelSpeed.Learning(0);
        for(int i=1;i<=50;i++){
            long t=i*1000L;int rpm=i<25?360:720;float speed=i<25?5:10;
            l.observe(t,t,speed,20,.2f,t,rpm);
            l.observe(t,t,speed,4,2,t,rpm);
            l.observe(t,t,speed,4,.2f,t-1100,rpm);
            l.observe(t,t,Float.NaN,4,.2f,t,rpm);
            l.observe(t,t,speed,4,.2f,t,0);
        }
        assert !l.ready();
        for(int i=51;i<90;i++){
            long t=i*1000L;
            l.observe(t,t,i%2==0?5:10,5,.2f,t,i%2==0?360:720);
        }
        assert !l.ready();
        block(l,91,5,360);block(l,96,10,720);block(l,101,5,900);
        assert !l.ready(); // slip or changed gearing
        l=new WheelSpeed.Learning(0);
        for(int i=1;i<=15;i++){
            long t=i*5000L;int multiple=i<=10?1:2;
            l.observe(t,t,5*multiple,5,.2f,t-300,12000*multiple);
        }
        assert l.ready()&&l.display(20000,0,3000)==30;
        System.out.println("GPS learning: speed ranges, unstable data, eRPM, fallback, bounded updates and restart passed");
    }
    private static void calibration(){
        WheelSpeed.Calibration c=new WheelSpeed.Calibration();
        for(int i=1;i<=8;i++){
            long now=i*1000;
            c.observe(DIRECT,now,now-50,10.2f,5,.4f,now-100,400);
            c.observe(DIRECT,now,now-50,10.2f,5,.4f,now-100,400);
            if(i<8)assert c.suggested==0;
        }
        assert c.suggested==1020&&c.progress()==8&&DIRECT.mm==1500;
        c=new WheelSpeed.Calibration();
        for(int i=1;i<=30;i++){
            long now=i*1000+5000;
            c.observe(DIRECT,now,now,10,5,.5f,now-2000,400);
            c.observe(DIRECT,now,now,10,20,.5f,now,400);
            c.observe(DIRECT,now,now,10,5,2,now,400);
            c.observe(DIRECT,now,now,10,5,.5f,now,100);
            c.observe(DIRECT,now,now,10,5,.5f,now,0);
            c.observe(DIRECT,now,now,10,5,.5f,now,400);
            assert c.suggested==0;
        }
        c=new WheelSpeed.Calibration();
        WheelSpeed geared=new WheelSpeed(2,1500,2,12);
        for(int i=1;i<=8;i++){
            long now=i*5000;
            c.observe(geared,now,now,10,5,.5f,now,9600);
        }
        assert c.suggested==1000;
        c=new WheelSpeed.Calibration();
        for(int i=1;i<=20;i++){
            long now=i*1000;
            c.observe(DIRECT,now,now,i%2==0?10:12,5,.5f,now,i%2==0?400:480);
        }
        assert c.suggested==0;
    }
    private static void corrections(){
        assert WheelSpeed.parseCorrection(" 91,7 ")==917;
        assert WheelSpeed.parseCorrection("100")==1000;
        assert WheelSpeed.parseCorrection("85.0")==850&&WheelSpeed.parseCorrection("115")==1150;
        for(String s:new String[]{"","0","1e2","NaN","-90","84.9","115.1","100.01","∞"})
            assert WheelSpeed.parseCorrection(s)==0;
        for(int scale:new int[]{850,917,1000,1100,1150}){
            WheelSpeed w=DIRECT.corrected(scale);
            assert w.mm==1500&&w.ratio==1&&w.poles==1&&w.correction==scale;
            assert w.estimate(400)==Math.round(36*scale/1000.0);
            assert w.estimate(0)==0&&w.estimate(-1)==-1;
            assert w.withMode(0).withMode(1).estimate(400)==w.estimate(400);
        }
        assert DIRECT.corrected(1151).mode==0&&DIRECT.corrected(849).mode==0;
        assert DIRECT.corrected(1150).estimate(3000)==-1;
        assert DIRECT.corrected(917).estimate(400)==33;
        assert Math.abs(DIRECT.errorPercent(400,33,0)-9.090909)<.0001;
        assert DIRECT.errorPercent(400,40,-1200)<0;
        assert Double.isNaN(DIRECT.errorPercent(400,0,0));
        assert Double.isNaN(DIRECT.errorPercent(400,33,1201));
        assert Double.isNaN(DIRECT.errorPercent(-1,33,0));
        // Re-running calibration must not apply the previous correction twice.
        for(int scale:new int[]{900,1000,1100}){
            WheelSpeed w=DIRECT.corrected(scale);
            WheelSpeed.Calibration c=new WheelSpeed.Calibration();
            for(int i=1;i<=12;i++){
                long now=i*700;
                c.observe(w,now,now,33/3.6f,5,.2f,now-100,400);
                if(i<=9)assert c.suggested==0;
            }
            assert c.suggested==917&&w.corrected(c.suggested).estimate(400)==33;
            assert w.correction==scale&&w.mm==1500;
        }
        WheelSpeed.Calibration c=new WheelSpeed.Calibration();
        for(int i=1;i<=12;i++)c.observe(DIRECT,i*1000,i*1000,5,4,.2f,i*1000,400);
        assert c.progress()==0&&c.suggested==0&&c.status.contains("15%");
        for(int i=1;i<=12;i++)c.observe(DIRECT,13000+i,13000+i,10,4,.2f,13000,400);
        assert c.progress()==1;
        c.observe(DIRECT,15000,15000,10,4,.2f,0,-1);
        assert c.progress()==0;
    }
    private static void device(){
        for(int id=-1;id<=18;id++){
            boolean supported=id==1||id==5||id==6||id==7;
            assert WheelSpeed.deviceSpeed(id,509,2999)==(supported?51:-1);
            assert WheelSpeed.deviceSpeed(id,0,0)==(supported?0:-1);
            assert WheelSpeed.deviceSpeed(id,509,3000)==-1;
            assert WheelSpeed.deviceSpeed(id,509,-1)==-1;
            assert WheelSpeed.deviceSpeed(id,3001,0)==-1;
            assert WheelSpeed.deviceSpeed(id,Integer.MIN_VALUE,0)==-1;
        }
        assert WheelSpeed.OFF.withMode(3).display(23,400,0,3000)==-1;
        assert DIRECT.corrected(917).withMode(3).display(23,400,0,3000)==33;
        assert DIRECT.withMode(3).display(23,400,3000,3000)==-1;
    }
    public static void main(String[] args){
        assert WheelSpeed.circumference("90/90-12")==1466;
        assert WheelSpeed.circumference(" 120/70R12 ")==1485;
        assert WheelSpeed.circumference("1500")==1500;
        for(String bad:new String[]{"90/90","-1000","","1e3","90/90-00","10/70R12","90/999-12","9000000000"})
            assert WheelSpeed.circumference(bad)==0;
        assert DIRECT.display(23,400,2999,3000)==36;
        assert DIRECT.display(23,0,0,3000)==0;
        assert DIRECT.display(23,400,3000,3000)==-1;
        assert DIRECT.display(-1,400,-1,3000)==-1;
        assert DIRECT.display(-1,400,6999,7000)==36;
        assert DIRECT.display(-1,400,7000,7000)==-1;
        assert DIRECT.estimate(Integer.MIN_VALUE)==-1&&DIRECT.estimate(5000)==-1;
        assert new WheelSpeed(1,1500,3,1).estimate(1200)==36;
        assert new WheelSpeed(1,1500,1,30).estimate(12000)==36;
        assert new WheelSpeed(1,1500,1,30).estimate(65535)==-1;
        WheelSpeed auto=new WheelSpeed(2,1500,1,1);
        assert auto.display(0,400,0,3000)==-1&&auto.display(-1,400,0,3000)==36;
        for(WheelSpeed p:new WheelSpeed[]{WheelSpeed.OFF,new WheelSpeed(9,1500,1,1),
                new WheelSpeed(1,3001,1,1),new WheelSpeed(1,1500,Float.NaN,1),
                new WheelSpeed(1,1500,0,1),new WheelSpeed(1,1500,1,0),new WheelSpeed(1,1500,1,101)})
            assert p.mode==0&&p.display(-1,400,0,3000)==-1;
        calibration();corrections();device();learning();
        System.out.println("Wheel speed: RPM/eRPM, device speed, correction, expiry, GPS pairing and repeat calibration passed");
    }
}
