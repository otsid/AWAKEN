package local.roaddeck;

import android.Manifest;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.*;
import android.os.Build;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Only query audio profiles while the sheet is visible. Never pair or switch routes implicitly. */
final class BluetoothPanel extends MotionDialog {
    static final int PERMISSION=6531;
    private final Main a;
    private final BluetoothAdapter adapter;
    private final Palette theme;
    private final TextView state,power,paired,nearby,scan,hint,audio,bms,apt;
    private final ListView list;
    private final ArrayList<BluetoothDevice> rows=new ArrayList<>();
    private final ArrayList<String> labels=new ArrayList<>();
    private final LinkedHashMap<BluetoothDevice,String> found=new LinkedHashMap<>();
    private final HashMap<BluetoothDevice,String> vehicleNames=new HashMap<>();
    private final HashMap<Integer,BluetoothProfile> profiles=new HashMap<>();
    private final HashSet<BluetoothDevice> connected=new HashSet<>();
    private BluetoothProfile.ServiceListener listener;
    private BluetoothLeScanner scanner;
    private ScanCallback callback;
    private boolean running,showNearby,waitingForScan;
    private int previous=-1;
    private String scanMessage="";
    private final Runnable timeout=()->stopScan("扫描结束");
    private final Runnable refresh=new Runnable(){
        public void run(){
            if(!running||!acceptsInput())return;
            update();
            a.timer.postDelayed(this,2000);
        }
    };
    private int dp(int n){return a.dp(n);}
    private TextView label(String s,int size,int color){
        TextView t=a.label(s,size,color);t.setIncludeFontPadding(false);
        t.setHorizontallyScrolling(false);t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);return t;
    }
    private TextView key(String text,boolean hot,Runnable tap){
        TextView v=a.button(text,hot?Main.MINT:0x15ffffff,hot?Main.INK:Main.WHITE,x->tap.run());
        v.setIncludeFontPadding(false);v.setHorizontallyScrolling(false);
        v.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,2);
        a.skins.background(v,hot?Main.MINT:0x15ffffff,0,17);return v;
    }
    private LinearLayout card(){
        LinearLayout box=a.box(false,0,0);
        a.skins.background(box,0x0effffff,0x20ffffff,21);
        box.setPadding(dp(9),dp(6),dp(9),dp(6));return box;
    }
    private TextView vehicle(LinearLayout parent,int which,String name){
        LinearLayout row=a.box(true,0,0);
        a.skins.background(row,0x12ffffff,0,16);
        a.add(parent,row,1,0);
        row.setPadding(dp(9),0,dp(6),0);
        TextView title=label(name,15,Main.WHITE);a.skins.font(title,1);
        a.add(row,title,1,0);
        TextView desc=label("",13,Main.SOFT);desc.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);
        a.add(row,desc,1.45f,0);
        a.add(row,label("›",20,Main.MINT),0,12);
        row.setFocusable(true);PressFeedback.attach(row);
        row.setOnClickListener(v->{
            if(!acceptsInput()||!a.visible||a.roadMap.driving())return;
            dismiss();a.vehicle.openMetric(which);
        });
        return desc;
    }
    BluetoothPanel(Main host){
        super(host,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        a=host;theme=a.skins.colors;
        BluetoothManager manager=a.getSystemService(BluetoothManager.class);
        adapter=manager==null?null:manager.getAdapter();
        Window w=getWindow();w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        LinearLayout root=a.box(false,0,0);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{Palette.alpha(theme.panel,255),theme.base,theme.base}));
        root.setPadding(dp(14),dp(6),dp(14),dp(9));
        root.setOnApplyWindowInsetsListener((v,in)->{
            int l=0,r=0;
            if(Build.VERSION.SDK_INT>=28&&in.getDisplayCutout()!=null){
                l=in.getDisplayCutout().getSafeInsetLeft();r=in.getDisplayCutout().getSafeInsetRight();
            }
            v.setPadding(Math.max(l+dp(6),dp(14)),dp(6),Math.max(r+dp(6),dp(14)),dp(9));return in;
        });
        boolean narrow=a.getResources().getConfiguration().screenWidthDp<550;
        LinearLayout head=a.box(true,0,0);a.add(root,head,0,46);
        TextView title=label("蓝牙",23,Main.WHITE);a.skins.font(title,1);a.add(head,title,0,54);
        state=label("",14,Main.MINT);a.add(head,state,1,0);
        a.add(head,key("系统蓝牙",false,()->{dismiss();a.hub.bluetooth();}),0,narrow?74:104);
        a.add(head,key("完成",true,this::dismiss),0,narrow?59:86);
        ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);a.add(root,scroll,1,0);
        LinearLayout area=a.box(!narrow,0,0);area.setMinimumHeight(dp(narrow?478:212));
        scroll.addView(area,new ScrollView.LayoutParams(-1,-2));
        LinearLayout left=card(),right=card();
        a.add(area,left,narrow?1f:.87f,0);a.add(area,right,narrow?1.12f:1f,0);
        LinearLayout audioHead=a.box(true,0,0);a.add(left,audioHead,0,42);
        TextView audioTitle=label("蓝牙音频",16,Main.WHITE);a.skins.font(audioTitle,1);
        a.add(audioHead,audioTitle,1,0);
        power=key("开启蓝牙",false,this::powerAction);a.add(audioHead,power,0,106);
        audio=label("",15,Main.MINT);audio.setSingleLine(false);audio.setMaxLines(2);
        audio.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);a.add(left,audio,0,37);
        TextView vehicles=label("车辆设备",16,Main.WHITE);a.skins.font(vehicles,1);
        a.add(left,vehicles,0,22);
        bms=vehicle(left,0,"蚂蚁 BMS");apt=vehicle(left,1,"APT F400");
        LinearLayout tabs=a.box(true,0,0);a.add(right,tabs,0,44);
        paired=key("已配对",false,()->{stopScan("扫描结束");showNearby=false;update();});
        nearby=key("附近设备",false,()->{showNearby=true;update();});
        scan=key("扫描",true,this::toggleScan);
        a.add(tabs,paired,1,0);a.add(tabs,nearby,1,0);a.add(tabs,scan,.85f,0);
        hint=label("",13,Main.SOFT);a.add(right,hint,0,24);
        list=new ListView(a);list.setDivider(new ColorDrawable(0x1affffff));list.setDividerHeight(Math.max(1,dp(1)/2));
        list.setSelector(new ColorDrawable(android.graphics.Color.TRANSPARENT));
        list.setAdapter(new BaseAdapter(){
            public int getCount(){return labels.size();}
            public Object getItem(int i){return rows.get(i);}
            public long getItemId(int i){return i;}
            public View getView(int i,View old,ViewGroup parent){
                TextView t=old==null?label("",15,Main.WHITE):(TextView)old;
                t.setLayoutParams(new AbsListView.LayoutParams(-1,dp(46)));
                t.setPadding(dp(6),0,dp(6),0);
                t.setText(labels.get(i));
                t.setTextColor(connected.contains(rows.get(i))?theme.accent:theme.tint(Main.WHITE));return t;
            }
        });
        list.setOnItemClickListener((parent,v,pos,id)->{
            if(pos<0||pos>=rows.size()||!acceptsInput())return;
            BluetoothDevice device=rows.get(pos);
            String titleText=labels.get(pos);
            stopScan("扫描结束");
            if(!showNearby){
                new DriveDialog.Builder(a).setTitle(titleText)
                    .setMessage("耳机和音响的连接、切换及取消配对由系统管理。车辆设备请在附近设备中扫描。")
                    .setNegativeButton("返回",null).setPositiveButton("系统蓝牙",(d,i)->a.hub.bluetooth()).show();
                return;
            }
            String adv=vehicleNames.get(device);
            String address=adv==null?"":VehicleBinding.address(device.getAddress());
            EspModel board=address.isEmpty()?null:a.vehicle.recommendation(0,address,adv);
            EspModel motor=address.isEmpty()?null:a.vehicle.recommendation(1,address,adv);
            if(board!=null)choose(0,device,adv,board);
            else if(motor!=null)choose(1,device,adv,motor);
            else new DriveDialog.Builder(a).setTitle(titleText)
                .setMessage("普通蓝牙设备请在系统蓝牙中管理。车辆设备请从对应的车辆连接页绑定，已改名的设备可按蓝牙地址查找。")
                .setNegativeButton("返回",null).setPositiveButton("系统蓝牙",(d,i)->a.hub.bluetooth()).show();
        });
        a.add(right,list,1,0);
        motion(root,null,-8);setContentView(root);w.setLayout(-1,-1);
        w.getDecorView().setSystemUiVisibility(5894);
    }
    private void choose(int which,BluetoothDevice device,String text,EspModel model){
        if(!acceptsInput()||!a.visible||a.roadMap.driving()||!a.vehicle.allowed())return;
        if(which==1&&a.vehicle.controller.capture.active()){a.tell("控制器正在读取，请先停止");return;}
        dismiss();a.vehicle.openMetric(which);
        a.vehicle.chooseModel(which,device,text,model);
    }
    @Override public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);
        if(focus){getWindow().getDecorView().setSystemUiVisibility(5894);if(running)update();}
    }
    @Override public void show(){super.show();resumePanel();}
    @Override protected void onStop(){pausePanel();super.onStop();}
    @Override public void dismiss(){pausePanel();super.dismiss();}
    void resumePanel(){
        if(running||!acceptsInput()||!a.visible)return;
        running=true;refresh.run();
    }
    void pausePanel(){
        running=false;a.timer.removeCallbacks(refresh);stopScan("扫描已停止");closeProfiles();previous=-1;
    }
    private boolean allowed(){
        return Build.VERSION.SDK_INT<31||a.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==0;
    }
    private void request(boolean scanning){
        waitingForScan=scanning;
        a.requestPermissions(Build.VERSION.SDK_INT>=31?
            new String[]{Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.BLUETOOTH_SCAN}:
            new String[]{Manifest.permission.ACCESS_FINE_LOCATION},PERMISSION);
    }
    void permissionResult(){
        boolean again=waitingForScan;waitingForScan=false;
        if(!acceptsInput())return;
        if(!allowed()||again&&!a.vehicle.allowed()){
            a.tell(Build.VERSION.SDK_INT>=31?"请在应用权限中允许附近设备":"扫描需要定位权限");return;
        }
        update();
        if(again&&running)toggleScan();
    }
    private int adapterState(){
        if(adapter==null||!allowed())return -1;
        try{return adapter.getState();}catch(SecurityException e){return -1;}
    }
    private void powerAction(){
        if(!allowed()){request(false);return;}
        if(adapterState()==BluetoothAdapter.STATE_OFF)a.open(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));
        else a.hub.bluetooth();
    }
    private void update(){
        if(!running)return;
        int now=adapterState();
        boolean on=now==BluetoothAdapter.STATE_ON;
        if(previous!=now){
            previous=now;
            if(!on){stopScan("");closeProfiles();found.clear();vehicleNames.clear();scanMessage="";}
            else openProfiles();
        }
        PressFeedback.text(state,adapter==null?"此设备不支持蓝牙":!allowed()?"需要附近设备权限":
            on?"已开启":now==BluetoothAdapter.STATE_OFF?"已关闭":now==-1?"状态不可用":"正在切换…");
        PressFeedback.text(power,!allowed()?"允许访问":on?"系统管理":now==BluetoothAdapter.STATE_OFF?"开启蓝牙":"系统管理");
        power.setEnabled(adapter!=null);
        PressFeedback.text(bms,a.vehicle.battery.state);PressFeedback.text(apt,a.vehicle.controller.state);
        connected.clear();
        if(on)for(BluetoothProfile p:profiles.values())try{connected.addAll(p.getConnectedDevices());}catch(RuntimeException ignored){}
        ArrayList<String> names=new ArrayList<>();
        for(BluetoothDevice d:connected)names.add(name(d,null));
        Collections.sort(names);
        PressFeedback.text(audio,!on?"暂无音频连接":names.isEmpty()?"未检测到已连接的耳机或音响":"已连接  ·  "+android.text.TextUtils.join("、",names));
        scan.setEnabled(adapter!=null);scan.setAlpha(adapter==null?.45f:1f);
        PressFeedback.text(scan,callback!=null?"停止扫描":"扫描");
        tab(paired,!showNearby);tab(nearby,showNearby);
        ArrayList<BluetoothDevice> devices=new ArrayList<>();
        if(on){
            if(showNearby)devices.addAll(found.keySet());
            else try{
                devices.addAll(adapter.getBondedDevices());
                Collections.sort(devices,(x,y)->Boolean.compare(connected.contains(y),connected.contains(x)));
            }catch(SecurityException ignored){}
        }
        ArrayList<String> next=new ArrayList<>();
        for(BluetoothDevice d:devices)next.add(showNearby?found.get(d):
            (connected.contains(d)?"音频已连接  ·  ":"")+name(d,null)+"   ·   "+suffix(d));
        if(!rows.equals(devices)||!labels.equals(next)){
            rows.clear();rows.addAll(devices);labels.clear();labels.addAll(next);
            ((BaseAdapter)list.getAdapter()).notifyDataSetChanged();
        }
        String message=showNearby?(callback!=null?"正在扫描低功耗蓝牙…":scanMessage.isEmpty()?"点「扫描」查找附近低功耗设备":scanMessage):
            devices.isEmpty()?"暂无已配对设备":"已配对 "+devices.size()+" 台  ·  点设备查看连接方式";
        if(showNearby&&(callback!=null||!devices.isEmpty()))message+="  ·  "+devices.size()+" 台";
        PressFeedback.text(hint,!on?(!allowed()?"允许附近设备权限后查看":"蓝牙开启后可查看设备"):message);
    }
    private void tab(TextView v,boolean active){
        if(v.getTag()!=null&&v.isSelected()==active)return;
        v.setTag(Boolean.TRUE);v.setSelected(active);
        a.skins.background(v,active?0x24ffc68a:0,active?0x45ffc68a:0,16);
        a.skins.text(v,active?Main.MINT:Main.SOFT);
    }
    private String name(BluetoothDevice device,String advertised){
        String s=advertised;
        if(s==null||s.trim().isEmpty())try{s=device.getName();}catch(SecurityException ignored){}
        s=s==null?"":s.replaceAll("[\\p{Cc}\\p{Cf}]","").trim();
        return s.isEmpty()?"未命名设备":s.substring(0,Math.min(32,s.length()));
    }
    private String suffix(BluetoothDevice device){
        String id=device.getAddress();return id.substring(Math.max(0,id.length()-5));
    }
    private void closeProfile(int id,BluetoothProfile p){
        try{adapter.closeProfileProxy(id,p);}catch(RuntimeException ignored){}
    }
    private void closeProfiles(){
        listener=null;
        for(Map.Entry<Integer,BluetoothProfile> e:profiles.entrySet())closeProfile(e.getKey(),e.getValue());
        profiles.clear();connected.clear();
    }
    private void openProfiles(){
        if(listener!=null)return;
        listener=new BluetoothProfile.ServiceListener(){
            public void onServiceConnected(int id,BluetoothProfile p){
                if(listener!=this||!running){closeProfile(id,p);return;}
                profiles.put(id,p);update();
            }
            public void onServiceDisconnected(int id){if(listener==this)profiles.remove(id);}
        };
        int[] ids=Build.VERSION.SDK_INT>=33?
            new int[]{BluetoothProfile.A2DP,BluetoothProfile.HEADSET,BluetoothProfile.LE_AUDIO}:
            new int[]{BluetoothProfile.A2DP,BluetoothProfile.HEADSET};
        for(int id:ids)try{adapter.getProfileProxy(a,listener,id);}catch(RuntimeException ignored){}
    }
    private void stopScan(String message){
        a.timer.removeCallbacks(timeout);
        if(callback==null)return;
        ScanCallback old=callback;callback=null;
        try{scanner.stopScan(old);}catch(RuntimeException ignored){}
        scanner=null;scanMessage=message;
        if(running){PressFeedback.text(scan,"扫描");PressFeedback.text(hint,message+"  ·  "+found.size()+" 台");}
    }
    private void toggleScan(){
        if(!running||!acceptsInput())return;
        if(callback!=null){stopScan("扫描已停止");return;}
        if(!a.vehicle.allowed()){request(true);return;}
        if(adapterState()!=BluetoothAdapter.STATE_ON){powerAction();return;}
        showNearby=true;found.clear();vehicleNames.clear();scanMessage="";
        try{
            scanner=adapter.getBluetoothLeScanner();
            if(scanner==null){scanMessage="低功耗扫描不可用";update();return;}
            callback=new ScanCallback(){
                @Override public void onScanResult(int type,ScanResult result){
                    a.timer.post(()->{
                        if(callback!=this||!running||result==null||found.size()>=60)return;
                        BluetoothDevice d=result.getDevice();
                        if(d==null||found.containsKey(d))return;
                        String adv=result.getScanRecord()==null?null:result.getScanRecord().getDeviceName();
                        String display=name(d,adv);
                        // Discovery is general-purpose. Restrict vehicle actions only on selection.
                        if(result.isConnectable()||EspModel.suggest(0,adv)==EspModel.find(0,109))vehicleNames.put(d,display);
                        found.put(d,display+"  ·  "+suffix(d)+"  ·  "+result.getRssi()+" dBm");update();
                    });
                }
                @Override public void onScanFailed(int code){
                    a.timer.post(()->{if(callback==this)stopScan("扫描失败，请稍后重试");});
                }
            };
            scanner.startScan(callback);a.timer.postDelayed(timeout,10000);
        }catch(RuntimeException e){stopScan("扫描不可用，请检查权限");scanMessage="扫描不可用，请检查权限";}
        update();
    }
}
