package local.roaddeck;

import android.net.*;
import android.os.SystemClock;
import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

/** A single explicitly started reader shared by both device pages. */
final class EspHub {
    private static final String HOST="192.168.4.1";
    private final VehicleCenter center;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Runnable tick=this::poll;
    private volatile int generation;
    private volatile Socket socket;
    private int attempt;
    private Network selected;
    private long last;
    private final EspData[] readings={new EspData(4000),new EspData(4000)};
    private EspData.Snapshot status;
    private String message="请先连接 ESP32 热点";

    EspHub(VehicleCenter c){center=c;}
    EspData data(int page){return readings[page];}
    int session(){return generation;}
    boolean active(){return selected!=null;}
    private boolean fresh(){return status!=null&&SystemClock.elapsedRealtime()-last<4000;}
    String gps(){return fresh()?status.gps:"";}
    String state(int page){
        if(!fresh())return status==null?message:"状态已过期";
        return (page==0?status.batteryOnline:status.controllerOnline)?"设备在线":"仪表在线 · 设备离线";
    }
    private Network find()throws IOException{
        ConnectivityManager cm=center.a.getSystemService(ConnectivityManager.class);
        Network found=null;
        InetAddress ip=InetAddress.getByName(HOST);
        for(Network net:cm.getAllNetworks()){
            NetworkCapabilities caps=cm.getNetworkCapabilities(net);
            LinkProperties prop=cm.getLinkProperties(net);
            if(caps==null||prop==null||!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                ||!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))continue;
            boolean direct=false,gateway=false;
            for(RouteInfo route:prop.getRoutes()){
                InetAddress gw=route.getGateway();
                if(ip.equals(gw))gateway=true;
                if(!route.isDefaultRoute()&&(gw==null||gw.isAnyLocalAddress())&&route.matches(ip))direct=true;
            }
            if(direct&&gateway){
                if(found!=null)throw new IOException();
                found=net;
            }
        }
        if(found==null)throw new IOException();
        return found;
    }
    void start(){
        stop("请先连接 ESP32 热点");
        try{selected=find();}catch(Exception e){center.a.tell("请先连接网关为 192.168.4.1 的仪表热点");return;}
        message="正在读取仪表";poll();
    }
    void stop(String reason){
        generation++;selected=null;status=null;message=reason;
        for(EspData data:readings)data.clear();
        center.a.timer.removeCallbacks(tick);
        close(socket);
        center.refreshWheel();
    }
    void destroy(){stop("");worker.shutdownNow();}
    private static void close(Socket s){if(s!=null)try{s.close();}catch(IOException ignored){}}
    private void poll(){
        int token=generation,request=++attempt;
        Network net=selected;
        if(net==null)return;
        worker.execute(()->{
            if(token!=generation)return;
            EspData.Snapshot result=null;
            try(Socket s=new Socket(java.net.Proxy.NO_PROXY)){
                socket=s;
                if(token!=generation||!net.equals(find()))throw new IOException();
                net.bindSocket(s);
                s.setSoTimeout(1600);
                s.connect(new InetSocketAddress(HOST,80),1400);
                if(token!=generation)return;
                s.getOutputStream().write(("GET /api/status HTTP/1.1\r\nHost: "+HOST+
                    "\r\nAccept: application/json\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                result=EspData.read(s.getInputStream());
                if(!net.equals(find()))result=null;
            }catch(Exception ignored){result=null;}
            finally{socket=null;}
            EspData.Snapshot next=result;
            center.a.timer.post(()->{
                if(token!=generation)return;
                if(next==null)stop("读取失败 · 检查热点和固件");
                else{
                    status=next;last=SystemClock.elapsedRealtime();
                    readings[0].clear();readings[1].clear();
                    readings[0].merge(next.board,last);readings[1].merge(next.motor,last);
                    center.a.timer.postDelayed(tick,1000);
                }
                center.update();
            });
        });
        center.a.timer.postDelayed(()->{
            if(token==generation&&request==attempt&&socket!=null)
                close(socket);
        },3300);
    }
}
