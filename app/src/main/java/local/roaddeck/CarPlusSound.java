package local.roaddeck;

import java.io.IOException;
import java.security.GeneralSecurityException;
import static local.roaddeck.CarPlusWire.*;

/** Per-socket CarLife audio state. A bad encrypted packet never becomes raw speaker data. */
final class CarPlusSound {
    private static final int[] RATES={96000,88200,64000,48000,44100,32000,24000,22050,16000,12000,11025,8000,7350};
    enum Event { CONFIG,PCM,AAC,PAUSE,END,IGNORE }
    static final class Format {
        final int rate,channels;
        Format(int hz,int layout,int bits)throws IOException{
            rate=hz;
            channels=layout==1||layout==4?1:layout==2||layout==12?2:0;
            if(index()<0||channels==0||(bits!=16&&bits!=2))throw new IOException("audio format");
        }
        private int index(){
            for(int i=0;i<RATES.length;i++)if(rate==RATES[i])return i;
            return -1;
        }
        byte[] aacConfig(){
            int config=(2<<11)|(index()<<7)|(channels<<3); // AAC-LC AudioSpecificConfig
            return new byte[]{(byte)(config>>8),(byte)config};
        }
    }
    private final CarPlusWire wire;
    private final boolean guidance;
    private boolean encrypted;
    Format format;
    byte[] payload=EMPTY;
    CarPlusSound(CarPlusWire wire,boolean guidance){this.wire=wire;this.guidance=guidance;}

    Event accept(Packet packet)throws IOException,GeneralSecurityException{
        payload=EMPTY;
        if(!wire.started||(packet.type>>>16)!=(guidance?4:3))return Event.IGNORE;
        int id=packet.type&65535;
        if(id==2){format=null;return Event.END;}
        if(!guidance&&id==3)return Event.PAUSE;
        boolean config=id==1,pcm=id==(guidance?3:6),aac=id==(guidance?4:7);
        if(!config&&(!pcm&&!aac||format==null))return Event.IGNORE;
        byte[] b=packet.body;
        if(config){
            format=null;
            // Some hosts send a compact, plain protobuf on the auxiliary sockets.
            // Lock the framing for the stream from its format, never guess per PCM packet.
            if(b.length==0||b.length>256)throw new IOException("audio configuration");
            encrypted=b.length%16==0;
            if(encrypted)b=wire.audio(b);
            format=new Format(Fields.num(b,1),Fields.num(b,2),Fields.num(b,3));
            return Event.CONFIG;
        }
        if(encrypted)b=wire.audio(b);
        if(b.length==0||b.length>MAX_AUDIO||pcm&&b.length%(2*format.channels)!=0)
            throw new IOException("audio frame");
        payload=b;
        return pcm?Event.PCM:Event.AAC;
    }
}
