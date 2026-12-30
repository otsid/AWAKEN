package local.roaddeck;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/** CarLife 4.0/4.1, phone-hosted connection. No session data is persisted. */
final class CarPlusWire {
    static final int MAX_VIDEO=2*1024*1024;
    static final int MAX_AUDIO=65536,HARD_KEY=0x68008;
    static final int VERSION=98305,INFO=98307,INIT=98311,START=98313,ID=98343,
        CHALLENGE=98376,VERDICT=98378,FEATURES=98386,PUBLIC_KEY=98411,KEY_ACK=98413;
    static final int MATCH=65538,PHONE=65540,SIZE=65544,PROOF=65609,ELIGIBLE=65611,
        EXCHANGE=65642,WRAPPED=65644,READY=65646,AVC=131073;
    static final byte[] EMPTY=new byte[0];

    static final class Packet {
        final int type;
        final byte[] body;
        Packet(int type,byte[] body){this.type=type;this.body=body;}
    }
    static Packet receive(DataInputStream in,boolean video)throws IOException{
        return receive(in,video,video?MAX_VIDEO:32767);
    }
    static Packet receiveAudio(DataInputStream in)throws IOException{
        return receive(in,true,MAX_AUDIO+16);
    }
    private static Packet receive(DataInputStream in,boolean video,int limit)throws IOException{
        int length=video?in.readInt():in.readUnsignedShort();
        if(length<0||length>limit)throw new IOException("length");
        if(video)in.readInt();else in.readUnsignedShort();
        int type=in.readInt();
        byte[] payload=new byte[length];
        in.readFully(payload);
        return new Packet(type,payload);
    }

    // Only scalar and length-delimited fields are needed for the handshake.
    static final class Fields extends ByteArrayOutputStream {
        private void put(int n){
            while(n>=128){write(128|(n&127));n>>>=7;}
            write(n);
        }
        Fields number(int tag,int n){put(tag<<3);put(n);return this;}
        Fields text(int tag,String value){return data(tag,value.getBytes(StandardCharsets.UTF_8));}
        Fields data(int tag,byte[] bytes){
            put((tag<<3)|2);put(bytes.length);write(bytes,0,bytes.length);return this;
        }
        private static int integer(ByteArrayInputStream in)throws IOException{
            int n=0;
            for(int shift=0;shift<=28;shift+=7){
                int b=in.read();
                if(b<0||shift==28&&b>7)throw new IOException("varint");
                n|=(b&127)<<shift;
                if(b<128)return n;
            }
            throw new IOException("varint");
        }
        static Object get(byte[] body,int wanted)throws IOException{
            ByteArrayInputStream in=new ByteArrayInputStream(body);
            while(in.available()>0){
                int key=integer(in),tag=key>>>3,wire=key&7;
                if(tag==0)throw new IOException("field");
                if(wire==0){
                    int n=integer(in);
                    if(tag==wanted)return n;
                }else{
                    int len=wire==2?integer(in):wire==1?8:wire==5?4:-1;
                    if(len<0||len>in.available())throw new IOException("field");
                    if(tag==wanted&&wire==2)
                        return new String(body,body.length-in.available(),len,StandardCharsets.UTF_8);
                    in.skip(len);
                }
            }
            return null;
        }
        static int num(byte[] body,int n)throws IOException{
            Object field=get(body,n);
            if(!(field instanceof Integer))throw new IOException("number");
            return (Integer)field;
        }
        static String str(byte[] body,int n)throws IOException{
            Object field=get(body,n);
            if(!(field instanceof String))throw new IOException("string");
            return (String)field;
        }
    }
    private final DataOutputStream out;
    private final byte[] receiver;
    private final CarHost host;
    private final int width,height,fps;
    private byte[] phone;
    private boolean matched,verified,eligible,acknowledged,requested;
    private String nonce;
    private KeyPair exchange;
    private SecretKeySpec cipherKey;
    int videoWidth,videoHeight,videoRate;
    boolean started;
    String stage="版本协商";

