package local.roaddeck;

import java.io.IOException;
import java.io.InputStream;

/** The share marker is independent of map consent and any existing personal key. */
enum AppEdition {
    PUBLIC("AWAKEN"), PERSONAL("个人版"), UNIVERSAL("分享测试版 · 通用"), ARM64("分享测试版 · ARM64");
    static final String ASSET="awaken/edition";
    final String label;
    AppEdition(String label){this.label=label;}
    static AppEdition read(InputStream input)throws IOException{
        StringBuilder value=new StringBuilder();
        for(int b;(b=input.read())!=-1;){
            if(value.length()>=9)throw new IOException("edition");
            value.append((char)b);
        }
        if("public".contentEquals(value))return PUBLIC;
        if("universal".contentEquals(value))return UNIVERSAL;
        if("arm64".contentEquals(value))return ARM64;
        throw new IOException("edition");
    }
    static String mapState(boolean bundled,MapAccess.Source source){
        if(source==MapAccess.Source.PERSONAL)return "已启用个人 Key";
        if(source==MapAccess.Source.BUNDLED)return "已启用内置测试配置";
        return bundled?"已内置 · 待启用":"需手动配置 Android Key";
    }
    static String cloudSettings(boolean battery,boolean tire){
        if(battery&&tire)return "电量与胎压设置";
        if(battery)return "电量与骑行设置";
        if(tire)return "胎压设置";
        return "本机车辆配置";
    }
    static String cloud(boolean battery,boolean tire){
        if(battery&&tire)return "电量、胎压和云端骑行";
        if(battery)return "电量和云端骑行";
        if(tire)return "仅胎压";
        return "未提供电量、胎压和云端骑行";
    }
}
