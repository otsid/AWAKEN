package local.roaddeck;

import android.net.*;
import local.roaddeck.CarLinkMenu.Feed;
import android.text.method.DigitsKeyListener;
import android.widget.EditText;
import java.io.IOException;
import java.net.*;
import java.util.ArrayList;
import java.util.Set;

/** Keep the selected Wi-Fi network and the destination visible to the rider. */
final class PxcPanel {
    private final Main a;
    private final DriveDialog menu;
    private String directInterface,directPeer,selectedName;
    private final PxcWire.Mode mode;
    private final Feed feed;
    private final CarHost host;
    private final PxcWire.Output output;
    enum CodeSource {
        CAMERA("相机扫码"), IMAGE("图片识别"), SAVED("已记住本车");
        final String label;
        CodeSource(String label){this.label=label;}
    }
    private boolean remembered;
    PxcPanel(Main a,DriveDialog menu){
        this.a=a;this.menu=menu;mode=a.settings.car.mode();feed=a.settings.car.feed();output=a.settings.car.output();
        host=a.settings.car.host();
    }
    private boolean valid(){
        return menu!=null&&menu.acceptsInput()&&a.visible&&!a.isFinishing()&&a.screen==5&&!a.roadMap.driving();
    }
    private static final class Link {
        final InetAddress local,suggested;
        final int prefix;
        final Network network;
        final String route;
        final boolean direct;
        final String serial;
        final PxcWire.Source source;
        Link(InetAddress ip,int prefix,InetAddress candidate,Network network,String route,boolean direct,String serial){
            this(ip,prefix,candidate,network,route,direct,serial,direct?PxcWire.Source.MANUAL:PxcWire.Source.GATEWAY);
        }
        Link(InetAddress ip,int prefix,InetAddress candidate,Network network,String route,boolean direct,String serial,PxcWire.Source source){
            this.local=ip;this.prefix=prefix;this.network=network;this.route=route;this.direct=direct;
            this.serial=serial;
            suggested=PxcWire.suggestion(ip,prefix,candidate);
            this.source=suggested==null?PxcWire.Source.MANUAL:source;
        }
        String hint(){
            return direct?"直连候选":source==PxcWire.Source.DHCP?"DHCP 服务器候选":"网关候选";
        }
        boolean verifyHotspot(){return !direct&&serial!=null;}
    }
    private static String networkName(NetworkCapabilities caps){
        // Android can redact the SSID. Do not request more permissions or query a different network.
        if(android.os.Build.VERSION.SDK_INT>=29)try{
            Object info=caps.getTransportInfo();
            if(info instanceof android.net.wifi.WifiInfo){
                String name=((android.net.wifi.WifiInfo)info).getSSID();
                if(name!=null&&name.length()>1&&name.charAt(0)=='"'&&name.charAt(name.length()-1)=='"')
                    name=name.substring(1,name.length()-1);
                return name;
            }
        }catch(RuntimeException ignored){}
        return null;
    }
    void wifi(Network requested){wifi(requested,null,null);}
    void wifi(Network requested,String scannedSerial,CodeSource codeSource){
        if(!valid())return;
        if(mode==PxcWire.Mode.ZEEHO)scannedSerial=null;
        remembered=codeSource==CodeSource.SAVED;
        ArrayList<Link> links=new ArrayList<>();
        try{
            ConnectivityManager cm=a.getSystemService(ConnectivityManager.class);
            Network[] choices=requested!=null?new Network[]{requested}:cm.getAllNetworks();
            for(Network n:choices){
                NetworkCapabilities caps=cm.getNetworkCapabilities(n);
                if(caps==null||!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    ||!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))continue;
                LinkProperties link=cm.getLinkProperties(n);
                if(link==null||link.getInterfaceName()!=null&&link.getInterfaceName().startsWith("p2p"))continue;
                ArrayList<InetAddress> routes=new ArrayList<>();
                for(RouteInfo r:link.getRoutes())
                    if(r.isDefaultRoute()&&r.getGateway() instanceof Inet4Address)routes.add(r.getGateway());
                for(LinkAddress ip:link.getLinkAddresses()){
                    if(!(ip.getAddress() instanceof Inet4Address)||!ip.getAddress().isSiteLocalAddress())continue;
                    Set<InetAddress> candidates=PxcWire.gateways(ip.getAddress(),ip.getPrefixLength(),routes);
                    String route=PxcWire.wlanLabel(requested!=null,networkName(caps));
                    if(scannedSerial!=null)route+=" · "+codeSource.label+"，待核对";
                    if(candidates.isEmpty()&&android.os.Build.VERSION.SDK_INT>=30){
                        InetAddress server=PxcWire.dhcpFallback(ip.getAddress(),ip.getPrefixLength(),routes,link.getDhcpServerAddress());
                        if(server!=null){
                            links.add(new Link(ip.getAddress(),ip.getPrefixLength(),server,n,route,false,scannedSerial,PxcWire.Source.DHCP));
                            continue;
                        }
                    }
                    // A connected network with no default route can still use a manual address.
                    if(candidates.isEmpty())candidates.add(null);
                    for(InetAddress gateway:candidates)
                        links.add(new Link(ip.getAddress(),ip.getPrefixLength(),gateway,n,route,false,scannedSerial));
                }
            }
        }catch(RuntimeException unavailable){
            PxcLog.setup(a,"无法读取 Wi-Fi 网络");
            a.tell("无法读取 Wi-Fi 网络，请检查连接后重试");return;
        }
        if(links.isEmpty()&&scannedSerial!=null){
            PxcLog.setup(a,"扫码核对未开始 · 未取得热点地址");
            a.tell("请先连上本车热点，再扫投屏码");return;
        }
        if(links.isEmpty()){edit(null);return;}
        select(links);
    }
    private void select(ArrayList<Link> links){
        if(links.size()==1){offer(links.get(0));return;}
        String[] names=new String[links.size()];
        for(int i=0;i<names.length;i++){
            Link link=links.get(i);
            names[i]=link.route+" · 手机 "+link.local.getHostAddress()+" · "+
                (link.suggested==null?"手动填写":link.hint()+" "+link.suggested.getHostAddress());
        }
        new DriveDialog.Builder(a).setTitle("选择车机所在网络")
            .setMessage("发现多个可选地址，请选择本车的网络和目标。")
            .setItems(names,(d,i)->offer(links.get(i))).setNegativeButton("取消",null).show();
    }
    // Require a route on the selected link itself. A default Internet route is not proof.
    static boolean onLink(LinkProperties props,InetAddress peer){
        for(RouteInfo r:props.getRoutes()){
            if(r.isDefaultRoute()||r.hasGateway()||!r.matches(peer))continue;
            if(r.getInterface()!=null&&!r.getInterface().equals(props.getInterfaceName()))continue;
            if(android.os.Build.VERSION.SDK_INT>=29&&r.getType()!=RouteInfo.RTN_UNICAST)continue;
            return true;
        }
        return false;
    }
    void direct(String iface,InetAddress peer,boolean phoneOwns,String serial,String mac,String name){
        if(!valid())return;
        ArrayList<Link> links=new ArrayList<>();
        boolean found=false;
        try{
            directInterface=iface;directPeer=mac;
            if(mode==PxcWire.Mode.ZEEHO)serial=null;
            if(PxcWire.zeehoName(name))selectedName=name;
            ConnectivityManager cm=a.getSystemService(ConnectivityManager.class);
            for(Network n:cm.getAllNetworks()){
                LinkProperties props=cm.getLinkProperties(n);
                NetworkCapabilities caps=cm.getNetworkCapabilities(n);
                if(iface==null||iface.isEmpty()||props==null||!iface.equals(props.getInterfaceName())
                    ||caps==null||!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    ||!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))continue;
                found=true;
                ArrayList<InetAddress> routes=new ArrayList<>();
                for(RouteInfo r:props.getRoutes())
                    if(r.isDefaultRoute()&&r.hasGateway()&&r.getGateway() instanceof Inet4Address)
                        routes.add(r.getGateway());
                for(LinkAddress entry:props.getLinkAddresses()){
                    InetAddress ip=entry.getAddress();
                    int prefix=entry.getPrefixLength();
                    if(!(ip instanceof Inet4Address)||!ip.isSiteLocalAddress()||prefix<1||prefix>30)continue;
                    String route=phoneOwns?"直连 · 手机为组主":"直连 · 车机为组主";
                    Set<InetAddress> gateways=PxcWire.gateways(ip,prefix,routes);
                    InetAddress matched=PxcWire.suggestion(ip,prefix,peer);
                    if(matched!=null){
                        if(!onLink(props,matched))continue;
                        if(!phoneOwns&&!gateways.isEmpty()&&!gateways.contains(matched))continue;
                        PxcWire.Source source=!phoneOwns&&gateways.contains(matched)?
                            PxcWire.Source.GATEWAY:PxcWire.Source.MANUAL;
                        links.add(new Link(ip,prefix,matched,n,route,true,serial,source));
                    }else if(serial==null&&peer==null){
                        if(phoneOwns||gateways.isEmpty())links.add(new Link(ip,prefix,null,n,route,true,null));
                        else for(InetAddress gateway:gateways)if(onLink(props,gateway))
                            links.add(new Link(ip,prefix,gateway,n,route+" · 待确认网关",true,null,PxcWire.Source.GATEWAY));
                    }
                }
            }
        }catch(RuntimeException unavailable){links.clear();}
        if(!links.isEmpty()){
            PxcLog.group(a,"已匹配直连组接口和系统 Network，等待核对目标");
            select(links);return;
        }
        String reason=found?"直连地址或到车机的路由未就绪":"系统未提供匹配直连接口的 Network";
        PxcLog.group(a,reason+"，未使用默认网络");
        new DriveDialog.Builder(a).setTitle("直连网络尚未就绪")
            .setMessage(reason+"。请稍后再试，或改用车机热点。").setNegativeButton("知道了",null).show();
    }
    private void offer(Link link){
        if(!valid())return;
        if(link.suggested==null){
            if(link.serial!=null){
                PxcLog.setup(a,"扫码设备地址未就绪，未启动投屏");
                a.tell("未取得本车地址，请等待组网完成后重新扫码");return;
            }
            edit(link);return;
        }
        PxcLog.setup(a,link.route+" · 已获取候选地址，等待确认投屏");
        confirm(link,link.suggested);
    }
    private void edit(Link link){
        if(!valid())return;
        DriveDialog.Builder b=new DriveDialog.Builder(a).setTitle("填写车机地址")
            .setNegativeButton("取消",null);
        if(link==null){
            PxcLog.setup(a,"未取得可用的 Wi-Fi IPv4 地址");
            b.setTitle("未连接车机网络").setMessage("请先连接本车热点，或在「手动连接」中选择 Wi-Fi 直连。").show();
            return;
        }
        EditText field=new EditText(a);
        PxcLog.setup(a,link.route+(link.suggested==null?" · 缺少目标地址":" · 手动修改地址"));
        field.setHint("输入车机 IPv4 地址");
        field.setKeyListener(DigitsKeyListener.getInstance("0123456789."));
        if(link.suggested!=null)field.setText(link.suggested.getHostAddress());
        String hint=link.suggested==null?"未获取车机地址，请按仪表显示填写，或改用其他组网方式。":
            "仅在仪表显示其他地址时修改。";
        if(mode!=PxcWire.Mode.ZEEHO&&!link.direct&&!link.verifyHotspot())hint+="\n若车机要求序列号，请取消并扫本车投屏码，选「用当前热点」。";
        DriveDialog dialog=b.setMessage(link.route+" · 手机 "+link.local.getHostAddress()+"\n"+hint)
            .setView(field).setPositiveButton("下一步",null).show();
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!dialog.acceptsInput())return;
            try{
                InetAddress target=PxcWire.peer(link.local,link.prefix,field.getText().toString().trim());
                dialog.dismiss();
                confirm(link,target);
            }catch(IOException invalid){
                PxcLog.setup(a,"目标地址无效或不在同一局域网");
                field.setError("请填写同一局域网内的车机 IPv4 地址");
            }
        });
    }
    private void confirm(Link link,InetAddress target){
        if(!valid())return;
        if(!PxcWire.pairingTarget(link.serial,link.suggested,target)){
            PxcLog.setup(a,"[serial] 扫码目标已改变，未启动投屏");
            a.tell("地址已更改，请重新扫码。请重新选择车机网络");return;
        }
        if(mode==PxcWire.Mode.ZEEHO&&!link.direct){
            // A system-selected Wi-Fi can have a redacted SSID. Never substitute
            // a different (e.g. default internet) network's name.
            String name=a.settings.car.selectedHotspot(link.network);
            if(name==null)try{
                name=networkName(a.getSystemService(ConnectivityManager.class).getNetworkCapabilities(link.network));
            }catch(RuntimeException ignored){}
            selectedName=PxcWire.zeehoName(name)?name:null;
        }
        String destination=target.getHostAddress();
        boolean scanFirst=mode!=PxcWire.Mode.ZEEHO&&!link.verifyHotspot()&&!link.direct;
        String source=link.route+" · "+(target.equals(link.suggested)?link.hint():"手动地址")
            +" · 手机 "+link.local.getHostAddress()+"/"+link.prefix;
        if(link.source==PxcWire.Source.DHCP&&target.equals(link.suggested))
            source+="。地址来自 DHCP，请核对是否为本车仪表";
        if(mode==PxcWire.Mode.ZEEHO){
            source+="。无需扫码，自动核对仪表能力和会话回显";
            if(link.direct)source+="，协商通过后加密记住直连地址";
        }
        if(link.verifyHotspot())source+="。仪表序列号匹配后才发送画面";
        else if(scanFirst)source+="。请先扫本车仪表码，无需扫码的仪表可在「更多」中手动投屏";
        String note=feedNote();
        if(link.network!=null&&feed!=Feed.MIRROR)note+="中断后仅在原网络向同一地址重试，最多两次。";
        DriveDialog.Builder dialog=new DriveDialog.Builder(a).setTitle("投屏到 "+destination+"？")
            .setMessage(feed.label+" · "+mode.label+" · "+source+"。\n"+note)
            .setPositiveButton(scanFirst?"扫仪表码":"确认投屏",(d,i)->{
                if(scanFirst)a.settings.car.scanForHotspot();
                else start(link,target);
            }).setNegativeButton("取消",null);
        if(scanFirst)dialog.setNeutralButton("更多",(d,i)->options(link,target));
        else if(link.verifyHotspot())dialog.setNeutralButton("重新扫码",(d,i)->a.settings.car.scanForHotspot());
        else if(link.serial==null&&link.suggested==null)dialog.setNeutralButton("修改地址",(d,i)->edit(link));
        dialog.show();
    }
    private String feedNote(){
        return (output.fps==0?"":output.label()+" · 以仪表协商为准。\n")+sourceNote();
    }
    private String sourceNote(){
        if(feed==Feed.PATTERN)return "仅发送彩条和帧计数，不采集屏幕，不响应仪表按键。通过通知或返回键停止。";
        if(feed==Feed.MIRROR)return "请停车操作。授权后将共享所选应用或整个屏幕，可能包含通知、位置和个人信息。传输未加密，仅在可信网络使用。不传声音，不响应仪表按键。通过系统或通知停止。";
        if(feed==Feed.DECK)return "请停车核对目标。传输未加密，无法验证对端身份。五键可切换 AWAKEN 页面，包括应用列表、设置、车辆位置和行程统计。后台和息屏时继续。在仪表页按手机返回键停止。";
        return "停车确认后打开"+host.title+"，"+host.guide+"。画面可能包含位置、联系人和通知。仪表链路未加密，无法验证对端身份。\n声音跟随手机输出，使用该车联的独立五键设置。可从通知停止投屏。";
    }
    private void options(Link link,InetAddress target){
        if(!valid())return;
        new DriveDialog.Builder(a).setTitle("投屏选项")
            .setItems(new String[]{"修改地址","手动投屏\n不使用投屏码"},(d,i)->{
                if(i==0){edit(link);return;}
                new DriveDialog.Builder(a).setTitle("确认手动投屏？")
                    .setMessage("请确认已连本车热点，仪表地址为 "+target.getHostAddress()+"。将使用"+mode.label+" · "+feed.label+"，不核对投屏码。"+
                        "\n"+feedNote())
                    .setNegativeButton("取消",null)
                    .setPositiveButton("确认投屏",(x,j)->start(link,target)).show();
            }).setNegativeButton("返回",(d,i)->confirm(link,target)).show();
    }
    private void start(Link link,InetAddress target){
        if(!valid())return;
        if(link.direct){
            a.settings.car.confirmDirect(directInterface,target,()->startVerified(link,target));
        }else startVerified(link,target);
    }
    private void startVerified(Link link,InetAddress target){
        if(!valid())return;
        PxcWire.Output current=a.settings.car.output();
        if(feed!=a.settings.car.feed()||host!=a.settings.car.host()||mode!=a.settings.car.mode()||current.full!=output.full||current.fps!=output.fps){
            a.tell("投屏选项已变化，请重新确认");return;
        }
        if(feed==Feed.PLUS&&!new CarHostLauncher(a).available(host)){a.tell("车联组件不可用，请重新选择投屏画面");return;}
        menu.dismiss();
        String route=link.route+(target.equals(link.suggested)?" · "+link.hint():" · 手动地址")+" · "+mode.label;
        a.tell("正在连接 · "+route);
        PxcLog.setup(a,route+" · 用户已确认投屏");
        PxcLog log=new PxcLog(a,link.direct,route);
        log.request(host==null?feed.label:host.title,output);
        log.step("[input] "+feed.label+(host==null?"":" · "+host.title+" · CarLife 4."+host.minor));
        if(output.fps!=0)log.step("[output] 请求 "+output.label());
        String serial=link.direct&&!target.equals(link.suggested)?null:link.serial;
        int version;
        try{version=a.getPackageManager().getPackageInfo(a.getPackageName(),0).versionCode;}
        catch(android.content.pm.PackageManager.NameNotFoundException missing){log.end("读取版本失败");return;}
        PxcSession session=new PxcSession(link.local,target,link.network,log,a.getPackageName(),
            link.prefix,target.equals(link.suggested)?link.source:PxcWire.Source.MANUAL,link.direct?directInterface:null,
            mode,true,serial,link.verifyHotspot(),selectedName,
            a.getSystemService(android.net.nsd.NsdManager.class),
            a.getSystemService(ConnectivityManager.class),version,output);
        if(link.verifyHotspot()&&!remembered)
            session.onSerialVerified(a.settings.car.rememberOnMatch(link.network,serial));
        if(link.direct&&mode==PxcWire.Mode.ZEEHO)
            session.onNativeRouteReady(a.settings.car.rememberDirect(directPeer));
        a.settings.cast.trial(session,feed,host);
    }
}
