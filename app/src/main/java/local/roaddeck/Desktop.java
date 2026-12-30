package local.roaddeck;


import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.AudioManager;
import android.os.Build;
import android.view.*;
import android.widget.*;
import java.util.*;

/** The system owns Home selection. No writes to system settings, no usage access. */
final class Desktop {
    private static final String RECENT="desktop.opened",LIGHT="desktop.light";
    static final String CAR="com.tencent.qqmusiccar";
    private final Main a;
    private android.app.Dialog transientPanel;
    Desktop(Main a){this.a=a;applyLight(a.prefs.getInt(LIGHT,-1));}

    boolean isHome(){
        try{
            if(Build.VERSION.SDK_INT>=29){
                RoleManager rm=a.getSystemService(RoleManager.class);
                if(rm!=null&&rm.isRoleAvailable(RoleManager.ROLE_HOME))return rm.isRoleHeld(RoleManager.ROLE_HOME);
            }
            ResolveInfo info=a.getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),PackageManager.MATCH_DEFAULT_ONLY);
            return info!=null&&info.activityInfo!=null&&a.getPackageName().equals(info.activityInfo.packageName);
        }catch(RuntimeException ignored){return false;}
    }
    void close(){
        if(transientPanel!=null)transientPanel.dismiss();
        transientPanel=null;
    }
    void applyLight(int value){
        WindowManager.LayoutParams attrs=a.getWindow().getAttributes();
        attrs.screenBrightness=value<0?WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE:Math.max(10,Math.min(value,100))/100f;
        a.getWindow().setAttributes(attrs);
    }
    void bluetooth(){
        if(a.roadMap.driving()){a.tell("请先结束导航");return;}
        close();
        BluetoothPanel panel=new BluetoothPanel(a);
        transientPanel=panel;
        panel.setOnDismissListener(d->{if(transientPanel==panel)transientPanel=null;});
        panel.show();
    }
    void bluetoothVisibility(boolean visible){
        if(!(transientPanel instanceof BluetoothPanel))return;
        BluetoothPanel panel=(BluetoothPanel)transientPanel;
        if(visible)panel.resumePanel();else panel.pausePanel();
    }
    void bluetoothPermission(){
        if(transientPanel instanceof BluetoothPanel)((BluetoothPanel)transientPanel).permissionResult();
    }
    void controls(){
        if(a.roadMap.driving()){a.tell("导航中请使用导航页控制");return;}
        close();
        QuickPanel panel=new QuickPanel(a,this,LIGHT);
        transientPanel=panel;
        panel.setOnDismissListener(d->{if(transientPanel==panel)transientPanel=null;});
        panel.show();
    }
    private List<String> recent(){
        List<String> order=new ArrayList<>();
        for(String id:a.prefs.getString(RECENT,"").split(","))if(!id.isEmpty()&&!order.contains(id))order.add(id);
        return order;
    }
    void remember(ComponentName c){
        List<String> order=recent();String id=c.flattenToShortString();
        order.remove(id);order.add(0,id);
        a.prefs.edit().putString(RECENT,String.join(",",order.subList(0,Math.min(8,order.size())))).apply();
    }
    boolean launch(ComponentName c){
        if(c==null||a.getPackageName().equals(c.getPackageName()))return false;
        if(a.roadMap.driving()){a.tell("请先结束导航");return false;}
        try{
            PackageManager pm=a.getPackageManager();
            ActivityInfo info=pm.getActivityInfo(c,0);
            // Custom launcher icons can be aliases disabled in the manifest but enabled at runtime.
            int state=pm.getComponentEnabledSetting(c);
            if(!ShellPolicy.canLaunch(info.exported,info.applicationInfo.enabled,info.enabled,
                    state==PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                    state==PackageManager.COMPONENT_ENABLED_STATE_ENABLED))throw new SecurityException();
            Intent start=Intent.makeMainActivity(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            a.startActivity(start);
            remember(c);
            close();
            return true;
        }catch(PackageManager.NameNotFoundException|RuntimeException failure){
            a.tell("应用不可用，请重新选择");return false;
        }
    }
    List<String> recentIds(){return recent();}
    static String label(PackageManager pm,ResolveInfo entry){
        try{
            CharSequence name=entry.loadLabel(pm);
            if(name!=null&&name.length()>0)return name.toString();
        }catch(RuntimeException removed){/* Package changed during enumeration. */}
        return entry.activityInfo.packageName;
    }
    // queryIntentActivities already omits disabled components. An enabled alias can
    // still report the manifest default in ActivityInfo.enabled.
    static boolean listed(PackageManager pm,ActivityInfo info){
        if(info==null||!info.exported||info.applicationInfo==null||!info.applicationInfo.enabled)return false;
        if(info.enabled)return true;
        try{return pm.getComponentEnabledSetting(new ComponentName(info.packageName,info.name))
            ==PackageManager.COMPONENT_ENABLED_STATE_ENABLED;}
        catch(RuntimeException removed){return false;}
    }
}
