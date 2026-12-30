package local.roaddeck;

import android.bluetooth.*;
import android.bluetooth.le.*;
import android.os.SystemClock;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;

import static android.bluetooth.BluetoothGattCharacteristic.*;

/** GATT operations, parser state and timeouts are serialized on Main.timer. */
final class EspLink {
    private static native void resetProtocol(int id,byte[] code);
    private static native byte[] query(int id,int step,boolean online,int elapsed);
    private static native int[] feed(int id,byte[] bytes);
    private static final UUID CCC=EspModel.uuid("2902");
    private static final EspLink[] owners=new EspLink[2];
    private final VehicleCenter center;
    private final Main a;
    private final int page;
    private final Runnable timeout=()->stop("未收到有效状态 · 核对型号与授权");
    private final Runnable tick=this::send;
    private final Runnable writeTimeout=()->stop("查询写入超时 · 请重新连接");
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic rx,tx,initTx,pending;
    private BluetoothLeScanner scanner;
    private ScanCallback callback;
    private EspDl dl;
    private int step,mtu;
    private long started,last;
    private boolean ready,discovering,aptPair;
    private String address="";
    private String message="尚未连接";
    EspData data;
    EspModel model;

    EspLink(VehicleCenter c,int which){
        center=c;a=c.a;page=which;
        select(EspModel.find(page,a.prefs.getInt("vehicle.source."+page,0)));
    }
    void select(EspModel m){
        if(model!=null)stop("尚未连接");
        model=m;
        data=new EspData(m.id==109?30000:m.id==2?12000:6000);
    }
    boolean active(){return owners[page]==this;}
    String address(){return address;}
    String state(){
        if(active()&&last>0&&SystemClock.elapsedRealtime()-last>=data.ttl)return "读数已过期";
        return message;
    }
    void stop(String reason){
        a.timer.removeCallbacks(timeout);a.timer.removeCallbacks(tick);
        a.timer.removeCallbacks(writeTimeout);
        BluetoothGatt old=gatt;
        gatt=null;rx=tx=initTx=pending=null;ready=discovering=aptPair=false;dl=null;
        if(active()){
            owners[page]=null;
            resetProtocol(model.id,null);
        }
        if(old!=null){
            try{old.disconnect();}catch(RuntimeException ignored){}
            try{old.close();}catch(RuntimeException ignored){}
        }
        if(scanner!=null&&callback!=null)try{scanner.stopScan(callback);}catch(RuntimeException ignored){}
        scanner=null;callback=null;
        step=0;mtu=23;last=0;message=reason;address="";data.clear();
        if(page==1)center.refreshWheel();
    }
    void start(BluetoothDevice device,byte[] code){
        stop("正在连接");
        try{
            System.loadLibrary("awaken_telemetry");
            if(owners[page]!=null)owners[page].stop("已结束");
            resetProtocol(model.id,code);
            owners[page]=this;
            address=device.getAddress();
            if(model.id==110)dl=new EspDl();
            if(model.id==109){broadcast(device);return;}
            gatt=device.connectGatt(a,false,events,BluetoothDevice.TRANSPORT_LE);
            if(gatt==null)throw new IllegalStateException();
            arm(16000);
        }catch(LinkageError e){stop("当前架构缺少协议库");}
        catch(Exception e){stop(model.id==110?"加密会话不可用 · 请用热点":"连接失败 · 检查蓝牙权限");}
        finally{if(code!=null)Arrays.fill(code,(byte)0);}
    }
    private void arm(long ms){
        a.timer.removeCallbacks(timeout);a.timer.postDelayed(timeout,ms);
    }
    private void broadcast(BluetoothDevice device){
        scanner=a.getSystemService(BluetoothManager.class).getAdapter().getBluetoothLeScanner();
        message="等待 HBB 广播";
        callback=new ScanCallback(){
            @Override public void onScanResult(int type,ScanResult r){
                a.timer.post(()->{
                    if(callback!=this||!device.equals(r.getDevice())||r.getScanRecord()==null)return;
                    String name=r.getScanRecord().getDeviceName();
                    long age=SystemClock.elapsedRealtimeNanos()-r.getTimestampNanos();
                    if(name!=null&&age>=0&&age<2000000000L)receive(name.getBytes(StandardCharsets.US_ASCII));
                });
            }
            @Override public void onScanFailed(int error){
                a.timer.post(()->{if(callback==this)stop("广播扫描失败");});
            }
        };
        scanner.startScan(java.util.Collections.singletonList(new ScanFilter.Builder().setDeviceAddress(address).build()),
            new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_BALANCED).build(),callback);
        arm(30000);
    }
    private void receive(byte[] bytes){
        if(!active()||bytes==null||bytes.length==0||bytes.length>512)return;
        long now=SystemClock.elapsedRealtime();
        if(dl!=null){
            try{bytes=dl.receive(bytes,now);}catch(Exception e){stop("电岭会话校验失败");return;}
            if(bytes==null)return;
        }
        if(data.merge(feed(model.id,bytes),now)){
            if(model.id==105&&last==0){
                a.timer.removeCallbacks(tick);
                a.timer.postDelayed(tick,model.interval(true));
            }
            last=now;
            if(page==1)center.refreshWheel();
            message=model.id==109?"广播在线":"正在读取";
            arm(model.id==109?30000:Math.max(12000,data.ttl+4000));
        }
    }
    private void discover(){
        if(discovering)return;
        discovering=true;
        if(!gatt.discoverServices())stop("无法读取设备服务");
    }
    private void subscribe(){
        if(model.id==110&&mtu<82){stop("MTU 不足 · 请使用热点");return;}
        EspModel.Channels<BluetoothGattCharacteristic> channels=new EspModel.Channels<>(model);
        for(BluetoothGattService service:gatt.getServices()){
            UUID id=service.getUuid();
            if(model.service!=null?!model.service.equals(id):!serialService(id))continue;
            for(BluetoothGattCharacteristic r:service.getCharacteristics()){
                if(model.notify!=null&&!model.notify.equals(r.getUuid()))continue;
                if((r.getProperties()&(PROPERTY_NOTIFY|PROPERTY_INDICATE))==0||r.getDescriptor(CCC)==null)continue;
                for(BluetoothGattCharacteristic w:service.getCharacteristics()){
                    if(model.write!=null&&!model.write.equals(w.getUuid()))continue;
                    int flags=model.id==107?PROPERTY_WRITE:PROPERTY_WRITE|PROPERTY_WRITE_NO_RESPONSE;
                    if((w.getProperties()&flags)==0)continue;
                    channels.offer(id,r,r.getUuid(),(r.getProperties()&PROPERTY_NOTIFY)!=0,
                        w,w.getUuid(),(w.getProperties()&PROPERTY_WRITE_NO_RESPONSE)!=0);
                }
            }
        }
        if(!channels.unique()){
            stop(!channels.found()?"未找到匹配通道":model.id==8?"通道冲突 · 请核对控制器":"通道不唯一 · 已停止");
            return;
        }
        rx=channels.rx;tx=channels.tx;aptPair=channels.aptPair();
        initTx=channels.dualWrite()?channels.init:tx;
        BluetoothGattDescriptor ccc=rx.getDescriptor(CCC);
        byte[] enable=(rx.getProperties()&PROPERTY_NOTIFY)!=0?BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE:
            BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;
        if(!gatt.setCharacteristicNotification(rx,true)||!ccc.setValue(enable)||!gatt.writeDescriptor(ccc))
            stop("无法订阅状态");
    }
    private static boolean serialService(UUID id){
        return id.equals(EspModel.uuid("ffe0"))||id.equals(EspModel.uuid("fff0"))||
            id.equals(EspModel.uuid("ff00"))||id.equals(EspModel.uuid("ffe5"))||
            id.equals(EspModel.uuid("6e400001-b5a3-f393-e0a9-e50e24dcca9e"));
    }
    private void send(){
        if(!active()||!ready||gatt==null)return;
        long now=SystemClock.elapsedRealtime();
        // Never repeat a matching code before the first verified state reply.
        if(model.id==105&&step>0&&last==0)return;
        if(pending==null){
            byte[] request;
            try{
                // Start the known F400 pair with the same two fixed reads as the
                // dedicated page. Other A8 devices keep their standard polling.
                if(aptPair&&step<2)request=AptCapture.readRequest(step==0);
                else request=dl!=null?dl.query(now):query(model.id,step,last>0,(int)Math.min(60000,now-(last>0?last:started)));
                if(request!=null){
                    if(request.length>mtu-3){stop("蓝牙数据包过小 · 请用热点");return;}
                    pending=step==0?initTx:tx;
                    int type=model.id==107||(pending.getProperties()&PROPERTY_WRITE_NO_RESPONSE)==0?
                        WRITE_TYPE_DEFAULT:WRITE_TYPE_NO_RESPONSE;
                    pending.setWriteType(type);
                    a.timer.postDelayed(writeTimeout,5000);
                    if(!pending.setValue(request)||!gatt.writeCharacteristic(pending)){stop("设备未接受查询");return;}
                }
                step++;
            }catch(Exception e){stop("查询失败 · 请检查设备");return;}
        }
        a.timer.postDelayed(tick,aptPair?600:model.interval(last>0));
    }
    private void run(BluetoothGatt g,Runnable task){
        a.timer.post(()->{
            if(!active()||gatt!=g)return;
            try{task.run();}catch(RuntimeException e){stop("蓝牙不可用");}
        });
    }
    private final BluetoothGattCallback events=new BluetoothGattCallback(){
        @Override public void onConnectionStateChange(BluetoothGatt g,int status,int state){
            run(g,()->{
                if(status!=0||state==BluetoothProfile.STATE_DISCONNECTED){stop("连接已断开");return;}
                if(state==BluetoothProfile.STATE_CONNECTED&&!g.requestMtu(model.mtu()))discover();
            });
        }
        @Override public void onMtuChanged(BluetoothGatt g,int size,int status){
            run(g,()->{if(status==0)mtu=size;if(rx==null)discover();});
        }
        @Override public void onServicesDiscovered(BluetoothGatt g,int status){
            run(g,()->{if(status==0&&rx==null)subscribe();else if(status!=0)stop("服务发现失败");});
        }
        @Override public void onDescriptorWrite(BluetoothGatt g,BluetoothGattDescriptor d,int status){
            run(g,()->{
                if(ready||d.getCharacteristic()!=rx||!d.getUuid().equals(CCC))return;
                if(status!=0){stop("订阅失败");return;}
                started=SystemClock.elapsedRealtime();ready=true;message="等待状态帧";arm(15000);send();
            });
        }
        @Override public void onCharacteristicWrite(BluetoothGatt g,BluetoothGattCharacteristic c,int status){
            run(g,()->{
                if(pending==null||c!=pending)return;
                a.timer.removeCallbacks(writeTimeout);
                if(status!=0){stop("设备拒绝查询");return;}
                pending=null;
                if(model.id==7||model.id==105)c.setValue(new byte[0]);
            });
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c){
            byte[] value=c.getValue();
            if(value!=null)onCharacteristicChanged(g,c,value.clone());
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] value){
            run(g,()->{if(ready&&c==rx)receive(value);});
        }
    };
}
