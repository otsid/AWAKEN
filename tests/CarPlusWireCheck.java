package local.roaddeck;

import java.io.*;
import java.net.*;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import static local.roaddeck.CarPlusWire.*;
import static local.roaddeck.CarPlusSound.Event.*;

/** Synthetic phone-side fixtures. Only loopback, no installed app or saved session required. */
public final class CarPlusWireCheck {
    interface Check {void run()throws Exception;}
    static void refused(Check check)throws Exception{
        try{check.run();throw new AssertionError("accepted invalid Car+ packet");}
        catch(IOException|GeneralSecurityException ok){}
    }
    static DataInputStream input(byte[] data){return new DataInputStream(new ByteArrayInputStream(data));}
    static Packet msg(int type,Fields fields){return new Packet(type,fields.toByteArray());}
    static Packet read(ByteArrayOutputStream out,int type)throws Exception{
        DataInputStream data=input(out.toByteArray());
        Packet frame=receive(data,false);
        assert frame.type==type&&data.available()==0;out.reset();return frame;
    }
    static CarPlusWire challenge(ByteArrayOutputStream out,int height,int fps,CarHost source)throws Exception{
        byte[] info=source==CarHost.XIAOMI?carWithReceiver("board","brand","abi","","dev","display",
            "hw","maker","model","product"):receiver("test","test",35);
        CarPlusWire host=new CarPlusWire(out,1024,height,fps,source,info);
        host.begin();
        byte[] version=read(out,VERSION).body;
        assert Fields.num(version,1)==4&&Fields.num(version,2)==(source==CarHost.XIAOMI?1:0);
        host.command(msg(PHONE,new Fields().text(4,"oppo").text(14,"fixture").text(20,"37")));
        assert out.size()==0;
        host.command(msg(MATCH,new Fields().number(1,1)));
        return host;
    }
    static void controls(CarPlusWire host,Cipher decrypt)throws Exception{
        ByteArrayOutputStream sent=new ByteArrayOutputStream();
        DataOutputStream output=new DataOutputStream(sent);
        CarPlusControls keys=new CarPlusControls(CastMapping.PLUS.defaults());
        int[] expected={7,6,30,14,6,21,22,20,14,7};
        for(int i=0;i<expected.length;i++){
            int key=i%5+1;
            keys.sample(key,0);keys.sample(key,80);
            if(i>=5){keys.sample(key,451);keys.sample(key,1300);}
            keys.sample(0,i>=5?1400:120);
            keys.sample(-1,1600);
            assert keys.sendNext(host,output);
            byte[] body=decrypt.doFinal(read(sent,0x68008).body);
            assert Arrays.equals(body,new byte[]{8,(byte)expected[i]});
        }
        assert !keys.sendNext(host,output);
        // SET enters CarLife's launcher. Subsequent selection stays in CarLife.
        int[] steps={3,2,1,3,3,4,3,3},codes={30,6,7,20,30,14,30,20};
        for(int i=0;i<steps.length;i++){
            keys.sample(steps[i],2000+i*150);keys.sample(0,2080+i*150);
            assert keys.sendNext(host,output);
            assert Fields.num(decrypt.doFinal(read(sent,HARD_KEY).body),1)==codes[i];
            if(codes[i]==30)assert keys.feedback().equals("最近发送 SET短按 → 应用列表");
            if(codes[i]==20)assert keys.feedback().equals("最近发送 SET短按 → 确认");
        }
        keys.sample(3,3600);keys.sample(0,3670);
        assert keys.sendNext(host,output);
        assert Fields.num(decrypt.doFinal(read(sent,HARD_KEY).body),1)==30;
        keys.reset(false);
        keys.sample(3,3800);keys.sample(0,3860);
        assert keys.sendNext(host,output);
        assert Fields.num(decrypt.doFinal(read(sent,HARD_KEY).body),1)==30;
        keys.reset(false);
        // Release timestamps drive selection expiry. Repeats and a partial
        // interrupted press must not turn a stale SET into CONFIRM.
        long expiry=CarPlusControls.SELECTION_MS;
        long[][] taps={{3,0,30},{2,expiry-1,6},{3,expiry+100,20},
            {3,20000,30},{3,20000+expiry,30},{3,80000+expiry,30},
            {2,110000,6},{3,110200,30},{4,110400,14},{3,110600,30},{3,200,30}};
        for(long[] tap:taps){
            keys.sample((int)tap[0],tap[1]);keys.sample(0,tap[1]+60);
            assert keys.sendNext(host,output);
            assert Fields.num(decrypt.doFinal(read(sent,HARD_KEY).body),1)==tap[2];
        }
        keys.sample(2,400);keys.sample(Ae5Keys.INTERRUPT,450);keys.sample(0,470);
        keys.sample(3,600);keys.sample(0,660);
        assert keys.sendNext(host,output);
        assert Fields.num(decrypt.doFinal(read(sent,HARD_KEY).body),1)==20;
        keys.reset(false);
        refused(()->host.button(output,CarPlusControls.APP_SELECT));
        // Interrupting an unfinished button must not erase an earlier completed Car+ tap.
        Ae5Keys.PanelInput panel=new Ae5Keys.PanelInput();
        panel.event(4177,1,0);panel.event(4177,0,60);
        panel.event(4176,2,100);panel.event(1044,4,680);
        for(int t=700;t<1100;t+=33)keys.sample(panel.sample(t),panel.time());
        for(int action:new int[]{6,14}){
            assert keys.sendNext(host,output);
            assert Fields.num(decrypt.doFinal(read(sent,HARD_KEY).body),1)==action;
        }
        assert !keys.sendNext(host,output);
        keys.sample(3,0);keys.sample(0,100);keys.reset(true);
        keys.sample(3,110);keys.sample(3,700);keys.sample(0,900);
        keys.sample(7,950);keys.sample(0,1000);
        assert !keys.sendNext(host,output);
        refused(()->host.button(output,33));
        assert sent.size()==0;
        for(int button=0;button<5;button++){
            int[] map=CastMapping.PLUS.defaults();
            map[button]=0;map[5+button]=15;map[CastKeys.doubleSlot(button)]=16;
            keys=new CarPlusControls(map);
            Arrays.fill(map,0);
            keys.sample(button+1,0);keys.sample(0,30);
            keys.sample(button+1,120);keys.sample(0,170);
            keys.sample(button+1,600);keys.sample(0,1050);
            keys.sample(button+1,1500);keys.sample(0,1540);keys.sample(0,1900);
            for(int expectedCode:new int[]{16,15}){
                assert keys.sendNext(host,output);
                assert Fields.num(decrypt.doFinal(read(sent,HARD_KEY).body),1)==expectedCode;
            }
        }
        assert !keys.sendNext(host,output);
        keys.sample(5,2100);keys.sample(0,2200);keys.reset(false);keys.sample(0,2700);
        assert !keys.sendNext(host,output);
        refused(()->host.button(output,0));
    }
    static void profiles(){
        Set<String> installed=new HashSet<>();
        assert CarHost.detect(installed::contains,h->true).isEmpty();
        installed.add(CarHost.VIVO.packageName);
        assert CarHost.detect(installed::contains,h->true).isEmpty();
        installed.add(CarHost.VIVO_SERVICE);
        assert CarHost.detect(installed::contains,h->true).equals(Collections.singletonList(CarHost.VIVO));
        assert CarHost.detect(installed::contains,h->false).isEmpty();
        installed.add(CarHost.BAIDU.packageName);
        assert CarHost.detect(installed::contains,h->true).equals(Arrays.asList(CarHost.VIVO,CarHost.BAIDU));
        assert CarHost.summary(CarHost.detect(x->true,h->h==CarHost.OPPO)).contains("OPPO Car+");
        for(CarHost source:CarHost.values()){
            Map<String,Integer> separate=new HashMap<>();
            CastMapping selected=source.mapping;
            assert selected.name.equals(source.title);
            int[] edit=selected.defaults();edit[2]=14;
            selected.saveChanges(selected.defaults(),edit,separate::put);
            for(CarHost other:CarHost.values()){
                int actual=other.mapping.read(k->separate.getOrDefault(k,-1))[2];
                assert actual==(source==other?14:CarPlusControls.APP_SELECT);
            }
        }
        Map<String,Integer> prefs=new HashMap<>();
        prefs.put("cast.v1.0",CastKeys.NEXT_TRACK);
        prefs.put("cast.v2.4",CastKeys.HOME);
        prefs.put("cast.v2.10",CastKeys.MUSIC);
        prefs.put("cast.carplus.v1.2",33);
        java.util.function.ToIntFunction<String> get=key->prefs.getOrDefault(key,-1);
        CastMapping deck=CastMapping.DECK,plus=CastMapping.PLUS;
        assert deck.read(get)[8]==CastKeys.EXIT_CAST&&plus.read(get)[8]==14;
        prefs.put("cast.v2.8",CastKeys.HOME);
        assert deck.read(get)[8]==CastKeys.HOME;
        prefs.remove("cast.v2.8");
        int[] a=deck.read(get),b=plus.read(get);
        assert a.length==15&&b.length==15&&a[0]==CastKeys.NEXT_TRACK&&a[4]==CastKeys.HOME;
        assert a[10]==CastKeys.MUSIC&&a[11]==0&&b[10]==0&&b[2]==CarPlusControls.APP_SELECT;
        prefs.put("cast.carplus.v1.2",20);
        assert plus.read(get)[2]==20;
        prefs.remove("cast.carplus.v1.2");
        assert Arrays.equals(CastKeys.buttonOrder(),new int[]{0,5,11,1,6,12,2,7,13,3,8,14,4,9,10});
        for(int slot:CastKeys.buttonOrder()){
            int action=(a[slot]+1)%deck.labels.length;
            int[] updated=deck.replace(a,slot,a[slot],action);
            assert updated!=a&&updated[slot]==action&&a[slot]!=action;
            assert deck.replace(updated,slot,a[slot],0)==null;
            deck.saveChanges(a,updated,prefs::put);
            assert Arrays.equals(deck.read(get),updated)&&Arrays.equals(plus.read(get),b);
            deck.saveChanges(updated,a,prefs::put);
        }
        assert deck.replace(a,-1,0,0)==null&&deck.replace(a,15,0,0)==null;
        assert deck.replace(a,0,a[0],-1)==null&&deck.replace(a,0,a[0],deck.labels.length)==null;
        for(CastMapping m:CastMapping.values()){
            for(int i=0;i<m.labels.length;i++)assert m.index(m.code(i))==i;
            for(int code:m.defaults())assert m.index(code)>=0;
        }
        int[] edit=b.clone();edit[5]=0;edit[14]=16;
        assert Arrays.equals(plus.read(get),b);
        plus.saveChanges(b,edit,prefs::put);
        assert Arrays.equals(deck.read(get),a)&&Arrays.equals(plus.read(get),edit);
        deck.saveChanges(a,deck.defaults(),prefs::put);
        assert Arrays.equals(deck.read(get),deck.defaults())&&Arrays.equals(plus.read(get),edit);
        plus.saveChanges(edit,plus.defaults(),prefs::put);
        assert Arrays.equals(plus.read(get),plus.defaults());
    }
    static void sound(CarPlusWire host,Cipher encrypt)throws Exception{
        byte[] fmt=new Fields().number(1,44100).number(2,12).number(3,2).toByteArray();
        byte[] pcm=new byte[32];
        byte[] encrypted=encrypt.doFinal(pcm);
        CarPlusSound media=new CarPlusSound(host,false),tts=new CarPlusSound(host,true);
        assert media.accept(new Packet(0x30006,pcm))==IGNORE;
        assert media.accept(new Packet(0x30001,encrypt.doFinal(fmt)))==CONFIG;
        assert media.format.channels==2&&media.format.rate==44100;
        assert Arrays.equals(media.format.aacConfig(),new byte[]{18,16});
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        DataOutputStream out=new DataOutputStream(bytes);
        out.writeInt(encrypted.length);out.writeInt(4);out.writeInt(0x30006);out.write(encrypted);
        assert media.accept(receiveAudio(input(bytes.toByteArray())))==PCM&&Arrays.equals(media.payload,pcm);
        assert media.accept(new Packet(0x30003,EMPTY))==PAUSE;
        assert media.accept(new Packet(0x30007,encrypted))==AAC;
        refused(()->media.accept(new Packet(0x30006,new byte[17])));
        refused(()->media.accept(new Packet(0x30006,encrypt.doFinal(new byte[3]))));
        assert media.payload.length==0;
        assert media.accept(new Packet(0x30002,EMPTY))==END&&media.format==null;
        assert tts.accept(new Packet(0x30001,fmt))==IGNORE;
        assert tts.accept(msg(0x40001,new Fields().number(1,16000).number(2,1).number(3,16)))==CONFIG;
        assert tts.format.channels==1;
        assert tts.accept(new Packet(0x40003,pcm))==PCM&&tts.payload.length==32;
        assert tts.accept(new Packet(0x40004,pcm))==AAC;
        assert tts.accept(new Packet(0x40002,EMPTY))==END;
        assert tts.accept(new Packet(0x40001,encrypt.doFinal(fmt)))==CONFIG;
        assert tts.accept(new Packet(0x40003,encrypted))==PCM&&Arrays.equals(tts.payload,pcm);
        refused(()->tts.accept(new Packet(0x40003,new byte[17])));
        assert tts.payload.length==0;
        refused(()->tts.accept(msg(0x40001,new Fields().number(1,123).number(2,1).number(3,16))));
        refused(()->new CarPlusSound.Format(48000,8,16));
        refused(()->new CarPlusSound.Format(48000,1,32));
        refused(()->receiveAudio(input(new byte[]{0,1,0,17})));
    }
    static void channels(CarHost source)throws Exception{
        ServerSocket[] service=new ServerSocket[7];
        Socket[] accepted=new Socket[7];
        int[] ports=new int[7];
        InetAddress local=InetAddress.getByName("127.0.0.1");
        try(CarChannels dummy=new CarChannels()){
            dummy.close();
            refused(()->dummy.open(source,c->{throw new AssertionError();},c->{}));
        }
        try{
            for(int i=0;i<7;i++){
                service[i]=new ServerSocket(0,1,local);service[i].setSoTimeout(2000);
                ports[i]=service[i].getLocalPort();
            }
            Socket[] result;
            try(CarChannels link=new CarChannels(ports)){
                result=link.open(source,control->{
                    accepted[0]=service[0].accept();
                    accepted[0].setSoTimeout(2000);
                    if(source==CarHost.XIAOMI){
                        service[1].setSoTimeout(80);
                        try{accepted[1]=service[1].accept();throw new AssertionError("early media");}
                        catch(SocketTimeoutException expected){}
                        service[1].setSoTimeout(2000);
                    }else for(int i=1;i<7;i++)accepted[i]=service[i].accept();
                    new CarPlusWire(control.getOutputStream(),1024,600,60,source,EMPTY).begin();
                },control->{
                    Packet hello=receive(new DataInputStream(accepted[0].getInputStream()),false);
                    assert hello.type==VERSION&&Fields.num(hello.body,2)==source.minor;
                    if(source==CarHost.XIAOMI)for(int i=1;i<7;i++)accepted[i]=service[i].accept();
                });
                for(int i=0;i<7;i++)assert result[i].getLocalPort()==accepted[i].getPort();
            }
            for(Socket socket:result)assert socket.isClosed();
            try(CarChannels interrupted=new CarChannels(ports)){
                refused(()->interrupted.open(source,c->interrupted.close(),c->{}));
            }
        }finally{
            for(Socket channel:accepted)if(channel!=null)channel.close();
            for(ServerSocket socket:service)if(socket!=null)socket.close();
        }
    }
    public static void main(String[] args)throws Exception{
        profiles();
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        CarPlusWire invalid=challenge(out,488,30,CarHost.OPPO);
        read(out,CHALLENGE);
        refused(()->invalid.command(new Packet(EXCHANGE,EMPTY)));
        refused(()->invalid.command(msg(PROOF,new Fields().text(1,"invalid"))));
        assert Fields.num(read(out,VERDICT).body,1)==0&&!invalid.started;
        refused(()->invalid.video(new Packet(AVC,new byte[16])));
        refused(()->invalid.button(new DataOutputStream(out),20));
        assert new CarPlusSound(invalid,false).accept(new Packet(0x30001,EMPTY))==IGNORE;
        refused(()->receive(input(new byte[]{0,32,0,1,0,0,0,0,0,2,0,1}),true));
        refused(()->receive(input(new byte[]{0,1,0,0,0,1,0,2}),false));
        refused(()->Fields.str(new byte[]{10,5,1},1));
        refused(()->Fields.num(new byte[]{8,-128,-128,-128,-128,-128,0},1));
        for(CarHost source:CarHost.values()){
            channels(source);
            for(int h:new int[]{488,600})session(out,h,h==600?60:30,source);
        }
        System.out.println("Car+ 4.0/4.1: OPPO, Xiaomi, vivo, Baidu, selection, 7 loopback channels, cancellation, 488/30, 600/60, keys, PCM/AAC, TTS and rejection passed");
    }
    static void session(ByteArrayOutputStream out,int height,int fps,CarHost source)throws Exception{
        CarPlusWire host=challenge(out,height,fps,source);
        String nonce=Fields.str(read(out,CHALLENGE).body,1);
        assert nonce.matches("2\\.0;[0-9a-f]{32}");
        byte[] digest=MessageDigest.getInstance("MD5").digest(("CARLIFEoppofixture37"+nonce.substring(4)).getBytes("UTF-8"));
        StringBuilder proof=new StringBuilder();
        for(byte b:digest)proof.append(String.format(Locale.ROOT,"%02x",b&255));
        host.command(msg(PROOF,new Fields().text(1,proof.toString())));
        DataInputStream messages=input(out.toByteArray());out.reset();
        assert Fields.num(receive(messages,false).body,1)==1;
        Packet info=receive(messages,false);
        assert info.type==INFO&&receive(messages,false).type==ID;
        if(source==CarHost.XIAOMI){
            assert Fields.str(info.body,4).equals("brand")&&Fields.str(info.body,13).equals("maker");
            assert Fields.str(info.body,14).equals("model")&&Fields.str(info.body,9).isEmpty();
        }else assert Fields.str(info.body,4).equals("35")&&Fields.str(info.body,5).equals("RoadDeck");
        assert receive(messages,false).type==FEATURES&&messages.available()==0;
        host.command(new Packet(EXCHANGE,EMPTY));
        byte[] pub=Base64.getDecoder().decode(Fields.str(read(out,PUBLIC_KEY).body,1));
        Cipher rsa=Cipher.getInstance("RSA/ECB/PKCS1Padding");
        rsa.init(Cipher.ENCRYPT_MODE,KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(pub)));
        byte[] secret=new byte[16];new SecureRandom().nextBytes(secret);
        host.command(msg(WRAPPED,new Fields().text(1,Base64.getEncoder().encodeToString(rsa.doFinal(secret)))));
        SecretKeySpec key=new SecretKeySpec(secret,"AES");
        Cipher encrypt=Cipher.getInstance("AES/ECB/PKCS5Padding"),decrypt=Cipher.getInstance("AES/ECB/PKCS5Padding");
        encrypt.init(Cipher.ENCRYPT_MODE,key);decrypt.init(Cipher.DECRYPT_MODE,key);
        assert decrypt.doFinal(read(out,KEY_ACK).body).length==0;
        host.command(new Packet(READY,encrypt.doFinal(EMPTY)));
        byte[] size=decrypt.doFinal(read(out,INIT).body);
        assert Fields.num(size,1)==1024&&Fields.num(size,2)==height&&Fields.num(size,3)==fps;
        host.command(new Packet(ELIGIBLE,encrypt.doFinal(new byte[]{8,1})));
        host.command(new Packet(SIZE,encrypt.doFinal(size)));
        assert host.started&&host.videoWidth==1024&&host.videoHeight==height&&host.videoRate==fps;
        assert decrypt.doFinal(read(out,START).body).length==0;
        controls(host,decrypt);sound(host,encrypt);
        byte[] sample={0,0,0,1,101,9};
        assert Arrays.equals(host.video(new Packet(AVC,encrypt.doFinal(sample))),sample);
        refused(()->host.video(new Packet(AVC,sample)));
        refused(()->host.command(new Packet(ELIGIBLE,encrypt.doFinal(new byte[]{8,0}))));
    }
}
