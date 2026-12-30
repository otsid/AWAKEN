package local.roaddeck;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.*;
import java.lang.ref.WeakReference;

/** One user-started projection session. All ownership changes run on the main thread. */
public final class CastService extends Service {
    private static final String CHANNEL="ae5_cast",STOP="local.roaddeck.STOP_CAST";
    private static final int NOTICE=38625;
    private static WeakReference<CastPanel> owner=new WeakReference<>(null);
    private static int generation;
    private int session;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock cpu;
    private WifiManager.WifiLock wifi;
    private Notification.Builder notification;
    private String description,shownStats="";
    // Refresh the existing ongoing notification only. Denied notifications
    // must never stop a stream or interfere with its Stop action.
    private void showStats(String stats){
        if(notification==null||stats.equals(shownStats))return;
        shownStats=stats;
        String text=stats.isEmpty()?description:stats;
        try{
            notification.setContentText(text).setStyle(new Notification.BigTextStyle()
                .bigText(stats.isEmpty()?description:stats+"\n"+description));
            getSystemService(NotificationManager.class).notify(NOTICE,notification.build());
        }catch(RuntimeException unavailable){notification=null;}
    }

    static boolean begin(Main a,CastPanel panel){
        if(owner.get()!=null)return false;
        owner=new WeakReference<>(panel);
        try{
            a.startForegroundService(new Intent(a,CastService.class)
                .putExtra("session",++generation)
                .putExtra("location",panel.dashboard()&&a.checkSelfPermission(Main.FINE)==0&&a.prefs.getBoolean("gps",false)));
            return true;
        }catch(RuntimeException denied){
            owner.clear();return false;
        }
    }
    static void end(Main a,CastPanel panel){
        if(owner.get()!=panel)return;
        owner.clear();
        a.stopService(new Intent(a,CastService.class));
    }
    private CastPanel panel(){return session==generation?owner.get():null;}
    private final Runnable check=new Runnable(){
        @Override public void run(){
            CastPanel p=panel();
            if(p==null){stopSelf();return;}
            if(!p.streaming()){p.stalled();return;}
            // Renew only while the receiver is consuming frames, including blocked socket writes.
            cpu.acquire(30000);
            showStats(p.castStats());
            timer.postDelayed(this,3000);
        }
    };
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        int token=intent==null?0:intent.getIntExtra("session",0);
        if(token!=generation||owner.get()==null){
            if(owner.get()==null)stopSelfResult(id);
            return START_NOT_STICKY;
        }
        session=token;
        if(STOP.equals(intent.getAction())){
            panel().stopDesktop();return START_NOT_STICKY;
        }
        try{
            NotificationManager manager=getSystemService(NotificationManager.class);
            manager.createNotificationChannel(new NotificationChannel(CHANNEL,"AE5 桌面投屏",NotificationManager.IMPORTANCE_LOW));
            PendingIntent stop=PendingIntent.getService(this,token,new Intent(this,CastService.class)
                .setAction(STOP).putExtra("session",token),PendingIntent.FLAG_IMMUTABLE);
            shownStats="";
            description=panel().mirroring()?"正在共享手机画面 · 点击停止投屏结束共享":
                panel().pattern()?"动态测试图 · 不采集屏幕":panel().carPlus()?panel().hostTitle()+" · 声音跟随手机输出 · 仪表五键":"AWAKEN · 后台和息屏时继续投屏";
            Notification.Builder builder=new Notification.Builder(this,CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_share).setContentTitle(panel().panelLink()?"正在向几何面板发送 AWAKEN 桌面":panel().link()?"AWAKEN Link 正在发送桌面":panel().wifi()?"AE5 无线投屏中":"AE5 USB 投屏中")
                .setContentText(description).setOnlyAlertOnce(true).setOngoing(true)
                .addAction(new Notification.Action.Builder(null,"停止投屏",stop).build());
            notification=builder;
            if(Build.VERSION.SDK_INT>=31)builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
            boolean location=intent.getBooleanExtra("location",false);
            if(Build.VERSION.SDK_INT>=29){
                int type=ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
                if(panel().mirroring())type|=ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
                if(panel().carPlus())type|=ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK;
                if(location)type|=ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
                startForeground(NOTICE,builder.build(),type);
            }else startForeground(NOTICE,builder.build());
            if(panel().mirroring()){
                panel().foregroundReady();
                if(panel()==null)return START_NOT_STICKY;
            }
            if(cpu==null){
                cpu=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"RoadDeck:AE5");
                cpu.setReferenceCounted(false);
            }
            cpu.acquire(30000);
            if(panel().wifi()&&wifi==null){
                WifiManager wm=getApplicationContext().getSystemService(WifiManager.class);
                if(wm!=null){
                    int mode=WifiManager.WIFI_MODE_FULL_HIGH_PERF;
                    try{
                        wifi=wm.createWifiLock(mode,"RoadDeck:AE5Cast");
                        wifi.setReferenceCounted(false);
                        wifi.acquire();
                    }catch(RuntimeException denied){wifi=null;}
                }
            }
            timer.removeCallbacks(check);
            check.run();
        }catch(RuntimeException denied){
            CastPanel p=panel();
            if(p!=null)p.failed();
            stopSelfResult(id);
        }
        return START_NOT_STICKY;
    }
    @Override public void onDestroy(){
        timer.removeCallbacks(check);
        if(cpu!=null&&cpu.isHeld())cpu.release();
        if(wifi!=null&&wifi.isHeld())wifi.release();
        wifi=null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        CastPanel p=panel();
        if(p!=null)p.stopDesktop();
        super.onDestroy();
    }
}
