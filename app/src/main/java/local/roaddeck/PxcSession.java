package local.roaddeck;

import android.net.Network;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import static local.roaddeck.PxcWire.*;
import static local.roaddeck.PxcDiagnostics.Event;

/** One explicitly approved, peer-pinned trial. No vehicle account or persistent device identity. */
final class PxcSession implements Closeable {
    private final InetAddress local,peer;
    private final Network network;
    final PxcLog log;
    private final String appId;
    private final boolean androidMode,auto;
    private final Mode mode;
    private final Output output;
    boolean fullOutput(){return output.full;}
    private volatile Profile profile=Profile.DEFAULT;
    Profile profile(){return profile;}
    private Profile originalOffer;
    private volatile String encoder;
    private volatile boolean compatibleFormat;
    private boolean alternateTried;
    String encoder(){return encoder;}
    boolean compatibleFormat(){return compatibleFormat;}
    synchronized boolean reduceStartup(Profile attempted){
        if(closed||!negotiated()||!profile.same(attempted)||!attempted.canReduce())return false;
        Profile fallback=attempted.standard();
        String name=CastStream.encoderFor(fallback);
        if(name==null)return false;
        encoder=name;profile=fallback;
        log.step("[frame] 编码器启动失败，改用 "+fallback.label());
        return true;
    }
    // Only the local encoder changes. Keep this session's media reply, video
    // socket, and any outstanding pull intact. Do not repeat failed settings
    // when a later key-frame request starts a new AVC sequence.
    synchronized boolean retryEncoder(Profile attempted){
        if(closed||!negotiated()||encoder==null||!profile.same(attempted)||alternateTried)return false;
        if(!compatibleFormat){
            if(reduceStartup(attempted))return true;
            // A missing strict match must not carry the high rate into both remaining attempts.
            if(attempted.canReduce())profile=attempted.standard();
            compatibleFormat=true;
            log.step("[frame] 改用精简 H.264 配置 · "+profile.label());
            return true;
        }
        alternateTried=true;
        String other=CastStream.alternateEncoder(profile,encoder);
        if(other==null||other.equals(encoder))return false;
        encoder=other;
        log.step("[frame] 尝试备用 H.264 编码器 · "+profile.label());
        return true;
    }
    boolean adaptive(){return androidMode;}
    boolean negotiated(){return mode==Mode.ANDROID||mode==Mode.ZEEHO;}
    boolean preferFrames(){return output.priority;}
    boolean dynamic(){return auto&&mode.compatible;}
    private volatile String unit;
    private volatile boolean linkLost;
    private final android.net.ConnectivityManager manager;
    private final int appVersion;
    private final int prefix;
    private final Source source;
    private final String directInterface;
    private boolean vpnDefault;
    // No fallback to the default network if a P2P handle or direct route disappears.
    private boolean originalNetwork(){
        if(!wifi())return true;
        try{
            if(network==null)return false;
            if(manager==null)return false;
            android.net.NetworkCapabilities caps=manager.getNetworkCapabilities(network);
            android.net.LinkProperties link=manager.getLinkProperties(network);
            if(link==null||caps==null||!caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
                    ||!caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_VPN))return false;
            if(directInterface!=null&&!directInterface.equals(link.getInterfaceName()))return false;
            if(!PxcPanel.onLink(link,peer))return false;
            if(source!=Source.MANUAL){
                List<InetAddress> routes=new ArrayList<>();
                for(android.net.RouteInfo route:link.getRoutes())
                    if(route.isDefaultRoute()&&route.getGateway() instanceof Inet4Address)routes.add(route.getGateway());
                if(source==Source.GATEWAY&&!routes.contains(peer))return false;
                if(source==Source.DHCP&&(Build.VERSION.SDK_INT<30||
                        !peer.equals(dhcpFallback(local,prefix,routes,link.getDhcpServerAddress()))))return false;
            }
            for(android.net.LinkAddress ip:link.getLinkAddresses())
                if(sameSubnet(local,prefix,peer,ip.getAddress(),ip.getPrefixLength()))return true;
        }catch(RuntimeException ignored){}
        return false;
    }
    private void requireNetwork()throws IOException{
        if(closed)throw new IOException("closed");
        if(originalNetwork())return;
        fail("[network] 所选网络、地址或网关已变化，请重新连接本车网络");
        throw new IOException("network changed");
    }
    private void checkNetwork()throws IOException{
        if(!wifi()){log.mark(Event.USB,"[network] 本机 USB 台架");return;}
        requireNetwork();
        log.mark(Event.NETWORK,"[network] 已核对本机网络和地址，尚未验证车机响应");
        try{
            Network active=manager.getActiveNetwork();
            android.net.NetworkCapabilities caps=active==null?null:manager.getNetworkCapabilities(active);
            vpnDefault=caps!=null&&caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN);
            log.step(vpnDefault?"[network] 默认网络使用 VPN，若无法连接请检查本地网络访问权限":
                directInterface!=null?"[network] 已核对直连 Network、接口和目标路由":
                network.equals(active)?"[network] 已选 Wi-Fi 是默认网络":"[network] 使用已选局部 Wi-Fi，默认网络不同");
            if(network!=null){
                android.net.NetworkCapabilities selected=manager.getNetworkCapabilities(network);
                if(selected!=null&&!selected.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED))
                    log.step("[network] 所选 Wi-Fi 未验证互联网，可继续局域网投屏");
            }
        }catch(RuntimeException unavailable){log.step("[network] 系统未提供默认网络状态");}
        // Check changes off the encoder thread. Recheck synchronously at each handshake boundary.
        clock.scheduleWithFixedDelay(()->{
            if(!closed&&!originalNetwork())fail("[network] 所选网络、地址或网关已变化，已停止投屏，请重新连接");
        },1,1,TimeUnit.SECONDS);
    }
    synchronized boolean retryable(IOException failure,int attempts){
        return reconnect(network!=null&&unit!=null,!first,closed?linkLost:transientLoss(failure),attempts);
    }
    PxcSession restart()throws IOException{
        if(!originalNetwork()){
            error="重连时网络已变化，请重新连接本车";
            log.step("[reconnect] "+error);
            throw new IOException("network changed");
        }
        PxcSession next=new PxcSession(local,peer,network,log,appId,prefix,source,directInterface,mode,auto,expectedSerial,verifySerial,selectedName,nsd,manager,appVersion,output);
        next.unit=unit;
        keys.reset();next.keys=keys;
        return next;
    }
    private final String expectedSerial,selectedName;
    private final boolean verifySerial;
    private final CountDownLatch verified=new CountDownLatch(1);
    private Runnable routeReadyAction;
    synchronized void onNativeRouteReady(Runnable action){
        if(!closed&&mode==Mode.ZEEHO&&directInterface!=null)routeReadyAction=action;
    }
    private synchronized void serialAccepted(){
        if(closed||verified.getCount()==0)return;
        verified.countDown();
    }
    private final NsdManager nsd;
    private final List<Closeable> owned=new ArrayList<>();
    private final CountDownLatch announced=new CountDownLatch(1),identity=new CountDownLatch(1),
        mirror=new CountDownLatch(1),started=new CountDownLatch(1),connected=new CountDownLatch(1);
    private final ScheduledExecutorService clock=Executors.newScheduledThreadPool(2);
    private volatile Ae5Keys.PanelInput keys=new Ae5Keys.PanelInput();
    synchronized void input(Ae5Keys.PanelInput input){keys=input;}
    long keyTime(){return keys.time();}
    int deliverKey(int code){return keys.deliver(code);}
    private final Set<Integer> ignoredControlOps=new HashSet<>();
    private final Set<Integer> ignoredMediaOps=new HashSet<>();
    private volatile boolean closed,streaming;
    private volatile String error;
    private volatile Ports conflict;
    Ports conflict(){return conflict;}
    static boolean occupied(IOException error){
        for(Throwable cause=error;cause!=null;cause=cause.getCause()){
            if(cause instanceof android.system.ErrnoException)
                return ((android.system.ErrnoException)cause).errno==android.system.OsConstants.EADDRINUSE;
        }
        return error instanceof BindException;
    }
    private volatile byte[] proof;
    private volatile OutputStream reverse;
    // Socket identity distinguishes the active channel from its retiring worker.
    private Socket mediaSocket,video,encodingVideo;
    private ScheduledFuture<?> mediaExpiry;
    // The wire prefix belongs to a video socket, while each encoder restart needs a key frame.
    private boolean prefixPending,keyFramePending,mediaReady;
    private int mediaEpoch,encodingEpoch;
    private final Object videoWrites=new Object();
    private final CountDownLatch stopped=new CountDownLatch(1);
    // Only a graceful ZEEHO stop can return before closing the listeners. Share
    // the completion signal, never the previous network, target or session.
    private static final ConcurrentMap<InetAddress,CountDownLatch> draining=new ConcurrentHashMap<>();
    private final CountDownLatch released=new CountDownLatch(1);
    private static final Object portCheck=new Object();
    static final class VideoReplaced extends IOException {}
    private DataInputStream requests;
    private DataOutputStream frames;
    private boolean first=true;

    PxcSession(InetAddress local,InetAddress peer,Network network,PxcLog log,String appId,
               int prefix,Source source,String directInterface,Mode mode,boolean auto,String expectedSerial,boolean verifySerial,String selectedName,NsdManager nsd,android.net.ConnectivityManager manager,int appVersion,Output output){
        this.output=output;
        this.prefix=prefix;this.source=source;this.directInterface=directInterface;
        this.manager=manager;this.appVersion=appVersion;
        this.local=local;this.peer=peer;this.network=network;
        this.log=log;this.appId=appId;
        this.mode=mode;this.auto=auto;this.androidMode=mode!=Mode.LEGACY;
        this.selectedName=selectedName;
        this.expectedSerial=mode==Mode.ZEEHO?null:expectedSerial;
        this.verifySerial=mode!=Mode.ZEEHO&&verifySerial;
        this.nsd=nsd;
    }
    boolean wifi(){return !local.isLoopbackAddress();}
    boolean ready(){return streaming;}
    String status(){return error!=null?error:"车机投屏已断开";}
    private synchronized <T extends Closeable> T keep(T item)throws IOException{
        if(closed){item.close();throw new IOException("closed");}
        owned.add(item);return item;
    }
    private synchronized void fail(String message){
        if(!closed){
            error=message.startsWith("[")?message.substring(message.indexOf(']')+1).trim():message;
            log.step(message);close();
        }
    }
    private synchronized void lost(String message,Exception reason){
        if(!closed){linkLost=transientLoss(reason);fail(message);}
    }
    public void close(){shutdown(false);}
    void finish(){shutdown(true);}
    private synchronized void shutdown(boolean normal){
        if(closed)return;
        closed=true;streaming=false;stopped.countDown();notifyAll();
        for(CountDownLatch l:new CountDownLatch[]{announced,identity,mirror,verified,started,connected})l.countDown();
        OutputStream out=reverse;
        if(normal&&mode==Mode.ZEEHO&&out!=null){
            draining.put(local,released);
            // zeeho-dashboard-next 37ed305, TailingConnection.finishMedia. Never block
            // the UI on a stalled writer. Closing the socket also unblocks a pending pull.
            clock.schedule(this::release,250,TimeUnit.MILLISECONDS);
            worker("finish",()->{
                try{write(out,true,0x20590,0,bytes("{\"control\":0}"));}
                catch(IOException ignored){} // Best effort on the existing control stream only.
                finally{release();}
            });
        }else release();
    }
    private synchronized void release(){
        clock.shutdownNow();
        for(Closeable item:owned)try{item.close();}catch(IOException ignored){}
        owned.clear();
        draining.remove(local,released);
        released.countDown();
    }
    private void await(CountDownLatch signal)throws IOException,InterruptedException{
        if(!signal.await(signal==announced?48:21,TimeUnit.SECONDS)||closed)throw new IOException("session");
    }
    private void worker(String stage,Runnable task){
        new Thread(task,"RoadDeck-PXC-"+stage).start();
    }
    private void retire(Socket socket){
        if(socket==null)return;
        owned.remove(socket);
        try{socket.close();}catch(IOException ignored){}
    }
    private synchronized void acceptMedia(Socket socket){
        if(closed)return;
        Socket old=mediaSocket;
        mediaSocket=socket;
        if(negotiated())mediaReady=false;
        if(mediaExpiry!=null){mediaExpiry.cancel(false);mediaExpiry=null;}
        if(old!=null)log.step("[media] 10921 媒体通道已重新连接，等待配置");
        retire(old);
    }
    private synchronized void mediaEnded(Socket socket,Exception cause){
        if(closed||socket!=mediaSocket)return;
        if(waitForMedia(mode,started.getCount()==0,cause)){
            retire(socket);
            log.step("[media] 10921 媒体启动前断开，等待原车机重新连接（5 秒）");
            mediaExpiry=clock.schedule(()->{
                synchronized(PxcSession.this){
                    if(!closed&&socket==mediaSocket)fail("[media] 10921 媒体通道 5 秒内未重新连接");
                }
            },MEDIA_GRACE_MS,TimeUnit.MILLISECONDS);
        }else if(streaming)lost("[media] 车机媒体通道已断开",cause);
        else fail("[media] 媒体协商失败，请核对分辨率和会话回显");
    }
    private synchronized void acceptVideo(Socket socket){
        if(closed)return;
        Socket old=video;
        video=socket;notifyAll();
        if(old!=null)log.mark(Event.REPLACED,"[video] 10920 视频通道已替换，等待新首帧");
        else log.mark(Event.VIDEO,"[video] "+mode.videoPort()+" 视频通道已回连");
        retire(old);
        connected.countDown();
    }
    // Both callers run on workers. A timeout still requires a real local bind check.
    private static void awaitRelease(InetAddress address,PxcLog log)throws InterruptedException{
        CountDownLatch pending=draining.get(address);
        if(pending==null)return;
        if(log!=null)log.step("[preflight] 等待上次极核投屏释放本机端口");
        boolean done=pending.await(500,TimeUnit.MILLISECONDS);
        if(log!=null)log.step(done?"[preflight] 上次投屏已释放端口，继续检查":
            "[preflight] 等待释放超时，重新检查本机端口");
    }
    static Ports previewPorts(InetAddress local){
        try{awaitRelease(local==null?InetAddress.getLoopbackAddress():local,null);}
        catch(InterruptedException e){Thread.currentThread().interrupt();}
        // A menu probe waking with a real session must not briefly own its port.
        synchronized(portCheck){return Ports.preview(local,PxcSession::occupied);}
    }
    private void listenAll()throws IOException,InterruptedException{
        awaitRelease(local,log);
        requireNetwork();
        // Reserve all three real listeners before accepting anything or announcing to the car.
        Map<Integer,ServerSocket> listeners=new LinkedHashMap<>();
        Ports result;
        synchronized(portCheck){
            result=Ports.check(local,mode.callbackPorts(),port->{
                ServerSocket listener=keep(new ServerSocket());
                listener.setReuseAddress(true);
                listener.bind(new InetSocketAddress(local,port),3);
                listeners.put(port,listener);
            },PxcSession::occupied);
        }
        if(!result.clear()){
            if(result.blocked())conflict=result;
            fail("[preflight] "+result.problem());
            throw new IOException("callback ports unavailable");
        }
        for(Map.Entry<Integer,ServerSocket> entry:listeners.entrySet())listen(entry.getKey(),entry.getValue());
    }
    private void listen(int port,ServerSocket listener){
        worker("accept-"+port,()->{
            try{
                int remaining=port==CONTROL?2:1;
                boolean replaceable=androidMode&&port!=CONTROL;
                while(!closed&&(replaceable||remaining>0)){
                    Socket socket=listener.accept();
                    // Accepted sockets are already connected. Check the listener's local address
                    // and pinned peer here, rather than rebinding a connected socket.
                    if(!callbackMatches(local,peer,socket.getLocalAddress(),socket.getInetAddress())){
                        socket.close();continue;
                    }
                    keep(socket);
                    requireNetwork();
                    socket.setTcpNoDelay(true);socket.setKeepAlive(true);
                    boolean data=port==VIDEO||port==ANDROID_VIDEO;
                    if(data){
                        socket.setSoTimeout(6000);
                        try{socket.setSendBufferSize(256*1024);}catch(SocketException ignored){}
                        acceptVideo(socket);
                    }else{
                        log.step(port==CONTROL?"[control] "+port+" 控制通道已回连":"[media] "+port+" 媒体通道已回连");
                        if(port!=CONTROL)acceptMedia(socket);
                        worker("channel-"+port,()->{
                            try{
                                await(announced);
                                if(port==CONTROL)control(socket);else mediaControl(socket);
                            }catch(Exception e){
                                if(port!=CONTROL)mediaEnded(socket,e);
                                else if(streaming)lost("[control] 车机控制通道已断开",e);
                                else fail("[control] 控制通道中断或设备信息不兼容");
                            }
                        });
                    }
                    if(!replaceable)remaining--;
                }
                listener.close();
            }catch(IOException e){
                fail((port==CONTROL?"[control] ":port==mode.videoPort()?"[video] ":"[media] ")+port+" 车机回连中断");
            }
        });
    }
    // Only retry the TCP connection before sending anything, on the exact approved link.
    private Socket connect(int preferred)throws Exception{
        // Maintain the same listeners throughout the initial wait. Never replay a sent hello.
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(20);
        ZeehoAnnouncement nativePorts=mode==Mode.ZEEHO?new ZeehoAnnouncement(preferred):null;
        for(int attempt=0;;attempt++){
            requireNetwork();
            int port=nativePorts==null?preferred:nativePorts.port();
            Socket socket=keep(new Socket());
            try{
                if(network!=null)network.bindSocket(socket);
                socket.setKeepAlive(true);
                socket.setTcpNoDelay(true);
                socket.bind(new InetSocketAddress(local,0));
            }catch(IOException|SecurityException e){
                fail(vpnDefault?"[network] 绑定失败，请检查 VPN 是否允许局域网访问":"[network] 无法绑定手机网络，请重新选择车机网络");throw e;
            }
            try{
                long left=TimeUnit.NANOSECONDS.toMillis(deadline-System.nanoTime());
                int timeout=nativePorts==null?3500:3000;
                socket.connect(new InetSocketAddress(peer,port),(int)Math.max(1,Math.min(timeout,left)));
                return socket;
            }catch(IOException e){
                synchronized(this){retire(socket);}
                String message="[announce] "+connectError(e)+(vpnDefault?"。请检查 VPN 是否允许访问局域网":"");
                if(nativePorts!=null){
                    if(closed||System.nanoTime()>=deadline||!nativePorts.retry(e)){
                        fail(message+" · 通告端口 "+port);throw e;
                    }
                    log.step("[announce] "+port+(nativePorts.port()==port?
                        " 暂时不可达，原端口重试一次":" 拒绝连接，改用同一车机端口 "+nativePorts.port()));
                    continue;
                }
                int delay=backoff(attempt+1);
                if(closed||unit!=null||!retryConnect(e)||System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(delay)>=deadline){
                    fail(message);throw e;
                }
                log.step(message+" · 保持监听，"+delay+" ms 后重试");
                if(stopped.await(delay,TimeUnit.MILLISECONDS))throw new IOException("closed");
            }
        }
    }
    void open()throws IOException{open(()->{});}
    void open(Runnable connectedPhase)throws IOException{
        if(closed)throw new IOException("closed");
        String stage="[network] 无法读取所选网络，请重新连接";
        try{
            checkNetwork();
            stage="[preflight] 无法使用投屏端口，请退出其他投屏应用";
            if(mode==Mode.ZEEHO)log.step("[control] 极核原生协议 · 核对仪表能力和媒体会话回显");
            if(verifySerial){
                if(!androidMode||expectedSerial==null||!originalNetwork()){
                    fail("[network] 已存热点连接已变化，请重新连接本车热点");throw new IOException("network changed");
                }
                log.step("[serial] 已启用本车核对，等待仪表发送序列号请求");
            }
            listenAll();
            log.step("[preflight] 手机监听就绪 · 控制 "+CONTROL+" · 媒体 "+mode.mediaPort()+" · 视频 "+mode.videoPort());
            stage="[announce] 无法取得车机通告端口";
            PxcDiagnostics.Result result;
            if(!wifi())result=PxcDiagnostics.Result.fallback("USB 台架跳过发现");
            else if(mode==Mode.AE5)result=PxcDiagnostics.Result.fallback("AE5 专用跳过服务发现");
            else if(!androidMode)result=PxcDiagnostics.Result.fallback("原版 PXC 跳过发现");
            else if(Build.VERSION.SDK_INT<33)result=PxcDiagnostics.Result.fallback("Android 13 以下跳过发现");
            else if(network==null)result=PxcDiagnostics.Result.fallback("未获得系统网络句柄，跳过发现");
            else if(nsd==null)result=PxcDiagnostics.Result.fallback("系统服务发现不可用");
            else{
                log.mark(Event.DISCOVERING,"[discovery] 等待指定车机的 EasyConn 服务公告");
                result=EasyConnService.lookup(nsd,network,peer);
            }
            log.discovery(result);
            int port=result.port;
            log.step("[announce] 连接车机通告端口 "+port+(result.matched?"（EasyConn 公告）":"（默认）"));
            stage="[announce] 无法连接目标，请核对车机网络和地址";
            try(Socket s=connect(port)){
                connectedPhase.run();
                clock.schedule(()->{
                    if(!streaming)fail(announced.getCount()!=0?"[announce] 车机未响应，请让仪表保持在投屏等待页":
                        identity.getCount()!=0?"[control] 车机未完成控制回连，请检查热点隔离和 VPN 设置":
                        mode.requiresMirror()&&mirror.getCount()!=0?"[control] 未收到反向控制请求":
                        verifySerial&&verified.getCount()!=0?"[serial] 未收到车机序列号核对请求，未发送画面":
                        started.getCount()!=0?"[media] 未完成媒体启动，请重新进入仪表投屏页":"[video] 未收到视频连接，请重新进入仪表投屏页");
                },20,TimeUnit.SECONDS);
                requireNetwork();
                if(s.getPort()!=port)log.fallbackPort(s.getPort());
                log.step("[announce] 车机通告端口 "+s.getPort()+" 已接通，发送 PXC 通告");
                stage="[announce] 已接通，但无法发送投屏通告";
                s.setSoTimeout(3500);
                JSONObject hello=new JSONObject().put("phoneType","Android").put("packageName",appId);
                String display=output.display(mode);
                if(display!=null)hello.put("displayMode",display);
                write(s.getOutputStream(),true,0x70000010,0,bytes(hello.toString()));
                stage="[announce] 通告应答格式不兼容，请确认仪表支持 Android 互联";
                Frame ack;
                try{ack=read(new DataInputStream(s.getInputStream()),true);}
                catch(SocketTimeoutException e){stage="[announce] 已发送通告，未等到车机应答";throw e;}
                catch(EOFException|SocketException e){stage="[announce] 通告期间对端断开连接";throw e;}
                if(ack.op!=0x70000011)throw new IOException("announcement");
                JSONObject reply=new JSONObject(ack.text());
                Object status=reply.opt("status");
                if(!Boolean.TRUE.equals(status)){
                    if(Boolean.FALSE.equals(status))stage="[announce] 车机拒绝了 PXC 投屏通告"+(output.full?"，可切换原始比例重试":"");
                    throw new IOException("announcement");
                }
                stage="[announce] 车机未接受 Android 互联显示参数";
                boolean full=output.confirmed(mode,reply.has("displayMode")?reply.getString("displayMode"):null);
                if("fullscreen".equals(display))log.step(full?"[announce] 车机已确认全屏":"[announce] 车机未确认全屏，按媒体协商尺寸输出");
                log.mark(Event.ACCEPTED,"[announce] 通告通过，等待车机回连");
                announced.countDown();
                stage="[control] 车机回连未完成";
                await(identity);
                if(mode.requiresMirror())await(mirror);
                if(verifySerial){stage="[serial] 未完成车机序列号核对";await(verified);}
                stage="[media] 媒体启动未完成";
                await(started);
                stage="[video] 视频回连未完成";
                await(connected);
                requireNetwork();
            }
            synchronized(this){
                if(closed)throw new IOException("closed");
                attachVideo();encodingEpoch=mediaEpoch;
                streaming=true;
                if(routeReadyAction!=null){routeReadyAction.run();routeReadyAction=null;}
                log.mark(Event.NEGOTIATED,"[video] 已完成协商，等待拉帧");
            }
        }catch(Exception e){fail(stage);throw new IOException("PXC setup");}
    }

    private byte[] identify(Frame f)throws Exception{
        JSONObject msg=new JSONObject(f.text());
        Object name=msg.opt("HUName"),value=msg.opt("HUID");
        if(mode==Mode.AE5||mode==Mode.ZEEHO){
            if(mode==Mode.ZEEHO?!zeehoMatches(selectedName,name):!ae5Name(selectedName,name)){
                fail("[control] AE5 仪表名称与所选设备或支持的型号不符，请核对本车或切换 Android 互联");
                throw new IOException("name");
            }
            if(!msg.optBoolean("supportScreenMirroring")){
                fail("[control] AE5 仪表未声明镜像能力，请检查投屏页或切换 Android 互联");
                throw new IOException("mirroring");
            }
            if(!(value instanceof String)||((String)value).trim().isEmpty()){
                fail("[control] AE5 仪表未提供有效会话标识");throw new IOException("identity");
            }
            log.step(selectedName==null?"[control] 设备名不可用，仅核对了仪表名称格式和镜像能力":
                "[control] AE5 仪表名称与镜像能力符合要求");
        }else if(androidMode){
            if(name==null)name="Android";
            if(value==null)value=msg.opt("huid");
        }
        if(!(name instanceof String)||!(value instanceof String)||((String)name).trim().isEmpty()
            ||bytes((String)name).length>128)throw new IOException("device");
        byte[] challenge=bytes((String)value);
        if(challenge.length==0||challenge.length>245)throw new IOException("identity");
        if(unit!=null&&!unit.equals(value)){fail("[control] 车机标识已变化，请重新核对目标");throw new IOException("changed");}
        unit=(String)value;
        // This key is generated for this one exchange and never used for any other purpose.
        KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair=generator.generateKeyPair();
        Signature signer=Signature.getInstance("NONEwithRSA");
        signer.initSign(pair.getPrivate());signer.update(challenge);
        byte[] signature=signer.sign();
        signer.initVerify(pair.getPublic());signer.update(challenge);
        if(!signer.verify(signature))throw new IOException("local identity");
        Base64.Encoder base64=Base64.getEncoder();
        JSONObject response=new JSONObject().put("pxcVersion","1.0.2").put("phoneUUID",UUID.randomUUID().toString())
            .put("phoneBrand",Build.BRAND).put("phoneModel",Build.MODEL)
            .put("phoneOsVersion",mode==Mode.AE5||mode==Mode.ZEEHO?Integer.toString(Build.VERSION.SDK_INT):Build.VERSION.RELEASE)
            .put("phoneOs","Android").put("package",appId).put("versionCode",appVersion).put("token",0)
            .put("pubkey",base64.encodeToString(pair.getPublic().getEncoded()))
            .put("encryptedHUID",base64.encodeToString(signature)).put("bluetoothName","")
            .put("supportH264IFrame",true);
        if(mode!=Mode.ZEEHO){
            response.put("supportFunction",128).put("mirrorRequestReconnect",mode==Mode.AE5);
            if(androidMode&&mode!=Mode.AE5)response.put("packageName",appId).put("supportScreenTouch",false).put("supportHID",false);
        }
        if(mode.compatible)response.put("supportFunctionEx",1073741952);
        proof=signature;
        return bytes(response.toString());
    }
    private final Object identityLock=new Object(),mirrorLock=new Object();
    private static SerialCheck serialRequest(Mode mode,String expected,Frame frame){
        String body=frame.text();
        if(body.trim().isEmpty())return SerialCheck.empty();
        // Frame.text removes terminal padding. An embedded NUL must not hide a second value.
        if(body.indexOf('\0')>=0)return SerialCheck.malformed();
        try{
            org.json.JSONTokener tokens=new org.json.JSONTokener(body);
            JSONObject request=new JSONObject(tokens);
            if(tokens.nextClean()!=0)return SerialCheck.malformed();
            return new SerialCheck(mode,expected,request.opt("sn"),
                request.has("client_set"),request.opt("client_set"));
        }catch(org.json.JSONException malformed){
            // The parser message may contain the entire request.
            return SerialCheck.malformed();
        }
    }
    private synchronized void rejectSerial(SerialCheck check){
        if(closed)return;
        error=check.failure();
        // Finalize with the enum only. Later UI cleanup must not replace it with the dialog text.
        log.end(check.diagnostic());
        close();
    }
    // Recheck under the same write lock as finish so a queued heartbeat or reply
    // cannot follow the final control packet.
    private void sendControl(OutputStream out,int op,int id,byte[] data)throws IOException{
        synchronized(out){
            if(!closed)write(out,true,op,id,data);
        }
    }
    private void control(Socket socket)throws Exception{
        DataInputStream in=new DataInputStream(socket.getInputStream());
        OutputStream out=socket.getOutputStream();
        while(!closed){
            Frame f=read(in,true);
            if(closed)return;
            if(androidMode){
                if(f.op==0||f.op==0x30020)continue;
                if(mode==Mode.AE5){
                    if(f.op==0x103b0){write(out,true,f.op+1,f.id,EMPTY);continue;}
                    if(f.op==0x103a0||f.op==0x10470||f.op==0x104a0||f.op==0x10020)continue;
                }
                if(f.op==0x106d0){sendControl(out,f.op+1,f.id,EMPTY);continue;}
                // zeeho-dashboard-next 37ed305, TailingConnection.handle: this is an
                // optional capability notification in ZEEHO_TCP, not a pairing result.
                if(f.op==0x103e0&&mode!=Mode.ZEEHO){
                    requireNetwork();
                    // Android acknowledges receipt only. It never sends a success body on rejection.
                    if(mode!=Mode.AE5)write(out,true,f.op+1,f.id,EMPTY);
                    SerialCheck check=serialRequest(mode,expectedSerial,f);
                    // Keep both fixed classifications even when one takes precedence in the summary.
                    log.step("[pairing] "+check.detail);
                    if(!check.passed()){rejectSerial(check);return;}
                    log.step(check.diagnostic());
                    if(mode==Mode.AE5){
                        write(out,true,f.op+1,f.id,EMPTY);
                    }else{
                        JSONObject checked=new JSONObject().put("sn",expectedSerial).put("id",expectedSerial)
                            .put("client_set",check.replyClient()).put("isOk",true).put("errCode",0).put("errMsg","");
                        write(out,true,0x201c0,f.id,bytes(checked.toString()));
                    }
                    serialAccepted();
                    continue;
                }
            }
            byte[] answer=EMPTY;
            switch(f.op){
                case 0x10010:
                    synchronized(identityLock){
                        if(proof!=null)throw new IOException("duplicate identity");
                        sendControl(out,f.op+1,f.id,identify(f));log.step("[control] 已回复设备信息");identity.countDown();
                    }
                    continue;
                case 0x10350:button(f.data);break;
                case 0x10450:
                    long now=System.currentTimeMillis();
                    TimeZone zone=TimeZone.getDefault();
                    answer=bytes(new JSONObject().put("time",now).put("currentTime",now+zone.getOffset(now))
                        .put("currentTimeZone",zone.getID()).toString());
                    break;
                case 0x10000:case 0x20000:case 0x10740:case 0x10040:case 0x70000000:
                case 0x10690:case 0x10780:break;
                case 0x103e0:
                    if(mode==Mode.ZEEHO){
                        requireNetwork();
                        log.step("[control] 收到极核能力通知 0x103E0");
                    }
                    break;
                case 0x10490:if(mode.compatible)systemKey(Ae5Keys.HOME);break;
                case 0x80000010:case 0x20021:case 0x20031:case 0x204c1:case 0x20491:
                case 0x20051:case 0x20591:case 0x205a1:case 0x70000001:continue;
                default:
                    // Newer Android interconnection firmware may add notifications. The reference
                    // implementation ignores unknown ops; replying or disconnecting is riskier.
                    if(androidMode){
                        if(ignoredControlOps.add(f.op))
                            log.step("Android 控制通道忽略未兼容命令 0x" + Integer.toHexString(f.op));
                        continue;
                    }
                    log.step("控制通道出现未兼容命令 0x" + Integer.toHexString(f.op));
                    throw new IOException("unsupported control");
            }
            sendControl(out,f.op+1,f.id,answer);
            if(f.op==0x20000)startMirror(out);
        }
    }
    private void startMirror(OutputStream out)throws Exception{
        synchronized(mirrorLock){
            if(closed||reverse!=null)return;
            if(!mode.compatible){
                write(out,true,0x204c0,1,bytes("{\"state\":0,\"msg\":\"\"}"));
                for(int mode=2;mode>=1;mode--){
                    JSONObject size=new JSONObject().put("mode",mode).put("displayRotation",mode==2?0:1)
                        .put("width",mode==2?CastSize.HEIGHT:CastSize.WIDTH)
                        .put("height",mode==2?CastSize.WIDTH:CastSize.HEIGHT)
                        .put("enableAccessibility",false).put("enableAOAHid",false);
                    write(out,true,mode==2?0x20020:0x20030,4-mode,bytes(size.toString()));
                }
                write(out,true,0x20050,4,EMPTY);
                write(out,true,0x205a0,5,bytes("{\"isMaskVisible\":false}"));
            }
            // Unsolicited ZEEHO control and heartbeats use tag zero. Replies above
            // must still echo the instrument's tag, even when it is nonzero.
            boolean zeeho=mode==Mode.ZEEHO;
            int interval=zeeho?1:2;
            write(out,true,0x20590,zeeho?0:6,bytes("{\"control\":1}"));
            reverse=out;log.step("[control] 已回复镜像参数");mirror.countDown();
            clock.scheduleWithFixedDelay(new Runnable(){
                int id=7;
                public void run(){
                    if(closed)return;
                    try{sendControl(out,0x70000000,zeeho?0:id++,EMPTY);}
                    catch(IOException e){lost("[control] 车机控制连接中断",e);}
                }
            },interval,interval,TimeUnit.SECONDS);
        }
    }
    private void mediaControl(Socket socket)throws Exception{
        DataInputStream in=new DataInputStream(socket.getInputStream());
        OutputStream out=socket.getOutputStream();
        boolean configured=false;
        while(!closed){
            Frame f=read(in,false);
            byte[] answer=EMPTY;int response=f.op+1;
            if(f.op==0x10)await(identity);
            synchronized(this){
                if(closed||socket!=mediaSocket)return;
                switch(f.op){
                    case 0x10:
                        if(configured&&!androidMode)throw new IOException("duplicate configuration");
                        boolean repeated=false;
                        try{
                            if(androidMode){
                                Profile offer=mode==Mode.ZEEHO?zeehoMedia(f.data,proof):
                                    mode==Mode.ANDROID?androidMedia(f.data,proof):
                                    mode==Mode.AE5?ae5Media(f.data,proof):compatibleMedia(f.data,proof,auto);
                                if(negotiated()){
                                    int advertised=java.nio.ByteBuffer.wrap(f.data).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(4);
                                    if(!configured)log.step("[media] 仪表提供 "+offer.width+"×"+offer.height+
                                        (advertised==0?" · 未指定帧率":" · "+advertised+" fps"));
                                    offer=output.limit(offer,advertised);
                                    // A repeated offer must not undo a local encoder fallback.
                                    if(originalOffer!=null&&offer.same(originalOffer)){offer=profile;repeated=true;}
                                    else originalOffer=offer;
                                }
                                if(started.getCount()==0&&!offer.same(profile)){
                                    fail("[media] 车机在投屏中更改了媒体参数，请重新连接");return;
                                }
                                if(negotiated()&&(!offer.same(profile)||encoder==null)){
                                    compatibleFormat=false;alternateTried=false;
                                    encoder=CastStream.encoderFor(offer);
                                    if(encoder==null&&offer.canReduce()&&started.getCount()!=0){
                                        offer=offer.standard();
                                        encoder=CastStream.encoderFor(offer);
                                        log.step("[media] 高清编码器不可用，尝试 "+offer.label());
                                    }
                                    if(encoder==null){fail("[media] 手机没有支持该尺寸和帧率的 H.264 编码器");return;}
                                }
                                profile=offer;
                                answer=mode==Mode.ANDROID?offer.androidReply():offer.reply();
                            }else answer=media(f.data,proof);
                        }
                        catch(IOException e){
                            fail("missing echo".equals(e.getMessage())?"[media] AE5 缺少完整会话回显，请改用 Android 互联":
                                "resolution".equals(e.getMessage())?"[media] 车机上报的分辨率不兼容":
                                "codec".equals(e.getMessage())?"[media] 车机未请求 H.264":
                                "format".equals(e.getMessage())?"[media] 车机媒体配置格式不兼容":"[media] 车机媒体会话回显不匹配");
                            throw e;
                        }
                        if(!repeated)log.media(profile);
                        if(!configured){
                            log.step("[media] 媒体配置通过 · "+profile.label());
                            if(output.full&&(profile.width!=CastSize.WIDTH||profile.height!=CastSize.HEIGHT))
                                log.step("[media] 仪表未分配 1024×600，将使用可用视频区域，原厂状态栏由车机控制");
                            if(negotiated()||mode==Mode.AE5)
                                log.step("[media] "+(f.data.length>32?"完整会话回显通过":"短配置，无会话回显")+" · "+answer.length+" 字节应答");
                        }
                        configured=true;break;
                    case 0x70:
                        if(!configured)throw new IOException("order");
                        if(negotiated())mediaReady=false;
                        break;
                    case 0x40:break;
                    case 0x30:answer=buffer(8).putInt(5002).putInt(1).array();break;
                    case 0x60:answer=bytes(mode==Mode.ANDROID?"{\"supportFunction\":0,\"viewAreaConfig\":{\"state\":0}}":
                        "{\"supportFunction\":0}");break;
                    case 0x20:
                        if(configured)systemKey(Ae5Keys.mediaKey(f.data));
                        continue;
                    default:
                        if(androidMode&&mode!=Mode.AE5){
                            if(ignoredMediaOps.add(f.op))
                                log.step("Android 媒体通道忽略未兼容命令 " + f.op);
                            continue;
                        }
                        log.step("媒体通道出现未兼容命令 " + f.op + "，已返回通用不支持响应");
                        response=0x7f02;
                }
            }
            if(f.op!=0x70){write(out,false,response,f.id,answer);continue;}
            // Finish any in-flight picture before acknowledging the new media epoch.
            synchronized(videoWrites){
                write(out,false,response,f.id,answer);
                synchronized(this){
                    if(closed||socket!=mediaSocket)return;
                    if(negotiated()){
                        if(streaming)keys.reset();
                        mediaReady=true;mediaEpoch++;notifyAll();
                        log.step("[media] 已回复 0x70 → 0x71，等待 114 拉取关键帧");
                    }
                    if(started.getCount()!=0){log.step("[media] 媒体已启动");started.countDown();}
                }
            }
        }
    }

    private synchronized void button(byte[] event)throws IOException{
        if(closed||!streaming||first)return;
        int[] pair;
        try{pair=Ae5Keys.decode(event);}
        catch(IOException invalidKey){
            log.step("收到格式错误的按键事件，已停止本次投屏");
            throw invalidKey;
        }
        keys.event(pair[0],pair[1],System.nanoTime()/1000000L);
    }
    private synchronized void systemKey(int key){
        if(closed||!streaming||first||key==0)return;
        keys.event(key==Ae5Keys.HOME?0x0412:0x0414,4,System.nanoTime()/1000000L);
    }
    // Only the encoder thread switches streams. Never hand a pending old reply to a new reader.
    private void attachVideo()throws IOException{
        encodingVideo=video;
        requests=new DataInputStream(video.getInputStream());
        frames=new DataOutputStream(new BufferedOutputStream(video.getOutputStream()));
        prefixPending=mode.prefix();keyFramePending=true;
    }
    private synchronized void checkVideo()throws IOException{
        if(closed)throw new IOException("closed");
        if(encodingVideo==video)return;
        attachVideo();encodingEpoch=mediaEpoch;
        keys.reset();
        throw new VideoReplaced();
    }
    private synchronized void awaitMedia()throws IOException{
        if(!negotiated())return;
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(6);
        while(!closed&&!mediaReady){
            long left=end-System.nanoTime();
            if(left<=0)throw new SocketTimeoutException("media start");
            try{TimeUnit.NANOSECONDS.timedWait(this,left);}
            catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("closed");}
        }
        checkVideo();
    }
    synchronized boolean restartEncoder()throws IOException{
        checkVideo();
        if(encodingEpoch==mediaEpoch)return false;
        encodingEpoch=mediaEpoch;keyFramePending=true;
        return true;
    }
    int next()throws IOException{
        checkVideo();
        try{
            while(!pull(requests,mode)){
                synchronized(this){
                    checkVideo();keys.reset();mediaEpoch++;
                    log.step("[video] 收到 112，等待 114 再发送关键帧");
                }
            }
            awaitMedia();
        }
        catch(IOException failure){
            if(negotiated()&&(failure instanceof EOFException||failure instanceof SocketException)){
                synchronized(this){
                    long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);
                    while(!closed&&encodingVideo==video){
                        long left=end-System.nanoTime();
                        if(left<=0)break;
                        try{TimeUnit.NANOSECONDS.timedWait(this,left);}
                        catch(InterruptedException e){Thread.currentThread().interrupt();break;}
                    }
                }
            }
            checkVideo();
            if(mode.strictPull()&&"video".equals(failure.getMessage()))
                fail("[video] AE5 拉帧请求格式不符，请改用 Android 互联");
            throw failure;
        }
        synchronized(this){
            checkVideo();
            if(keyFramePending||encodingEpoch!=mediaEpoch)log.mark(Event.REQUESTED,"[video] 收到首帧请求");
            return keys.sample(System.nanoTime()/1000000L);
        }
    }
    boolean send(byte[] packet)throws IOException{return send(packet,packet.length);}
    boolean send(byte[] packet,int length)throws IOException{
        for(;;){
            awaitMedia();
            synchronized(videoWrites){
                synchronized(this){
                    checkVideo();
                    if(negotiated()&&!mediaReady)continue;
                    // Re-encode the outstanding pull instead of delivering an old inter-frame.
                    if(encodingEpoch!=mediaEpoch)return false;
                }
                try{video(frames,packet,length,prefixPending);}
                catch(IOException failure){checkVideo();throw failure;}
                synchronized(this){
                    checkVideo();
                    if(keyFramePending)log.mark(Event.SENT,negotiated()?
                        "[frame] 首帧已发送 · SPS/PPS/IDR 已核对":"[frame] 已发送首帧，请以车机实际画面为准");
                    first=false;prefixPending=false;keyFramePending=false;
                }
                return true;
            }
        }
    }
}

