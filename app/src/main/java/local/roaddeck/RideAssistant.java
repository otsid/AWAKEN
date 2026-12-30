package local.roaddeck;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.location.Location;
import android.os.SystemClock;
import java.util.ArrayDeque;
import java.util.Locale;

/** Coordinates a single opted-in vehicle and its verified BLE devices on the UI thread. */
final class RideAssistant {
    private static final String SLOT="rides.auto.binding";
    private final Main a;
    private final VehicleCenter center;
    private final VehicleCloudPage page;
    private final RideJournal journal;
    private final SecretStore secrets;
    private final RidePolicy policy=new RidePolicy();
    private String binding;
    private final int[] limits={20,0,0,100,100};
    private static final String[] LABELS={"低电量","保护板温度","单体压差","前轮低压","后轮低压"};
    private static final int[][] OPTIONS={
        {0,5,10,15,20,25,30},{0,40,45,50,55,60,65,70},{0,30,50,80,100,150,200},
        {0,100,125,150,175,180,190,200,210,220,230,240,250,260,270,280,290,300},
        {0,100,125,150,175,180,190,200,210,220,230,240,250,260,270,280,290,300}
    };
    private int revision,flags;
    private String currentAlert="";
    private boolean loading,gap;
    private String problem="";
    private final Banner banner=new Banner();
    private static final class Fix {
        final Location location;
        final float metres;
        final long wall;
        Fix(Location fix,float segment,long wall){location=new Location(fix);metres=segment;this.wall=wall;}
    }
    private final ArrayDeque<Fix> pending=new ArrayDeque<>();

