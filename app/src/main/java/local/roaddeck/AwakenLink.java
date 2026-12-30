package local.roaddeck;

import java.io.*;
import java.security.*;
import java.security.cert.*;
import java.util.Locale;
import javax.net.ssl.*;

/** AWL1 over a single, user-approved TLS connection. Big endian, independent of OEM and RDC3. */
final class AwakenLink {
    static final int PORT=38627;
    private static final int HELLO=0x41574c31,ACCEPT=0x41574f31;
    private static final int LIMIT=2*1024*1024;
    static final PxcWire.Profile[] MODES={
        PxcWire.Profile.DEFAULT,new PxcWire.Profile(800,480,25,2000000)
    };
    static String fingerprint(X509Certificate cert)throws GeneralSecurityException{
        byte[] hash=MessageDigest.getInstance("SHA-256").digest(cert.getEncoded());
        StringBuilder code=new StringBuilder();
        for(int i=0;i<8;i++)code.append(String.format(Locale.ROOT,"%02X",hash[i]&255));
        return code.toString();
    }
    static String normalize(String code){
        String pin=code==null?"":code.replace(" ","");
        return pin.matches("[a-fA-F0-9]{16}")?pin.toUpperCase(Locale.ROOT):"";
    }
    // A new one-use AndroidKeyStore certificate per attempt. No system CA fallback.
    static SSLSocketFactory client(String input)throws GeneralSecurityException{
        String pin=normalize(input);
        if(pin.isEmpty())throw new CertificateException("pin");
        X509TrustManager trust=new X509TrustManager(){
            public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
            public void checkClientTrusted(X509Certificate[] chain,String type)throws CertificateException{
                throw new CertificateException("role");
            }
            public void checkServerTrusted(X509Certificate[] chain,String type)throws CertificateException{
                if(chain==null||chain.length!=1||chain[0]==null)throw new CertificateException("chain");
                try{
                    chain[0].checkValidity();
                    if(!pin.equals(fingerprint(chain[0])))throw new CertificateException("pin");
                }catch(GeneralSecurityException e){throw new CertificateException("pairing",e);}
            }
        };
        SSLContext tls=SSLContext.getInstance("TLS");
        tls.init(null,new TrustManager[]{trust},null);
        return tls.getSocketFactory();
    }
    static int choose(int offered,int available)throws IOException{
        int mask=(1<<MODES.length)-1;
        if((offered&~mask)!=0)throw new IOException("profile");
        for(int i=0;i<MODES.length;i++)if((offered&available&(1<<i))!=0)return i;
        throw new IOException("no common profile");
    }
    static int hello(DataOutputStream out,int profiles)throws IOException{
        choose(profiles,profiles);
        int code=100000+new SecureRandom().nextInt(900000);
        out.writeInt(HELLO);out.writeInt(code);out.writeByte(profiles);out.flush();
        return code;
    }
    static int hello(DataOutputStream out,int width,int height)throws IOException{
        int code=100000+new SecureRandom().nextInt(900000);
        out.writeInt(LinkSize.HELLO);out.writeInt(code);
        out.writeShort(LinkSize.dimension(width));out.writeShort(LinkSize.dimension(height));out.flush();
        return code;
    }
    static final class Request {
        final int code,profiles,width,height;
        Request(DataInputStream in)throws IOException{this(in,false);}
        Request(DataInputStream in,boolean adaptive)throws IOException{
            if(in.readInt()!=(adaptive?LinkSize.HELLO:HELLO))throw new IOException("version");
            code=in.readInt();
            if(code<100000||code>999999)throw new IOException("confirmation");
            if(adaptive){
                width=LinkSize.dimension(in.readUnsignedShort());height=LinkSize.dimension(in.readUnsignedShort());
                profiles=0;
            }else{
                width=height=0;
                profiles=in.readUnsignedByte();choose(profiles,profiles);
            }
        }
        PxcWire.Profile approve(DataOutputStream out,int available)throws IOException{
            int index=choose(profiles,available);
            out.writeInt(ACCEPT);out.writeByte(index);out.flush();
            return MODES[index];
        }
    }
    static PxcWire.Profile approved(DataInputStream in,int offered)throws IOException{
        if(in.readInt()!=ACCEPT)throw new IOException("approval");
        int index=in.readUnsignedByte();
        if(index>=MODES.length||(offered&(1<<index))==0)throw new IOException("profile");
        return MODES[index];
    }
    static int key(DataInputStream in)throws IOException{
        int key=in.readUnsignedByte();
        if(key>6)throw new IOException("control");
        return key;
    }
    static byte[] frame(DataInputStream in,boolean first)throws IOException{
        int size=in.readInt();
        if(size<5||size>LIMIT)throw new IOException("size");
        byte[] data=new byte[size];
        in.readFully(data);
        if(data[0]!=0||data[1]!=0||!(data[2]==1||data[2]==0&&data[3]==1)
            ||first&&!PxcWire.randomAccess(data))throw new IOException("video");
        return data;
    }
    // Preserve short key taps between pulls. Discard stale edges on focus loss or overflow.
    static final class Keys {
        private final java.util.ArrayDeque<Integer> queue=new java.util.ArrayDeque<>();
        private int held;
        synchronized void press(int key){
            if(key<1||key>5||held!=0)return;
            if(queue.size()>=14)reset();
            held=key;queue.add(key);
        }
        synchronized void release(int key){
            if(key!=0&&held==key){held=0;queue.add(0);}
        }
        synchronized void reset(){queue.clear();held=0;queue.add(6);queue.add(0);}
        synchronized int next(){return queue.isEmpty()?held:queue.remove();}
    }
}
