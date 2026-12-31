package local.roaddeck;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import android.view.*;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import static local.roaddeck.VehicleToken.*;

/** Browsing or synchronizing another vehicle never changes the dashboard selection. */
final class VehicleCloudPage {
    // Keep the chosen brand across activity recreation while the system picker is open.
    enum ImportTarget {
        ZEEHO_FILE(6503,ZEEHO), NIU_FILE(6504,NIU), NINEBOT_FILE(6505,NINEBOT);
        final int request;
        final String brand;
        ImportTarget(int request,String brand){this.request=request;this.brand=brand;}
        static ImportTarget fromRequest(int request){
            for(ImportTarget target:values())if(target.request==request)return target;
            return null;
        }
        boolean accepts(String fileBrand){return brand.equals(fileBrand);}
    }
    private static final String PRIMARY="vehicle.primary.brand";
    private final Main a;
    final RideJournal journal;
    private VehicleProfile zeehoInfo=new VehicleProfile();
    private final VehicleCenter center;
    private final SecretStore secrets;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private boolean busy,closed,live,configured,cloudReady;
    private static final class Fleet {
        final String brand;
        final ImportTarget target;
        final String autoPreference;
        List<NiuClient.Bike> bikes=Collections.emptyList();
        NiuClient.Bike current;
        BatteryReadout reading;
        TextView view,sync,settings;
        String message="";
        Fleet(ImportTarget target){this.target=target;brand=target.brand;autoPreference="vehicle.auto."+brand;}
        void reset(String hint){bikes=Collections.emptyList();current=null;reading=null;message=hint;}
        void show(NiuClient.Bike bike,long at){
            current=bike;
            reading=new BatteryReadout(bike.percent==null?-1:bike.percent,bike.km,bike.charging,at);
        }
    }
    private final Fleet zeeho=new Fleet(ImportTarget.ZEEHO_FILE),niuFleet=new Fleet(ImportTarget.NIU_FILE),
            nineFleet=new Fleet(ImportTarget.NINEBOT_FILE);
    private final Fleet[] fleets={zeeho,niuFleet,nineFleet};
    private Fleet active,primary;
    private String primaryId="";
    private BatteryReadout selected;
    private final CloudRefresh refresh=new CloudRefresh();
    private boolean polling;
    private int revision;
    private TextView automatic;
    private String autoKey(){return primary.autoPreference;}
    boolean autoEnabled(){
        return primary!=null&&(primary!=zeeho||canRefreshBattery())&&a.prefs.getBoolean(autoKey(),primary==zeeho);
    }
    private void toggleAuto(){
        if(primary==null||primary!=active||active.current!=null&&!isPrimary(active))return;
        boolean on=!autoEnabled();
        a.prefs.edit().putBoolean(autoKey(),on).apply();
        revision++;
        a.tell(on?"主车前台和投屏自动刷新已开，通常 15 分钟一次，充电时 3 分钟一次":"已关闭主车电量自动刷新");
        render();center.update();
    }
    // Never navigate, switch bikes, dismiss a dialog or change a recording on an automatic poll.
    void pollPrimary(long now){
        if(closed||busy||polling||primary==null||primary==zeeho||primaryId.isEmpty()||!refresh.due(now))return;
        Fleet fleet=primary;
        String id=primaryId;
        int ticket=revision;
        polling=true;
        worker.execute(()->{
            NiuClient.Snapshot found=null;
            String error="未找到主车，请手动同步";
            boolean pause=false;
            try{
                VehicleToken token=secrets.loadImport(fleet.brand);
                if(token==null)throw new java.io.IOException();
                NinebotClient client=fleet==nineFleet?NinebotClient.connect(token):null;
                NiuClient.Result result=client==null?NiuClient.fetch(token):client.fetch();
                if(result.bikes.isEmpty())error=result.message;
                for(NiuClient.Bike bike:result.bikes){
                    if(!id.equalsIgnoreCase(bike.sn))continue;
                    found=client==null?NiuClient.details(token,bike):client.details(bike,false);
                    error=found.warning;
                    break;
                }
                pause=client==null?NiuClient.rejectReading(error):NinebotClient.rejectReading(error);
            }catch(Exception bad){error="自动刷新失败，请检查网络或凭证";}
            final NiuClient.Snapshot result=found;
            final boolean blocked=pause;
            final String hint=error;
            a.timer.post(()->{
                polling=false;
                if(closed||ticket!=revision||busy||primary!=fleet||!id.equals(primaryId)||!autoEnabled())return;
                long at=SystemClock.elapsedRealtime();
                NiuClient.Bike bike=result==null?null:result.bike;
                boolean ok=!blocked&&bike!=null&&id.equalsIgnoreCase(bike.sn)&&bike.percent!=null;
                refresh.complete(at,ok,ok&&"充电中".equals(bike.charging),blocked);
                boolean showing=fleet.current==null||isPrimary(fleet);
                if(ok){
                    selected=new BatteryReadout(bike.percent,bike.km,bike.charging,at);
                    remember(fleet,bike,at);
                    if(showing){
                        if(fleet.current!=null&&bike.profile.historyAllowed&&bike.profile.rides.isEmpty())bike.profile.rides=fleet.current.profile.rides;
                        fleet.show(bike,at);
                        fleet.message=stamp()+" 自动同步 · "+label(fleet.brand)+"云端";
                    }
                }else if(showing)fleet.message=hint.isEmpty()?"本次未上报电量":hint;
                if(showing&&active==fleet)render();
                center.update();
            });
        });
    }
    private TextView title,level,range,charging,note,choose,details,assign,summary;
    private long lastMinute=-1,lastPrimaryMinute=-1;

