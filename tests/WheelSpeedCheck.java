package local.roaddeck;

public final class WheelSpeedCheck {
    private static final WheelSpeed DIRECT=new WheelSpeed(1,1500,1,1);
    private static void calibration(){
        WheelSpeed.Calibration c=new WheelSpeed.Calibration();
        for(int i=1;i<=8;i++){
            long now=i*1000;
            c.observe(DIRECT,now,now-50,10.2f,5,.4f,now-100,400);
            c.observe(DIRECT,now,now-50,10.2f,5,.4f,now-100,400);
            if(i<8)assert c.suggested==0;
        }
        assert c.suggested==1530&&DIRECT.mm==1500;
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
        assert c.suggested==1500;
        c=new WheelSpeed.Calibration();
        for(int i=1;i<=20;i++){
            long now=i*1000;
            c.observe(DIRECT,now,now,i%2==0?10:12,5,.5f,now,i%2==0?400:480);
        }
        assert c.suggested==0;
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
        calibration();
        System.out.println("Wheel speed: tires, ratio, RPM/eRPM, expiry, GPS precedence and paired calibration passed");
    }
}
