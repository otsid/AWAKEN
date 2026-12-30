package local.roaddeck;

import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import local.roaddeck.CarLinkMenu.Feed;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Desktop streaming and the separate key simulator have distinct lifetimes. */
final class CastPanel {
    private final Main a;
    private CastStream stream,desktop;
    private DesktopControls controls;
    private CastDisplay display;
    static final int MIRROR_REQUEST=8751;
    private Feed feed=Feed.DECK;
    private CarHost host;
    String hostTitle(){return host==null?"智能车联":host.title;}
    private boolean requestingMirror;
    private Intent grant;
    private String backgroundResult;
    void resumed(){
        if(waiting&&grant!=null&&feed==Feed.MIRROR&&requestingMirror){
            requestingMirror=false;
            if(a.screen!=5||a.isFinishing()){stopDesktop();return;}
            start(null);
            return;
        }
        if(backgroundResult==null)return;
        String result=backgroundResult;backgroundResult=null;
        if(!active()&&!a.isFinishing()&&!a.roadMap.driving())showResult(null,result,false);
    }
    boolean carPlus(){return active()&&feed==Feed.PLUS;}
    boolean dashboard(){return active()&&feed==Feed.DECK;}
    boolean mirroring(){return active()&&feed==Feed.MIRROR;}
    boolean pattern(){return active()&&feed==Feed.PATTERN;}
    boolean active(){return desktop!=null;}
    boolean streaming(){return active()&&desktop.responsive();}
    String castStats(){return desktop==null||mirroring()?"":desktop.castStats();}
    android.view.Window window(){return display.source();}
    void hidden(){
        if(display!=null&&!display.hidePhone())failed();
    }
    void shown(){if(display!=null)display.restore();}
    void failed(){
        if(desktop!=null)desktop.endTrial("后台投屏不可用，请检查系统权限和设备支持");
        stopDesktop();
        if(a.visible)a.tell("后台投屏不可用，请检查系统权限和设备支持");
    }
    void pause(){
        if(controls!=null)controls.resetLocal();
        else if(!requestingMirror&&!carPlus()&&!mirroring()&&!pattern())stop();
    }
    void pageChanging(int screen){
        if(waiting&&screen!=0||!CastKeys.allowedPage(screen,a.vehicle.castPage()))stopDesktop();
        else if(controls!=null)controls.pageChanging(screen);
    }
    boolean key(android.view.KeyEvent event){return controls!=null&&controls.key(event);}
    void dialogChanged(){if(controls!=null)controls.dialogChanged();}
    private boolean waiting;
    private CastWifi pairing;
    private java.net.Socket wireless;
    private PxcSession pendingPxc;
    private AwakenLink.Request pendingLink;
    private GeometryLink geometry;
    private BarKeys.Learn learning;
    boolean canStudy(){
        if(!waiting&&!active())return true;
        a.tell("请先停止投屏，再开始学习或确认键码");return false;
    }
    BarKeys.Learn learning(){
        if(learning==null&&a.prefs.getBoolean("cast.bar.learning",false))learning=new BarKeys.Learn();
        return learning;
    }
    void learn(BarKeys.Learn draft,BarKeys save){
        android.content.SharedPreferences.Editor edit=a.prefs.edit();
        if(save!=null)save.save(edit::putInt);
        learning=draft;
        edit.putBoolean("cast.bar.learning",draft!=null).apply();
    }
    BarKeys physicalKeys(){return BarKeys.read(key->a.prefs.getInt(key,-1));}
    boolean panelLink(){return geometry!=null;}
    boolean beginPanel(GeometryLink link){
        if(!canLink())return false;
        geometry=link;feed=Feed.DECK;start(null);
        return true;
    }
    void endPanel(GeometryLink link){if(geometry==link)stopDesktop();}
    boolean link(){return desktop!=null&&desktop.link();}
    void linkMenu(){
        if(!canLink())return;
        new DriveDialog.Builder(a).setTitle("AWAKEN Link · 安卓互联")
            .setMessage("两台设备连接同一可信 Wi-Fi。接收端可用五键切换 AWAKEN 页面，包括应用列表、设置、车辆位置和行程统计。息屏后仍会发送，可从通知停止。原厂 AE5 请返回使用车机投屏。")
            .setNegativeButton("返回",null)
            .setNeutralButton("接收画面",(d,i)->{if(canLink())LinkReceiver.connect(a);})
            .setPositiveButton("发送桌面",(d,i)->{
                if(!canLink())return;
                pairing=new CastWifi(a,this,true);
                pairing.show();
            }).show();
    }
    private boolean canLink(){
        if(!a.visible||a.isFinishing()||a.roadMap.driving())return false;
        if(waiting||active()||pairing!=null||stream!=null){a.tell("请先结束当前投屏");return false;}
        return true;
    }
    void trial(PxcSession session,Feed selected,CarHost selectedHost){
        if(selected==Feed.PLUS&&learning()!=null){
            String msg="车把学习中，请选 AWAKEN 桌面或先在五键映射结束学习";
            session.log.end(msg);session.close();a.tell(msg);return;
        }
        if(waiting||active()||pairing!=null||stream!=null){
            session.log.end("请先结束当前投屏");session.close();a.tell("请先结束当前投屏");return;
        }
        pendingPxc=session;feed=selected;host=selectedHost;
        if(feed!=Feed.MIRROR){start(null);return;}
        waiting=requestingMirror=true;
        try{
            MediaProjectionManager manager=a.getSystemService(MediaProjectionManager.class);
            a.startActivityForResult(manager.createScreenCaptureIntent(),MIRROR_REQUEST);
        }catch(RuntimeException unavailable){cancelConsent("系统镜像不可用");}
    }
    void consent(int result,Intent data){
        if(!requestingMirror||!waiting||grant!=null)return;
        if(result!=android.app.Activity.RESULT_OK||data==null){cancelConsent("未授权手机镜像");return;}
        // onActivityResult arrives before onResume. Do not start a service while hidden.
        grant=data;
    }
    private void cancelConsent(String message){
        pendingPxc.log.end("[input] "+message);
        stopDesktop();a.tell(message);
    }
    void foregroundReady(){
        if(!mirroring()||grant==null)return;
        CastStream current=desktop;
        Intent permission=grant;grant=null;
        try{
            current.startMirror(a,permission,()->{
                if(desktop==current){stopDesktop();a.tell("系统已停止镜像");}
            });
        }catch(RuntimeException rejected){
            current.endTrial("[input] 系统未能开启镜像，请重新授权");
            stopDesktop();a.tell("系统未能开启镜像，请重新授权");
        }
    }
    void cancelPairing(CastWifi source){if(pairing==source)pairing=null;}
    boolean wifi(){return desktop!=null&&desktop.wifi();}
    private final Runnable launch=this::startDesktop;
    private TextView status,start;
    CastPanel(Main main){
        a=main;
        // Keep only the in-memory draft across a window/configuration change.
        Object previous=main.getLastNonConfigurationInstance();
        if(previous instanceof BarKeys.Learn)learning=(BarKeys.Learn)previous;
    }

