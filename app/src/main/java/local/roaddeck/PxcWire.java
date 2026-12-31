package local.roaddeck;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Framing for the PXC interoperability trial. No socket discovery or Android dependencies. */
final class PxcWire {
    static final int ANNOUNCE=10930,CONTROL=10922,MEDIA=10711,VIDEO=10710;
    static final int ANDROID_MEDIA=10921,ANDROID_VIDEO=10920;
    static final int MEDIA_GRACE_MS=5000;
    static boolean waitForMedia(Mode mode,boolean started,Exception cause){
        return mode!=Mode.LEGACY&&!started&&(cause instanceof EOFException||cause instanceof SocketException);
    }
    static final String CAST_CLIENT="vehicle_cast",EASY_CLIENT="easy_conn";
    // Return only fixed descriptions. Neither raw fields nor fragments belong in the log.
    enum SerialResult {
        MATCH, MISSING_QR_SN, WRONG_SN, EMPTY_REQUEST, MALFORMED_JSON,
        CLIENT_EASYCONN, CLIENT_AWAKEN_UNSUPPORTED, CLIENT_UNKNOWN
    }
    static final class SerialCheck {
        final SerialResult result;
        final boolean serialOk,clientOk,checkBinding;
        private final boolean easyConn;
        private SerialCheck(SerialResult invalid){
            if(invalid!=SerialResult.EMPTY_REQUEST&&invalid!=SerialResult.MALFORMED_JSON)
                throw new IllegalArgumentException();
            result=invalid;
            serialOk=clientOk=checkBinding=easyConn=false;
            detail=invalid==SerialResult.EMPTY_REQUEST?"车机核对请求为空":"车机核对请求格式异常";
        }
        static SerialCheck empty(){return new SerialCheck(SerialResult.EMPTY_REQUEST);}
        static SerialCheck malformed(){return new SerialCheck(SerialResult.MALFORMED_JSON);}
        final String detail;
        SerialCheck(Mode mode,String expected,Object requested,boolean hasClient,Object client){
            boolean hasSerial=expected!=null&&!expected.trim().isEmpty();
            serialOk=hasSerial&&expected.equals(requested);
            // An omitted client_set has always meant the default. Explicit null is invalid.
            // AWAKEN is an explicit AE5 client type, independent of the Android app label.
            boolean awaken=hasClient&&"AWAKEN".equals(client);
            easyConn=hasClient&&EASY_CLIENT.equals(client);
            clientOk=!hasClient||CAST_CLIENT.equals(client)||(awaken&&mode==Mode.AE5)
                ||(easyConn&&mode==Mode.ANDROID);
            // Unsupported clients take precedence even when the stored or requested SN is absent.
            if(!clientOk)result=awaken?SerialResult.CLIENT_AWAKEN_UNSUPPORTED:
                easyConn?SerialResult.CLIENT_EASYCONN:SerialResult.CLIENT_UNKNOWN;
            else result=!hasSerial?SerialResult.MISSING_QR_SN:serialOk?SerialResult.MATCH:SerialResult.WRONG_SN;
            String serialState;
            if(!hasSerial)serialState="未绑定";
            else if(requested==null)serialState="车机未提供";
            else if(!(requested instanceof String))serialState="车机字段格式异常";
            else if(((String)requested).trim().isEmpty())serialState="车机返回空值";
            else if(serialOk)serialState="一致";
            else if(expected.equalsIgnoreCase((String)requested))serialState="不一致（大小写不同）";
            else if(expected.trim().equals(((String)requested).trim()))serialState="不一致（首尾空白不同）";
            else if(expected.length()!=((String)requested).length())serialState="不一致（长度不同）";
            else serialState="不一致（长度相同）";
            String clientState=!hasClient?"未指定，沿用默认":
                awaken?(clientOk?"支持（AWAKEN）":"不支持（AWAKEN）"):
                easyConn?(clientOk?"支持（EasyConn）":"不支持（EasyConn）"):
                clientOk?"支持（vehicle_cast）":
                !(client instanceof String)?"字段格式异常":((String)client).trim().isEmpty()?"空值":"不支持";
            detail="序列号"+serialState+" · 互联类型"+clientState;
            checkBinding=clientOk&&!serialOk&&(!hasSerial||
                requested instanceof String&&!((String)requested).trim().isEmpty());
        }
        boolean passed(){return serialOk&&clientOk;}
        // Select a known response type only after the expected serial has matched.
        String replyClient(){
            if(!passed())throw new IllegalStateException("unverified serial");
            return easyConn?EASY_CLIENT:CAST_CLIENT;
        }
        String diagnostic(){return "[serial] "+result.name();}
        String failure(){
            if(!clientOk)return detail+"。请查看投屏记录";
            return detail+(checkBinding?"。本次投屏已停止，请核对已存热点与仪表是否匹配":"。请重新打开仪表投屏页后重试");
        }
    }
    enum Mode {
        ANDROID("Android 互联",false), AE5("AE5 专用 · 1024×600 · 25 帧",false),
        ZEEHO("极核原生互联",true), COMPAT("仪表兼容",true),
        FULL("兼容 · 全屏优先",true), LEGACY("原版 PXC",false);
        final String label;
        final boolean compatible;
        Mode(String label,boolean compatible){this.label=label;this.compatible=compatible;}
        int mediaPort(){return this==LEGACY?MEDIA:ANDROID_MEDIA;}
        int videoPort(){return this==LEGACY?VIDEO:ANDROID_VIDEO;}
        // ANNOUNCE is a destination on the head unit, never a phone listener.
        int[] callbackPorts(){return new int[]{CONTROL,mediaPort(),videoPort()};}
        boolean requiresMirror(){return this==LEGACY||this==AE5;}
        boolean strictPull(){return this==AE5||this==ZEEHO;}
        boolean prefix(){return this!=ANDROID;}
        String display(){return this==FULL?"fullscreen":this==ANDROID?"original":null;}
        boolean fullscreen(String accepted)throws IOException{
            if(this==LEGACY||accepted==null||"original".equals(accepted))return false;
            if(this==FULL&&"fullscreen".equals(accepted))return true;
            throw new IOException("display");
        }
    }
    // A display request is separate from the protocol, identity checks and frame format.
    static final class Output {
        static final Output UNCHANGED=new Output(false,0);
        final boolean full;
        final int fps;
        final boolean priority;
        Output(boolean full,int fps){this(full,fps,false);}
        Output(boolean full,int fps,boolean priority){
            if(fps!=0&&fps!=30&&fps!=60)throw new IllegalArgumentException("fps");
            this.full=full;this.fps=fps;this.priority=priority&&fps==60;
        }
        String label(){return (full?"全屏优先 1024×600":"原始比例")+" · 最高 "+fps+" FPS"+(priority?" · 帧率优先":"");}
        String display(Mode mode){
            return full&&(mode==Mode.ANDROID||mode==Mode.ZEEHO)?"fullscreen":mode.display();
        }
        boolean confirmed(Mode mode,String reply)throws IOException{
            if("fullscreen".equals(display(mode))&&"fullscreen".equals(reply))return true;
            return mode.fullscreen(reply);
        }
        Profile limit(Profile offered,int advertisedFps){
            if(fps==0)return offered;
            // Zero means unspecified. Never override a lower positive receiver limit.
            int rate=advertisedFps==0?fps:Math.min(fps,offered.fps);
            if(advertisedFps>0)rate=Math.min(rate,advertisedFps);
            return rate==offered.fps?offered:new Profile(offered.width,offered.height,rate,offered.bitrate);
        }
    }
    /** One immutable encoder configuration per stream. Keep desktop and old modes unchanged. */
    static final class Profile {
        static final Profile DEFAULT=new Profile(CastSize.HEIGHT,30,3000000);
        static final Profile AE5=new Profile(600,25,3750000);
        final int width,height,fps,bitrate;
        Profile(int height,int fps,int bitrate){this(CastSize.WIDTH,height,fps,bitrate);}
        Profile(int width,int height,int fps,int bitrate){
            this.width=width;this.height=height;this.fps=fps;this.bitrate=bitrate;
        }
        Profile standard(){
            return new Profile(width,height,Math.min(30,fps),Math.min(3000000,bitrate));
        }
        boolean canReduce(){return fps>30||bitrate>3000000;}
        boolean same(Profile p){return width==p.width&&height==p.height&&fps==p.fps&&bitrate==p.bitrate;}
        byte[] reply(){return buffer(8).putInt(2).putShort((short)width).putShort((short)height).array();}
        byte[] androidReply(){return Arrays.copyOf(reply(),9);}
        String label(){return width+"×"+height+" · "+fps+" fps · "+bitrate/1000+" kbps";}
    }
    // AE5 / AE5i Pro uses the newer ZEEHO_TCP exchange, not the compact Android offer.
    static boolean ae5Name(String selected,Object reported){
        if(!(reported instanceof String))return false;
        String name=(String)reported;
        String pattern="ZEEHO-[0-9a-fA-F]{6}";
        if(selected!=null&&!selected.matches(pattern))return false;
        return name.matches("CFDL[0-9]{2}-[0-9a-fA-F]{4}")||
            (selected==null?name.matches(pattern):selected.equals(name));
    }
    static boolean zeehoName(Object name){
        return name instanceof String&&((String)name).matches("ZEEHO-[0-9a-fA-F]{6}");
    }
    static boolean zeehoMatches(String selected,Object reported){
        return zeehoName(reported)&&(selected==null||selected.equals(reported));
    }
    static Profile ae5Media(byte[] data,byte[] proof)throws IOException{
        if(data.length<=32)throw new IOException("missing echo");
        ByteBuffer offer=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        if(offer.getShort(0)!=CastSize.WIDTH||offer.getShort(2)!=Profile.AE5.height)
            throw new IOException("resolution");
        int codec=offer.getInt(8);
        if(codec!=0&&codec!=2)throw new IOException("codec");
        media(data,proof);
        return Profile.AE5;
    }
    // 10921 compatibility framing requires the full session echo, even on a repeated offer.
    static Profile compatibleMedia(byte[] data,byte[] proof,boolean auto)throws IOException{
        media(data,proof);
        ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int codec=b.getInt(8),fps=b.getInt(4),rate=b.getInt(20);
        if(codec!=0&&codec!=2)throw new IOException("codec");
        if(fps<5||fps>60)fps=30;
        if(rate<250000||rate>8000000)rate=3000000;
        Profile negotiated=new Profile(b.getShort(2),fps,Math.min(rate,6291456));
        return auto?negotiated:negotiated.standard();
    }
    // ZEEHO_TCP uses the complete session echo and an eight-byte configuration reply.
    // Keep the AE5 dimensions bounded even when the phone can encode larger displays.
    static Profile zeehoMedia(byte[] data,byte[] proof)throws IOException{
        if(data.length<=32)throw new IOException("missing echo");
        return compatibleMedia(data,proof,true);
    }
    private static boolean announcementPort(int port){
        return port>=ANNOUNCE&&port<=ANNOUNCE+9;
    }
    static boolean advertised(InetAddress target,InetAddress service,int port){
        return target!=null&&target.equals(service)&&announcementPort(port);
    }
    // EasyConn firmware may bind the next slot. Follow CastStatusSocket (37ed305)
    // only before the first successful TCP connection to the selected head unit.
    static final class ZeehoAnnouncement {
        private final ArrayDeque<Integer> remaining=new ArrayDeque<>();
        private boolean retriedRoute;
        private int port;
        ZeehoAnnouncement(int preferred){
            port=announcementPort(preferred)?preferred:ANNOUNCE;
            for(int p=ANNOUNCE;announcementPort(p);p++)if(p!=port)remaining.add(p);
        }
        int port(){return port;}
        boolean retry(IOException error){
            if(!retriedRoute&&(error instanceof SocketTimeoutException||error instanceof NoRouteToHostException)){
                retriedRoute=true;
                return true;
            }
            if(!(error instanceof ConnectException)||remaining.isEmpty())return false;
            port=remaining.removeFirst();
            return true;
        }
    }
    // Test local ownership only. Never connect, accept a client or bind a LAN interface.
    static void checkLocalPort(int port)throws IOException{
        InetAddress loop=InetAddress.getByAddress(new byte[]{127,0,0,1});
        try(ServerSocket listener=new ServerSocket()){
            listener.setReuseAddress(true);
            listener.bind(new InetSocketAddress(loop,port),1);
        }
    }
    // A failed bind is not necessarily a conflict (permissions, lost interface, etc.).
    interface PortBinder { void bind(int port)throws IOException; }
    static final class Ports {
        final InetAddress local;
        final String busy,failed;
        private Ports(InetAddress local,String busy,String failed){
            this.local=local;this.busy=busy;this.failed=failed;
        }
        boolean blocked(){return !busy.isEmpty();}
        boolean clear(){return !blocked()&&failed.isEmpty();}
        String problem(){
            String conflict=blocked()?"手机投屏端口 "+busy+" 被占用":"";
            if(failed.isEmpty())return conflict;
            return conflict+(blocked()?"。":"")+"无法检查 "+failed+"，请核对手机网络和权限";
        }
        static Ports check(InetAddress local,int[] ports,PortBinder binder,java.util.function.Predicate<IOException> occupied){
            StringJoiner busy=new StringJoiner("、"),failed=new StringJoiner("、");
            for(int port:ports){
                try{binder.bind(port);}
                catch(IOException error){(occupied.test(error)?busy:failed).add(String.valueOf(port));}
                catch(SecurityException denied){failed.add(String.valueOf(port));}
            }
            return new Ports(local,busy.toString(),failed.toString());
        }
        // A null address means a menu hint on loopback. After a real bind failure,
        // recheck the same local address without listening or contacting a peer.
        static Ports preview(InetAddress local,java.util.function.Predicate<IOException> occupied){
            return check(local,Mode.ANDROID.callbackPorts(),port->{
                if(local==null){checkLocalPort(port);return;}
                try(Socket probe=new Socket()){
                    probe.setReuseAddress(true);
                    probe.bind(new InetSocketAddress(local,port));
                }
            },occupied);
        }
    }
    static final byte[] EMPTY=new byte[0];
    static final class Frame {
        final int op,id;
        final byte[] data;
        Frame(int op,int id,byte[] data){this.op=op;this.id=id;this.data=data;}
        String text(){
            int end=data.length;
            while(end>0&&data[end-1]==0)end--;
            return new String(data,0,end,StandardCharsets.UTF_8);
        }
    }
    static byte[] bytes(String text){return text.getBytes(StandardCharsets.UTF_8);}
    static ByteBuffer buffer(int size){return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);}
    static Frame read(DataInputStream in,boolean control)throws IOException{
        int op,size,id;
        if(control){
            op=Integer.reverseBytes(in.readInt());
            int n=Integer.reverseBytes(in.readInt());
            if(n<16||n>65536||Integer.reverseBytes(in.readInt())!=(op^n))throw new IOException("control");
            size=n-16;
        }else{
            op=Short.toUnsignedInt(Short.reverseBytes(in.readShort()));
            size=Short.toUnsignedInt(Short.reverseBytes(in.readShort()));
            if(size>8192)throw new IOException("media");
        }
        id=Integer.reverseBytes(in.readInt());
        byte[] data=new byte[size];
        in.readFully(data);
        return new Frame(op,id,data);
    }
    static void write(OutputStream out,boolean control,int op,int id,byte[] data)throws IOException{
        if(data.length>(control?65520:8192))throw new IOException("size");
        int n=data.length+(control?16:8);
        ByteBuffer buf=buffer(n);
        if(control)buf.putInt(op).putInt(n).putInt(op^n);
        else buf.putShort((short)op).putShort((short)data.length);
        buf.putInt(id).put(data);
        synchronized(out){out.write(buf.array());out.flush();}
    }
    // A reset (112) does not grant a frame. Only a complete empty 114 request does.
    static boolean pull(DataInputStream in,Mode mode)throws IOException{
        Frame f=read(in,false);
        if(f.data.length!=0||(mode.strictPull()&&f.id!=0))throw new IOException("video");
        if(f.op==0x70&&(mode==Mode.ANDROID||mode==Mode.ZEEHO))return false;
        if(f.op!=0x72)throw new IOException("video");
        return true;
    }
    // Require SPS then PPS before the first IDR. A codec flag alone does not prove it.
    static boolean randomAccess(byte[] packet){
        boolean sps=false,pps=false;
        for(int i=2;i+1<packet.length;i++){
            if(packet[i]!=1||packet[i-1]!=0||packet[i-2]!=0)continue;
            int type=packet[++i]&31;
            if(type==7)sps=true;
            else if(type==8&&sps)pps=true;
            else if(type>=1&&type<=5)return type==5&&pps;
        }
        return false;
    }
    // A single encoder thread owns this buffer until its synchronous send finishes.
    // Codec config and partial output buffers belong to the same access unit.
    static final class AccessUnit extends ByteArrayOutputStream {
        private static final int MAX=2*1024*1024;
        AccessUnit(){super(65536);}
        byte[] storage(){return buf;}
        void append(ByteBuffer source,int offset,int length){
            if(source==null||offset<0||length<0||length>MAX-count||offset>source.capacity()-length)
                throw new IllegalStateException("invalid AVC buffer");
            int end=count+length;
            if(end>buf.length)buf=Arrays.copyOf(buf,Math.min(MAX,Math.max(end,buf.length*2)));
            source.limit(offset+length);source.position(offset);
            source.get(buf,count,length);
            count=end;
        }
    }
    static byte[] firstAccessUnit(byte[] packet,byte[] config)throws IOException{
        if(randomAccess(packet))return packet;
        if(config!=null&&config.length>0&&config.length<=65536&&packet.length<=2097152-config.length){
            byte[] joined=Arrays.copyOf(config,config.length+packet.length);
            System.arraycopy(packet,0,joined,config.length,packet.length);
            if(randomAccess(joined))return joined;
        }
        throw new IOException("missing AVC random access unit");
    }
    static void video(DataOutputStream out,byte[] frame,boolean first)throws IOException{
        video(out,frame,frame.length,first);
    }
    static void video(DataOutputStream out,byte[] frame,int length,boolean first)throws IOException{
        if(length<5||length>frame.length||length>2097152||frame[0]!=0||frame[1]!=0)throw new IOException("H264");
        boolean pad=frame[2]==1;
        if(!pad&&(frame[2]!=0||frame[3]!=1))throw new IOException("Annex B");
        if(first)out.writeLong(0);
        out.writeInt(Integer.reverseBytes(length+(pad?1:0)));
        if(pad)out.writeByte(0);
        out.write(frame,0,length);
        out.flush();
    }
    // Android's traditional stream has a compact capture offer and no frame index.
    // Never reinterpret a failed legacy echo as a compact offer.
    static Profile androidMedia(byte[] data,byte[] proof)throws IOException{
        if(data.length<30)throw new IOException("format");
        ByteBuffer offer=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int width=Short.toUnsignedInt(offer.getShort()),height=Short.toUnsignedInt(offer.getShort());
        if(width<16||height<16||width>4096||height>4096||(width&1)!=0||(height&1)!=0)
            throw new IOException("resolution");
        int fps=offer.getInt(4),bitrate=offer.getInt(20);
        if(fps==0)fps=Profile.DEFAULT.fps;
        if(bitrate==0)bitrate=Profile.DEFAULT.bitrate;
        if(fps<1||fps>120||bitrate<1||bitrate>100000000)throw new IOException("format");
        int codec=offer.getInt(8);
        if(codec!=0&&codec!=2)throw new IOException("codec");
        if(data.length>32)checkEcho(data,proof);
        else if(data.length==31||data.length==32&&offer.getShort(30)!=0)throw new IOException("format");
        return new Profile(width,height,fps,bitrate);
    }
    static byte[] media(byte[] data,byte[] proof)throws IOException{
        checkEcho(data,proof);
        ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int w=b.getShort(),h=b.getShort();
        if(w!=1024||(h!=480&&h!=488&&h!=600))throw new IOException("resolution");
        return Profile.DEFAULT.reply();
    }
    private static void checkEcho(byte[] data,byte[] proof)throws IOException{
        if(data.length<=32||proof==null||proof.length!=256)throw new IOException("identity");
        byte[] tail=Arrays.copyOfRange(data,32,data.length);
        if(tail.length!=proof.length){
            int n=tail.length;
            while(n>0&&tail[n-1]==0)n--;
            try{tail=Base64.getDecoder().decode(Arrays.copyOf(tail,n));}
            catch(IllegalArgumentException invalid){throw new IOException("identity");}
        }
        if(!java.security.MessageDigest.isEqual(proof,tail))throw new IOException("identity");
    }
    static boolean transientLoss(Throwable cause){
        // An orderly EOF may be the rider closing projection on the head unit.
        return cause instanceof SocketTimeoutException||cause instanceof SocketException
            &&!(cause instanceof ConnectException)&&!(cause instanceof BindException);
    }
    static boolean reconnect(boolean pinned,boolean sent,boolean loss,int attempts){
        return pinned&&sent&&loss&&attempts<2;
    }
    static int backoff(int failures){
        return 500<<Math.min(3,Math.max(0,failures-1));
    }
    static boolean callbackMatches(InetAddress local,InetAddress peer,InetAddress bound,InetAddress remote){
        return local!=null&&peer!=null&&local.equals(bound)&&peer.equals(remote);
    }
    static boolean retryConnect(IOException e){
        return e instanceof SocketTimeoutException||e instanceof ConnectException||e instanceof NoRouteToHostException;
    }
    static String connectError(IOException e){
        if(e instanceof SocketTimeoutException)return "连接车机超时，请核对网络和地址";
        if(e instanceof NoRouteToHostException)return "目标不可达，请核对车机网络和地址";
        if(e instanceof ConnectException)return "车机投屏端口未接通，请确认仪表已在等待投屏";
        return "连接中断，请重新选择车机网络";
    }
    // A name or an address is a hint only. Never pass through an SSID into the log.
    static String wlanLabel(boolean requested,String ssid){
        if(requested)return "指定的 Wi-Fi 热点 · 车机未核实";
        if(ssid==null||ssid.trim().isEmpty()||"<unknown ssid>".equalsIgnoreCase(ssid))
            return "Wi-Fi · 系统未提供网络名称 · 车机未核实";
        if(ssid.toUpperCase(Locale.ROOT).startsWith("ZEEHO-"))
            return "可能是车机热点 · 未核实";
        return "普通 Wi-Fi · 车机未核实";
    }
    static boolean sameSubnet(InetAddress local,int prefix,InetAddress peer,InetAddress current,int currentPrefix){
        return local!=null&&local.equals(current)&&prefix==currentPrefix&&peer!=null
            &&peer.equals(suggestion(current,currentPrefix,peer));
    }
    static boolean pairingTarget(String serial,InetAddress original,InetAddress target){
        return serial==null||(!serial.trim().isEmpty()&&original!=null&&original.equals(target));
    }
    // Keep distinct candidates. Never silently pick the last of several default routes.
    static Set<InetAddress> gateways(InetAddress local,int prefix,Iterable<InetAddress> routes){
        Set<InetAddress> result=new LinkedHashSet<>();
        for(InetAddress route:routes){
            InetAddress valid=suggestion(local,prefix,route);
            if(valid!=null)result.add(valid);
        }
        return result;
    }
    // A local-only AP may provide a DHCP server but omit the default route.
    enum Source { MANUAL, GATEWAY, DHCP }
    static InetAddress dhcpFallback(InetAddress local,int prefix,Iterable<InetAddress> routes,InetAddress server){
        return gateways(local,prefix,routes).isEmpty()?suggestion(local,prefix,server):null;
    }
    static InetAddress suggestion(InetAddress local,int prefix,InetAddress candidate){
        if(!(candidate instanceof Inet4Address))return null;
        try{return peer(local,prefix,candidate.getHostAddress());}
        catch(IOException invalid){return null;}
    }
    // Only an explicitly selected unicast host on this private, directly attached IPv4 link.
    static InetAddress peer(InetAddress local,int prefix,String value)throws IOException{
        if(!(local instanceof Inet4Address)||!local.isSiteLocalAddress()||prefix<1||prefix>30)
            throw new IOException("link");
        String[] parts=value.split("\\.",-1);
        if(parts.length!=4)throw new IOException("address");
        byte[] addr=new byte[4];
        for(int i=0;i<4;i++){
            if(!parts[i].matches("0|[1-9][0-9]{0,2}")||Integer.parseInt(parts[i])>255)
                throw new IOException("address");
            addr[i]=(byte)Integer.parseInt(parts[i]);
        }
        InetAddress target=InetAddress.getByAddress(addr);
        int a=ByteBuffer.wrap(local.getAddress()).getInt(),b=ByteBuffer.wrap(addr).getInt(),mask=-1<<(32-prefix);
        if(!target.isSiteLocalAddress()||a==b||(a&mask)!=(b&mask)||(b&~mask)==0||(b&~mask)==~mask)
            throw new IOException("target");
        return target;
    }
}
