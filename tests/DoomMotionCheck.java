package local.roaddeck;

public final class DoomMotionCheck {
    private static void cruise(int speed,int hz){
        DoomMotion m=new DoomMotion();
        int prev=m.frame(0,speed,true),changes=0,lastChange=0,loops=0;
        for(int i=1;i<=10*hz;i++){
            int t=i*1000/hz,frame=m.frame(t,speed,true);
            assert frame>=0&&frame<=DoomMotion.LAST;
            assert m.frame(t,speed,true)==frame;
            assert m.active()&&m.delay(t)>0&&m.delay(t)<=42;
            if(frame<prev){
                assert prev==DoomMotion.LAST&&frame==DoomMotion.CRUISE;
                loops++;
            }else assert frame-prev<=1;
            if(t>6500)assert frame>=DoomMotion.CRUISE;
            if(prev!=frame){changes++;lastChange=t;}
            assert t-lastChange<=110:"stalled at "+speed+" km/h";
            prev=frame;
        }
        assert loops>=3&&changes>=190&&changes<=240;
    }
    public static void main(String[] args){
        for(int hz:new int[]{60,90,120})
            for(int km=5;km<=75;km++)cruise(km,hz);
        DoomMotion m=new DoomMotion();
        for(int t=0;t<4000;t+=10){
            int idle=m.frame(t,t<2000?-1:4,true);
            assert idle>=0&&idle<=DoomMotion.IDLE;
        }
        for(int t=4000;t<12000;t+=10)m.frame(t,5,true);
        int prev=m.frame(12000,50,true);
        int late=m.frame(12500,70,true);
        assert (late-prev+19)%19==2;
        for(int t=13000;t<16900;t+=10){
            int km=t<14200?0:t<14300?5:2;
            int frame=m.frame(t,km,true);
            if(t<15800)assert frame>=DoomMotion.CRUISE&&m.restAlpha()==0;
            if(t>=15900&&t<16300)assert m.restAlpha()>0&&m.restAlpha()<255;
            if(t>16500)assert frame<=DoomMotion.IDLE&&m.restAlpha()==0;
        }
        // Long press drives the portrait with an absent GPS fix, then returns to idle.
        m.replay();
        for(int t=0;t<=6000;t+=10){
            int frame=m.frame(t,-1,true);
            if(t<=5000)assert frame==t*24/1000;
            if(t==6000)assert frame<=DoomMotion.IDLE&&m.restAlpha()==0;
        }
        m.replay();
        for(int t=0;t<=9000;t+=10){
            int frame=m.frame(t,t<3200?0:30,true);
            if(t>6000)assert frame>=DoomMotion.CRUISE&&m.restAlpha()==0;
        }
        assert m.frame(9010,88,false)==-1&&!m.active();
        assert m.frame(9020,0,true)==0;
        assert m.frame(0,0,true)==0;
        int strikes=0;
        prev=0;
        for(int t=0;t<=30000;t+=10){
            int speed=DoomMotion.previewSpeed(t),frame=m.frame(t,speed,true);
            assert speed>=0&&speed<=70;
            if(prev<70&&frame>=70)strikes++;
            if(t%15000==0)assert frame<=DoomMotion.IDLE;
            prev=frame;
        }
        assert strikes==2;
        System.out.println("Doom: 213 cruise runs, full strike, stop hysteresis, replay, motion gating and preview passed");
    }
}
