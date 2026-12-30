package local.roaddeck;

import android.content.DialogInterface;
import android.net.*;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.*;
import java.net.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import javax.net.ssl.*;

/** One foreground pairing attempt, one TLS connection. Never listen on the wildcard address. */
final class CastWifi {
    private static final int PORT=38626;
    private static final String ALIAS="roaddeck.cast.temporary";
    private final Main a;
    private final CastPanel owner;
    private final DriveDialog prompt;
    private final TextView address,hint;
    private final Runnable timeout=()->finish("配对已超时，请重新连接");
    private volatile boolean closed;
    private volatile ServerSocket server;
    private volatile SSLSocket peer;
    private boolean ready;
    private final boolean link;
    private AwakenLink.Request request;

    CastWifi(Main main,CastPanel panel,boolean link){
        this.link=link;
        a=main;owner=panel;
        LinearLayout box=a.box(false,0,0);
        address=a.label("正在准备 Wi-Fi…",25,Main.MINT);
        hint=a.label(link?"正在生成一次性配对码":"电脑打开 RoadDeck-WiFi，输入手机地址",16,Main.WHITE);
        a.add(box,address,0,44);a.add(box,hint,0,34);
        prompt=new DriveDialog.Builder(a).setTitle(link?"AWAKEN Link · 发送":"无线投屏 · AE5")
            .setView(box)
            .setMessage(link?"在接收端填写下方地址和配对码。两端显示相同的六位确认码后再允许投屏。":
                "仅在可信局域网使用。核对电脑和手机上的四组字符，全部一致再允许投屏。")
            .setNegativeButton("取消",null)
            .setPositiveButton("一致，开始投屏",(d,i)->approve()).create();
        prompt.setOnDismissListener(d->cancel());
    }
    void show(){
        prompt.show();
        prompt.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(false);
        a.timer.postDelayed(timeout,120000);
        new Thread(this::listen,"RoadDeck-WiFi").start();
    }
    static InetAddress wifi(Main a){
        ConnectivityManager manager=a.getSystemService(ConnectivityManager.class);
        for(Network network:manager.getAllNetworks()){
            NetworkCapabilities caps=manager.getNetworkCapabilities(network);
            if(caps==null||!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                ||!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))continue;
            LinkProperties props=manager.getLinkProperties(network);
            if(props!=null)for(LinkAddress link:props.getLinkAddresses()){
                InetAddress ip=link.getAddress();
                if(ip instanceof Inet4Address&&ip.isSiteLocalAddress())return ip;
            }
        }
        return null;
    }
    private void listen(){
        String error="无法建立加密连接，请重新配对";
        try{
            InetAddress ip=wifi(a);
            if(ip==null){finishLater("请先连接带有局域网 IPv4 地址的 Wi-Fi");return;}
            String code=accept(ip);
            if(closed)return;
            a.timer.post(()->{
                if(closed||!prompt.acceptsInput())return;
                ready=true;
                address.setText(link?"确认码  "+code:code);
                hint.setText("来自 "+peer.getInetAddress().getHostAddress()+"  ·  45 秒内确认");
                prompt.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(true);
                a.timer.removeCallbacks(timeout);a.timer.postDelayed(timeout,45000);
            });
            return;
        }catch(BindException conflict){error="无线端口不可用，请检查 Wi-Fi 后重试";}
        catch(SocketTimeoutException late){error="配对已超时，请重新连接";}
        catch(Exception failed){/* Do not expose platform or peer details. */}
        finally{
            close(server);
            if(closed)close(peer);
        }
        finishLater(error);
    }
    private String accept(InetAddress ip)throws Exception{
        Identity id;
        synchronized(Identity.class){id=new Identity();}
        try{return handshake(ip,id);}finally{id.release();}
    }
    private String handshake(InetAddress ip,Identity id)throws Exception{
        SSLContext tls=SSLContext.getInstance("TLS");
        tls.init(new KeyManager[]{id},null,null);
        String pin=AwakenLink.fingerprint(id.cert);
        if(closed)throw new IOException();
        try(SSLServerSocket listener=(SSLServerSocket)tls.getServerSocketFactory().createServerSocket()){
            server=listener;
            if(closed)throw new IOException();
            listener.setEnabledProtocols(android.os.Build.VERSION.SDK_INT>=29?
                new String[]{"TLSv1.3","TLSv1.2"}:new String[]{"TLSv1.2"});
            listener.setReuseAddress(true);
            listener.bind(new InetSocketAddress(ip,link?AwakenLink.PORT:PORT),1);
            listener.setSoTimeout(120000);
            a.timer.post(()->{
                if(!closed){
                    address.setText(ip.getHostAddress());
                    hint.setText(link?"配对码  "+pin.replaceAll("(.{4})(?!$)","$1 ")+"  ·  2 分钟内有效":"电脑打开 RoadDeck-WiFi，2 分钟内输入上方地址");
                }
            });
            peer=(SSLSocket)listener.accept();
        }
        if(closed||!peer.getInetAddress().isSiteLocalAddress())throw new IOException();
        if(link&&LinkReceiver.route(a,peer.getInetAddress().getHostAddress())==null)throw new IOException();
        peer.setSoTimeout(6000);peer.setTcpNoDelay(true);
        boolean alpn=link&&android.os.Build.VERSION.SDK_INT>=29;
        if(alpn){
            SSLParameters params=peer.getSSLParameters();
            params.setApplicationProtocols(new String[]{LinkSize.ALPN});peer.setSSLParameters(params);
        }
        peer.startHandshake();
        DataInputStream in=new DataInputStream(peer.getInputStream());
        if(link){
            request=new AwakenLink.Request(in,alpn&&LinkSize.ALPN.equals(peer.getApplicationProtocol()));
            return Integer.toString(request.code);
        }
        if(in.readInt()!=0x52445731)throw new IOException();
        return pin.replaceAll("(.{4})(?!$)","$1 ");
    }
    private void approve(){
        if(!ready||closed||!a.visible||a.roadMap.driving()||!prompt.acceptsInput())return;
        SSLSocket connection=peer;
        peer=null;
        cancel();
        owner.start(connection,request);
    }
    private void finishLater(String error){a.timer.post(()->finish(error));}
    private void finish(String error){
        if(closed)return;
        cancel();
        if(a.visible)a.tell(error);
    }
    void cancel(){
        if(closed)return;
        closed=true;
        a.timer.removeCallbacks(timeout);
        owner.cancelPairing(this);
        prompt.dismiss();
        close(server);disconnect(peer);
    }
    // SSLSocket.close sends a TLS close-notify and can block behind a pending write.
    static void disconnect(Socket socket){
        if(socket==null)return;
        new Thread(()->close(socket),"RoadDeck-WiFi-Close").start();
    }
    private static void close(Closeable c){
        if(c!=null)try{c.close();}catch(IOException ignored){}
    }

    /** Restrict the TLS provider to this one temporary identity. */
    private static final class Identity extends X509ExtendedKeyManager {
        private final PrivateKey key;
        private final X509Certificate cert;
        private final KeyStore store;
        void release(){
            synchronized(Identity.class){
                try{
                    if(cert.equals(store.getCertificate(ALIAS)))store.deleteEntry(ALIAS);
                }catch(KeyStoreException ignored){/* The next pairing replaces this alias. */}
            }
        }
        Identity()throws Exception{
            KeyPairGenerator generator=KeyPairGenerator.getInstance("EC","AndroidKeyStore");
            generator.initialize(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_NONE).build());
            key=generator.generateKeyPair().getPrivate();
            store=KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            cert=(X509Certificate)store.getCertificate(ALIAS);
        }
        public String chooseServerAlias(String type,Principal[] issuers,Socket s){return "EC".equals(type)?ALIAS:null;}
        @Override public String chooseEngineServerAlias(String type,Principal[] issuers,SSLEngine engine){
            return chooseServerAlias(type,issuers,null);
        }
        public String[] getServerAliases(String type,Principal[] issuers){return "EC".equals(type)?new String[]{ALIAS}:null;}
        public X509Certificate[] getCertificateChain(String alias){return ALIAS.equals(alias)?new X509Certificate[]{cert}:null;}
        public PrivateKey getPrivateKey(String alias){return ALIAS.equals(alias)?key:null;}
        public String chooseClientAlias(String[] types,Principal[] issuers,Socket s){return null;}
        public String[] getClientAliases(String type,Principal[] issuers){return null;}
    }
}
