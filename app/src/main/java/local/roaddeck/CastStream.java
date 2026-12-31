package local.roaddeck;

import android.graphics.Canvas;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.SystemClock;
import android.view.Surface;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;

/** One frame per request. Both modes accept legacy states or AE5 key frames. RDC1 stays in the simulator. */
final class CastStream extends Thread {
    interface Listener { void update(CastStream source,String message,boolean done); }
    private final Listener listener;
    private final Socket socket;
    private final boolean wireless;
    private volatile PxcSession pxc;
    private AwakenLink.Request link;
    private PxcWire.Profile linkProfile;
    private boolean usb60;
    private boolean rateHintRejected;
    boolean link(){return link!=null;}
    boolean trial(){return pxc!=null;}
    String castStats(){return pxc==null?"":pxc.log.notice();}
    PxcWire.Ports conflict(){return pxc==null?null:pxc.conflict();}
    void endTrial(String message){if(pxc!=null)pxc.log.end(message);}
    boolean wifi(){return wireless;}
    private final CastKeys keys;
    private final CastFrame frame;
    private final DesktopFrame desktop;
    GeometryLink geometry;
    private final CastPattern pattern;
    private final CarPlusInput carPlus;
    private PhoneMirror mirror;
    // Called only after startForeground(...MEDIA_PROJECTION) for this session.
    void startMirror(Main a,android.content.Intent consent,Runnable stopped){
        mirror=new PhoneMirror(a,consent,stopped);
        start();
    }
    private volatile boolean openingSource,openingSession;
    private volatile boolean closed;
    private volatile long progress=SystemClock.elapsedRealtime();
    private long lastCaptureWarn;
    boolean responsive(){
        boolean setup=openingSession||openingSource||pxc!=null&&!pxc.ready();
        return !closed&&CastQuality.responsive(SystemClock.elapsedRealtime()-progress,setup);
    }
    // Connect and media negotiation each have their own bounded wait in PxcSession.
    private void openSession(PxcSession session)throws IOException{
        openingSession=true;
        progress=SystemClock.elapsedRealtime();
        try{session.open(()->progress=SystemClock.elapsedRealtime());}
        finally{progress=SystemClock.elapsedRealtime();openingSession=false;}
    }

