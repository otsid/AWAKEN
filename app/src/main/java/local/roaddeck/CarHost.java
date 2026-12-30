package local.roaddeck;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Only explicitly supported, local CarLife sources. A package alone does not imply support. */
enum CarHost {
    XIAOMI("小米 CarWith","com.miui.carlink",CastMapping.XIAOMI,1,"请进入百度 CarLife 无线连接"),
    OPPO("OPPO Car+","com.oplus.ocar",CastMapping.PLUS,0,"请确认 CarLife 已启用并授权"),
    VIVO("vivo Jovi InCar","com.vivo.carlauncher",CastMapping.VIVO,0,"请在智能车载中点击无线连接"),
    BAIDU("百度 CarLife+","com.baidu.carlife",CastMapping.BAIDU,0,"请在 CarLife+ 中确认无线连接");

    static final String VIVO_SERVICE="com.baidu.carlife.vivo";
    final String title,packageName,guide;
    final CastMapping mapping;
    final int minor;
    CarHost(String title,String pkg,CastMapping mapping,int minor,String guide){
        this.title=title;packageName=pkg;this.mapping=mapping;this.minor=minor;this.guide=guide;
    }
    boolean deferred(){return this==XIAOMI;}
    boolean supported(Predicate<String> enabled,Predicate<CarHost> launchable){
        return enabled.test(packageName)&&(this!=VIVO||enabled.test(VIVO_SERVICE))&&launchable.test(this);
    }
    static List<CarHost> detect(Predicate<String> enabled,Predicate<CarHost> launchable){
        List<CarHost> found=new ArrayList<>();
        for(CarHost host:values())if(host.supported(enabled,launchable))found.add(host);
        return found;
    }
    static String summary(List<CarHost> found){
        if(found.isEmpty())return "未检测到可用车联";
        return found.size()==1?"已识别 "+found.get(0).title:"选择车联组件 · "+found.size()+" 个可用";
    }
}
