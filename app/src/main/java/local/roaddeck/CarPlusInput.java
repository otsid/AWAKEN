package local.roaddeck;

import android.media.*;
import android.os.Build;
import android.os.SystemClock;
import android.view.Surface;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;

/** A single user-selected local host, independent of the PXC receiver. */
final class CarPlusInput implements Closeable {
    private final CarHost host;
    private final CarChannels channels=new CarChannels();
    final class Failure extends IOException {
        Failure(String stage){super(host.title+" · "+stage+"失败，"+host.guide);}
    }
    private final PxcLog report;
    private volatile long updates;
    long updates(){return updates;}
    private volatile boolean closed;
    private volatile String failure;
    private volatile String stage="本机连接";
    private MediaCodec decoder;
    private Thread feed,drain,media,speech,buttons;
    private final CarPlusAudio.Mix mix=new CarPlusAudio.Mix();
    private final CarPlusControls controls;
    private CarPlusWire protocol;
    private CarPlusRenderer renderer;
    private final Object frames=new Object();
    private boolean pending;
    private long decoded,packet,awaitingDecode;
    private volatile long controlAt;
    private boolean paused,rendered;
    private int width,height;

    CarPlusInput(CarHost host,PxcLog progress,int[] mapping){
        this.host=host;
        report=progress;controls=new CarPlusControls(mapping);
    }
    private void log(String text){report.step("[input] "+host.title+" · "+text);}
    public void close(){
        closed=true;
        mix.closed=true;
        channels.close();
        synchronized(frames){frames.notifyAll();}
    }
    private void fail(String reason){
        synchronized(this){
            if(closed)return;
            failure=reason;closed=true;
        }
        close();
    }
    private void check()throws Failure{
        if(closed)throw new Failure(failure!=null?failure:stage);
    }
    private interface Job {void run()throws Exception;}
    private Thread worker(String label,Job task){
        Thread thread=new Thread(()->{
            try{task.run();}catch(Exception stopped){fail(label);}
        },"RoadDeck-CarPlus-"+label);
        thread.start();return thread;
    }
    private byte[] receiver(){
        if(host!=CarHost.XIAOMI)return CarPlusWire.receiver(Build.MANUFACTURER,Build.MODEL,Build.VERSION.SDK_INT);
        String[] abi=Build.SUPPORTED_ABIS;
        return CarPlusWire.carWithReceiver(Build.BOARD,Build.BRAND,abi.length>0?abi[0]:"",
            abi.length>1?abi[1]:"",Build.DEVICE,Build.DISPLAY,Build.HARDWARE,
            Build.MANUFACTURER,Build.MODEL,Build.PRODUCT);
    }
    void open(int w,int h,int fps)throws Failure{
        try{
            Socket[] peers=channels.open(host,control->{
                check();
                protocol=new CarPlusWire(control.getOutputStream(),w,h,Math.min(fps,60),host,receiver());
                stage=protocol.stage;
                protocol.begin();
                log("CarLife 4."+host.minor+(host.deferred()?" · 已发送版本，等待媒体通道":" · 已连接本机通道"));
            },control->{
                DataInputStream commands=new DataInputStream(control.getInputStream());
                long deadline=SystemClock.elapsedRealtime()+6500;
                while(!protocol.started){
                    check();
                    long left=deadline-SystemClock.elapsedRealtime();
                    if(left<=0)throw new Failure(stage);
                    control.setSoTimeout((int)left);
                    protocol.command(CarPlusWire.receive(commands,false));
                    if(!stage.equals(protocol.stage)){log(stage+"完成");stage=protocol.stage;}
                }
                control.setSoTimeout(0);
            });
            check();
            // Discard VR, incoming touch and data. No microphone or system input.
            for(int i=4;i<peers.length;i++){
                final Socket channel=peers[i];
                worker("辅助通道",()->{
                    try{
                        InputStream in=channel.getInputStream();
                        byte[] discard=new byte[8192];
                        while(!closed&&in.read(discard)!=-1){}
                    }catch(IOException ignored){}
                });
            }
            Socket control=peers[0];
            DataInputStream commands=new DataInputStream(control.getInputStream());
            DataInputStream stream=new DataInputStream(new BufferedInputStream(peers[1].getInputStream()));
            media=audio(peers[2],false);
            speech=audio(peers[3],true);
            buttons=worker("五键",()->{
                try{
                    DataOutputStream out=new DataOutputStream(peers[5].getOutputStream());
                    boolean first=true;
                    while(!closed){
                        if(controls.sendNext(protocol,out)){
                            report.sentKey(controls.feedback());
                            if(first){log("已发送首个五键指令");first=false;}
                        }
                    }
                }catch(Exception unavailable){
                    if(!closed){report.sentKey("五键通道已停止");log("五键通道已停止");}
                }
            });
            worker("控制通道",()->{
                while(!closed){
                    protocol.command(CarPlusWire.receive(commands,false));
                    controlAt=SystemClock.elapsedRealtime();
                }
            });
            width=protocol.videoWidth;height=protocol.videoHeight;
            report.input(width,height,protocol.videoRate);
            log("输入 "+width+"×"+height+" · "+protocol.videoRate+" fps");
            stage="解码初始化";
            renderer=new CarPlusRenderer();
            Surface surface=renderer.create(()->{
                synchronized(frames){
                    decoded=SystemClock.elapsedRealtime();awaitingDecode=0;updates++;
                    pending=true;frames.notifyAll();
                }
            });
            decoder=MediaCodec.createDecoderByType("video/avc");
            MediaFormat format=MediaFormat.createVideoFormat("video/avc",width,height);
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,CarPlusWire.MAX_VIDEO);
            decoder.configure(format,surface,null,0);decoder.start();
            stage="视频接收";
            feed=worker("视频接收",()->{
                long pts=0;
                while(!closed){
                    CarPlusWire.Packet frame=CarPlusWire.receive(stream,true);
                    if(frame.type!=CarPlusWire.AVC||frame.body.length==0)continue;
                    byte[] data=protocol.video(frame);
                    if(data.length==0)continue;
                    synchronized(frames){
                        long previousPacket=packet;packet=SystemClock.elapsedRealtime();
                        if(awaitingDecode==0||packet-previousPacket>=3000)awaitingDecode=packet;
                    }
                    int slot;
                    do{check();slot=decoder.dequeueInputBuffer(30000);}while(slot<0);
                    ByteBuffer input=decoder.getInputBuffer(slot);
                    if(input==null||data.length>input.capacity())throw new IOException("capacity");
                    input.clear();input.put(data);
                    decoder.queueInputBuffer(slot,0,data.length,pts,0);
                    pts+=1000000/protocol.videoRate;
                }
            });
            drain=worker("视频解码",()->{
                MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
                while(!closed){
                    int slot=decoder.dequeueOutputBuffer(info,30000);
                    if(slot>=0)decoder.releaseOutputBuffer(slot,info.size>0);
                }
            });
        }catch(Exception unavailable){throw new Failure(failure!=null?failure:stage);}
    }
    private Thread audio(Socket peer,boolean navigation){
        CarPlusAudio player=new CarPlusAudio(mix,protocol,navigation,this::log);
        return worker(navigation?"导航语音":"媒体音频",()->{
            try{player.read(peer.getInputStream());}
            catch(IOException unavailable){if(!closed)log("音频通道不可用");}
        });
    }
    void key(int code,long now){
        if(closed||paused||!rendered)return;
        synchronized(frames){
            if(SystemClock.elapsedRealtime()-decoded>=CastQuality.PAUSE_MS)return;
        }
        controls.sample(code,now);
    }
    void resetKeys(boolean waitRelease){controls.reset(waitRelease);}
    void attach(Surface output,PxcWire.Profile target)throws Failure{
        check();
        if(width!=target.width||height!=target.height||protocol.videoRate!=target.fps)
            log("保留车联输入 "+width+"×"+height+" · "+protocol.videoRate+" fps，等比适配 "+target.label());
        try{renderer.attach(output);}
        catch(RuntimeException e){throw new Failure("输出初始化");}
    }
    void detach(){if(renderer!=null)renderer.detach();}
    void draw(int w,int h)throws Failure{
        boolean update;
        CastQuality.Video state;
        synchronized(frames){
            long end=SystemClock.elapsedRealtime()+5000;
            while(!pending&&!closed&&!rendered){
                long left=end-SystemClock.elapsedRealtime();
                if(left<=0)throw new Failure("等待首帧");
                try{frames.wait(left);}catch(InterruptedException e){throw new Failure("等待画面");}
            }
            check();update=pending;pending=false;
            state=CastQuality.video(SystemClock.elapsedRealtime(),decoded,awaitingDecode,packet,controlAt);
        }
        if(state==CastQuality.Video.DECODER_STALLED)throw new Failure("视频解码停滞");
        if(state==CastQuality.Video.LOST)throw new Failure("等待画面恢复");
        boolean waiting=state==CastQuality.Video.WAIT;
        if(waiting!=paused){
            paused=waiting;controls.reset(true);report.pause(waiting);
            log(waiting?"画面暂停更新，等待新帧，已暂停五键":"画面已恢复");
        }
        try{
            if(waiting){renderer.waiting(w,h);return;}
            renderer.draw(update,width,height,w,h);
        }catch(RuntimeException unavailable){throw new Failure("画面缩放");}
        if(!rendered){rendered=true;log("首帧已解码");}
    }
    // Release codecs and EGL on the encoder thread after cancellation unblocks socket reads.
    void release(){
        close();
        boolean interrupted=Thread.interrupted();
        for(Thread worker:new Thread[]{feed,drain,media,speech,buttons}){
            if(worker!=null)try{worker.join(800);}catch(InterruptedException stop){interrupted=true;}
        }
        if(decoder!=null)try{decoder.release();}catch(RuntimeException ignored){}
        if(renderer!=null)renderer.release();
        protocol=null;
        if(interrupted)Thread.currentThread().interrupt();
    }
}
