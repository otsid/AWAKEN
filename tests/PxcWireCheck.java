package local.roaddeck;

import java.io.*;
import java.net.*;
import java.util.*;
import static local.roaddeck.PxcWire.*;

public final class PxcWireCheck {
    interface Attempt {void run()throws IOException;}
    static void reject(Attempt action)throws IOException{
        try{action.run();throw new AssertionError("unexpected acceptance");}catch(IOException expected){}
    }
    static DataInputStream input(byte[] bytes){
        return new DataInputStream(new ByteArrayInputStream(bytes){
            public synchronized int read(byte[] b,int off,int count){return super.read(b,off,Math.min(2,count));}
        });
    }
    private static void announcementFallback(){
        for(int advertised:new int[]{0,10929,10930,10935,10939,10940}){
            ZeehoAnnouncement ports=new ZeehoAnnouncement(advertised);
            int first=advertised>=10930&&advertised<=10939?advertised:10930;
            assert ports.port()==first;
            for(int p=10930;p<=10939;p++){
                if(p==first)continue;
                assert ports.retry(new ConnectException())&&ports.port()==p;
            }
            assert !ports.retry(new ConnectException());
        }
        for(IOException transientFailure:new IOException[]{new NoRouteToHostException(),new SocketTimeoutException()}){
            ZeehoAnnouncement ports=new ZeehoAnnouncement(10937);
            assert ports.retry(transientFailure)&&ports.port()==10937;
            assert ports.retry(new ConnectException())&&ports.port()==10930;
            assert !ports.retry(transientFailure);
        }
        for(IOException fatal:new IOException[]{new BindException(),new SocketException(),new EOFException()})
            assert !new ZeehoAnnouncement(10930).retry(fatal);
    }
    static void accessUnits()throws Exception{
        AccessUnit unit=new AccessUnit();
        java.nio.ByteBuffer direct=java.nio.ByteBuffer.allocateDirect(12);
        direct.put(new byte[]{9,9,0,0,1,103,42,0,0,1,104,1});
        unit.append(direct.asReadOnlyBuffer(),2,5);
        unit.append(direct.asReadOnlyBuffer(),7,5);
        byte[] slice={0,0,1,101,15};
        unit.append(java.nio.ByteBuffer.wrap(slice),0,slice.length);
        assert unit.size()==15&&randomAccess(unit.toByteArray());
        byte[] large=new byte[90000];large[89999]=87;
        unit.append(java.nio.ByteBuffer.wrap(large),0,large.length);
        assert unit.size()==90015&&unit.storage()[90014]==87&&unit.storage()[3]==103;
        byte[] backing=unit.storage();
        unit.reset();
        unit.append(java.nio.ByteBuffer.wrap(slice),0,5);
        assert unit.storage()==backing&&Arrays.equals(unit.toByteArray(),slice);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        video(new DataOutputStream(out),unit.storage(),unit.size(),false);
        assert out.size()==10;
        for(int[] invalid:new int[][]{{-1,1},{0,-1},{8,5},{Integer.MAX_VALUE,4}}){
            try{unit.append(direct,invalid[0],invalid[1]);throw new AssertionError();}
            catch(IllegalStateException expected){assert unit.size()==5;}
        }
        unit.append(java.nio.ByteBuffer.allocate(2097147),0,2097147);
        try{unit.append(direct,0,1);throw new AssertionError();}
        catch(IllegalStateException expected){assert unit.size()==2097152;}
    }
    public static void main(String[] args)throws Exception{
        accessUnits();
        announcementFallback();
        assert new SerialCheck(Mode.ANDROID,"demo","demo",true,"vehicle_cast").passed();
        assert new SerialCheck(Mode.ANDROID,"demo","demo",false,null).passed();
        assert !new SerialCheck(Mode.ANDROID,null,"demo",true,"vehicle_cast").passed();
        assert !new SerialCheck(Mode.ANDROID,"","",true,"vehicle_cast").passed();
        assert !new SerialCheck(Mode.ANDROID,"12",12,true,"vehicle_cast").passed();
        SerialCheck missing=new SerialCheck(Mode.ANDROID,"demo",null,true,"vehicle_cast");
        assert !missing.passed()&&!missing.checkBinding&&missing.failure().contains("车机未提供");
        for(Object invalid:new Object[]{null,12,"","other","EASY_CONN","easy_conn "," easy_conn","easy_conn\u0000","VEHICLE_CAST","vehicle_cast "}){
            SerialCheck type=new SerialCheck(Mode.ANDROID,"demo","demo",true,invalid);
            assert type.serialOk&&!type.clientOk&&!type.passed()&&!type.checkBinding;
            assert type.failure().contains("序列号一致")&&!type.failure().contains("demo");
        }
        for(String different:new String[]{"other","DEMO","demo "}){
            SerialCheck mismatch=new SerialCheck(Mode.ANDROID,"demo",different,true,"vehicle_cast");
            assert !mismatch.passed()&&mismatch.checkBinding&&mismatch.clientOk;
            assert mismatch.failure().contains("序列号不一致")&&!mismatch.failure().contains(different);
        }
        assert new SerialCheck(Mode.ANDROID,"abcd","efgh",true,"easy_conn").detail.contains("长度相同");
        assert new SerialCheck(Mode.ANDROID,"abcd","abc",true,"easy_conn").detail.contains("长度不同");
        SerialCheck both=new SerialCheck(Mode.ANDROID,"demo","other",true,"private-type");
        assert !both.passed()&&!both.checkBinding&&!both.serialOk&&!both.clientOk;
        assert !both.failure().contains("private-type")&&!both.failure().contains("other");
        assert !new SerialCheck(Mode.ANDROID,"demo","",false,null).checkBinding;
        for(Mode mode:Mode.values()){
            SerialCheck awaken=new SerialCheck(mode,"demo","demo",true,"AWAKEN");
            assert awaken.passed()==(mode==Mode.AE5);
            assert awaken.detail.endsWith(mode==Mode.AE5?"互联类型支持（AWAKEN）":"互联类型不支持（AWAKEN）");
            if(mode==Mode.ANDROID)assert awaken.failure().endsWith("请查看投屏记录");
            assert new SerialCheck(mode,"demo","demo",true,"vehicle_cast").passed();
            assert new SerialCheck(mode,"demo","demo",false,null).passed();
        }
        SerialCheck wrongCar=new SerialCheck(Mode.AE5,"demo","other",true,"AWAKEN");
        assert !wrongCar.passed()&&wrongCar.checkBinding&&wrongCar.clientOk&&!wrongCar.failure().contains("other");
        assert !new SerialCheck(Mode.AE5,null,"demo",true,"AWAKEN").passed();
        assert !new SerialCheck(Mode.AE5,"demo",null,true,"AWAKEN").passed();
        for(Object invalid:new Object[]{null,12,"","awaken","AWAKEN "," AWAKEN","easy_conn","other"})
            assert !new SerialCheck(Mode.AE5,"demo","demo",true,invalid).passed();
        for(Mode mode:Mode.values()){
            for(String qr:new String[]{null,"fixture-qr"}){
                for(String sn:new String[]{"fixture-qr","unrelated","",null}){
                    SerialCheck easy=new SerialCheck(mode,qr,sn,true,"easy_conn");
                    if(mode==Mode.ANDROID){
                        SerialResult expected=qr==null?SerialResult.MISSING_QR_SN:
                            qr.equals(sn)?SerialResult.MATCH:SerialResult.WRONG_SN;
                        assert easy.clientOk&&easy.result==expected&&easy.passed()==(expected==SerialResult.MATCH);
                        assert easy.checkBinding==(qr==null||"unrelated".equals(sn));
                        assert easy.diagnostic().equals("[serial] "+expected.name());
                    }else{
                        assert !easy.passed()&&!easy.checkBinding&&easy.result==SerialResult.CLIENT_EASYCONN;
                        assert easy.diagnostic().equals("[serial] CLIENT_EASYCONN");
                    }
                }
            }
        }
        SerialCheck unbound=new SerialCheck(Mode.ANDROID,null,"a",false,null);
        assert unbound.result==SerialResult.MISSING_QR_SN&&!unbound.passed();
        assert unbound.failure().contains("序列号未绑定")&&unbound.failure().contains("投屏已停止");
        assert new SerialCheck(Mode.ANDROID,"a","b",false,null).result==SerialResult.WRONG_SN;
        assert new SerialCheck(Mode.AE5,"a","a",true,"AWAKEN").result==SerialResult.MATCH;
        assert wrongCar.result==SerialResult.WRONG_SN;
        assert new SerialCheck(Mode.ANDROID,"a","a",true,"AWAKEN").result==SerialResult.CLIENT_AWAKEN_UNSUPPORTED;
        assert both.result==SerialResult.CLIENT_UNKNOWN;
        assert SerialCheck.empty().result==SerialResult.EMPTY_REQUEST&&!SerialCheck.empty().passed();
        assert SerialCheck.malformed().result==SerialResult.MALFORMED_JSON&&!SerialCheck.malformed().passed();
        int port;
        try(ServerSocket owner=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){
            port=owner.getLocalPort();
            reject(()->checkLocalPort(port));
        }
        checkLocalPort(port);
        checkLocalPort(port);
        // Exercise simultaneous conflicts and incremental release on private test ports.
        InetAddress loop=InetAddress.getByName("127.0.0.1");
        int[] checks;
        try(ServerSocket media=new ServerSocket(0,1,loop);ServerSocket video=new ServerSocket(0,1,loop)){
            try(ServerSocket control=new ServerSocket(0,1,loop)){
                checks=new int[]{control.getLocalPort(),media.getLocalPort(),video.getLocalPort()};
            }
            Ports blocked=Ports.check(null,checks,PxcWire::checkLocalPort,BindException.class::isInstance);
            assert blocked.blocked()&&!blocked.clear()&&blocked.failed.isEmpty();
            assert blocked.busy.equals(checks[1]+"、"+checks[2]);
            media.close();
            Ports partial=Ports.check(null,checks,PxcWire::checkLocalPort,BindException.class::isInstance);
            assert partial.busy.equals(String.valueOf(checks[2]));
        }
        assert Ports.check(null,checks,PxcWire::checkLocalPort,BindException.class::isInstance).clear();
        Ports mix=Ports.check(loop,Mode.ANDROID.callbackPorts(),p->{
            if(p==10922)throw new SecurityException();
            if(p==10921)throw new IOException("network changed");
            if(p==10920)throw new BindException();
        },BindException.class::isInstance);
        assert mix.local==loop&&!mix.clear()&&mix.busy.equals("10920")&&mix.failed.equals("10922、10921");
        Ports denied=Ports.check(null,Mode.ANDROID.callbackPorts(),p->{throw new SecurityException();},e->false);
        assert !denied.blocked()&&!denied.clear()&&!denied.problem().contains("被占用");
        assert ANNOUNCE==10930;
        assert MEDIA_GRACE_MS==5000;
        for(Mode mode:Mode.values()){
            assert waitForMedia(mode,false,new EOFException())==(mode!=Mode.LEGACY);
            assert waitForMedia(mode,false,new SocketException())==(mode!=Mode.LEGACY);
            assert !waitForMedia(mode,true,new EOFException());
            assert !waitForMedia(mode,false,new IOException("order"));
            int[] callbacks=mode.callbackPorts();
            assert Arrays.equals(callbacks,mode==Mode.LEGACY?
                new int[]{10922,10711,10710}:new int[]{10922,10921,10920});
            for(int p:callbacks)assert p!=ANNOUNCE;
        }
        InetAddress local=InetAddress.getByName("192.168.49.2");
        InetAddress client=InetAddress.getByName("192.168.49.6");
        assert advertised(client,client,10930)&&advertised(client,client,10939);
        assert !advertised(client,local,10930)&&!advertised(client,client,10940)&&!advertised(client,client,10929);
        InetAddress router=InetAddress.getByName("192.168.49.1");
        assert wlanLabel(false,"home-example").equals("普通 Wi-Fi · 车机未核实");
        assert wlanLabel(false,"ZEEHO-example").equals("可能是车机热点 · 未核实");
        assert wlanLabel(false,null).contains("未提供网络名称");
        assert wlanLabel(false,"<unknown ssid>").equals(wlanLabel(false,null));
        assert wlanLabel(true,"home-example").equals("指定的 Wi-Fi 热点 · 车机未核实");
        assert dhcpFallback(local,24,Collections.emptyList(),router).equals(router);
        assert dhcpFallback(local,24,Collections.singletonList(router),client)==null;
        assert dhcpFallback(local,24,Collections.singletonList(router),router)==null;
        assert dhcpFallback(local,24,Collections.emptyList(),local)==null;
        assert dhcpFallback(local,24,Collections.emptyList(),null)==null;
        assert dhcpFallback(local,24,Collections.emptyList(),InetAddress.getByName("192.168.0.1"))==null;
        assert dhcpFallback(local,24,Collections.singletonList(InetAddress.getByName("0.0.0.0")),router).equals(router);
        assert sameSubnet(local,24,router,local,24);
        assert !sameSubnet(local,24,router,client,24);
        assert !sameSubnet(local,24,router,local,25);
        assert !sameSubnet(local,24,InetAddress.getByName("192.168.48.1"),local,24);
        assert pairingTarget(null,router,client)&&pairingTarget("sample",router,router);
        assert !pairingTarget("sample",router,client)&&!pairingTarget("sample",null,router);
        assert !pairingTarget("",router,router);
        assert gateways(local,24,Collections.emptyList()).isEmpty();
        assert gateways(local,24,Arrays.asList(null,local,InetAddress.getByName("192.168.49.255"))).isEmpty();
        assert gateways(local,24,Arrays.asList(local,router,router,InetAddress.getByName("192.168.1.1")))
            .equals(Collections.singleton(router));
        assert new ArrayList<>(gateways(local,24,Arrays.asList(router,client,router)))
            .equals(Arrays.asList(router,client));
        assert suggestion(local,24,client).equals(client);
        assert suggestion(local,24,local)==null;
        assert suggestion(local,24,null)==null;
        assert suggestion(local,24,InetAddress.getByName("192.168.1.1"))==null;
        assert suggestion(local,24,InetAddress.getByName("192.168.49.255"))==null;
        assert suggestion(local,24,InetAddress.getByName("::1"))==null;
        assert retryConnect(new SocketTimeoutException())&&retryConnect(new ConnectException());
        assert retryConnect(new NoRouteToHostException());
        assert !retryConnect(new BindException())&&!retryConnect(new EOFException());
        assert !connectError(new ConnectException("192.168.49.6")).contains("192.168");
        assert !connectError(new SocketTimeoutException()).equals(connectError(new ConnectException()));
        assert peer(local,24,"192.168.49.1").getHostAddress().equals("192.168.49.1");
        for(String host:new String[]{"localhost","127.0.0.1","192.168.49.2","192.168.49.255","192.168.49.0",
            "192.168.49.01","192.168.48.1","192.168.49.256","192.168.49.1:10930","8.8.8.8"})
            reject(()->peer(local,24,host));
        ByteArrayOutputStream raw=new ByteArrayOutputStream();
        write(raw,true,0x70000010,9,bytes("{}\0"));
        byte[] packet=raw.toByteArray();
        Frame frame=read(input(packet),true);
        assert frame.op==0x70000010&&frame.id==9&&frame.text().equals("{}");
        for(int i=0;i<packet.length;i++){
            byte[] shortPacket=Arrays.copyOf(packet,i);
            reject(()->read(input(shortPacket),true));
        }
        packet[8]^=1;reject(()->read(input(packet),true));
        reject(()->write(raw,false,0,0,new byte[8193]));
        reject(()->write(raw,true,0,0,new byte[65521]));
        raw.reset();write(raw,false,0x72,1,EMPTY);
        assert pull(input(raw.toByteArray()),Mode.ANDROID);
        raw.reset();write(raw,false,112,7,EMPTY);write(raw,false,114,11,EMPTY);
        DataInputStream pulls=input(raw.toByteArray());
        assert !pull(pulls,Mode.ANDROID)&&pull(pulls,Mode.ANDROID);
        reject(()->pull(input(raw.toByteArray()),Mode.ZEEHO)); // non-zero reset ID
        raw.reset();write(raw,false,112,0,new byte[]{1});
        reject(()->pull(input(raw.toByteArray()),Mode.ZEEHO));
        raw.reset();write(raw,false,112,0,EMPTY);write(raw,false,114,0,EMPTY);
        DataInputStream nativePulls=input(raw.toByteArray());
        assert !pull(nativePulls,Mode.ZEEHO)&&pull(nativePulls,Mode.ZEEHO)&&nativePulls.available()==0;
        reject(()->pull(input(raw.toByteArray()),Mode.AE5));
        raw.reset();write(raw,false,0x72,1,EMPTY);
        byte[] headers={0,0,0,1,103,22,0,0,1,104,34};
        byte[] idr={0,0,1,101,9};
        byte[] key=firstAccessUnit(idr,headers);
        assert randomAccess(key)&&firstAccessUnit(key,headers)==key;
        reject(()->firstAccessUnit(idr,null));
        reject(()->firstAccessUnit(idr,new byte[]{0,0,1,103,22}));
        reject(()->firstAccessUnit(idr,new byte[]{0,0,1,104,34}));
        assert Arrays.equals(key,new byte[]{0,0,0,1,103,22,0,0,1,104,34,0,0,1,101,9});
        reject(()->firstAccessUnit(new byte[]{0,0,1,65,9},headers));
        assert !randomAccess(new byte[]{0,0,1,101,0,0,1,103,0,0,1,104});
        assert backoff(1)==500&&backoff(2)==1000&&backoff(3)==2000&&backoff(12)==4000;
        assert callbackMatches(local,client,local,client);
        assert !callbackMatches(local,client,local,router)&&!callbackMatches(local,client,router,client);
        reject(()->pull(input(raw.toByteArray()),Mode.AE5));
        raw.reset();write(raw,false,0x72,0,EMPTY);
        pull(input(raw.toByteArray()),Mode.AE5);
        raw.reset();write(raw,false,0x72,2,new byte[1]);
        for(Mode mode:Mode.values())reject(()->pull(input(raw.toByteArray()),mode));
        byte[] proof=new byte[256];new Random(13).nextBytes(proof);
        assert Mode.ZEEHO.display()==null&&Mode.ZEEHO.prefix()&&!Mode.ZEEHO.requiresMirror();
        assert Mode.ZEEHO.compatible&&Mode.ZEEHO.strictPull();
        assert zeehoMatches("ZEEHO-ABC123","ZEEHO-ABC123");
        assert !zeehoMatches("ZEEHO-ABC123","ZEEHO-ABC456");
        assert zeehoMatches(null,"ZEEHO-1122bb");
        assert !zeehoMatches(null,"Android")&&!zeehoMatches(null,"CFDL01-bAf0")&&!zeehoMatches(null,null);
        assert Mode.AE5.display()==null&&Mode.AE5.prefix()&&Mode.AE5.requiresMirror()&&!Mode.AE5.compatible;
        assert Mode.LEGACY.requiresMirror()&&!Mode.ANDROID.requiresMirror()&&!Mode.COMPAT.requiresMirror();
        assert ae5Name("ZEEHO-a1B2c3","ZEEHO-a1B2c3")&&ae5Name("ZEEHO-a1B2c3","CFDL01-bAf0");
        assert !ae5Name("ZEEHO-a1B2c3","ZEEHO-001122")&&!ae5Name("Other","CFDL01-1122");
        assert ae5Name(null,"ZEEHO-123abc")&&ae5Name(null,"CFDL99-fabc");
        assert !ae5Name(null,"Android")&&!ae5Name(null,null)&&!ae5Name(null,"ZEEHO-123xyz");
        assert Mode.ANDROID.mediaPort()==10921&&!Mode.ANDROID.prefix();
        assert Mode.LEGACY.videoPort()==10710&&Mode.LEGACY.prefix();
        assert Mode.FULL.fullscreen("fullscreen")&&!Mode.FULL.fullscreen(null)&&!Mode.FULL.fullscreen("original");
        reject(()->Mode.ANDROID.fullscreen("fullscreen"));
        reject(()->Mode.FULL.fullscreen("invalid"));
        Output screen=new Output(true,60),original=new Output(false,30);
        for(Mode mode:new Mode[]{Mode.ANDROID,Mode.ZEEHO}){
            assert "fullscreen".equals(screen.display(mode))&&screen.confirmed(mode,"fullscreen");
            assert !screen.confirmed(mode,null)&&!screen.confirmed(mode,"original");
            reject(()->screen.confirmed(mode,"unexpected"));
            reject(()->original.confirmed(mode,"fullscreen"));
            assert java.util.Objects.equals(original.display(mode),mode.display());
        }
        for(int height:new int[]{480,488,600}){
            Profile fast=new Profile(height,60,6291456),slow=new Profile(height,30,6291456);
            assert screen.limit(slow,0).same(fast)&&screen.limit(slow,30).same(slow);
            assert original.limit(fast,60).same(slow)&&screen.limit(fast,60).same(fast);
            assert screen.limit(new Profile(height,25,3000000),25).fps==25;
            assert screen.limit(slow,4).fps==4;
        }
        for(Mode mode:new Mode[]{Mode.COMPAT,Mode.FULL}){
            assert mode.videoPort()==10920&&mode.mediaPort()==10921&&mode.prefix();
        }
        for(int height:new int[]{480,488,600}){
            java.nio.ByteBuffer b=buffer(288).putShort((short)1024).putShort((short)height);
            b.putInt(60).putInt(2).putInt(20,8000000).position(32);b.put(proof);
            if(height==600){
                Profile ae5=ae5Media(b.array(),proof);
                assert ae5.height==600&&ae5.fps==25&&ae5.bitrate==3750000;
                assert Arrays.equals(ae5.reply(),new byte[]{2,0,0,0,0,4,88,2});
            }else reject(()->ae5Media(b.array(),proof));
            Profile p=compatibleMedia(b.array(),proof,true);
            assert p.height==height&&p.fps==60&&p.bitrate==6291456&&p.canReduce();
            assert Arrays.equals(p.reply(),buffer(8).putInt(2).putShort((short)1024).putShort((short)height).array());
            Profile reduced=compatibleMedia(b.array(),proof,false);
            assert p.standard().same(reduced)&&reduced.fps==30&&reduced.bitrate==3000000&&!reduced.canReduce();
            b.putInt(4,25).putInt(20,1100000);
            p=compatibleMedia(b.array(),proof,true);
            assert p.fps==25&&p.bitrate==1100000&&p.same(p.standard());
            b.putInt(4,Integer.MAX_VALUE).putInt(20,-1);
            assert compatibleMedia(b.array(),proof,true).same(new Profile(height,30,3000000));
            b.putInt(8,3);reject(()->ae5Media(b.array(),proof));reject(()->compatibleMedia(b.array(),proof,true));
            b.putInt(8,2).put(42,(byte)(b.get(42)^1));reject(()->compatibleMedia(b.array(),proof,true));
            reject(()->compatibleMedia(Arrays.copyOf(b.array(),32),proof,true));
        }
        for(int height:new int[]{480,488,600}){
            for(int size:new int[]{30,32,288}){
                java.nio.ByteBuffer offer=buffer(size).putShort((short)1024).putShort((short)height)
                    .putInt(30).putInt(2).putInt(20,6291456);
                if(size>32){offer.position(32);offer.put(proof);}
                Profile p=androidMedia(offer.array(),proof);
                assert p.width==1024&&p.height==height&&p.fps==30&&p.bitrate==6291456;
                byte[] reply=p.androidReply();
                assert reply.length==9&&Arrays.equals(reply,new byte[]{2,0,0,0,0,4,(byte)height,(byte)(height>>8),0});
            }
        }
        for(int size:new int[]{30,32}){
            byte[] offer=buffer(size).putShort((short)1024).putShort((short)480).putInt(60).putInt(2).array();
            offer[29]=1;
            Profile accepted=androidMedia(offer,proof);
            assert accepted.width==1024&&accepted.height==480&&accepted.fps==60;
            assert Arrays.equals(accepted.androidReply(),new byte[]{2,0,0,0,0,4,(byte)224,1,0});
            byte[] alt=buffer(size).putShort((short)1280).putShort((short)720).putInt(25).putInt(2).putInt(20,3750000).array();
            assert androidMedia(alt,proof).same(new Profile(1280,720,25,3750000));
            alt[0]=1;reject(()->androidMedia(alt,proof));
            reject(()->media(offer,proof));reject(()->ae5Media(offer,proof));
            offer[8]=3;reject(()->androidMedia(offer,proof));
        }
        reject(()->androidMedia(new byte[29],proof));
        reject(()->androidMedia(new byte[30],proof));
        for(int height:new int[]{480,488,600}){
            for(byte[] echo:new byte[][]{proof,Base64.getEncoder().encode(proof)}){
                byte[] config=buffer(32+echo.length).putShort((short)1024).putShort((short)height)
                    .put(new byte[28]).put(echo).array();
                assert androidMedia(config,proof).same(new Profile(1024,height,30,3000000));
                assert Arrays.equals(media(config,proof),new byte[]{2,0,0,0,0,4,88,2});
                if(height==600)assert ae5Media(config,proof)==Profile.AE5;
                config[32]^=1;reject(()->ae5Media(config,proof));reject(()->media(config,proof));reject(()->androidMedia(config,proof));
                config[32]^=1;config[0]=1;reject(()->media(config,proof));
            }
        }
        reject(()->media(new byte[32],proof));
        reject(()->zeehoMedia(new byte[32],proof));
        for(int height:new int[]{480,488,600}){
            byte[] data=buffer(288).putShort((short)1024).putShort((short)height)
                .putInt(60).putInt(2).putInt(20,8000000).array();
            System.arraycopy(proof,0,data,32,256);
            assert zeehoMedia(data,proof).same(new Profile(height,60,6291456));
            data[8]=3;reject(()->zeehoMedia(data,proof));
            data[8]=2;data[32]^=1;reject(()->zeehoMedia(data,proof));
        }
        raw.reset();DataOutputStream out=new DataOutputStream(raw);
        video(out,new byte[]{0,0,1,103,42},true);
        video(out,new byte[]{0,0,0,1,65},false);
        assert Arrays.equals(raw.toByteArray(),new byte[]{0,0,0,0,0,0,0,0,6,0,0,0,0,0,0,1,103,42,5,0,0,0,0,0,0,1,65});
        reject(()->video(out,new byte[10],false));
        raw.reset();
        byte[] reusable={0,0,1,65,45,61,62,63};
        video(out,reusable,5,false);
        assert Arrays.equals(raw.toByteArray(),new byte[]{6,0,0,0,0,0,0,1,65,45});
        reject(()->video(out,reusable,4,false));
        reject(()->video(out,reusable,9,false));
        Output priority=new Output(true,60,true);
        assert priority.priority&&!new Output(true,30,true).priority;
        assert priority.limit(new Profile(600,30,3000000),30).fps==30;
        System.out.println("PXC port roles, media grace, address, framing, media echo, display size, video prefix and invalid requests passed");
    }
}
