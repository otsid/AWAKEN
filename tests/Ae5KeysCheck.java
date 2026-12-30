package local.roaddeck;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class Ae5KeysCheck {
    private static final int[] CODES={4176,4177,4208,1044,4144};
    private static byte[] packet(String json){
        byte[] body=json.getBytes(StandardCharsets.US_ASCII);
        int n=16+body.length;
        return ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x10350).putInt(n).putInt(n^0x10350).putInt(1).put(body).array();
    }
    private static byte[] event(int code,int type){
        return packet("{\"code\": "+code+", \"type\": "+type+"}");
    }
    private static DataInputStream stream(byte[] bytes){
        return new DataInputStream(new ByteArrayInputStream(bytes){
            @Override public synchronized int read(byte[] b,int off,int len){
                return super.read(b,off,Math.min(2,len));
            }
        });
    }
    private static void reject(byte[]... packets)throws IOException{
        Ae5Keys reader=new Ae5Keys();
        try{
            for(byte[] bytes:packets)reader.read(stream(bytes),true);
            throw new AssertionError("unexpected acceptance");
        }catch(IOException expected){}
    }
    private static void gestures(boolean desktop)throws IOException{
        for(int i=0;i<5;i++){
            int code=CODES[i];
            assert Ae5Keys.button(code)==i+1;
            assert Integer.decode(Ae5Keys.label(i))==code;
            Ae5Keys reader=new Ae5Keys();
            List<Integer> slots=new ArrayList<>();
            CastKeys.Gesture g=new CastKeys.Gesture(CastKeys.DEFAULTS,slots::add);
            for(int duration:new int[]{449,450}){
                slots.clear();g.reset();
                g.sample(reader.read(stream(event(code,1)),desktop),0);
                g.sample(reader.read(stream(event(code,1)),desktop),30);
                g.sample(reader.read(stream(event(code,2)),desktop),90);
                g.sample(reader.read(stream(event(code,0)),desktop),duration);
                g.sample(reader.read(stream(new byte[]{0}),desktop),800);
                assert slots.equals(Collections.singletonList(i+(duration==450?5:0))):slots;
            }
        }
        Ae5Keys reader=new Ae5Keys();
        int[] custom=CastKeys.DEFAULTS.clone();
        custom[10]=CastKeys.MUSIC;
        CastKeys k=new CastKeys(custom);
        for(int i=0;i<2;i++){
            k.sample(reader.read(stream(packet(" {\"type\":1,\"code\":4144} \0")),desktop),i*140);
            k.sample(reader.read(stream(event(4144,0)),desktop),i*140+60);
        }
        k.sample(0,700);
        assert k.count==1&&k.lastSlot==10&&k.page==CastKeys.PLAYER;
    }
    private static void panelGestures(){
        for(int start:new int[]{1,2})for(int i=0;i<CODES.length;i++){
            int raw=CODES[i];
            Ae5Keys.PanelInput panel=new Ae5Keys.PanelInput();
            int[] map=CastMapping.DECK.defaults();
            map[i]=CastKeys.MUSIC;map[i+5]=CastKeys.NAV;
            map[CastKeys.doubleSlot(i)]=CastKeys.VEHICLE;
            List<Integer> sent=new ArrayList<>();
            CastKeys.Gesture gesture=new CastKeys.Gesture(map,slot->{
                panel.resolved(slot,map[slot]);sent.add(map[slot]);
            });
            assert panel.summary().contains("未收到按键");
            for(long t:new long[]{0,1000,1150,2000}){
                panel.event(raw,start,t);
                panel.event(raw,2,t+10);
                panel.event(raw,1,t+20);
                gesture.sample(panel.sample(t+25),panel.time());
                if(t==2000)gesture.sample(panel.sample(t+475),panel.time());
                long end=t+(t==2000?600:60);
                panel.event(raw,0,end);
                gesture.sample(panel.sample(end),panel.time());
                if(t!=1000)gesture.sample(panel.sample(end+300),panel.time());
            }
            assert sent.equals(Arrays.asList(CastKeys.MUSIC,CastKeys.VEHICLE,CastKeys.NAV)):sent;
            String report=panel.summary();
            assert report.contains("按下 4 · 松开 4")&&report.contains("映射 3 次"):report;
            assert report.contains(Ae5Keys.label(i)+" · type="+start):report;
            assert report.contains(CastKeys.title(i+5)+" → 导航 / 仪表"):report;
            panel.event(0x7777,2,2900);
            assert panel.sample(2901)==0&&panel.summary().contains("未识别 1");
            panel.event(raw,start,3000);
            panel.event(0,6,3010);
            panel.event(raw,2,3020);
            assert panel.sample(3030)==6&&panel.sample(3040)==0;
            panel.event(raw,0,3050);
            panel.event(raw,2,3060);
            panel.event(raw,0,3070);
            assert panel.sample(3080)==i+1&&panel.sample(3090)==0;
        }
    }
    private static void barLearning(){
        BarKeys.Learn draft=new BarKeys.Learn();
        Ae5Keys.PanelInput input=new Ae5Keys.PanelInput(new BarKeys(),draft,false);
        for(int raw:new int[]{0,65535,65536,0x0412,0x0414,0x1020})input.event(raw,1,0);
        input.event(0x0414,4,1);input.event(0x0412,4,2);
        assert draft.size()==0;
        int[] codes={0x7777,4176,4177,0x2012,4208};
        for(int i=0;i<5;i++){
            int raw=codes[i];
            input.event(raw,2,100*i);
            input.event(raw,1,100*i+10);
            if(i!=0)input.event(raw,0,100*i+40);
            assert draft.size()==i+1&&input.sample(100*i+50)==0;
            assert input.feedback().contains(BarKeys.hex(raw));
        }
        input.event(4177,1,600);
        assert input.sample(610)==0&&input.feedback().contains("5/5");
        assert draft.missing()==1;
        try{draft.result(2);throw new AssertionError();}catch(IllegalStateException expected){}
        Map<String,Integer> saved=new HashMap<>();
        draft.result(1).save(saved::put);
        BarKeys learned=BarKeys.read(saved::get);
        for(int i=0;i<5;i++)assert learned.lookup(codes[i])==i+1;
        assert learned.lookup(4144)==0&&learned.pulse(1)&&!learned.pulse(2);
        saved.put(BarKeys.PREF+1,codes[0]);
        assert BarKeys.read(saved::get).lookup(codes[0])==0;
        input=new Ae5Keys.PanelInput(learned,null,true);
        for(int t=0;t<1200;t+=100)input.event(codes[0],2,t);
        assert input.sample(1210)==1&&input.sample(1220)==0&&input.sample(1230)==0;
        input.event(codes[0],2,1500);
        assert input.sample(1510)==1&&input.sample(1520)==0;
        input.resolved(0,CastKeys.UP);
        assert input.feedback().contains("上短按")&&input.feedback().contains("type=2");
    }
    private static void missingRelease(){
        Ae5Keys.PanelInput input=new Ae5Keys.PanelInput();
        List<Integer> slots=new ArrayList<>();
        CastKeys.Gesture gesture=new CastKeys.Gesture(CastKeys.DEFAULTS,slots::add);
        input.event(4176,2,0);
        for(int t=0;t<=800;t+=20)gesture.sample(input.sample(t),input.time());
        assert slots.isEmpty();
        input.event(4177,1,900);
        input.event(4177,0,950);
        for(int t=960;t<1100;t+=20){
            int code=input.sample(t);
            if(code==6||code==Ae5Keys.INTERRUPT)gesture.reset();else gesture.sample(code,input.time());
        }
        assert slots.equals(Collections.singletonList(1)):slots;
        input.event(1044,1,2000);input.event(1044,0,2450);
        assert input.sample(2990)==Ae5Keys.INTERRUPT;
        gesture.reset();
        assert input.sample(2995)==0;
        gesture.sample(input.sample(3000),input.time());
        gesture.sample(input.sample(3010),input.time());
        assert slots.equals(Arrays.asList(1,8));
        input.event(1044,4,3020);
        input.event(1044,1,3050);input.event(1044,0,3080);
        assert input.sample(3100)==4&&input.sample(3110)==0&&input.sample(3120)==0;
        input.event(1044,2,4000);input.event(1044,0,4040);input.event(1044,4,4100);
        assert input.sample(4110)==4&&input.sample(4120)==0&&input.sample(4130)==0;
        input.event(1044,1,5000);input.event(1044,0,8100);
        assert input.sample(8101)==6&&input.sample(8102)==0;
        input.event(4176,2,9000);input.event(0,6,9010);
        input.event(4176,2,9020);
        assert input.sample(9050)==6&&input.sample(9100)==0&&input.sample(9110)==0;
        input.event(4176,2,10000);input.event(4176,0,10050);
        assert input.sample(10100)==1&&input.sample(10200)==0;
        // On video restart the old control BACK has no release. A fresh media
        // BACK must still work, without its matching control echo firing again.
        input.event(1044,1,11000);input.event(0,6,11005);
        input.event(1044,4,11010);input.event(0x1020,2,11020);input.event(0x1020,0,11030);
        for(int expected:new int[]{6,0,4,0,0,0})assert input.sample(11040)==expected;
        input=new Ae5Keys.PanelInput(new BarKeys(),null,true);
        input.event(4176,2,0);input.event(4176,0,80);
        assert input.feedback().contains("type=2 → 0");
    }
    // Feed events at their actual arrival times, then poll at the negotiated video cadence.
    // Negative one is the separate system HOME action, all other results are gesture slots.
    private static void replay(BarKeys codes,int[] expected,int[]... events){
        for(int period:new int[]{16,33,40,100,300}){
            Ae5Keys.PanelInput input=new Ae5Keys.PanelInput(codes,null,true);
            List<Integer> slots=new ArrayList<>();
            CastKeys.Gesture g=new CastKeys.Gesture(CastKeys.DEFAULTS,slots::add);
            boolean blocked=false;
            int index=0;
            for(int t=0;t<events[events.length-1][2]+3500;t+=period){
                while(index<events.length&&events[index][2]<=t){
                    int[] e=events[index++];input.event(e[0],e[1],e[2]);
                }
                int key=input.sample(t);
                if(key==Ae5Keys.INTERRUPT){g.reset();continue;}
                if(key==6||key==Ae5Keys.HOME){
                    if(key==Ae5Keys.HOME&&!blocked)slots.add(-1);
                    g.reset();blocked=true;continue;
                }
                if(key==0)blocked=false;
                if(!blocked)g.sample(key,input.time());
            }
            assert Arrays.equals(expected,slots.stream().mapToInt(Integer::intValue).toArray()):
                "period="+period+" "+Arrays.deepToString(events)+" got "+slots;
        }
    }
    private static void recovery(){
        BarKeys codes=new BarKeys();
        for(int type:new int[]{1,2}){
            for(int i=0;i<5;i++){
                int raw=CODES[i];
                replay(codes,new int[]{i},new int[]{raw,type,10},new int[]{raw,type,1000},new int[]{raw,0,1080});
                replay(codes,new int[]{i+5},new int[]{raw,type,10},new int[]{raw,2,180},new int[]{raw,2,470},new int[]{raw,0,530});
                replay(codes,new int[]{i+5},new int[]{raw,type,10},new int[]{raw,0,460});
            }
            replay(codes,new int[]{3},new int[]{4176,type,10},new int[]{1044,4,600});
            replay(codes,new int[]{-1},new int[]{4176,type,10},new int[]{1042,4,600});
            replay(codes,new int[]{1},new int[]{4176,type,10},new int[]{4177,type,200},new int[]{4176,2,210},new int[]{4177,0,240});
        }
        replay(codes,new int[]{3},new int[]{1044,4,10},new int[]{0x1020,1,30},new int[]{0x1020,2,380},
            new int[]{0x1020,2,700},new int[]{0x1020,2,950},new int[]{0x1020,2,1200},new int[]{0x1020,0,1300});
        replay(codes,new int[]{10},new int[]{4144,1,10},new int[]{4144,0,70},new int[]{4144,1,260},new int[]{4144,0,290});
        BarKeys.Learn draft=new BarKeys.Learn();
        for(int code:CODES)draft.accept(code,2);
        replay(draft.result(16),new int[]{4},new int[]{4144,1,10},new int[]{4144,0,40},new int[]{4144,2,130},new int[]{4144,0,160});
        replay(codes,new int[]{2},new int[]{1044,1,10},new int[]{0,6,250},new int[]{1044,2,280},
            new int[]{1044,0,500},new int[]{4208,2,610},new int[]{4208,0,720});
        replay(codes,new int[]{3},new int[]{1044,2,10},new int[]{1044,2,3011},new int[]{1044,0,3080});
        System.out.println("Bar recovery: 41 sequences at 5 frame intervals, lost releases, echoes, pulse and reset passed");
    }
    private static void pageBoundary(){
        Ae5Keys.PanelInput input=new Ae5Keys.PanelInput();
        input.event(4177,1,0);input.event(4177,0,20);
        input.event(4208,1,50);input.event(4208,0,90);
        int old=input.sample(100);
        input.pageChanged();
        assert input.deliver(old)==Ae5Keys.INTERRUPT;
        assert input.summary().contains("丢弃 4 条");
        input.event(4208,2,130);input.event(4208,0,150);
        assert input.deliver(input.sample(160))==3;
        assert input.deliver(input.sample(180))==0;
        assert input.deliver(input.sample(190))==0;
        input.event(1044,1,230);
        assert input.deliver(input.sample(230))==4;
        input.event(1044,0,740);
        int release=input.sample(750);
        input.event(0,6,751);
        assert input.deliver(release)==Ae5Keys.INTERRUPT;
        assert input.deliver(input.sample(770))==6;
        assert input.deliver(input.sample(790))==0;
        input.event(4208,2,900);input.event(4208,0,950);
        input.event(4176,2,5700);input.event(4176,0,5750);
        List<Integer> slots=new ArrayList<>();
        CastKeys.Gesture g=new CastKeys.Gesture(CastKeys.DEFAULTS,slots::add);
        for(long now=5800;now<6500;now+=33){
            int key=input.deliver(input.sample(now));
            if(key==Ae5Keys.INTERRUPT)g.reset();else g.sample(key,input.time());
        }
        assert slots.equals(Collections.singletonList(0)):slots;
        // Opening music during a long SET resets the gesture synchronously. A subsequent
        // release must not be interpreted as play/pause on that page.
        slots.clear();
        CastKeys.Gesture[] changing=new CastKeys.Gesture[1];
        changing[0]=new CastKeys.Gesture(CastKeys.DEFAULTS,slot->{
            slots.add(slot);changing[0].reset();
        });
        changing[0].sample(3,0);changing[0].sample(3,450);changing[0].sample(0,520);
        assert slots.equals(Collections.singletonList(7)):slots;
        changing[0].sample(5,600);changing[0].sample(0,650);
        changing[0].sample(3,700);changing[0].sample(0,750);
        assert slots.equals(Arrays.asList(7,4)):slots;
        System.out.println("Bar UI: page handoff, fresh first tap, stop before dispatch, stalled frames and callback reset passed");
    }
    private static void holdAcrossPages(){
        for(int start:new int[]{1,2})for(int repeat:new int[]{1,2})
        for(int gap:new int[]{50,150,300,400})for(int period:new int[]{16,33,40,100}){
            Ae5Keys.PanelInput input=new Ae5Keys.PanelInput();
            List<Integer> slots=new ArrayList<>();
            CastKeys.Gesture[] g=new CastKeys.Gesture[1];
            g[0]=new CastKeys.Gesture(CastKeys.DEFAULTS,slot->{
                slots.add(slot);
                if(slot==7){input.pageChanged();g[0].reset();}
            });
            int next=0;
            for(int t=0;t<=2000;t+=period){
                while(next<=950&&next<=t){input.event(4208,next==0?start:repeat,next);next+=gap;}
                if(t>=1000&&t-period<1000)input.event(4208,0,1000);
                int key=input.deliver(input.sample(t));
                if(key==Ae5Keys.INTERRUPT||key==6)g[0].reset();else g[0].sample(key,input.time());
            }
            assert slots.equals(Collections.singletonList(7)):slots;
            input.event(4208,start,2050);input.event(4208,0,2080);
            g[0].sample(input.deliver(input.sample(2090)),input.time());
            g[0].sample(input.deliver(input.sample(2100)),input.time());
            assert slots.equals(Arrays.asList(7,2)):slots;
        }
        System.out.println("Bar hold: 64 SET repeat combinations across page changes passed");
    }
    private static void learnBack(){
        for(int raw:new int[]{1044,0x1020,0x2012,0x6060})
        for(int type:new int[]{1,2})for(int delay:new int[]{-50,0,20,550}){
            BarKeys.Learn draft=new BarKeys.Learn();
            Ae5Keys.PanelInput input=new Ae5Keys.PanelInput(new BarKeys(),draft,false);
            for(int i=0;i<3;i++){input.event(CODES[i],type,i*100);input.event(CODES[i],0,i*100+40);}
            if(delay>=0){
                input.event(1044,4,500);
                assert input.feedback().contains("核对 BACK");
            }
            input.event(raw,type,500+delay);
            if(delay<0)input.event(1044,4,500);
            input.event(raw,0,600+delay);
            assert draft.size()==4&&input.feedback().contains("星键");
            input.event(4144,type,1500);input.event(4144,0,1540);
            assert draft.size()==5&&draft.missing()==0;
            BarKeys learned=draft.result(0);
            assert learned.lookup(4144)==5&&learned.lookup(raw)==4;
            assert input.sample(1600)==0;
        }
        BarKeys.Learn draft=new BarKeys.Learn();
        Ae5Keys.PanelInput input=new Ae5Keys.PanelInput(new BarKeys(),draft,true);
        for(int i=0;i<3;i++)input.event(CODES[i],1,i*100);
        input.event(1044,4,400);input.event(0,6,420);
        assert input.sample(1100)==6&&draft.size()==3;
        input.event(1044,4,1200);input.event(1044,4,1250);
        input.event(4144,2,1300);input.event(4144,0,1340);
        assert input.sample(1750)==0&&draft.size()==3;
        assert input.sample(1751)==0&&draft.size()==4;
        input.event(4144,2,1800);input.event(4144,0,1840);
        assert draft.result(0).lookup(1044)==4&&draft.result(0).lookup(4144)==5;
        System.out.println("Bar learning: BACK control/media ordering, aliases, system only, early star and stop passed");
    }
    private static void panelTiming(){
        for(int type:new int[]{1,2}){
            Ae5Keys.PanelInput input=new Ae5Keys.PanelInput();
            List<Integer> slots=new ArrayList<>();
            CastKeys.Gesture gesture=new CastKeys.Gesture(CastKeys.DEFAULTS,slots::add);
            // Late release: a short BACK must not exit the projection.
            input.panelEvent(1044,type,100,100);
            gesture.sample(input.sample(110),input.time());
            input.panelEvent(1044,0,160,700);
            gesture.sample(input.sample(710),input.time());
            assert slots.equals(Collections.singletonList(3)):slots;
            // Batched delivery: keep the original hold and double-tap intervals.
            input.panelEvent(4208,type,1000,1600);
            input.panelEvent(4208,0,1540,1601);
            for(int t:new int[]{1610,1630})gesture.sample(input.sample(t),input.time());
            assert slots.equals(Arrays.asList(3,7)):slots;
            input.panelEvent(4144,type,1700,2200);input.panelEvent(4144,0,1740,2201);
            input.panelEvent(4144,type,1830,2202);input.panelEvent(4144,0,1890,2203);
            for(int t=2210;t<=2300;t+=20)gesture.sample(input.sample(t),input.time());
            assert slots.equals(Arrays.asList(3,7,10)):slots;
            for(long at:new long[]{-1,3000,5001}){
                input=new Ae5Keys.PanelInput();
                input.panelEvent(1044,type,3100,3100);
                assert input.sample(3110)==4;
                input.panelEvent(1044,0,at,5000);
                assert input.sample(5010)==6&&input.sample(5020)==0&&input.sample(5030)==0;
            }
            input=new Ae5Keys.PanelInput();
            input.panelEvent(4208,type,100,2500);input.panelEvent(4208,0,160,2505);
            assert input.sample(2510)==6&&input.sample(2520)==0&&input.sample(2530)==0;
            assert input.summary().contains("过期");
            input.panelEvent(4176,type,2600,2600);
            input.panelEvent(0,6,0,2610);
            assert input.sample(2620)==6&&input.sample(2630)==0&&input.sample(2640)==0;
        }
        System.out.println("Panel timing: delayed BACK, queued SET, star double tap, stale and future events, stop passed");
    }
    public static void main(String[] args)throws Exception{
        panelTiming();
        holdAcrossPages();learnBack();
        pageBoundary();
        recovery();
        barLearning();missingRelease();
        System.out.println("Handlebar: isolated down, missing release, actual hold times, echo, capture, pulse and saved codes passed");
        panelGestures();
        gestures(true);gestures(false);
        for(int raw:new int[]{0x1020,0x2012,0x0414,0x0412}){
            int code=raw==0x0412?Ae5Keys.HOME:4;
            Ae5Keys.PanelInput oem=new Ae5Keys.PanelInput();
            oem.event(raw,1,0);
            oem.event(65535,0,10);
            assert oem.sample(20)==code;
            oem.event(raw,0,30);
            assert oem.sample(40)==0;
            byte[] record=PxcWire.buffer(10).putShort((short)4).putShort(8,(short)raw).array();
            assert Ae5Keys.mediaKey(record)==code;
            record[0]=3;assert Ae5Keys.mediaKey(record)==0;
        }
        assert Ae5Keys.mediaKey(new byte[9])==0;
        BarKeys.Learn instant=new BarKeys.Learn();
        for(int i=0;i<3;i++)instant.accept(CODES[i],1);
        instant.accept(0x0414,4);
        assert instant.size()==4&&instant.missing()==7;
        assert "星键双击".equals(CastKeys.title(10));
        Ae5Keys reader=new Ae5Keys();
        for(int i=0;i<=6;i++)assert reader.read(stream(new byte[]{(byte)i}),true)==i;
        assert reader.read(stream(event(4208,1)),true)==3;
        assert reader.read(stream(new byte[]{6}),true)==6;
        assert reader.read(stream(new byte[]{0}),true)==0;
        assert reader.read(stream(new byte[0]),true)==-1;
        try{reader.read(stream(new byte[]{6}),false);throw new AssertionError();}catch(IOException expected){}
        byte[] down=event(4176,1);
        for(int n=1;n<down.length;n++)reject(Arrays.copyOf(down,n));
        for(int index:new int[]{1,4,8}){
            byte[] bad=down.clone();bad[index]^=1;reject(bad);
        }
        reject(packet("{\"code\":4176,\"type\":1}"+String.join("",Collections.nCopies(4096," "))));
        reject(event(4176,0));reject(event(4176,2));reject(event(4176,3));reject(event(0x412,1));
        reject(event(65536,1));reject(event(4176,6));
        reject(down,event(4177,0));reject(down,event(4177,1));reject(down,new byte[]{0});
        reject(new byte[]{1},down);reject(new byte[]{7});
        reject(packet("{\"code\":4176,\"code\":1}"));reject(packet("{\"code\":\"4176\",\"type\":1}"));
        reject(packet("{\"code\":4176,\"type\":1,\"type\":0}"));
        assert Ae5Keys.button(0x1100227)==0&&Ae5Keys.button(210)==0;
        Ae5Keys.PanelInput panel=new Ae5Keys.PanelInput();
        for(int i=0;i<5;i++){
            int code=Integer.decode(Ae5Keys.label(i));
            panel.event(code,1,100);panel.event(code,2,110);panel.event(code,0,125);
            assert panel.sample(130)==i+1&&panel.sample(160)==0;
        }
        panel.event(0x1050,1,200);
        assert panel.sample(230)==1&&panel.sample(740)==1;
        panel.event(0x1051,0,750);
        assert panel.sample(760)==1&&panel.sample(3300)==6&&panel.sample(3400)==0;
        panel.event(0x0414,4,4000);panel.event(0x0414,4,4020);
        assert panel.sample(4040)==4&&panel.sample(4080)==0&&panel.sample(4120)==0;
        panel.event(0x0412,4,5000);
        assert panel.sample(5001)==Ae5Keys.HOME&&panel.sample(5040)==0;
        panel.event(0x1030,1,6000);panel.event(0,6,6001);
        assert panel.sample(6030)==6&&panel.sample(6060)==0;
        for(int raw:new int[]{0x0414,0x1020,0x2012}){
            List<Integer> actions=new ArrayList<>();
            int[] map=CastMapping.DECK.defaults();
            CastKeys.Gesture gesture=new CastKeys.Gesture(map,slot->actions.add(map[slot]));
            panel.event(raw,1,7000);
            gesture.sample(panel.sample(7000),panel.time());
            panel.event(raw,0,7449);
            gesture.sample(panel.sample(7449),panel.time());
            assert actions.equals(Collections.singletonList(CastKeys.BACK));
            panel.event(raw,1,8000);
            gesture.sample(panel.sample(8000),panel.time());
            gesture.sample(panel.sample(8449),panel.time());
            assert actions.size()==1;
            gesture.sample(panel.sample(8450),panel.time());
            assert actions.size()==1; // no new evidence of a hold
            panel.event(raw,2,8450);
            gesture.sample(panel.sample(8450),panel.time());
            assert actions.equals(Arrays.asList(CastKeys.BACK,CastKeys.EXIT_CAST));
            panel.event(raw,2,8800);
            gesture.sample(panel.sample(8800),panel.time());
            panel.event(raw,0,8900);
            gesture.sample(panel.sample(8900),panel.time());
            assert actions.size()==2;
        }
        System.out.println("AE5: 5 key codes, tap/hold/repeat, custom double tap, cancel, fragmented frames and invalid inputs passed");
        System.out.println("Geometry: type 1/2 starts, 5 buttons, 30 mapped gestures, duplicate edges, cancellation and report passed");
    }
}
