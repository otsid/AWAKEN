package local.roaddeck;

import android.net.wifi.p2p.*;
import android.os.Build;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Android Wi-Fi Direct. Discovery is limited to a visible, user-opened picker. */
final class CarDirect {
    private final Main a;
    private final WifiP2pManager manager;
    private WifiP2pManager.Channel channel;
    private DriveDialog dialog,confirmation;
    private TextView status;
    private LinearLayout list;
    private boolean discovering,connecting,checking;
    private String target;
    private CarCode scanned;
    private PxcPanel afterPairing;
    private int attempt;
    private final CarLink owner;
    private boolean requested,accepted,matched,reusing,borrowed;
    private String pairingFailure,retryPeer;
    private int responses;
    private Runnable unregister;
    private final Runnable expired=()->{
        if(!showing())return;
        if(pairingFailure!=null){
            fail(pairingFailure+"。"+CarPairing.recheckResult(responses,matched,false));
        }else fail(reusing?"已有直连尚未就绪，请检查本车连接后重试":
            CarPairing.timeout(connecting,requested,accepted));
    };
    private final Runnable refresh=this::poll;

    CarDirect(Main host,CarLink owner){
        a=host;this.owner=owner;manager=a.getSystemService(WifiP2pManager.class);
    }
    private String localStatus(){
        String permission=Build.VERSION.SDK_INT>=33?android.Manifest.permission.NEARBY_WIFI_DEVICES:Main.FINE;
        String label=Build.VERSION.SDK_INT>=33?"附近设备":"精确位置";
        String wifi="未知",location="未知";
        try{
            android.net.wifi.WifiManager w=a.getApplicationContext().getSystemService(android.net.wifi.WifiManager.class);
            if(w!=null)wifi=w.isWifiEnabled()?"已开启":"未开启";
        }catch(RuntimeException ignored){}
        try{
            if(Build.VERSION.SDK_INT>=28){
                android.location.LocationManager l=a.getSystemService(android.location.LocationManager.class);
                if(l!=null)location=l.isLocationEnabled()?"已开启":"未开启";
            }
        }catch(RuntimeException ignored){}
        return "Android "+Build.VERSION.RELEASE+" · API "+Build.VERSION.SDK_INT+
            "\nWi-Fi "+wifi+" · 系统定位 "+location+"\n"+label+"权限 "+(a.checkSelfPermission(permission)==0?"已授予":"未授予")+
            " · 直连能力 "+(supported()?"支持":"不支持");
    }
    private void progress(String step){
        status.setText(step);PxcLog.group(a,step);
    }
    private void fail(String reason){
        CarCode code=scanned;
        String peer=CarPairing.retryTarget(target!=null?target:retryPeer,code==null?null:code.peer);
        boolean prompt=showing()&&a.visible&&!a.isFinishing()&&a.screen==5&&!a.roadMap.driving();
        PxcLog.group(a,reason+" · "+localStatus().replace('\n',' '));
        closePicker();
        if(!prompt)return;
        new DriveDialog.Builder(a).setTitle("Wi-Fi 直连未完成")
            .setMessage(reason+"\n"+(peer==null?"重试后请选择本车。":"重试只匹配刚才的车机。")+"请在手机上确认连接。")
            .setNegativeButton("关闭",null)
            .setNeutralButton("车机热点",(d,i)->owner.hotspot())
            .setPositiveButton("重新配对",(d,i)->owner.retryDirect(code,peer)).show();
    }
    boolean supported(){return manager!=null&&a.getPackageManager().hasSystemFeature("android.hardware.wifi.direct");}
    boolean pending(){return connecting;}
    boolean active(){return target!=null;}
    private boolean current(int id){return attempt==id&&channel!=null;}
    private static boolean matches(WifiP2pGroup group,String address){
        if(group==null||address==null)return false;
        if(!group.isGroupOwner())return group.getOwner()!=null&&CarPairing.samePeer(address,group.getOwner().deviceAddress);
        for(WifiP2pDevice peer:group.getClientList())
            if(CarPairing.samePeer(address,peer.deviceAddress))return true;
        return false;
    }
    void confirmTarget(String iface,java.net.InetAddress approved,Runnable ready){
        readGroup((group,peer,phoneOwns,serial)->{
            if(!iface.equals(group)||peer!=null&&!peer.equals(approved)||peer==null&&serial!=null){
                report("直连组或目标地址已变化，请重新核对");return;
            }
            ready.run();
        });
    }
    private interface GroupResult {
        void accept(String iface,java.net.InetAddress peer,boolean phoneOwns,String serial);
    }
    void forTrial(PxcPanel panel){
        readGroup((iface,peer,owner,serial)->panel.direct(iface,peer,owner,serial,target,ownerName));
    }
    private String ownerName;
    private void readGroup(GroupResult result){
        final int id=attempt;
        if(!active()||channel==null){report("直连已断开，请重新组网");return;}
        try{
            manager.requestGroupInfo(channel,g->{
                if(!current(id)||!matches(g,target)){report("直连组已变化，请重新核对");return;}
                try{
                    manager.requestConnectionInfo(channel,info->{
                        if(!current(id)||info==null||!info.groupFormed||info.isGroupOwner!=g.isGroupOwner()){
                            report("直连组尚未就绪，请重新核对");return;
                        }
                        java.net.InetAddress peer=info.isGroupOwner?null:info.groupOwnerAddress;
                        if(info.isGroupOwner)for(WifiP2pDevice client:g.getClientList()){
                            if(!CarPairing.samePeer(target,client.deviceAddress))continue;
                            if(Build.VERSION.SDK_INT>=35)peer=client.getIpAddress();
                            break;
                        }
                        String serial=scanned!=null&&target!=null&&target.equalsIgnoreCase(scanned.peer)
                            ?scanned.serial:null;
                        if(g.getInterface()==null||g.getInterface().isEmpty()){
                            report("系统尚未提供直连接口");return;
                        }
                        ownerName=!info.isGroupOwner&&g.getOwner()!=null?g.getOwner().deviceName:null;
                        result.accept(g.getInterface(),peer,info.isGroupOwner,serial);
                    });
                }catch(RuntimeException e){report("无法读取直连地址");}
            });
        }catch(RuntimeException e){report("请检查附近设备权限");}
    }
    private void report(String message){
        PxcLog.group(a,message);
        if(a.visible)a.tell(message);
    }
    void verify(){
        if(!active()||connecting||channel==null||checking||dialog!=null)return;
        int id=attempt;
        checking=true;
        try{
            manager.requestGroupInfo(channel,g->{
                if(!current(id))return;
                checking=false;
                if(dialog==null&&!matches(g,target))release();
            });
        }catch(RuntimeException e){release();}
    }
    void open(CarCode code,PxcPanel panel){open(code,panel,null);}
    void open(CarCode code,PxcPanel panel,String retry){
        if(!supported()){a.tell("本机不支持 Wi-Fi Direct");return;}
        if(dialog!=null)return;
        if(code!=null&&!CarPairing.usablePeer(code.peer)){report("直连码设备地址不可用，请重新扫码");return;}
        if(!active())scanned=code;
        else if(code!=null){
            if(!target.equalsIgnoreCase(code.peer)){report("请先断开其他直连设备");return;}
            scanned=code;
        }
        retryPeer=retry;
        if(retry!=null)PxcLog.group(a,"用户重试 · 仅匹配上次选择的车机");
        else PxcLog.beginGroup(a,(code==null?"手动直连":"已取得直连设备地址")+" · "+localStatus().replace('\n',' '));
        if(channel==null){
            final int session=++attempt;
            try{channel=manager.initialize(a,a.getMainLooper(),()->{
                if(current(session)){
                    if(target!=null)retryPeer=target;
                    target=null;fail("Wi-Fi Direct 服务已关闭");
                }
            });}catch(RuntimeException ignored){}
            if(channel==null){report("无法初始化 Wi-Fi Direct");retryPeer=null;return;}
        }
        afterPairing=code==null?null:panel;
        int id=attempt;
        list=a.box(false,0,0);
        status=a.label("正在检查直连状态…",16,Main.WHITE);
        a.add(list,status,0,35);
        DriveDialog d=new DriveDialog.Builder(a).setTitle("AE5 / AE5i Pro · Wi-Fi 直连")
            .setView(list).setNegativeButton("关闭",null).create();
        dialog=d;
        d.setOnDismissListener(x->{if(dialog==d)closePicker();});
        d.show();
        a.timer.postDelayed(expired,30000);
        try{
            manager.requestGroupInfo(channel,g->{
                if(!current(id)||dialog!=d||!showing())return;
                if(g!=null){
                    a.timer.removeCallbacks(expired);
                    String wanted=CarPairing.reuseTarget(target,code==null?retryPeer:code.peer);
                    if(matches(g,wanted)){
                        if(code!=null){reuse(wanted,panel);return;}
                        status.setText("已与所选设备组网 · 未投屏");
                        a.add(list,a.button("使用已有直连",Main.MINT,Main.INK,v->reuse(wanted,panel)),0,48);
                        if(target==null)return; // A matching group found during retry belongs to the system.
                        if(borrowed){
                            a.add(list,a.button("停止使用，保留系统连接",0x18ffffff,Main.WHITE,v->{
                                target=null;finish("已停止使用该直连");
                            }),0,48);
                        }else a.add(list,a.button("断开本次直连",0x18ffffff,Main.WHITE,v->disconnect()),0,48);
                    }else if(code==null&&retryPeer==null&&target==null&&!g.isGroupOwner()&&g.getOwner()!=null&&
                            CarPairing.usablePeer(g.getOwner().deviceAddress)){
                        // With no QR or previous selection, only the rider can select this peer.
                        WifiP2pDevice peer=g.getOwner();
                        String address=peer.deviceAddress;
                        progress("已有直连 · 仅在核对是本车后使用");
                        a.add(list,a.button("使用 "+peerLabel(peer),Main.MINT,Main.INK,v->reuse(address,panel)),0,48);
                    }else{
                        target=null;progress("已有直连无法匹配本车，已保留原连接");
                    }
                    return;
                }
                target=null;borrowed=false;discover(id);
            });
        }catch(RuntimeException e){target=null;fail("无法读取直连组，请检查附近设备权限和 Wi-Fi");}
    }
    private boolean showing(){return dialog!=null&&dialog.acceptsInput();}
    private static String peerLabel(WifiP2pDevice peer){
        String name=peer.deviceName==null?"":peer.deviceName.trim();
        if(name.isEmpty()||!CarCode.safe(name))name="未命名设备";
        return name+"  ·  "+peer.deviceAddress.substring(12);
    }
    private void reuse(String address,PxcPanel panel){
        if(!showing()||reusing||!CarPairing.usablePeer(address))return;
        if(target==null||requested)borrowed=true;
        target=address;afterPairing=panel;
        connecting=reusing=true;
        requested=false; // No pending connect to cancel when closing an existing group.
        for(int i=list.getChildCount()-1;i>0;i--)list.removeViewAt(i);
        if(pairingFailure==null)progress("发现匹配的已有直连 · 正在核对组网状态");
        a.timer.removeCallbacks(expired);a.timer.postDelayed(expired,pairingFailure==null?5000:CarPairing.RECOVERY_MS);
        poll();
    }
    private void discover(int id){
        status.setText(retryPeer!=null?"重新搜索 · 只匹配上次选择的车机":
            scanned==null?"搜索中 · 请在车机开启直连，只选自己的设备":"搜索中 · 仅显示与所选地址匹配的车机");
        PxcLog.group(a,scanned==null?"正在搜索附近直连设备":"正在匹配所选车机");
        try{
            discovering=true;
            manager.discoverPeers(channel,new WifiP2pManager.ActionListener(){
                public void onSuccess(){if(current(id)&&discovering)poll();}
                public void onFailure(int reason){
                    if(current(id)&&discovering)fail("搜索失败 · "+CarPairing.actionFailure(reason));
                }
            });
        }catch(RuntimeException e){fail("搜索失败，请检查附近设备权限");}
    }
    private void paired(){
        PxcPanel panel=afterPairing;
        connecting=false;
        finish(reusing?"已复用所选设备的直连 · 尚未投屏":"已配对并与所选设备组网 · 尚未投屏");
        if(panel!=null)forTrial(panel);
    }
    private void poll(){
        if(channel==null||!showing())return;
        int id=attempt;
        try{
            if(connecting){
                manager.requestGroupInfo(channel,g->{
                    if(!current(id)||!connecting||!showing())return;
                    responses++;
                    if(!matches(g,target)){
                        if(pairingFailure!=null){
                            if(g==null&&!matched)return; // Android may publish a group after connect() fails.
                            fail(pairingFailure+"。"+(matched?"本车直连组已断开":
                                CarPairing.recheckResult(responses,false,g!=null)));
                        }else if(reusing)fail("已有直连已变化，已停止复用");
                        return;
                    }
                    if(!matched){matched=true;progress("已匹配直连组 · 正在确认网络状态");}
                    try{
                        manager.requestConnectionInfo(channel,info->{
                            if(current(id)&&connecting&&showing()&&info!=null&&
                                CarPairing.ready(matches(g,target),info.groupFormed,info.isGroupOwner,g.isGroupOwner()))paired();
                        });
                    }catch(RuntimeException e){fail("无法确认直连组状态");}
                });
            }else if(discovering){
                manager.requestPeers(channel,peers->{
                    if(!current(id)||!discovering||!showing())return;
                    for(WifiP2pDevice p:peers.getDeviceList()){
                        String address=p.deviceAddress;
                        if(scanned!=null&&!scanned.peer.equalsIgnoreCase(address))continue;
                        if(retryPeer!=null&&!CarPairing.samePeer(retryPeer,address))continue;
                        if(!CarPairing.usablePeer(address)||
                                list.findViewWithTag(address.toUpperCase(java.util.Locale.ROOT))!=null)continue;
                        final String label=peerLabel(p);
                        TextView button=a.button(label,0x18ffffff,Main.WHITE,v->confirm(label,address));
                        button.setTag(address.toUpperCase(java.util.Locale.ROOT));a.add(list,button,0,48);
                        // A scanned MAC names one device. Offer pairing once, never connect silently.
                        if(afterPairing!=null||retryPeer!=null){
                            progress(retryPeer==null?"已匹配所选设备 · 请在手机上点「连接」":"已匹配上次选择的车机 · 请确认连接");
                            confirm(label,address);return;
                        }
                    }
                });
            }
            a.timer.postDelayed(refresh,1400);
        }catch(RuntimeException e){fail("直连状态不可用，请重新打开");}
    }
    private void confirm(String label,String address){
        if(!showing()||!discovering||confirmation!=null)return;
        DriveDialog prompt=new DriveDialog.Builder(a).setTitle("连接此设备？")
            .setMessage(label+"\n在手机上点「连接」后，车机会自动连接，无需在车机上操作。当前 Wi-Fi 可能会断开。")
            .setNegativeButton("取消",null).setPositiveButton("连接",(d,i)->connect(address)).create();
        confirmation=prompt;
        prompt.setOnDismissListener(d->{if(confirmation==prompt)confirmation=null;});
        prompt.show();
    }
    private void connect(String address){
        if(!showing()||channel==null||!discovering)return;
        discovering=false;a.timer.removeCallbacks(refresh);
        for(int i=list.getChildCount()-1;i>0;i--)list.removeViewAt(i);
        target=address;connecting=true;
        progress("手机已选择设备 · 正在停止搜索");
        a.timer.removeCallbacks(expired);a.timer.postDelayed(expired,5000);
        final int id=attempt;
        // Serialize the two system operations. An accepted stop is not a pairing result.
        try{
            manager.stopPeerDiscovery(channel,new WifiP2pManager.ActionListener(){
                public void onSuccess(){if(current(id)&&showing()&&connecting&&!requested)submit(id,address);}
                public void onFailure(int reason){
                    if(!current(id)||!showing()||!connecting||requested)return;
                    PxcLog.group(a,"停止搜索返回 "+reason);
                    // Some devices have already ended discovery when the user confirms.
                    if(reason==WifiP2pManager.ERROR)submit(id,address);
                    else fail("停止搜索失败 · "+CarPairing.actionFailure(reason));
                }
            });
        }catch(RuntimeException e){fail("无法停止搜索，请检查直连服务与权限");}
    }
    private void submit(int id,String address){
        requested=true;
        progress("正在向系统申请配对 · 优先由车机建组");
        a.timer.removeCallbacks(expired);a.timer.postDelayed(expired,60000);
        if(Build.VERSION.SDK_INT>=35)unregister=Events.listen(this,id);
        try{
            WifiP2pConfig config=new WifiP2pConfig();
            config.deviceAddress=address;
            config.wps.setup=android.net.wifi.WpsInfo.PBC;
            config.groupOwnerIntent=CarPairing.PREFER_DASHBOARD_OWNER;
            manager.connect(channel,config,new WifiP2pManager.ActionListener(){
                public void onSuccess(){
                    if(!current(id)||!connecting||!showing())return;
                    accepted=true;
                    progress("系统已受理配对请求 · 正在自动组网");
                    poll();
                }
                public void onFailure(int reason){
                    if(!current(id)||!connecting||!showing())return;
                    String failure="发起配对失败 · "+CarPairing.actionFailure(reason);
                    if(!CarPairing.canRecheck(reason)){
                        requested=false;fail(failure);return;
                    }
                    // The system can finish another negotiation between discovery and connect().
                    pairingFailure=failure;
                    progress("配对请求返回 "+reason+" · 正在复查已有直连（最多 "+CarPairing.RECOVERY_MS/1000+" 秒）");
                    if(Build.VERSION.SDK_INT>=29)try{
                        manager.requestP2pState(channel,state->{
                            if(current(id)&&connecting&&showing()&&pairingFailure!=null)
                                PxcLog.group(a,"复查时系统直连服务"+(state==WifiP2pManager.WIFI_P2P_STATE_ENABLED?"已开启":"未开启"));
                        });
                    }catch(RuntimeException ignored){PxcLog.group(a,"系统未提供直连服务状态");}
                    reuse(address,afterPairing);
                }
            });
        }catch(SecurityException e){fail("系统拒绝发起配对，请检查附近设备权限");}
        catch(RuntimeException e){fail("无法提交配对请求，请重新检查直连状态");}
    }
    /** System-wide negotiation events are hints only. Membership is checked separately. */
    @android.annotation.TargetApi(35)
    private static final class Events implements WifiP2pManager.WifiP2pListener {
        final CarDirect session;
        final int id;
        Events(CarDirect session,int id){this.session=session;this.id=id;}
        static Runnable listen(CarDirect session,int id){
            Events listener=new Events(session,id);
            try{
                session.manager.registerWifiP2pListener(session.a.getMainExecutor(),listener);
                return ()->{try{session.manager.unregisterWifiP2pListener(listener);}catch(RuntimeException ignored){}};
            }catch(RuntimeException|LinkageError ignored){return null;}
        }
        private void note(String hint){
            if(session.current(id)&&session.connecting&&session.showing())
                PxcLog.group(session.a,"系统事件 · "+hint);
        }
        @Override public void onGroupCreating(){note("正在协商直连组");}
        @Override public void onGroupCreationFailed(int reason){note(CarPairing.negotiation(reason));}
        @Override public void onGroupNegotiationRejectedByUser(){note("用户拒绝协商");}
    }
    private void disconnect(){
        final int id=attempt;
        try{
            manager.requestGroupInfo(channel,g->{
                if(!current(id)||!showing())return;
                if(!matches(g,target)||g.isGroupOwner()&&g.getClientList().size()>1){
                    a.tell("直连组已变化，请在系统中处理");return;
                }
                try{
                    manager.removeGroup(channel,new WifiP2pManager.ActionListener(){
                        public void onSuccess(){if(current(id)){target=null;finish("已断开直连");}}
                        public void onFailure(int reason){if(current(id))a.tell("未断开，请在系统中处理");}
                    });
                }catch(RuntimeException e){a.tell("请在系统中处理");}
            });
        }catch(RuntimeException e){a.tell("请在系统中处理");}
    }
    private void stopDiscovery(){
        a.timer.removeCallbacks(refresh);
        if(discovering&&channel!=null)try{manager.stopPeerDiscovery(channel,null);}catch(RuntimeException ignored){}
        discovering=false;
    }
    private void finish(String message){
        closePicker();
        report(message);
    }
    void closePicker(){
        afterPairing=null;
        if(unregister!=null){unregister.run();unregister=null;}
        a.timer.removeCallbacks(expired);stopDiscovery();
        if(confirmation!=null){confirmation.dismiss();confirmation=null;}
        if(dialog!=null){DriveDialog old=dialog;dialog=null;old.dismiss();list=null;status=null;}
        if(connecting){
            if(requested&&channel!=null)try{manager.cancelConnect(channel,null);}catch(RuntimeException ignored){}
            target=null;connecting=false;
        }
        requested=accepted=matched=reusing=false;pairingFailure=retryPeer=null;
        responses=0;
        if(target==null)release();
    }
    private void release(){
        attempt++;target=null;scanned=null;checking=borrowed=false;
        if(channel!=null&&Build.VERSION.SDK_INT>=27)try{channel.close();}catch(RuntimeException ignored){}
        channel=null;
    }
    void destroy(){closePicker();release();}
}
