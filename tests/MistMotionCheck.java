package local.roaddeck;

public final class MistMotionCheck {
    public static void main(String[] args){
        for(int speed:new int[]{-1,0,1,50,180}){
            assert MistMotion.flow(Double.NaN,speed)==MistMotion.Flow.SPEED;
            assert MistMotion.flow(Double.POSITIVE_INFINITY,speed)==MistMotion.Flow.SPEED;
            assert MistMotion.flow(-230,speed)==(speed>0?MistMotion.Flow.RETURN:MistMotion.Flow.INPUT);
            assert MistMotion.flow(0,speed)==MistMotion.Flow.IDLE;
            assert MistMotion.flow(230,speed)==MistMotion.Flow.OUTPUT;
            assert MistMotion.bars(Double.NaN,speed,41)==Math.round(41*RideWindow.fraction(speed));
            for(double w:new double[]{0,.01,800,9999,Double.MAX_VALUE}){
                int n=MistMotion.bars(w,speed,34);
                assert n>=0&&n<=34&&(n==0)==(w==0);
                assert n==MistMotion.bars(-w,speed,34);
            }
        }
        for(int ms=0;ms<1600;ms++){
            float forward=MistMotion.phase(ms,MistMotion.Flow.OUTPUT);
            assert forward==MistMotion.phase(ms+1600,MistMotion.Flow.OUTPUT);
            assert forward+MistMotion.phase(ms,MistMotion.Flow.RETURN)==1;
        }
        for(int hz:new int[]{60,90,120}){
            for(int speed:new int[]{5,20,40,70,160}){
                MistMotion m=new MistMotion();
                int prev=0,changes=0,peak=0;
                for(int i=0;i<=12*hz;i++){
                    int t=i*1000/hz,pose=m.frame(t,speed,true);
                    assert pose>=0&&pose<=MistMotion.LAST;
                    assert Math.abs(pose-prev)<=1&&m.frame(t,speed,true)==pose;
                    assert m.delay(t)>0&&m.delay(t)<=42;
                    if(t>8000){
                        assert pose>=99; // don't replay the turn while cruising
                        if(pose!=prev)changes++;
                    }
                    peak=Math.max(peak,pose);prev=pose;
                }
                assert peak==MistMotion.LAST&&changes>50;
                assert Math.abs(m.frame(13000,0,true)-prev)<=2;
                m.frame(14000,0,true);
                assert m.active();
                m.frame(14100,10,true);
                boolean blended=false;
                for(int t=14200;t<23000;t+=16){
                    int pose=m.frame(t,0,true);
                    if(t<15700)assert pose>=99;
                    if(m.restOpacity()>0){
                        assert pose>=99&&m.restOpacity()<=1;
                        blended=true;
                    }
                }
                assert blended&&m.restOpacity()==0;
                assert !m.active()&&m.frame(23000,-1,true)==0;
                assert m.frame(23100,80,false)==0&&!m.active();
                assert m.frame(24000,0,true)==0;
                // Re-enable with the same speed, without another reading.
                m.frame(24100,speed,true);
                assert m.frame(24160,speed,true)>0;
                assert m.frame(24200,speed,false)==0&&!m.active();
                m.frame(24300,speed,true);
                assert m.frame(24360,speed,true)>0;
            }
        }
        MistMotion m=new MistMotion();
        for(int t=0;t<5000;t+=10)assert m.frame(t,4,true)==0;
        assert !m.active();
        for(int t=5000;t<6000;t+=10)m.frame(t,5,true);
        assert m.active()&&m.frame(6000,0,false)==0&&!m.active();
        assert m.frame(6100,0,true)==0;
        System.out.println("MIST: departure, sustained motion, stop, dropped frames and reduced motion passed");
    }
}
