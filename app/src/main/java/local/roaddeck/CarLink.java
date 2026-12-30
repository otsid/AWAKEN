package local.roaddeck;

import android.Manifest;
import android.content.Intent;
import android.net.*;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiNetworkSpecifier;
import android.os.Build;
import android.provider.Settings;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.ArrayList;
import local.roaddeck.SettingsStyle.Icon;

/** Network setup only. The AE5 radio link does not imply an OEM projection session. */
final class CarLink {
    static final int CAMERA=8742,DIRECT=8743,HOTSPOT=8744;
    private static final int FIND_HOTSPOT=8746;
    private static final String SAVED_DIRECT="ae5.direct.v1";
    private static final String SAVED_AP="ae5.hotspot.v1";
    private final SecretStore secrets;
    private ZeehoHotspot pendingAp,activeAp;
    private String saveOnReady;
    private boolean savedHotspot;
    private DriveDialog searching;
    private final Runnable scanTick=this::readScan;
    private long scanDeadline;
    private static final String ZEEWHO="com.zeewho.labs.app";
    final CarScanner scanner;
    private final CarDirect direct;
    private final CarPorts ports;
    private final Main a;
    private final ConnectivityManager manager;
    private DriveDialog menu;
    private CarLinkMenu home;
    private CarCode pending;
    private ConnectivityManager.NetworkCallback request;
    private Network network;
    private boolean addressReady;
    private boolean closed,resumed;
    private int afterResume;
    private final Runnable tick=new Runnable(){
        public void run(){
            if(closed||menu==null||!menu.acceptsInput()||!a.visible)return;
            direct.verify();update();a.timer.postDelayed(this,2500);
        }
    };
    CarLink(Main host){
        a=host;ports=new CarPorts(a);scanner=new CarScanner(a,this);direct=new CarDirect(a,this);secrets=new SecretStore(a);
        manager=a.getSystemService(ConnectivityManager.class);
    }
    private boolean valid(){return !closed&&!a.isFinishing()&&a.screen==5&&!a.roadMap.driving();}
    private void update(){
        if(home==null)return;
        CarPairing.Stage stage=CarPairing.stage(direct.pending(),direct.active(),request!=null,network!=null,addressReady);
        boolean wifi=false;
        if(stage==CarPairing.Stage.IDLE)try{wifi=CastWifi.wifi(a)!=null;}catch(RuntimeException ignored){}
        home.update(stage,wifi,savedHotspot);
    }
    private void directPicker(){pending=null;ask(DIRECT);}
    private void hotspotAction(){
        if(direct.active()||direct.pending()){directPicker();return;}
        if(request==null){hotspot();return;}
        ConnectivityManager.NetworkCallback original=request;
        boolean ready=addressReady;
        new DriveDialog.Builder(a).setTitle(ready?"释放本次热点连接？":"取消本次连接？")
            .setMessage("只结束本次热点申请，保留已记住的热点。")
            .setNegativeButton("返回",null)
            .setPositiveButton(ready?"释放连接":"取消连接",(d,i)->{
                if(request==original)release();
            }).show();
    }
    private void more(){
        ArrayList<String> labels=new ArrayList<>();
        ArrayList<Runnable> actions=new ArrayList<>();
        if(request==null&&direct.supported()&&!direct.active()){
            if(mode()==PxcWire.Mode.ZEEHO&&CarCode.savedDirect(secrets.get(SAVED_DIRECT))!=null){
                labels.add("直连已记住的仪表\n自动匹配本车并复用已有直连");
                actions.add(()->{
                    pending=CarCode.savedDirect(secrets.get(SAVED_DIRECT));
                    if(pending!=null)ask(DIRECT);else a.tell("配对信息不可用，请重新选择设备");
                });
            }
            labels.add("Wi-Fi 直连 · P2P\n手动选择附近的车机");actions.add(this::directPicker);
        }
        if(secrets.has(SAVED_DIRECT)){
            labels.add("忘记已存直连仪表");actions.add(()->new DriveDialog.Builder(a)
                .setTitle("忘记直连仪表？").setMessage("删除本机保存的直连设备记录，当前连接不受影响。")
                .setNegativeButton("取消",null).setPositiveButton("忘记",(d,i)->secrets.remove(SAVED_DIRECT)).show());
        }
        labels.add("从图片识别\n选择本车投屏码照片");actions.add(scanner::pick);
        labels.add("系统 Wi-Fi\n在手机设置中选择网络");actions.add(this::wifiSettings);
        if(savedHotspot){
            labels.add("忘记本车热点\n删除本机保存的配对信息");actions.add(this::forgetHotspot);
        }
        new DriveDialog.Builder(a).setTitle("其他方式").setMenuIcon(Icon.CONTROL)
            .setItems(labels.toArray(new String[0]),(d,i)->actions.get(i).run())
            .setNegativeButton("返回",null).show();
    }
    void show(){
        if(menu!=null||!valid())return;
        savedHotspot=secrets.has(SAVED_AP);
        home=new CarLinkMenu(a,()->ask(CAMERA),this::hotspotAction,this::trial,this::more);
        DriveDialog d=new DriveDialog.Builder(a).setTitle("车机投屏 · 极核 AE5").setMenuIcon(Icon.CAST)
            .setHeaderAction(home.records(()->{if(valid()&&menu!=null&&menu.acceptsInput())PxcLog.show(a);}))
            .setView(home).setNegativeButton("关闭",null)
            .setNeutralButton("AWAKEN Link",(dialog,which)->{
                if(!valid()||!resumed)return;
                if(request!=null||direct.pending()||direct.active()){a.tell("请先结束当前车机组网");return;}
                a.settings.cast.linkMenu();
            }).create();
        menu=d;
        d.setOnDismissListener(x->{
            if(menu==d){
                stopScan();a.timer.removeCallbacks(tick);pending=null;pendingAp=null;
                afterResume=0;menu=null;home=null;ports.detach();
            }
        });
        d.show();tick.run();ports.attach(home);
    }
    void confirmDirect(String iface,java.net.InetAddress target,Runnable ready){
        if(valid()&&resumed)direct.confirmTarget(iface,target,ready);
    }
    void portConflict(PxcWire.Ports conflict){ports.show(conflict);}
    CarLinkMenu.Feed feed(){return home==null?null:home.feed();}
    CarHost host(){return home==null?null:home.host();}
    PxcWire.Output output(){return home==null?PxcWire.Output.UNCHANGED:home.output();}
    PxcWire.Mode mode(){return home==null?null:home.mode();}
    String selectedHotspot(Network selected){
        return activeAp!=null&&selected!=null&&selected.equals(network)?activeAp.ssid:null;
    }
    private void trial(){
        if(a.settings.cast.active()){a.tell("请先结束当前投屏");return;}
        if(!valid()||!resumed)return;
        if(direct.pending()||request!=null&&!addressReady){a.tell("请等待组网和地址分配，超时可释放连接重试");return;}
        if(direct.active())direct.forTrial(new PxcPanel(a,menu));
        else wifiTrial();
    }
    private ZeehoHotspot.Saved currentHotspot(){
        if(activeAp==null||network==null||request==null||!addressReady)return null;
        ZeehoHotspot.Saved saved=ZeehoHotspot.restore(secrets.get(SAVED_AP));
        return saved!=null&&saved.matches(activeAp)?saved:null;
    }
    private void wifiTrial(){
        if(request==null){new PxcPanel(a,menu).wifi(null);return;}
        if(!addressReady||network==null){a.tell("请等待热点分配地址");return;}
        if(mode()==PxcWire.Mode.ZEEHO){new PxcPanel(a,menu).wifi(network);return;}
        ZeehoHotspot.Saved saved=currentHotspot();
        if(saved!=null&&saved.serial!=null){
            PxcLog.setup(a,"已匹配保存的本车热点，等待仪表核对");
            new PxcPanel(a,menu).wifi(network,saved.serial,PxcPanel.CodeSource.SAVED);
        }else scanForHotspot();
    }
    void rescanInstrument(){
        if(closed||!resumed||!a.visible||a.isFinishing()||a.roadMap.driving()||a.settings.cast.active())return;
        a.go(5);
        show();
        // A system-selected Wi-Fi has no app request callback. After scanning, the
        // rider must select "用当前热点" and confirm the freshly resolved destination.
        if(request==null){
            try{
                if(!direct.active()&&!direct.pending()&&CastWifi.wifi(a)!=null){
                    ask(CAMERA);return;
                }
            }catch(RuntimeException unavailable){/* No usable network. */}
        }else if(network!=null&&addressReady){
            ask(CAMERA);return;
        }
        a.tell("请先连回本车热点，再扫仪表当前的投屏码");
    }
    void scanForHotspot(){
        if(!valid()||!resumed||menu==null||!menu.acceptsInput())return;
        boolean remember=currentHotspot()!=null;
        PxcLog.setup(a,"等待扫描本车投屏码 · 尚未发起投屏");
        new DriveDialog.Builder(a).setTitle("核对本车投屏码")
            .setMessage("请扫描仪表当前的投屏码。"+(remember?
                "核对成功后，序列号将与此热点一起加密保存在手机上。":"本次仅核对，不保存序列号。"))
            .setNegativeButton("取消",null)
            .setNeutralButton("从图片识别",(d,i)->scanner.pick())
            .setPositiveButton("扫仪表码",(d,i)->ask(CAMERA)).show();
    }
    // Invoked on the UI thread after a successful serial exchange, never on QR decode alone.
    Runnable rememberOnMatch(Network selected,String serial){
        if(selected==null||!selected.equals(network)||currentHotspot()==null)return null;
        ConnectivityManager.NetworkCallback original=request;
        ZeehoHotspot pinned=activeAp;
        return ()->a.timer.post(()->{
            if(closed||request!=original||activeAp!=pinned||!selected.equals(network))return;
            ZeehoHotspot.Saved saved=currentHotspot();
            if(saved==null||serial.equals(saved.serial))return;
            try{
                secrets.put(SAVED_AP,saved.withVerifiedSerial(serial));
                PxcLog.group(a,"本车核对通过 · 已加密记住此热点对应的仪表");
                if(a.visible)a.tell("已记住本车，下次连接此热点会自动核对");
            }catch(Exception unavailable){
                PxcLog.group(a,"本车核对通过 · 未能保存，下次请重新扫码");
                if(a.visible)a.tell("未能保存本车，下次请重新扫码");
            }
        });
    }
    Runnable rememberDirect(String peer){
        if(!CarPairing.usablePeer(peer))return null;
        String saved="p2p:"+peer;
        return ()->a.timer.post(()->{
            if(closed||!direct.active())return;
            try{
                secrets.put(SAVED_DIRECT,saved);
                PxcLog.group(a,"已加密记住直连仪表地址");
            }catch(Exception unavailable){PxcLog.group(a,"无法保存直连仪表，下次请重新选择设备");}
        });
    }
    void retryDirect(CarCode code,String peer){
        if(!valid()||!resumed||menu==null||!menu.acceptsInput())return;
        if(request!=null){a.tell("请先释放当前热点连接");return;}
        if(a.checkSelfPermission(permission(DIRECT))==0){
            direct.open(code,new PxcPanel(a,menu),peer);
        }else if(peer!=null&&code==null){
            a.tell("直连权限已变化，请重新选择本车");
        }else{pending=code;ask(DIRECT);}
    }
    void hotspot(){
        if(!valid()||!resumed||menu==null||!menu.acceptsInput())return;
        if(request!=null){trial();return;}
        if(Build.VERSION.SDK_INT<29){wifiSettings();return;}
        if(direct.active()||direct.pending()){a.tell("请先结束当前直连");return;}
        ZeehoHotspot.Saved saved=ZeehoHotspot.restore(secrets.get(SAVED_AP));
        if(saved!=null){
            // Let Android find this exact AP. Never offer the saved password to a prefix or SSID alone.
            requestHotspot(saved.credentials,saved.hotspot);
        }else ask(FIND_HOTSPOT);
    }
    private void forgetHotspot(){
        new DriveDialog.Builder(a).setTitle("忘记本车热点？")
            .setMessage("删除应用保存的热点、密码和仪表序列号。当前连接不受影响。")
            .setNegativeButton("取消",null).setPositiveButton("忘记",(d,i)->{
                saveOnReady=null;activeAp=null;secrets.remove(SAVED_AP);
                savedHotspot=false;update();
            }).show();
    }
    private void stopScan(){
        a.timer.removeCallbacks(scanTick);
        if(searching!=null){DriveDialog d=searching;searching=null;d.dismiss();}
    }
    private boolean canChoose(){
        return valid()&&resumed&&menu!=null&&menu.acceptsInput()&&request==null&&!direct.active()&&!direct.pending();
    }
    @android.annotation.TargetApi(29)
    private void scanHotspots(){
        if(!canChoose()||searching!=null)return;
        try{
            WifiManager wifi=a.getApplicationContext().getSystemService(WifiManager.class);
            if(wifi==null||!wifi.isWifiEnabled()){hotspotUnavailable("请先开启 Wi-Fi。");return;}
            android.location.LocationManager location=a.getSystemService(android.location.LocationManager.class);
            if(location==null||!location.isLocationEnabled()){hotspotUnavailable("自动识别需开启系统定位。");return;}
            DriveDialog d=new DriveDialog.Builder(a).setTitle("正在识别 ZEEHO 热点")
                .setMessage("请保持仪表热点开启。仅查找本次连接，不在后台搜索。")
                .setNegativeButton("取消",null).create();
            searching=d;
            d.setOnDismissListener(x->{if(searching==d)stopScan();});
            d.show();
            // A throttled refresh may still have a recent system result.
            boolean started=wifi.startScan();
            scanDeadline=android.os.SystemClock.elapsedRealtime()+(started?8000:0);
            a.timer.postDelayed(scanTick,started?1500:0);
        }catch(RuntimeException denied){stopScan();hotspotUnavailable("系统无法搜索热点。");}
    }
    @android.annotation.TargetApi(29)
    private void readScan(){
        if(!canChoose()||searching==null||!searching.acceptsInput()){stopScan();return;}
        java.util.Map<String,ZeehoHotspot> found=new java.util.LinkedHashMap<>();
        long now=android.os.SystemClock.elapsedRealtime();
        try{
            WifiManager wifi=a.getApplicationContext().getSystemService(WifiManager.class);
            boolean sae=wifi.isWpa3SaeSupported();
            for(ScanResult r:wifi.getScanResults()){
                ZeehoHotspot ap=ZeehoHotspot.candidate(r.SSID,r.BSSID,r.capabilities,now-r.timestamp/1000,sae);
                if(ap!=null)found.put(ap.bssid,ap);
            }
        }catch(RuntimeException denied){stopScan();hotspotUnavailable("无法读取热点，请检查精确位置权限。");return;}
        if(found.isEmpty()&&now<scanDeadline){a.timer.postDelayed(scanTick,1000);return;}
        stopScan();
        if(found.isEmpty()){hotspotUnavailable("未找到可用的 ZEEHO 加密热点。");return;}
        ZeehoHotspot[] choices=found.values().toArray(new ZeehoHotspot[0]);
        if(choices.length==1){hotspotPassword(choices[0]);return;}
        String[] labels=new String[choices.length];
        for(int i=0;i<labels.length;i++)labels[i]=choices[i].label();
        new DriveDialog.Builder(a).setTitle("选择本车 ZEEHO 热点")
            .setMessage("发现多个热点，请核对名称和地址尾号。")
            .setItems(labels,(d,i)->hotspotPassword(choices[i]))
            .setNegativeButton("取消",null).show();
    }
    private void requestHotspot(CarCode code,ZeehoHotspot ap){
        if(!canChoose())return;
        pending=code;pendingAp=ap;ask(HOTSPOT);
    }
    private void hotspotUnavailable(String reason){
        if(!canChoose())return;
        new DriveDialog.Builder(a).setTitle("未能识别车机热点")
            .setMessage(reason+"可在系统中连接本车热点，再选「手动连接 → 使用当前 Wi-Fi」。")
            .setNegativeButton("返回",null).setPositiveButton("系统 Wi-Fi",(d,i)->wifiSettings()).show();
    }
    private void hotspotPassword(ZeehoHotspot ap){
        if(!canChoose())return;
        EditText pass=new EditText(a);
        pass.setSingleLine(true);
        pass.setSaveEnabled(false);
        pass.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        pass.setHint(ap.sae?"WPA3 热点密码":"WPA2 热点密码");
        pass.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        DriveDialog dialog=new DriveDialog.Builder(a).setTitle("识别到 ZEEHO 热点")
            .setMessage(ap.label()+"\n请核对本车。连接成功后在本机加密保存名称、地址和密码。")
            .setPasswordInput(pass).setPositiveButton("连接并记住",null)
            .setNegativeButton("取消",null).create();
        dialog.setOnDismissListener(d->pass.getText().clear());
        dialog.show();
        int ime=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_FLAG_NO_FULLSCREEN;
        pass.setImeOptions(ime|EditorInfo.IME_ACTION_DONE);
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!dialog.acceptsInput()||!valid()||!resumed)return;
            if(direct.active()||request!=null){a.tell("请先结束当前直连或热点连接");return;}
            CarCode code=CarCode.manualHotspot(ap.ssid,pass.getText().toString());
            if(code.kind!=CarCode.Kind.WPA){pass.setError("请输入 8 至 63 位英文、数字或半角符号，其他格式请用系统 Wi-Fi");return;}
            dialog.dismiss();
            requestHotspot(code,ap);
        });
    }
    private void wifiSettings(){
        Intent settings=new Intent(Settings.ACTION_WIFI_SETTINGS);
        if(Build.VERSION.SDK_INT>=29){
            try{a.startActivity(new Intent(Settings.Panel.ACTION_WIFI));return;}
            catch(RuntimeException ignored){}
        }
        a.open(settings);
    }
    private void openZeewho(){
        Intent launch=a.getPackageManager().getLaunchIntentForPackage(ZEEWHO);
        if(launch==null)a.tell("未找到 ZEEWHO");else a.open(launch);
    }
    private String permission(int action){
        return action==CAMERA?Manifest.permission.CAMERA:action==FIND_HOTSPOT?Main.FINE:
            Build.VERSION.SDK_INT>=33?Manifest.permission.NEARBY_WIFI_DEVICES:Main.FINE;
    }
    private void ask(int action){
        if(!valid()||!resumed||menu==null||!menu.acceptsInput()){pending=null;return;}
        if(action==DIRECT&&!direct.supported()){a.tell("本机不支持 Wi-Fi Direct");return;}
        if(action==DIRECT&&request!=null){a.tell("请先在「管理热点」中释放连接");return;}
        String permission=permission(action);
        if(a.checkSelfPermission(permission)==0){granted(action);return;}
        String reason=action==CAMERA?"仅在扫码页面使用相机，画面在手机本地识别，不保存或上传。":
            action==FIND_HOTSPOT?"Android 需要精确位置权限才能读取附近 Wi-Fi。仅在点此按钮时识别 ZEEHO 热点。":
            Build.VERSION.SDK_INT>=33?"仅用于发现或连接你指定的车机。请确认 Wi-Fi 已开启。":
            "系统需要精确位置权限才能发现或连接附近 Wi-Fi 设备。不会因此开启仪表定位。";
        DriveDialog.Builder prompt=new DriveDialog.Builder(a).setTitle(action==CAMERA?"使用相机扫码":
                action==FIND_HOTSPOT?"识别 ZEEHO 热点":"允许连接附近设备")
            .setMessage(reason).setNegativeButton("取消",(x,i)->{pending=null;pendingAp=null;})
            .setPositiveButton("继续",(x,i)->{
                String[] permissions=permission.equals(Main.FINE)?
                    new String[]{Manifest.permission.ACCESS_COARSE_LOCATION,Main.FINE}:new String[]{permission};
                a.requestPermissions(permissions,action);
            });
        DriveDialog d=prompt.create();
        d.setOnCancelListener(x->{pending=null;pendingAp=null;});
        d.show();
    }
    boolean permissionResult(int action){
        if(action!=CAMERA&&action!=DIRECT&&action!=HOTSPOT&&action!=FIND_HOTSPOT)return false;
        if(!valid()||menu==null||!menu.acceptsInput()){pending=null;pendingAp=null;return true;}
        if(a.checkSelfPermission(permission(action))==0){
            if(resumed)granted(action);else afterResume=action;
        }
        else{
            pending=null;pendingAp=null;
            if(action==FIND_HOTSPOT){
                if(resumed)hotspotUnavailable("未授予精确位置权限。");else afterResume=action;
                return true;
            }
            if(action==DIRECT)PxcLog.beginGroup(a,"直连权限未授予，未开始搜索");
            a.tell(action==CAMERA?"未获得相机权限，可从图片识别":"未获得连接权限，可在系统 Wi-Fi 中操作");
        }
        return true;
    }
    private void granted(int action){
        if(action==CAMERA)scanner.scan();
        else if(action==FIND_HOTSPOT)scanHotspots();
        else if(action==DIRECT){
            CarCode code=pending;pending=null;
            direct.open(code!=null&&code.peer!=null?code:null,new PxcPanel(a,menu));
        }
        else if(pending!=null){CarCode code=pending;ZeehoHotspot ap=pendingAp;pending=null;pendingAp=null;connect(code,ap);}
    }
    void read(CarCode code,PxcPanel.CodeSource source){
        if(!valid()||menu==null||!menu.acceptsInput())return;
        PxcLog.setup(a,code.kind==CarCode.Kind.EASYCONNECT?
            (code.peer==null?"直连码未提供可匹配的设备":"已读取直连码，等待确认设备"):
            code.kind==CarCode.Kind.OPEN||code.kind==CarCode.Kind.WPA||code.kind==CarCode.Kind.SAE?
            "已读取热点码，等待确认连接":"未识别到受支持的组网信息");
        String msg;
        switch(code.kind){
            case OPEN:case WPA:case SAE:
                String mode=code.kind==CarCode.Kind.OPEN?"开放网络":code.kind==CarCode.Kind.SAE?"WPA3":"WPA / WPA2";
                new DriveDialog.Builder(a).setTitle("识别到 Wi-Fi 热点")
                    .setMessage("网络名称「"+code.ssid+"」 · "+mode+"。请核对是自己的车机再连接。连接可能切换当前 Wi-Fi。")
                    .setNegativeButton("取消",null)
                    .setPositiveButton("申请连接",(d,i)->{
                        if(direct.active()||request!=null){a.tell("请先结束当前直连或热点连接");return;}
                        if(Build.VERSION.SDK_INT<29){wifiSettings();return;}
                        requestHotspot(code,null);
                    }).show();
                return;
            case EASYCONNECT:
                boolean nativeMode=mode()==PxcWire.Mode.ZEEHO;
                boolean hotspotOption=nativeMode||code.canVerifyHotspot();
                if(hotspotOption&&request!=null&&network!=null&&addressReady){
                    if(direct.pending()){a.tell("请等待网络检查完成后重新扫码");return;}
                    new PxcPanel(a,menu).wifi(network,nativeMode?null:code.serial,source);
                    return;
                }
                DriveDialog.Builder pairing=new DriveDialog.Builder(a).setTitle("识别到 EasyConnect 投屏码")
                    .setMessage(nativeMode?"极核原生互联无需投屏码。已连接车机热点时选「用当前热点」，直连可用设备地址匹配仪表。":code.canVerifyHotspot()?
                        "已连本车 Wi-Fi 时选「用当前热点」，再核对投屏目标。应用自动获取地址并核对序列号。选择直连时将自动匹配扫码设备。":
                        "此码缺少可核对的配对信息。若仪表要求序列号，请重新扫描本车 EasyConnect 投屏码。仍可搜索直连设备。")
                    .setNegativeButton("取消",null).setPositiveButton("搜索直连设备",(d,i)->{
                        if(request!=null){a.tell("请先在「管理热点」中释放连接");return;}
                        pending=code;ask(DIRECT);
                    });
                if(hotspotOption)pairing.setNeutralButton("用当前热点",(d,i)->{
                    if(!valid()||!resumed||menu==null||!menu.acceptsInput())return;
                    if(direct.pending()||request!=null&&!addressReady){
                        a.tell("请等待组网完成后重新扫码");return;
                    }
                    new PxcPanel(a,menu).wifi(network,nativeMode?null:code.serial,source);
                });
                pairing.show();
                return;
            case INVALID:msg="二维码格式不完整或字段异常，请重新扫描。";break;
            case UNSUPPORTED:msg="已识别 Wi-Fi 码，此加密方式或密码格式请用系统 Wi-Fi 连接。";break;
            case DPP:msg="这是 Wi-Fi Easy Connect 配网码，请使用车机指定的配网工具。";break;
            case ZEEHO:msg="检测到极核相关前缀，无法确认配对格式。请用极核 App 扫描。";break;
            case LINK:msg="这是链接二维码，未打开链接。若来自 AE5，请用极核 App 扫描。";break;
            default:msg="该码不含可用的标准 Wi-Fi 配置。原厂专用码请用极核 App 扫描。";
        }
        new DriveDialog.Builder(a).setTitle("车机码识别结果").setMessage(msg)
            .setNegativeButton("关闭",null).setNeutralButton("系统 Wi-Fi",(d,i)->wifiSettings())
            .setPositiveButton("打开 ZEEWHO",(d,i)->openZeewho()).show();
    }
    @android.annotation.TargetApi(29)
    private void connect(CarCode code,ZeehoHotspot ap){
        if(!valid()||request!=null||direct.active()||!resumed||menu==null||!menu.acceptsInput())return;
        try{
            WifiNetworkSpecifier.Builder spec=new WifiNetworkSpecifier.Builder()
                .setSsid(code.ssid).setIsHiddenSsid(code.hidden);
            if(ap!=null)spec.setBssid(MacAddress.fromString(ap.bssid));
            if(code.kind==CarCode.Kind.SAE||ap!=null&&ap.sae)spec.setWpa3Passphrase(code.password);
            else if(code.kind==CarCode.Kind.WPA)spec.setWpa2Passphrase(code.password);
            else if(code.kind!=CarCode.Kind.OPEN)return;
            NetworkRequest desired=new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).setNetworkSpecifier(spec.build()).build();
            activeAp=ap;
            saveOnReady=ap==null?null:ap.record(code);
            if(ap!=null){
                ZeehoHotspot.Saved saved=ZeehoHotspot.restore(secrets.get(SAVED_AP));
                if(saved!=null&&saved.matches(ap)&&saved.credentials.password.equals(code.password))
                    saveOnReady=null; // Keep the verified serial on a normal reconnect.
            }
            addressReady=false;
            request=new ConnectivityManager.NetworkCallback(){
                @Override public void onAvailable(Network n){
                    if(request!=this)return;
                    network=n;addressReady=false;update();PxcLog.setup(a,"已连接指定热点，等待分配 IPv4 地址");
                }
                @Override public void onLinkPropertiesChanged(Network n,LinkProperties properties){
                    if(request!=this||!n.equals(network))return;
                    boolean wasReady=addressReady;
                    addressReady=false;
                    for(LinkAddress ip:properties.getLinkAddresses()){
                        if(ip.getAddress() instanceof java.net.Inet4Address&&ip.getAddress().isSiteLocalAddress()
                                &&ip.getPrefixLength()>0&&ip.getPrefixLength()<=30){
                            addressReady=true;break;
                        }
                    }
                    update();
                    if(addressReady){
                        if(saveOnReady!=null){
                            try{
                                secrets.put(SAVED_AP,saveOnReady);
                                savedHotspot=true;update();
                            }catch(Exception unavailable){if(a.visible)a.tell("已连接，但本机未能加密保存热点");}
                            finally{saveOnReady=null;}
                        }
                        if(!wasReady)PxcLog.setup(a,"已取得热点地址，等待用户选择开始投屏");
                    }
                }
                @Override public void onLost(Network n){
                    if(request==this&&n.equals(network)){
                        release();PxcLog.setup(a,"指定热点已断开");if(a.visible)a.tell("指定热点已断开");
                    }
                }
                @Override public void onUnavailable(){
                    if(request==this){
                        network=null;request=null;addressReady=false;saveOnReady=null;activeAp=null;update();PxcLog.setup(a,"连接已取消或热点不可用");
                        if(a.visible)a.tell(secrets.has(SAVED_AP)?"未连接，热点有变化时请到「手动连接 → 其他方式」忘记本车热点":"连接已取消或热点不可用，请核对车机");
                    }
                }
            };
            manager.requestNetwork(desired,request,a.timer,60000);
            PxcLog.setup(a,"正在申请指定热点，等待系统确认");
            update();
        }catch(RuntimeException e){release();a.tell("无法申请连接，请改用系统 Wi-Fi");}
    }
    private void release(){
        ConnectivityManager.NetworkCallback old=request;
        request=null;network=null;addressReady=false;saveOnReady=null;activeAp=null;
        if(old!=null)try{manager.unregisterNetworkCallback(old);}catch(RuntimeException ignored){}
        update();
    }
    void resume(){
        a.timer.removeCallbacks(tick);
        resumed=true;ports.resume();
        int action=afterResume;afterResume=0;
        if(menu!=null&&menu.acceptsInput()&&valid()){
            tick.run();
            if(action!=0)permissionResult(action);
        }else pending=null;
    }
    void pause(){resumed=false;ports.pause();stopScan();scanner.stop();a.timer.removeCallbacks(tick);}
    void stop(){if(!direct.pending())direct.closePicker();}
    void destroy(){
        closed=true;ports.pause();pending=null;pendingAp=null;stopScan();a.timer.removeCallbacks(tick);
        scanner.destroy();direct.destroy();release();
    }
}
