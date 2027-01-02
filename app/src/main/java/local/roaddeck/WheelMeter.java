package local.roaddeck;

import android.content.SharedPreferences;
import android.os.SystemClock;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.*;

/** One selected controller drives the existing gauge and cast speed stream. */
final class WheelMeter {
    private static final String[] MODES={"GPS","控制器优先","自动 · GPS 优先","自动 · 设备优先","GPS 智能自学习"};
    private final VehicleCenter center;
    private final Main a;
    private final EspLink link;
    private final EspHub hub;
    private final Runnable expire=this::refresh;
    private long due;
    private int id=Integer.MIN_VALUE,epoch,session;
    private String device="",prefix="";
    private WheelSpeed profile=WheelSpeed.OFF;
    private WheelSpeed.Calibration calibration;
    private WheelSpeed.Learning learning=new WheelSpeed.Learning(0);
    private long stamp;
    private boolean usingDevice;

    WheelMeter(VehicleCenter center,EspLink link,EspHub hub){
        this.center=center;this.a=center.a;this.link=link;this.hub=hub;
    }
    void forgetApt(){
        clear(a.prefs.edit(),"wheel.").apply();
        if(id==0){profile=WheelSpeed.OFF;learning=new WheelSpeed.Learning(0);calibration=null;epoch++;cancelTimer();}
    }
    private void sync(){
        int next=link.model.id;
        String address=next==0?(center.controller.bound()?center.controller.address():""):
            next>0&&link.bound()?link.selected():"";
        int generation=next<0?hub.session():0;
        if(next==id&&device.equals(address)&&generation==session)return;
        cancelTimer();calibration=null;epoch++;
        id=next;device=address;session=generation;profile=WheelSpeed.OFF;learning=new WheelSpeed.Learning(0);
        if(id<0||device.isEmpty()||!device.equals(VehicleBinding.address(device)))return;
        // APT clears its profile on unbind. Extensions use a separate key per verified address.
        String legacy="wheel.ext."+id+".";
        prefix=id==0?"wheel.":legacy+java.util.UUID.nameUUIDFromBytes(
            device.getBytes(java.nio.charset.StandardCharsets.US_ASCII))+".";
        String from=prefix;
        if(id>0&&!a.prefs.contains(prefix+"mode")&&device.equals(a.prefs.getString(legacy+"device","")))
            from=legacy;
        int mode=a.prefs.getInt(from+"mode",0);
        learning=new WheelSpeed.Learning(a.prefs.getFloat(prefix+"learned",0),
            a.prefs.getBoolean(prefix+"recheck",false));
        if(mode==WheelSpeed.DEVICE&&!WheelSpeed.hasDeviceSpeed(id))mode=WheelSpeed.GPS;
        profile=new WheelSpeed(mode,a.prefs.getInt(from+"mm",0),a.prefs.getFloat(from+"ratio",1),
            id==15?1:a.prefs.getInt(from+"poles",1),a.prefs.getInt(from+"correction",WheelSpeed.NEUTRAL));
    }
    private static SharedPreferences.Editor clear(SharedPreferences.Editor edit,String key){
        return edit.remove(key+"device").remove(key+"mode").remove(key+"mm")
            .remove(key+"ratio").remove(key+"poles").remove(key+"correction")
            .remove(key+"learned").remove(key+"recheck");
    }
    private void save(WheelSpeed p){
        profile=p;calibration=null;epoch++;
        learning=new WheelSpeed.Learning(p==WheelSpeed.OFF?0:learning.factor(),learning.pending());
        if(id>=0){
            SharedPreferences.Editor edit=a.prefs.edit();
            String legacy="wheel.ext."+id+".";
            if(id>0&&device.equals(a.prefs.getString(legacy+"device","")))clear(edit,legacy);
            if(p==WheelSpeed.OFF)clear(edit,prefix);
            else edit.putInt(prefix+"mode",p.mode).putInt(prefix+"mm",p.mm)
                .putFloat(prefix+"ratio",p.ratio).putInt(prefix+"poles",p.poles)
                .putInt(prefix+"correction",p.correction);
            edit.apply();
        }
        center.update();
    }
    private boolean autoRead(){return id==0?center.controller.autoRead():link.autoRead();}
    private long lifetime(){return id==2?7000:3000;}
    private int rpm(long now){
        stamp=0;
        if(id==0){
            if(!center.controller.bound()||!center.controller.capture.dashboard())return -1;
            AptCapture.Sample s=center.controller.capture.sample(now);
            if(s==null)return -1;
            stamp=s.time;
            return s.validRpm();
        }
        if(id<0?!hub.active():!link.active())return -1;
        EspData data=id<0?hub.data(1):link.data;
        stamp=data.stamp(EspData.RPM);
        if(now<stamp||now-stamp>=lifetime())return -1;
        return data.get(EspData.RPM,now);
    }
    private void cancelTimer(){
        if(due!=0)a.timer.removeCallbacks(expire);
        due=0;
    }
    private void refresh(){due=0;a.hub.refreshSpeed();}
    void pause(){cancelTimer();calibration=null;learning.interrupt();}
    void interruptLearning(){learning.interrupt();}
    boolean retainForCast(){
        sync();
        return id!=0&&profile.mode!=WheelSpeed.GPS&&a.casting();
    }
    String sourceLabel(){return usingDevice?"设备车速":profile.mode==WheelSpeed.LEARN?"自学习轮速":"轮速估算";}
    private int deviceSpeed(long now){
        if(!WheelSpeed.hasDeviceSpeed(id)||!link.active())return -1;
        return WheelSpeed.deviceSpeed(id,link.data.get(EspData.SPEED,now),now-link.data.stamp(EspData.SPEED));
    }
    int display(int gps){
        sync();
        usingDevice=false;
        if(!center.foreground||profile.mode==WheelSpeed.GPS){cancelTimer();return -1;}
        long now=SystemClock.elapsedRealtime();
        int value=rpm(now);
        if(value<0)learning.interrupt();
        // BlueStone polls every five seconds. Do not extend freshness on other pages.
        long lifetime=lifetime();
        int deviceKmh=profile.mode==WheelSpeed.DEVICE?deviceSpeed(now):-1;
        usingDevice=deviceKmh>=0;
        int result=usingDevice?deviceKmh:profile.mode==WheelSpeed.LEARN?
            learning.display(value,now-stamp,lifetime):profile.display(gps,value,now-stamp,lifetime);
        long deadline=usingDevice?link.data.stamp(EspData.SPEED)+3000:result<0?0:stamp+lifetime;
        if(deadline!=due){
            cancelTimer();due=deadline;
            if(due!=0)a.timer.postDelayed(expire,due-now);
        }
        return result;
    }
    void gps(long now,long time,float mps,float accuracy,float error){
        sync();
        if(!center.foreground)return;
        if(profile.mode==WheelSpeed.LEARN){
            if(center.controllerGear(now)==DriveMode.R){learning.interrupt();return;}
            int value=rpm(now);
            float before=learning.factor();
            boolean pending=learning.pending();
            learning.observe(now,time,mps,accuracy,error,stamp,value);
            if(id>=0&&(learning.factor()!=before||learning.pending()!=pending)){
                a.prefs.edit().putFloat(prefix+"learned",learning.factor())
                    .putBoolean(prefix+"recheck",learning.pending()).apply();
            }
            return;
        }
        if(calibration==null)return;
        int value=rpm(now);
        calibration.observe(profile,now,time,mps,accuracy,error,stamp,value);
    }
    String mode(){sync();return MODES[profile.mode];}
    private double estimateKmh(int value){
        return profile.mode==WheelSpeed.LEARN?learning.speed(value):profile.speed(value);
    }
    int estimate(AptCapture.Sample s){sync();return s==null?-1:(int)Math.round(estimateKmh(s.validRpm()));}
    private boolean same(int key){
        sync();
        if(epoch!=key||!center.onAptPage()){a.tell("来源或页面已变更，请重新打开");return false;}
        if(id<0?!hub.active():device.isEmpty()||id>0&&!device.equals(VehicleBinding.address(device))){
            a.tell(id==0?"请先绑定本车 APT 控制器":id<0?"请先读取仪表热点":"请先连接本车控制器");
            return false;
        }
        return true;
    }
    private static String percent(int value){return value/10+"."+value%10+"%";}
    private static String kmh(double value){
        return value<0?"—":String.format(java.util.Locale.ROOT,"%.1f km/h",value);
    }
    // Keep the comparison in the dialog only. No location or speed history.
    private LinearLayout comparison(int key){
        SettingsStyle ui=new SettingsStyle(a);
        LinearLayout box=a.box(false,0,0);
        ui.surface(box,ui.wash,ui.line,14);
        box.setPadding(a.dp(12),a.dp(7),a.dp(12),a.dp(7));
        TextView motor=ui.label("",16,ui.ink,true),reference=ui.label("",15,ui.ink,false);
        TextView note=ui.label("",14,ui.accent,false);
        box.addView(motor,-1,a.dp(26));box.addView(reference,-1,a.dp(25));box.addView(note,-1,a.dp(23));
        Runnable tick=new Runnable(){
            public void run(){
                sync();
                if(key!=epoch||!center.onAptPage()){
                    motor.setText("设备或页面已变化，请重新打开");reference.setText("");note.setText("");return;
                }
                long now=SystemClock.elapsedRealtime();
                int value=rpm(now);
                double gps=a.hub.comparisonSpeed(now);
                double wheel=estimateKmh(value);
                double error=WheelSpeed.deviation(wheel,gps,stamp-a.hub.comparisonTime());
                PressFeedback.text(motor,(value<0?"—":value)+" rpm     轮速估算  "+kmh(wheel));
                PressFeedback.text(reference,"GPS  "+kmh(gps)+"     轮速偏差  "+
                    (Double.isNaN(error)?"—":String.format(java.util.Locale.ROOT,"%+.1f%%",error)));
                String hint=profile.valid()?"轮周 "+profile.mm+" mm  ·  减速比 "+profile.ratio+
                    (profile.poles>1?"  ·  "+profile.poles+" 极对":"")+"  ·  修正 "+percent(profile.correction):
                    "选择控制器优先，设置轮周和修正系数";
                if(WheelSpeed.hasDeviceSpeed(id)){
                    int speed=deviceSpeed(now);
                    hint="设备车速 "+(speed<0?"—":speed+" km/h")+(profile.valid()?"  ·  轮速修正 "+percent(profile.correction):"");
                }
                if(profile.mode==WheelSpeed.LEARN)hint=value<0?"等待有效转速 · 使用 GPS":learning.status();
                if(!autoRead())hint="开启自动读取后可对照转速";
                if(calibration!=null)hint=calibration.suggested>0?"校准完成，停车后查看建议":
                    "校准 "+calibration.progress()+"/8  ·  "+calibration.status;
                PressFeedback.text(note,hint);
                box.postDelayed(this,500);
            }
        };
        box.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(View v){tick.run();}
            public void onViewDetachedFromWindow(View v){v.removeCallbacks(tick);}
        });
        return box;
    }
    void settings(){
        sync();
        int key=epoch;
        int learn=WheelSpeed.hasDeviceSpeed(id)?4:3;
        int modes=learn+1;
        boolean assist=profile.mode!=WheelSpeed.GPS&&profile.mode!=WheelSpeed.LEARN&&profile.valid();
        String[] choices=java.util.Arrays.copyOf(MODES,modes+(assist?1:0));
        choices[learn]=MODES[WheelSpeed.LEARN];
        if(assist)choices[modes]=calibration==null?"GPS 辅助校准":calibration.suggested==0?"校准中 · 查看进度":"查看校准建议";
        DriveDialog.Builder menu=new DriveDialog.Builder(a).setTitle("仪表车速来源").setView(comparison(key))
            .setSingleChoiceItems(choices,profile.mode==WheelSpeed.LEARN?learn:profile.mode,(d,i)->{
                if(!same(key))return;
                if(i==modes)assist(key);
                else if(i==learn)learnSpeed(key);
                else if(i==WheelSpeed.GPS){if(profile.mode!=i)save(profile.withMode(i));}
                else if(i==WheelSpeed.DEVICE)preferDevice(key);
                else edit(key,i);
            }).setNegativeButton("取消",null);
        if(profile.valid()||profile.mode==WheelSpeed.DEVICE||profile.mode==WheelSpeed.LEARN||learning.factor()>0){
            menu.setNeutralButton("清除校准",(d,i)->{
                if(!same(key))return;
                new DriveDialog.Builder(a).setTitle("清除当前设备的校准？")
                    .setMessage("清除这台设备的自学习结果、轮周、减速比、极对数和修正值，切回 GPS。保留蓝牙绑定和其他设备设置。")
                    .setPositiveButton("清除",(dialog,which)->{if(same(key))save(WheelSpeed.OFF);})
                    .setNegativeButton("取消",null).show();
            });
        }
        menu.show();
    }
    private void learnSpeed(int key){
        boolean active=profile.mode==WheelSpeed.LEARN;
        String note=id<0?"仅本次仪表热点连接有效。":"按本车控制器保存换算系数。";
        new DriveDialog.Builder(a).setTitle(MODES[WheelSpeed.LEARN])
            .setMessage((active?learning.status()+"。重新学习会清除本次学习进度和原系数。\n":"")+"无需填写轮胎参数。正常骑行时先显示 GPS 车速，"
                +"在不同速度下取得 3 组稳定读数后自动使用转速估算。转速失效时回退 GPS。"
                +note+"仅影响车速显示，不修改控制器。")
            .setNegativeButton("取消",null).setPositiveButton(active?"重新学习":"启用",(d,i)->{
                if(!same(key))return;
                if(!autoRead()){a.tell("请先开启控制器自动读取");return;}
                if(!a.prefs.getBoolean("gps",false)){a.tell("请先开启 GPS 测速");return;}
                if(a.hub.riding()||rpm(SystemClock.elapsedRealtime())!=0){a.tell("请停车并确认实时转速为零");return;}
                if(active){
                    learning=new WheelSpeed.Learning(0);
                    if(id>=0)a.prefs.edit().remove(prefix+"learned").remove(prefix+"recheck").apply();
                }
                save(profile.withMode(WheelSpeed.LEARN));
                a.tell(learning.pending()?"等待 GPS 复核，暂用 GPS 车速":
                    learning.ready()?"已恢复本车自学习轮速":"已开启自学习，正常骑行即可");
            }).show();
    }
    private void preferDevice(int key){
        String fallback=profile.valid()?"设备车速无效时依次使用已设置的轮速估算和 GPS。":
            "设备车速无效时使用 GPS。可先在「控制器优先」设置备用轮速。";
        new DriveDialog.Builder(a).setTitle("设备车速优先")
            .setMessage((id==5?"优先采用大泰实时上报的车速。":"只采用本次连接中由设备标定参数算出的车速。")+
                "轮速修正系数不影响设备车速。"+fallback)
            .setPositiveButton("启用",(d,i)->{
                if(!same(key))return;
                save(profile.withMode(WheelSpeed.DEVICE));
                if(deviceSpeed(SystemClock.elapsedRealtime())<0)a.tell("未收到有效设备车速，已使用备用来源");
            }).setNegativeButton("取消",null).show();
    }
    private EditText field(LinearLayout form,SettingsStyle ui,String title,String hint,String text,int type){
        form.addView(ui.label(title,14,ui.muted,false),-1,a.dp(25));
        EditText v=new EditText(a);
        v.setSingleLine();v.setSaveEnabled(false);v.setInputType(type);
        v.setTextColor(ui.ink);v.setHintTextColor(ui.muted);v.setTextSize(17);
        v.setHint(hint);v.setText(text);form.addView(v,-1,a.dp(52));
        return v;
    }
    private void edit(int key,int mode){
        SettingsStyle ui=new SettingsStyle(a);
        LinearLayout form=a.box(false,0,0);
        EditText tire=field(form,ui,"实测轮周长（mm）或轮胎规格","例如 1500 或 90/90-12",
            profile.valid()?String.valueOf(profile.mm):"",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        EditText ratio=field(form,ui,"减速比 · 电机转数 ÷ 车轮转数","直驱填 1",
            profile.valid()?Float.toString(profile.ratio):"1",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText correction=field(form,ui,"轮速修正（%）· 100 不修正，偏高时调低","85–115，最多一位小数",
            profile.valid()?Float.toString(profile.correction/10f):"100",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        CheckBox electric=new CheckBox(a);
        electric.setText("设备上报电转速（eRPM）");electric.setTextColor(ui.ink);
        electric.setChecked(profile.poles>1);
        form.addView(electric,-1,a.dp(44));
        EditText poles=new EditText(a);
        poles.setInputType(InputType.TYPE_CLASS_NUMBER);poles.setSingleLine();poles.setSaveEnabled(false);
        poles.setHint("电机极对数 1–100");poles.setTextColor(ui.ink);poles.setHintTextColor(ui.muted);
        if(profile.poles>1)poles.setText(Integer.toString(profile.poles));
        form.addView(poles,-1,a.dp(50));
        // Xinda already divides by pole pairs in its frame decoder.
        if(id==15){electric.setChecked(false);electric.setText("昕达已按极对数换算");electric.setEnabled(false);}
        poles.setVisibility(electric.isChecked()?View.VISIBLE:View.GONE);
        electric.setOnCheckedChangeListener((v,on)->poles.setVisibility(on?View.VISIBLE:View.GONE));
        TextView preview=ui.label("",14,ui.accent,true);
        form.addView(preview,-1,a.dp(30));
        tire.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void afterTextChanged(android.text.Editable s){}
            public void onTextChanged(CharSequence s,int start,int before,int count){
                int n=WheelSpeed.circumference(s.toString());
                preview.setText(n>=500&&n<=3000?"换算轮周长  "+n+" mm":"请填写 500–3000 mm 或公制规格");
            }
        });
        tire.setText(tire.getText().toString());
        String note=id==0?"需开启自动读取。":id<0?"仅本次热点连接有效。":"仅本机记住该型号和蓝牙设备的校准。";
        DriveDialog dialog=new DriveDialog.Builder(a).setTitle(MODES[mode]+" · 轮速估算")
            .setMessage("请停车设置。"+note+"正常 RPM 无需勾选电转速。桌面投屏时继续读取，里程和导航仍用 GPS。")
            .setView(form).setNegativeButton("取消",null).setPositiveButton("保存",null).show();
        tire.setImeOptions(EditorInfo.IME_ACTION_NEXT|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        tire.setOnEditorActionListener(null);
        dialog.getButton(-1).setOnClickListener(v->{
            if(!same(key)){dialog.dismiss();return;}
            if(id!=0&&rpm(SystemClock.elapsedRealtime())<0){a.tell("请等待控制器上报有效转速");return;}
            int mm=WheelSpeed.circumference(tire.getText().toString());
            if(mm<500||mm>3000){tire.setError("填写 500–3000 mm 或公制规格");tire.requestFocus();return;}
            float factor=0;
            try{factor=Float.parseFloat(ratio.getText().toString().trim().replace(',','.'));}catch(NumberFormatException ignored){}
            if(!(factor>=1&&factor<=30)){ratio.setError("减速比须为 1–30");ratio.requestFocus();return;}
            int pairs=1;
            if(electric.isChecked()){
                try{pairs=Integer.parseInt(poles.getText().toString());}catch(NumberFormatException ignored){pairs=0;}
                if(pairs<1||pairs>100){poles.setError("填写 1–100 的整数");poles.requestFocus();return;}
            }
            int scale=WheelSpeed.parseCorrection(correction.getText().toString());
            if(scale==0){correction.setError("填写 85–115，最多一位小数");correction.requestFocus();return;}
            save(new WheelSpeed(mode,mm,factor,pairs,scale));
            dialog.dismiss();
            a.tell(!autoRead()?"已保存，请开启自动读取":MODES[mode]+" · "+mm+" mm");
        });
    }
    private void assist(int key){
        int result=calibration==null?0:calibration.suggested;
        DriveDialog.Builder b=new DriveDialog.Builder(a).setTitle("GPS 辅助校准").setNegativeButton("关闭",null);
        if(result>0){
            b.setMessage("轮速修正  "+percent(profile.correction)+"  →  "+percent(result)+
                "\n仅调整转速估算，保留轮周、减速比和极对数。请停车核对后应用。")
                .setPositiveButton("应用建议",(d,i)->{
                    if(!same(key)||calibration==null||calibration.suggested!=result)return;
                    if(a.hub.riding()||rpm(SystemClock.elapsedRealtime())!=0){a.tell("请停车后应用");return;}
                    save(profile.corrected(result));
                    a.tell("轮速修正已更新为 "+percent(result));
                });
        }else{
            b.setMessage("停车时开始，保持 GPS 和控制器连接。正常骑行中自动对照 8 组稳定读数，停车后回到这里确认。仅修正轮速估算，不改变设备车速。"+
                (calibration==null?"":"\n已采集 "+calibration.progress()+"/8  ·  "+calibration.status));
            if(calibration==null)b.setPositiveButton("开始校准",(d,i)->{
                if(!same(key))return;
                if(!a.prefs.getBoolean("gps",false)){a.tell("请先开启 GPS 测速");return;}
                if(a.hub.riding()||rpm(SystemClock.elapsedRealtime())!=0){a.tell("请停车并确认实时转速为零");return;}
                calibration=new WheelSpeed.Calibration();a.tell("已开始，停车后查看建议");
            });
        }
        if(calibration!=null)b.setNeutralButton("取消校准",(d,i)->{if(same(key))calibration=null;});
        b.show();
    }
}