/** DNS-SD may supply a port, never a replacement network or peer. */
@android.annotation.TargetApi(33)
final class EasyConnService implements NsdManager.DiscoveryListener,NsdManager.ResolveListener {
    private final NsdManager manager;
    private final Network link;
    private final InetAddress peer;
    private final CountDownLatch done=new CountDownLatch(1);
    private final ArrayDeque<NsdServiceInfo> pending=new ArrayDeque<>();
    private boolean closed,busy;
    private final PxcDiagnostics.Lookup outcome=new PxcDiagnostics.Lookup();
    private EasyConnService(NsdManager manager,Network link,InetAddress peer){
        this.manager=manager;this.link=link;this.peer=peer;
    }
    static PxcDiagnostics.Result lookup(NsdManager manager,Network link,InetAddress peer)throws InterruptedException{
        EasyConnService lookup=new EasyConnService(manager,link,peer);
        try{
            manager.discoverServices("_EasyConn._tcp",NsdManager.PROTOCOL_DNS_SD,link,Runnable::run,lookup);
            lookup.done.await(1500,TimeUnit.MILLISECONDS);
        }catch(RuntimeException unavailable){lookup.unavailable();}
        finally{
            synchronized(lookup){lookup.closed=true;}
            try{manager.stopServiceDiscovery(lookup);}catch(RuntimeException ignored){}
            if(Build.VERSION.SDK_INT>=34&&lookup.busy)
                try{manager.stopServiceResolution(lookup);}catch(RuntimeException ignored){}
        }
        return lookup.outcome.result();
    }
    public void onDiscoveryStarted(String type){}
    public void onServiceLost(NsdServiceInfo info){}
    private synchronized void unavailable(){
        if(closed)return;
        outcome.unavailable();done.countDown();
    }
    public void onDiscoveryStopped(String type){unavailable();}
    public void onStartDiscoveryFailed(String type,int reason){unavailable();}
    public void onStopDiscoveryFailed(String type,int reason){}
    public synchronized void onServiceFound(NsdServiceInfo info){
        if(closed||done.getCount()==0||!outcome.found(link.equals(info.getNetwork()))||pending.size()>=4)return;
        pending.add(info);resolve();
    }
    private void resolve(){
        while(!busy&&!closed&&done.getCount()!=0&&!pending.isEmpty()){
            busy=true;
            try{manager.resolveService(pending.remove(),Runnable::run,this);}
            catch(RuntimeException failure){busy=false;}
        }
    }
    public synchronized void onResolveFailed(NsdServiceInfo info,int reason){busy=false;resolve();}
    public synchronized void onServiceResolved(NsdServiceInfo info){
        if(closed||done.getCount()==0)return;
        busy=false;
        if(outcome.found(link.equals(info.getNetwork()))){
            List<InetAddress> addresses=Build.VERSION.SDK_INT>=34?info.getHostAddresses():
                Collections.singletonList(info.getHost());
            if(outcome.resolved(peer,addresses,info.getPort())){done.countDown();return;}
        }
        resolve();
    }
}