    CastStream(Listener listener,int[] mapping){
        super("RoadDeck-Cast");
        socket=new Socket();wireless=false;pxc=null;
        this.listener=listener;keys=new CastKeys(mapping);frame=new CastFrame();desktop=null;pattern=null;carPlus=null;
    }
    CastStream(Listener listener,DesktopFrame desktop,Socket paired,PxcSession session,AwakenLink.Request link){
        super("RoadDeck-Desktop");
        this.link=link;
        pxc=session;wireless=paired!=null||(pxc!=null&&pxc.wifi());socket=paired==null?new Socket():paired;
        this.listener=listener;this.desktop=desktop;keys=null;frame=null;pattern=null;carPlus=null;
    }
    CastStream(Listener listener,PxcSession session,boolean phone){
        super(phone?"RoadDeck-Mirror":"RoadDeck-Pattern");
        this.listener=listener;pxc=session;wireless=session.wifi();socket=new Socket();
        desktop=null;keys=null;frame=null;pattern=phone?null:new CastPattern();carPlus=null;
    }
    CastStream(Listener listener,PxcSession session,CarPlusInput input){
        super("RoadDeck-CarPlus");
        this.listener=listener;pxc=session;wireless=session.wifi();socket=new Socket();
        desktop=null;keys=null;frame=null;pattern=null;carPlus=input;
    }
    void cancel(){
        closed=true;
        endTrial(pattern==null?"手机已停止投屏":"手机已停止动态测试图");
        if(pxc!=null)pxc.finish();
        if(desktop!=null)desktop.close();
        if(carPlus!=null)carPlus.close();
        if(mirror!=null)mirror.stop();
        interrupt();
        if(wireless)CastWifi.disconnect(socket);
        else try{socket.close();}catch(IOException ignored){}
    }
    @Override public void run(){
        String result=link!=null?"AWAKEN Link 已断开":pxc==null?"电脑已断开":"车机投屏已结束";
        try{
            if(geometry!=null){
                result="几何面板已断开";
                long period=geometry.periodNanos(),next=System.nanoTime();
                while(!closed){
                    if(!geometry.render(desktop,SystemClock.elapsedRealtime()))break;
                    progress=SystemClock.elapsedRealtime();
                    next+=period;
                    long remaining=next-System.nanoTime();
                    if(remaining>0)java.util.concurrent.locks.LockSupport.parkNanos(remaining);
                    else next=System.nanoTime();
                }
                return;
            }
            if(pxc!=null){
                project();
                return;
            }
            if(!wireless)socket.connect(new InetSocketAddress("127.0.0.1",38625),3000);
            socket.setSoTimeout(4000);socket.setTcpNoDelay(true);
            DataInputStream in=new DataInputStream(socket.getInputStream());
            DataOutputStream out=new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            if(link!=null&&link.width>0){
                java.util.List<PxcWire.Profile> offers=LinkSize.candidates(desktop.width(),desktop.height(),
                    link.width,link.height,p->encoderFor(p)!=null);
                if(offers.isEmpty()){result="本机没有可用的 H.264 编码规格";return;}
                linkProfile=LinkSize.send(in,out,offers);
                desktop.linkSize(linkProfile);
                encode(in,out);
                return;
            }
            if(link!=null){
                int supported=0;
                for(int i=0;i<AwakenLink.MODES.length;i++)
                    if(encoderFor(AwakenLink.MODES[i])!=null)supported|=1<<i;
                if((supported&link.profiles)==0){result="两端没有共同的 H.264 规格";return;}
                linkProfile=link.approve(out,supported);
                encode(in,out);
                return;
            }
            if(wireless){out.writeInt(0x4f4b5731);out.flush();}
            int hello=in.readInt();
            usb60=!wireless&&desktop!=null&&hello==0x52444336; // Opt-in USB benchmark, RDC3 stays at 30.
            if(!usb60&&hello!=(desktop==null?0x52444331:0x52444333)){
                result=desktop==null?"请启动五键模拟接收端":"请启动新版桌面投屏接收端";
                return;
            }
            if(desktop!=null){
                out.writeShort(CastSize.WIDTH);out.writeShort(CastSize.HEIGHT);out.flush();
            }
            encode(in,out);
        }catch(EncoderUnavailable e){result="手机 H.264 编码器启动失败，请关闭其他录屏或投屏后重试";}
        catch(CarPlusInput.Failure e){result=e.getMessage();}
        catch(ConnectException e){result=pxc!=null?pxc.status():"未连接，请先启动电脑接收端";}
        catch(SocketTimeoutException e){result=link!=null?"AWAKEN Link 接收端超时":pxc!=null?"车机拉帧超时":"连接超时，请重启电脑接收端";}
        catch(IOException e){result=mirror!=null&&"mirror timeout".equals(e.getMessage())?
            "系统未提供镜像画面，请重新选择共享内容":pxc!=null?pxc.status():wireless?"无线投屏已断开，请检查 Wi-Fi 和接收端":"连接已断开，请检查 USB 和接收端";}
        catch(RuntimeException e){
            if(pxc!=null)pxc.log.step("[frame] 编码器异常："+e.getClass().getSimpleName());
            result=geometry!=null?"几何面板画面传输已中断":"H.264 编码不可用，请重新连接";
        }
        finally{
            if(pxc!=null){
                endTrial(result);
                if(closed)pxc.finish();else pxc.close();
            }
            if(carPlus!=null)carPlus.release();
            if(mirror!=null)mirror.release();
            try{socket.close();}catch(IOException ignored){}
            if(desktop!=null)desktop.close();
            if(!closed)listener.update(this,result,true);
        }
    }
    private void project()throws IOException{
        int attempts=0;
        // The Car+ INIT must use the accepted media offer, including on a local bench.
        if(!pxc.ready())openSession(pxc);
        if(carPlus!=null){
            PxcWire.Profile p=pxc.profile();
            openingSource=true;
            try{carPlus.open(p.width,p.height,p.fps);}
            finally{progress=SystemClock.elapsedRealtime();openingSource=false;}
        }
        if(mirror!=null){
            mirror.open(pxc.profile());
            pxc.log.step("[input] 系统已授权镜像 · 不传声音和按键");
        }
        if(pattern!=null)pxc.log.step("[frame] 动态测试图 · 不采集桌面，不执行车机按键");
        while(!closed){
            PxcSession current=pxc;
            progress=SystemClock.elapsedRealtime();
            // The first wireless session was negotiated before the foreground service started.
            if(!current.ready())openSession(current);
            progress=SystemClock.elapsedRealtime();
            listener.update(this,"车机已完成协商，等待拉帧",false);
            try{encode(null,null);return;}
            catch(CarPlusInput.Failure inputFailure){throw inputFailure;}
            catch(IOException failure){
                if(mirror!=null)throw failure; // Never reconnect a screen share without a new grant.
                if(closed||!current.retryable(failure,attempts))throw failure;
                current.close();
                pendingPull=false;
                if(carPlus!=null)carPlus.resetKeys(false);
                if(desktop!=null)desktop.resetInput();
                String message="无线连接中断，正在重连 "+(++attempts)+"/2";
                current.log.step("[reconnect] "+message);listener.update(this,message,false);
                try{Thread.sleep(1000L*attempts);}
                catch(InterruptedException e){Thread.currentThread().interrupt();return;}
                if(closed)return;
                pxc=current.restart();
                current.log.beginRetry();
                if(closed){pxc.close();return;}
            }
        }
    }
    private boolean pendingPull;
    private void encode(DataInputStream in,DataOutputStream out)throws IOException{
        PxcWire.Profile profile=usb60?new PxcWire.Profile(600,60,6291456):
            link!=null?linkProfile:pxc==null?PxcWire.Profile.DEFAULT:pxc.profile();
        while(!closed){
            try{encode(in,out,profile);return;}
            catch(RetryWithoutHint retry){rateHintRejected=true;}
            catch(RetryEncoder retry){profile=pxc.profile();}
            catch(RestartEncoder reset){
                // The 114 request is still outstanding. Do not read another one or replay keys.
                if(carPlus!=null)carPlus.resetKeys(true);
                if(desktop!=null)desktop.resetInput();
            }catch(PxcSession.VideoReplaced replaced){
                // Start a fresh AVC sequence with its own configuration and key frame.
                pendingPull=false;
                if(carPlus!=null)carPlus.resetKeys(false);
                if(desktop!=null)desktop.resetInput();
            }catch(IllegalStateException|IllegalArgumentException encoder){
                if(closed||pxc==null||pxc.negotiated()||!profile.canReduce())throw encoder;
                // Finish the outstanding pull without replaying its key.
                profile=profile.standard();
                pxc.log.step("高清编码失败，回退至 "+profile.label());
            }
        }
    }
    private static final class RestartEncoder extends IOException {}
    private static final class RetryEncoder extends IOException {}
    private static final class RetryWithoutHint extends IOException {}
    private static final class EncoderUnavailable extends RuntimeException {}
    static String encoderFor(PxcWire.Profile profile){
        try{
            return new android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS)
                .findEncoderForFormat(formatFor(profile,false));
        }catch(RuntimeException unavailable){return null;}
    }
    static String alternateEncoder(PxcWire.Profile profile,String failed){
        MediaFormat format=formatFor(profile,true);
        try{
            android.media.MediaCodecList list=new android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS);
            MediaCodecInfo[] codecs=list.getCodecInfos();
            // findEncoderForFormat may have returned an alias of the same component.
            String failedComponent=failed;
            if(android.os.Build.VERSION.SDK_INT>=29){
                for(MediaCodecInfo info:codecs)if(failed.equals(info.getName())){
                    failedComponent=info.getCanonicalName();
                    break;
                }
            }
            for(MediaCodecInfo info:codecs){
                if(!info.isEncoder()||failed.equals(info.getName()))continue;
                try{
                    if(android.os.Build.VERSION.SDK_INT>=29&&
                        (info.isAlias()||failedComponent.equals(info.getCanonicalName())))continue;
                    MediaCodecInfo.CodecCapabilities caps=info.getCapabilitiesForType("video/avc");
                    // isFormatSupported does not guarantee support for createInputSurface().
                    if(!caps.isFormatSupported(format))continue;
                    for(int color:caps.colorFormats)
                        if(color==MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)return info.getName();
                }catch(RuntimeException unsupported){/* Not an AVC surface encoder. */}
            }
        }catch(RuntimeException unavailable){return null;}
        return null;
    }
    private static MediaFormat formatFor(PxcWire.Profile profile,boolean compatible){
        MediaFormat format=MediaFormat.createVideoFormat("video/avc",profile.width,profile.height);
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        format.setInteger(MediaFormat.KEY_BIT_RATE,profile.bitrate);
        format.setInteger(MediaFormat.KEY_FRAME_RATE,profile.fps);
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
        // Some vendor components advertise support but reject optional keys
        // during configure(). Retain AVC surface input and one frame per pull.
        if(compatible)return format;
        format.setInteger(MediaFormat.KEY_PRIORITY,0);
        if(android.os.Build.VERSION.SDK_INT>=29)
            format.setInteger(MediaFormat.KEY_MAX_B_FRAMES,0);
        format.setInteger(MediaFormat.KEY_PROFILE,MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline);
        return format;
    }
    private void encode(DataInputStream in,DataOutputStream out,PxcWire.Profile profile)throws IOException{
        if(desktop!=null)desktop.fastDesktop(usb60||pxc!=null&&profile.fps>30);
        if(desktop!=null&&pxc!=null){
            int panel=CastSize.panelHeight(profile.width,profile.height,pxc.fullOutput());
            desktop.panelHeight(panel);
            if(panel!=CastSize.HEIGHT)pxc.log.step("[frame] 桌面自适应布局 · 1024×"+panel);
        }
        boolean negotiated=pxc!=null&&pxc.negotiated();
        boolean compatible=negotiated&&pxc.compatibleFormat();
        MediaFormat format=formatFor(profile,compatible);
        int rate=rateHintRejected?0:CastQuality.encoderRate(profile.fps,desktop!=null,compatible);
        if(rate>0)format.setInteger(MediaFormat.KEY_OPERATING_RATE,rate);
        MediaCodec codec=null;
        Surface input=null;
        try{
            String stage="创建";
            try{
                codec=link!=null?MediaCodec.createByCodecName(encoderFor(profile)):
                    negotiated?MediaCodec.createByCodecName(pxc.encoder()):
                    MediaCodec.createEncoderByType("video/avc");
                stage="配置";
                codec.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);
                stage="创建输入 Surface";
                input=codec.createInputSurface();
                stage="启动";
                codec.start();
            }catch(IOException|IllegalStateException|IllegalArgumentException failed){
                // No pull or key has been consumed. Drop only the optional hint before
                // asking the session to reduce the negotiated encoder settings.
                if(!closed&&rate>0&&codec!=null){
                    if(pxc!=null)pxc.log.step("[frame] 编码器启动未完成，保留帧率并移除性能提示重试");
                    throw new RetryWithoutHint();
                }
                if(!closed&&negotiated){
                    String detail=failed.getClass().getSimpleName();
                    if(failed instanceof MediaCodec.CodecException){
                        MediaCodec.CodecException error=(MediaCodec.CodecException)failed;
                        detail+=" · 错误码 "+error.getErrorCode()+(error.isTransient()?" · 暂时不可用":"")+
                            (error.isRecoverable()?" · 可恢复":"");
                    }
                    pxc.log.step("[frame] H.264 "+stage+"失败 · "+pxc.encoder()+" · "+profile.label()+" · "+detail);
                    if(pxc.retryEncoder(profile))throw new RetryEncoder();
                    throw new EncoderUnavailable();
                }
                throw failed;
            }
            if(carPlus!=null)carPlus.attach(input,profile);
            if(mirror!=null)mirror.attach(input);
            android.os.Bundle keyFrame=new android.os.Bundle();
            keyFrame.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME,0);
            try{codec.setParameters(keyFrame);}
            catch(IllegalArgumentException|IllegalStateException unsupported){
                if(pxc!=null)pxc.log.step("编码器未接受关键帧请求，使用默认首帧");
            }
            if(pxc!=null){
                pxc.log.encoder(profile);
                pxc.log.step("H.264 编码器已启动："+codec.getName());
            }
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            PxcWire.AccessUnit packet=new PxcWire.AccessUnit();
            long begin=SystemClock.elapsedRealtime(),last=begin;
            int sent=0,count=-1;
            long nextCapture=0,lastReport=begin;
            boolean paced=usb60||link!=null||pxc!=null&&pxc.adaptive();
            boolean priority=pxc!=null&&pxc.preferFrames();
            CastQuality quality=new CastQuality(profile.fps,profile.bitrate,begin,priority);
            PxcDiagnostics.Timing timing=new PxcDiagnostics.Timing();
            boolean dynamic=paced&&pxc!=null&&pxc.dynamic(),changeRate=true;
            Ae5Keys inputKeys=new Ae5Keys();
            while(!closed){
                timing.beforePull=System.nanoTime();
                int code=pendingPull?-1:pxc!=null?pxc.next():link!=null?AwakenLink.key(in):inputKeys.read(in,desktop!=null);
                if(code<0&&!pendingPull)return;
                pendingPull=pxc!=null;
                if(pxc!=null&&pxc.restartEncoder())throw new RestartEncoder();
                timing.pulled=System.nanoTime();
                timing.limit=quality.fps();
                if(paced){
                    long wait=nextCapture-timing.pulled;
                    if(wait>0)try{java.util.concurrent.TimeUnit.NANOSECONDS.sleep(wait);}
                    catch(InterruptedException e){Thread.currentThread().interrupt();return;}
                    // Compensate for timer rounding, never catch up a backlog of late pulls.
                    long actual=System.nanoTime();
                    long start=wait<=0?actual:Math.max(actual-1000000L,nextCapture);
                    nextCapture=start+1000000000L/timing.limit;
                }
                timing.started=System.nanoTime();
                long now=SystemClock.elapsedRealtime();
                if(carPlus!=null)carPlus.key(pxc.deliverKey(code),pxc.keyTime());
                if(keys!=null)keys.sample(code,now);
                packet.reset();
                // Capture and draw once per pull request, then wait for encoder output. Repeating
                // PixelCopy while the codec is briefly busy can pile up stale UI copies.
                boolean submitted=false;
                long frameDeadline=Long.MAX_VALUE;
                while(!closed){
                    if(!submitted){
                        boolean captured=true;
                        if(desktop!=null){
                            captured=desktop.copy(code);
                            long captureAt=SystemClock.elapsedRealtime();
                            if(!captured&&!closed&&pxc!=null&&captureAt-lastCaptureWarn>3000){
                                lastCaptureWarn=captureAt;
                                pxc.log.step("画面抓取未完成，本帧留黑，等待恢复");
                            }
                        }
                        if(closed)return;
                        if(mirror!=null){
                            mirror.draw(profile.width,profile.height);
                        }else if(carPlus!=null){
                            carPlus.draw(profile.width,profile.height);
                        }else{
                            Canvas c=input.lockHardwareCanvas();
                            try{
                                if(pattern!=null){
                                    c.scale(profile.width/(float)CastSize.WIDTH,1);
                                    pattern.draw(c,profile);
                                }else if(!captured)c.drawColor(android.graphics.Color.BLACK);
                                else if(desktop!=null)drawDesktop(c,profile);
                                else frame.draw(c,keys,SystemClock.elapsedRealtime()-begin);
                            }
                            finally{input.unlockCanvasAndPost(c);}
                        }
                        timing.submitted=System.nanoTime();
                        submitted=true;
                        frameDeadline=SystemClock.elapsedRealtime()+3000;
                    }
                    if(drain(codec,info,packet))break;
                    if(SystemClock.elapsedRealtime()>frameDeadline)
                        throw new IllegalStateException("encoder output timeout");
                }
                if(closed)return;
                if(pxc!=null){
                    timing.encoded=System.nanoTime();
                    // First access-unit validation uses exact-length data, including on restart.
                    boolean first=sent==0&&pxc.negotiated();
                    byte[] data=first?packet.toByteArray():packet.storage();
                    if(first&&!PxcWire.randomAccess(data)){
                        try{data=PxcWire.firstAccessUnit(data,codecConfig(codec.getOutputFormat()));}
                        catch(IOException missing){
                            pxc.log.step("[video] 首帧缺少 SPS、PPS 或 IDR，未发送");throw missing;
                        }
                    }
                    int length=first?data.length:packet.size();
                    if(!pxc.send(data,length)){
                        pxc.restartEncoder();
                        throw new RestartEncoder();
                    }
                    timing.finished=System.nanoTime();
                    pendingPull=false;
                    progress=SystemClock.elapsedRealtime();
                    if(pattern!=null){
                        pattern.sent++;
                        if(sent==0||progress-lastReport>=1000){
                            listener.update(this,"测试图已发送 "+pattern.sent+" 帧 · "+profile.width+"×"+profile.height,false);
                            lastReport=progress;
                        }
                    }
                    long cost=progress-now;
                    pxc.log.sent(progress,length,cost,carPlus==null?-1:carPlus.updates(),timing);
                    if(dynamic&&quality.sample(progress,cost)){
                        if(changeRate)try{
                            android.os.Bundle params=new android.os.Bundle();
                            params.putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE,quality.bitrate());
                            codec.setParameters(params);
                        }catch(RuntimeException unsupported){changeRate=false;}
                        pxc.log.step((priority?"帧率优先 · 上限 ":"自适应上限 ")+quality.fps()+" fps"+(changeRate?" · "+quality.bitrate()/1000+" kbps":" · 固定码率"));
                    }
                    if(++sent==1&&pattern==null){
                        listener.update(this,"已发送首帧，请查看车机画面",false);
                    }else if(sent==30){
                        pxc.log.step("[frame] 累计发送 30 帧");
                    }else if(sent%300==0){
                        pxc.log.step("[frame] 已发送 "+sent+" 帧，最近视频包 "+packet.size()+" 字节");
                    }
                    continue;
                }
                if(link!=null&&sent==0){
                    byte[] first=packet.toByteArray();
                    if(!PxcWire.randomAccess(first))first=PxcWire.firstAccessUnit(first,codecConfig(codec.getOutputFormat()));
                    out.writeInt(first.length);out.write(first);out.flush();
                    progress=SystemClock.elapsedRealtime();sent++;
                    listener.update(this,"AWAKEN Link 已发送首帧 · "+profile.label(),false);
                    continue;
                }
                out.writeInt(packet.size());
                if(keys!=null){
                    out.writeInt(keys.count);out.writeByte(keys.lastSlot+1);out.writeByte(keys.lastAction);
                }
                packet.writeTo(out);out.flush();
                progress=SystemClock.elapsedRealtime();sent++;
                if(keys!=null&&(count!=keys.count||now-last>=1000)){
                    listener.update(this,"电脑已连接  ·  "+sent+" 帧  ·  "+keys.feedback(),false);
                    count=keys.count;last=now;
                }
            }
        }finally{
            if(carPlus!=null)carPlus.detach();
            if(mirror!=null)mirror.detach();
            try{if(codec!=null)codec.release();}finally{if(input!=null)input.release();}
        }
    }
    private static byte[] codecConfig(MediaFormat output)throws IOException{
        ByteArrayOutputStream config=new ByteArrayOutputStream();
        for(String key:new String[]{"csd-0","csd-1"}){
            ByteBuffer value=output.getByteBuffer(key);
            if(value==null)continue;
            ByteBuffer view=value.duplicate();
            if(view.remaining()>65536-config.size())throw new IOException("AVC config");
            byte[] bytes=new byte[view.remaining()];view.get(bytes);config.write(bytes);
        }
        return config.toByteArray();
    }
    private void drawDesktop(Canvas c,PxcWire.Profile profile){
        int width=profile.width,height=profile.height;
        int panel=CastSize.panelHeight(width,height,pxc!=null&&pxc.fullOutput());
        if(link!=null&&link.width>0||width==CastSize.WIDTH&&height==panel){desktop.draw(c);return;}
        int w=CastSize.span(CastSize.WIDTH,panel,width,height);
        int h=CastSize.span(panel,CastSize.WIDTH,height,width);
        c.drawColor(android.graphics.Color.BLACK);
        int save=c.save();
        try{
            c.translate((width-w)/2f,(height-h)/2f);
            c.scale(w/(float)CastSize.WIDTH,h/(float)panel);
            desktop.draw(c);
        }finally{c.restoreToCount(save);}
    }
    private boolean drain(MediaCodec codec,MediaCodec.BufferInfo info,PxcWire.AccessUnit packet){
        while(!closed){
            int index=codec.dequeueOutputBuffer(info,40000);
            if(index==MediaCodec.INFO_TRY_AGAIN_LATER)return false;
            if(index<0)continue;
            try{
                if(info.size==0)continue;
                packet.append(codec.getOutputBuffer(index),info.offset,info.size);
                if((info.flags&(MediaCodec.BUFFER_FLAG_CODEC_CONFIG|MediaCodec.BUFFER_FLAG_PARTIAL_FRAME))==0)return true;
            }finally{codec.releaseOutputBuffer(index,false);}
        }
        return false;
    }
}
