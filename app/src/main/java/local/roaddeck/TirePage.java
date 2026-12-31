package local.roaddeck;
import android.content.DialogInterface;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class TirePage {
    private final Main a;
    private final VehicleCenter center;
    private final TireLog log;
    private final SecretStore secrets;
    private static final String KEY="vehicle.tires.manual.1";
    private static final String K_TOKEN="zeeho.token";
    private static final String K_VIN="zeeho.vin";
    private static final String K_SENSOR="zeeho.sensor";
    private static final String K_LAST="zeeho.last";
    private static final long CLOUD_INTERVAL=20*60000L;
    private TextView heading,front,rear,note;
    private boolean lastBusy,refreshStrip;
    private PressFeedback.StatusColor frontColor,rearColor,noteColor;
    private void warning(boolean f,boolean r){
        frontColor.set(f?0xffff927d:Main.WHITE);
        rearColor.set(r?0xffff927d:Main.WHITE);
        noteColor.set(f||r?0xffff927d:Main.SOFT);
    }
    private boolean history,weekly;
    private LinearLayout parent;
    private DriveDialog modal;
    private long lastPrune;
    // ZEEHO 云端只读快照（token/VIN 使用 Android Keystore 加密保存在本机，不写日志）。
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private volatile int cloudGen;
    private boolean cloudBusy;
    private long lastAttempt;
    private TireLog.Sample cloudSample;
    private String cloudMsg="";
    TirePage(VehicleCenter center){
        this.center=center;a=center.a;
        secrets=new SecretStore(a);
        lastPrune=System.currentTimeMillis();
        log=TireLog.load(a.prefs.getString(KEY,""),lastPrune);
        if(a.prefs.contains(KEY))persist();
        migrateSecret(K_TOKEN);
        migrateSecret(K_VIN);
        if(VehicleCenter.CLOUD_TIRE)loadCloudLast();
    }

    private void migrateSecret(String key){
        String legacy=a.prefs.getString(key,"");
        if(legacy.isEmpty()||SecretStore.isProtected(legacy))return;
        try{
            secrets.put(key,legacy);
            a.prefs.edit().remove(key).apply();
        }catch(Exception ignored){
            // 密钥库暂不可用时保留旧值，下次启动再迁移。
        }
    }

    private String secret(String key){
        String value=secrets.get(key);
        if(value!=null)return value;
        String legacy=a.prefs.getString(key,"");
        return SecretStore.isProtected(legacy)?"":legacy;
    }
    private void persist(){a.prefs.edit().putString(KEY,log.encode()).apply();}
    private TextView btn(String caption,boolean hot,Runnable action){
        TextView v=a.button(caption,hot?Main.MINT:0x18ffffff,hot?Main.INK:Main.WHITE,t->action.run());
        v.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,2);
        return v;
    }
    private LinearLayout strip;
    private TextView frontValue,rearValue,more;
    private PressFeedback.StatusColor frontTint,rearTint;
    private DriveDialog details;
    void clearView(){
        strip=null;frontValue=rearValue=more=null;frontTint=rearTint=null;
        if(modal!=null){modal.dismiss();modal=null;}
        if(details!=null){details.dismiss();details=null;}
        clearDetails();
    }
    private void clearDetails(){
        parent=null;heading=front=rear=note=null;frontColor=rearColor=noteColor=null;history=false;
    }
    void destroy(){cloudGen++;io.shutdownNow();}
    String frontText,rearText,frontTempText,rearTempText;
    boolean manualLabel;
    private TireLog.Sample shown;
    void castReadings(CastPage p){
        if(strip==null||strip.getVisibility()!=View.VISIBLE)return;
        p.items.add("前轮胎压",CastViews.text(frontValue),false);
        p.items.add("后轮胎压",CastViews.text(rearValue),false);
    }
    void attach(LinearLayout card){
        strip=a.box(true,0,0);
        a.skins.background(strip,0x12ffffff,0x20ffffff,14);
        card.addView(strip,new LinearLayout.LayoutParams(-1,a.dp(40)));
        frontValue=pressureCell("前轮胎压");
        rearValue=pressureCell("后轮胎压");
        frontTint=new PressFeedback.StatusColor(frontValue,Main.WHITE);
        rearTint=new PressFeedback.StatusColor(rearValue,Main.WHITE);
        more=a.label("详情 ›",13,Main.MINT);
        strip.addView(more,new LinearLayout.LayoutParams(a.dp(54),-1));
        strip.setFocusable(true);strip.setForeground(PressFeedback.newLayer());
        strip.setOnClickListener(v->openDetails());
        strip.setVisibility(View.GONE);
    }
    private TextView pressureCell(String title){
        LinearLayout pair=a.box(true,0,0);
        strip.addView(pair,new LinearLayout.LayoutParams(0,-1,1));
        TextView name=a.label(title,13,Main.SOFT);
        TextView value=a.label("—",16,Main.WHITE);a.skins.font(value,1);
        pair.addView(name,new LinearLayout.LayoutParams(0,-1,1));
        pair.addView(value,new LinearLayout.LayoutParams(0,-1,1.1f));
        return value;
    }
    void showForZeeho(boolean show){
        if(strip==null||show==(strip.getVisibility()==View.VISIBLE))return;
        refreshStrip=show;
        strip.setVisibility(show?View.VISIBLE:View.GONE);
        update();
    }
    private void openDetails(){
        if(a.screen!=12||!a.visible||a.roadMap.driving()||details!=null)return;
        LinearLayout wrap=a.box(false,0,0);
        parent=a.box(false,0,0);
        wrap.addView(parent,new LinearLayout.LayoutParams(-1,a.dp(184)));
        history=false;draw();
        DriveDialog dialog=new DriveDialog.Builder(a).setTitle("极核 · 胎压详情").setView(wrap)
                .setNegativeButton("关闭",null).create();
        details=dialog;
        dialog.setOnDismissListener(d->{if(details==dialog){details=null;clearDetails();}});
        dialog.show();
    }
    private TextView wheel(LinearLayout row,String title){
        LinearLayout tile=a.box(false,0x15ffffff,1);a.add(row,tile,1,0);
        TextView name=a.label(title,14,Main.MINT);a.add(tile,name,0,21);
        TextView value=a.label("—",20,Main.WHITE);a.skins.font(value,1);a.add(tile,value,1,0);
        return value;
    }
    private void draw(){
        if(parent==null)return;
        heading=front=rear=note=null;frontColor=rearColor=noteColor=null;
        parent.removeAllViews();
        LinearLayout tools=a.box(true,0,0);
        long now=System.currentTimeMillis();
        if(!history){
            heading=a.label("",14,Main.SOFT);a.add(parent,heading,0,23);
            LinearLayout wheels=a.box(true,0,0);a.add(parent,wheels,1,0);
            front=wheel(wheels,"前轮");rear=wheel(wheels,"后轮");
            note=a.label("",13,Main.SOFT);a.add(parent,note,0,19);
            frontColor=new PressFeedback.StatusColor(front,Main.WHITE);
            rearColor=new PressFeedback.StatusColor(rear,Main.WHITE);
            noteColor=new PressFeedback.StatusColor(note,Main.SOFT);
            a.add(tools,btn("记录胎压",true,this::enter),1,0);
            a.add(tools,btn("历史记录",false,()->{history=true;draw();}),1,0);
            boolean show=a.prefs.getBoolean("vehicle.tire.show",true);
            a.add(tools,btn(show?"仪表显示 · 开":"仪表显示 · 关",false,()->{
                a.prefs.edit().putBoolean("vehicle.tire.show",!show).apply();draw();
            }),1,0);
        }else{
            List<TireLog.Sample> values=log.history(now,weekly?TireLog.WEEK:TireLog.DAY);
            if(values.isEmpty())a.add(parent,a.label("所选时段没有手动记录",16,Main.SOFT),1,0);
            else{
                ScrollView scroll=new ScrollView(a);a.add(parent,scroll,1,0);
                LinearLayout list=a.box(false,0,0);scroll.addView(list);
                for(TireLog.Sample x:values){
                    LinearLayout line=a.box(true,0x10ffffff,1);
                    list.addView(line,new LinearLayout.LayoutParams(-1,a.dp(50)));
                    a.add(line,a.label(x.stamp(),14,Main.MINT),1,0);
                    a.add(line,a.label("前 "+x.values(true),14,Main.WHITE),1.3f,0);
                    a.add(line,a.label("后 "+x.values(false),14,Main.WHITE),1.3f,0);
                    a.add(line,btn("删除",false,()->remove(x)),0,58);
                }
            }
            a.add(tools,btn("‹  胎压",false,()->{history=false;draw();}),1,0);
            a.add(tools,btn("24 小时",!weekly,()->{weekly=false;draw();}),1,0);
            a.add(tools,btn("7 天",weekly,()->{weekly=true;draw();}),1,0);
        }
        a.add(parent,tools,0,44);
        update();
    }
    private void remove(TireLog.Sample x){
        modal=new DriveDialog.Builder(a).setTitle("删除胎压记录？").setMessage(x.stamp()+" · 仅删除AWAKEN本机记录，不更改车辆。")
            .setNegativeButton("取消",null).setPositiveButton("删除",(d,i)->{log.remove(x.at);persist();draw();}).show();
    }
    private EditText field(LinearLayout row,String hint,boolean temp){
        EditText t=new EditText(a);t.setTextSize(15);t.setTextColor(Main.WHITE);t.setHintTextColor(Main.SOFT);
        t.setSaveEnabled(false);t.setSingleLine();t.setHint(hint);t.setContentDescription(hint);
        t.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|(temp?InputType.TYPE_NUMBER_FLAG_SIGNED:0));
        t.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI|android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        t.setPadding(a.dp(9),0,a.dp(5),0);t.setBackgroundTintList(null);a.paint(t,0x19ffffff,12);
        a.add(row,t,1,0);return t;
    }
    private void enter(){
        if(a.screen!=12||!a.visible||a.roadMap.driving())return;
        LinearLayout form=a.box(false,0,0);
        LinearLayout one=a.box(true,0,0),two=a.box(true,0,0),time=a.box(true,0,0);
        a.add(form,one,0,48);a.add(form,two,0,48);a.add(form,time,0,48);
        EditText f=field(one,"前轮胎压 · bar",false),ft=field(one,"前轮胎温 · °C（选填）",true);
        EditText r=field(two,"后轮胎压 · bar",false),rt=field(two,"后轮胎温 · °C（选填）",true);
        a.add(time,a.label("实际测量时间",14,Main.SOFT),0,110);
        EditText stamp=field(time,"yyyy-MM-dd HH:mm",false);
        stamp.setInputType(InputType.TYPE_CLASS_DATETIME);
        stamp.setText(TireLog.timestamp(System.currentTimeMillis()));
        stamp.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI|android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        DriveDialog d=new DriveDialog.Builder(a).setTitle("极核 · 手动记录").setView(form)
            .setNegativeButton("取消",null).setPositiveButton("保存到本机",null).create();
        modal=d;
        d.setOnShowListener(x->d.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                long now=System.currentTimeMillis();
                TireLog.Sample entry=TireLog.parse(stamp.getText().toString(),f.getText().toString(),r.getText().toString(),
                    ft.getText().toString(),rt.getText().toString(),now);
                for(TireLog.Sample old:log.history(now,TireLog.WEEK))if(old.at==entry.at){
                    a.tell("该分钟已有记录，请先删除旧记录或更正时间");return;
                }
                log.put(entry,now);persist();d.dismiss();draw();
            }catch(IllegalArgumentException invalid){a.tell(invalid.getMessage());}
        }));
        d.show();
    }

    TireLog.Sample recentCloud(long now){
        return cloudSample!=null&&cloudSample.recent(now)?cloudSample:null;
    }
    void update(){
        long now=System.currentTimeMillis();
        if(now-lastPrune>60000){lastPrune=now;if(log.prune(now))persist();}
        boolean onCard=strip!=null&&strip.getVisibility()==View.VISIBLE&&a.screen==12;
        boolean dashboard=a.screen==0&&center.showTires();
        if(center.foreground&&(a.visible&&(onCard||dashboard)
                ||a.casting()&&center.imports.zeehoPrimary()&&center.imports.autoEnabled()))maybeAutoSync(now);
        // Secondary Lightwing pages keep the pressure strip visible. Reuse fresh
        // readings without triggering any additional cloud requests on page changes.
        boolean stripVisible=a.wingPage&&center.showTires();
        TireLog.Sample current=onCard||dashboard||stripVisible?TireLog.choose(cloudSample,log.latest(now),now):null;
        boolean cloud=current!=null&&current==cloudSample;
        boolean changed=current!=shown;
        if(changed){
            shown=current;manualLabel=current!=null&&!cloud;
            frontText=current==null?null:cloud?fmt1(current.front):TireLog.fmt(current.front);
            rearText=current==null?null:cloud?fmt1(current.rear):TireLog.fmt(current.rear);
            frontTempText=current==null?null:fmtTemp(current.frontC);
            rearTempText=current==null?null:fmtTemp(current.rearC);
        }
        if(!onCard)return;
        Double cf=cloud?current.front:null,cr=cloud?current.rear:null;
        boolean lowFront=center.assistant.lowTire(true,cf),lowRear=center.assistant.lowTire(false,cr);
        if(changed||refreshStrip||lastBusy!=cloudBusy){
            refreshStrip=false;
            lastBusy=cloudBusy;
            String f=pressureText(frontText),r=pressureText(rearText);
            PressFeedback.text(frontValue,f);PressFeedback.text(rearValue,r);
            frontTint.set(lowFront?0xffff927d:Main.WHITE);
            rearTint.set(lowRear?0xffff927d:Main.WHITE);
            String hint=lowFront||lowRear?"偏低":cloudBusy?"同步中":manualLabel?"手录":"详情";
            PressFeedback.text(more,hint+" ›");
            strip.setContentDescription("极核胎压详情，前轮胎压 "+f+"，后轮胎压 "+r+"，"+hint);
        }
        if(parent==null||history||heading==null)return;
        if(cloud){
            PressFeedback.text(heading,"极核云端  ·  "+syncAgo(current.at,now)+"  ·  "+sensorLabel());
            PressFeedback.text(front,wheelText(cf,current.frontC));
            PressFeedback.text(rear,wheelText(cr,current.rearC));
            warning(lowFront,lowRear);
            PressFeedback.text(note,lowFront||lowRear?"⚠ 云端报告胎压偏低，请检查轮胎":
                    !cloudMsg.isEmpty()?cloudMsg:cf==null||cr==null?"仅收到单轮胎压，另一轮未上报":"极核云端只读  ·  手动记录可在历史中查看");
            return;
        }
        warning(false,false);
        PressFeedback.text(heading,manualLabel?"手动记录  ·  "+current.stamp()+"  ·  "+current.age(now):"暂无有效胎压");
        PressFeedback.text(front,manualLabel?current.values(true):"— bar    — °C");
        PressFeedback.text(rear,manualLabel?current.values(false):"— bar    — °C");
        String text=!VehicleCenter.CLOUD_TIRE?"此版本仅支持手动记录胎压":!cloudMsg.isEmpty()?cloudMsg:!center.imports.zeehoConfigured()?"尚未配置极核车辆":
                cloudSample!=null?"云端读数已过期，请同步极核车辆":"极核尚未上报胎压";
        PressFeedback.text(note,manualLabel?text+"  ·  手录值显示 30 分钟":text);
    }

    private void maybeAutoSync(long now){
        if(!VehicleCenter.CLOUD_TIRE||cloudBusy||history||now-lastAttempt<CLOUD_INTERVAL||!center.imports.zeehoConfigured())return;
        sync(secret(K_TOKEN),secret(K_VIN));
    }

    private static String pressureText(String value){return value==null||"—".equals(value)?"—":value+" bar";}

    private String sensorLabel(){
        String s=a.prefs.getString(K_SENSOR,"AUTO");
        if("INTERNAL".equals(s))return "内置传感器";
        if("EXTERNAL".equals(s))return "外置传感器";
        return "自动识别";
    }

    private static String fmt1(Double v){return v==null?"—":String.format(Locale.US,"%.1f",v);}

    private static String fmtTemp(Double v){
        if(v==null)return null;
        return String.format(Locale.US,"%.0f°C",v);
    }

    private static String wheelText(Double p,Double t){
        if(p==null)return "— bar    — °C";
        return String.format(Locale.US,"%.1f bar",p)+"    "
                +(t==null?"—":String.format(Locale.US,"%.0f °C",t));
    }

    private static String syncAgo(long then,long now){
        long m=Math.max(0,(now-then)/60000L);
        if(m<1)return "刚刚同步";
        if(m<60)return m+" 分钟前同步";
        if(m<1440)return (m/60)+" 小时前同步";
        return (m/1440)+" 天前同步";
    }

    boolean syncing(){return cloudBusy;}
    void sync(String token,String vin){
        if(!VehicleCenter.CLOUD_TIRE||cloudBusy)return;
        lastAttempt=System.currentTimeMillis();
        if(token.isEmpty()||vin.isEmpty())return;
        ZeehoCloud.Keys keys=VehicleCenter.USER_KEYS?secrets.zeehoKeys(vin):null;
        if(VehicleCenter.USER_KEYS&&keys==null)return;
        cloudBusy=true;
        cloudMsg="正在同步极核胎压…";
        center.imports.updateZeehoSyncButton();
        final int ticket=++cloudGen;
        io.execute(()->{
            ZeehoTireClient.Result r;
            try{
                String sensor=a.prefs.getString(K_SENSOR,"AUTO");
                r=VehicleCenter.USER_KEYS?ZeehoTireClient.read(ZeehoCloud.direct(token,keys,()->ticket==cloudGen),vin,sensor)
                        :VehicleServices.tires(token,vin,sensor);
                if(r==null)throw new IllegalStateException();
            }catch(Exception e){
                r=ZeehoTireClient.Result.fail("同步异常："+e.getClass().getSimpleName());
            }
            final ZeehoTireClient.Result result=r;
            a.timer.post(()->{
                if(ticket!=cloudGen)return;
                cloudBusy=false;
                lastAttempt=System.currentTimeMillis();
                if(result.auth){
                    cloudMsg="登录已过期，请在极核设置中更新";
                }else if(result.ok){
                    ZeehoTireClient.Wheel f=result.position(1),rr=result.position(2);
                    cloudSample=TireLog.cloud(lastAttempt,f==null?null:f.bar,rr==null?null:rr.bar,
                            f==null?null:f.tempC,rr==null?null:rr.tempC);
                    cloudMsg=cloudSample==null?"极核尚未上报胎压":"";
                    saveCloudLast();
                }else{
                    cloudMsg="胎压同步失败，请稍后重试";
                }
                center.imports.updateZeehoSyncButton();
                update();
            });
        });
    }

    void zeehoImported(String sensor){
        a.prefs.edit().putString(K_SENSOR,sensor).remove(K_TOKEN).remove(K_VIN).remove(K_LAST).apply();
        cloudGen++;cloudBusy=false;lastAttempt=0;
        cloudSample=null;cloudMsg="";
        center.zeehoSettingsChanged(true);
    }

    void disconnectCloud(){
        if(a.screen!=12||!a.visible||a.roadMap.driving())return;
        String current=secret(K_VIN);
        new DriveDialog.Builder(a).setTitle("关闭极核云同步？")
                .setMessage("删除这辆车在本机的云授权，保留车架号和本地骑行记录。")
                .setNegativeButton("取消",null)
                .setPositiveButton("关闭同步",(d,which)->{
                    if(a.screen!=12||!a.visible||a.roadMap.driving()||!current.equals(secret(K_VIN)))return;
                    try{secrets.saveLocalVin(current,true);}
                    catch(Exception e){a.tell("未能清除云授权");return;}
                    zeehoImported("AUTO");
                    a.tell("已关闭云同步，保留本地记录");
                }).show();
    }

    void showCloudSettingsDialog(){showCloudSettingsDialog(null);}
    void showCloudSettingsDialog(VehicleToken imported){
        if(a.screen!=12||!a.visible||a.roadMap.driving())return;
        LinearLayout form=a.box(false,0,0);
        String vin0=secret(K_VIN);
        boolean tokenSaved=secret(K_TOKEN).length()>0;
        boolean publicBuild=a.settings.publicEdition();
        boolean localOnly=publicBuild&&!VehicleCenter.CLOUD_AVAILABLE;
        boolean own=VehicleCenter.USER_KEYS;
        boolean simple=publicBuild&&!own&&!localOnly;
        boolean importing=imported!=null;
        if(importing&&!own)return;
        String initialVin=importing?imported.zeehoField("vin"):vin0;
        boolean savedKeys=own&&initialVin.equals(vin0)&&secrets.zeehoKeys(vin0)!=null;

        EditText vin=cloudField("VIN 车架号",
                InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS,initialVin);
        vin.setEnabled(!importing);
        addCloudRow(form,"车架号",vin);
        LinearLayout fields=a.box(false,0,0);
        CheckBox sync=new CheckBox(a);
        sync.setText("启用极核云同步");sync.setTextColor(Main.WHITE);
        sync.setSaveEnabled(false);sync.setFilterTouchesWhenObscured(true);
        sync.setChecked(importing||savedKeys&&tokenSaved);
        if(own)a.add(form,sync,0,44);
        form.addView(fields,new LinearLayout.LayoutParams(-1,-2));
        int hidden=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD;
        EditText id=cloudField(savedKeys?"已保存，同车可留空":"授权应用的 App ID",hidden,"");
        EditText key=cloudField(savedKeys?"已保存，同车可留空":"本人获授权的接口密钥",hidden,"");
        if(own){
            addCloudRow(fields,"应用 ID",id);
            addCloudRow(fields,"接口密钥",key);
        }
        EditText token=cloudField(importing?"使用所选文件的令牌":tokenSaved?"已保存，仅同车可留空":
                own?"本人的车辆授权令牌":publicBuild?"选填，提供令牌后同步":"登录 token（可含 Bearer）",hidden,"");
        token.setEnabled(!importing);
        if(!localOnly)addCloudRow(fields,"车辆令牌",token);

        Spinner sensor=new Spinner(a);
        ArrayAdapter<String> adapter=new ArrayAdapter<>(a,
                android.R.layout.simple_spinner_item,new String[]{"自动识别","内置 INTERNAL","外置 EXTERNAL"});
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sensor.setAdapter(adapter);
        String cur=importing?imported.zeehoField("sensor_type"):a.prefs.getString(K_SENSOR,"AUTO");
        sensor.setSelection("INTERNAL".equals(cur)?1:"EXTERNAL".equals(cur)?2:0);
        if(VehicleCenter.CLOUD_TIRE&&!simple)addCloudRow(fields,"传感器",sensor);

        DriveDialog d=new DriveDialog.Builder(a).setTitle("极核 · "+VehicleCenter.CLOUD_SETTINGS)
                .setMessage(simple?(tokenSaved?"同车可留空令牌。换车请填写新车令牌。":"只填车架号可记录本地骑行。")+
                        "填写令牌后向极核核对车辆，通过后加密保存并同步。":
                        own?(importing?"导入只采用文件中的车辆和令牌，接口授权需另填。":"只填车架号可记录本地骑行。")+
                        "开启后向极核核对车辆，再加密保存并同步电量、骑行和胎压。"+
                        (tokenSaved?"关闭后保存将清除本机云授权。":""):
                        localOnly?"仅在本机加密保存车架号，用于区分骑行记录。本版未接入极核云服务。"+
                        (tokenSaved?"更换车架号将清除旧车授权。":""):
                        VehicleCenter.CLOUD_AVAILABLE?(publicBuild&&!tokenSaved?"只填车架号可绑定本地记录。":"")+
                        "提供授权后先向极核核对车辆列表，通过后保存并同步"+AppEdition.cloud(VehicleCenter.CLOUD_BATTERY,VehicleCenter.CLOUD_TIRE)+"。":
                        "此版本只在本机绑定车辆，便于区分骑行记录。云端同步不可用。")
                .setView(form)
                .setNegativeButton("取消",null)
                .setNeutralButton("清除配置",null)
                .setPositiveButton(!VehicleCenter.CLOUD_AVAILABLE?"保存到本机":publicBuild&&!tokenSaved?"保存":"验证并保存",null).create();
        if(d.getWindow()!=null)d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        modal=d;
        int ime=android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
                |android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN
                |android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        Runnable updateForm=()->{
            boolean online=own?sync.isChecked():!localOnly;
            fields.setVisibility(online?View.VISIBLE:View.GONE);
            if(own)d.getButton(DialogInterface.BUTTON_POSITIVE).setText(online?"验证并保存":tokenSaved?"关闭并保存":"保存到本机");
            nextField(vin,online?(own?id:token):null,ime);
            nextField(id,key,ime);
            nextField(key,importing?null:token,ime);
            nextField(token,null,ime);
        };
        sync.setOnCheckedChangeListener((v,checked)->updateForm.run());
        d.setOnDismissListener(x->{
            for(EditText input:new EditText[]{vin,id,key,token})input.getText().clear();
            if(modal==d)modal=null;
        });
        d.setOnShowListener(x->{
            updateForm.run();
            d.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
                if(!v.isEnabled()||!d.acceptsInput()||!a.visible||a.roadMap.driving())return;
                String vv=VehicleInput.vin(vin.getText().toString());
                String tk=importing?imported.zeehoField("access_token"):token.getText().toString().trim();
                if(vv.isEmpty()){
                    a.tell("请填写正确 VIN（10–20 位字母或数字）");
                    return;
                }
                boolean bindOnly=own?!sync.isChecked():localOnly||publicBuild&&!tokenSaved&&tk.isEmpty();
                if(!bindOnly&&tk.isEmpty()&&(!tokenSaved||!vv.equals(vin0))){
                    a.tell(tokenSaved?"换车请重新填写授权令牌":"请填写授权令牌");return;
                }
                int sel=sensor.getSelectedItemPosition();
                String type=simple?"AUTO":sel==1?"INTERNAL":sel==2?"EXTERNAL":"AUTO";
                try{
                    if(bindOnly)secrets.saveLocalVin(vv,own);
                    else{
                        VehicleToken candidate=importing?imported.withSensor(type):VehicleToken.zeeho(vv,tk.isEmpty()?secret(K_TOKEN):tk,type);
                        if(VehicleCenter.CLOUD_AVAILABLE){
                            ZeehoCloud.Keys keys=null;
                            if(own){
                                String appId=id.getText().toString().trim(),appKey=key.getText().toString().trim();
                                keys=appId.isEmpty()&&appKey.isEmpty()&&vv.equals(vin0)?secrets.zeehoKeys(vv)
                                        :ZeehoCloud.Keys.supplied(appId,appKey);
                                if(keys==null){a.tell("请同时填写本人获授权的应用 ID 和接口密钥");return;}
                            }
                            TextView submit=d.getButton(DialogInterface.BUTTON_POSITIVE);
                            CharSequence label=submit.getText();
                            View[] inputs={submit,d.getButton(DialogInterface.BUTTON_NEUTRAL),sensor,vin,token,sync,id,key};
                            for(View input:inputs)input.setEnabled(false);
                            submit.setText("正在验证…");
                            center.imports.verifyZeeho(candidate,keys,d,()->{
                                for(View input:inputs)input.setEnabled(true);
                                vin.setEnabled(!importing);token.setEnabled(!importing);
                                submit.setText(label);
                            });
                            return;
                        }
                        secrets.saveImport(candidate);
                    }
                }catch(Exception saveError){
                    a.tell(bindOnly?"车架号加密保存失败":"配置未保存，请检查令牌格式和系统密钥库");
                    return;
                }
                token.getText().clear();
                d.dismiss();
                zeehoImported(type);
                if(bindOnly)a.tell("已绑定极核车辆，可记录本地骑行");
            });
            d.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener(v->{
                if(!d.acceptsInput()||!a.visible||a.roadMap.driving())return;
                secrets.clearZeeho();
                a.prefs.edit().remove(K_TOKEN).remove(K_VIN).remove(K_SENSOR)
                        .remove(K_LAST).apply();
                cloudGen++;cloudBusy=false;lastAttempt=0;
                cloudSample=null;cloudMsg="已清除云端配置";
                center.zeehoSettingsChanged(false);
                d.dismiss();update();
            });
        });
        d.show();
    }

    private static void nextField(EditText field,EditText next,int flags){
        int action=next==null?android.view.inputmethod.EditorInfo.IME_ACTION_DONE:android.view.inputmethod.EditorInfo.IME_ACTION_NEXT;
        field.setImeOptions(flags|action);
        field.setOnEditorActionListener((v,requested,event)->{
            if(requested!=action||next==null)return false;
            next.requestFocus();return true;
        });
    }

    private void addCloudRow(LinearLayout form,String title,View field){
        LinearLayout row=a.box(true,0,0);
        a.add(form,row,0,52);
        TextView t=a.label(title,13,Main.SOFT);
        a.add(row,t,0,72);
        a.add(row,field,1,0);
    }

    private EditText cloudField(String hint,int inputType,String initial){
        EditText t=new EditText(a);
        t.setTextSize(14);
        t.setTextColor(Main.WHITE);
        t.setHintTextColor(Main.SOFT);
        t.setSaveEnabled(false);
        t.setFilterTouchesWhenObscured(true);
        t.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        t.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        t.setSingleLine();
        t.setHint(hint);
        t.setInputType(inputType);
        if(initial!=null&&!initial.isEmpty())t.setText(initial);
        t.setPadding(a.dp(9),0,a.dp(5),0);
        t.setBackgroundTintList(null);
        a.paint(t,0x19ffffff,12);
        return t;
    }

    private void saveCloudLast(){
        if(cloudSample==null)a.prefs.edit().remove(K_LAST).apply();
        else a.prefs.edit().putString(K_LAST,cloudSample.encode()).apply();
    }

    private void loadCloudLast(){
        String s=a.prefs.getString(K_LAST,"");
        if(s==null||s.isEmpty())return;
        String[] p=s.split(",",-1);
        if(p.length!=5)return;
        try{
            cloudSample=TireLog.cloud(Long.parseLong(p[0]),parseD(p[1]),parseD(p[2]),parseD(p[3]),parseD(p[4]));
        }catch(IllegalArgumentException bad){
            cloudSample=null;
        }
    }

    private static Double parseD(String s){
        if(s==null||s.isEmpty())return null;
        double v=Double.parseDouble(s);
        return Double.isFinite(v)?v:null;
    }
}
