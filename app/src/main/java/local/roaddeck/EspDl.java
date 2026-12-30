package local.roaddeck;

import java.io.IOException;
import java.math.BigInteger;
import java.security.*;
import java.security.interfaces.ECPublicKey;
import java.security.spec.*;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.*;

/** DL-BMS session framing per esp32BMSGPS. No fallback when the provider lacks the curve. */
final class EspDl {
    private KeyPair pair;
    private SecretKeySpec key;
    private IvParameterSpec iv;
    private final byte[] wire=new byte[160];
    private int size,serial;
    private long deadline;

    EspDl()throws GeneralSecurityException{
        KeyPairGenerator generator=KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256k1"));
        pair=generator.generateKeyPair();
    }
    private static void field(byte[] b,int i,int v){b[i]=(byte)v;b[i+1]=(byte)(v>>>8);}
    private static int read(byte[] b,int i){return (b[i]&255)|((b[i+1]&255)<<8);}
    private static int sum(byte[] b,int length){
        int s=0;
        for(int i=0;i<length;i++)s+=b[i]&255;
        return s&65535;
    }
    private static void coordinate(byte[] b,int offset,BigInteger n){
        byte[] src=n.toByteArray();
        int count=Math.min(src.length,32);
        System.arraycopy(src,src.length-count,b,offset+32-count,count);
    }
    private byte[] cipher(int mode,byte[] input,int length)throws GeneralSecurityException{
        Cipher c=Cipher.getInstance("AES/CBC/NoPadding");
        c.init(mode,key,iv);
        return c.doFinal(input,0,length);
    }
    byte[] query(long now)throws Exception{
        if(deadline!=0){
            if(now>=deadline)throw new IOException();
            return null;
        }
        byte[] frame=new byte[key==null?79:16];
        frame[0]=(byte)0xa5;frame[1]=0x5a;frame[3]=0x40;
        frame[7]=frame[9]=1;
        serial=(serial+1)&65535;
        field(frame,5,serial);
        deadline=now+3000;
        if(key==null){
            frame[11]=64;
            ECPoint point=((ECPublicKey)pair.getPublic()).getW();
            coordinate(frame,13,point.getAffineX());
            coordinate(frame,45,point.getAffineY());
            field(frame,77,sum(frame,77));
            return frame;
        }
        frame[4]=0x17;
        field(frame,13,sum(frame,13));
        return cipher(Cipher.ENCRYPT_MODE,frame,16);
    }
    byte[] receive(byte[] chunk,long now)throws Exception{
        if(deadline==0||now>=deadline||chunk.length>wire.length-size)throw new IOException();
        System.arraycopy(chunk,0,wire,size,chunk.length);size+=chunk.length;
        if(size<16)return null;
        byte[] b=key==null?wire:cipher(Cipher.DECRYPT_MODE,wire,size/16*16);
        int n=read(b,11);
        if(read(b,0)!=0xa55a||read(b,2)!=0x4000||b[4]!=(key==null?0:0x17)||
            read(b,5)!=serial||read(b,7)!=1||read(b,9)!=1||
            (key==null?n!=64:n<46||n>142))throw new IOException();
        int total=key==null?79:(n+30)/16*16;
        if(size<total)return null;
        if(size!=total||read(b,13+n)!=sum(b,13+n))throw new IOException();
        for(int i=n+15;i<total;i++)if(b[i]!=0)throw new IOException();
        size=0;deadline=0;
        if(key!=null)return Arrays.copyOfRange(b,13,13+n);
        ECPoint peer=new ECPoint(new BigInteger(1,Arrays.copyOfRange(b,13,45)),
            new BigInteger(1,Arrays.copyOfRange(b,45,77)));
        PublicKey remote=KeyFactory.getInstance("EC").generatePublic(
            new ECPublicKeySpec(peer,((ECPublicKey)pair.getPublic()).getParams()));
        KeyAgreement agreement=KeyAgreement.getInstance("ECDH");
        agreement.init(pair.getPrivate());agreement.doPhase(remote,true);
        byte[] secret=agreement.generateSecret();
        try{
            if(secret.length!=32)throw new GeneralSecurityException();
            key=new SecretKeySpec(secret,0,16,"AES");
            iv=new IvParameterSpec(secret,16,16);
        }finally{Arrays.fill(secret,(byte)0);pair=null;}
        return null;
    }
}
