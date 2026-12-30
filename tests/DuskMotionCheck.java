package local.roaddeck;

public final class DuskMotionCheck {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        DuskMotion m=new DuskMotion();
        check(Palette.DUSK==9&&Palette.resolve(9)==9);
        check(Palette.LABELS.length==Palette.COLORS.length);
        for(int id:Palette.available()){
            Palette theme=new Palette(id,0,false,false);
            check(theme.nightMap()==(id==Palette.DUSK||id==Palette.THUNDER));
            check(new Palette(id,0,true,false).nightMap());
            check(theme.base!=0&&theme.muted!=0&&theme.panel!=0);
        }
        check(m.enter(1000,true,0)==0&&m.enter(1600,true,0)>.5f);
        check(m.enter(1650,true,4)==1&&m.enter(1750,true,0)==1);
        m.next(2000,true);check(m.split(2155,true)==.5f);
        m.next(2155,true);check(m.page==2&&m.split(2155,true)==.5f);
        m.next(2465,true);check(m.split(2775,true)==0);
        m.reset();check(m.page==0&&m.enter(1,false,-1)==1);
        check(m.enter(2,true,0)==1);
        AntStatus charge=AntStatus.decode(AntStatusCheck.test(2,30),3000);
        AntStatus drain=AntStatus.decode(AntStatusCheck.test(3,30),3250);
        check(DuskMotion.recovery(15,charge,3000));
        check(!DuskMotion.recovery(0,charge,3000)&&!DuskMotion.recovery(-1,charge,3000));
        check(!DuskMotion.recovery(30,drain,3250)&&!DuskMotion.recovery(40,charge,3001+AntStatus.TTL));
        check(!DuskMotion.recovery(20,null,5000));
        m.record(charge,3000);m.record(drain,3250);
        check(m.value(3250,0)>0&&m.value(3250,1)<0);
        check(Float.isNaN(m.value(3250,2))&&Float.isNaN(m.value(13500,0)));
        m.record(null,3500);check(Float.isNaN(m.value(3500,1)));
        System.out.println("Dusk: preset, animation gates, interrupted panels, signed BLE direction, gaps and expiry passed");
    }
}
