package local.roaddeck;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** One local report per transport. Only fixed app messages, no peer data or exception text. */
final class PxcLog {
    private static final String WIFI="pxc.wifi",DIRECT="pxc.direct",GROUP="pxc.group";
    private final SharedPreferences prefs;
    private final String key;
    private final long start=SystemClock.elapsedRealtime();
    private Ae5Keys.PanelInput keys;
    private final PxcDiagnostics progress=new PxcDiagnostics();
    private final String header;
    private static final String LAST="pxc.last",PANEL="geometry.keys";
    private boolean ended;
    private String conclusion="";
    private final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable flush=this::persist;
    private boolean queued;
    private synchronized void persist(){
        queued=false;
        String report=progress.report(keys==null?"":keys.receipt(),conclusion);
        prefs.edit().putString(LAST,key).putString(key,header+"\n"+report).apply();
    }

    PxcLog(Context context,boolean direct,String route){
        prefs=store(context);
        key=direct?DIRECT:WIFI;
        header=stamp()+"  "+route;
        step("设备 " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL
                + " · Android " + android.os.Build.VERSION.RELEASE + " · API " + android.os.Build.VERSION.SDK_INT);
        step("[preflight] 用户已确认投屏，准备检查连接");
    }
    private static SharedPreferences store(Context context){
        return context.getSharedPreferences("ae5.trial",Context.MODE_PRIVATE);
    }
    private static String stamp(){
        return new SimpleDateFormat("MM-dd HH:mm:ss",Locale.ROOT).format(new Date());
    }
    static void group(Context context,String message){
        SharedPreferences prefs=store(context);
        String previous=prefs.getString(GROUP,"");
        if(previous.length()>4096)previous=previous.substring(previous.indexOf('\n',previous.length()-3072)+1);
        String entry=stamp()+"  [network] "+message;
        prefs.edit().putString(GROUP,previous.isEmpty()?entry:previous+"\n"+entry).apply();
    }
    static void beginGroup(Context context,String message){
        store(context).edit().putString(GROUP,stamp()+"  [network] "+message).apply();
    }
    static void setup(Context context,String message){
        store(context).edit().putString("pxc.setup",stamp()+"  [preflight] 准备 · "+message).apply();
    }
    String notice(){return progress.notice();}
    synchronized void request(String source,PxcWire.Output output){
        if(!ended)progress.request(source,output);
    }
    synchronized void keys(Ae5Keys.PanelInput input){
        if(!ended)keys=input;
    }
    synchronized void sentKey(String action){
        if(ended)return;
        progress.sentKey(action);schedule();
    }
    synchronized void input(int w,int h,int fps){
        if(!ended)progress.input(w,h,fps);
    }
    synchronized void pause(boolean waiting){
        if(!ended)progress.pause(waiting);
    }
    synchronized void media(PxcWire.Profile profile){
        if(!ended)progress.media(profile);
    }
    synchronized void encoder(PxcWire.Profile profile){
        if(!ended)progress.encoder(profile);
    }
    synchronized void sent(long now,int bytes,long cost,long updates,PxcDiagnostics.Timing timing){
        if(ended||!progress.sent(now,bytes,cost,updates,timing))return;
        String interval=progress.interval();
        if(!interval.isEmpty())progress.append(now-start,"[frame] "+interval);
        schedule();
    }
    synchronized void beginRetry(){
        if(ended)return;
        progress.begin();
        step("[reconnect] 重新检查本次连接");
    }
    synchronized void discovery(PxcDiagnostics.Result result){
        if(ended)return;
        progress.discovery(result);
        step("[discovery] "+result.describe());
    }
    synchronized void fallbackPort(int port){
        if(!ended)progress.fallbackPort(port);
    }
    synchronized void mark(PxcDiagnostics.Event event,String message){
        if(ended)return;
        progress.mark(event);
        step(message);
    }
    synchronized void step(String message){
        if(ended)return;
        progress.append(SystemClock.elapsedRealtime()-start,message);
        schedule();
    }
    private void schedule(){
        if(!queued){queued=true;handler.postDelayed(flush,1000);}
    }
    synchronized void end(String message){
        if(ended)return;
        step(message);
        progress.finish();
        conclusion=message;
        ended=true;
        handler.removeCallbacks(flush);
        persist();
    }
    static void panelKeys(Context context,String summary){
        store(context).edit().putString(PANEL,stamp()+"  几何面板 · 五键\n"+summary).apply();
    }
    static void show(Main a){
        SharedPreferences prefs=store(a);
        StringBuilder text=new StringBuilder();
        String panel=prefs.getString(PANEL,"");
        String last=prefs.getString(LAST,"");
        if(DIRECT.equals(last)||WIFI.equals(last)){
            String recent=prefs.getString(last,"");
            if(!recent.isEmpty())text.append("最近一次投屏尝试\n").append(recent).append("\n\n");
        }
        if(!panel.isEmpty())text.append(panel).append("\n\n");
        for(String key:new String[]{"pxc.setup",GROUP,DIRECT,WIFI}){
            if(key.equals(last))continue;
            String report=prefs.getString(key,"");
            if(!report.isEmpty())text.append(report).append("\n\n");
        }
        String report=text.toString().trim();
        DriveDialog.Builder dialog=new DriveDialog.Builder(a).setTitle("投屏记录")
            .setNegativeButton("关闭",null);
        if(report.isEmpty())dialog.setMessage("暂无记录。请先在仪表开启投屏，连接车机热点或使用 Wi-Fi 直连，再点「开始投屏」。");
        else dialog.setMessage(report).setPositiveButton("复制记录",(d,i)->{
            ClipboardManager cb=a.getSystemService(ClipboardManager.class);
            cb.setPrimaryClip(ClipData.newPlainText("AE5 投屏记录",report));
            a.tell("已复制投屏记录");
        });
        dialog.show();
    }
}
