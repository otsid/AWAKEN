package local.roaddeck;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

/** A landscape quick panel. Brightness is a window override only. */
final class QuickPanel extends MotionDialog {
    private final Main a;
    private final Desktop desktop;
    private final Palette colors;
    private final AudioManager audio;
    private final int media=AudioManager.STREAM_MUSIC;
    private final boolean narrow,shortScreen;
    private SeekBar volume,light;
    private TextView volumeLabel,lightLabel,auto;
    private final LinearLayout links,wireless;
    private TextView networkName,networkState,signal,band;
    private final Runnable updateWireless=this::refreshWireless;
    private final String preference;
    private int dp(int x){return a.dp(x);}
    private GradientDrawable rounded(int tint,int radius){
        GradientDrawable d=new GradientDrawable();
        d.setColor(tint);d.setCornerRadius(dp(radius));return d;
    }
    private LinearLayout group(boolean horizontal){
        LinearLayout layout=new LinearLayout(a);
        layout.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);return layout;
    }
    private void put(LinearLayout parent,View v,int size,float weight,int gap){
        boolean row=parent.getOrientation()==LinearLayout.HORIZONTAL;
        int n=weight>0?0:dp(size);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(row?n:-1,row?-1:n,weight);
        if(row)lp.leftMargin=dp(gap);else lp.topMargin=dp(gap);
        parent.addView(v,lp);
    }
    private TextView type(String label,int sp,int color,boolean strong){
        TextView t=new TextView(a);t.setText(label);t.setTextColor(color==Main.WHITE?colors.tint(color):color);
        ThemeType.apply(t,colors.id,strong?1:0);
        t.setSingleLine(true);t.setHorizontallyScrolling(false);t.setIncludeFontPadding(false);
        t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        t.setAutoSizeTextTypeUniformWithConfiguration(10,sp,1,2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);return t;
    }
    private void click(View v,String caption,Runnable event){
        v.setFocusable(true);v.setContentDescription(caption);
        v.setForeground(PressFeedback.newLayer());
        v.setOnClickListener(t->event.run());
    }
    private void card(View v,boolean primary){
        v.setBackground(a.skins.surface(primary?colors.panel:0x19ffffff,0,22,
            primary?ThemeSurface.FEATURE:ThemeSurface.KEY));v.setClipToOutline(true);
    }
    QuickPanel(Main host,Desktop owner,String lightKey){
        super(host,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        a=host;desktop=owner;preference=lightKey;colors=a.skins.colors;
        audio=a.getSystemService(AudioManager.class);
        int width=a.getResources().getConfiguration().screenWidthDp;
        narrow=width<600;shortScreen=a.getResources().getConfiguration().screenHeightDp<320;
        int padding=narrow?12:22;
        Window w=getWindow();w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        LinearLayout root=group(false);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{Palette.alpha(colors.panel,255),colors.base,colors.base}));
        root.setPadding(dp(padding),dp(10),dp(padding),dp(16));
        root.setOnApplyWindowInsetsListener((v,in)->{
            int left=0,right=0;
            if(Build.VERSION.SDK_INT>=28&&in.getDisplayCutout()!=null){
                left=in.getDisplayCutout().getSafeInsetLeft();right=in.getDisplayCutout().getSafeInsetRight();
            }
            v.setPadding(Math.max(dp(padding),left+dp(8)),dp(shortScreen?4:10),
                Math.max(dp(padding),right+dp(8)),dp(shortScreen?8:16));
            return in;
        });
        LinearLayout header=group(true);put(root,header,shortScreen?46:54,0,0);
        View mark=new View(a);mark.setBackground(rounded(colors.accent,4));
        header.addView(mark,new LinearLayout.LayoutParams(dp(5),dp(24)));
        put(header,type("控制中心",24,Main.WHITE,true),0,1,11);
        if(!narrow){
            TextView theme=type(Palette.NAMES[colors.id],14,colors.muted,false);
            theme.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);put(header,theme,125,0,6);
        }
        TextView done=type("完成",17,colors.ink,true);done.setGravity(Gravity.CENTER);
        done.setBackground(a.skins.surface(colors.accent,0,16,ThemeSurface.KEY));
        click(done,"完成",this::dismiss);
        LinearLayout.LayoutParams key=new LinearLayout.LayoutParams(dp(narrow?78:102),dp(shortScreen?42:46));
        key.leftMargin=dp(18);header.addView(done,key);
        LinearLayout area=group(true);put(root,area,0,1,shortScreen?6:12);
        LinearLayout levels=group(false);
        links=group(false);wireless=group(false);
        put(area,levels,0,narrow?1.27f:1.19f,0);put(area,links,0,1,narrow?9:15);
        put(area,wireless,0,1,narrow?9:15);
        wireless.setVisibility(View.GONE);
        level(levels,true);level(levels,false);
        LinearLayout upper=group(true),lower=group(true);
        put(links,upper,0,1,0);put(links,lower,0,1,narrow?9:13);
        View bt=shortcut(upper,2,"蓝牙","长按进入系统设置",desktop::bluetooth,0);
        bt.setOnLongClickListener(v->{dismiss();a.hub.bluetooth();return true;});
        View wifi=shortcut(upper,3,"无线网络","长按进入系统设置",this::showWireless,narrow?8:13);
        wifi.setOnLongClickListener(v->{openWifiPanel();return true;});
        shortcut(lower,4,"系统设置","手机设置",()->{dismiss();a.open(new Intent(Settings.ACTION_SETTINGS));},0);
        motion(root,null,-8);
        setContentView(root);w.setLayout(-1,-1);
        w.getDecorView().setSystemUiVisibility(5894);
        syncVolume();syncLight();
    }
    private void showWireless(){
        if(!acceptsInput())return;
        if(networkName==null){
            card(wireless,true);
            int gap=dp(narrow||shortScreen?9:15);
            wireless.setPadding(gap,gap,gap,gap);
            LinearLayout head=group(true);
            put(wireless,head,shortScreen?35:42,0,0);
            int size=dp(narrow?30:36);
            head.addView(new Glyph(a,3,colors.accent),new LinearLayout.LayoutParams(size,size));
            put(head,type("无线网络",18,Main.WHITE,true),0,1,8);
            TextView back=type("‹ 返回",15,colors.accent,true);
            back.setGravity(Gravity.CENTER);
            back.setBackground(a.skins.surface(Palette.alpha(colors.accent,29),0,13,ThemeSurface.KEY));
            click(back,"返回控制中心",this::hideWireless);
            put(head,back,narrow?52:68,0,3);
            networkName=type("",21,Main.WHITE,true);
            networkState=type("",14,colors.muted,false);
            put(wireless,networkName,0,1,shortScreen?0:5);
            put(wireless,networkState,0,.75f,0);
            LinearLayout metrics=group(true);
            put(wireless,metrics,0,1,3);
            signal=type("",14,Main.WHITE,true);band=type("",14,Main.WHITE,true);
            for(TextView t:new TextView[]{signal,band}){
                t.setGravity(Gravity.CENTER);
                t.setBackground(rounded(Palette.alpha(colors.accent,25),11));
                put(metrics,t,0,1,t==signal?0:7);
            }
            LinearLayout actions=group(true);
            put(wireless,actions,shortScreen?38:45,0,shortScreen?6:12);
            TextView manage=type("长按换网",15,colors.accent,true);
            manage.setGravity(Gravity.CENTER);
            manage.setBackground(a.skins.surface(Palette.alpha(colors.accent,30),0,16,ThemeSurface.KEY));
            click(manage,"长按打开系统 Wi-Fi 设置",()->a.tell("长按可在系统设置中开关 Wi-Fi 或切换网络"));
            manage.setOnLongClickListener(v->{openWifiPanel();return true;});
            put(actions,manage,0,1,0);
            TextView refresh=type("刷新状态",15,colors.ink,true);
            refresh.setGravity(Gravity.CENTER);
            refresh.setBackground(a.skins.surface(colors.accent,0,16,ThemeSurface.KEY));
            click(refresh,"刷新状态",this::refreshWireless);
            put(actions,refresh,0,1,7);
        }
        links.setVisibility(View.GONE);
        wireless.setVisibility(View.VISIBLE);
        refreshWireless();
    }
    private void hideWireless(){
        wireless.removeCallbacks(updateWireless);
        wireless.setVisibility(View.GONE);
        links.setVisibility(View.VISIBLE);
    }
    @Override public void onBackPressed(){
        if(wireless.getVisibility()==View.VISIBLE)hideWireless();
        else super.onBackPressed();
    }
    private void openWifiPanel(){
        if(!acceptsInput()||!a.visible||a.roadMap.driving())return;
        // Some vendors redirect even the floating Wi-Fi panel to portrait settings.
        // Only an explicit long press is allowed to leave the dashboard.
        if(Build.VERSION.SDK_INT>=29){
            try{a.startActivity(new Intent(Settings.Panel.ACTION_WIFI));return;}
            catch(android.content.ActivityNotFoundException|SecurityException unavailable){}
        }
        a.open(new Intent(Settings.ACTION_WIFI_SETTINGS));
    }
    // Observe only while the details are visible. No scanning or permission prompt.
    @SuppressWarnings("deprecation")
    private void refreshWireless(){
        wireless.removeCallbacks(updateWireless);
        if(!acceptsInput()||!wireless.isShown()||!wireless.hasWindowFocus())return;
        String name="Wi-Fi",state="暂时无法读取状态",strength="—",frequency="—";
        try{
            WifiManager wifi=a.getApplicationContext().getSystemService(WifiManager.class);
            if(wifi==null)state="此设备不支持 Wi-Fi";
            else if(!wifi.isWifiEnabled())state="Wi-Fi 已关闭";
            else{
                ConnectivityManager cm=a.getSystemService(ConnectivityManager.class);
                NetworkCapabilities caps=cm==null?null:cm.getNetworkCapabilities(cm.getActiveNetwork());
                boolean active=caps!=null&&caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
                WifiInfo info=wifi.getConnectionInfo();
                boolean connected=active||info!=null&&info.getSupplicantState()==android.net.wifi.SupplicantState.COMPLETED;
                if(!connected)state="已开启，尚未连接";
                else{
                    state=!active?"已连接 Wi-Fi":caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)?
                        "已连接，需登录认证":caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)?
                        "已连接，可访问互联网":"已连接，互联网未验证";
                    if(info!=null){
                        name=ShellPolicy.wifiName(info.getSSID());
                        int dbm=info.getRssi();
                        if(dbm>-127&&dbm<0)strength=dbm+" dBm";
                        frequency=ShellPolicy.wifiBand(info.getFrequency());
                    }
                }
            }
        }catch(SecurityException denied){state="系统限制读取网络信息";}
        PressFeedback.text(networkName,name);
        PressFeedback.text(networkState,state);
        PressFeedback.text(signal,"信号  "+strength);
        PressFeedback.text(band,"频段  "+frequency);
        wireless.postDelayed(updateWireless,3000);
    }
    @Override protected void onStop(){
        wireless.removeCallbacks(updateWireless);
        super.onStop();
    }
    private void level(LinearLayout parent,boolean isAudio){
        LinearLayout section=group(false);card(section,true);
        int side=dp(narrow?11:18);section.setPadding(side,dp(shortScreen?4:10),side,dp(shortScreen?3:8));
        put(parent,section,0,1,isAudio?0:narrow?9:13);
        LinearLayout row=group(true);put(section,row,0,1,0);
        int iconSize=dp(shortScreen||narrow?30:39);
        row.addView(new Glyph(a,isAudio?0:1,colors.accent),new LinearLayout.LayoutParams(iconSize,iconSize));
        String name=isAudio?"媒体音量":"AWAKEN亮度";
        put(row,type(name,17,Main.WHITE,true),0,1,narrow?5:10);
        if(!isAudio){
            auto=type("跟随系统",13,colors.accent,false);auto.setGravity(Gravity.CENTER);
            click(auto,"跟随系统亮度",()->{
                a.prefs.edit().remove(preference).apply();desktop.applyLight(-1);syncLight();
            });
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(narrow?57:85),dp(shortScreen?36:43));
            lp.leftMargin=dp(4);row.addView(auto,lp);
        }
        TextView value=type("",narrow?16:22,colors.accent,true);value.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        put(row,value,narrow?52:91,0,4);
        SeekBar bar=new SeekBar(a);bar.setContentDescription(name);
        if(isAudio){
            volume=bar;volumeLabel=value;
            bar.setMax(audio.getStreamMaxVolume(media));
            if(Build.VERSION.SDK_INT>=28)bar.setMin(audio.getStreamMinVolume(media));
            bar.setEnabled(!audio.isVolumeFixed());bar.setAlpha(bar.isEnabled()?1:.45f);
        }else{light=bar;lightLabel=value;bar.setMax(100);bar.setMin(10);}
        int height=dp(shortScreen?10:14);
        GradientDrawable track=rounded(colors.id==Palette.MIST?0x335c493b:0x25ffffff,9);track.setSize(dp(40),height);
        GradientDrawable fill=rounded(colors.accent,9);fill.setSize(dp(40),height);
        LayerDrawable layers=new LayerDrawable(new Drawable[]{track,new ClipDrawable(fill,Gravity.LEFT,ClipDrawable.HORIZONTAL)});
        layers.setId(0,android.R.id.background);layers.setId(1,android.R.id.progress);
        layers.setLayerHeight(0,height);layers.setLayerHeight(1,height);
        layers.setLayerGravity(0,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);
        layers.setLayerGravity(1,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);
        bar.setProgressDrawable(layers);bar.setProgressTintList(null);bar.setProgressBackgroundTintList(null);
        GradientDrawable thumb=rounded(Main.WHITE,18);thumb.setSize(dp(25),dp(25));thumb.setStroke(dp(3),colors.accent);
        bar.setThumb(thumb);bar.setThumbTintList(null);bar.setSplitTrack(false);
        bar.setPadding(dp(14),0,dp(14),0);bar.setThumbOffset(dp(12));
        put(section,bar,0,1,0);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar v){}
            public void onStopTrackingTouch(SeekBar v){if(isAudio)syncVolume();}
            public void onProgressChanged(SeekBar v,int n,boolean user){
                if(!user)return;
                if(isAudio){
                    try{audio.setStreamVolume(media,n,0);}catch(SecurityException denied){a.tell("请使用系统音量键");}
                    syncVolume();
                }else{
                    desktop.applyLight(n);a.prefs.edit().putInt(preference,n).apply();syncLight();
                }
            }
        });
    }
    private void syncVolume(){
        int n=audio.getStreamVolume(media);
        if(!volume.isPressed())volume.setProgress(n);
        volumeLabel.setText(audio.isVolumeFixed()?"固定":Math.round(n*100f/Math.max(1,volume.getMax()))+"%");
    }
    private void syncLight(){
        int saved=a.prefs.getInt(preference,-1);
        int system=Settings.System.getInt(a.getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,128);
        boolean follow=saved<0;
        light.setProgress(follow?Math.max(10,Math.min(100,Math.round(system*100f/255f))):saved);
        lightLabel.setText(follow?"自动":saved+"%");
        auto.setBackground(a.skins.surface(follow?Palette.alpha(colors.accent,50):0x18ffffff,0,12,ThemeSurface.KEY));
        auto.setSelected(follow);auto.setTextColor(follow?colors.accent:colors.tint(Main.WHITE));
        auto.setText(follow?"跟随系统":"恢复自动");
        WindowManager.LayoutParams attrs=getWindow().getAttributes();
        attrs.screenBrightness=follow?WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE:saved/100f;
        getWindow().setAttributes(attrs);
    }
    private View shortcut(LinearLayout parent,int style,String label,String detail,Runnable tap,int gap){
        LinearLayout tile=group(false);card(tile,false);put(parent,tile,0,1,gap);
        tile.setPadding(dp(narrow?7:14),dp(shortScreen?6:12),dp(narrow?7:14),dp(shortScreen?5:11));
        LinearLayout glyphRow=group(true);put(tile,glyphRow,0,1,0);
        int side=dp(narrow||shortScreen?29:38);
        glyphRow.addView(new Glyph(a,style,colors.accent),new LinearLayout.LayoutParams(side,side));
        TextView arrow=type("›",22,colors.muted,false);arrow.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        put(glyphRow,arrow,0,1,0);
        put(tile,type(label,18,Main.WHITE,true),shortScreen?25:28,0,3);
        if(!shortScreen&&!narrow)put(tile,type(detail,13,colors.muted,false),19,0,2);
        click(tile,label,tap);
        return tile;
    }
    @Override public void onWindowFocusChanged(boolean f){
        super.onWindowFocusChanged(f);
        if(wireless!=null){
            if(f&&wireless.getVisibility()==View.VISIBLE)refreshWireless();
            else wireless.removeCallbacks(updateWireless);
        }
        if(f){getWindow().getDecorView().setSystemUiVisibility(5894);if(volume!=null)syncVolume();}
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        int code=event.getKeyCode();
        boolean handled=super.dispatchKeyEvent(event);
        if(code==KeyEvent.KEYCODE_VOLUME_DOWN||code==KeyEvent.KEYCODE_VOLUME_UP||code==KeyEvent.KEYCODE_VOLUME_MUTE)
            volume.postDelayed(this::syncVolume,140);
        return handled;
    }
    private static final class Glyph extends View{
        final int n,ink;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Glyph(Main a,int id,int color){super(a);n=id;ink=color;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas c){
            c.save();c.scale(getWidth()/40f,getHeight()/40f);
            p.setColor(Palette.alpha(ink,36));p.setStyle(Paint.Style.FILL);c.drawRoundRect(0,0,40,40,13,13,p);
            p.setStyle(Paint.Style.STROKE);p.setColor(ink);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(2.1f);
            switch(n){
                case 0:
                    c.drawPath(Studio.line(9,16,14,16,20,11,20,29,14,24,9,24,9,16),p);
                    c.drawArc(15,13,27,27,-42,84,false,p);c.drawArc(11,8,32,32,-43,86,false,p);break;
                case 1:
                    c.drawCircle(20,20,5,p);for(int i=0;i<8;i++){c.drawLine(20,9,20,11,p);c.rotate(45,20,20);}break;
                case 2:
                    c.drawPath(Studio.line(13,13,27,26,19,32,19,8,27,14,13,27),p);break;
                case 3:
                    for(int r=7;r<=17;r+=5)c.drawArc(20-r,29-r,20+r,29+r,229,82,false,p);
                    p.setStyle(Paint.Style.FILL);c.drawCircle(20,28,1.9f,p);break;
                case 4:
                    c.drawCircle(20,20,8.6f,p);c.drawCircle(20,20,3.1f,p);
                    for(int i=0;i<8;i++){c.drawLine(20,9,20,11,p);c.rotate(45,20,20);}break;
            }
            c.restore();
        }
    }
}
