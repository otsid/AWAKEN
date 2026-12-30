package local.roaddeck;

import android.media.*;
import android.os.Build;
import android.os.SystemClock;
import java.io.*;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.util.function.Consumer;
import static local.roaddeck.CarPlusSound.*;

/** One reader per audio socket. No work on the projection, control or UI thread. */
final class CarPlusAudio {
    static final class Mix {
        volatile long promptUntil;
        volatile boolean closed;
    }
    private final Mix mix;
    private final boolean speech;
    private final CarPlusSound sound;
    private final Consumer<String> log;
    private final String label;
    private AudioTrack track;
    private long framesWritten;
    private boolean ducked;
    private MediaCodec decoder;
    private Format output;
    private boolean reported,warned;
    private final MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();

    CarPlusAudio(Mix mix,CarPlusWire protocol,boolean speech,Consumer<String> log){
        this.mix=mix;this.speech=speech;this.log=log;
        sound=new CarPlusSound(protocol,speech);
        label=speech?"导航语音":"媒体音频";
    }
    void read(InputStream input){
        DataInputStream in=new DataInputStream(new BufferedInputStream(input));
        try{
            while(!mix.closed){
                CarPlusWire.Packet packet=CarPlusWire.receiveAudio(in);
                if(mix.closed)break;
                try{
                    switch(sound.accept(packet)){
                        case CONFIG:
                            reset(false);output=sound.format;break;
                        case PCM:
                            if(decoder!=null){reset(false);output=sound.format;}
                            play(ByteBuffer.wrap(sound.payload));break;
                        case AAC: decode(sound.payload);break;
                        case PAUSE:
                            reset(false);output=sound.format;break;
                        case END:
                            if(speech&&decoder!=null)decode(null);
                            reset(speech);break;
                        default:break;
                    }
                }catch(IOException|GeneralSecurityException|RuntimeException invalid){
                    reset(false);
                    output=sound.format;
                    if(!warned&&!mix.closed){warned=true;log.accept(label+"格式或输出异常，已跳过");}
                }finally{sound.payload=CarPlusWire.EMPTY;}
            }
        }catch(IOException|RuntimeException stopped){
            if(!mix.closed)log.accept(label+"通道已停止");
        }finally{reset(false);}
    }
    private void reset(boolean finish){
        releaseTrack(finish);
        if(decoder!=null)try{decoder.release();}catch(RuntimeException ignored){}
        decoder=null;output=null;
    }
    private void releaseTrack(boolean finish){
        if(track==null)return;
        try{
            if(finish&&!mix.closed){
                // Short prompts can be fully queued when their end marker arrives.
                long end=SystemClock.elapsedRealtime()+500;
                while(!mix.closed&&SystemClock.elapsedRealtime()<end
                        &&Integer.toUnsignedLong(track.getPlaybackHeadPosition())<framesWritten)
                    SystemClock.sleep(5);
                track.stop();
            }
            else{track.pause();track.flush();}
        }catch(RuntimeException ignored){}
        try{track.release();}catch(RuntimeException ignored){}
        track=null;
    }
    private AudioTrack create()throws IOException{
        int mask=output.channels==1?AudioFormat.CHANNEL_OUT_MONO:AudioFormat.CHANNEL_OUT_STEREO;
        int min=AudioTrack.getMinBufferSize(output.rate,mask,AudioFormat.ENCODING_PCM_16BIT);
        if(min<=0)throw new IOException("output format");
        AudioAttributes.Builder attrs=new AudioAttributes.Builder()
            .setUsage(speech?AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE:AudioAttributes.USAGE_MEDIA)
            .setContentType(speech?AudioAttributes.CONTENT_TYPE_SPEECH:AudioAttributes.CONTENT_TYPE_MUSIC);
        if(Build.VERSION.SDK_INT>=29)attrs.setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_NONE);
        AudioFormat format=new AudioFormat.Builder().setSampleRate(output.rate)
            .setChannelMask(mask).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build();
        // Leave the system route and volume untouched. Car+ owns source playback.
        return new AudioTrack.Builder().setAudioAttributes(attrs.build()).setAudioFormat(format)
            .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(Math.max(min*2,output.rate/5*output.channels)).build();
    }
    private void play(ByteBuffer pcm)throws IOException{
        if(mix.closed||!pcm.hasRemaining()||pcm.remaining()%(2*output.channels)!=0)return;
        if(track==null){
            track=create();
            framesWritten=0;ducked=false;
            if(Build.VERSION.SDK_INT>=31)track.setStartThresholdInFrames(1);
            track.play();
        }
        long deadline=SystemClock.elapsedRealtime()+750;
        while(!mix.closed&&pcm.hasRemaining()){
            long now=SystemClock.elapsedRealtime();
            if(!speech&&ducked!=(now<mix.promptUntil)){
                ducked=now<mix.promptUntil;
                track.setVolume(ducked?0.28f:1f);
            }
            int written=track.write(pcm,pcm.remaining(),AudioTrack.WRITE_NON_BLOCKING);
            if(written<0||written==0&&now>=deadline)throw new IOException("audio write");
            if(written==0){SystemClock.sleep(4);continue;}
            framesWritten+=written/(2*output.channels);
            if(speech)mix.promptUntil=now+200+1000L*track.getBufferSizeInFrames()/output.rate;
            deadline=now+750;
            if(!reported){reported=true;log.accept(label+"已写入系统输出");}
        }
    }
    private void decode(byte[] frame)throws IOException{
        if(decoder==null){
            Format f=sound.format;
            MediaFormat config=MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC,f.rate,f.channels);
            config.setByteBuffer("csd-0",ByteBuffer.wrap(f.aacConfig()));
            if(frame.length>=7&&(frame[0]&255)==255&&(frame[1]&246)==240)
                config.setInteger(MediaFormat.KEY_IS_ADTS,1);
            decoder=MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            decoder.configure(config,null,null,0);decoder.start();
        }
        drain(false);
        int index=decoder.dequeueInputBuffer(15000);
        if(index<0)throw new IOException("audio input");
        int size=frame==null?0:frame.length;
        if(size!=0){
            ByteBuffer input=decoder.getInputBuffer(index);
            if(input==null||size>input.capacity())throw new IOException("audio size");
            input.clear();input.put(frame);
        }
        decoder.queueInputBuffer(index,0,size,System.nanoTime()/1000,
            frame==null?MediaCodec.BUFFER_FLAG_END_OF_STREAM:0);
        drain(frame==null);
    }
    private void drain(boolean finish)throws IOException{
        long until=SystemClock.elapsedRealtime()+250;
        while(!mix.closed){
            int index=decoder.dequeueOutputBuffer(info,finish?10000:0);
            if(index==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                MediaFormat f=decoder.getOutputFormat();
                int channels=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                if(channels<1||channels>2)throw new IOException("audio channels");
                int encoding=f.containsKey(MediaFormat.KEY_PCM_ENCODING)?f.getInteger(MediaFormat.KEY_PCM_ENCODING):2;
                if(encoding!=AudioFormat.ENCODING_PCM_16BIT)throw new IOException("audio encoding");
                output=new Format(f.getInteger(MediaFormat.KEY_SAMPLE_RATE),channels,16);
                releaseTrack(false);
            }else if(index<0){
                if(!finish||SystemClock.elapsedRealtime()>=until)return;
            }else{
                try{
                    ByteBuffer data=decoder.getOutputBuffer(index);
                    if(data!=null&&info.size>0){
                        data.position(info.offset);data.limit(info.offset+info.size);play(data);
                    }
                }finally{decoder.releaseOutputBuffer(index,false);}
                if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)return;
            }
        }
    }
}