    void project(){
        if(!canLink())return;
        new DriveDialog.Builder(a).setTitle("电脑投屏测试 · AE5 1024×600")
            .setMessage("仅连接可信电脑。五键可切换 AWAKEN 页面，包括应用列表、设置、车辆位置和行程统计，也能控制音乐。后台和息屏时继续投屏。按已有设置使用系统定位、记录行程并保持蓝牙连接，耗电会增加。在仪表页按手机返回键或关闭接收端即可停止。")
            .setNegativeButton("取消",null)
            .setNeutralButton("无线投屏",(d,i)->{
                if(a.visible&&!a.roadMap.driving()&&pairing==null){
                    pairing=new CastWifi(a,this,false);
                    pairing.show();
                }
            })
            .setPositiveButton("USB 投屏",(d,i)->start(null)).show();
    }
    private void start(java.net.Socket connection){start(connection,null);}
    void start(java.net.Socket connection,AwakenLink.Request link){
        pendingLink=link;
        wireless=connection;
        waiting=true;
        if(!a.visible||a.roadMap.driving()){stopDesktop();return;}
        a.go(0);
        // Wait for the settings page to be replaced before sending any frame.
        a.background.postOnAnimation(()->{
            if(waiting)a.background.postOnAnimation(launch);
        });
    }
    private void startDesktop(){
        if(!waiting)return;
        if(!a.visible||a.screen!=0||!a.background.isShown()||a.background.getWidth()==0||a.background.getHeight()==0){
            stopDesktop();return;
        }
        PxcSession session=pendingPxc;
        if(session!=null&&session.wifi()){
            // Reuse the real handshake. A throwaway TCP probe can consume the head unit's only slot.
            new Thread(()->{
                try{session.open();}catch(java.io.IOException failed){/* status recorded by session */}
                a.timer.post(()->{
                    if(!waiting||pendingPxc!=session)return;
                    if(!a.visible||a.screen!=0||a.isFinishing()||a.roadMap.driving()){stopDesktop();return;}
                    if(!session.ready()){
                        pendingPxc=null;waiting=false;grant=null;feed=Feed.DECK;host=null;
                        session.log.end(session.status());session.close();
                        showResult(session.conflict(),session.status(),session.offerRescan());return;
                    }
                    launchStream();
                });
            },"RoadDeck-PXC-setup").start();
            return;
        }
        launchStream();
    }
    private void showResult(PxcWire.Ports conflict,String message,boolean rescan){
        if(conflict!=null){a.settings.car.portConflict(conflict);return;}
        DriveDialog.Builder result=new DriveDialog.Builder(a).setTitle("AE5 投屏已结束").setMessage(message)
            .setNegativeButton("关闭",null)
            .setPositiveButton("投屏记录",(d,i)->PxcLog.show(a));
        if(rescan)result.setNeutralButton("现场重扫",(d,i)->a.settings.car.rescanInstrument());
        result.show();
    }
    private void launchStream(){
        waiting=false;
        Ae5Keys.PanelInput input=null;
        if((geometry!=null||pendingPxc!=null)&&(feed==Feed.DECK||feed==Feed.PLUS)){
            input=new Ae5Keys.PanelInput(physicalKeys(),learning(),
                feed==Feed.DECK&&a.prefs.getBoolean("cast.bar.feedback",false));
            if(geometry!=null)geometry.input(input);
            else{pendingPxc.input(input);pendingPxc.log.keys(input);}
        }
        if(feed==Feed.DECK){
            display=new CastDisplay(a);
            controls=new DesktopControls(a,read(CastMapping.DECK),input);
        }
        CastStream.Listener listener=(source,text,done)->a.timer.post(()->{
            if(desktop!=source)return;
            if(!done){if(a.visible)a.tell(text);return;}
            if(feed!=Feed.DECK&&!a.visible)backgroundResult=text;
            stopDesktop();
            if(a.visible&&source.trial()&&!a.roadMap.driving()&&!a.isFinishing()){
                showResult(source.conflict(),text,false);
            }else if(a.visible)a.tell(text);
        });
        desktop=feed==Feed.PATTERN||feed==Feed.MIRROR?new CastStream(listener,pendingPxc,feed==Feed.MIRROR):
            feed==Feed.PLUS?new CastStream(listener,pendingPxc,new CarPlusInput(host,pendingPxc.log,read(host.mapping))):
            new CastStream(listener,new DesktopFrame(a,controls),wireless,pendingPxc,pendingLink);
        wireless=null;pendingPxc=null;pendingLink=null;
        if(geometry!=null)desktop.geometry=geometry;
        if(!CastService.begin(a,this)){failed();return;}
        if(carPlus()&&!new CarHostLauncher(a).launch(host)){
            String reason="无法打开"+hostTitle()+"，请确认已启用车联服务";
            desktop.endTrial("[input] "+reason);
            stopDesktop();showResult(null,reason,false);return;
        }
        a.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if(!mirroring())desktop.start();
    }
    void stalled(){
        if(desktop!=null)desktop.endTrial("投屏长时间无响应，手机已停止投屏");
        stopDesktop();
    }
    boolean stopDesktop(){
        if(pairing!=null)pairing.cancel();
        if(pendingPxc!=null){
            pendingPxc.log.end("未启动投屏，请保持仪表页在前台");
            pendingPxc.finish();pendingPxc=null;
        }
        pendingLink=null;
        if(!waiting&&desktop==null)return false;
        if(wireless!=null){
            CastWifi.disconnect(wireless);
            wireless=null;
        }
        boolean wasDashboard=dashboard();
        if(geometry!=null){geometry.close();geometry=null;}
        requestingMirror=false;grant=null;feed=Feed.DECK;host=null;
        waiting=false;a.background.removeCallbacks(launch);
        if(desktop!=null){
            desktop.cancel();desktop=null;
            if(controls!=null){controls.close();controls=null;a.vehicle.castStopped();}
            if(display!=null){display.restore();display=null;}
            CastService.end(a,this);
            a.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if(!a.visible&&wasDashboard)a.suspendDashboard();
        }
        return true;
    }
    private int[] read(CastMapping source){
        return source.read(key->a.prefs.getInt(key,-1));
    }
    void mapping(){new CastMappingDialog(a,this::show).show();}
    private void show(){
        if(!canLink())return;
        LinearLayout box=a.box(false,0,0);
        status=a.label("等待连接  ·  1024 × 600  /  H.264",17,Main.WHITE);
        a.add(box,status,0,44);
        start=a.button("连接电脑",Main.MINT,Main.INK,v->{
            if(stream!=null){stop();return;}
            status.setText("正在连接电脑…");start.setText("停止测试");
            stream=new CastStream((source,text,done)->a.timer.post(()->{
                if(source!=stream)return;
                status.setText(text);
                if(done){stream=null;start.setText("重新连接");}
            }),read(CastMapping.DECK));
            stream.start();
        });
        a.add(box,start,0,56);
        DriveDialog dialog=new DriveDialog.Builder(a).setTitle("投屏测试 · USB")
            .setMessage("请使用五键模拟接收端。仅发送模拟仪表，不投送真实桌面。关闭窗口或切到后台即停止。")
            .setView(box).setNegativeButton("关闭",null).create();
        dialog.setOnDismissListener(d->{stop();status=null;start=null;});
        dialog.show();
    }
    void stop(){
        stopDesktop();
        if(stream==null)return;
        CastStream old=stream;stream=null;
        old.cancel();
        start.setText("重新连接");status.setText("测试已停止");
    }
}
