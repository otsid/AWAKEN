package local.roaddeck;

import android.app.Activity;
import android.content.Intent;
import android.graphics.*;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.net.Uri;
import android.util.AtomicFile;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import static local.roaddeck.RideData.*;

final class RideJournal {
    static final int PICK=6506;
    private final Main a;
    private final SecretStore secrets;
    private static final ExecutorService io=Executors.newSingleThreadExecutor();
    private final ExecutorService geocoding=Executors.newSingleThreadExecutor();
    private boolean closed;
    private Session pending;
    private volatile Recording recording;

    RideJournal(Main a,SecretStore secrets){this.a=a;this.secrets=secrets;}
    private boolean ready(){return !closed&&a.visible&&a.screen==12&&!a.roadMap.driving()&&!a.isFinishing();}
    private void ui(Runnable action){a.timer.post(()->{if(ready())action.run();});}
    private void tell(String message){a.timer.post(()->{if(!closed&&a.visible)a.tell(message);});}
    private static final class Session {
        final String brand,label,key,fallback;
        final VehicleProfile info;
        List<RideData> local=Collections.emptyList(),cloud=Collections.emptyList();
        boolean pendingRecovery;
        String alias="",model="";
        Session(String brand,String label,String key,String fallback,VehicleProfile info){
            this.brand=brand;this.label=label;this.key=key;this.fallback=fallback;this.info=info;
        }
        String title(){return !alias.isEmpty()?alias:!info.name.isEmpty()?info.name:fallback;}
        String model(){return !model.isEmpty()?model:!info.model.isEmpty()?info.model:"未上报";}
        List<RideData> rides(){
            if(!info.historyAllowed)return local;
            return merge(cloud.isEmpty()?info.rides:cloud,local);
        }
    }

