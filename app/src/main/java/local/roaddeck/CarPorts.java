package local.roaddeck;

import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.widget.TextView;
import local.roaddeck.PxcWire.Ports;

/** Local-only checks. A fresh user confirmation is required to start any projection. */
final class CarPorts {
    private static final String ZEEHO="com.cfmoto";
    private final Main a;
    private CarLinkMenu menu;
    private DriveDialog dialog;
    private TextView status;
    private Ports last;
    private boolean foreground,running;
    private int generation;
    private final Runnable refresh=this::check;

    CarPorts(Main host){a=host;}
    void attach(CarLinkMenu view){
        menu=view;
        a.timer.post(refresh);
    }
    void detach(){
        menu=null;
        if(dialog==null)reset();
    }
    void resume(){foreground=true;check();}
    void pause(){
        foreground=false;
        invalidate();
    }
    private void invalidate(){
        generation++;
        running=false;
        a.timer.removeCallbacks(refresh);
    }
    private void reset(){
        invalidate();
        last=null;
    }
    private boolean visible(){
        return foreground&&a.visible&&!a.isFinishing()&&!a.roadMap.driving()&&!a.settings.cast.active()
            &&(dialog!=null?dialog.acceptsInput():menu!=null&&a.screen==5);
    }
    private void check(){
        if(!visible()||running)return;
        a.timer.removeCallbacks(refresh);
        final int id=++generation;
        final java.net.InetAddress local=last==null?null:last.local;
        running=true;
        new Thread(()->{
            Ports result=PxcSession.previewPorts(local);
            a.timer.post(()->{
                if(id!=generation)return;
                running=false;
                if(!visible())return;
                last=result;
                if(menu!=null)menu.portWarning(result.blocked()?this::details:null);
                if(dialog!=null){
                    if(result.clear()){
                        dialog.dismiss();
                        a.tell("手机投屏端口已可用，请重新确认投屏");
                    }else{
                        status.setText(description(result));
                        TextView manage=dialog.getButton(DialogInterface.BUTTON_POSITIVE);
                        if(manage!=null)manage.setEnabled(result.blocked());
                    }
                }
                if(result.blocked()||dialog!=null&&!result.clear())
                    a.timer.postDelayed(refresh,2500);
            });
        },"RoadDeck-port-check").start();
    }
    private String description(Ports ports){
        if(!ports.blocked())return ports.problem();
        return ports.problem()+"。\n请结束其他应用的投屏，返回后自动复查。无法确认占用方，使用蓝牙钥匙时请勿强行停止极核。";
    }
    private void details(){
        if(last!=null&&last.blocked())show(last);
    }
    void show(Ports conflict){
        if(dialog!=null||!a.visible||a.isFinishing()||a.roadMap.driving())return;
        invalidate();
        last=conflict;
        status=a.label(description(conflict),16,Main.WHITE);
        status.setSingleLine(false);status.setMaxLines(6);
        DriveDialog.Builder builder=new DriveDialog.Builder(a).setTitle("投屏端口被占用")
            .setView(status).setNegativeButton("关闭",null)
            .setNeutralButton("投屏记录",(d,i)->PxcLog.show(a));
        boolean installed;
        try{a.getPackageManager().getApplicationInfo(ZEEHO,0);installed=true;}
        catch(android.content.pm.PackageManager.NameNotFoundException|SecurityException missing){installed=false;}
        if(installed)builder.setPositiveButton("极核应用管理",null);
        DriveDialog current=builder.create();
        dialog=current;
        current.setOnDismissListener(d->{
            if(dialog!=current)return;
            dialog=null;status=null;
            if(menu==null)reset();
            else check();
        });
        current.show();
        if(installed)current.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            if(current.acceptsInput()&&visible()&&last!=null&&last.blocked())
                a.open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+ZEEHO)));
        });
        check();
    }
}
