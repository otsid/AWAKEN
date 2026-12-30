package local.roaddeck;

import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;

/** Phone-only, opt-in address lookup, independent of the Android map SDK. */
final class AmapWebPage {
    private final Main a;
    private final SecretStore store;
    private DriveDialog current;
    private AmapWeb pending;
    AmapWebPage(Main owner){a=owner;store=new SecretStore(a);}
    boolean configured(){return store.webKeySaved();}
    String status(){return !configured()?"未配置":store.webVerified()?"已验证":"已保存";}
    private boolean available(){return a.visible&&!a.isFinishing()&&!a.isDestroyed()&&!a.settings.cast.active();}
    private void show(DriveDialog dialog){show(dialog,null);}
    private void show(DriveDialog dialog,EditText sensitive){
        if(!available()){a.tell("请停止投屏后在手机上操作");return;}
        current=dialog;
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d->{
            if(sensitive!=null)sensitive.setText("");
            if(current==dialog){current=null;cancel();}
        });
        dialog.show();
    }
    private void cancel(){
        AmapWeb request=pending;
        pending=null;
        if(request!=null)new Thread(request::cancel,"amap-cancel").start();
    }
    void stop(){
        cancel();
        if(current!=null){current.dismiss();current=null;}
    }
    void settings(){
        if(!configured()){edit();return;}
        String state=store.webVerified()?"上次验证通过，地址查询可用。":"Key 已加密保存在本机。";
        show(new DriveDialog.Builder(a).setTitle("高德 Web 服务 Key")
            .setMessage(state+"\n点击「验证 Key」会向高德发送 Key，查询一次「"+AmapWeb.SAMPLE+"」，可能计入配额。不会发送当前位置。")
            .setNeutralButton("更换或清除",(d,i)->edit())
            .setNegativeButton("查地址",(d,i)->ask(""))
            .setPositiveButton("验证 Key",(d,i)->lookup(null,true)).create());
    }
    private void clear(){
        show(new DriveDialog.Builder(a).setTitle("清除 Web 服务 Key？")
            .setMessage("仅移除本机的地址查询配置。其他地图设置保持不变。")
            .setNegativeButton("取消",null).setPositiveButton("删除",(d,i)->save(null)).create());
    }
    private boolean save(String key){
        try{store.saveWebKey(key);}
        catch(Exception ignored){a.tell("保存失败，请检查系统密钥库和可用空间");return false;}
        a.settings.refresh();
        if(key==null)a.tell("已清除 Web 服务 Key");
        return true;
    }
    private EditText field(String hint){
        EditText field=new EditText(a);
        field.setHint(hint);field.setSingleLine();
        field.setSaveEnabled(false);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        return field;
    }
    private void edit(){
        EditText field=field("32 位 Web 服务 Key");
        field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_ACTION_DONE);
        DriveDialog.Builder form=new DriveDialog.Builder(a).setTitle("高德 Web 服务 Key")
            .setMessage("仅用于手机查地址。请填本人 Web 服务 Key，勿填 Android、JS Key 或安全密钥。保存时不联网。")
            .setPasswordInput(field).setNegativeButton("取消",null).setPositiveButton("保存",null);
        if(configured())form.setNeutralButton("清除",(d,i)->clear());
        DriveDialog dialog=form.create();
        dialog.setOnShowListener(d->dialog.getButton(DriveDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!dialog.acceptsInput()||!available())return;
            String value=field.getText().toString().trim();
            if(!MapAccess.valid(value)){field.setError("请检查 32 位 Web 服务 Key");return;}
            if(save(value)){field.setText("");dialog.dismiss();settings();}
        }));
        field.setOnEditorActionListener((v,action,event)->{
            if(action!=EditorInfo.IME_ACTION_DONE)return false;
            return dialog.getButton(DriveDialog.BUTTON_POSITIVE).performClick();
        });
        show(dialog,field);
    }
    void ask(String text){
        EditText field=field("城市 + 街道门牌号或地标");
        field.setText(text);field.setSelection(text.length());
        DriveDialog dialog=new DriveDialog.Builder(a).setTitle("高德 · 查地址")
            .setMessage("点击查询会将地址和 Web 服务 Key 发给高德，可能计入配额。不会附带当前位置。")
            .setView(field).setNegativeButton("取消",null).setPositiveButton("查询",null).create();
        dialog.setOnShowListener(d->dialog.getButton(DriveDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!dialog.acceptsInput()||!available())return;
            String address=field.getText().toString().trim();
            if(!AmapWeb.validAddress(address)){field.setError("请输入一个详细地址或地标，限 120 字");return;}
            dialog.dismiss();lookup(address,false);
        }));
        show(dialog,field);
    }
    private void lookup(String address,boolean verifying){
        DriveDialog wait=new DriveDialog.Builder(a).setTitle(verifying?"正在验证 Key":"正在查询地址")
            .setMessage("正在等待高德返回结果…")
            .setNegativeButton("取消",(d,i)->cancel()).create();
        wait.setOnCancelListener(d->cancel());
        show(wait);
        if(!wait.acceptsInput())return;
        AmapWeb request=new AmapWeb();
        pending=request;
        new Thread(()->{
            String key=store.webKey();
            AmapWeb.Result result=verifying?request.verify(key):request.lookup(key,address);
            a.runOnUiThread(()->{
                if(pending!=request)return;
                pending=null;
                if(!wait.acceptsInput())return;
                wait.dismiss();
                if(!available())return;
                store.webVerified(result.verified);
                a.settings.refresh();
                if(verifying){
                    DriveDialog.Builder feedback=new DriveDialog.Builder(a).setNegativeButton("关闭",null);
                    if(result.verified){
                        feedback.setTitle("验证通过").setMessage("此 Key 可以使用高德 Web 服务查询地址。")
                            .setPositiveButton("查地址",(d,i)->ask(""));
                    }else{
                        feedback.setTitle("未能验证 Key").setMessage(result.error+"。已保留本机配置。")
                            .setPositiveButton("返回设置",(d,i)->settings());
                    }
                    show(feedback.create());
                }else if(result.error!=null){
                    show(new DriveDialog.Builder(a).setTitle("高德 · 查地址").setMessage(result.error)
                        .setNegativeButton("关闭",null).setPositiveButton("修改地址",(d,i)->ask(address)).create());
                }else if(result.places.length==1)confirm(result.places[0]);
                else{
                    String[] labels=new String[result.places.length];
                    for(int i=0;i<labels.length;i++)labels[i]=result.places[i].label;
                    show(new DriveDialog.Builder(a).setTitle("选择高德地址")
                        .setItems(labels,(d,i)->confirm(result.places[i])).setNegativeButton("取消",null).create());
                }
            });
        },"amap-address").start();
    }
    private void confirm(AmapWeb.Place place){
        Directions.Mode mode=a.travelMode();
        DriveDialog.Builder dialog=new DriveDialog.Builder(a).setTitle("确认目的地 · "+mode.label)
            .setNegativeButton("取消",null);
        if(a.installed(Directions.PACKAGES[Directions.AMAP])){
            dialog.setMessage(place.label+"\n\n按"+mode.title+"模式打开手机高德。请核对终点和出行方式，语音与偏航重算由高德处理。")
                .setNeutralButton("先看路线",(d,i)->handoff(place,mode,false))
                .setPositiveButton("高德导航",(d,i)->handoff(place,mode,true));
        }else dialog.setMessage(place.label+"\n\n请先安装手机高德地图再导航。");
        show(dialog.create());
    }
    private void handoff(AmapWeb.Place place,Directions.Mode mode,boolean navigate){
        if(!available())return;
        if(a.tryLaunchMap(Directions.AMAP,navigate?place.navigate(mode):place.route(mode)))return;
        // Never silently substitute driving for riding, or send a destination to another app.
        DriveDialog.Builder fallback=new DriveDialog.Builder(a).setNegativeButton("关闭",null);
        if(navigate&&a.installed(Directions.PACKAGES[Directions.AMAP])){
            fallback.setTitle("无法直接启动高德导航")
                .setMessage("可以在手机高德查看同一终点的"+mode.title+"路线，再手动开始导航。")
                .setPositiveButton("查看路线",(d,i)->handoff(place,mode,false));
        }else{
            fallback.setTitle("无法打开高德地图").setMessage("请检查手机是否已安装并启用高德地图，或更新后重试。");
        }
        show(fallback.create());
    }
}