    VehicleCloudPage(VehicleCenter center,SecretStore secrets){
        this.center=center;a=center.a;this.secrets=secrets;
        journal=new RideJournal(a,secrets);
        configured=center.zeehoBound();
        cloudReady=center.cloudConfigured();
        String choice=a.prefs.getString(PRIMARY,ZEEHO);
        for(Fleet fleet:fleets)if(fleet.brand.equals(choice))primary=fleet;
        if(primary!=null&&primary!=zeeho)restore();
        active=primary==null?zeeho:primary;
    }
    private String rideKey;
    String rideKey(){
        if(primary==null||primary==zeeho&&!configured)return "";
        if(rideKey==null||rideKey.isEmpty())rideKey=RideFiles.vehicle(primary.brand,primary==zeeho?secrets.get("zeeho.vin"):primaryId);
        return rideKey;
    }
    String rideBrand(){return primary==null?"":primary.brand;}
    String rideLabel(){return primary==null||primary==zeeho&&!configured?"未选择主车":label(primary.brand);}
    boolean zeehoPrimary(){return primary==zeeho;}
    void focusPrimary(){if(!busy&&primary!=null&&!journal.recording())active=primary;}
    private void browse(Fleet fleet){
        if(active!=fleet&&!journal.automatic())journal.finish();
        active=fleet;
    }
    boolean zeehoConfigured(){return cloudReady;}
    private boolean canRefreshBattery(){return VehicleCenter.CLOUD_BATTERY&&cloudReady;}
    void updateZeehoSyncButton(){
        if(closed||zeeho.sync==null)return;
        if(!VehicleCenter.CLOUD_AVAILABLE){
            zeeho.sync.setText("未提供云同步");enable(zeeho.sync,false);return;
        }
        boolean syncing=center.syncingZeeho();
        if(a.settings.publicEdition()&&!cloudReady&&!syncing){
            zeeho.sync.setText(configured?"开启极核同步":"绑定极核");
            enable(zeeho.sync,true);return;
        }
        zeeho.sync.setText(syncing?"同步中…":"同步极核车辆");
        enable(zeeho.sync,cloudReady&&!syncing);
    }
    double primaryOdometer(){
        if(primary==null||!isPrimary(primary))return Double.NaN;
        VehicleProfile p=primary==zeeho?(configured?zeehoInfo:null):primary.current.profile;
        return p==null?Double.NaN:p.odometerKm;
    }
    BatteryReadout primaryReading(){return zeehoPrimary()?zeeho.reading:selected;}
    private boolean isPrimary(Fleet fleet){
        return fleet==primary&&(fleet==zeeho||fleet.current!=null&&
                BatteryReadout.matches(primary.brand,primaryId,fleet.brand,fleet.current.sn));
    }
    void resetZeeho(boolean saved){
        rideKey=null;journal.finish();zeehoInfo=new VehicleProfile();
        configured=saved;
        cloudReady=saved&&center.cloudConfigured();
        zeeho.reset("");
        if(!saved&&zeehoPrimary())forgetPrimary();
        if(saved)active=zeeho;
        render();
    }
    void zeehoStarted(){zeeho.message="正在同步极核车辆…";render();}
    void zeehoProfile(VehicleProfile profile){zeehoInfo=profile;}
    void zeehoReading(AntStatus sample,Double km,Integer state){
        zeeho.show(new NiuClient.Bike("极核","",sample.percent<0?null:sample.percent,km,
                BatteryReadout.charging(state),zeehoInfo),sample.time);
    }
    void zeehoFinished(String message){
        zeeho.message=message.isEmpty()?stamp()+" 同步 · 云端最后上报":message;
        render();
    }
    private static String stamp(){return new SimpleDateFormat("HH:mm",Locale.ROOT).format(new Date());}
    private void restore(){
        try{
            if(!secrets.imported(primary.brand))throw new java.io.IOException();
            org.json.JSONObject json=new org.json.JSONObject(secrets.get(SecretStore.primarySlot(primary.brand)));
            primaryId=json.getString("sn");
            long age=System.currentTimeMillis()-json.getLong("at");
            if(age<0||age>=AntStatus.CLOUD_TTL){
                primary.current=new NiuClient.Bike(json.getString("name"),primaryId,null,null,"—");
                primary.message="主车数据已过期，请同步"+label(primary.brand)+"车辆";return;
            }
            NiuClient.Bike bike=new NiuClient.Bike(json.getString("name"),primaryId,json.getInt("soc"),
                    json.isNull("km")?null:json.getDouble("km"),json.getString("charging"));
            primary.show(bike,SystemClock.elapsedRealtime()-age);
            selected=primary.reading;
            refresh.complete(selected.time,true,"充电中".equals(selected.last),false);
            primary.message="上次同步 · "+new SimpleDateFormat("HH:mm",Locale.ROOT).format(new Date(json.getLong("at")));
        }catch(Exception ignored){primary=null;primaryId="";}
    }
    private void remember(Fleet fleet){
        refresh.complete(fleet.reading.time,true,"充电中".equals(fleet.reading.last),false);
        remember(fleet,fleet.current,fleet.reading.time);
    }
    private void remember(Fleet fleet,NiuClient.Bike bike,long sampleTime){
        long at=System.currentTimeMillis()-(SystemClock.elapsedRealtime()-sampleTime);
        worker.execute(()->{
            try{
                org.json.JSONObject json=new org.json.JSONObject().put("sn",bike.sn).put("name",bike.name)
                        .put("at",at).put("soc",bike.percent).put("km",bike.km).put("charging",bike.charging);
                secrets.put(SecretStore.primarySlot(fleet.brand),json.toString());
                a.prefs.edit().putString(PRIMARY,fleet.brand).apply();
            }catch(Exception ignored){a.timer.post(()->{if(!closed)a.tell("主车仅本次生效，无法加密保存");});}
        });
    }
    private void forgetPrimary(){
        revision++;refresh.reset();
        rideKey=null;journal.finish();
        primary=null;primaryId="";selected=null;
        a.prefs.edit().putString(PRIMARY,"").apply();
    }
    private void assign(){
        rideKey=null;
        revision++;refresh.reset();
        journal.finish();
        if(active==zeeho){
            if(!configured)return;
            primary=zeeho;primaryId="";selected=null;
            worker.execute(()->a.prefs.edit().putString(PRIMARY,ZEEHO).apply());
        }else{
            if(!selectable(active))return;
            primary=active;primaryId=active.current.sn;selected=active.reading;
            remember(active);
        }
        if((active!=zeeho||canRefreshBattery())&&!a.prefs.contains(autoKey()))a.prefs.edit().putBoolean(autoKey(),true).apply();
        a.tell(label(primary.brand)+"已设为主车，保护板实时优先"+(autoEnabled()?"，前台和投屏自动刷新已开":""));
        render();center.update();
    }
    private boolean selectable(Fleet fleet){
        if(fleet==zeeho)return configured;
        return fleet.current!=null&&!fleet.current.sn.isEmpty()&&fleet.current.percent!=null&&
                BatteryReadout.choose(null,fleet.reading,SystemClock.elapsedRealtime())!=BatteryReadout.EMPTY;
    }
    void tick(boolean hasLive){
        long now=SystemClock.elapsedRealtime();
        long minute=active.reading==null?-1:(now-active.reading.time)/60000L;
        if(details!=null)PressFeedback.text(details,journal.recording()?"记录中 · 详情":"车辆详情");
        BatteryReadout sample=primaryReading();
        long primaryMinute=sample==null?-1:(now-sample.time)/60000L;
        if(live!=hasLive||lastMinute!=minute||lastPrimaryMinute!=primaryMinute){
            lastPrimaryMinute=primaryMinute;
            live=hasLive;lastMinute=minute;render();
        }
    }
    void destroy(){closed=true;closeAccount();journal.close();worker.shutdown();}
    private SettingsStyle ui;
    private TextView button(String text,boolean primary,Runnable task){
        return ui.action(text,primary,()->{if(!closed&&!busy&&!a.roadMap.driving())task.run();});
    }
    private TextView metric(LinearLayout row,String name){
        LinearLayout col=a.box(false,0,0);
        ui.surface(col,ui.wash,0,13);
        a.add(row,col,1,0);
        col.addView(a.label(name,13,Main.SOFT),new LinearLayout.LayoutParams(-1,0,.8f));
        TextView value=a.label("—",24,Main.WHITE);
        a.skins.font(value,1);
        col.addView(value,new LinearLayout.LayoutParams(-1,0,1.25f));
        return value;
    }
    private final VehicleLogin.Provider provider=VehicleServices.login();
    boolean directLogin(){return provider.available();}
    private DriveDialog accountDialog;
    private long nextCodeAt;
    private Fleet signingIn;
    private int accountGeneration;
    void closeAccount(){
        accountGeneration++;
        if(accountDialog!=null){accountDialog.dismiss();accountDialog=null;}
    }
    private void account(Fleet fleet){
        browse(fleet);render();
        String name=label(fleet.brand);
        Map<String,Runnable> actions=new LinkedHashMap<>();
        if(fleet==zeeho){
            if(!a.settings.publicEdition()&&VehicleCenter.CLOUD_AVAILABLE&&provider instanceof VehicleLogin.ZeehoPhone)
                actions.put("手机号登录",()->login(fleet,true));
            if(VehicleCenter.CLOUD_AVAILABLE||configured||a.settings.publicEdition())
                actions.put(VehicleCenter.CLOUD_SETTINGS,center::openCloudSettings);
            if(cloudReady&&a.settings.publicEdition()&&!VehicleCenter.USER_KEYS)
                actions.put("关闭云同步",center.tires::disconnectCloud);
        }
        else if(provider.available()){
            actions.put(a.settings.publicEdition()?"账号密码登录":"密码登录",()->login(fleet,false));
            if(fleet==nineFleet&&!a.settings.publicEdition())actions.put("短信验证码登录",()->login(fleet,true));
        }
        if(fleet!=zeeho&&a.settings.publicEdition())actions.put("手填授权信息",()->manual(fleet));
        actions.put("导入"+name+" JSON",()->pick(fleet.target));
        if(fleet!=zeeho&&secrets.imported(fleet.brand))
            actions.put("清除本机凭证",()->confirmClear(fleet.brand));
        String[] choices=actions.keySet().toArray(new String[0]);
        new DriveDialog.Builder(a).setTitle(name+(fleet==zeeho?"设置":"账号"))
                .setItems(choices,(d,i)->{
                    if(closed||busy||!a.visible||a.roadMap.driving())return;
                    actions.get(choices[i]).run();
                }).setNegativeButton("取消",null).show();
    }
    private static final int PRIVATE_IME=android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
            |android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN
            |android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
    private EditText loginField(String hint,int type){
        EditText field=new EditText(a);
        field.setSingleLine();field.setSaveEnabled(false);field.setInputType(type);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setFilterTouchesWhenObscured(true);
        field.setHint(hint);field.setTextSize(16);
        field.setTextColor(a.skins.colors.tint(Main.WHITE));
        field.setHintTextColor(a.skins.colors.muted);
        field.setPadding(a.dp(12),0,a.dp(12),0);
        field.setBackgroundTintList(null);a.paint(field,0x18ffffff,15);
        return field;
    }
    private void manual(Fleet fleet){
        if(accountDialog!=null||closed||busy||!a.visible||a.roadMap.driving())return;
        boolean nine=fleet==nineFleet;
        LinearLayout form=a.box(false,0,0);
        String[] hints=nine?new String[]{"授权令牌（access_token）","用户 ID（uid）","设备 ID（device_id）"}:
                new String[]{"授权令牌（token）"};
        EditText[] fields=new EditText[hints.length];
        for(int i=0;i<fields.length;i++){
            fields[i]=loginField(hints[i],InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
            a.add(form,fields[i],0,52);
        }
        String name=label(fleet.brand);
        String replace=secrets.imported(fleet.brand)?"读取车辆成功后会替换旧凭证。":"";
        DriveDialog d=new DriveDialog.Builder(a).setTitle(name+" · 手填授权信息")
                .setMessage("请使用本人获授权的"+name+"资料，勿填密码或验证码。仅向"+name+"查询车辆，在本机加密保存。"+replace)
                .setView(form).setNegativeButton("取消",null).setPositiveButton("验证并保存",null).create();
        accountDialog=d;
        d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        TextView submit=d.getButton(DriveDialog.BUTTON_POSITIVE);
        for(int i=0;i<fields.length;i++){
            final int next=i+1;
            fields[i].setImeOptions(PRIVATE_IME|(next<fields.length?EditorInfo.IME_ACTION_NEXT:EditorInfo.IME_ACTION_DONE));
            fields[i].setOnEditorActionListener((v,action,event)->{
                if(action!=EditorInfo.IME_ACTION_NEXT&&action!=EditorInfo.IME_ACTION_DONE)return false;
                if(next<fields.length)fields[next].requestFocus();else submit.performClick();
                return true;
            });
        }
        submit.setOnClickListener(v->{
            if(!d.acceptsInput()||closed||busy||!a.visible||a.roadMap.driving())return;
            VehicleToken token;
            try{
                token=VehicleToken.manual(fleet.brand,fields[0].getText().toString(),
                        nine?fields[1].getText().toString().trim():"",nine?fields[2].getText().toString().trim():"");
            }catch(Exception bad){
                a.tell(nine?"请核对授权令牌、用户 ID 和设备 ID":"请核对授权令牌");return;
            }
            d.dismiss();
            busy=true;signingIn=fleet;render();
            worker.execute(()->verifyAccount(fleet,token));
        });
        d.setOnDismissListener(x->{
            for(EditText field:fields)field.getText().clear();
            if(accountDialog==d)accountDialog=null;
        });
        d.show();
    }
    private void verifyAccount(Fleet fleet,VehicleToken token){
        NiuClient.Result verified;
        try{verified=fleet==nineFleet?NinebotClient.connect(token).fetch():NiuClient.fetch(token);}
        catch(Exception error){done(()->a.tell("验证失败，未保存。请稍后重试"));return;}
        if(verified.bikes.isEmpty()){
            done(()->a.tell("未读取到车辆，未保存。请检查网络、账号绑定和授权信息"));return;
        }
        try{secrets.saveImport(token);}
        catch(Exception e){done(()->a.tell("本机加密保存失败"));return;}
        done(()->saved(fleet,true,verified));
    }
    private void chooseZeeho(ZeehoAccount.Selection selection,int generation){
        if(generation!=accountGeneration||closed||!a.visible||a.screen!=12||a.roadMap.driving())return;
        if(!selection.fleet.error.isEmpty()){a.tell(selection.fleet.error+"，未保存");return;}
        String[] labels=new String[selection.fleet.size()];
        for(int i=0;i<labels.length;i++){
            String id=selection.fleet.vehicle(i);
            labels[i]="车辆 "+(i+1)+" · 尾号 "+id.substring(id.length()-4);
        }
        DriveDialog select=new DriveDialog.Builder(a).setTitle("选择极核车辆")
                .setMessage("选定后加密保存并同步，胎压传感器默认自动识别。取消会保留原配置。")
                .setItems(labels,(dialog,index)->{
                    if(generation!=accountGeneration||closed||busy||!a.visible||a.screen!=12||a.roadMap.driving())return;
                    try{saveVerified(ZEEHO,selection.choose(index));}
                    catch(Exception ignored){a.tell("未能确认所选车辆，未保存");}
                }).setNegativeButton("取消",null).create();
        accountDialog=select;
        select.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        select.setOnDismissListener(x->{if(accountDialog==select)accountDialog=null;});
        select.show();
    }
    private void login(Fleet fleet,boolean sms){
        if(accountDialog!=null||closed||busy||!a.visible||a.roadMap.driving())return;
        boolean mobile=fleet==nineFleet||fleet==zeeho;
        int generation=accountGeneration;
        LinearLayout form=a.box(false,0,0);
        EditText user=loginField(mobile?"中国大陆手机号（+86）":"小牛手机号或邮箱",
                mobile?InputType.TYPE_CLASS_PHONE:InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText proof=loginField(sms?"短信验证码":"密码",sms?InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD:
                InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        a.add(form,user,0,52);a.add(form,proof,0,52);
        String name=label(fleet.brand);
        boolean verifyFirst=a.settings.publicEdition()&&fleet!=zeeho;
        String replace=secrets.imported(fleet.brand)?(verifyFirst?"读到车辆后才会替换原凭证。":"登录成功会替换已保存的"+name+"凭证。"):"";
        DriveDialog.Builder builder=new DriveDialog.Builder(a).setTitle(name+(sms?" · 短信登录":" · 密码登录"))
                .setMessage(fleet==zeeho?"请在极核验证界面手动完成验证。登录后先核对车辆列表，选车后才替换本机授权。":
                        replace+"仅向"+name+"提交登录信息。密码不保存，授权凭证在本机加密保存。")
                .setView(form).setNegativeButton("取消",null).setPositiveButton("登录并读取",null);
        if(sms)builder.setNeutralButton("发送验证码",null);
        DriveDialog d=builder.create();
        accountDialog=d;
        d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        user.setImeOptions(PRIVATE_IME|EditorInfo.IME_ACTION_NEXT);
        user.setOnEditorActionListener((v,action,event)->{
            if(action!=EditorInfo.IME_ACTION_NEXT)return false;
            proof.requestFocus();return true;
        });
        proof.setImeOptions(PRIVATE_IME|EditorInfo.IME_ACTION_DONE);
        TextView submit=d.getButton(DriveDialog.BUTTON_POSITIVE);
        proof.setOnEditorActionListener((v,action,event)->{
            if(action!=EditorInfo.IME_ACTION_DONE)return false;
            submit.performClick();return true;
        });
        if(sms){
            TextView send=d.getButton(DriveDialog.BUTTON_NEUTRAL);
            if(fleet==zeeho)submit.setEnabled(false);
            send.setOnClickListener(v->{
                if(!d.acceptsInput()||!a.visible||closed||busy||a.roadMap.driving())return;
                String phone=user.getText().toString().trim();
                if(!VehicleLogin.phone(phone)){user.setError("请输入 11 位手机号");return;}
                long now=SystemClock.elapsedRealtime();
                if(now<nextCodeAt){a.tell("请在 "+((nextCodeAt-now+999)/1000)+" 秒后再试");return;}
                if(fleet==zeeho){
                    user.setEnabled(false);send.setEnabled(false);submit.setEnabled(false);
                    send.setText("验证中…");
                    java.util.function.Consumer<Boolean> complete=sent->a.timer.post(()->{
                        if(!d.acceptsInput()||generation!=accountGeneration||send.isEnabled())return;
                        boolean success=Boolean.TRUE.equals(sent);
                        if(success)nextCodeAt=SystemClock.elapsedRealtime()+60000;
                        user.setEnabled(!success);send.setEnabled(true);submit.setEnabled(success);
                        send.setText(success?"重新发送":"发送验证码");
                        if(success)proof.requestFocus();
                        a.tell(success?"验证码已发送":"未完成验证，请重试");
                    });
                    try{((VehicleLogin.ZeehoPhone)provider).challenge(a,phone,complete);}
                    catch(RuntimeException e){complete.accept(false);}
                    return;
                }
                nextCodeAt=now+60000;
                busy=true;send.setEnabled(false);submit.setEnabled(false);send.setText("发送中…");
                worker.execute(()->{
                    String status;
                    try{provider.sendCode(phone);status="验证码已发送";}
                    catch(Exception e){status=e instanceof VehicleLogin.Throttled?"请求频繁，请稍后再试":"验证码发送失败，请稍后再试";}
                    String message=status;
                    done(()->{
                        if(!d.acceptsInput())return;
                        send.setText("重新发送");send.setEnabled(true);submit.setEnabled(true);
                        proof.requestFocus();a.tell(message);
                    });
                });
            });
        }
        submit.setOnClickListener(v->{
            if(!submit.isEnabled()||!d.acceptsInput()||!a.visible||closed||busy||a.roadMap.driving())return;
            String account=user.getText().toString().trim();
            if(!VehicleLogin.valid(fleet.brand,account,proof.getText().toString(),sms)){
                a.tell(sms?"请核对手机号和验证码":"请核对账号和密码");return;
            }
            char[] chars=new char[proof.length()];
            proof.getText().getChars(0,chars.length,chars,0);
            user.getText().clear();proof.getText().clear();d.dismiss();
            busy=true;signingIn=fleet;render();
            worker.execute(()->{
                try{
                    if(fleet==zeeho){
                        ZeehoAccount.Selection selection=ZeehoAccount.authenticate((VehicleLogin.ZeehoPhone)provider,
                                VehicleServices::vehicles,account,chars);
                        done(()->chooseZeeho(selection,generation));
                        return;
                    }
                    if(verifyFirst){
                        verifyAccount(fleet,VehicleLogin.authenticate(provider,fleet.brand,account,chars,sms));
                        return;
                    }
                    VehicleLogin.signIn(provider,secrets,fleet.brand,account,chars,sms);
                    done(()->saved(fleet,true,null));
                }catch(Exception e){
                    String message=VehicleLogin.message(e);
                    done(()->a.tell(message));
                }
            });
        });
        d.setOnDismissListener(x->{
            proof.getText().clear();user.getText().clear();
            if(accountDialog==d)accountDialog=null;
        });
        d.show();
    }
    private void saved(Fleet fleet,boolean sync,NiuClient.Result verified){
        revision++;journal.finish();
        fleet.reset("");
        if(primary==fleet){
            // A fresh sign-in may belong to another account. Never display the old account's readings.
            if(sync&&a.visible&&!a.roadMap.driving()){selected=null;refresh.reset();}
            else forgetPrimary();
        }
        active=fleet;
        a.tell(label(fleet.brand)+"凭证已加密保存");
        if(sync&&a.visible&&!a.roadMap.driving())load(fleet,null,verified);
    }
    private void controls(LinearLayout panel,Fleet fleet,LinearLayout brands){
        LinearLayout row=a.box(true,0,0);
        if(brands==null)a.add(panel,row,1,0);
        else panel.addView(row,new LinearLayout.LayoutParams(-1,a.dp(44)));
        String name=label(fleet.brand);
        fleet.view=button(name,false,()->{browse(fleet);render();});
        fleet.sync=button("同步"+name+"车辆",false,()->{
            browse(fleet);
            if(fleet==zeeho){
                if(a.settings.publicEdition()&&!cloudReady)center.openCloudSettings();
                else center.syncCloudBattery(true);
                render();
            }else if(a.settings.publicEdition()&&provider.available()&&!secrets.imported(fleet.brand)){
                render();login(fleet,false);
            }else load(fleet,null);
        });
        fleet.settings=button(fleet==zeeho?"设置":"账号",false,()->account(fleet));
        fleet.settings.setContentDescription(fleet==zeeho?(VehicleCenter.CLOUD_AVAILABLE?"极核云端设置":"极核车辆设置"):name+"账号");
        a.add(brands==null?row:brands,fleet.view,1.12f,0);
        a.add(row,fleet.sync,1.5f,0);a.add(row,fleet.settings,.78f,0);
    }
    private LinearLayout location,profileContent;
    View castSurface(){return vehicleMap;}
    void castPage(CastPage p,int page){
        if(page==VehicleCenter.PROFILE){
            p.kind=CastPage.Kind.PROFILE;
            CastViews.labels(p.notes,profileContent);return;
        }
        boolean position=page==VehicleCenter.POSITION;
        p.kind=position?CastPage.Kind.LOCATION:CastPage.Kind.BIKES;
        p.title=CastViews.text(title);p.status=CastViews.text(note);
        CastViews.add(p.actions,choose);CastViews.add(p.actions,details);
        if(position){
            CastViews.labels(p.notes,location);
        }else{
            p.subtitle=CastViews.text(summary);
            p.items.add("电量",CastViews.text(level),false);
            p.items.add("预计续航",CastViews.text(range),false);
            p.items.add("充电状态",CastViews.text(charging),false);
            center.tires.castReadings(p);
            CastViews.add(p.actions,automatic);CastViews.add(p.actions,assign);
        }
        for(Fleet f:fleets){
            CastViews.add(p.brands,f.view);
            if(!position||f==active){
                CastViews.add(p.options,f.sync);CastViews.add(p.options,f.settings);
            }
        }
    }
    private VehicleMap vehicleMap;
    void mapForeground(boolean visible){if(vehicleMap!=null)vehicleMap.foreground(visible);}
    private VehicleProfile drawnLocation;
    private boolean secureLocation;
    void detach(){
        if(vehicleMap!=null){vehicleMap.close();vehicleMap=null;}
        note=null;location=null;profileContent=null;drawnLocation=null;
        if(secureLocation){a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);secureLocation=false;}
    }
    void protectLocation(){
        if(!a.casting()&&(a.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)==0){
            secureLocation=true;a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
    }
    void showProfile(LinearLayout parent,SettingsStyle style){
        ui=style;
        protectLocation();
        ScrollView scroll=new ScrollView(a);
        scroll.setFillViewport(true);
        ui.surface(scroll,ui.paper,ui.line,18);
        a.add(parent,scroll,1,0);
        LinearLayout content=a.box(false,0,6);profileContent=content;
        scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        LinearLayout head=a.box(true,0,0);
        content.addView(head,new LinearLayout.LayoutParams(-1,a.dp(42)));
        a.add(head,ui.label(label(active.brand)+" · 车辆详情",18,ui.ink,true),1,0);
        NiuClient.Bike bike=active.current;
        if(active==zeeho?!configured:bike==null){
            a.add(content,a.label("请先在车辆选择页配置并同步车辆",16,Main.SOFT),0,68);
            return;
        }
        a.add(head,button("更多操作",false,this::details),0,94);
        journal.loadDetails(content,active.brand,label(active.brand),active==zeeho?null:bike.sn,
                active==zeeho?"极核电动":bike.name,profile());
    }
    void show(LinearLayout parent,boolean position,SettingsStyle style){
        ui=style;
        if(position)protectLocation();
        live=center.battery.sample()!=null;
        ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);
        a.add(parent,scroll,1,0);
        boolean compact=a.getResources().getConfiguration().screenWidthDp<610;
        LinearLayout layout=a.box(!compact,0,0);
        scroll.addView(layout,new ScrollView.LayoutParams(-1,-2));
        LinearLayout left=a.box(false,0,6),right=a.box(false,0,5);
        ui.surface(left,ui.paper,ui.line,18);
        ui.surface(right,ui.panel,ui.line,18);
        if(compact){
            a.add(layout,left,0,position?278:232);a.add(layout,right,0,position?264:186);
        }else{
            layout.setMinimumHeight(a.dp(position?264:232));
            a.add(layout,left,1.18f,0);a.add(layout,right,1,0);
        }
        LinearLayout heading=a.box(true,0,0);left.addView(heading,new LinearLayout.LayoutParams(-1,a.dp(38)));
        title=a.label("",17,ui.accent);a.skins.font(title,1);
        a.add(heading,title,1,0);
        choose=button("切换车辆",false,this::chooseBike);a.add(heading,choose,0,88);
        details=button("车辆详情",false,()->{
            if(a.casting()&&(active==zeeho||active.current!=null))center.openMetric(VehicleCenter.PROFILE);
            else details();
        });a.add(heading,details,0,88);
        LinearLayout brands=null;
        if(position){
            vehicleMap=new VehicleMap(a);
            left.addView(vehicleMap,new LinearLayout.LayoutParams(-1,0,1));
            brands=a.box(true,0,0);
            right.addView(brands,new LinearLayout.LayoutParams(-1,a.dp(43)));
            location=a.box(false,0,0);
            right.addView(location,new LinearLayout.LayoutParams(-1,0,1));
        }else{
            LinearLayout row=a.box(true,0,0);left.addView(row,new LinearLayout.LayoutParams(-1,0,1));
            level=metric(row,"电量");range=metric(row,"预计续航");charging=metric(row,"充电状态");
            center.tires.attach(left);
        }
        note=a.label("",13,Main.SOFT);left.addView(note,new LinearLayout.LayoutParams(-1,a.dp(24)));
        if(!position){
            LinearLayout selection=a.box(true,0,0);left.addView(selection,new LinearLayout.LayoutParams(-1,a.dp(44)));
            summary=a.label("",13,Main.SOFT);a.add(selection,summary,1,0);
            automatic=button("",false,this::toggleAuto);a.add(selection,automatic,0,82);
            assign=button("设为主车",true,this::assign);a.add(selection,assign,0,88);
            summary.setAutoSizeTextTypeUniformWithConfiguration(9,13,1,2);
        }
        for(Fleet fleet:fleets)controls(right,fleet,brands);
        render();
    }
    private static String label(String brand){return NIU.equals(brand)?"小牛":NINEBOT.equals(brand)?"九号":"极核";}
    private void enable(TextView button,boolean state){
        button.setEnabled(state&&!busy);button.setAlpha(button.isEnabled()?1f:.46f);
    }
    private void render(){
        if(closed||note==null)return;
        center.tires.showForZeeho(active==zeeho);
        for(Fleet fleet:fleets){
            boolean ready=fleet==zeeho?configured:secrets.imported(fleet.brand);
            String name=label(fleet.brand);
            if(location!=null)((View)fleet.sync.getParent()).setVisibility(fleet==active?View.VISIBLE:View.GONE);
            fleet.view.setText(location!=null?name:name+(fleet==primary&&ready?" · 主车":ready?"":fleet==zeeho?" · 未设置":provider.available()?" · 未登录":a.settings.publicEdition()?" · 未授权":" · 未导入"));
            boolean selected=fleet==active;
            if(fleet.view.isSelected()!=selected){
                fleet.view.setSelected(selected);
                fleet.view.setTextColor(selected?ui.onAccent:ui.ink);
                ui.surface(fleet.view,selected?ui.accent:ui.paper,selected?0:ui.line,12);
            }
            enable(fleet.view,true);
            if(fleet==zeeho)updateZeehoSyncButton();
            else{
                boolean login=a.settings.publicEdition()&&provider.available()&&!ready;
                fleet.sync.setText(signingIn==fleet?"正在验证…":login?"登录"+name:"同步"+name+"车辆");
                enable(fleet.sync,ready||login);
            }
            enable(fleet.settings,true);
        }
        boolean multiple=active.bikes.size()>1;
        choose.setVisibility(multiple?View.VISIBLE:View.GONE);
        enable(choose,multiple);
        NiuClient.Bike bike=active.current;
        String name=label(active.brand);
        VehicleProfile info=profile();
        String caption=bike==null||active==zeeho?name+"电动":bike.name;
        if(!info.name.isEmpty())caption=info.name+(active!=zeeho&&bike.sn.length()>4?" · 尾号 "+bike.sn.substring(bike.sn.length()-4):"");
        else if(active==zeeho&&!info.model.isEmpty())caption=info.model;
        title.setText(caption);
        enable(details,active==zeeho?configured:bike!=null||journal.recording());
        boolean stale=active.reading!=null&&BatteryReadout.choose(null,active.reading,SystemClock.elapsedRealtime())==BatteryReadout.EMPTY;
        if(location!=null){
            if(drawnLocation!=info){
                drawnLocation=info;vehicleMap.bind(info);
                location.removeAllViews();
                location.addView(journal.positionPanel(info),new LinearLayout.LayoutParams(-1,-2));
            }
        }else{
            level.setText(bike==null||stale?"—":bike.batteryText());
            range.setText(bike==null||stale?"—":bike.range());
            charging.setText(bike==null||stale?"—":bike.charging);
        }
        String hint="点「同步"+name+"车辆」读取最新上报";
        if(active==zeeho){
            if(!VehicleCenter.CLOUD_AVAILABLE)hint=!configured&&a.settings.publicEdition()?
                    "点「设置」填写车架号，绑定本地记录":"仅本地记录 · 极核云服务未提供";
            else if(!cloudReady&&a.settings.publicEdition()&&!VehicleCenter.USER_KEYS)
                hint=configured?"已绑定本地记录 · 填写车辆令牌即可同步":"点「绑定极核」填写车架号和车辆令牌";
            else if(!cloudReady)hint=(configured?"已绑定本地记录 · ":"")+
                    (VehicleCenter.USER_KEYS?"点「设置」配置云同步":"点「设置」配置极核授权信息");
            else if(!VehicleCenter.CLOUD_BATTERY)hint="仅同步胎压，请在胎压卡片查看";
        }else if(!secrets.imported(active.brand)){
            if(a.settings.publicEdition())hint=provider.available()?"点「登录"+name+"」使用账号密码登录":"点「账号」手填授权或导入 JSON";
            else hint=provider.available()?"点「账号」登录或导入"+name+" JSON":"点「账号」导入"+name+" JSON";
        }
        note.setText(stale?"数据已过期，请重新同步":active.message.isEmpty()?hint:active.message);
        if(location!=null)return;
        boolean chosen=(isPrimary(active)||active==primary&&bike==null)&&(active!=zeeho||configured);
        automatic.setVisibility(chosen&&(active!=zeeho||canRefreshBattery())?View.VISIBLE:View.GONE);
        automatic.setText(autoEnabled()?"自动 · 开":"自动 · 关");
        automatic.setContentDescription("主车电量前台和投屏自动刷新，"+(autoEnabled()?"已开启":"已关闭"));
        enable(automatic,chosen);
        assign.setText(chosen?"已设为主车":"设为主车");
        enable(assign,!chosen&&selectable(active));
        String suffix=primaryId.length()>4?" · "+primaryId.substring(primaryId.length()-4):"";
        String who=primary==null||primary==zeeho&&!configured?"未选择主车":"主车 · "+label(primary.brand)+suffix;
        BatteryReadout sample=primaryReading();
        String age=sample==null?"":BatteryReadout.choose(null,sample,SystemClock.elapsedRealtime())==BatteryReadout.EMPTY?
                " · 已过期":" · "+Math.max(0,(SystemClock.elapsedRealtime()-sample.time)/60000)+" 分钟前同步";
        summary.setText(live?"保护板 · 实时":who+age);
    }
    private VehicleProfile profile(){
        return active==zeeho?zeehoInfo:active.current==null?new VehicleProfile():active.current.profile;
    }
    private void details(){
        NiuClient.Bike bike=active.current;
        if(active!=zeeho&&bike==null){journal.stop();return;}
        journal.open(active.brand,label(active.brand),active==zeeho?null:bike.sn,
                active==zeeho?"极核电动":bike.name,profile());
    }
    private void chooseBike(){
        Fleet fleet=active;
        List<NiuClient.Bike> bikes=fleet.bikes;
        if(bikes.size()<2)return;
        String[] choices=new String[bikes.size()];
        for(int i=0;i<choices.length;i++)choices[i]=(i+1)+"   "+bikes.get(i).name;
        new DriveDialog.Builder(a).setTitle("选择"+label(fleet.brand)+"车辆").setItems(choices,(d,i)->{
            if(i>=0&&i<bikes.size()&&fleet.bikes==bikes&&active==fleet)load(fleet,bikes.get(i));
        }).setNegativeButton("取消",null).show();
    }
    private void pick(ImportTarget target){
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES,
                        new String[]{"application/json","text/json","text/plain","application/octet-stream"});
        try{a.startActivityForResult(pick,target.request);}
        catch(RuntimeException e){a.tell("无法打开系统文件选择器");}
    }
    void result(ImportTarget target,int result,Intent data){
        if(closed||busy||result!=Activity.RESULT_OK)return;
        Uri uri=data==null?null:data.getData();
        if(uri==null||!"content".equals(uri.getScheme())){
            a.tell("请用系统文件选择器选择 JSON 文件");return;
        }
        busy=true;render();
        worker.execute(()->{
            try(InputStream in=a.getContentResolver().openInputStream(uri)){
                VehicleToken token=VehicleToken.parse(VehicleToken.read(in,LIMIT));
                if(!target.accepts(token.brand)){
                    done(()->a.tell("文件品牌不匹配，请选择"+label(target.brand)+" JSON"));
                    return;
                }
                done(()->confirmSave(token));
            }catch(Exception ignored){
                done(()->a.tell("导入失败，请检查品牌、凭证字段和文件大小（最多 64 KB）"));
            }
        });
    }
    private void done(Runnable task){
        a.timer.post(()->{
            if(closed||a.isFinishing()||a.isDestroyed())return;
            busy=false;signingIn=null;task.run();render();
        });
    }
    private void confirmSave(VehicleToken token){
        if(a.roadMap.driving()||!a.visible)return;
        boolean isZeeho=ZEEHO.equals(token.brand);
        if(isZeeho&&VehicleCenter.USER_KEYS){
            center.tires.showCloudSettingsDialog(token);
            return;
        }
        boolean replace=isZeeho?configured:secrets.imported(token.brand);
        new DriveDialog.Builder(a).setTitle((replace?"替换":"导入")+label(token.brand)+"凭证？")
                .setMessage((replace?"将覆盖此品牌的原凭证。":"")+"仅在本机加密保存。原 JSON 仍是明文，请妥善保管。\n"+
                        (isZeeho?(VehicleCenter.CLOUD_AVAILABLE?"先向极核查询车辆列表，确认车架号后再保存和同步。验证失败会保留原配置。":a.settings.publicEdition()?"只绑定车架号，不导入令牌。更换车架号会清除旧车授权。":"仅用于本地车辆绑定，凭证加密保存在本机，此版本无法同步极核云数据。"):"设为主车后可在前台和投屏时自动刷新电量，随时可关闭。"))
                .setNegativeButton("取消",null)
                .setPositiveButton(replace?"确认替换":"加密保存",(d,i)->store(token.brand,token)).show();
    }
    private void confirmClear(String brand){
        new DriveDialog.Builder(a).setTitle("清除"+label(brand)+"凭证？")
                .setMessage("只删除本机保存的这份凭证，原 JSON 文件不受影响。")
                .setNegativeButton("取消",null).setPositiveButton("清除",(d,i)->store(brand,null)).show();
    }
    void verifyZeeho(VehicleToken token,ZeehoCloud.Keys keys,DriveDialog form,Runnable unlock){
        if(closed||busy||!a.visible||a.screen!=12||a.roadMap.driving()||!VehicleCenter.CLOUD_AVAILABLE
                ||!ZEEHO.equals(token.brand)){unlock.run();return;}
        if(VehicleCenter.USER_KEYS&&(keys==null||!keys.accepts(token.zeehoField("access_token")))){
            unlock.run();a.tell("请核对应用 ID、接口密钥和车辆令牌");return;
        }
        int generation=accountGeneration;
        busy=true;render();
        worker.execute(()->{
            String failure;
            try{
                String access=token.zeehoField("access_token");
                ZeehoAccount.Fleet fleet=VehicleCenter.USER_KEYS
                        ?ZeehoAccount.verify(ZeehoCloud.vehicles(access,keys),token.expectedOwner())
                        :VehicleServices.vehicles(access,token.expectedOwner());
                failure=fleet.check(token.zeehoField("vin"));
                if(!VehicleCenter.USER_KEYS&&failure.contains("应用 ID"))
                    failure="极核拒绝访问，请核对车辆令牌或联系版本提供者";
            }catch(Exception ignored){failure="极核车辆列表验证失败，请稍后重试";}
            String error=failure;
            done(()->{
                if(form!=null&&!form.acceptsInput())return;
                unlock.run();
                if(generation!=accountGeneration||!a.visible||a.screen!=12||a.roadMap.driving())return;
                if(!error.isEmpty()){a.tell(error+"，未保存");return;}
                if(form!=null)form.dismiss();
                saveVerified(ZEEHO,token,keys);
            });
        });
    }
    private void store(String brand,VehicleToken token){
        if(busy||closed||a.roadMap.driving())return;
        if(ZEEHO.equals(brand)&&VehicleCenter.CLOUD_AVAILABLE){
            verifyZeeho(token,null,null,()->{});
            return;
        }
        saveVerified(brand,token);
    }
    private void saveVerified(String brand,VehicleToken token){
        saveVerified(brand,token,null);
    }
    private void saveVerified(String brand,VehicleToken token,ZeehoCloud.Keys keys){
        boolean localVin=ZEEHO.equals(brand)&&!VehicleCenter.CLOUD_AVAILABLE&&a.settings.publicEdition();
        busy=true;render();
        worker.execute(()->{
            try{
                if(token==null){
                    if(!secrets.clearImport(brand))throw new java.io.IOException();
                }else if(localVin)secrets.saveLocalVin(token.zeehoField("vin"));
                else if(ZEEHO.equals(brand)&&VehicleCenter.USER_KEYS){
                    if(keys==null)throw new java.io.IOException();
                    secrets.saveZeeho(token,keys);
                }else secrets.saveImport(token);
                done(()->{
                    if(ZEEHO.equals(brand)){
                        center.zeehoImported(token.zeehoField("sensor_type"));
                        a.tell(localVin?"已绑定极核车辆，可记录本地骑行":"极核凭证已加密保存");
                        return;
                    }
                    Fleet fleet=NIU.equals(brand)?niuFleet:nineFleet;
                    if(token!=null){saved(fleet,false,null);return;}
                    journal.finish();
                    fleet.reset("");
                    if(primary==fleet)forgetPrimary();
                    a.tell(label(brand)+"凭证已清除");
                });
            }catch(Exception ignored){done(()->a.tell("本机凭证存储失败，请检查可用空间和系统密钥")); }
        });
    }
    private void load(Fleet fleet,NiuClient.Bike selection){load(fleet,selection,null);}
    private void load(Fleet fleet,NiuClient.Bike selection,NiuClient.Result verified){
        if(closed||busy||a.roadMap.driving())return;
        if(selection!=null&&!journal.automatic())journal.finish();
        String previous=fleet==primary?primaryId:fleet.current==null?"":fleet.current.sn;
        List<NiuClient.Bike> listed=fleet.bikes;
        if(selection!=null&&!listed.contains(selection))return;
        browse(fleet);
        revision++;busy=true;fleet.current=selection;fleet.reading=null;
        String brand=label(fleet.brand);
        fleet.message=selection==null?"正在同步"+brand+"车辆…":"正在读取所选车辆的车况…";
        render();
        worker.execute(()->{
            try{
                VehicleToken token=secrets.loadImport(fleet.brand);
                if(token==null)throw new java.io.IOException();
                NinebotClient client=fleet==nineFleet?NinebotClient.connect(token):null;
                NiuClient.Result result=verified!=null?verified:selection!=null?new NiuClient.Result(listed,""):
                        client==null?NiuClient.fetch(token):client.fetch();
                if(result.bikes.isEmpty()){
                    done(()->{
                        fleet.reset(result.message);
                        if(fleet==primary)refresh.complete(SystemClock.elapsedRealtime(),false,false,
                                NiuClient.rejectReading(result.message)||NinebotClient.rejectReading(result.message));
                    });
                    return;
                }
                NiuClient.Bike target=selection;
                if(target==null){
                    target=result.bikes.get(0);
                    if(!previous.isEmpty())for(NiuClient.Bike bike:result.bikes)
                        if(previous.equalsIgnoreCase(bike.sn)){target=bike;break;}
                }
                NiuClient.Snapshot snapshot=client==null?NiuClient.details(token,target):client.details(target);
                done(()->{
                    if(!journal.automatic()&&!previous.isEmpty()&&!previous.equalsIgnoreCase(snapshot.bike.sn))journal.finish();
                    fleet.bikes=result.bikes;
                    fleet.show(snapshot.bike,SystemClock.elapsedRealtime());
                    if(isPrimary(fleet)&&(NiuClient.rejectReading(snapshot.warning)||NinebotClient.rejectReading(snapshot.warning))){
                        refresh.complete(SystemClock.elapsedRealtime(),false,false,true);
                        fleet.reset(snapshot.warning);
                        return;
                    }
                    if(isPrimary(fleet)&&fleet.current.percent!=null){
                        selected=fleet.reading;
                        remember(fleet);
                    }else if(selection==null&&fleet==primary&&!isPrimary(fleet)){
                        forgetPrimary();
                        secrets.remove(SecretStore.primarySlot(fleet.brand));
                        a.tell("列表中已找不到原主车，请重新选择");
                    }
                    String time=stamp();
                    fleet.message=brand+" · "+(fleet.current.empty()?"仅同步列表":time+" 同步")+" · "+fleet.bikes.size()+" 辆";
                    if(!snapshot.warning.isEmpty())fleet.message+=" · "+snapshot.warning;
                });
            }catch(Exception ignored){
                done(()->fleet.reset("无法读取"+brand+"凭证，请重新导入"));
            }
        });
    }
}
