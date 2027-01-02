package local.roaddeck;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import local.roaddeck.EspModel.ScanMode;

final class VehicleCenter {
    static final int REQUEST=6501;
    static final int SAVE_APT=6502;
    private TextView captureButton,liveButton,copyButton,saveButton,chooseButton;
    private final TextView[] aptValues=new TextView[6];
    private TextView percent,currentTitle,powerTitle;
    private final TextView[] batteryValues=new TextView[4];
    private ChargeDial dial;
    private AptCapture.Sample displayed;
    private PressFeedback.StatusColor connection;
    private int aptControls=-1;
    private ProgressBar scanProgress;
    private void showApt(AptCapture.Sample reading){
        AptCapture.Sample old=displayed;displayed=reading;
        if(reading==null){
            for(TextView v:aptValues)if(v!=null)PressFeedback.text(v,"—");
            return;
        }
        int mask=reading.changedFields(old);
        if((mask&1)!=0)aptValues[0].setText(reading.voltage());
        if((mask&2)!=0)aptValues[1].setText(reading.current());
        if((mask&4)!=0)aptValues[2].setText(reading.speed());
        if((mask&8)!=0)aptValues[3].setText(reading.temperature(true));
        if((mask&16)!=0)aptValues[4].setText(reading.temperature(false));
        if((mask&32)!=0)aptValues[5].setText(reading.gear());
    }
    private String saving;
    boolean onAptPage(){return foreground&&a.screen==12&&page==1&&drawnPage==1&&!a.roadMap.driving();}
    boolean canStopDashboard(){
        return extensions[1].model.id==0&&controller.capture.dashboard();
    }
    void stopDashboard(){
        if(canStopDashboard()){
            controller.setAutoRead(false);
            a.tell("已关闭自动读取，可在控制器页重新开启");
        }
    }
    private void toggleCapture(){
        if(!onAptPage())return;
        if(controller.capture.active()){
            if(!controller.capture.continuous())controller.endCapture("手动停止");
            return;
        }
        if(!controller.canCapture())return;
        new DriveDialog.Builder(a).setTitle("采集 APT 原始日志？")
            .setMessage("请停车并确认设备为自己的 APTNeoPolo。仅发送初始化和状态查询，读取 5 帧后断开。离开此页或超时也会断开。新记录替换上次日志，帧尾及挡位未验证。")
            .setNegativeButton("取消",null).setPositiveButton("开始采集",(d,i)->controller.startCapture(false)).show();
    }
    private void exportApt(boolean file){
        AptCapture log=controller.capture;
        if((log.active()&&!log.continuous())||!log.available()||!onAptPage())return;
        try{
            if(!file){
                ClipData clip=ClipData.newPlainText("APT F400",log.text());
                android.os.PersistableBundle extras=new android.os.PersistableBundle();
                extras.putBoolean("android.content.extra.IS_SENSITIVE",true);
                clip.getDescription().setExtras(extras);
                a.getSystemService(ClipboardManager.class).setPrimaryClip(clip);
                a.tell("已复制当前日志");return;
            }
            saving=log.text();
            a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain").putExtra(Intent.EXTRA_TITLE,"RoadDeck-APT-"+System.currentTimeMillis()+".txt"),SAVE_APT);
        }catch(RuntimeException e){saving=null;a.tell(file?"无法打开保存窗口，请复制日志":"无法复制，请保存 TXT");}
    }
    void saveResult(int result,Intent intent){
        String snapshot=saving;saving=null;
        if(result!=android.app.Activity.RESULT_OK||intent==null||intent.getData()==null)return;
        if(snapshot==null){a.tell("记录已失效，请重新采集");return;}
        android.net.Uri uri=intent.getData();
        new Thread(()->{
            try(OutputStream out=a.getContentResolver().openOutputStream(uri,"wt")){
                if(out==null)throw new java.io.IOException();
                out.write(snapshot.getBytes(StandardCharsets.UTF_8));
            }catch(Exception e){a.timer.post(()->a.tell("保存失败，请复制日志"));return;}
            a.timer.post(()->a.tell("APT 日志已保存"));
        },"APT-export").start();
    }
    final Main a;
    static final int VEHICLES=2,POSITION=3,PROFILE=4;
    final TirePage tires;
    final VehicleCloudPage imports;
    final RideAssistant assistant;
    final VehicleLink battery,controller;
    boolean foreground;
    private boolean enabled;
    private int page;
    private LinearLayout deviceControls;
    private LinearLayout overview;
    private TelemetryPanel details;
    private TextView detailButton,secondButton;
    private int detailMode;
    private RideEnergy energy=new RideEnergy();
    final WheelMeter wheel;
    void refreshWheel(){
        if(foreground&&wheel!=null){a.hub.refreshSpeed();refreshGear();}
    }
    DriveMode controllerGear(long now){
        EspLink motor=extensions[1];
        if(motor.model.id==0){
            DriveMode mode=controller.bound()?controller.capture.dashboardGear(now):null;
            return mode==null?DriveMode.MISSING:mode;
        }
        boolean active=motor.model==EspModel.HOTSPOT?hub.active():motor.active();
        return active?reading(1).gear(now):DriveMode.MISSING;
    }
    void refreshGear(){
        DriveMode gear=foreground&&(a.screen==0||a.wingPage&&a.screen==1)
            ?DriveMode.dashboard(controllerGear(SystemClock.elapsedRealtime())):null;
        if(a.lastGear!=gear)a.gearIndicator(gear);
    }
    void resetEnergy(){energy=new RideEnergy();}
    void energySample(AntStatus s){
        boolean moving=a.hub.riding()&&a.freshFix()!=null;
        energy.observe(s,a.meters,moving);
        imports.journal.energy(s,battery.address(),moving);
    }
    void energyGap(){
        energy.gap();imports.journal.energy(null,"",false);
    }
    void clearWheel(){wheel.forgetApt();}
    int castPage(){return page;}
    private final TextView[] meterLabels=new TextView[6];
    void castPage(CastPage p){
        if(page!=drawnPage)return;
        p.tabs.add("设置");
        for(int i=0;i<names.length;i++)p.tabs.add(names[i],"",i==page||page==PROFILE&&i==VEHICLES);
        if(page>=VEHICLES){imports.castPage(p,page);return;}
        p.kind=page==0?CastPage.Kind.BOARD:CastPage.Kind.CONTROLLER;
        p.detail=castDetail();p.status=CastViews.text(status);p.subtitle=CastViews.text(sub);
        if(detailMode>=0){p.trail=details;return;}
        if(page==0){
            p.title=CastViews.text(percent);
            p.progress=dial==null?-1:dial.level/100f;
        }
        TextView[] readings=page==0?batteryValues:aptValues;
        for(int i=0;i<readings.length;i++)p.items.add(CastViews.text(meterLabels[i]),CastViews.text(readings[i]),false);
        if(!p.detail&&deviceControls!=null){
            for(int i=1;i<deviceControls.getChildCount();i++){
                View row=deviceControls.getChildAt(i);
                if(row!=sub)CastViews.labels(p.actions,row);
            }
        }
    }
    boolean castDetail(){return details!=null&&(detailMode>=0||deviceControls!=null&&deviceControls.getVisibility()==View.GONE);}
    private void renderDetails(){
        if(details==null||detailMode<0)return;
        AntStatus live=battery.sample();
        if(detailMode==TelemetryPanel.CELLS)details.battery(live);
        else if(detailMode==TelemetryPanel.ENERGY)details.energy(energy.report(),live,false);
        else{
            AptCapture.Sample s=controller.capture.sample(SystemClock.elapsedRealtime());
            details.controller(s,wheel.estimate(s),wheel.mode());
        }
    }
    private void showDetails(int mode){
        if(deviceControls!=null)deviceControls.setVisibility(View.VISIBLE);
        detailMode=mode;
        boolean open=mode>=0;
        overview.setVisibility(open?View.GONE:View.VISIBLE);
        details.setVisibility(open?View.VISIBLE:View.GONE);
        detailButton.setText(open?"返回读数":page==0?"电芯健康":"控制器诊断");
        secondButton.setText(page==1?"车速来源":mode==TelemetryPanel.ENERGY?"电芯健康":"本次能耗");
        renderDetails();
    }
    void castDetail(boolean detail){
        if(details==null)return;
        showDetails(-1);
        if(detail&&deviceControls!=null){
            deviceControls.setVisibility(View.GONE);
            detailButton.setText("收起读数");
        }
    }
    void diagnostics(boolean trip){
        if(details==null||page>=VEHICLES)return;
        if(trip&&page!=0){page=0;draw();if(details==null)return;}
        showDetails(trip?TelemetryPanel.ENERGY:page==0?TelemetryPanel.CELLS:TelemetryPanel.CONTROLLER);
    }
    void castNext(){
        if(page<0||page>=VEHICLES)return;
        boolean detail=castDetail();
        page=1-page;draw();castDetail(detail);
    }
    void castTurn(int step){
        page=VEHICLES+(page-VEHICLES+step+3)%3;
        draw();
    }
    void castStopped(){
        if(a.screen==12&&(page==POSITION||page==PROFILE)){
            imports.protectLocation();
            imports.mapForeground(a.visible);
        }
    }
    private LinearLayout body;
    private SettingsStyle ui;
    private int drawnPage=-1;
    private String lastState;
    private boolean lastActive,lastChosen,lastBound;
    private AntStatus lastSample;
    private long lastAge;
    private TextView status,sub,action,remember;
    private final SecretStore secrets;
    private final ExecutorService cloudIo=Executors.newSingleThreadExecutor();
    private volatile int cloudGen;
    private boolean cloudBusy;
    private final CloudRefresh refresh=new CloudRefresh();
    private String cloudMessage="";
    private final EspLink[] extensions;
    private final EspHub hub;
    private TextView extra;
    private EspData reading(int which){
        return extensions[which].model==EspModel.HOTSPOT?hub.data(which):extensions[which].data;
    }
    private boolean editing(int which){
        return foreground&&a.screen==12&&page==which&&which>=0&&which<2&&!a.roadMap.driving();
    }
    private void sourcePicker(){
        int which=page;
        if(!editing(which))return;
        EspModel[] models=EspModel.list(which);
        String[] names=new String[models.length+2];
        names[0]="自动识别 · 扫描"+this.names[which];
        names[1]=EspModel.HOTSPOT.name;
        for(int i=0;i<models.length;i++)names[i+2]=models[i].name;
        new DriveDialog.Builder(a).setTitle("选择"+this.names[which]+"来源")
            .setItems(names,(d,i)->{
                if(!editing(which))return;
                if(i==0){
                    if(!canSelect(which)){a.tell("请先停止当前采集");return;}
                    scan("",ScanMode.AUTO);return;
                }
                EspModel next=i==1?EspModel.HOTSPOT:models[i-2];
                String note=next.note;
                if(next.id!=0)note+="\n实验性只读接入，尚未实车验证。";
                if(next.id>0)note+="\n"+bindingNote(next);
                if(which==1&&next.id!=0)note+="有有效挡位或启用轮速时，桌面投屏期间继续读取。";
                if(next.id==8||next.id==17)note+="优先匹配 F400 的收发通道。";
                else if(next.id==6)note+="多个串口组合都匹配时会停止连接。";
                else if(next.id==11)note+="支持 FFE0 服务内的双写通道。";
                else if(next.id>0&&next.notify==null&&next.id!=109)note+="需唯一蓝牙串口通道。";
                if(next.id==0&&link(which).bound())note+="将恢复原绑定的连接偏好。";
                new DriveDialog.Builder(a).setTitle(next.name).setMessage(note)
                    .setNegativeButton("取消",null).setPositiveButton("选择",(dlg,n)->{
                        if(!editing(which)||next==extensions[which].model)return;
                        changeSource(which,next);
                        if(next.id==0)link(which).resume();else extensions[which].resume();
                    }).show();
            }).setNegativeButton("取消",null).show();
    }
    private String bindingNote(EspModel model){
        return model.needsCode()?"验证后记住地址。每次连接需重新输入配对信息。":
            "收到有效数据后绑定，默认开启自动连接和自动读取。手动断开后暂停重连。";
    }
    private void changeSource(int which,EspModel next){
        if(extensions[which].model==next)return;
        stopScan(true);pending=-1;
        if(extensions[which].model.id==0)link(which).suspend();
        extensions[which].select(next);extendedRow=null;
        if(next!=EspModel.HOTSPOT&&extensions[1-which].model!=EspModel.HOTSPOT)
            hub.stop("请先连接 ESP32 热点");
        a.prefs.edit().putInt("vehicle.source."+which,next.id).apply();
        draw();
    }
    private boolean selectedByOther(int which,String address){
        return link(1-which).address().equals(address)||extensions[1-which].matches(address);
    }
    boolean inUse(int which,String address){
        return selectedByOther(which,address)||knownDevices(1-which).containsKey(address);
    }
    void chooseModel(int which,BluetoothDevice device,String name,EspModel hint){
        if(!canSelect(which)||!allowed())return;
        if(hint==null){
            EspModel[] list=EspModel.list(which);
            String[] choices=new String[list.length];
            for(int i=0;i<list.length;i++)choices[i]=list[i].name;
            new DriveDialog.Builder(a).setTitle("手选型号 · "+name)
                .setItems(choices,(dlg,i)->chooseModel(which,device,name,list[i]))
                .setNegativeButton("取消",null).show();
        }else if(hint.id==0){
            confirmDevice(which,device,name,device.getAddress());
        }else confirmExtended(which,device,name,hint);
    }
    private void confirmExtended(int which,BluetoothDevice device,String name,EspModel model){
        if(!canSelect(which)||!allowed())return;
        EspModel current=extensions[which].model;
        String saved=VehicleBinding.address(a.prefs.getString(model.bindingKey(),""));
        if(!saved.isEmpty()&&!device.getAddress().equals(saved)){
            a.tell("请先在「"+model.name+"」下解除原绑定");return;
        }
        boolean blue=model.id==105,yan=model.id==7;
        DriveDialog.Builder builder=new DriveDialog.Builder(a).setTitle(model.name+" · 确认设备")
            .setMessage(name+" · "+device.getAddress()+"\n请核对本车型号。"+model.note+"\n"+bindingNote(model))
            .setNeutralButton("手选型号",(d,i)->chooseModel(which,device,name,null))
            .setNegativeButton("取消",null);
        EditText entry=new EditText(a);
        if(blue||yan){
            entry.setHint(blue?"6 位数字配对码":"4 位设备密码");
            entry.setSingleLine();entry.setSaveEnabled(false);
            entry.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            entry.setInputType(blue?android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD:
                android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
            builder.setPasswordInput(entry);
        }
        DriveDialog dialog=builder.setPositiveButton(saved.isEmpty()?"读取并绑定":"重新连接",(d,i)->{
            if(!canSelect(which)||extensions[which].model!=current||!allowed())return;
            if(inUse(which,device.getAddress())){
                a.tell("该设备已用于另一条连接");return;
            }
            byte[] code=null;
            if(blue||yan){
                int count=blue?6:4;
                if(entry.length()!=count){a.tell("请检查配对信息长度");return;}
                code=new byte[count];
                for(int k=0;k<count;k++){
                    char ch=entry.getText().charAt(k);
                    if(blue?ch<'0'||ch>'9':ch<33||ch>126){
                        Arrays.fill(code,(byte)0);a.tell("配对信息格式不符");return;
                    }
                    code[k]=(byte)(blue?ch-'0':ch);
                }
            }
            changeSource(which,model);
            extensions[which].start(device,code);update();
        }).create();
        if(blue||yan){
            dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            dialog.setOnDismissListener(d->entry.getText().clear());
        }
        dialog.show();
    }
    private void extendedPanel(LinearLayout stack,boolean narrow){
        detailMode=-1;
        EspLink ext=extensions[page];
        boolean wifi=ext.model==EspModel.HOTSPOT;
        LinearLayout row=a.box(!narrow,0,0),meters=a.box(false,0,0);
        stack.addView(row,slot(-1,narrow?-2:a.dp(202),0,0));
        deviceControls=a.box(false,0,0);
        ui.surface(meters,ui.paper,ui.line,18);ui.surface(deviceControls,ui.panel,ui.line,18);
        meters.setPadding(a.dp(6),a.dp(6),a.dp(6),a.dp(6));
        deviceControls.setPadding(a.dp(10),a.dp(8),a.dp(10),a.dp(8));
        if(narrow){
            row.addView(meters,slot(-1,a.dp(184),0,3));
            row.addView(deviceControls,slot(-1,a.dp(wifi?170:202),0,3));
        }else{fill(row,meters,1.5f,3);fill(row,deviceControls,1,3);}
        if(page==0){
            batteryPanel(meters);powerTitle.setText("单体压差");
        }else{
            String[] labels=wifi?new String[]{"控制器速度","功率","转速","控制器温度","电机温度","挡位"}:
                new String[]{"母线电压","电流","转速","控制器温度","电机温度","挡位"};
            metricGrid(meters,labels,aptValues);
        }
        sub=ui.label("",14,ui.muted,false);sub.setGravity(Gravity.CENTER);
        meters.addView(sub,slot(-1,a.dp(30),0,2));
        status=ui.label("",14,ui.accent,true);
        deviceControls.addView(status,slot(-1,a.dp(27),0,1));
        TextView note=new TextView(a);note.setTextColor(ui.muted);note.setTextSize(13);
        note.setText(ext.model.note);note.setGravity(Gravity.CENTER_VERTICAL);fill(deviceControls,note,1,1);
        LinearLayout line=a.box(true,0,0);deviceControls.addView(line,slot(-1,a.dp(48),0,0));
        action=button("",true,()->{
            if(!editing(page)||extensions[page]!=ext)return;
            if(wifi){if(hub.active())hub.stop("已停止读取");else hub.start();}
            else if(ext.busy())ext.disconnect();else if(ext.bound())connectSelected();else scan();
            update();
        });
        fill(line,action,1,2);
        if(wifi){
            if(page==0)fill(line,displayButton(),1,2);
        }else{
            remember=button("解除绑定",false,()->forgetExtended(ext));
            fill(line,remember,1,2);
            LinearLayout manage=a.box(true,0,0);
            deviceControls.addView(manage,slot(-1,a.dp(46),0,0));
            liveButton=button("自动读取",false,()->{
                if(!editing(page)||extensions[page]!=ext||!ext.bound())return;
                if(ext.model.needsCode()&&!ext.autoRead())connectSelected();
                else ext.setAutoRead(!ext.autoRead());
                update();
            });
            chooseButton=button("自动连接",false,()->{
                if(!editing(page)||extensions[page]!=ext||!ext.bound()||ext.model.needsCode())return;
                if(ext.automatic())ext.pauseAuto();else connectSelected();
                update();
            });
            fill(manage,liveButton,1,2);fill(manage,chooseButton,1,2);
        }
        extra=ui.label("实验性只读 · 请停车核对读数",14,ui.muted,false);
        extra.setGravity(Gravity.CENTER);stack.addView(extra,slot(-1,a.dp(34),0,2));
        update();
    }
    private void forgetExtended(EspLink ext){
        int which=page;
        if(!editing(which)||!ext.bound())return;
        EspModel model=ext.model;
        String address=ext.selected();
        new DriveDialog.Builder(a).setTitle("解除绑定？")
            .setMessage(model.name+" · "+address+"\n断开并停止自动重连，保留轮速校准。")
            .setNegativeButton("取消",null).setPositiveButton("解除绑定",(d,i)->{
                if(editing(which)&&ext.model==model&&ext.matches(address)){ext.forget();update();}
            }).show();
    }
    private TextView displayButton(){
        TextView toggle=button(enabled?"仪表显示  ·  开":"仪表显示  ·  关",false,()->{
            enabled=!enabled;a.prefs.edit().putBoolean("vehicle.readout",enabled).apply();draw();
        });
        toggle.setTextColor(enabled?ui.accent:ui.muted);toggle.setSelected(enabled);
        return toggle;
    }
    private static final int[] BOARD_FIELDS={EspData.MV,EspData.CURRENT,EspData.DELTA,EspData.TEMP};
    private static final int[] MOTOR_FIELDS={EspData.MV,EspData.CURRENT,EspData.RPM,EspData.TEMP,EspData.MOTOR,EspData.GEAR};
    private static final int[] HUB_FIELDS={EspData.SPEED,EspData.POWER,EspData.RPM,EspData.TEMP,EspData.MOTOR,EspData.GEAR};
    private void readSwitch(boolean enabled,boolean bound){
        PressFeedback.text(liveButton,enabled?"自动读取 · 开":"自动读取 · 关");
        liveButton.setSelected(enabled);liveButton.setTextColor(enabled?ui.accent:ui.muted);
        liveButton.setEnabled(bound);liveButton.setAlpha(bound?1f:.45f);
    }
    private void renderExtended(){
        EspLink ext=extensions[page];
        boolean wifi=ext.model==EspModel.HOTSPOT;
        long now=SystemClock.elapsedRealtime();
        EspData data=reading(page);
        String prefix=ext.bound()?"已绑 "+ext.selected().substring(12)+" · ":"";
        PressFeedback.text(status,wifi?hub.state(page):prefix+ext.state());
        PressFeedback.text(action,wifi?(hub.active()?"停止读取":"读取热点"):(ext.busy()?"断开":ext.bound()?"重新连接":"扫描绑定"));
        if(!wifi){
            remember.setEnabled(ext.bound());remember.setAlpha(ext.bound()?1f:.45f);
            readSwitch(ext.autoRead(),ext.bound());
            chooseButton.setVisibility(ext.model.needsCode()?View.GONE:View.VISIBLE);
            boolean canAuto=ext.bound()&&(ext.model.id!=109||ext.autoRead());
            chooseButton.setEnabled(canAuto);chooseButton.setAlpha(canAuto?1f:.45f);
            chooseButton.setSelected(ext.automatic());
            chooseButton.setTextColor(ext.automatic()?ui.accent:ui.muted);
            PressFeedback.text(chooseButton,ext.automatic()?"自动连接 · 开":"自动连接 · 关");
        }
        if(page==0){
            dial.level(Math.max(-1,data.get(EspData.SOC,now)));
            PressFeedback.text(percent,data.text(EspData.SOC,now));
        }
        int[] fields=page==0?BOARD_FIELDS:wifi?HUB_FIELDS:MOTOR_FIELDS;
        TextView[] values=page==0?batteryValues:aptValues;
        for(int i=0;i<fields.length;i++)PressFeedback.text(values[i],data.text(fields[i],now));
        String caption=wifi?hub.gps():page==0?ext.model.id==109?"仅广播电量":"电流方向以设备定义为准":
            "速度参考 "+data.text(EspData.SPEED,now)+"   ·   功率 "+data.text(EspData.POWER,now);
        PressFeedback.text(sub,caption.isEmpty()?ext.model.name:caption);
        if(page==1)PressFeedback.text(secondButton,"车速来源 · "+wheel.mode());
        if(!wifi&&page==1)PressFeedback.text(extra,"只读参考   ·   转把 "+data.text(EspData.THROTTLE,now)+
            "   ·   故障码 "+data.text(EspData.FAULT,now));
    }
    private BatteryReadout liveRow,extendedRow;
    private int rowSoc,rowMv,rowAmps;
    BatteryReadout instrumentBattery(){
        if(!enabled)return BatteryReadout.EMPTY;
        if(extensions[0].model.id!=0){
            EspData data=reading(0);
            long now=SystemClock.elapsedRealtime();
            int soc=data.get(EspData.SOC,now),mv=data.get(EspData.MV,now),amps=data.get(EspData.CURRENT,now);
            if(soc==EspData.NONE&&mv==EspData.NONE)return BatteryReadout.EMPTY;
            if(extendedRow==null||rowSoc!=soc||rowMv!=mv||rowAmps!=amps||!extendedRow.live.fresh(now)){
                rowSoc=soc;rowMv=mv;rowAmps=amps;
                extendedRow=new BatteryReadout(AntStatus.external(now,soc,mv,amps));
            }
            return extendedRow;
        }
        AntStatus live=battery.sample();
        if(live==null)liveRow=null;
        else if(liveRow==null||liveRow.live!=live)liveRow=new BatteryReadout(live);
        return BatteryReadout.choose(liveRow,imports.primaryReading(),SystemClock.elapsedRealtime());
    }
    void openBattery(){
        openMetric(extensions[0].model.id==0&&battery.sample()==null?VEHICLES:0);
    }
    boolean showTires(){return imports.zeehoPrimary()&&a.prefs.getBoolean("vehicle.tire.show",true);}
    String instrumentPressure(boolean front){
        if(!showTires())return "—";
        String value=front?tires.frontText:tires.rearText;
        return value==null||value.trim().isEmpty()?"—":value;
    }
    boolean manualPressure(){return showTires()&&tires.manualLabel;}
    void openSettings(){
        // Re-entering settings should never reveal a previously viewed location.
        if(page==POSITION||page==PROFILE)page=0;
        a.go(12);
    }
    void openPosition(){
        if(a.screen!=12||!a.visible||a.roadMap.driving()||page==POSITION)return;
        page=POSITION;draw();
    }
    void openMetric(int which){
        if(a.roadMap.driving())return;
        if(which==VEHICLES)imports.focusPrimary();
        page=which;a.go(12);
    }
    private VehicleLink selected;
    private int pending=-1;
    private boolean pendingReconnect;
    private ScanMode pendingMode;
    private String pendingExact="";
    private BluetoothLeScanner scanner;
    private ScanCallback callback;
    private DriveDialog picker;
    private final Runnable endScan=()->stopScan(false);
    private TextView scanHint;
    private final String[] names={"保护板","控制器","车辆选择","车辆位置"};
    VehicleCenter(Main main){
        a=main;secrets=new SecretStore(a);tires=new TirePage(this);imports=new VehicleCloudPage(this,secrets);enabled=a.prefs.getBoolean("vehicle.readout",true);
        battery=new VehicleLink(this,true);controller=new VehicleLink(this,false);
        hub=new EspHub(this);
        extensions=new EspLink[]{new EspLink(this,0),new EspLink(this,1)};
        wheel=new WheelMeter(this,extensions[1],hub);
        assistant=new RideAssistant(this,secrets);
    }
    private VehicleStrip rail;
    VehicleStrip instrument(){
        if(rail==null)rail=new VehicleStrip(a,this::openBattery,()->openMetric(VEHICLES));
        return rail;
    }
    private String[] permissions(){
        if(Build.VERSION.SDK_INT>=31)return new String[]{Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT};
        return new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
    }
    boolean allowed(){
        for(String p:permissions())if(a.checkSelfPermission(p)!=PackageManager.PERMISSION_GRANTED)return false;
        return true;
    }
    void onPermission(){
        int which=pending;pending=-1;
        String exact=pendingExact;boolean reconnect=pendingReconnect;ScanMode mode=pendingMode;
        pendingExact="";pendingReconnect=false;pendingMode=null;
        if(!allowed()){a.tell("尚未授权蓝牙扫描，可在系统应用权限中开启");return;}
        a.timer.post(()->{
            if(!canSelect(which))return;
            if(reconnect)connectSelected();else if(mode!=null)scan(exact,mode);
        });
    }
    private void stopScan(boolean close){
        a.timer.removeCallbacks(endScan);
        ScanCallback old=callback;callback=null;
        if(scanner!=null&&old!=null)try{scanner.stopScan(old);}catch(RuntimeException ignored){}
        scanner=null;
        if(scanProgress!=null){
            scanProgress.setVisibility(View.GONE);
            if(scanProgress.getIndeterminateDrawable() instanceof android.graphics.drawable.Animatable)
                ((android.graphics.drawable.Animatable)scanProgress.getIndeterminateDrawable()).stop();
            scanProgress=null;
        }
        if(scanHint!=null)scanHint.setText("扫描结束 · 仅选择自己的设备");
        if(close&&picker!=null){DriveDialog p=picker;picker=null;p.dismiss();}
    }
    private VehicleLink link(int which){return which==0?battery:controller;}
    // Snapshot once per scan. Do not walk SharedPreferences on every advertisement.
    private Map<String,EspModel> knownDevices(int which){
        Map<String,EspModel> known=new HashMap<>();
        for(EspModel m:EspModel.list(which)){
            if(m.id<=0)continue;
            String id=VehicleBinding.address(a.prefs.getString(m.bindingKey(),""));
            if(!id.isEmpty())known.put(id,m);
        }
        if(link(which).bound())known.put(link(which).address(),EspModel.list(which)[0]);
        EspLink ext=extensions[which];
        if(ext.bound())known.put(ext.selected(),ext.model);
        return known;
    }
    EspModel recommendation(int which,String address,String name){
        if(inUse(which,address))return null;
        EspModel saved=knownDevices(which).get(address);
        if(saved!=null)return saved;
        return EspModel.suggest(which,name);
    }
    private boolean candidate(int which,BluetoothDevice device,String name,String exact){
        return device!=null&&!inUse(which,device.getAddress())&&link(which).accepts(device.getAddress(),name,exact);
    }
    private boolean canSelect(int which){
        return foreground&&a.screen==12&&page==which&&which>=0&&which<2
            &&!a.roadMap.driving()&&!link(which).capture.active();
    }
    void confirmDevice(int which,BluetoothDevice choice,String name,String exact){
        if(!canSelect(which)||!allowed())return;
        final VehicleLink target=link(which);
        EspModel current=extensions[which].model;
        if(!candidate(which,choice,name,exact)){a.tell("设备不匹配，已保留原绑定");return;}
        boolean saved=target.bound();
        String message=which==0?"收到有效的蚂蚁状态帧后才保存绑定。只查询电池状态，不修改参数。":
            "请停车并确认是自己的控制器。"+(controller.autoRead()?"连接后在前台自动读取，离开应用暂停。":"连接后点「采集日志」或开启自动读取。")+
            "只查询状态，收到初始化和有效实时帧后才保存绑定。";
        String info=saved?"仅重连已绑定地址。":message+"\n绑定后在前台或桌面投屏期间掉线会自动重连。手动断开后暂停，点「重新连接」恢复。";
        picker=new DriveDialog.Builder(a).setTitle((saved?"重新连接":"绑定 ")+EspModel.list(which)[0].name+"？")
            .setMessage(name+"  ·  "+choice.getAddress()+"\n"+info)
            .setNeutralButton("手选型号",(d,i)->chooseModel(which,choice,name,null))
            .setNegativeButton("取消",null).setPositiveButton("确认连接",(dialog,pos)->{
                if(canSelect(which)&&allowed()&&extensions[which].model==current&&candidate(which,choice,name,exact)){
                    changeSource(which,EspModel.list(which)[0]);
                    target.choose(choice);
                }
            }).show();
    }
    private void unbind(){
        final int which=page;
        if(!canSelect(which))return;
        VehicleLink target=link(which);
        if(!target.chosen())return;
        String id=target.address();
        new DriveDialog.Builder(a).setTitle(target.bound()?"解除绑定？":"忘记本次设备？")
            .setMessage(names[which]+"  ·  "+id+"\n断开并停止自动重连。"+(which==1?"本次采集日志也将清除。":"")+"更换设备需重新验证。")
            .setNegativeButton("取消",null).setPositiveButton("确认",(d,i)->{
                if(canSelect(which)&&id.equals(target.address()))target.forget();
            }).show();
    }
    private void connectSelected(){
        if(!canSelect(page))return;
        if(!allowed()){
            pending=page;pendingReconnect=true;a.requestPermissions(permissions(),REQUEST);return;
        }
        EspLink ext=extensions[page];
        if(ext.model.id==0){selected.reconnect();return;}
        if(!ext.bound())return;
        if(!ext.model.needsCode()){ext.reconnect();return;}
        try{
            BluetoothManager manager=a.getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter=manager==null?null:manager.getAdapter();
            if(adapter==null||!adapter.isEnabled()){a.tell("请先开启蓝牙");return;}
            confirmExtended(page,adapter.getRemoteDevice(ext.selected()),"已绑定设备",ext.model);
        }catch(RuntimeException unavailable){a.tell("请检查蓝牙权限");}
    }
    private void exactAddress(int which){
        if(!canSelect(which))return;
        EditText field=new EditText(a);field.setSingleLine(true);field.setSaveEnabled(false);
        field.setHint("例如 AB:12:34:56:78:90");
        DriveDialog dialog=new DriveDialog.Builder(a).setTitle("按地址查找 "+names[which])
            .setMessage("仅用于已改名或没有广播名称的设备。请输入自己设备的完整蓝牙地址，仍需扫描并验证协议。")
            .setView(field).setNegativeButton("取消",null).setPositiveButton("查找",null).create();
        dialog.getButton(DriveDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String id=VehicleBinding.address(field.getText().toString());
            if(id.isEmpty()){field.setError("请输入完整蓝牙地址");return;}
            if(!canSelect(which))return;
            if(inUse(which,id)){field.setError("该设备已用于另一条连接");return;}
            dialog.dismiss();scan(id,ScanMode.MANUAL);
        });
        dialog.show();
    }
    private void scan(){scan("",extensions[page].model.id==0?ScanMode.AUTO:ScanMode.MODEL);}
    private void scan(String exact,ScanMode mode){
        if(!canSelect(page))return;
        EspModel model=extensions[page].model;
        if(mode==ScanMode.MODEL&&model.id<=0)return;
        if(!allowed()){
            pending=page;pendingReconnect=false;pendingMode=mode;pendingExact=exact;a.requestPermissions(permissions(),REQUEST);return;
        }
        stopScan(true);
        BluetoothManager manager=a.getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter=manager==null?null:manager.getAdapter();
        if(adapter==null){a.tell("设备不支持蓝牙");return;}
        try{
            if(!adapter.isEnabled()){a.tell("请先开启系统蓝牙");return;}
            scanner=adapter.getBluetoothLeScanner();
        }catch(SecurityException blocked){a.tell("请检查附近设备权限");return;}
        if(scanner==null){a.tell("蓝牙扫描暂不可用");return;}
        final int which=page;

        final ArrayList<BluetoothDevice> devices=new ArrayList<>();
        final ArrayList<String> deviceNames=new ArrayList<>();
        final ArrayList<EspModel> hints=new ArrayList<>();
        Map<String,EspModel> known=knownDevices(which),other=knownDevices(1-which);
        ArrayAdapter<String> entries=new ArrayAdapter<>(a,android.R.layout.simple_list_item_1,new ArrayList<String>());
        boolean manual=mode==ScanMode.MANUAL;
        String title=!exact.isEmpty()?"查找指定地址":manual?"手动查找 · 附近设备":
            mode==ScanMode.AUTO?"自动识别 "+names[which]:"查找 "+model.name;
        scanHint=a.label(title+" · 10 秒",16,Main.MINT);
        scanHint.setPadding(0,a.dp(9),0,a.dp(9));
        LinearLayout scanTitle=a.box(true,0,0);
        scanProgress=new ProgressBar(a,null,android.R.attr.progressBarStyleSmall);
        int size=a.dp(18);
        scanTitle.addView(scanProgress,new LinearLayout.LayoutParams(size,size));
        scanTitle.addView(scanHint,new LinearLayout.LayoutParams(0,-1,1));
        scanProgress.setVisibility(View.GONE);
        DriveDialog list=new DriveDialog.Builder(a).setCustomTitle(scanTitle)
            .setHeaderAction(button(manual?"自动识别":"手动查找",false,()->{
                if(!canSelect(which))return;
                stopScan(true);scan("",manual?ScanMode.AUTO:ScanMode.MANUAL);
            }))
            .setAdapter(entries,(d,i)->{
                if(i<0||i>=devices.size()||a.screen!=12||page!=which)return;
                BluetoothDevice choice=devices.get(i);
                stopScan(true);
                chooseModel(which,choice,deviceNames.get(i),hints.get(i));
            }).setNegativeButton("取消",null)
            .setNeutralButton("按地址查找",(d,i)->{stopScan(true);exactAddress(which);})
            .setPositiveButton("重新扫描",(d,i)->a.timer.post(()->{if(canSelect(which))scan(exact,mode);})).create();
        picker=list;
        list.setOnDismissListener(d->{if(picker==list){picker=null;stopScan(false);}});
        list.show();
        ProgressBar progress=scanProgress;
        scanHint.post(()->{
            if(picker==list&&scanProgress==progress&&callback!=null&&PressFeedback.enabled(scanHint))
                progress.setVisibility(View.VISIBLE);
        });
        callback=new ScanCallback(){
            @Override public void onScanFailed(int code){
                a.timer.post(()->{if(callback==this){stopScan(false);scanHint.setText("扫描失败 · 请稍后重试");}});
            }
            @Override public void onScanResult(int type,ScanResult result){
                a.timer.post(()->{
                    if(callback!=this||!foreground||result==null||devices.size()>=60)return;
                    BluetoothDevice dev=result.getDevice();
                    if(dev==null||devices.contains(dev))return;
                    try{
                        String name=result.getScanRecord()==null?null:result.getScanRecord().getDeviceName();
                        boolean broadcast=which==0&&name!=null&&name.matches("(?i)HBB[0-9]+SOC(0[0-9]{2}|100)");
                        if(!result.isConnectable()&&!broadcast)return;
                        name=VehicleBinding.clean(name);
                        if(name.isEmpty())name=VehicleBinding.clean(dev.getName());
                        String address=VehicleBinding.address(dev.getAddress());
                        if(address.isEmpty()||extensions[which].model!=model||!exact.isEmpty()&&!exact.equals(address))return;
                        EspModel hint=known.get(address);
                        if(hint==null)hint=EspModel.suggest(which,name);
                        if(hint!=null&&hint.id==109&&!broadcast)hint=null;
                        if(!mode.visible(hint,model,other.containsKey(address)||selectedByOther(which,address)))return;
                        if(name.isEmpty())name="未命名设备";
                        if(name.length()>32)name=name.substring(0,32);
                        hints.add(mode.selection(hint));
                        deviceNames.add(name);
                        devices.add(dev);
                        entries.add((hint==null?"手选型号":"推荐 "+hint.name)+"  ·  "+name+"  ·  "+address.substring(9)+"  ·  "+result.getRssi()+" dBm");
                    }catch(SecurityException denied){stopScan(true);}
                });
            }
        };
        try{
            scanner.startScan(callback);a.timer.postDelayed(endScan,10000);
        }catch(RuntimeException blocked){stopScan(true);a.tell("无法开始扫描，请检查蓝牙权限");}
    }
    void resume(){
        // A floating window may trigger pause/resume without a full stop.
        imports.mapForeground(true);
        foreground=true;
        for(int i=0;i<2;i++){
            if(extensions[i].model.id==0)link(i).resume();else extensions[i].resume();
        }
        update();
    }
    void checkRadio(){
        if(!foreground)return;
        if(extensions[0].busy()||extensions[1].busy()){
            if(!allowed()){
                for(EspLink e:extensions)if(e.busy())e.stop("蓝牙权限已关闭");
                return;
            }
        }else if(!battery.monitoring()&&!controller.monitoring())return;
        if(!allowed())return;
        BluetoothManager manager=a.getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter=manager==null?null:manager.getAdapter();
        if(adapter==null)return;
        boolean on;
        try{on=adapter.isEnabled();}catch(RuntimeException unavailable){return;}
        for(EspLink e:extensions)e.radioChanged(on);
        battery.radioChanged(on);controller.radioChanged(on);
    }
    private void pauseExtended(){
        for(EspLink e:extensions)if(e.busy())e.stop("后台已断开");
        if(hub.active())hub.stop("后台已停止");
    }
    void backgroundCast(){
        boolean gear=a.casting()&&extensions[1].model.id!=0&&
            controllerGear(SystemClock.elapsedRealtime())!=DriveMode.MISSING;
        if(wheel.retainForCast()||gear){
            if(extensions[0].busy())extensions[0].stop("后台已断开");
            if(extensions[1].model!=EspModel.HOTSPOT&&hub.active())hub.stop("后台已停止");
        }else pauseExtended();
        stopScan(true);
        imports.mapForeground(a.casting());
    }
    void suspend(){
        pauseExtended();
        foreground=false;wheel.pause();assistant.suspend();imports.mapForeground(false);imports.journal.finish();stopScan(true);battery.suspend();controller.suspend();
    }
    private void leaveController(){
        if(!controller.bound()&&controller.active())controller.stop();
        else if(!controller.capture.continuous())controller.endCapture("离开页面");
    }
    void leave(){
        if(castDetail())castDetail(false);
        leaveController();
        imports.closeAccount();tires.clearView();stopScan(true);pending=-1;scanHint=null;
        if(drawnPage>=VEHICLES){imports.detach();body.removeAllViews();drawnPage=-1;}
    }
    void destroy(){pauseExtended();hub.destroy();leave();foreground=false;wheel.pause();assistant.suspend();battery.close();controller.close();tires.destroy();cloudGen++;cloudIo.shutdownNow();imports.destroy();}
    View view(){
        if(body==null)body=a.box(false,0,1);
        if(drawnPage!=page||ui==null||ui.p!=a.skins.colors)draw();else update();
        return body;
    }
    private TextView caption(String text,int size,int color){
        TextView t=a.label(text,size,color==Main.MINT?ui.accent:color);
        t.setIncludeFontPadding(false);
        t.setHorizontallyScrolling(false);
        return t;
    }
    private TextView button(String label,boolean hot,Runnable task){
        return ui.action(label,hot,task);
    }
    private LinearLayout.LayoutParams slot(int width,int height,float weight,int gap){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(width,height,weight);
        lp.setMargins(a.dp(gap),a.dp(gap),a.dp(gap),a.dp(gap));
        return lp;
    }
    private void fill(LinearLayout row,View child,float weight,int gap){
        boolean across=row.getOrientation()==LinearLayout.HORIZONTAL;
        row.addView(child,slot(across?0:-1,across?-1:0,weight,gap));
    }
    private void draw(){
        if(a.casting()&&drawnPage!=page&&(drawnPage>=VEHICLES||page>=VEHICLES))
            a.settings.cast.pageChanging(12);
        deviceControls=null;overview=null;details=null;detailButton=secondButton=null;
        if(page!=1)leaveController();
        drawnPage=page;lastState=null;lastSample=null;lastAge=-1;
        status=percent=sub=action=remember=null;
        displayed=null;currentTitle=powerTitle=null;aptControls=-1;connection=null;dial=null;
        Arrays.fill(aptValues,null);Arrays.fill(batteryValues,null);Arrays.fill(meterLabels,null);
        captureButton=liveButton=chooseButton=copyButton=saveButton=null;
        imports.detach();tires.clearView();body.removeAllViews();selected=page==0?battery:controller;
        ui=new SettingsStyle(a);
        boolean narrow=a.getResources().getConfiguration().screenWidthDp<610;
        boolean compactWing=a.wingPage&&!narrow&&a.getResources().getConfiguration().screenHeightDp<410;
        LinearLayout bar=a.box(true,0,0);body.addView(bar,slot(-1,a.dp(compactWing?43:51),0,0));
        TextView back=ui.tab("设置",SettingsStyle.Icon.BACK,false,false,narrow,()->a.go(5));
        back.setContentDescription("返回设置");
        bar.addView(back,slot(a.dp(narrow?60:84),-1,0,3));
        SettingsStyle.Icon[] icons={SettingsStyle.Icon.BOARD,SettingsStyle.Icon.CHIP,
                SettingsStyle.Icon.BIKE,SettingsStyle.Icon.PIN};
        for(int i=0;i<names.length;i++){
            int ix=i;
            TextView v=ui.tab(names[i],icons[i],i==page||page==PROFILE&&i==VEHICLES,false,narrow,()->{
                if(page!=ix){stopScan(true);page=ix;draw();}
            });
            fill(bar,v,1,3);
        }
        if(page==PROFILE){imports.showProfile(body,ui);return;}
        if(page>=VEHICLES){imports.show(body,page==POSITION,ui);return;}
        // Keep the device selector fixed. Short windows scroll instead of collapsing text rows.
        ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        fill(body,scroll,1,0);
        LinearLayout stack=a.box(false,0,0);
        scroll.addView(stack,new ScrollView.LayoutParams(-1,-2));
        EspModel model=extensions[page].model;
        if(model.id!=0){
            LinearLayout sources=a.box(true,0,0);
            stack.addView(sources,slot(-1,a.dp(46),0,1));
            fill(sources,button("来源  ·  "+model.name+"    ›",false,this::sourcePicker),2,2);
            if(page==1)fill(sources,secondButton=button("车速来源",false,wheel::settings),1,2);
            else if(model!=EspModel.HOTSPOT)fill(sources,displayButton(),1,2);
            extendedPanel(stack,narrow);return;
        }
        LinearLayout switches=a.box(true,0,0);
        stack.addView(switches,slot(-1,a.dp(compactWing?38:44),0,0));
        detailButton=button("",false,()->{
            if(castDetail())castDetail(false);else diagnostics(false);
        });
        secondButton=button("",false,()->{
            if(page==1)wheel.settings();
            else showDetails(detailMode==TelemetryPanel.ENERGY?TelemetryPanel.CELLS:TelemetryPanel.ENERGY);
        });
        fill(switches,button("来源 · "+model.name+"  ›",false,this::sourcePicker),1.2f,2);
        fill(switches,detailButton,1,2);fill(switches,secondButton,1,2);
        LinearLayout content=overview=a.box(!narrow,0,0);
        stack.addView(content,slot(-1,-2,1,0));
        details=new TelemetryPanel(a);
        details.setMinimumHeight(a.dp(184));
        stack.addView(details,slot(-1,-2,1,0));
        showDetails(-1);
        LinearLayout readings=a.box(false,0,0),controls=a.box(false,0,0);
        ui.surface(readings,ui.paper,ui.line,18);
        ui.surface(controls,ui.panel,ui.line,18);
        readings.setPadding(a.dp(6),a.dp(6),a.dp(6),a.dp(6));
        controls.setPadding(a.dp(5),a.dp(5),a.dp(5),a.dp(5));
        if(narrow){
            content.addView(readings,slot(-1,a.dp(166),0,3));
            content.addView(controls,slot(-1,a.dp(184),0,3));
        }else{
            content.setMinimumHeight(a.dp(compactWing?152:184));
            fill(content,readings,1.42f,3);fill(content,controls,1f,3);
        }
        if(page==0)batteryPanel(readings);else aptPanel(readings);
        deviceControls=controls;devicePanel(controls);
        update();
    }
    private void metricGrid(LinearLayout parent,String[] labels,TextView[] numbers){
        LinearLayout grid=a.box(false,0,0);
        fill(parent,grid,1,0);
        int columns=labels.length/2;
        for(int y=0;y<2;y++){
            LinearLayout row=a.box(true,0,0);fill(grid,row,1,0);
            for(int x=0;x<columns;x++){
                int i=y*columns+x;
                LinearLayout cell=a.box(false,0,3);fill(row,cell,1,2);
                ui.surface(cell,i==0?ui.wash:Palette.mix(ui.paper,ui.panel,.5f),0,13);
                TextView name=caption(labels[i],13,Main.SOFT);meterLabels[i]=name;
                if(numbers==batteryValues){
                    if(i==1)currentTitle=name;
                    if(i==2)powerTitle=name;
                }
                fill(cell,name,2,0);
                TextView value=caption("—",page==0?23:19,page==1&&i==0?Main.MINT:Main.WHITE);
                a.skins.font(value,1);numbers[i]=value;fill(cell,value,3,0);
            }
        }
    }
    private void batteryPanel(LinearLayout readings){
        LinearLayout meters=a.box(true,0,0);fill(readings,meters,1,0);
        FrameLayout gauge=new FrameLayout(a);fill(meters,gauge,1,0);
        dial=new ChargeDial(a);gauge.addView(dial,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout legend=a.box(false,0,0);
        gauge.addView(legend,new FrameLayout.LayoutParams(-1,-1));
        percent=caption("—",34,Main.MINT);a.skins.font(percent,2);
        legend.addView(percent,slot(-1,a.dp(38),0,0));
        legend.addView(caption("剩余电量",13,Main.SOFT),slot(-1,a.dp(19),0,0));
        gauge.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int inset=Math.max(0,((r-l)-Math.round(Math.min(r-l,b-t)*.74f))/2);
            if(legend.getPaddingLeft()!=inset)legend.setPadding(inset,0,inset,0);
        });
        LinearLayout grid=a.box(false,0,0);fill(meters,grid,1.92f,0);
        metricGrid(grid,new String[]{"电压","电流","功率","最高探头"},batteryValues);
    }
    private void aptPanel(LinearLayout readings){
        metricGrid(readings,new String[]{"母线电压","电流 · 待验证","转速 · 待验证",
            "控制器温度 · 估算","电机温度 · 估算","骑行模式"},aptValues);
        sub=caption("",13,Main.SOFT);ui.surface(sub,ui.wash,0,12);
        readings.addView(sub,slot(-1,a.dp(29),0,0));
    }
    private LinearLayout actionRow(LinearLayout parent){
        LinearLayout row=a.box(true,0,0);fill(parent,row,1,0);return row;
    }
    private void devicePanel(LinearLayout controls){
        LinearLayout heading=a.box(true,0,0);controls.addView(heading,slot(-1,a.dp(27),0,0));
        TextView title=caption("蓝牙连接",14,Main.WHITE);a.skins.font(title,1);
        heading.addView(title,slot(a.dp(78),-1,0,0));
        status=caption("",13,Main.MINT);status.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        status.setPadding(0,0,a.dp(8),0);fill(heading,status,1,0);
        connection=new PressFeedback.StatusColor(status,ui.accent);
        if(page==0){
            sub=caption("",13,Main.SOFT);
            sub.setVisibility(View.GONE);
            controls.addView(sub,slot(-1,a.dp(23),0,0));
        }
        LinearLayout link=actionRow(controls);
        chooseButton=button("扫描绑定",page==0,this::scan);fill(link,chooseButton,1,3);
        action=button("重新连接",false,()->{
            if(selected.active())selected.stop();
            else connectSelected();
        });fill(link,action,1,3);
        remember=button("解除绑定",false,this::unbind);
        fill(link,remember,1,3);
        if(page==0){
            LinearLayout display=actionRow(controls);
            liveButton=button("自动读取",false,()->{
                if(editing(0))battery.setAutoRead(!battery.autoRead());
            });
            fill(display,liveButton,1,3);
            fill(display,displayButton(),1,3);
        }else{
            LinearLayout capture=actionRow(controls),exports=actionRow(controls);
            liveButton=button("自动读取",true,()->controller.setAutoRead(!controller.autoRead()));
            captureButton=button("采集日志",false,this::toggleCapture);
            copyButton=button("复制日志",false,()->exportApt(false));
            saveButton=button("保存 TXT",false,()->exportApt(true));
            fill(capture,liveButton,1,3);fill(capture,captureButton,1,3);
            fill(exports,copyButton,1,3);fill(exports,saveButton,1,3);
        }
    }

    // The arc, ticks and end caps echo the active dashboard. No timer is needed.
    private static final class ChargeDial extends View {
        private final Main host;
        private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        private int level=-1;
        ChargeDial(Main a){super(a);host=a;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void level(int n){if(level!=n){level=n;invalidate();}}
        @Override protected void onDraw(Canvas c){
            Palette p=host.skins.colors;
            float scale=Math.min(getWidth(),getHeight())/120f;
            if(scale<=0)return;
            c.save();c.translate(getWidth()/2f,getHeight()/2f);c.scale(scale,scale);
            boolean rush=p.id==Palette.RUSH,sport=p.id==Palette.SPORT;
            pen.setStyle(Paint.Style.STROKE);pen.setStrokeCap(Paint.Cap.BUTT);
            pen.setColor(Palette.alpha(p.accent,48));pen.setStrokeWidth(1);
            c.drawArc(-46,-46,46,46,125,290,false,pen);
            int count=rush?48:sport?32:24;
            float step=290f/count,gap=sport?1.2f:rush?1.8f:2.7f;
            pen.setStrokeWidth(rush?6:8);
            float progress=Math.max(0,Math.min(100,level))*count/100f;
            for(int i=0;i<count;i++){
                float start=125+i*step+gap/2;
                pen.setColor(Palette.alpha(p.muted,54));c.drawArc(-53,-53,53,53,start,step-gap,false,pen);
                if(progress>i){
                    pen.setColor(p.accent);
                    c.drawArc(-53,-53,53,53,start,(step-gap)*Math.min(1,progress-i),false,pen);
                }
            }
            pen.setColor(level<0?p.muted:p.accent);pen.setStrokeWidth(2);
            c.drawRoundRect(-11,44,10,55,2,2,pen);c.drawLine(13,47,13,52,pen);
            if(level>0){pen.setStyle(Paint.Style.FILL);c.drawRect(-8,47,-8+15f*Math.min(100,level)/100,52,pen);}
            c.restore();
        }
    }
    private boolean lastAutoRead;
    void update(){
        a.hub.refreshSpeed();
        if(a.screen==12&&drawnPage==page)renderDetails();
        refreshGear();
        tires.update();
        maybeAutoCloud();
        if(foreground&&a.dashboardActive())assistant.tick();
        AntStatus ble=battery.sample();
        if(rail!=null){
            rail.bind(a.screen==0||a.wingPage,enabled,instrumentBattery(),showTires(),
                tires.frontText,tires.rearText,tires.frontTempText,tires.rearTempText,
                tires.manualLabel);
        }
        if(body==null||a.screen!=12||drawnPage!=page)return;
        if(page>=VEHICLES){imports.tick(ble!=null);return;}
        if(extensions[page].model.id!=0){renderExtended();return;}
        // The protection board shows only fresh BLE frames, even when the dashboard uses cloud data.
        AntStatus data=page==0?ble:null;
        if(page==1){
            AptCapture.Sample now=controller.capture.sample(SystemClock.elapsedRealtime());
            if(now!=displayed)showApt(now);
        }
        long age=data==null?-1:Math.max(0,(SystemClock.elapsedRealtime()-data.time)/1000);
        boolean active=selected.active(),chosen=selected.chosen();
        boolean first=lastState==null;
        boolean controlsChanged=first||active!=lastActive||chosen!=lastChosen||selected.bound()!=lastBound;
        lastBound=selected.bound();
        boolean changed=controlsChanged||!selected.state.equals(lastState)||lastAutoRead!=selected.autoRead();
        lastAutoRead=selected.autoRead();
        if(!changed&&data==lastSample&&lastAge==age)return;
        boolean readingsChanged=first||data!=lastSample;
        boolean availabilityChanged=first||(data==null)!=(lastSample==null);
        lastState=selected.state;lastActive=active;lastChosen=chosen;lastSample=data;lastAge=age;
        if(controlsChanged){
            action.setVisibility(chosen?View.VISIBLE:View.GONE);
            PressFeedback.text(action,active?"断开":"重新连接");
            chooseButton.setVisibility(lastBound?View.GONE:View.VISIBLE);
            PressFeedback.text(chooseButton,chosen?"重新选择":"扫描绑定");
            PressFeedback.text(remember,lastBound?"解除绑定":"忘记设备");
            remember.setEnabled(chosen);remember.setAlpha(chosen?1f:.5f);
        }
        if(changed&&page==0)readSwitch(lastAutoRead,lastBound);
        if(changed||availabilityChanged||page==0&&readingsChanged){
            boolean expired=page==0&&ble==null&&lastState.startsWith("已校验");
            String prefix=lastBound?"已绑 "+selected.suffix()+" · ":"";
            PressFeedback.text(status,prefix+(expired?"数据已过期":lastState));
            boolean streaming=page==0?ble!=null:displayed!=null;
            connection.set(expired?0xffff8072:streaming?0xff64e9b1:active?ui.accent:Main.SOFT);
        }
        if(page==1){
            AptCapture log=controller.capture;
            PressFeedback.text(secondButton,"车速来源 · "+wheel.mode());
            boolean busy=log.active(),continuous=busy&&log.continuous();
            boolean manual=busy&&!continuous;
            boolean export=!manual&&log.available();
            boolean ready=controller.canCapture(),auto=controller.autoRead();
            int flags=(busy?1:0)|(export?2:0)|(continuous?4:0)|(ready?8:0)|(chosen?16:0)
                    |(auto?32:0)|(active?64:0)|(lastBound?128:0);
            if(flags==aptControls)return;
            aptControls=flags;
            liveButton.setText(auto?"自动读取 · 开":"自动读取 · 关");
            liveButton.setSelected(auto);
            liveButton.setEnabled(!manual);
            liveButton.setAlpha(liveButton.isEnabled()?1f:.45f);
            captureButton.setText(manual?"停止采集":"采集日志");
            captureButton.setEnabled(manual||ready);
            captureButton.setAlpha(captureButton.isEnabled()?1f:.45f);
            chooseButton.setEnabled(!busy);chooseButton.setAlpha(busy?.45f:1f);
            remember.setEnabled(!busy&&chosen);remember.setAlpha(!busy&&chosen?1f:.45f);
            copyButton.setEnabled(export);saveButton.setEnabled(export);
            copyButton.setAlpha(export?1f:.45f);saveButton.setAlpha(export?1f:.45f);
            sub.setText(continuous?"前台自动读取 · 可直接保存当前日志 · 挡位仅供参考":
                manual?"短时采集 · 停止后可保存日志":export?log.summary():
                !chosen?"请先扫描绑定自己的控制器":!active?"点「重新连接」恢复连接":
                auto?"连接后自动读取 · 返回桌面可查看挡位":"自动读取已关闭 · 可手动采集日志");
        }else{
            if(readingsChanged){
                int soc=data==null?-1:data.percent;
                dial.level(soc);
                PressFeedback.text(percent,soc<0?"—":soc+"%");
                PressFeedback.text(batteryValues[0],data==null?"—":AntStatus.format(data.volts,"V"));
                PressFeedback.text(currentTitle,data==null?"电流":data.currentLabel());
                PressFeedback.text(powerTitle,data==null?"功率":data.powerLabel());
                PressFeedback.text(batteryValues[1],data==null?"—":AntStatus.format(data.displayAmps,"A"));
                PressFeedback.text(batteryValues[2],data==null?"—":AntStatus.format(data.displayWatts,"W"));
                PressFeedback.text(batteryValues[3],data==null||data.temperature==null?"—":data.temperature+" °C");
            }
            if(availabilityChanged)sub.setVisibility(data==null?View.GONE:View.VISIBLE);
            if(data!=null){
                String spread=data.spreadMv<0?"":"  ·  压差 "+data.spreadMv+" mV";
                String hint=data.magnitudeOnly?"仅幅值":data.state==2||data.state==3?"负值为充入":"";
                PressFeedback.text(sub,data.direction()+"  ·  "+age+" 秒前"+spread+(hint.isEmpty()?"":"  ·  "+hint));
            }
        }
    }

    // Only the standalone public build uses owner-supplied application credentials.
    static final boolean USER_KEYS=RoadMap.EXTERNAL_ONLY&&!VehicleServices.BATTERY&&!VehicleServices.TIRE;
    static final boolean CLOUD_BATTERY=USER_KEYS||VehicleServices.BATTERY;
    static final boolean CLOUD_TIRE=USER_KEYS||VehicleServices.TIRE;
    static final boolean CLOUD_AVAILABLE=CLOUD_BATTERY||CLOUD_TIRE;
    static final String CLOUD_SETTINGS=RoadMap.EXTERNAL_ONLY&&CLOUD_AVAILABLE?"车辆与云同步":AppEdition.cloudSettings(CLOUD_BATTERY,CLOUD_TIRE);
    boolean zeehoBound(){return !secret("zeeho.vin").isEmpty();}
    boolean cloudConfigured(){
        return CLOUD_AVAILABLE&&zeehoBound()&&!secret("zeeho.token").isEmpty()
                &&(!USER_KEYS||secrets.zeehoKeys(secret("zeeho.vin"))!=null);
    }

    private String secret(String key){
        String value=secrets.get(key);
        if(value!=null)return value;
        String legacy=a.prefs.getString(key,"");
        return SecretStore.isProtected(legacy)?"":legacy;
    }

    private void maybeAutoCloud(){
        long now=SystemClock.elapsedRealtime();
        if(cloudBusy||!RidePolicy.poll(foreground,a.visible,a.casting(),imports.autoEnabled()))return;
        if(!imports.zeehoPrimary()){imports.pollPrimary(now);return;}
        if(!CLOUD_BATTERY||!refresh.due(now)||!imports.zeehoConfigured())return;
        syncCloudBattery(false);
    }

    void zeehoSettingsChanged(boolean saved){
        cloudGen++;cloudBusy=false;refresh.reset();cloudMessage="";
        imports.resetZeeho(saved);
        if(saved&&imports.zeehoConfigured())syncCloudBattery(true);
        update();
    }
    boolean syncingZeeho(){return cloudBusy||tires.syncing();}
    void syncCloudBattery(boolean manual){
        if(cloudBusy||!CLOUD_AVAILABLE)return;
        String token=secret("zeeho.token");
        String vin=secret("zeeho.vin");
        ZeehoCloud.Keys keys=USER_KEYS?secrets.zeehoKeys(vin):null;
        if(token.isEmpty()||vin.isEmpty()||USER_KEYS&&keys==null){
            refresh.complete(SystemClock.elapsedRealtime(),false,false,true);
            cloudMessage="请先配置极核车辆";
            if(manual)openCloudSettings();
            return;
        }
        if(manual&&CLOUD_TIRE)tires.sync(token,vin);
        if(!CLOUD_BATTERY)return;
        cloudBusy=true;
        cloudMessage="正在同步…";
        final int ticket=++cloudGen;
        imports.zeehoStarted();
        cloudIo.execute(()->{
            ZeehoBatteryClient.Reading r;
            try{
                r=USER_KEYS?ZeehoBatteryClient.read(ZeehoCloud.direct(token,keys,()->ticket==cloudGen),vin,manual)
                        :VehicleServices.battery(token,vin,manual);
                if(r==null)throw new IllegalStateException();
            }catch(Exception e){
                r=ZeehoBatteryClient.Reading.fail("同步异常："+e.getClass().getSimpleName());
            }
            final ZeehoBatteryClient.Reading result=r;
            a.timer.post(()->{
                if(ticket!=cloudGen)return;
                cloudBusy=false;
                refresh.complete(SystemClock.elapsedRealtime(),result.ok&&(result.soc!=null||result.voltage!=null),
                        Integer.valueOf(1).equals(result.chargeState),result.auth);
                if(result.profile!=null)imports.zeehoProfile(result.profile);
                if(result.auth){
                    cloudMessage="登录已过期，请在云端设置更新 token";
                }else if(result.ok&&(result.soc!=null||result.voltage!=null)){
                    int soc=result.soc==null?-1:result.soc;
                    AntStatus cloudSample=AntStatus.cloud(SystemClock.elapsedRealtime(),result.voltage,
                        result.current,result.power,soc,result.tempC==null?null:result.tempC.intValue(),
                        result.chargeState);
                    cloudMessage=result.message==null?"":result.message;
                    imports.zeehoReading(cloudSample,result.rangeKm,result.chargeState);
                }else{
                    cloudMessage=result.message==null?"云端电量读取失败":result.message;
                }
                imports.zeehoFinished(cloudMessage);
                update();
            });
        });
    }

    void zeehoImported(String sensor){
        tires.zeehoImported(sensor);
    }
    void openCloudSettings(){
        if(a.roadMap.driving())return;
        tires.showCloudSettingsDialog();
    }
}
