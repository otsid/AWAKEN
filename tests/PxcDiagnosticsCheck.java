package local.roaddeck;

import java.net.InetAddress;
import java.util.*;
import static local.roaddeck.PxcDiagnostics.*;

public final class PxcDiagnosticsCheck {
    static void fallback(Result result,String reason){
        assert !result.matched&&result.port==PxcWire.ANNOUNCE;
        assert result.describe().contains(reason)&&result.describe().contains("使用默认端口 10930");
    }
    static void longRide(int fps){
        PxcDiagnostics d=new PxcDiagnostics();
        PxcWire.Profile p=new PxcWire.Profile(1024,488,fps,6291456);
        d.request("OPPO Car+",new PxcWire.Output(true,60));
        d.input(1024,600,30);
        d.media(p);d.encoder(p);d.mark(Event.SENT);
        d.append(0,"old detail");
        d.sentKey("最近发送 SET短按 → 应用列表");
        int windows=0;
        // Media data advances at 15 fps. One H.264 payload per accepted pull.
        for(int i=0;i<=fps*1800;i++){
            long now=i*1000L/fps;
            if(d.sent(now,25000,7,15L*i/fps))windows++;
            if(i%300==0)d.append(now,"[frame] 已发送 "+i+" 帧，最近视频包 25000 字节");
            if(i%(10*fps)==0)d.append(now,"[frame] 实际 "+fps+" fps · 采集编码发送平均 7 ms");
        }
        assert windows==360;
        String speed=fps+".0 fps · "+(fps==60?"12.00":"6.00")+" Mbps";
        assert d.notice().equals("1024×488 · "+speed);
        d.finish();
        String report=d.report("收到 2 条","用户停止");
        assert report.startsWith("画面  OPPO Car+  1024×600 · 30 fps")&&report.contains("最高 60 FPS");
        assert report.contains("协商  "+p.label())&&report.contains("手机发送  "+speed);
        assert report.contains("车联画面更新  15.0 fps")&&report.contains("平均处理 7 ms");
        assert report.contains("累计发送  "+(fps*1800+1)+" 帧");
        assert report.contains("收到 2 条 · 最近发送 SET短按 → 应用列表");
        assert report.indexOf("结束原因  用户停止")>=0&&report.indexOf("结束原因")<report.indexOf("时间线");
        assert !report.contains("old detail")&&report.contains("仅保留最近记录")&&report.contains("1800000 ms");
        assert report.length()-report.indexOf("最近记录")<=8220;
        d.begin();
        String retry=d.report("","");
        assert retry.contains("上次出帧")&&retry.contains("第 2 次")&&!retry.contains("协商  1024");
        assert d.notice().isEmpty();
        PxcWire.Profile next=new PxcWire.Profile(1024,600,60,6291456);
        d.media(next);d.encoder(next.standard());
        d.sent(1820000,20000,10,99999);
        String fresh=d.report("","");
        assert fresh.contains("编码  "+next.standard().label())&&!fresh.contains("上次出帧");
        assert !fresh.contains("手机发送  "+speed);
        for(int i=1;i<=150;i++)d.sent(1820000+i*1000L/30,12500,7,99999+i);
        d.pause(true);
        for(int i=1;i<=150;i++)d.sent(1825000+i*1000L/30,1000,7,100149);
        assert d.report("","").contains("上次出帧")&&d.report("","").contains("30.0 fps · 3.00 Mbps");
        assert !d.report("","").contains("0.24 Mbps");
        assert d.interval().isEmpty()&&d.notice().contains("暂停更新")&&d.report("","").contains("五键已暂停");
        d.pause(false);
        assert !d.notice().contains("暂停");
        d.begin();
        String failed=d.report("","协商超时");
        assert failed.contains("上次出帧")&&failed.contains("30.0 fps · 3.00 Mbps");
        assert failed.contains("协商超时")&&!failed.contains("协商  1024");
    }
    static void lastWindow(){
        for(int end=0;end<4;end++){
            PxcDiagnostics d=new PxcDiagnostics();
            d.encoder(new PxcWire.Profile(600,60,6000000));
            Timing t=new Timing();t.limit=60;
            for(int i=0;i<=300;i++)d.sent(4000+1000L*i/60,2000,10,i,t);
            assert d.notice().contains("60.0 fps")&&d.interval().contains("60.0 fps");
            t.limit=30;t.submitted=t.encoded=t.finished=19000000;
            int count=end==3?29:60;
            for(int i=1;i<=count;i++)d.sent(9000+1000L*i/30,1000,24,300+i/2,t);
            if(end==1)d.begin();
            else if(end==2)d.mark(Event.REPLACED);
            else d.finish();
            String report=d.report("","");
            if(end==3){
                assert report.contains("手机发送  60.0 fps")&&report.contains("当前上限 60 fps");
                continue;
            }
            assert report.contains("手机发送  30.0 fps")&&report.contains("平均处理 24 ms");
            assert report.contains("当前上限 30 fps")&&report.contains("采集绘制 19.0");
            assert report.contains("车联画面更新  15.0 fps");
            if(end==0)assert d.notice().contains("30.0 fps");
            else assert report.contains("上次出帧")&&!d.notice().contains("Mbps");
        }
    }
    static void shortRide(){
        PxcDiagnostics d=new PxcDiagnostics();
        d.request("AWAKEN 桌面",new PxcWire.Output(false,30));
        d.encoder(PxcWire.Profile.DEFAULT);
        assert !d.sent(42000,9000,8,-1);
        d.finish();
        assert d.report("","").contains("采样时间不足")&&!d.notice().contains("Mbps");
        for(int i=1;i<=30;i++)d.sent(42000+1000*i/30,12500,9,-1);
        d.finish();
        assert d.report("","").contains("30.0 fps · 3.00 Mbps");
        assert !d.report("","").contains("车联画面更新");
        d.mark(Event.REPLACED);
        assert !d.notice().contains("Mbps");
        Ae5Keys.PanelInput keys=new Ae5Keys.PanelInput();
        keys.event(65535,1,0);
        assert keys.receipt().contains("未识别 1 条")&&!keys.receipt().contains("65535");
        keys.resolved(2,CastKeys.SET);
        assert keys.receipt().contains("SET短按")&&!keys.receipt().contains("0x");
    }
    public static void main(String[] args)throws Exception{
        longRide(30);longRide(60);shortRide();lastWindow();
        PxcDiagnostics timed=new PxcDiagnostics();
        timed.encoder(new PxcWire.Profile(600,60,6000000));
        Timing t=new Timing();
        t.limit=60;t.beforePull=0;t.pulled=3000000;t.started=5000000;
        t.submitted=9500000;t.encoded=15000000;t.finished=16000000;
        for(int i=0;i<=300;i++)timed.sent(1000L*i/60,2000,11,-1,t);
        String measured=timed.report("","");
        assert measured.contains("当前上限 60 fps")&&measured.contains("等待拉帧 3.0 · 节流 2.0");
        assert measured.contains("采集绘制 4.5 · 编码等待 5.5 · 发送 1.0");
        t.limit=45;t.pulled=1000000;
        for(int i=1;i<=225;i++)timed.sent(5000+1000L*i/45,2000,11,-1,t);
        assert timed.report("","").contains("当前上限 45 fps")&&timed.report("","").contains("等待拉帧 1.0");
        timed.begin();assert timed.report("","").contains("上次出帧");
        timed.encoder(PxcWire.Profile.DEFAULT);timed.sent(11100,1,1,-1,t);
        assert !timed.report("","").contains("当前上限");
        InetAddress peer=InetAddress.getByName("192.168.49.1"),other=InetAddress.getByName("192.168.49.2");
        Lookup discovery=new Lookup();
        fallback(discovery.result(),"未收到");
        discovery.unavailable();
        fallback(discovery.result(),"不可用");
        discovery=new Lookup();
        assert !discovery.found(false);
        fallback(discovery.result(),"网络不匹配");
        discovery=new Lookup();
        assert discovery.found(true);
        fallback(discovery.result(),"未能及时解析");
        assert !discovery.resolved(peer,Collections.singletonList(null),10930);
        fallback(discovery.result(),"未能及时解析");
        assert !discovery.resolved(peer,Collections.singletonList(other),10931);
        fallback(discovery.result(),"设备地址不匹配");
        for(int p:new int[]{0,7236,10929,10940,10950,65535}){
            assert !discovery.resolved(peer,Collections.singletonList(peer),p);
            fallback(discovery.result(),"目标端口不在允许范围");
            if(p>0)assert !discovery.result().describe().contains(Integer.toString(p));
        }
        assert discovery.resolved(peer,Arrays.asList(other,peer),10930);
        Result selected=discovery.result();
        assert selected.matched&&selected.port==10930&&selected.describe().contains("采用公告端口 10930");
        discovery.unavailable();
        discovery.resolved(peer,Collections.singletonList(peer),10935);
        assert discovery.result().port==10930;
        discovery=new Lookup();
        assert discovery.resolved(peer,Collections.singletonList(peer),10939);
        assert discovery.result().port==10939;
        PxcDiagnostics d=new PxcDiagnostics();
        d.mark(Event.NETWORK);d.mark(Event.DISCOVERING);d.discovery(selected);
        d.fallbackPort(10939);
        assert d.summary().contains("采用公告端口 10930 · 实际接通 10939");
        d.mark(Event.VIDEO);d.mark(Event.ACCEPTED);
        assert d.summary().contains("已回连")&&d.summary().contains("协商未完成");
        d.mark(Event.NEGOTIATED);d.mark(Event.REQUESTED);
        assert d.summary().contains("尚未发送")&&!d.summary().contains("手机已发送");
        d.mark(Event.SENT);
        assert d.summary().contains("出图待确认")&&!d.summary().contains("192.168.");
        d.mark(Event.REPLACED);
        assert d.summary().contains("已替换")&&!d.summary().contains("手机已发送");
        d.begin();
        assert d.summary().contains("第 2 次")&&d.summary().contains("未回连")&&!d.summary().contains("10930")&&!d.summary().contains("10939");
        d.mark(Event.USB);d.discovery(Result.fallback("USB 台架跳过发现"));
        assert d.summary().contains("USB 台架")&&d.summary().contains("使用默认端口");
        System.out.println("AE5 diagnostics: 30/60 fps half-hour retention, source updates, key reports, short sessions, discovery outcomes, selected vs default port, parallel callbacks, frame and retry passed");
    }
}
