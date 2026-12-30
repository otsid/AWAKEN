package local.roaddeck;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import java.util.List;

/** Query only the supported packages. Selection never starts another application. */
final class CarHostLauncher {
    private final Context context;
    private final PackageManager pm;
    CarHostLauncher(Context context){this.context=context;pm=context.getPackageManager();}
    private boolean enabled(String pkg){
        try{
            ApplicationInfo app=pm.getApplicationInfo(pkg,0);
            return app.enabled&&(app.flags&ApplicationInfo.FLAG_SUSPENDED)==0;
        }catch(PackageManager.NameNotFoundException|RuntimeException absent){return false;}
    }
    private Intent resolve(CarHost host,Intent intent){
        if(intent==null)return null;
        try{
            intent.setPackage(host.packageName);
            ResolveInfo result=pm.resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY);
            ActivityInfo info=result==null?null:result.activityInfo;
            if(info==null||!host.packageName.equals(info.packageName)||!info.exported||!info.enabled||
                !info.applicationInfo.enabled||info.permission!=null&&context.checkSelfPermission(info.permission)!=PackageManager.PERMISSION_GRANTED)
                return null;
            return intent.setComponent(new ComponentName(info.packageName,info.name));
        }catch(RuntimeException unavailable){return null;}
    }
    private Intent screen(CarHost host,String name){
        return resolve(host,new Intent().setComponent(new ComponentName(host.packageName,name)));
    }
    private Intent entry(CarHost host){
        Intent intent=null;
        switch(host){
            case XIAOMI:
                intent=screen(host,"com.miui.carlink.castfwk.usb.CarlifeAdbActivity");
                if(intent==null)intent=resolve(host,new Intent("miui.intent.action.UCAR_CONNECT_SETTINGS"));
                if(intent==null)intent=screen(host,"com.carwith.launcher.settings.phone.UCarScreenSettingsActivity");
                break;
            case OPPO:
                intent=screen(host,"com.oplus.ocar.CarlifeActivity");break;
            case VIVO:
                intent=resolve(host,new Intent("vivo.carlauncher.intent.action.CARLIFE_WLAN"));
                if(intent==null)intent=screen(host,"com.vivo.connectguide.activity.connect.CarLifeWlanConnectActivity");
                if(intent==null)intent=resolve(host,new Intent("vivo.carlauncher.intent.action.WIRELESS_CONNECT_GUIDE"));
                break;
            case BAIDU:
                intent=screen(host,"com.baidu.carlife.CarlifeActivity");break;
        }
        if(intent!=null)return intent;
        try{return resolve(host,pm.getLaunchIntentForPackage(host.packageName));}
        catch(RuntimeException unavailable){return null;}
    }
    List<CarHost> detect(){return CarHost.detect(this::enabled,h->entry(h)!=null);}
    boolean available(CarHost host){return host!=null&&host.supported(this::enabled,h->entry(h)!=null);}
    String missing(){
        if(enabled(CarHost.VIVO.packageName)&&!enabled(CarHost.VIVO_SERVICE))
            return "请先在 vivo 智能车载中启用配套的百度 CarLife 组件";
        return "未找到可用的车联入口，请先启用系统车联或百度 CarLife+";
    }
    boolean launch(CarHost host){
        if(host==null||!host.supported(this::enabled,h->true))return false;
        Intent target=entry(host);
        if(target==null)return false;
        try{context.startActivity(target);return true;}
        catch(RuntimeException denied){return false;}
    }
}