    CarPlusWire(OutputStream output,int w,int h,int rate,CarHost host,byte[] receiver){
        out=new DataOutputStream(output);
        width=w;height=h;fps=rate;
        this.host=host;this.receiver=receiver;
    }
    static byte[] receiver(String brand,String model,int sdk){
        return new Fields().text(1,"Android").text(2,brand).text(3,model)
            .text(4,Integer.toString(sdk)).text(5,"RoadDeck").toByteArray();
    }
    // Standard DeviceInfo numbering. Leave bootloader, build fingerprint and build host empty.
    static byte[] carWithReceiver(String board,String brand,String abi,String abi2,String device,
                                  String display,String hardware,String manufacturer,String model,String product){
        return new Fields().text(1,"Android").text(2,board).text(3,"").text(4,brand)
            .text(5,abi).text(6,abi2).text(7,device).text(8,display).text(9,"").text(10,hardware)
            .text(11,"").text(12,"RoadDeck").text(13,manufacturer).text(14,model).text(15,product).toByteArray();
    }
    private byte[] crypt(int direction,byte[] input)throws GeneralSecurityException{
        // Cipher suites are dictated by CarLife 4.0. A bad encrypted frame ends the session.
        Cipher aes=Cipher.getInstance("AES/ECB/PKCS5Padding");
        aes.init(direction,cipherKey);
        return aes.doFinal(input);
    }
    private void send(int type,Fields body)throws IOException,GeneralSecurityException{
        byte[] b=body==null?EMPTY:body.toByteArray();
        if(cipherKey!=null)b=crypt(Cipher.ENCRYPT_MODE,b);
        write(out,type,b);
    }
    private static void write(DataOutputStream out,int type,byte[] b)throws IOException{
        out.writeShort(b.length);out.writeShort(0);out.writeInt(type);out.write(b);out.flush();
    }
    void button(DataOutputStream touch,int code)throws IOException,GeneralSecurityException{
        require(started&&cipherKey!=null&&CarPlusControls.allowed(code));
        write(touch,HARD_KEY,crypt(Cipher.ENCRYPT_MODE,new Fields().number(1,code).toByteArray()));
    }
    byte[] audio(byte[] data)throws GeneralSecurityException,IOException{
        require(started&&cipherKey!=null&&data.length>0&&data.length<=MAX_AUDIO+16);
        return crypt(Cipher.DECRYPT_MODE,data);
    }
    void begin()throws IOException,GeneralSecurityException{
        send(VERSION,new Fields().number(1,4).number(2,host.minor));
    }
    private static String hex(byte[] bytes){
        StringBuilder s=new StringBuilder(bytes.length*2);
        for(byte b:bytes)s.append(Character.forDigit((b>>4)&15,16)).append(Character.forDigit(b&15,16));
        return s.toString();
    }
    private static void require(boolean valid)throws IOException{
        if(!valid)throw new IOException("CarLife session");
    }
    void command(Packet packet)throws IOException,GeneralSecurityException{
        byte[] b=packet.body;
        if(cipherKey!=null&&b.length!=0)b=crypt(Cipher.DECRYPT_MODE,b);
        switch(packet.type){
            case MATCH:
                require(Fields.num(b,1)==1);matched=true;break;
            case PHONE:
                if(phone==null)phone=b;
                break;
            case PROOF:
                require(nonce!=null&&!verified);
                String data="CARLIFE"+Fields.str(phone,4)+Fields.str(phone,14)+Fields.str(phone,20)+nonce;
                byte[] digest=MessageDigest.getInstance("MD5").digest(data.getBytes(StandardCharsets.UTF_8));
                String response=Fields.str(b,1).toLowerCase(Locale.ROOT);
                verified=MessageDigest.isEqual(hex(digest).getBytes(StandardCharsets.US_ASCII),
                    response.getBytes(StandardCharsets.US_ASCII));
                send(VERDICT,new Fields().number(1,verified?1:0));
                require(verified);
                stage="设备确认";
                Fields info=new Fields();info.write(receiver);
                send(INFO,info);
                send(ID,new Fields().text(1,UUID.randomUUID().toString()));
                send(FEATURES,new Fields().number(1,2)
                    .data(2,new Fields().text(1,"CONTENT_ENCRYPTION").number(2,1).toByteArray())
                    .data(2,new Fields().text(1,"DISABLE_RESOLUTION_OPTION").number(2,1).toByteArray()));
                break;
            case ELIGIBLE:
                // This host sends eligibility after key exchange, before video startup.
                require(verified&&Fields.num(b,1)==1);eligible=true;break;
            case EXCHANGE:
                // OPPO initiates the exchange directly after the verified phone response.
                require(verified&&exchange==null&&cipherKey==null);
                stage="内容加密";
                KeyPairGenerator rsa=KeyPairGenerator.getInstance("RSA");
                rsa.initialize(2048);exchange=rsa.generateKeyPair();
                send(PUBLIC_KEY,new Fields().text(1,Base64.getEncoder().encodeToString(exchange.getPublic().getEncoded())));
                break;
            case WRAPPED:
                require(exchange!=null&&cipherKey==null);
                byte[] wrapped=Base64.getDecoder().decode(Fields.str(b,1));
                require(wrapped.length==256);
                Cipher unwrap=Cipher.getInstance("RSA/ECB/PKCS1Padding");
                unwrap.init(Cipher.DECRYPT_MODE,exchange.getPrivate());
                byte[] secret=unwrap.doFinal(wrapped);
                try{
                    require(secret.length==16||secret.length==24||secret.length==32);
                    cipherKey=new SecretKeySpec(secret,"AES");
                }finally{Arrays.fill(secret,(byte)0);exchange=null;}
                send(KEY_ACK,null);acknowledged=true;break;
            case READY:
                require(acknowledged&&!requested&&b.length==0);
                stage="画面协商";
                send(INIT,new Fields().number(1,width).number(2,height).number(3,fps));
                requested=true;break;
            case SIZE:
                require(eligible&&requested&&!started);
                videoWidth=Fields.num(b,1);videoHeight=Fields.num(b,2);videoRate=Fields.num(b,3);
                require(videoWidth>=16&&videoWidth<=4096&&videoHeight>=16&&videoHeight<=4096
                    &&videoWidth*videoHeight<=4096*2160&&videoRate>0&&videoRate<=120);
                send(START,null);started=true;stage="视频接收";break;
            default:return;
        }
        if(matched&&phone!=null&&nonce==null){
            stage="手机核对";
            byte[] random=new byte[16];new SecureRandom().nextBytes(random);
            nonce=hex(random);
            send(CHALLENGE,new Fields().text(1,"2.0;"+nonce));
        }
    }
    byte[] video(Packet packet)throws GeneralSecurityException,IOException{
        require(started&&cipherKey!=null&&packet.type==AVC&&packet.body.length>0);
        return crypt(Cipher.DECRYPT_MODE,packet.body);
    }
}
