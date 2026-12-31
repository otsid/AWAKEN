package local.roaddeck;

import static local.roaddeck.LightwingMotion.*;

public final class LightwingMotionCheck {
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args) throws Exception{
        check(Palette.resolve(11)==Palette.WING&&Palette.COLORS[11]==0xff57dce6);
        check("SU7座舱".equals(Palette.NAMES[Palette.WING])&&"SU7".equals(Palette.TAGS[Palette.WING]));
        for(int mode=0;mode<3;mode++)for(int style=0;style<3;style++){
            for(int flags=0;flags<16;flags++){
                boolean master=(flags&1)!=0,low=(flags&2)!=0,theme=(flags&4)!=0,casting=(flags&8)!=0;
                DeckTiming.Dial effects=DeckTiming.dial(master,low,theme,style,casting,mode);
                boolean active=master&&!low&&theme&&style!=0&&(!casting||mode!=2);
                check((effects!=DeckTiming.Dial.OFF)==active);
                for(int speed:new int[]{-1,0,46}){
                    check(continuous(true,effects,0,true,speed)==active);
                    check(continuous(true,effects,0,false,speed)==(active&&speed>0));
                    check(!continuous(false,effects,0,true,speed));
                    check(!continuous(true,effects,1,true,speed));
                }
                check((effects==DeckTiming.Dial.SMART)==(active&&casting&&mode==0));
            }
        }
        DeckTiming.Dial smart=DeckTiming.dial(true,false,true,1,true,0);
        check(activeDial(true,smart,0)&&!activeDial(false,smart,0));
        check(!activeDial(true,DeckTiming.Dial.OFF,0));
        check(!activeDial(true,smart,1));
        for(long now:new long[]{0,1600,3200,4800,6399,123456789012L}){
            float a=wavePhase(now);
            check(a>=0&&a<2*Math.PI&&a==wavePhase(now+6400));
            check(a!=wavePhase(now+16)&&a!=wavePhase(now+33));
        }
        LightwingMotion slow=new LightwingMotion();
        for(int km=0;km<=4;km++){
            long t=km*1000;
            for(int ms=0;ms<1000;ms+=40){
                slow.drive(km,Double.NaN,t+ms,smart!=DeckTiming.Dial.OFF);
                float phase=slow.phase;
                slow.drive(km,Double.NaN,t+ms,smart!=DeckTiming.Dial.OFF);
                check(slow.phase==phase);
                if(km==0)check(!slow.settling()&&slow.thrust==0);
                else if(ms==160)check(slow.thrust>.35f&&slow.phase>0);
            }
        }
        slow.drive(4,Double.NaN,5600,true);
        check(slow.thrust==0&&!slow.settling());
        for(int step:new int[]{8,16,33,50}){
            LightwingMotion drive=new LightwingMotion();
            drive.drive(0,Double.NaN,0,true);
            drive.drive(8,Double.NaN,1000,true);
            check(drive.thrust==0&&drive.settling());
            for(int t=step;t<1000;t+=step){
                drive.drive(8,Double.NaN,1000+t,true);
                float f=drive.thrust,phase=drive.phase;
                // Drawing the same sample for the panel must not advance the trail twice.
                drive.drive(8,Double.NaN,1000+t,true);
                check(f==drive.thrust&&phase==drive.phase&&phase>=0&&phase<1);
                if(t>=150&&t<=840)check(f==1);
            }
            check(drive.thrust>.8f);
            drive.drive(15,3400,2000,true);
            drive.drive(15,3400,2150,true);
            check(drive.thrust==1);
            drive.drive(15,4800,3500,true);
            check(drive.thrust==0&&!drive.settling());
            drive.drive(24,4800,3600,true);drive.drive(24,4800,3750,true);
            check(drive.thrust==1);
            drive.drive(23,-550,3800,true);
            check(drive.thrust==0&&!drive.settling());
            drive.drive(50,4000,3900,false);
            drive.drive(65,4000,4000,true);
            check(!drive.settling());
            drive.drive(80,4000,6500,true);
            check(!drive.settling());
            drive.drive(82,4000,6600,true);drive.drive(82,4000,6750,true);
            check(drive.thrust>0&&drive.thrust<1);
            drive.drive(81,0,6800,true);drive.drive(81,0,7000,true);
            check(drive.thrust==0&&!drive.settling());
            drive.drive(-1,0,7100,true);drive.drive(99,0,7200,true);
            check(!drive.settling());
        }
        check(power(0)==.66f&&power(-2000)==1&&power(5000)==0&&power(Double.NaN)==.66f);
        AntStatus in=AntStatus.decode(AntStatusCheck.test(2,30),3000);
        AntStatus out=AntStatus.decode(AntStatusCheck.test(3,30),3000);
        check(signedPower(in,3200)<0&&signedPower(out,3200)>0);
        check(Double.isNaN(signedPower(in,3000+AntStatus.TTL)));
        check(Double.isNaN(signedPower(AntStatus.external(3000,50,72000,100),3100)));
        check(Double.isNaN(signedPower(null,0)));
        LightwingMotion m=new LightwingMotion();
        m.update(9,1,true);m.update(10,21,true);
        check(m.roll==0&&m.previous==9&&m.settling());
        check(m.digitOffset(180)>0&&m.digitOffset(180)<7);
        m.update(10,101,true);check(m.roll>.5&&m.ruler>9&&m.ruler<10);
        m.update(10,201,true);check(m.roll==1);
        m.update(99,240,false);check(m.ruler==99&&!m.settling());
        m.update(-1,300,true);check(m.ruler==-1&&!m.settling());
        m.update(100,310,true);check(m.ruler==100);
        m.update(0,1200,true);check(m.target==0&&m.roll==0&&m.settling());
        m.update(0,1216,true);check(m.roll>0&&m.roll<1&&m.ruler<100);
        m.update(0,2000,true);check(m.ruler==0&&!m.settling());
        m.update(1,4000,true);check(m.previous==0&&m.roll==0);
        m.update(1,4190,true);check(m.roll==1);
        m.update(0,5000,false);check(m.target==0&&m.roll==1);
        m.update(1,5050,true);m.update(1,5066,true);
        m.update(2,5900,true);check(m.previous==1&&m.ruler==1&&m.roll==0);
        for(int i=1;i<=100;i++){
            m.update(2+i,5900+100*i,true);
            m.update(2+i,5916+100*i,true);
            check(m.ruler<=m.target&&m.ruler>=m.target-2&&m.roll>0&&m.roll<1);
            check(m.digitOffset(180)==0);
        }
        m.update(102,16500,true);check(!m.settling()&&m.ruler==102);
        int[] pages={0,1,2,12,4,5};
        for(int i=0;i<6;i++)check(selectedTab(pages[i])==i);
        check(selectedTab(10)==5);
        check(cameraInset(3168,160,60)==0&&cameraInset(3168,0,60)==0);
        for(int w:new int[]{1280,1920,2400,3168}){
            for(int edge:new int[]{44,60})for(int safe=0;safe<=w/10;safe++){
                int inset=cameraInset(w,safe,edge);
                check(inset>=0&&inset<=safe&&inset+(w-inset)*edge/1024>=safe);
            }
        }
        for(int[] size:new int[][]{{3168,1440},{2400,1080},{1920,1080},{1024,600},{1024,488},{1024,480},{1280,960}}){
            Viewport v=new Viewport();
            int w=size[0],h=size[1];
            v.fit(w,h);
            check(v.px(0)==0&&v.px(1024)==w&&v.py(600)==h&&v.py(0)==0);
            for(int i=0;i<6;i++){
                float u=focusScale(w,h);
                int cx=v.px(tab(i)),cy=v.py(MID);
                check(cy-(FOCUS_Y+3)*u>v.py(DOCK)&&cy+(FOCUS_Y+3)*u<h);
                check(cx-FOCUS_X*u>v.px(tab(i)-31)&&cx+FOCUS_X*u<v.px(tab(i)+31));
            }
            float f=aspect(w,h);
            for(int km:new int[]{-1,0,9,10,46,99,100,199}){
                check(speedLeft(km,f)>=54&&unitLeft(km,f)>speedLeft(km,f)+speedSpan(km,f));
                check(unitLeft(km,f)+56*f<311);
            }
        }
        Cue q=new Cue();
        q.set("300 米后右转进入滨海大道","14:46 到达");
        check(q.turn==1&&"300".equals(q.value)&&"米".equals(q.unit)&&"14:46 到达".equals(q.detail));
        q.set("前方 1.2 公里","向左转");check(q.turn==-1&&q.detail.isEmpty());
        q.set("45m后直行","");check(q.turn==2);
        for(String text:new String[]{"","右转","200 米后禁止左转","2公里后右转再左转","50米后掉头","还剩6公里"}){
            q.set(text,"");check(q.turn==0&&q.title.equals(text)&&q.value.isEmpty());
        }
        for(int i=0;i<=64;i++){
            float t=i/64f;
            check(bridgeCenter(t)-bridgeWidth(t)>298&&bridgeCenter(t)+bridgeWidth(t)<710);
        }
        check(bridgeCenter(0)==562&&bridgeY(0)==273&&bridgeY(1)==416);
        check(Math.abs(bridgeCenter((391-273)/143f)-512)<1);
        for(int i=0;i<=100;i++){
            float t=i/100f,x=bridgeCenter(t),w=bridgeWidth(t);
            check(x-w>310&&x+w<705);
            check(stripeDepth(i*.1f)<stripeDepth(i*.1f+.4f));
            if(bridgeY(t)>=332)check(x-.412f*w<485&&x+.412f*w>539);
        }
        check(bridgeY(stripeDepth(10.23f))>437);
        check(bridgeY(stripeDepth(.63f))<273.1f);
        LightwingMotion road=new LightwingMotion();
        road.road(60,0,true);road.road(60,80,true);
        float first=road.roadPhase;check(first>0);
        road.road(60,80,true);road.road(0,90,true);road.road(0,150,true);
        road.road(60,220,false);road.road(60,330,true);check(road.roadPhase==first);
        road.road(60,410,true);check(Math.abs(road.roadPhase-2*first)<.001f);
        for(int k=0;k<500;k++){road.road(140,440+k*45,true);check(road.roadPhase>=0&&road.roadPhase<1);}
        for(int height:new int[]{480,488,600}){
            check(y(DOCK,height)>y(502,height)&&y(MID,height)<height-29&&y(600,height)==height);
            for(int i=0;i<6;i++){
                check(tab(i)-31>302&&tab(i)+31<716&&page(i)==pages[i]);
                check(move(i,1)==(i+1)%6&&move(i,-1)==(i+5)%6);
            }
        }
        System.out.println("SU7: skyline, road speed, navigation cues, three sizes, six targets, spring/roll, acceleration trails and signed power passed");
    }
}
