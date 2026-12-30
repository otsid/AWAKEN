package local.roaddeck;

import org.json.JSONObject;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Ninebot business messages. Java adaptation of the supplied ninebot_crypto.py.
 * Copyright (c) 2026 kxn, MIT. See assets/licenses/LICENSE.kxn.
 * All response key material is generated locally for a single request.
 */
final class NinebotWire {
    private static final String PUBLIC_KEY="MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDT3m0c/8y9c13PzaFbATEg+ZwdkpPcCy0V21VKBBSx16ckVtLERAQ7EH8d6DqgEbyzayAwlQd1gDhUmx27hDWafXr9/evUZkkBegcsNnKrIlh93lPKccjk+LDXS1TnDIIFiTlSbNnaYwehI/9pUbKCI3h7yE0pum6hJh/9QtGPlwIDAQAB";
    private static final SecureRandom RANDOM=new SecureRandom();
    private static final String HEX="0123456789abcdef";
    private static final String K4="abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789;-_.,+/";
    private final String a=random(11,HEX),b=random(11,HEX),c=random(10,HEX),d=random(8,K4);

    private static String random(int count,String alphabet){
        StringBuilder out=new StringBuilder(count);
        for(int i=0;i<count;i++)out.append(alphabet.charAt(RANDOM.nextInt(alphabet.length())));
        return out.toString();
    }
    static String requestId(){return random(32,HEX);}
    static String nonce(){
        String value=requestId();
        return value.substring(0,2)+value.substring(2).toUpperCase(Locale.ROOT);
    }
    private static String digest(String text) throws Exception {
        byte[] bytes=MessageDigest.getInstance("MD5").digest(text.getBytes(UTF_8));
        StringBuilder out=new StringBuilder(32);
        for(byte x:bytes)out.append(HEX.charAt((x&255)>>>4)).append(HEX.charAt(x&15));
        return out.toString();
    }
    static String inner(JSONObject ordered) throws Exception {
        // Android's JSON writer quotes slashes. The protocol hashes unescaped slashes.
        String plain=ordered.toString().replace("\\/","/");
        return plain.substring(0,plain.length()-1)+",\"checkcode\":\""+
                digest(plain).toUpperCase(Locale.ROOT)+"\"}";
    }
    private static int fold(String value){
        int n=0;
        for(int i=0;i<value.length();i++)n=Integer.rotateLeft(n,8)^value.charAt(i);
        return n;
    }
    private static int mix(int n){return Integer.rotateLeft(n,8)^n^Integer.rotateLeft(n,24);}
    static byte[] responseKey(String one,String two,String three,String four){
        int a=fold(one),b=fold(two),c=fold(three),d=fold(four);
        int x=mix(a^c),y=mix(b^d);
        a^=y;b^=x;c^=y;d^=x;
        int mask=(c|d)^b, t=~(c^d^mask);
        int w=(c&b)^a,z=w^t;
        return ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
                .putInt((~mask&z)^d).putInt((t|w)^mask).putInt(z).putInt(w).array();
    }
    private static byte[] aes(int mode,byte[] key,byte[] bytes) throws Exception {
        try{
            Cipher cipher=Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(mode,new SecretKeySpec(key,"AES"),new IvParameterSpec(new byte[16]));
            return cipher.doFinal(bytes);
        }finally{Arrays.fill(key,(byte)0);}
    }
    byte[] encode(JSONObject params,long now) throws Exception {
        String data=Base64.getMimeEncoder(76,new byte[]{10}).encodeToString(inner(params).getBytes(UTF_8))+"\n";
        String wrapper="{\n\t\"data\" : \""+data.replace("\n","\\n")+"\",\n"+
                "\t\"keyDataFour\" : \""+d+"\",\n\t\"keyDataOne\" : \""+a+"\",\n"+
                "\t\"keyDataThree\" : \""+c+"\",\n\t\"keyDataTwo\" : \""+b+"\",\n"+
                "\t\"platform\" : 2,\n\t\"timeStamp\" : "+now/1000+"\n}\n";
        Cipher rsa=Cipher.getInstance("RSA/ECB/PKCS1Padding");
        rsa.init(Cipher.ENCRYPT_MODE,KeyFactory.getInstance("RSA").generatePublic(
                new X509EncodedKeySpec(Base64.getDecoder().decode(PUBLIC_KEY))));
        byte[] key=new byte[16];
        for(int i=0;i<key.length;i++)key[i]=(byte)(33+RANDOM.nextInt(94));
        byte[] envelope=rsa.doFinal(key);
        byte[] cipher=aes(Cipher.ENCRYPT_MODE,key,wrapper.getBytes(UTF_8));
        return new JSONObject().put("d",Base64.getEncoder().encodeToString(cipher))
                .put("h",digest(wrapper)).put("k",Base64.getEncoder().encodeToString(envelope))
                .put("p","101").put("t","0").toString().getBytes(UTF_8);
    }
    private static byte[] decode64(String value){
        return Base64.getDecoder().decode(value.replace("\n","").replace("\r","").trim());
    }
    JSONObject decode(String text) throws Exception {
        JSONObject wire=new JSONObject(text);
        if(!wire.has("r"))return wire;
        byte[] plain=aes(Cipher.DECRYPT_MODE,responseKey(a,b,c,d),decode64(wire.getString("r")));
        try{
            String data=new JSONObject(new String(plain,UTF_8)).getString("data");
            return new JSONObject(new String(decode64(data),UTF_8));
        }finally{Arrays.fill(plain,(byte)0);}
    }
}
