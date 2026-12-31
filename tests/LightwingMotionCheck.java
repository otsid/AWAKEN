package local.roaddeck;

import static local.roaddeck.LightwingMotion.*;

public final class LightwingMotionCheck {
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        check(Palette.resolve(11)==Palette.WING&&Palette.COLORS[11]==0xff57dce6);
        check("SU7座舱".equals(Palette.NAMES[Palette.WING])&&"SU7".equals(Palette.TAGS[Palette.WING]));
        for(int mode=0;mode<3;mode++)for(int style=0;style<3;style++){
            for(int flags=0;flags<16;flags++){
                boolean master=(flags&1)!=0,low=(flags&2)!=0,theme=(flags&4)!=0,casting=(flags&8)!=0;
                DeckTiming.Dial effects=DeckTiming.dial(master,low,theme,style,casting,mode);
                boolean active=master&&!low&&theme&&style!=0&&(!casting||mode!=2);
                check((effects!=DeckTiming.Dial.OFF)==active);
                check((effects==DeckTiming.Dial.ACCELERATION)==(active&&casting&&mode==0));
            }
        }
        DeckTiming.Dial smart=DeckTiming.dial(true,false,true,1,true,0);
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
            for(int panel:new int[]{600,488,480,600}){
                v.fit(w,h,panel);
                check(v.left>=0&&v.top>=0&&v.width<=w&&v.height<=h);
                check(v.width==w||v.height==h);
                check(Math.abs(2*v.left+v.width-w)<=1&&Math.abs(2*v.top+v.height-h)<=1);
                check(Math.abs(v.width*panel-v.height*1024)<=512);
                int mw=v.px(1024)-v.px(MAP_LEFT),mh=v.py(DOCK)-v.py(MAP_TOP);
                check(mapFits(mw,mh,panel)&&!mapFits(mw-30,mh,panel)&&!mapFits(mw,mh-30,panel));
                check(mapFits(1024-MAP_LEFT,mapHeight(panel),panel));
                check(Math.abs((v.px(TOOL_X)-v.px(MAP_LEFT))*728f/mw-(TOOL_X-MAP_LEFT))<2);
                for(int y:new int[]{SEARCH_Y,cameraY(0),cameraY(1),cameraY(2),459})
                    check(Math.abs((v.py(y)-v.py(MAP_TOP))*mapHeight(panel)/(float)mh
                        -(y(y,panel)-y(MAP_TOP,panel)))<2);
                check(Math.abs(aspect(v.width,v.height)-aspect(1024,panel))<.002f);
            }
            v.fit(w,h,0);
            check(v.left==0&&v.top==0&&v.width==w&&v.height==h);
            if(w==3168)check(!mapFits(v.px(1024)-v.px(MAP_LEFT),v.py(DOCK)-v.py(MAP_TOP),600));
            float f=aspect(size[0],size[1]);
            for(int km:new int[]{-1,0,9,10,99,100,199}){
                check(speedLeft(km,f)>=65&&unitLeft(km,f)>speedLeft(km,f)+speedSpan(km,f));
                check(unitLeft(km,f)+50*f<=MAP_LEFT+16);
            }
        }
        check(!mapFits(0,0,600)&&!mapFits(728,436,0)&&!mapFits(728,436,488));
        check(mapHeight(600)==436&&mapHeight(488)==354&&mapHeight(480)==349);
        check(SEARCH_Y-32>76&&cameraY(2)+32<440&&cameraY(2)-28>360);
        for(int i=0;i<3;i++)check(cameraY(i)-(i==0?SEARCH_Y:cameraY(i-1))>=64);
        for(int height:new int[]{480,488,600}){
            check(y(DOCK,height)>y(502,height)&&y(MID,height)<height-29&&y(600,height)==height);
            for(int i=0;i<6;i++){
                check(tab(i)-31>302&&tab(i)+31<716&&page(i)==pages[i]);
                check(move(i,1)==(i+1)%6&&move(i,-1)==(i+5)%6);
            }
        }
        System.out.println("SU7: three sizes, six targets, spring/roll, acceleration trails and signed power passed");
    }
}
