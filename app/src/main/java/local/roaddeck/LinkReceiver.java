package local.roaddeck;

import android.app.Activity;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.media.*;
import android.net.*;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import javax.net.ssl.*;

/** Foreground-only receiver. Never listens for unsolicited connections or controls other apps. */
public final class LinkReceiver extends Activity implements SurfaceHolder.Callback {
    private static final String HOST="host",PIN="pin",WIFI="wifi";
    static void connect(Main a){
        EditText address=new EditText(a);
        address.setHint("发送端 IPv4 地址");
        address.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789."));
        address.setSingleLine();
        DriveDialog step=new DriveDialog.Builder(a).setTitle("AWAKEN Link · 接收")
            .setMessage("在另一台设备选择「发送桌面」，填写它显示的局域网地址。")
            .setView(address).setNegativeButton("取消",null).setPositiveButton("下一步",null).show();
        step.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!step.acceptsInput()||!a.visible||a.roadMap.driving())return;
            String host=address.getText().toString().trim();
            Network network=route(a,host);
            if(network==null){a.tell("请核对地址，两台设备须在同一 Wi-Fi 网段");return;}
            step.dismiss();
            EditText field=new EditText(a);
            field.setSingleLine();field.setSaveEnabled(false);
            field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                |InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS|InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
            field.setHint("16 位配对码 · 可省略空格");
            DriveDialog pair=new DriveDialog.Builder(a).setTitle("核对发送端 · "+host)
                .setMessage("填写发送端显示的四组字符。连接后请在发送端核对六位确认码。")
                .setView(field).setNegativeButton("取消",null).setPositiveButton("连接",null).show();
            pair.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(b->{
                if(!pair.acceptsInput()||!a.visible||a.roadMap.driving()||a.settings.cast.active())return;
                String pin=AwakenLink.normalize(field.getText().toString());
                if(pin.isEmpty()){a.tell("配对码应为 16 位数字或字母 A–F");return;}
                if(!network.equals(route(a,host))){a.tell("Wi-Fi 已改变，请重新连接");return;}
                field.setText("");pair.dismiss();
                a.startActivity(new Intent(a,LinkReceiver.class).putExtra(WIFI,network)
                    .putExtra(HOST,host).putExtra(PIN,pin));
            });
        });
    }
    static Network route(Context context,String host){
        ConnectivityManager cm=context.getSystemService(ConnectivityManager.class);
        if(host==null)return null;
        try{
            for(Network n:cm.getAllNetworks()){
                NetworkCapabilities caps=cm.getNetworkCapabilities(n);
                if(caps==null||!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    ||!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))continue;
                LinkProperties props=cm.getLinkProperties(n);
                if(props==null||props.getInterfaceName()!=null&&props.getInterfaceName().startsWith("p2p"))continue;
                for(LinkAddress link:props.getLinkAddresses())try{
                    InetAddress peer=PxcWire.peer(link.getAddress(),link.getPrefixLength(),host);
                    if(PxcPanel.onLink(props,peer))return n;
                }catch(IOException invalid){/* Try another local interface. */}
            }
        }catch(RuntimeException unavailable){return null;}
        return null;
    }

    private final AwakenLink.Keys keys=new AwakenLink.Keys();
    private volatile Socket socket;
    private volatile boolean closed;
    private boolean started,interactive;
    private TextView status;
    private SurfaceView video;
    private FrameLayout stage;
    private LinearLayout page,bar;
    private boolean side;
    private int width=1024,height=600;
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        if(state!=null){finish();return;}
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON|WindowManager.LayoutParams.FLAG_SECURE);
        page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);page.setBackgroundColor(0xff090d12);
        page.setFitsSystemWindows(true);
        stage=new FrameLayout(this);
        video=new SurfaceView(this);
        video.getHolder().addCallback(this);
        stage.addView(video,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        stage.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->fit());
        status=new TextView(this);status.setTextColor(0xfffaf8f3);status.setTextSize(19);
        status.setGravity(Gravity.CENTER);status.setBackgroundColor(0xff090d12);
        status.setText("AWAKEN Link\n正在连接发送端…");
        stage.addView(status,new FrameLayout.LayoutParams(-1,-1));
        page.addView(stage,new LinearLayout.LayoutParams(-1,0,1));
        bar=new LinearLayout(this);bar.setPadding(dp(6),dp(4),dp(6),dp(4));
        String[] labels={"上","下","确认","返回","快捷","断开"};
        for(int i=0;i<labels.length;i++){
            final int index=i+1;
            TextView button=new TextView(this);button.setText(labels[i]);button.setGravity(Gravity.CENTER);
            button.setTextColor(index==6?0xffffbba6:0xfff8f5ef);
            button.setAutoSizeTextTypeUniformWithConfiguration(11,16,1,2);
            button.setSingleLine();button.setFilterTouchesWhenObscured(true);
            GradientDrawable shape=new GradientDrawable();shape.setCornerRadius(dp(12));
            shape.setColor(index==6?0xff432824:0xff242c36);button.setBackground(shape);
            PressFeedback.attach(button);
            if(index==6)button.setOnClickListener(v->finish());
            else{
                button.setOnClickListener(v->{if(interactive){keys.press(index);keys.release(index);}});
                button.setOnTouchListener((v,event)->{
                    if(!interactive)return true;
                    switch(event.getActionMasked()){
                        case MotionEvent.ACTION_DOWN:keys.press(index);v.setAlpha(.55f);break;
                        case MotionEvent.ACTION_UP:keys.release(index);v.setAlpha(1);break;
                        case MotionEvent.ACTION_CANCEL:keys.reset();v.setAlpha(1);break;
                    }
                    return true;
                });
            }
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);
            lp.setMargins(dp(3),0,dp(3),0);bar.addView(button,lp);
        }
        page.addView(bar,new LinearLayout.LayoutParams(-1,dp(56)));
        page.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->arrange());
        setContentView(page);
    }
    private void arrange(){
        int w=page.getWidth()-page.getPaddingLeft()-page.getPaddingRight();
        int h=page.getHeight()-page.getPaddingTop()-page.getPaddingBottom();
        boolean vertical=LinkSize.sideKeys(w,h,dp(56),width,height);
        if(vertical==side)return;
        side=vertical;
        page.setOrientation(side?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        bar.setOrientation(side?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        stage.setLayoutParams(new LinearLayout.LayoutParams(side?0:-1,side?-1:0,1));
        bar.setLayoutParams(new LinearLayout.LayoutParams(side?dp(56):-1,side?-1:dp(56)));
        bar.setPadding(dp(side?4:6),dp(side?6:4),dp(side?4:6),dp(side?6:4));
        for(int i=0;i<bar.getChildCount();i++){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(side?-1:0,side?0:-1,1);
            int x=side?0:dp(3),y=side?dp(3):0;
            lp.setMargins(x,y,x,y);bar.getChildAt(i).setLayoutParams(lp);
        }
    }
    private void fit(){
        if(stage.getWidth()==0||stage.getHeight()==0)return;
        int[] size=LinkSize.fit(width,height,stage.getWidth(),stage.getHeight());
        int w=size[0],h=size[1];
        if(video.getLayoutParams().width!=w||video.getLayoutParams().height!=h)
            video.setLayoutParams(new FrameLayout.LayoutParams(w,h,Gravity.CENTER));
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        int code=DesktopControls.button(event);
        if(interactive&&code!=0){
            if(event.isCanceled())keys.reset();
            else if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0)keys.press(code);
            else if(event.getAction()==KeyEvent.ACTION_UP)keys.release(code);
            return true;
        }
        return super.dispatchKeyEvent(event);
    }
    @Override public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);
        if(!focus)keys.reset();
    }
    public void surfaceCreated(SurfaceHolder holder){
        if(started||closed)return;
        started=true;
        Surface surface=holder.getSurface();
        int w=Math.max(1,stage.getWidth()),h=Math.max(1,stage.getHeight());
        new Thread(()->receive(surface,w,h),"AWAKEN-Link-RX").start();
    }
    public void surfaceChanged(SurfaceHolder holder,int format,int w,int h){}
    public void surfaceDestroyed(SurfaceHolder holder){stopReceiving();}
    @Override protected void onStop(){stopReceiving();super.onStop();finish();}
    private void stopReceiving(){
        closed=true;interactive=false;keys.reset();
        CastWifi.disconnect(socket);
    }
    private void message(String text){
        runOnUiThread(()->{
            if(closed)return;
            interactive=false;status.setText(text);status.setVisibility(View.VISIBLE);
        });
    }
    private static MediaFormat format(PxcWire.Profile p){
        MediaFormat f=MediaFormat.createVideoFormat("video/avc",p.width,p.height);
        f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,2*1024*1024);
        return f;
    }
    private void receive(Surface surface,int viewportW,int viewportH){
        String error="无法连接，请检查发送端、同一 Wi-Fi 和配对码";
        try{
            Intent intent=getIntent();
            Network network=intent.getParcelableExtra(WIFI);
            String host=intent.getStringExtra(HOST);
            if(network==null||!network.equals(route(this,host)))throw new IOException();
            SSLSocketFactory tls=AwakenLink.client(intent.getStringExtra(PIN));
            intent.removeExtra(PIN);
            MediaCodecList codecs=new MediaCodecList(MediaCodecList.REGULAR_CODECS);
            int modes=0;
            for(int i=0;i<AwakenLink.MODES.length;i++)
                if(codecs.findDecoderForFormat(format(AwakenLink.MODES[i]))!=null)modes|=1<<i;
            try(Socket raw=network.getSocketFactory().createSocket()){
                socket=raw;
                if(closed)return;
                raw.connect(new InetSocketAddress(InetAddress.getByName(host),AwakenLink.PORT),5000);
                raw.setTcpNoDelay(true);raw.setSoTimeout(6000);
                try(SSLSocket peer=(SSLSocket)tls.createSocket(raw,host,AwakenLink.PORT,true)){
                    peer.setEnabledProtocols(Build.VERSION.SDK_INT>=29?new String[]{"TLSv1.3","TLSv1.2"}:new String[]{"TLSv1.2"});
                    if(Build.VERSION.SDK_INT>=29){
                        SSLParameters params=peer.getSSLParameters();
                        params.setApplicationProtocols(new String[]{LinkSize.ALPN});peer.setSSLParameters(params);
                    }
                    peer.setSoTimeout(6000);peer.startHandshake();
                    if(closed)return;
                    boolean adaptive=Build.VERSION.SDK_INT>=29&&LinkSize.ALPN.equals(peer.getApplicationProtocol());
                    if(!adaptive&&modes==0){message("本机不支持旧版投屏尺寸");return;}
                    DataInputStream in=new DataInputStream(new BufferedInputStream(peer.getInputStream()));
                    DataOutputStream out=new DataOutputStream(peer.getOutputStream());
                    int code=adaptive?AwakenLink.hello(out,viewportW,viewportH):AwakenLink.hello(out,modes);
                    message("确认码  "+code+"\n请在发送端核对并允许投屏");
                    error="未收到确认，请在两端重新配对";
                    peer.setSoTimeout(55000);
                    PxcWire.Profile profile=adaptive?LinkSize.receive(in,out,p->codecs.findDecoderForFormat(format(p))!=null):
                        AwakenLink.approved(in,modes);
                    peer.setSoTimeout(8000);
                    error="投屏已断开，请返回重新配对";
                    message("已连接 · "+profile.label()+"\n等待首帧");
                    runOnUiThread(()->{if(!closed){width=profile.width;height=profile.height;arrange();fit();}});
                    decode(surface,profile,in,out);
                }
            }
        }catch(SSLHandshakeException failed){message("配对失败，请重新核对发送端地址和配对码");}
        catch(MediaCodec.CodecException failed){message("H.264 解码失败，请检查设备支持");}
        catch(Exception failed){message(error);}
        finally{socket=null;}
    }
    private void decode(Surface surface,PxcWire.Profile p,DataInputStream in,DataOutputStream out)throws IOException{
        String name=new MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(format(p));
        if(name==null)throw new IOException("decoder unavailable");
        MediaCodec decoder=MediaCodec.createByCodecName(name);
        try{
            decoder.configure(format(p),surface,null,0);
            decoder.start();
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            boolean first=true,shown=false;
            long progress=SystemClock.elapsedRealtime();
            while(!closed){
                out.writeByte(keys.next());out.flush();
                byte[] data=AwakenLink.frame(in,first);
                first=false;
                int index;
                boolean rendered=false;
                while((index=decoder.dequeueInputBuffer(10000))<0){
                    if(closed)return;
                    if(drain(decoder,info)){progress=SystemClock.elapsedRealtime();rendered=true;}
                    if(SystemClock.elapsedRealtime()-progress>5000)throw new IOException("decoder stalled");
                }
                ByteBuffer buffer=decoder.getInputBuffer(index);
                if(buffer==null||buffer.capacity()<data.length)throw new IOException("decoder capacity");
                buffer.clear();buffer.put(data);
                decoder.queueInputBuffer(index,0,data.length,System.nanoTime()/1000,0);
                if(drain(decoder,info)||rendered){
                    progress=SystemClock.elapsedRealtime();
                    if(!shown){
                        shown=true;
                        runOnUiThread(()->{if(!closed){interactive=true;status.setVisibility(View.GONE);}});
                    }
                }
                if(SystemClock.elapsedRealtime()-progress>5000)throw new IOException("no output");
            }
        }finally{decoder.release();}
    }
    private boolean drain(MediaCodec codec,MediaCodec.BufferInfo info){
        boolean rendered=false;
        while(!closed){
            int index=codec.dequeueOutputBuffer(info,0);
            if(index==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED)continue;
            if(index<0)break;
            codec.releaseOutputBuffer(index,info.size>0);
            rendered|=info.size>0;
        }
        return rendered;
    }
}
