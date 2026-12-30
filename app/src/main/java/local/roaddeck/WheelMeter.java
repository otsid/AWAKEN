package local.roaddeck;

import android.content.SharedPreferences;
import android.os.SystemClock;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.*;

/** One selected controller drives the existing gauge and cast speed stream. */
final class WheelMeter {
    private static final String[] MODES={"GPS","控制器优先","自动 · GPS 优先"};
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
    private long stamp;

    WheelMeter(VehicleCenter center,EspLink link,EspHub hub){
        this.center=center;this.a=center.a;this.link=link;this.hub=hub;
    }
    void forgetApt(){
        a.prefs.edit().remove("wheel.mode").remove("wheel.mm").remove("wheel.ratio").remove("wheel.poles").apply();
        if(id==0){profile=WheelSpeed.OFF;calibration=null;epoch++;cancelTimer();}
    }
    private void sync(){
        int next=link.model.id;
        String address=next==0?(center.controller.bound()?center.controller.address():""):
            next<0?"":link.address();
        int generation=next<0?hub.session():0;
        if(next==id&&device.equals(address)&&generation==session)return;
        cancelTimer();calibration=null;epoch++;
        id=next;device=address;session=generation;profile=WheelSpeed.OFF;
        prefix=id==0?"wheel.":"wheel.ext."+id+".";
        if(id<0||device.isEmpty()||id>0&&(!device.equals(VehicleBinding.address(device))||
            !device.equals(a.prefs.getString(prefix+"device",""))))return;
        profile=new WheelSpeed(a.prefs.getInt(prefix+"mode",0),a.prefs.getInt(prefix+"mm",0),
            a.prefs.getFloat(prefix+"ratio",1),a.prefs.getInt(prefix+"poles",1));
    }
    private void save(WheelSpeed p){
        profile=p;calibration=null;epoch++;
        if(id>=0){
            SharedPreferences.Editor edit=a.prefs.edit();
            if(id>0&&p.mode==WheelSpeed.GPS){
                edit.remove(prefix+"device").remove(prefix+"mode").remove(prefix+"mm")
                    .remove(prefix+"ratio").remove(prefix+"poles");
            }else{
                if(id>0)edit.putString(prefix+"device",device);
                edit.putInt(prefix+"mode",p.mode).putInt(prefix+"mm",p.mm)
                    .putFloat(prefix+"ratio",p.ratio).putInt(prefix+"poles",p.poles);
            }
            edit.apply();
        }
        center.update();
    }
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
        return data.get(EspData.RPM,now);
    }
    private void cancelTimer(){
        if(due!=0)a.timer.removeCallbacks(expire);
        due=0;
    }
    private void refresh(){due=0;a.hub.refreshSpeed();}
    void pause(){cancelTimer();calibration=null;}
    boolean retainForCast(){
        sync();
        return id!=0&&profile.mode!=WheelSpeed.GPS&&a.casting();
    }
    int display(int gps){
        sync();
        if(!center.foreground||profile.mode==WheelSpeed.GPS){cancelTimer();return -1;}
        long now=SystemClock.elapsedRealtime();
        int value=rpm(now);
        // BlueStone polls every five seconds. Do not extend freshness on other pages.
        long lifetime=id==2?7000:3000;
        int result=profile.display(gps,value,now-stamp,lifetime);
        long deadline=result<0?0:stamp+lifetime;
        if(deadline!=due){
            cancelTimer();due=deadline;
            if(due!=0)a.timer.postDelayed(expire,due-now);
        }
        return result;
    }
    void gps(long now,long time,float mps,float accuracy,float error){
        sync();
        if(calibration==null||!center.foreground)return;
        int value=rpm(now);
        calibration.observe(profile,now,time,mps,accuracy,error,stamp,value);
    }
    String mode(){sync();return MODES[profile.mode];}
    int estimate(AptCapture.Sample s){sync();return s==null?-1:profile.estimate(s.validRpm());}
    private boolean same(int key){
        sync();
        if(epoch!=key||!center.onAptPage()){a.tell("来源或页面已变更，请重新打开");return false;}
        if(id<0?!hub.active():device.isEmpty()||id>0&&!device.equals(VehicleBinding.address(device))){
            a.tell(id==0?"请先绑定本车 APT 控制器":id<0?"请先读取仪表热点":"请先连接本车控制器");
            return false;
        }
        return true;
    }
    void settings(){
        sync();
        int key=epoch;
        String[] choices=MODES;
        if(profile.mode!=WheelSpeed.GPS){
            choices=java.util.Arrays.copyOf(MODES,4);
            choices[3]=calibration==null?"GPS 辅助校准":calibration.suggested==0?"校准中 · 查看进度":"查看校准建议";
        }
        String info=profile.mode==0?"使用 GPS 测速。选择其他来源可按转速估算车速。":
            "轮周 "+profile.mm+" mm   ·   减速比 "+profile.ratio+(profile.poles>1?"   ·   极对数 "+profile.poles:"");
        new DriveDialog.Builder(a).setTitle("仪表车速来源 · "+mode()).setMessage(info)
            .setSingleChoiceItems(choices,profile.mode,(d,i)->{
                if(!same(key))return;
                if(i==0)save(new WheelSpeed(0,profile.mm,profile.ratio,profile.poles));
                else if(i==3)assist(key);
                else edit(key,i);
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
            save(new WheelSpeed(mode,mm,factor,pairs));
            dialog.dismiss();
            a.tell(id==0&&!center.controller.autoRead()?"已保存，请开启自动读取":MODES[mode]+" · "+mm+" mm");
        });
    }
    private void assist(int key){
        int result=calibration==null?0:calibration.suggested;
        DriveDialog.Builder b=new DriveDialog.Builder(a).setTitle("GPS 辅助校准").setNegativeButton("关闭",null);
        if(result>0){
            b.setMessage("当前轮周长 "+profile.mm+" mm，建议 "+result+" mm。请停车核对后应用，减速比和极对数保持不变。")
                .setPositiveButton("应用建议",(d,i)->{
                    if(!same(key)||calibration==null||calibration.suggested!=result)return;
                    if(a.hub.riding()||rpm(SystemClock.elapsedRealtime())!=0){a.tell("请停车后应用");return;}
                    save(new WheelSpeed(profile.mode,result,profile.ratio,profile.poles));
                    a.tell("轮周长已更新为 "+result+" mm");
                });
        }else{
            b.setMessage("停车时开始，正常骑行时保持 GPS 和控制器连接。连续取得 8 组稳定的卫星速度和转速后，停车回到这里查看建议。只在内存比对速度，不自动修改设置。"+
                (calibration==null?"":"\n正在等待稳定数据。请检查转速、轮周长与减速比。"));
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
