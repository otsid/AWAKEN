package local.roaddeck;

import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;
import android.media.*;
import android.os.SystemClock;
import android.provider.Settings;

/** Only the host owns Android capabilities. Templates receive actions, never a Context or coordinates. */
final class PlatformHub {
    final Main a;
    final AudioManager audio;
    final LocationManager gps;
    private boolean running;
    PlatformHub(Main owner){
        a=owner;amap=new AmapFix(this);
        audio=a.getSystemService(AudioManager.class);
        gps=a.getSystemService(LocationManager.class);
    }
    static QueueRoute.AudioPolicy playbackPolicy(int mode){
        switch(mode){
            case AudioManager.MODE_NORMAL:return QueueRoute.AudioPolicy.NORMAL;
            case AudioManager.MODE_IN_COMMUNICATION:
            case AudioManager.MODE_COMMUNICATION_REDIRECT:return QueueRoute.AudioPolicy.MANUAL_ONLY;
            // Ringtone, cellular calls, screening, redirected calls and unknown modes.
            default:return QueueRoute.AudioPolicy.BLOCKED;
        }
    }
    QueueRoute.AudioPolicy playbackPolicy(){return playbackPolicy(audio.getMode());}
    QueueRoute.AudioPolicy manualPlayback(){
        QueueRoute.AudioPolicy policy=playbackPolicy();
        if(!policy.manual())a.tell("来电或电话通话期间暂不点歌");
        return policy;
    }
    boolean busy(){return !playbackPolicy().automatic();}
    String output(){
        for(AudioDeviceInfo device:audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)){
            int t=device.getType();
            if(t==AudioDeviceInfo.TYPE_BLUETOOTH_A2DP||t==AudioDeviceInfo.TYPE_BLE_HEADSET||t==AudioDeviceInfo.TYPE_BLE_SPEAKER)
                return "蓝牙音频可用";
        }
        return "蓝牙设置";
    }
    void bluetooth(){a.open(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));}
    void dial(String number){
        if(number.isEmpty()){a.tell("请先输入号码");return;}
        a.open(new Intent(Intent.ACTION_DIAL,android.net.Uri.fromParts("tel",number,null)));
    }
    private static final String[] PROVIDERS={LocationManager.GPS_PROVIDER,"fused",LocationManager.NETWORK_PROVIDER};
    private static final int NATIVE_SOURCES=3,SOURCE_COUNT=4;
    private final Location[] fixes=new Location[SOURCE_COUNT];
    private final FixPolicy.Sample[] samples=new FixPolicy.Sample[SOURCE_COUNT];
    private final boolean[] registered=new boolean[NATIVE_SOURCES];
    private FixPolicy.Sample current;
    private Location point;
    private final AmapFix amap;
    private long startedAt,firstGps=-1,lastUsedTime;
    private final MotionGate motion=new MotionGate();
    private Location anchor;
    private long motionTime=-1;
    private double comparisonKmh=-1;
    long comparisonTime(){return motionTime;}
    double comparisonSpeed(long now){
        return running&&motionTime>=0&&now>=motionTime&&now-motionTime<=1500?comparisonKmh:-1;
    }
    private int motionSource=-1,shownSpeed=-1;
    private void resetMotion(){
        motion.reset();motionTime=-1;motionSource=-1;shownSpeed=-1;anchor=null;
        if(a.vehicle!=null)a.vehicle.wheel.interruptLearning();
        a.prev=null;
    }
    boolean riding(){return motion.moving()&&shownSpeed>0;}
    private String locationLabel="定位";
    void speedLabel(String label){locationLabel=label;refreshSpeed();}
    // Display only. Motion, recording and navigation still depend on GNSS.
    void refreshSpeed(){
        if(a.speed==null||a.status==null)return;
        int gpsSpeed=running&&motionTime>=0&&SystemClock.elapsedRealtime()-motionTime<=FixPolicy.SPEED_MS?shownSpeed:-1;
        int wheel=a.vehicle==null?-1:a.vehicle.wheel.display(gpsSpeed);
        int km=wheel>=0?wheel:gpsSpeed;
        PressFeedback.text(a.speed,km<0?"—":Integer.toString(km));
        PressFeedback.text(a.status,wheel>=0?a.vehicle.wheel.sourceLabel()+" · "+locationLabel:locationLabel);
    }
    private void reportSpeed(FixPolicy.Sample sample,Location fix,long now){
        if(!sample.speed(now,fix.hasSpeed(),fix.getSpeed())){
            resetMotion();return;
        }
        if(motionSource!=sample.source){resetMotion();motionSource=sample.source;}
        if(sample.time>motionTime){
            motionTime=sample.time;
            float error=fix.hasSpeedAccuracy()?fix.getSpeedAccuracyMetersPerSecond():Float.NaN;
            float delta=anchor==null?0:fix.distanceTo(anchor);
            shownSpeed=motion.observe(sample.time,fix.getSpeed(),error,fix.getAccuracy(),delta);
            comparisonKmh=fix.isFromMockProvider()||shownSpeed<0?-1:fix.getSpeed()*3.6;
            if(motion.replaceAnchor())anchor=new Location(fix);
            if(a.vehicle!=null){
                if(motion.moving()&&!fix.isFromMockProvider())
                    a.vehicle.wheel.gps(now,sample.time,fix.getSpeed(),fix.getAccuracy(),
                        fix.hasSpeedAccuracy()?fix.getSpeedAccuracyMetersPerSecond():0);
                else a.vehicle.wheel.interruptLearning();
            }
            if(shownSpeed>0&&motion.moving())a.record(fix);
            else a.prev=null;
        }
    }
    private int inView,used,amapErrors;
    private boolean observing,lastKnownStyle,amapActive,amapFallback;
    private final android.location.GnssStatus.Callback satellites=new android.location.GnssStatus.Callback(){
        @Override public void onSatelliteStatusChanged(android.location.GnssStatus data){
            if(!running)return;
            inView=data.getSatelliteCount();used=0;
            for(int i=0;i<inView;i++)if(data.usedInFix(i))used++;
            lastUsedTime=SystemClock.elapsedRealtime();
        }
    };
    private final Runnable pulse=new Runnable(){
        @Override public void run(){
            if(!running)return;
            if(!permitted()){stop();a.reset("请开启精确定位");return;}
            publish();
            a.timer.postDelayed(this,1000);
        }
    };
    private boolean permitted(){return a.checkSelfPermission(Main.FINE)==0&&a.prefs.getBoolean("gps",false);}
    private boolean enabled(int i){
        try{return gps.isProviderEnabled(PROVIDERS[i]);}
        catch(RuntimeException unavailable){return false;}
    }
    private int index(String provider){
        for(int i=0;i<PROVIDERS.length;i++)if(PROVIDERS[i].equals(provider))return i;
        return -1;
    }
    private void subscribe(int i){
        if(registered[i]||!enabled(i))return;
        try{
            // Keep stationary fixes coming. A 25 m displacement filter stalled indoor fallback.
            gps.requestLocationUpdates(PROVIDERS[i],i==0?1000:i==1?4000:10000,0,a,android.os.Looper.getMainLooper());
            registered[i]=true;
        }catch(IllegalArgumentException|SecurityException unavailable){return;}
        try{receive(i,gps.getLastKnownLocation(PROVIDERS[i]),true,i==0);}
        catch(IllegalArgumentException|SecurityException ignored){}
    }
    private boolean systemOnly;
    void systemOnly(boolean value){
        if(systemOnly==value)return;
        systemOnly=value;
        if(amapActive||!value&&amapWanted())reload();
    }
    private boolean amapWanted(){
        return !systemOnly&&a.prefs.getBoolean("location.amap",false)
                &&a.roadMap!=null&&a.roadMap.enabled();
    }
    void reload(){
        if(running){stop();start();}
    }
    void start(){
        if(!permitted()){
            stop();a.reset(a.prefs.getBoolean("gps",false)?"点击授权精确位置":"点击开启车速");return;
        }
        if(running){
            if(!amapActive)for(int i=0;i<NATIVE_SOURCES;i++)subscribe(i);
            publish();return;
        }
        startedAt=SystemClock.elapsedRealtime();firstGps=-1;inView=used=0;lastUsedTime=0;
        amapErrors=0;amapFallback=false;amapActive=false;
        running=true;
        String amapKey=amapWanted()?a.roadMap.locationKey():null;
        if(amapKey!=null&&amap.start(amapKey))amapActive=true;
        if(!amapActive)for(int i=0;i<NATIVE_SOURCES;i++)subscribe(i);
        if(!amapActive&&!registered[0]&&!registered[1]&&!registered[2]){
            running=false;clear();a.reset("点击打开系统定位");return;
        }
        if(!observing)try{observing=gps.registerGnssStatusCallback(satellites,a.timer);}
        catch(RuntimeException ignored){}
        a.timer.removeCallbacks(pulse);pulse.run();
    }
    void providerChanged(String provider,boolean on){
        int i=index(provider);if(i<0||!running||amapActive)return;
        if(!on){
            samples[i]=null;fixes[i]=null;
            if(i==0){used=inView=0;lastUsedTime=0;}
            if(!enabled(0)&&!enabled(1)&&!enabled(2)){clear();a.reset("点击打开系统定位");}
        }else subscribe(i);
        publish();
    }
    private void clear(){
        resetMotion();current=null;point=null;
        for(int i=0;i<SOURCE_COUNT;i++){fixes[i]=null;samples[i]=null;}
        if(a.roadMap!=null)a.roadMap.forgetFix();
    }
    // Keep only an in-memory, timestamped hint on pause. No background listeners.
    void suspend(){
        resetMotion();running=false;a.timer.removeCallbacks(pulse);
        amap.stop();amapActive=false;
        try{gps.removeUpdates(a);}catch(SecurityException ignored){}
        if(observing)try{gps.unregisterGnssStatusCallback(satellites);}catch(RuntimeException ignored){}
        observing=false;current=null;point=null;
        if(a.roadMap!=null)a.roadMap.forgetFix();
        for(int i=0;i<SOURCE_COUNT;i++){
            if(i<NATIVE_SOURCES)registered[i]=false;
            FixPolicy.Sample old=samples[i];
            if(old!=null)samples[i]=new FixPolicy.Sample(i,old.time,old.accuracy,true,old.gnss);
        }
        if(!permitted())clear();
    }
    void stop(){suspend();clear();}
    void accept(Location fix){
        if(!running||!permitted()||fix==null||amapActive)return;
        int i=index(fix.getProvider());if(i<0||!registered[i])return;
        receive(i,fix,false,i==0);publish();
    }
    boolean acceptsAmap(){return running&&permitted()&&amapActive;}
    void amapError(boolean fatal){
        amapErrors++;
        if(fatal||amapErrors>=12)fallbackToSystem();
    }
    void amapPoint(Location fix,boolean cache,boolean gnss){
        amapErrors=0;
        receive(FixPolicy.AMAP,fix,cache,gnss);publish();
    }
    private void fallbackToSystem(){
        if(!amapActive)return;
        resetMotion();amapActive=false;amapFallback=true;
        amap.stop();
        for(int i=0;i<NATIVE_SOURCES;i++)subscribe(i);
        // Do not connect a GCJ fused point directly to the previous WGS/GPS distance filter.
        a.prev=null;
        a.tell("高德融合暂不可用，已切换系统定位");
        publish();
    }
    private void receive(int i,Location fix,boolean cache,boolean gnss){
        if(fix==null||!fix.hasAccuracy()||!Directions.valid(fix.getLatitude(),fix.getLongitude()))return;
        long now=SystemClock.elapsedRealtime(),time=fix.getElapsedRealtimeNanos()/1000000;
        FixPolicy.Sample fresh=new FixPolicy.Sample(i,time,fix.getAccuracy(),cache||time<startedAt,gnss);
        if(!FixPolicy.replaces(fresh,samples[i],now))return;
        Location copy=new Location(fix);
        samples[i]=fresh;fixes[i]=copy;
        if(firstGps<0&&fresh.precise(now))firstGps=Math.max(0,now-startedAt);
    }
    private void publish(){
        if(!running)return;
        long now=SystemClock.elapsedRealtime();
        FixPolicy.Sample next=null;
        for(int i=0;i<SOURCE_COUNT;i++){
            if(samples[i]!=null&&!samples[i].usable(now)){samples[i]=null;fixes[i]=null;}
            boolean sourceActive=i==FixPolicy.AMAP?amapActive:registered[i];
            if(sourceActive&&FixPolicy.prefer(samples[i],next,now))next=samples[i];
        }
        if(next==null){
            resetMotion();
            if(current!=null&&a.roadMap!=null)a.roadMap.forgetFix();
            current=null;point=null;
            if(!amapActive&&!enabled(0)&&!enabled(1)&&!enabled(2))a.reset("点击打开系统定位");
            else if(amapActive&&amapErrors>0)a.reset("高德融合定位中 · 等待网络或卫星");
            else if(!amapActive&&(!registered[0]||!enabled(0)))a.reset("正在网络定位");
            else if(inView>0&&now-lastUsedTime<5000)a.reset("搜星 "+used+"/"+inView+" · "+((now-startedAt)/1000)+"秒");
            else a.reset(now-startedAt<12000?"正在定位":"信号弱 · 靠近窗边");
            return;
        }
        boolean changed=next!=current || lastKnownStyle!=next.lastKnown(now);
        lastKnownStyle=next.lastKnown(now);
        current=next;point=fixes[next.source];
        if(changed&&a.roadMap!=null)a.roadMap.fix(point);
        reportSpeed(next,point,now);
        String type;
        if(next.lastKnown(now))type="上次位置";
        else if(next.source==FixPolicy.AMAP)type=next.gnss?"高德 GPS":"高德融合";
        else type=next.source==0?"GPS":next.source==1?"系统融合":"网络定位";
        speedLabel(type+" ±"+Math.max(1,Math.round(next.accuracy))+"米");
    }
    Location latest(boolean exact){
        if(!running||!permitted()||point==null||current==null)return null;
        long now=SystemClock.elapsedRealtime();
        if(!current.usable(now)||exact&&!current.precise(now))return null;
        return new Location(point);
    }
    void details(){
        long now=SystemClock.elapsedRealtime();
        String age=current==null?"尚无可用位置":(current.cached?"缓存位置":"最近定位")+" · "+Math.max(0,(now-current.time)/1000)+" 秒前 · ±"+Math.round(current.accuracy)+" 米";
        String sky=observing&&now-lastUsedTime<5000?"卫星参与定位 "+used+" / 可见 "+inView:"暂无卫星统计";
        String mode=amapActive?"高德高精度融合定位":amapFallback?"高德不可用 · 已回退系统定位":"系统 GPS / 网络定位";
        String ttff=firstGps<0?"尚未取得精确 GPS":String.format(java.util.Locale.CHINA,"本次首次精确定位 %.1f 秒",firstGps/1000.0);
        new DriveDialog.Builder(a).setTitle("定位状态").setMessage(mode+"\n"+age+"\n"+sky+"\n"+ttff+"\n\nGPS 车速由卫星测速和位移共同确认。可在控制器页选择轮速估算，仅影响仪表显示。网络与缓存位置不计里程。")
            .setPositiveButton("知道了",null).setNeutralButton("系统定位",(d,i)->a.open(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))).show();
    }
    void stopAll(){stop();}
}
