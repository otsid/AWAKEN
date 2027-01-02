package local.roaddeck;

import android.bluetooth.*;
import android.os.Build;
import android.os.SystemClock;
import java.util.UUID;

/** One user-selected BLE peripheral. GATT callbacks and retry timers are serialized on UI. */
final class VehicleLink {
    private static UUID shortId(String id){return UUID.fromString("0000"+id+"-0000-1000-8000-00805f9b34fb");}
    private static final UUID SERVICE=shortId("ffe0"),DATA=shortId("ffe1"),CCC=shortId("2902");
    private final VehicleCenter center;
    private final Main a;
    private final boolean ant;
    private final String key;
    private final VehicleBinding binding;
    private final AntStatus.Stream decoder=new AntStatus.Stream(this::onAntFrame);
    final AptCapture capture=new AptCapture();
    private BluetoothGattCharacteristic aptWrite;
    private boolean aptReady,subscribing,aptScheduled,autoRead;
    private final Runnable aptTimeout=()->aptFailed("等待超时");
    private final Runnable aptNext=this::sendApt;
    private BluetoothDevice device;
    private BluetoothGatt gatt;
    private enum Phase { IDLE, CONNECTING, DISCOVERING, READY }
    private Phase phase=Phase.IDLE;
    private BluetoothGattCharacteristic data;
    private AntStatus reading;
    private final AntStatus.Poll request=new AntStatus.Poll();
    private boolean wanted,withoutResponse,canFallback,antSubscribed;
    private boolean suspended,retryPending,waitingForRadio;
    String state="未选择设备";
    private final Runnable timeout=()->fail("连接超时",true);
    private final Runnable retry=this::connect;
    private final Runnable poll=this::query;
    private final Runnable readTimeout=()->queryFailed(request.writing()?"写入回调超时":"未收到完整有效状态");
    VehicleLink(VehicleCenter v,boolean bms){
        center=v;a=v.a;ant=bms;
        key=bms?"vehicle.ble.ant":"vehicle.ble.apt";
        binding=new VehicleBinding(bms?VehicleBinding.ANT:VehicleBinding.APT,
            a.prefs.getString(key,""),a.prefs.getBoolean(key+".auto",false));
        autoRead=ant&&!bound()||a.prefs.getBoolean(key+".read",true);
        if(bound())state=binding.automatic()?"等待重连":"已断开";
    }
    boolean active(){return wanted;}
    boolean bound(){return binding.bound();}
    String address(){return binding.selected();}
    boolean chosen(){return !address().isEmpty();}
    String suffix(){return chosen()?address().substring(12):"";}
    private String other(){return (ant?center.controller:center.battery).address();}
    boolean accepts(String id,String name,String exact){return binding.accepts(id,name,exact,other());}
    private void save(){
        if(bound())a.prefs.edit().putString(key,address()).putBoolean(key+".auto",binding.automatic()).apply();
    }
    private void verified(){
        binding.recovered();
        if(!bound()&&wanted&&gatt!=null&&binding.validate(gatt.getDevice().getAddress(),other(),true)){
            save();center.update();a.tell((ant?"蚂蚁 BMS":"APT F400")+" 已绑定 · "+suffix());
        }
    }
    AntStatus sample(){
        if(reading==null||!reading.fresh(SystemClock.elapsedRealtime()))return null;
        return reading;
    }
    private void status(String value){state=value;center.update();}
    private void release(){
        phase=Phase.IDLE;
        retryPending=waitingForRadio=false;
        a.timer.removeCallbacks(aptTimeout);a.timer.removeCallbacks(aptNext);
        capture.finish(SystemClock.elapsedRealtime(),"连接结束");
        if(ant)center.energyGap();
        aptReady=subscribing=aptScheduled=false;aptWrite=null;
        a.timer.removeCallbacks(timeout);a.timer.removeCallbacks(retry);a.timer.removeCallbacks(poll);
        a.timer.removeCallbacks(readTimeout);
        BluetoothGatt old=gatt;gatt=null;data=null;reading=null;
        antSubscribed=false;request.cancel();decoder.reset();
        if(old!=null){
            try{old.disconnect();}catch(RuntimeException ignored){}
            try{old.close();}catch(RuntimeException ignored){}
        }
    }
    void stop(){
        wanted=false;binding.auto(false);save();release();
        status(chosen()?"已断开":"未选择设备");
    }
    void forget(){
        if(ant)center.resetEnergy();else center.clearWheel();
        close();binding.clear();
        if(ant){autoRead=true;a.prefs.edit().remove(key+".read").apply();}
        a.prefs.edit().remove(key).remove(key+".auto").apply();
        status("未选择设备");
    }
    // Activity teardown must not remove a verified binding or resume preference.
    void close(){wanted=false;release();device=null;capture.clear();}
    void suspend(){
        suspended=true;
        release();
        // A trial may be retried during this session, never on return from the background.
        if(!bound())wanted=false;
        if(wanted)status("后台已暂停");
        else if(chosen())status("已断开");
    }
    void resume(){
        suspended=false;
        if(gatt==null&&!retryPending&&!waitingForRadio&&binding.automatic())begin();
    }
    void choose(BluetoothDevice next){
        if(!binding.select(next.getAddress(),other())){a.tell("地址不匹配，请先解绑");return;}
        suspended=false;
        if(!next.equals(device))capture.clear();
        device=next;reconnect();
    }
    void reconnect(){
        if(!chosen())return;
        binding.auto(true);save();begin();
    }
    private void begin(){
        wanted=true;binding.recovered();request.reset();withoutResponse=false;connect();
    }
    private void waitForRadio(){
        release();
        device=null;
        waitingForRadio=true;
        status("蓝牙关闭 · 等待自动重连");
    }
    boolean monitoring(){return wanted&&!suspended&&binding.automatic();}
    // Called by the existing dashboard heartbeat, including during screen-off casting.
    void radioChanged(boolean enabled){
        if(!monitoring()||!center.foreground)return;
        if(!enabled&&!waitingForRadio)waitForRadio();
        else if(enabled&&waitingForRadio)begin();
    }
    private void fail(String reason,boolean temporary){
        release();
        int seconds=temporary&&wanted&&!suspended&&center.foreground&&center.allowed()?binding.retrySeconds():0;
        if(seconds>0){
            retryPending=true;
            status(reason+" · "+seconds+" 秒后重连");
            a.timer.postDelayed(retry,seconds*1000L);
        }else{wanted=false;status(reason);}
    }
    private void connect(){
        if(!wanted||!chosen()||suspended||!center.foreground)return;
        release();
        if(!center.allowed()){fail("需要蓝牙权限",false);return;}
        if(center.inUse(ant?0:1,address())){fail("绑定地址冲突，请解绑",false);return;}
        try{
            BluetoothManager manager=a.getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter=manager==null?null:manager.getAdapter();
            if(adapter==null){fail("蓝牙不可用",false);return;}
            if(!adapter.isEnabled()){
                if(!bound()){fail("请先开启蓝牙",false);return;}
                waitForRadio();return;
            }
            if(device==null)device=adapter.getRemoteDevice(address());
            if(!binding.matches(device.getAddress())){fail("设备地址不符",false);return;}
            // Bound every connection attempt, including Android's passive waits.
            status(binding.passive()?"等待已绑定设备":bound()?"正在重连":"正在连接");
            gatt=device.connectGatt(a,binding.passive(),callback,BluetoothDevice.TRANSPORT_LE);
            if(gatt==null){fail("蓝牙连接失败",true);return;}
            phase=Phase.CONNECTING;
            a.timer.postDelayed(timeout,binding.connectTimeoutMs());
        }catch(SecurityException blocked){fail("无蓝牙访问权限",false);}
        catch(RuntimeException unavailable){fail("蓝牙暂不可用",true);}
    }
    private void discover(){
        if(phase!=Phase.CONNECTING)return;
        phase=Phase.DISCOVERING;
        try{
            if(!binding.matches(gatt.getDevice().getAddress())){fail("设备地址不符",false);return;}
            a.timer.removeCallbacks(timeout);a.timer.postDelayed(timeout,14000);
            status("已连接 · 检查服务");
            if(!gatt.discoverServices())fail("无法读取服务",true);
        }catch(SecurityException denied){fail("无蓝牙访问权限",false);}
        catch(RuntimeException unavailable){fail("服务发现中断",true);}
    }
    private void ready(){
        phase=Phase.READY;
        a.timer.removeCallbacks(timeout);
        if(!ant){
            try{
                BluetoothGattService s=gatt.getService(SERVICE);
                data=s==null?null:s.getCharacteristic(DATA);
                aptWrite=s==null?null:s.getCharacteristic(shortId("ffe2"));
                aptReady=data!=null&&aptWrite!=null&&data.getDescriptor(CCC)!=null&&
                    (data.getProperties()&BluetoothGattCharacteristic.PROPERTY_NOTIFY)!=0&&
                    (aptWrite.getProperties()&BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)!=0;
                if(!aptReady){fail("不兼容 · 缺少 APT 通道",false);return;}
                if(canAutoRead())startCapture(true);
                else{if(bound())binding.recovered();status(bound()?"已连接 · 未自动读取":"待读取验证");}
            }catch(SecurityException denied){fail("无蓝牙访问权限",false);}
            catch(RuntimeException e){fail("无法检查 APT 通道",true);}
            return;
        }
        try{
            BluetoothGattService service=gatt.getService(SERVICE);
            data=service==null?null:service.getCharacteristic(DATA);
            if(data==null){fail("未找到兼容的蚂蚁服务",false);return;}
            int props=data.getProperties();
            BluetoothGattDescriptor ccc=data.getDescriptor(CCC);
            if(ccc==null||(props&BluetoothGattCharacteristic.PROPERTY_NOTIFY)==0||
                (props&(BluetoothGattCharacteristic.PROPERTY_WRITE|BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE))==0){
                fail("当前通道不支持状态查询",false);return;
            }
            if(!autoRead){binding.recovered();status("已连接 · 未自动读取");return;}
            boolean wr=(props&BluetoothGattCharacteristic.PROPERTY_WRITE)!=0;
            boolean wnr=(props&BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)!=0;
            if(!request.matched())withoutResponse=!wr||(withoutResponse&&wnr);
            if(withoutResponse?!wnr:!wr){fail("原写入方式不可用",false);return;}
            canFallback=!withoutResponse&&wnr;
            if(!gatt.setCharacteristicNotification(data,true)){fail("无法订阅状态",true);return;}
            byte[] notify=BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE;
            boolean sent;
            if(Build.VERSION.SDK_INT>=33)sent=gatt.writeDescriptor(ccc,notify)==BluetoothStatusCodes.SUCCESS;
            else{ccc.setValue(notify);sent=gatt.writeDescriptor(ccc);}
            if(!sent){fail("无法订阅状态",true);return;}
            subscribing=true;
            status("已连接 · 订阅状态");a.timer.postDelayed(timeout,7000);
        }catch(SecurityException denied){fail("无蓝牙访问权限",false);}
        catch(RuntimeException blocked){fail("状态订阅不可用",true);}
    }
    boolean rideConnected(){return bound()&&wanted&&gatt!=null&&(ant?sample()!=null:aptReady);}
    boolean canCapture(){return !ant&&aptReady&&wanted&&gatt!=null&&!capture.active();}
    boolean autoRead(){return autoRead;}
    private boolean canAutoRead(){
        return binding.canPollApt(autoRead,center.foreground,center.onAptPage());
    }
    void setAutoRead(boolean enabled){
        if(ant&&!bound()||autoRead==enabled||capture.active()&&!capture.continuous())return;
        autoRead=enabled;
        a.prefs.edit().putBoolean(key+".read",enabled).apply();
        if(ant){
            // Release pending polls and the old decoder before changing the subscription.
            if(gatt!=null&&phase==Phase.READY)connect();else center.update();
        }else if(!enabled&&capture.active()){
            // Discard any pending write/notify callbacks before accepting a manual capture.
            connect();
        }else if(enabled&&canCapture()&&canAutoRead())startCapture(true);
        else if(enabled&&chosen()&&!wanted&&center.allowed())reconnect();
        else center.update();
    }
    private boolean readAllowed(boolean continuous){
        return center.allowed()&&(continuous?canAutoRead():center.onAptPage());
    }
    void startCapture(boolean continuous){
        if(!canCapture()||!readAllowed(continuous))return;
        capture.begin(SystemClock.elapsedRealtime(),continuous,continuous);
        subscribing=true;
        try{
            BluetoothGattDescriptor d=data.getDescriptor(CCC);
            if(d==null||!gatt.setCharacteristicNotification(data,true)){aptFailed("无法开启通知");return;}
            byte[] value=BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE;
            boolean ok;
            if(Build.VERSION.SDK_INT>=33)ok=gatt.writeDescriptor(d,value)==BluetoothStatusCodes.SUCCESS;
            else{d.setValue(value);ok=gatt.writeDescriptor(d);}
            if(!ok){aptFailed("订阅请求失败");return;}
            status("正在订阅 FFE1");
            a.timer.postDelayed(aptTimeout,4000);
        }catch(RuntimeException denied){aptFailed("无法订阅通知");}
    }
    private void aptFailed(String reason){
        if(!capture.active())return;
        if(capture.continuous()&&bound()&&canAutoRead()){
            capture.finish(SystemClock.elapsedRealtime(),reason);
            fail(reason,true);
        }else endCapture(reason);
    }
    void endCapture(String reason){
        if(ant||!capture.active())return;
        capture.finish(SystemClock.elapsedRealtime(),reason);
        closeCapture(reason);
    }
    private void closeCapture(String reason){
        wanted=false;
        release();
        status(reason+" · 已断开");
    }
    private void sendApt(){
        aptScheduled=false;
        if(!capture.active())return;
        if(!readAllowed(capture.continuous())){endCapture("已暂停");return;}
        byte[] request=capture.next(SystemClock.elapsedRealtime());
        if(request==null)return;
        try{
            int type=BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
            boolean ok;
            if(Build.VERSION.SDK_INT>=33)ok=gatt.writeCharacteristic(aptWrite,request,type)==BluetoothStatusCodes.SUCCESS;
            else{aptWrite.setWriteType(type);aptWrite.setValue(request);ok=gatt.writeCharacteristic(aptWrite);}
            if(!ok){aptFailed("查询未发送");return;}
            if(capture.frameCount()==0)status("正在等待 APT 数据");
            a.timer.postDelayed(aptTimeout,3000);
        }catch(RuntimeException denied){aptFailed("查询失败");}
    }
    private void advanceApt(){
        if(!capture.active()){
            if(capture.continuous()&&monitoring())fail("实时帧异常",true);
            else closeCapture("采集已停止，请查看日志");
            return;
        }
        if(!capture.ready())return;
        // Both the initialization and a full status response, plus the write ACK.
        if(capture.frameCount()>0)verified();
        a.timer.removeCallbacks(aptTimeout);
        if(capture.last()){endCapture("采集完成");return;}
        if(capture.frameCount()>0){
            status((capture.continuous()?"自动读取":"短时采集")+" · "+capture.frameCount()+" 帧");
        }
        if(!aptScheduled){aptScheduled=true;a.timer.postDelayed(aptNext,500);}
    }
    private String mode(){return withoutResponse?"BE · WNR":"BE · WR";}
    private void queryFailed(String reason){
        if(!request.matched()&&canFallback){
            withoutResponse=true;
            reason+=" · 改用 "+mode();
        }
        fail(reason,true);
    }
    private void query(){
        if(!antSubscribed||!wanted||!center.foreground||data==null||gatt==null||!request.begin())return;
        decoder.markQuery();
        int type=withoutResponse?BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE:BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;
        int code;
        try{
            byte[] frame=AntStatus.query();
            if(Build.VERSION.SDK_INT>=33)code=gatt.writeCharacteristic(data,frame,type);
            else{data.setWriteType(type);data.setValue(frame);code=gatt.writeCharacteristic(data)?0:Integer.MAX_VALUE;}
        }catch(SecurityException denied){fail("无蓝牙访问权限",false);return;}
        catch(RuntimeException unavailable){fail("读取状态失败",true);return;}
        if(code!=BluetoothStatusCodes.SUCCESS){
            int delay=request.rejected(code);
            String reason=AntStatus.Poll.rejection(code)+" ("+code+")";
            if(delay>0){
                status(reason+" · 稍后重试");
                a.timer.postDelayed(poll,delay);
            }else if(code==1&&monitoring())waitForRadio();
            else fail(reason,delay==AntStatus.Poll.RECONNECT);
            return;
        }
        a.timer.postDelayed(readTimeout,4000);
    }
    private void scheduleNext(){
        a.timer.removeCallbacks(readTimeout);
        a.timer.removeCallbacks(poll);
        a.timer.postDelayed(poll,AntStatus.Poll.QUIET_MS);
    }
    private void onAntFrame(AntStatus result,byte[] raw,boolean earlier){
        if(request.acceptReply(earlier)&&request.idle())verified();
        if(request.idle())scheduleNext();
        reading=result;
        if(bound())center.energySample(result);
        status("已校验 · "+mode());
    }
    private void incoming(BluetoothGatt g,BluetoothGattCharacteristic ch,byte[] bytes){
        if(bytes==null||!DATA.equals(ch.getUuid()))return;
        byte[] copy=bytes.clone();
        a.timer.post(()->{
            if(g!=gatt||ch!=data||!wanted||!center.foreground)return;
            if(!ant){
                if(capture.active()&&!subscribing){
                    capture.receive(SystemClock.elapsedRealtime(),copy);
                    advanceApt();
                }
                return;
            }
            if(antSubscribed)decoder.accept(copy,SystemClock.elapsedRealtime());
        });
    }
    private final BluetoothGattCallback callback=new BluetoothGattCallback(){
        @Override public void onConnectionStateChange(BluetoothGatt g,int code,int next){
            a.timer.post(()->{
                if(g!=gatt)return;
                if(code!=BluetoothGatt.GATT_SUCCESS||next==BluetoothProfile.STATE_DISCONNECTED){
                    // A new link must discover and subscribe again before issuing its own query.
                    if(capture.active())capture.finish(SystemClock.elapsedRealtime(),"连接中断 "+code);
                    fail("连接中断 "+code,true);
                }
                else if(next==BluetoothProfile.STATE_CONNECTED)discover();
            });
        }
        @Override public void onServicesDiscovered(BluetoothGatt g,int code){
            a.timer.post(()->{
                if(g!=gatt||phase!=Phase.DISCOVERING)return;
                if(code!=BluetoothGatt.GATT_SUCCESS)fail("服务发现失败",true);else ready();
            });
        }
        @Override public void onDescriptorWrite(BluetoothGatt g,BluetoothGattDescriptor d,int code){
            a.timer.post(()->{
                if(g!=gatt||d.getCharacteristic()!=data||!CCC.equals(d.getUuid()))return;
                if(!ant){
                    if(!subscribing||!capture.active())return;
                    subscribing=false;
                    a.timer.removeCallbacks(aptTimeout);
                    if(code!=BluetoothGatt.GATT_SUCCESS){aptFailed("订阅失败 "+code);return;}
                    sendApt();return;
                }
                if(!subscribing)return;
                subscribing=false;a.timer.removeCallbacks(timeout);
                if(code!=BluetoothGatt.GATT_SUCCESS){fail("状态订阅失败 "+code,true);return;}
                antSubscribed=true;status("等待有效数据 · "+mode());query();
            });
        }
        @Override public void onCharacteristicWrite(BluetoothGatt g,BluetoothGattCharacteristic ch,int code){
            a.timer.post(()->{
                if(g!=gatt)return;
                if(!ant){
                    if(ch!=aptWrite||!capture.active())return;
                    if(code!=BluetoothGatt.GATT_SUCCESS){aptFailed("查询失败 "+code);return;}
                    capture.written();advanceApt();return;
                }
                if(ch!=data||!request.writing())return;
                if(code!=BluetoothGatt.GATT_SUCCESS){queryFailed("状态查询失败 "+code);return;}
                if(request.written()){verified();scheduleNext();}
                else{
                    a.timer.removeCallbacks(readTimeout);
                    a.timer.postDelayed(readTimeout,4000);
                }
            });
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic ch){
            if(Build.VERSION.SDK_INT<33)incoming(g,ch,ch.getValue());
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic ch,byte[] data){
            incoming(g,ch,data);
        }
    };
}
