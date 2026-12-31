package local.roaddeck;

public final class ThunderMotionCheck {
    public static void main(String[] args) throws Exception {
        assert Palette.resolve(10)==Palette.THUNDER;
        assert new Palette(10,0,false,false).accent==0xffffcd5f;
        assert new Palette(4,0xff81bfff,false,false).accent==0xff81bfff;
        for(int mode=0;mode<3;mode++){
            DeckTiming.Dial live=DeckTiming.dial(true,false,true,1,true,mode);
            assert ThunderMotion.enabled(true,live)==(mode!=2);
            assert !ThunderMotion.enabled(false,live);
        }
        assert !ThunderMotion.enabled(true,DeckTiming.dial(true,true,true,1,true,0));
        assert !ThunderMotion.enabled(true,DeckTiming.dial(true,false,true,0,true,0));
        assert ThunderMotion.parked(0,false,false)&&ThunderMotion.parked(2,false,false);
        assert !ThunderMotion.parked(3,false,false)&&!ThunderMotion.parked(0,false,true);
        assert !ThunderMotion.parked(1,true,false);
        ThunderMotion m=new ThunderMotion();
        assert ThunderMotion.ticks(-1)==0&&ThunderMotion.ticks(0)==0;
        assert ThunderMotion.ticks(68)==35&&ThunderMotion.ticks(359)==61;
        m.read(0,0);m.read(68,1000);
        assert m.speed(1125,true)==34&&m.speed(1125,false)==68;
        m.read(12,1125);assert m.speed(1125,true)==34;
        m.read(-1,1150);assert m.speed(1150,true)==-1;
        assert ThunderMotion.percent("86 %")==86&&ThunderMotion.percent("—")==-1;
        assert ThunderMotion.percent("101 %")==-1&&ThunderMotion.percent("0 %")==0;
        for(int t=0;t<9000;t+=17){
            int a=ThunderMotion.light(t,68,true);
            assert a>=162&&a<=254;
            assert ThunderMotion.light(t,50,false)==208;
            if(t>=2200)assert ThunderMotion.light(t,-1,true)==208;
        }
        assert ThunderMotion.frame(-1,false)==-1;
        assert ThunderMotion.frame(5000,false)==-1;
        assert ThunderMotion.frame(5000,true)==0;
        assert ThunderMotion.frame(10000,true)==-1;
        assert ThunderMotion.previewLevel(4000)==0&&ThunderMotion.previewLevel(5000)==.5f;
        assert ThunderMotion.previewLevel(6000)==1&&ThunderMotion.previewLevel(10000)==1;
        assert ThunderMotion.previewSpeed(2500)==68&&ThunderMotion.previewSpeed(7500)==68;
        assert ThunderMotion.previewSpeed(0)==0&&ThunderMotion.previewSpeed(10000)==68;
        assert ThunderMotion.previewSpeed(8900)==108;
        for(int t=0;t<5000;t++){
            int frame=ThunderMotion.frame(t,false);
            assert frame==ThunderMotion.frame(t+5000,true);
            long next=t+ThunderMotion.delay(t);
            assert next>t&&next-t<=42;
            assert ThunderMotion.frame(next-1,false)==frame;
            assert ThunderMotion.frame(next,false)==(frame==ThunderMotion.LAST?-1:frame+1);
        }
        assert ThunderMotion.rulerX(-1)==386&&ThunderMotion.rulerX(180)==980;
        assert ThunderMotion.rulerY(386)==430&&ThunderMotion.rulerY(980)>390;
        for(int i=1;i<=120;i++){
            float x=ThunderMotion.rulerX(i),previous=ThunderMotion.rulerX(i-1);
            assert x>previous&&ThunderMotion.rulerY(x)<=ThunderMotion.rulerY(previous);
        }
        // The source edition draws its own frames. Check the complete 5-second timeline.
        boolean[] seen=new boolean[ThunderMotion.LAST+1];
        for(int t=0;t<5000;t++)seen[ThunderMotion.frame(t,false)]=true;
        for(boolean frame:seen)assert frame;
        System.out.println("Thunder speed, ruler, power, dual preview and 24 fps timing passed");
    }
}