    RideAssistant(VehicleCenter center,SecretStore secrets){
        this.center=center;this.secrets=secrets;a=center.a;page=center.imports;journal=page.journal;
        binding=secrets.get(SLOT);
        for(int i=0;i<limits.length;i++)limits[i]=a.prefs.getInt("ride.limit."+i,limits[i]);
    }
    private boolean gps(){return a.prefs.getBoolean("gps",false)&&a.checkSelfPermission(Main.FINE)==0;}
    private boolean sameVehicle(){return RidePolicy.matches(binding,page.rideKey());}
    private boolean connected(VehicleLink link){
        return link.rideConnected()&&RidePolicy.confirmed(binding,link.address());
    }
    private boolean connected(){
        return sameVehicle()&&(connected(center.battery)||connected(center.controller));
    }
    String confirmedBoard(){
        return sameVehicle()&&center.battery.bound()&&RidePolicy.confirmed(binding,center.battery.address())?
            center.battery.address():"";
    }
    private boolean canStart(){
        return center.foreground&&a.dashboardActive()&&RidePolicy.canStart(a.screen,!a.dialogs.isEmpty())
                &&gps()&&connected();
    }
    private String state(){
        if(journal.automatic())return policy.interrupted()?"记录暂停，等待蓝牙重连":"自动记录中";
        if(journal.recording())return "手动记录中";
        if(binding==null)return "自动记录已关闭";
        if(!sameVehicle())return "主车已变化，请重新设置";
        if(!gps())return "等待精确定位授权及仪表定位";
        if(!problem.isEmpty())return problem;
        if(policy.paused(SystemClock.elapsedRealtime()))return "手动结束后暂停自动启动 3 分钟";
        if(!connected())return "等待已确认的蓝牙设备";
        return loading?"正在检查历史记录":"等待持续移动";
    }
    void point(Location fix,float segment){
        long wall=System.currentTimeMillis();
        if(journal.recording()&&!journal.automatic()){journal.point(fix,segment,wall);return;}
        if(binding==null||!problem.isEmpty())return;
        long now=SystemClock.elapsedRealtime();
        if(journal.automatic()){
            if(!continueAuto(now))return;
            policy.movement(now,fix.getSpeed(),segment);
            journal.point(fix,gap?0:segment,wall);
            gap=false;return;
        }
        if(!canStart()){cancelStart(false);return;}
        boolean start=policy.movement(now,fix.getSpeed(),segment);
        if(policy.count()<=1)pending.clear();
        if(policy.count()==0)return;
        if(pending.size()>=24)pending.removeFirst();
        pending.addLast(new Fix(fix,segment,wall));
        if(start&&!loading){
            loading=true;
            journal.prepareAuto(page.rideBrand(),page.rideLabel(),page.rideKey(),++revision);
        }
    }
    boolean acceptStart(int ticket,String key,String error){
        if(ticket!=revision)return false;
        loading=false;
        if(!canStart()||!page.rideKey().equals(key)||pending.isEmpty()
                ||policy.shouldFinish(SystemClock.elapsedRealtime(),true)){
            cancelStart(false);return false;
        }
        if(!error.isEmpty()){
            problem=error;notice(error,true);
            cancelStart(false);return false;
        }
        return true;
    }
    void started(){
        for(Fix fix:pending)journal.point(fix.location,fix.metres,fix.wall);
        pending.clear();notice("已开始记录 · "+page.rideLabel(),false);
    }
    void cancelStart(boolean manual){
        revision++;loading=false;gap=false;pending.clear();policy.reset(SystemClock.elapsedRealtime(),manual);
    }
    private boolean continueAuto(long now){
        boolean linked=connected();
        if(!sameVehicle()||!gps()||policy.shouldFinish(now,linked)){
            journal.finish();notice("自动记录已结束",false);return false;
        }
        if(!linked)gap=true;
        return linked;
    }
    boolean lowTire(boolean front,Double bar){
        return RidePolicy.lowPressure(bar,limits[front?3:4]);
    }
    void suspend(){
        cancelStart(false);
        hideNotice();
    }
    void tick(){
        long now=SystemClock.elapsedRealtime();
        if(binding!=null){
            if(journal.automatic())continueAuto(now);
            else if((loading||policy.count()>0)&&!canStart())cancelStart(false);
        }
        AntStatus live=center.battery.sample();
        BatteryReadout cloud=BatteryReadout.choose(null,page.primaryReading(),now);
        TireLog.Sample tires=page.zeehoPrimary()&&page.zeehoConfigured()?center.tires.recentCloud(System.currentTimeMillis()):null;
        flags=RidePolicy.alerts(live==null?cloud.percent:live.percent,live==null?null:live.temperature,
            live==null?-1:live.spreadMv,tires==null?null:tires.front,tires==null?null:tires.rear,limits);
        int changed=policy.announce(flags,now);
        currentAlert=flags==0?"":describe(flags,live,cloud,tires);
        if(changed!=0)notice(changed==flags?currentAlert:describe(changed,live,cloud,tires),true);
        else if(banner.warning&&flags==0&&problem.isEmpty())hideNotice();
    }
    private String describe(int mask,AntStatus live,BatteryReadout cloud,TireLog.Sample tires){
        StringBuilder text=new StringBuilder();
        for(int i=0;i<limits.length;i++)if((mask&(1<<i))!=0){
            if(text.length()>0)text.append(" · ");
            if(i>=3||i==0&&live==null)text.append("云端");
            text.append(LABELS[i]).append(" ");
            if(i==0)text.append(live==null?cloud.percent:live.percent).append("%");
            else if(i==1)text.append(live.temperature).append("°C");
            else if(i==2)text.append(live.spreadMv).append(" mV");
            else text.append(String.format(Locale.ROOT,"%.2f bar",i==3?tires.front:tires.rear));
        }
        return text.toString();
    }
    private String format(int i,int value){
        if(value==0)return "关";
        if(i>=3)return "低于 "+String.format(Locale.ROOT,"%.2f bar",value/100.0);
        return (i==0?"≤ ":"≥ ")+value+(i==0?"%":i==1?" °C":" mV");
    }
    void show(){
        String[] rows=new String[6];
        rows[0]="自动记录 · "+(binding==null?"关":"开")+"\n"+state();
        for(int i=0;i<limits.length;i++)rows[i+1]=LABELS[i]+"\n"+format(i,limits[i]);
        new DriveDialog.Builder(a).setTitle("骑行助手")
            .setMessage("点选项目调整提醒。胎压、温度和压差请按车辆及电池说明设置。云端读数可能滞后，提醒仅供参考。")
            .setItems(rows,(d,i)->{if(i==0)configure();else threshold(i-1);})
            .setNegativeButton("关闭",null).setPositiveButton("骑行状态",(d,i)->status()).show();
    }
    private void threshold(int index){
        int[] values=OPTIONS[index];String[] labels=new String[values.length];
        for(int i=0;i<labels.length;i++)labels[i]=format(index,values[i]);
        new DriveDialog.Builder(a).setTitle(LABELS[index]+" · 当前"+format(index,limits[index]))
            .setItems(labels,(d,i)->{
                limits[index]=values[i];
                a.prefs.edit().putInt("ride.limit."+index,values[i]).apply();
                tick();show();
            }).setNegativeButton("返回",(d,i)->show()).show();
    }
    void status(){
        String alert=currentAlert.isEmpty()?"当前没有触发提醒":currentAlert;
        DriveDialog.Builder b=new DriveDialog.Builder(a).setTitle("骑行状态")
            .setMessage("主车 · "+page.rideLabel()+"\n"+state()+"\n"+alert+
                "\n主车电量自动刷新 · "+(page.autoEnabled()?"前台和投屏期间":"关")+
                "\n无数据或数据过期时不触发提醒。")
            .setNegativeButton("关闭",null).setNeutralButton("骑行助手",(d,i)->show());
        if(journal.recording())b.setPositiveButton("结束记录",(d,i)->journal.stop());
        b.show();
    }
    private String devices(){
        return (center.battery.bound()?center.battery.address():"")+"|"+
               (center.controller.bound()?center.controller.address():"")+"|";
    }
    private void configure(){
        if(binding!=null){
            new DriveDialog.Builder(a).setTitle("关闭自动骑行记录？")
                .setMessage("当前自动行程会结束并保存。手动记录不受影响。")
                .setPositiveButton("关闭自动记录",(d,i)->{
                    secrets.remove(SLOT);binding=null;problem="";
                    if(journal.automatic())journal.finish();
                    cancelStart(false);show();
                }).setNegativeButton("返回",(d,i)->show()).show();
            return;
        }
        String key=page.rideKey(),ids=devices();
        String need=key.isEmpty()?"请先在「车辆选择」设定主车":!gps()?"请先开启仪表定位并允许精确定位":
            !center.battery.bound()&&!center.controller.bound()?"请先绑定保护板或控制器":"";
        if(!need.isEmpty()){a.tell(need);return;}
        String devices=(center.battery.bound()?"保护板 "+center.battery.suffix()+"  ":"")+
            (center.controller.bound()?"控制器 "+center.controller.suffix():"");
        new DriveDialog.Builder(a).setTitle("为当前主车开启自动记录？")
            .setMessage("请确认以下设备均属于当前"+page.rideLabel()+"主车。\n"+devices+
                "\n在桌面、导航或音乐页，任一确认设备已连接，连续 3 个有效定位点达到 8 km/h 且累计移动 20 米后开始。3 分钟无移动或断连 45 秒结束。"+
                "前台和投屏息屏时均可记录，轨迹与已确认保护板的能耗报告仅在本机加密保存。可在骑行助手关闭。")
            .setNegativeButton("取消",null).setPositiveButton("确认开启",(d,i)->{
                if(!key.equals(page.rideKey())||!ids.equals(devices())||!gps()){a.tell("车辆或权限已变化，请重新确认");return;}
                try{
                    String target=key+"|"+ids;
                    secrets.put(SLOT,target);binding=target;problem="";show();
                }catch(Exception bad){a.tell("无法加密保存，自动记录未开启");}
            }).show();
    }
    private PressFeedback.Tween slide;
    private void dismissNotice(){
        if(banner.text==null)return;
        if(!a.motion.telemetry()||!PressFeedback.enabled(a.background)){hideNotice();return;}
        slide.start(125,t->banner.offset(t),this::hideNotice);
    }
    private final Runnable dismiss=this::dismissNotice;
    private void hideNotice(){
        if(banner.text==null)return;
        a.timer.removeCallbacks(dismiss);
        if(slide!=null)slide.stop();
        banner.text=null;a.background.getOverlay().remove(banner);
    }
    private void notice(String text,boolean warning){
        if(!warning&&banner.text!=null&&banner.warning)return;
        hideNotice();
        banner.text=text;banner.warning=warning;
        banner.setBounds(0,0,a.background.getWidth(),a.background.getHeight());
        a.background.getOverlay().add(banner);
        if(slide==null)slide=new PressFeedback.Tween(a.background);
        if(a.motion.telemetry()){
            banner.offset(1);slide.start(180,t->banner.offset(1-t),()->banner.offset(0));
        }else banner.offset(0);
        a.timer.postDelayed(dismiss,warning?5500:3000);
    }
    void drawCast(Canvas canvas){banner.draw(canvas);}
    private static final class Banner extends Drawable {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        String text;
        boolean warning;
        private float shift;
        void offset(float t){shift=t;invalidateSelf();}
        @Override public void draw(Canvas c){
            if(text==null)return;
            float w=c.getWidth(),h=c.getHeight(),size=Math.min(h*.047f,w*.026f);
            if(size<=0)return;
            paint.setTextSize(size);paint.setTextAlign(Paint.Align.CENTER);
            float width=paint.measureText(text);
            if(width>w*.82f){size*=w*.82f/width;paint.setTextSize(size);width=paint.measureText(text);}
            float x=w*.5f,y=h*(.14f-.075f*shift),r=size*.87f;
            paint.setColor(warning?0xf597321e:0xf5135145);
            c.drawRoundRect(x-width/2-r,y-r,x+width/2+r,y+r,r,r,paint);
            paint.setColor(Color.WHITE);
            c.drawText(text,x,y-(paint.ascent()+paint.descent())*.5f,paint);
        }
        @Override public void setAlpha(int alpha){}
        @Override public void setColorFilter(ColorFilter f){}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