    void open(String brand,String label,String sn,String fallback,VehicleProfile info){
        loadDetails(null,brand,label,sn,fallback,info);
    }
    void loadDetails(LinearLayout container,String brand,String label,String sn,String fallback,VehicleProfile info){
        TextView status=container==null?null:text(container,"正在读取骑行记录…",Main.SOFT,36);
        io.execute(()->{
            String id=sn==null?secrets.get("zeeho.vin"):sn;
            Session s=new Session(brand,label,RideFiles.vehicle(brand,id),fallback,info);
            try{
                if(!s.key.isEmpty()){
                    String text=secrets.get("rides.profile."+s.key);
                    if(text!=null){
                        String[] pair=text.split("\n",-1);
                        if(pair.length==2){s.alias=pair[0];s.model=pair[1];}
                    }
                    if(container==null)openHistory(s);
                    else{
                        // Remote browsing is read-only. Leave draft recovery and migration to the phone.
                        List<RideData> local=load(s,LOCAL);
                        s.local=partition(local,false);
                        s.cloud=cache(s.info.rides,merge(partition(local,true),load(s,CACHE)),RideFiles.MAX_RIDES);
                    }
                }
                if(container==null)ui(()->show(s));
                else a.timer.post(()->{
                    if(closed)return;
                    container.removeView(status);
                    container.addView(summary(s,s.rides()),new LinearLayout.LayoutParams(-1,-2));
                });
            }catch(Exception bad){
                if(status==null)tell("本机骑行记录无法解密，原文件已保留");
                else a.timer.post(()->status.setText("无法读取本机骑行记录，原文件已保留"));
            }
        });
    }
    private static final String LOCAL="rides",CACHE="rides.cache",DRAFT="rides.draft";
    private AtomicFile file(Session s,String slot){
        if(s.key.isEmpty())throw new IllegalArgumentException();
        return new AtomicFile(new File(a.getNoBackupFilesDir(),slot+"-"+s.key));
    }
    private List<RideData> load(Session s,String slot)throws Exception{
        AtomicFile f=file(s,slot);
        if(!f.getBaseFile().exists()&&!new File(f.getBaseFile()+".bak").exists())return Collections.emptyList();
        String raw=secrets.unseal(slot+"."+s.key,new String(f.readFully(),StandardCharsets.UTF_8));
        if(raw==null)throw new IOException();
        return RideFiles.decode(raw);
    }
    private void write(Session s,String slot,List<RideData> records)throws Exception{
        AtomicFile f=file(s,slot);
        if(records.isEmpty()){
            f.delete();
            if(f.getBaseFile().exists()||new File(f.getBaseFile()+".bak").exists())throw new IOException();
            return;
        }
        String blob=secrets.seal(slot+"."+s.key,RideFiles.encode(records));
        FileOutputStream out=f.startWrite();
        try{
            out.write(blob.getBytes(StandardCharsets.UTF_8));
            f.finishWrite(out);
        }catch(Exception e){f.failWrite(out);throw e;}
    }
    // Single IO queue across activity recreation. Migrate the old mixed file cache-first.
    private void openHistory(Session s)throws Exception{
        List<RideData> old=load(s,LOCAL),legacy=partition(old,true);
        s.local=partition(old,false);
        List<RideData> cached;
        try{cached=load(s,CACHE);}
        catch(Exception bad){
            s.cloud=legacy;
            if(!legacy.isEmpty())throw bad;
            tell("云端历史缓存无法读取，已保留原文件");
            cached=null;
        }
        if(cached!=null){
            s.cloud=cache(s.info.rides,merge(legacy,cached),RideFiles.MAX_RIDES);
            if(!identical(s.cloud,cached)){
                try{write(s,CACHE,s.cloud);}
                catch(Exception bad){
                    if(!legacy.isEmpty())throw bad;
                    tell("云端历史缓存写入失败");
                }
            }
            if(!legacy.isEmpty())write(s,LOCAL,s.local);
        }
        Recording active=recording;
        if(active!=null&&active.vehicle.key.equals(s.key))return;
        try{
            List<RideData> draft=load(s,DRAFT);
            if(draft.isEmpty())return;
            List<RideData> recovered=merge(s.local,draft);
            if(recovered.size()>RideFiles.MAX_RIDES){
                s.pendingRecovery=true;tell("记录已满，未完成的行程已保留");return;
            }
            if(!identical(s.local,recovered))write(s,LOCAL,recovered);
            s.local=recovered;
            write(s,DRAFT,Collections.emptyList());
            tell("已恢复上次中断的骑行记录");
        }catch(Exception bad){
            s.pendingRecovery=true;tell("行程恢复失败，已保留原草稿");
        }
    }
    private void save(Session s,List<RideData> incoming,boolean reopen){
        io.execute(()->{
            try{
                if(!reopen){
                    try{write(s,DRAFT,incoming);}
                    catch(Exception failedDraft){/* Still try the final atomic write. */}
                }
                List<RideData> before=load(s,LOCAL),after=merge(before,incoming);
                if(after.size()>RideFiles.MAX_RIDES){tell("每辆车可保存 200 条，请先清理本机记录");return;}
                int count=after.size()-before.size();
                boolean changed=!identical(after,before);
                if(changed)write(s,LOCAL,after);
                if(!reopen)write(s,DRAFT,Collections.emptyList());
                tell(count>0?"已加密保存 "+count+" 条骑行记录":changed?"已保存补充的轨迹":"未新增，行程已存在");
                if(reopen)ui(()->{s.local=after;show(s);});
            }catch(Exception e){tell("保存失败，请检查本机空间与密钥库");}
        });
    }
    private DriveDialog display(DriveDialog.Builder builder){
        DriveDialog d=builder.create();
        d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        d.show();
        return d;
    }
    private TextView text(LinearLayout box,String message,int color,int height){
        TextView t=a.label(message,15,color);
        box.addView(t,new LinearLayout.LayoutParams(-1,a.dp(height)));
        return t;
    }
    private void action(LinearLayout row,String label,Runnable run){
        TextView v=a.button(label,0x18ffffff,Main.MINT,b->{if(ready())run.run();});
        v.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,2);
        a.add(row,v,1,0);
    }
    private LinearLayout row(LinearLayout parent,int height){
        LinearLayout row=a.box(true,0,0);
        parent.addView(row,new LinearLayout.LayoutParams(-1,a.dp(height)));
        return row;
    }
    private LinearLayout summary(Session s,List<RideData> rides){
        VehicleProfile p=s.info;
        double[] sums=totals(rides,LocalDate.now(),ZoneId.systemDefault());
        LinearLayout box=a.box(false,0,0);
        TextView name=text(box,"车辆名称  "+s.title()+"     ·     车型  "+s.model(),Main.WHITE,27);
        a.skins.font(name,1);
        text(box,"车辆累计里程  "+(Double.isNaN(p.odometerKm)?"未上报":km(p.odometerKm*1000))+
                (Double.isNaN(p.monthKm)?"":"   ·   云端本月 "+km(p.monthKm*1000))+
                "     ·     "+(p.located()?"车辆已上报坐标":p.address.isEmpty()?"车辆位置未上报":"车辆已上报地址"),Main.SOFT,24);
        LinearLayout stats=row(box,58);
        int n=0;
        for(String caption:new String[]{"今日","近 7 天","近 30 天","记录合计"}){
            LinearLayout tile=a.box(false,0x14ffffff,0);
            a.add(stats,tile,1,0);
            text(tile,caption,Main.SOFT,22);
            text(tile,rides.isEmpty()?"—":km(sums[n]),Main.MINT,26);n++;
        }
        int localCount=s.local.size();
        text(box,(p.rides.isEmpty()?"本次同步未返回云端行程":"本次云端 "+p.rides.size()+" 条")+
                "  ·  本机与导入 "+localCount+" 条  ·  统计按记录去重",Main.SOFT,24);
        return box;
    }
    private void show(Session s){
        List<RideData> rides=s.rides();
        LinearLayout box=summary(s,rides);
        LinearLayout buttons=row(box,48);
        TextView mapButton=a.button("车辆定位",0x18ffffff,Main.MINT,null);
        mapButton.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,2);
        a.add(buttons,mapButton,1,0);
        action(buttons,"骑行记录 · "+rides.size(),()->history(s,rides,false,0));
        action(buttons,"历史轨迹",()->history(s,rides,true,0));
        DriveDialog.Builder builder=new DriveDialog.Builder(a).setTitle(s.label+" · 车辆详情").setView(box)
                .setNegativeButton("关闭",null);
        if(!s.key.isEmpty()){
            builder.setNeutralButton("更多",(d,i)->more(s));
            builder.setPositiveButton(recording==null?"开始记录":"结束记录",(d,i)->{
                if(recording==null)start(s);else stop();
            });
        }else text(box,"缺少车辆标识，无法关联本机记录",Main.SOFT,24);
        DriveDialog dialog=display(builder);
        mapButton.setOnClickListener(v->{
            if(!ready()||!dialog.acceptsInput())return;
            dialog.dismiss();
            a.vehicle.openPosition();
        });
    }
    private void more(Session s){
        display(new DriveDialog.Builder(a).setTitle("管理 · "+s.title())
                .setItems(new String[]{"导入历史行程\nGPX / JSON","编辑车辆名称和车型\n仅本机生效","清空本机骑行记录\n保留品牌云端数据"},(d,i)->{
                    if(!ready())return;
                    if(i==0)pick(s);else if(i==1)edit(s);else clear(s);
                }).setNegativeButton("取消",null));
    }
    private EditText input(LinearLayout box,String hint,String value){
        EditText t=new EditText(a);
        t.setTextColor(a.skins.colors.tint(Main.WHITE));t.setHintTextColor(a.skins.colors.muted);
        t.setTextSize(15);t.setSingleLine();t.setSaveEnabled(false);t.setHint(hint);t.setText(value);
        t.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        t.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(32)});
        t.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI|android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        a.add(box,t,0,56);return t;
    }
    private void edit(Session s){
        LinearLayout form=a.box(false,0,0);
        EditText name=input(form,"车辆名称 · "+s.title(),s.alias),model=input(form,"车型 · "+s.model(),s.model);
        display(new DriveDialog.Builder(a).setTitle("编辑车辆资料").setMessage("留空恢复云端资料，不修改品牌账号。")
                .setView(form).setNegativeButton("取消",null).setPositiveButton("保存",(d,i)->{
                    String alias=name.getText().toString().replaceAll("\\p{C}","").trim();
                    String type=model.getText().toString().replaceAll("\\p{C}","").trim();
                    io.execute(()->{
                        try{
                            secrets.put("rides.profile."+s.key,alias.isEmpty()&&type.isEmpty()?"":alias+"\n"+type);
                            ui(()->{s.alias=alias;s.model=type;show(s);});
                        }catch(Exception e){tell("资料未保存");}
                    });
                }));
    }
    LinearLayout positionPanel(VehicleProfile p){
        LinearLayout box=a.box(false,0,0);
        if(p.located()){
            text(box,String.format(Locale.ROOT,"经度 %.6f     纬度 %.6f",p.lon,p.lat),Main.WHITE,28);
            String time=p.locatedAt==0?"上报时间未知":DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(p.locatedAt));
            text(box,time+"  ·  最后上报",Main.SOFT,21);
            text(box,p.datum.isEmpty()?"坐标系未知，按高德坐标显示，可能有偏差":p.datum+"  ·  非实时定位",Main.SOFT,20);
        }else text(box,p.locationAllowed?"车辆未上报有效坐标":"当前账号无权查看车辆位置",Main.SOFT,32);
        TextView address=text(box,p.address.isEmpty()?"地址未上报":"上报地址  "+p.address,Main.MINT,40);
        address.setSingleLine(false);address.setMaxLines(2);
        if(p.located()&&p.address.isEmpty()){
            action(row(box,42),"用系统服务查询地址",()->{
                display(new DriveDialog.Builder(a).setTitle("查询参考地址？")
                        .setMessage("系统地理编码服务可能联网处理此车辆坐标。"+(p.datum.isEmpty()?"坐标系未知，地址可能有偏差。":""))
                        .setNegativeButton("取消",null).setPositiveButton("查询",(d,i)->lookup(p,address)));
            });
        }
        return box;
    }
    private void lookup(VehicleProfile p,TextView address){
        address.setText("正在查询…");
        geocoding.execute(()->{
            String found="";
            try{
                double[] point=Directions.geocodingWgs84(p.lat,p.lon,p.datum);
                if(Geocoder.isPresent()){
                    List<Address> rows=new Geocoder(a,Locale.CHINA).getFromLocation(point[0],point[1],1);
                    if(rows!=null&&!rows.isEmpty()&&rows.get(0).getAddressLine(0)!=null)found=rows.get(0).getAddressLine(0);
                }
            }catch(Exception ignored){}
            String msg=found.isEmpty()?"系统未能解析地址，请稍后再试":"参考地址  "+found;
            ui(()->{if(address.isAttachedToWindow())address.setText(msg);});
        });
    }
    private void history(Session s,List<RideData> all,boolean tracks,int offset){
        List<RideData> found=new ArrayList<>();
        for(RideData r:all)if(!tracks||r.points.size()>=2)found.add(r);
        if(found.isEmpty()){a.tell(tracks?"暂无可绘制的历史轨迹":"暂无骑行记录，可在「更多」导入 GPX / JSON");return;}
        int count=Math.min(12,found.size()-offset);
        String[] labels=new String[count];
        for(int i=0;i<count;i++){
            RideData r=found.get(i+offset);
            labels[i]=r.stamp()+"   "+km(r.metres)+"\n"+r.source+" · "+r.duration();
        }
        DriveDialog.Builder b=new DriveDialog.Builder(a).setTitle((tracks?"历史轨迹":"骑行记录")+" · "+found.size()+" 条")
                .setItems(labels,(d,i)->route(found.get(offset+i))).setNegativeButton("关闭",null);
        if(offset>0)b.setNeutralButton("上一页",(d,i)->history(s,all,tracks,offset-12));
        if(offset+count<found.size())b.setPositiveButton("下一页",(d,i)->history(s,all,tracks,offset+count));
        display(b);
    }
    private void route(RideData r){
        LinearLayout box=a.box(false,0,0);
        text(box,r.source+"   ·   "+km(r.metres)+"   ·   "+r.duration(),Main.MINT,29);
        if(r.energy!=null)box.addView(new TelemetryPanel(a,r.energy),new LinearLayout.LayoutParams(-1,-2));
        if(r.points.size()>1){
            box.addView(new RouteView(a,r.points),new LinearLayout.LayoutParams(-1,a.dp(139)));
            text(box,"轨迹示意  ·  上北下南  ·  绿点起点  /  橙点终点",Main.SOFT,25);
        }else text(box,"该记录没有轨迹点",Main.SOFT,42);
        display(new DriveDialog.Builder(a).setTitle(r.stamp()).setView(box).setNegativeButton("关闭",null));
    }
    private static final class RouteView extends View {
        private final List<RideData.Point> points;
        private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path=new android.graphics.Path();
        private final float unit;
        private float sx,sy,ex,ey;
        RouteView(Main a,List<RideData.Point> points){
            super(a);this.points=points;unit=getResources().getDisplayMetrics().density;
            setContentDescription("历史骑行轨迹示意图");a.paint(this,0xff122633,14);
        }
        @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
            double left=180,right=-180,top=-90,bottom=90;
            for(RideData.Point p:points){
                left=Math.min(left,p.lon);right=Math.max(right,p.lon);
                bottom=Math.min(bottom,p.lat);top=Math.max(top,p.lat);
            }
            double cos=Math.cos(Math.toRadians((top+bottom)*.5));
            double scale=Math.min((w-28*unit)/Math.max(.00001,(right-left)*cos),(h-28*unit)/Math.max(.00001,top-bottom));
            path.reset();
            for(int i=0;i<points.size();i++){
                RideData.Point p=points.get(i);
                ex=(float)(w*.5+(p.lon-(left+right)*.5)*cos*scale);
                ey=(float)(h*.5+((top+bottom)*.5-p.lat)*scale);
                if(i==0){sx=ex;sy=ey;}
                if(i==0||p.start)path.moveTo(ex,ey);else path.lineTo(ex,ey);
            }
        }
        @Override protected void onDraw(Canvas canvas){
            pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(1);pen.setColor(0x202ee1d2);
            for(float x=unit*24;x<getWidth();x+=unit*24)canvas.drawLine(x,0,x,getHeight(),pen);
            for(float y=unit*24;y<getHeight();y+=unit*24)canvas.drawLine(0,y,getWidth(),y,pen);
            pen.setStrokeWidth(3*unit);pen.setStrokeJoin(Paint.Join.ROUND);pen.setColor(0xff82d7ff);canvas.drawPath(path,pen);
            pen.setStyle(Paint.Style.FILL);pen.setColor(0xff44eb96);canvas.drawCircle(sx,sy,7*unit,pen);
            pen.setColor(0xffffad52);canvas.drawCircle(ex,ey,5*unit,pen);
        }
    }
    private void pick(Session s){
        if(recording!=null){a.tell("请先结束本机记录");return;}
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        pending=s;
        try{a.startActivityForResult(pick,PICK);}
        catch(RuntimeException e){pending=null;a.tell("无法打开文件选择器");}
    }
    void result(int result,Intent data){
        Session s=pending;pending=null;
        if(result!=Activity.RESULT_OK||data==null||closed)return;
        if(s==null){a.tell("请重新选择车辆并导入行程");return;}
        Uri uri=data.getData();
        if(uri==null||!"content".equals(uri.getScheme()))return;
        io.execute(()->{
            try(InputStream in=a.getContentResolver().openInputStream(uri)){
                List<RideData> batch=RideFiles.parse(VehicleToken.read(in,RideFiles.MAX_FILE),s.brand,s.key);
                ui(()->display(new DriveDialog.Builder(a).setTitle("导入 "+batch.size()+" 条骑行记录？")
                        .setMessage("目标车辆  "+s.label+" · "+s.fallback+"\n请核对所属车辆。轨迹仅在本机加密保存，相同行程自动去重。")
                        .setNegativeButton("取消",null).setPositiveButton("确认导入",(d,i)->save(s,batch,true))));
            }catch(Exception bad){
                tell("vehicle".equals(bad.getMessage())?"文件标注的车辆或品牌与当前车辆不符":"请选择带时间的 GPX 或骑行 JSON，最多 4 MB、200 条");
            }
        });
    }
    private void clear(Session s){
        if(recording!=null){a.tell("请先结束本机记录");return;}
        display(new DriveDialog.Builder(a).setTitle("清空本机骑行记录？")
                .setMessage("仅删除 "+s.title()+" 的所有导入、手机 GPS 记录和未恢复草稿，无法恢复。")
                .setNegativeButton("取消",null).setPositiveButton("清空",(d,i)->io.execute(()->{
                    try{write(s,LOCAL,Collections.emptyList());write(s,DRAFT,Collections.emptyList());tell("已清空此车的本机骑行记录");}
                    catch(Exception e){tell("清空失败");}
                })));
    }
    private static final class Recording {
        final Session vehicle;
        final RideEnergy energy=new RideEnergy();
        final String board;
        final RideData.Path path=new RideData.Path();
        long start,end,lastDraft;
        boolean warned,automatic;
        double metres;
        Recording(Session s,String board){vehicle=s;this.board=board;}
    }
    private void start(Session s){
        if(a.checkSelfPermission(Main.FINE)!=0||!a.prefs.getBoolean("gps",false)){
            a.tell("请先在设置中开启 GPS 并允许精确定位");return;
        }
        if(s.pendingRecovery){a.tell("请先检查存储空间和本机记录，再打开车辆详情恢复行程");return;}
        if(s.local.size()>=RideFiles.MAX_RIDES){a.tell("记录已满，请先清理本机记录");return;}
        VehicleLink battery=a.vehicle.battery;
        String board=battery.bound()?battery.address():"";
        DriveDialog.Builder prompt=new DriveDialog.Builder(a).setTitle("开始记录 · "+s.title())
                .setMessage("使用手机 GPS 记录移动轨迹，按此车加密保存。移动时约每 15 秒保存草稿，中断后打开本车详情恢复。桌面投屏期间，后台和息屏时继续记录。切换车辆或应用在后台且未投屏时自动结束。"+
                    (board.isEmpty()?"":"\n确认保护板 "+battery.suffix()+" 属于本车后，可选择同时记录能耗。"))
                .setNegativeButton("取消",null).setPositiveButton(board.isEmpty()?"开始":"仅轨迹",(d,i)->beginManual(s,""));
        if(!board.isEmpty())prompt.setNeutralButton("轨迹和能耗",(d,i)->beginManual(s,board));
        display(prompt);
    }
    private void beginManual(Session s,String board){
        if(!ready()||recording!=null)return;
        if(!board.isEmpty()&&(!a.vehicle.battery.bound()||!board.equals(a.vehicle.battery.address()))){
            a.tell("保护板已变更，请重新确认");return;
        }
        a.vehicle.assistant.cancelStart(false);
        recording=new Recording(s,board);a.tell("已开始记录，等待有效的移动定位");
    }
    void stop(){
        if(recording==null)return;
        Recording target=recording;
        display(new DriveDialog.Builder(a).setTitle("结束记录 · "+target.vehicle.title())
                .setMessage("当前已记录 "+km(recording.metres)+"，没有有效里程时不会保存。")
                .setNegativeButton("继续记录",null).setPositiveButton("结束并保存",(d,i)->{
                    if(recording==target){finish();a.vehicle.assistant.cancelStart(true);}
                }));
    }
    boolean automatic(){return recording!=null&&recording.automatic;}
    void prepareAuto(String brand,String label,String key,int ticket){
        Session s=new Session(brand,label,key,label,new VehicleProfile());
        io.execute(()->{
            String problem="";
            try{
                openHistory(s);
                if(s.pendingRecovery)problem="请先在车辆详情恢复上次行程";
                else if(s.local.size()>=RideFiles.MAX_RIDES)problem="记录已满，请先清理本机行程";
            }catch(Exception bad){problem="本机记录不可读，已暂停自动记录";}
            final String error=problem;
            a.timer.post(()->{
                RideAssistant assistant=a.vehicle.assistant;
                if(closed||recording!=null||!assistant.acceptStart(ticket,key,error))return;
                Recording next=new Recording(s,assistant.confirmedBoard());
                next.automatic=true;
                recording=next;
                assistant.started();
            });
        });
    }
    boolean recording(){return recording!=null;}
    void energy(AntStatus sample,String board,boolean moving){
        Recording r=recording;
        if(r==null||r.start==0||r.board.isEmpty())return;
        r.energy.observe(r.board.equals(board)?sample:null,r.metres,moving);
    }
    void point(Location fix,float segment,long now){
        Recording r=recording;
        if(r==null||!a.dashboardActive()||!valid(fix.getLatitude(),fix.getLongitude()))return;
        if(now<946684800000L||now<r.end)return;
        if(r.start==0)r.start=now;
        else if(segment>0)r.metres+=segment;
        if(segment<=0)r.path.gap();
        r.path.add(fix.getLatitude(),fix.getLongitude());
        r.end=now;
        long elapsed=android.os.SystemClock.elapsedRealtime();
        if(r.metres>0&&r.metres<=10000000&&r.start<now&&(r.lastDraft==0||elapsed-r.lastDraft>=15000)){
            r.lastDraft=elapsed;
            RideData draft=new RideData(PHONE,r.start,now,r.metres,r.path.finish(),r.energy.report());
            io.execute(()->{
                try{write(r.vehicle,DRAFT,Collections.singletonList(draft));}
                catch(Exception e){if(!r.warned){r.warned=true;tell("行程草稿保存失败，请检查存储空间");}}
            });
        }
    }
    void finish(){
        a.vehicle.assistant.cancelStart(false);
        Recording r=recording;recording=null;
        if(r==null)return;
        if(r.metres<=0||r.metres>10000000||r.start>=r.end||r.end>System.currentTimeMillis()+300000){tell("没有有效移动里程，未生成记录");return;}
        RideData ride=new RideData(PHONE,r.start,r.end,r.metres,r.path.finish(),r.energy.report());
        save(r.vehicle,Collections.singletonList(ride),false);
    }
    void close(){finish();closed=true;geocoding.shutdownNow();}
}
