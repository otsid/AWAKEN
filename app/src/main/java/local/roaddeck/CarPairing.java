package local.roaddeck;

/** Android action failures and group negotiation events have separate number spaces. */
final class CarPairing {
    // Android treats this as a preference. Check the actual role after negotiation.
    static final int PREFER_DASHBOARD_OWNER=0;

    // A Wi-Fi address alone may belong to an unrelated home or office network.
    enum Stage {
        IDLE("",""), PAIRING("正在建立直连","查看直连"),
        REQUESTING("正在连接车机热点","取消连接"), WAITING("正在获取网络地址","取消连接"),
        DIRECT("已建立 Wi-Fi 直连","管理直连"), HOTSPOT("已连接所选热点","管理热点");
        final String status,action;
        Stage(String status,String action){this.status=status;this.action=action;}
        boolean canStart(boolean manual,boolean wifi){
            return this==DIRECT||this==HOTSPOT||this==IDLE&&manual&&wifi;
        }
    }
    static Stage stage(boolean pairing,boolean direct,boolean requesting,boolean network,boolean hasAddress){
        if(pairing)return Stage.PAIRING;
        if(direct)return Stage.DIRECT;
        if(!requesting)return Stage.IDLE;
        if(!network)return Stage.REQUESTING;
        return hasAddress?Stage.HOTSPOT:Stage.WAITING;
    }
    static boolean usablePeer(String address){
        // Android may redact device addresses. Never use a placeholder as a match.
        return address!=null&&address.matches("(?i)[0-9a-f][02468ace](:[0-9a-f]{2}){5}")&&
            !address.equals("00:00:00:00:00:00")&&!address.equals("02:00:00:00:00:00");
    }
    static boolean samePeer(String expected,String actual){
        return usablePeer(expected)&&expected.equalsIgnoreCase(actual);
    }
    static String reuseTarget(String selected,String scanned){
        if(scanned==null)return usablePeer(selected)?selected:null;
        return usablePeer(scanned)&&(selected==null||samePeer(selected,scanned))?scanned:null;
    }
    static final int RECOVERY_MS=8000;
    static boolean canRecheck(int reason){return reason==0||reason==2;}
    static String recheckResult(int responses,boolean matched,boolean otherGroup){
        if(matched)return "已匹配本车，但组网状态或组主角色尚未确认";
        if(otherGroup)return "已有直连与所选车机不匹配，已保留原连接";
        if(responses==0)return "系统未返回直连组状态";
        return "复查 "+responses+" 次，未发现已建立的直连组";
    }
    static String retryTarget(String selected,String scanned){
        if(scanned!=null)return usablePeer(scanned)?scanned:null;
        return usablePeer(selected)?selected:null;
    }
    static String actionFailure(int reason){
        String message;
        switch(reason){
            case 0:message="手机系统内部错误，未提供具体原因。请保持仪表投屏页开启后重试";break;
            case 1:message="系统不支持 Wi-Fi 直连";break;
            case 2:message="直连服务忙，请稍后重试";break;
            case 4:message="系统拒绝权限，请核对附近设备权限";break;
            default:message="系统未说明原因，请重新检查直连状态";
        }
        return message+" ("+reason+")";
    }
    static String negotiation(int reason){
        switch(reason){
            case 0:return "协商已取消";
            case 1:return "协商超时";
            case 2:return "协商被拒绝";
            case 3:return "配对方式协商失败";
            case 4:return "直连组已移除";
            case 5:return "邀请失败";
            default:return "系统组网事件 "+reason;
        }
    }
    static String timeout(boolean connecting,boolean requested,boolean accepted){
        if(!connecting)return "搜索超时，请确认仪表已开启直连";
        if(!requested)return "停止搜索超时，未发送配对请求";
        return accepted?"组网超时，请保持仪表投屏页开启，在手机上点「重新配对」":"系统未响应配对请求";
    }
    static boolean ready(boolean matched,boolean formed,boolean owner,boolean groupOwner){
        return matched&&formed&&owner==groupOwner;
    }
    private CarPairing(){}
}
