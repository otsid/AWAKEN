package local.roaddeck;

import java.util.UUID;
import java.util.regex.Pattern;

final class EspModel {
    static final EspModel HOTSPOT=new EspModel(-1,"ESP32 仪表热点","先连仪表 Wi-Fi，读取 192.168.4.1 的状态。设备型号在仪表端设置，不切换手机网络。");
    static final EspModel[] BOARDS={
        new EspModel(0,"蚂蚁 ANT","沿用原有绑定、电芯和能耗页，仅限可识别的 ANT 状态帧。"),
        new EspModel(101,"极空 JK","JK04、JK02 24S / 32S，需能接收完整分片。","ffe0","ffe1","ffe1"),
        new EspModel(102,"嘉佰达 JBD","仅查询 03 基础状态，不读单体页。","ff00","ff01","ff02"),
        new EspModel(103,"达锂 Daly","只读支持的状态页，分批更新，缺项留空。","fff0","fff1","fff2"),
        new EspModel(104,"彦阳 BMS","仅支持 FE59 服务及配套的 128 位读写通道。","fe59",
            "8ec90002-f315-4f60-9fb8-838830daea50","8ec90001-f315-4f60-9fb8-838830daea50"),
        new EspModel(105,"蓝宝电量模块","需本人 6 位配对码，只在本次连接使用。","ffe0","ffe1","ffe2"),
        new EspModel(106,"明唐保护板","仅查询实时状态，不读设置和历史。","fa00",null,null),
        new EspModel(107,"鹿行 EM02","仅在识别 EM02 后读取实时页，需支持带响应写入。","ffe0","ffe1","ffe2"),
        new EspModel(108,"天邦达 TianPower","只认 20 字节状态页，不推算未上报的数据。","ff00","ff01","ff02"),
        new EspModel(109,"小哈 HBB","仅读广播电量，不建立连接。30 秒无有效广播即清空。"),
        new EspModel(110,"电岭 DL-BMS","需系统支持 secp256k1 和 MTU ≥ 82，不支持时请用热点。","ffe0","ffe2","ffe1")
    };
    static final EspModel[] MOTORS={
        new EspModel(0,"APT F400","沿用 APTNeoPolo 绑定和日志，仅已校准的轮速参与仪表显示。"),
        new EspModel(1,"远驱 FarDriver","仅读寄存器，需私有初始化才能出数的固件不支持。","ffe0","ffec","ffec"),
        new EspModel(2,"蓝石 BlueStone 300","只读实时页，不启动记录功能。约 5 秒更新一次。",
            "00002760-08c2-11e1-9073-0e8ac72e1001","00002760-08c2-11e1-9073-0e8ac72e0002","00002760-08c2-11e1-9073-0e8ac72e0001"),
        new EspModel(3,"远驱 YuanQu FOC","只解析 FOC 分页推送，需支持发现及保活。"),
        new EspModel(4,"凌博 Lingbo","需先读到有效标定比例，之后才显示实时值。","fff0","fff1","fff2"),
        new EspModel(5,"大泰 Datai","只读 RTD 数据块，车速取设备上报。"),
        new EspModel(6,"速牛 Suniu","请先断开其他 App 的蓝牙连接。需支持 F3 实时页，缺少轮胎参数时车速可能为空。"),
        new EspModel(7,"雁鑫 Yanxin VITMC","仅客户号 0、方案 1F，需本人 4 位可见 ASCII 密码。仅尝试一次。"),
        new EspModel(8,"APT A8","兼容 F400 的 A8 状态帧。采集日志请选 APT F400。"),
        new EspModel(9,"APT 安培旧版","32 字节帧无校验，挡位未确认，电机温度仅供参考。"),
        new EspModel(10,"顿恩 DN","只读 Modbus，估算车速采用协议默认轮周。"),
        new EspModel(11,"智科 GEKOO","需支持 67 字节通知，转速按协议比例折算。"),
        new EspModel(12,"晶汇 JH","需支持 JN 和 Modbus 实时块，建议协商 MTU 128。"),
        new EspModel(13,"AUSI 玉铖","需握手成功才发心跳，与 APT AUSI 不通用。"),
        new EspModel(14,"甲胄动力 DS11 / DS15","需桥接器返回设备信息和 DCF，仅读监测页。"),
        new EspModel(15,"昕达动能 Xinda","只认 25 字节帧，转速受电机极对数影响。"),
        new EspModel(16,"好盈 Hobbywing SPD","仅 SPD 多页协议，应答仅校验结构。"),
        new EspModel(17,"APT 自动识别","仅在 APT 系列中轮询 A8 和旧版查询，旧帧无校验。"),
        new EspModel(18,"APT AUSI 定制版","只读 0xDF 实时帧，无校验，挡位未确认。")
    };
    final int id;
    final String name,note;
    final UUID service,notify,write;
    EspModel(int i,String n,String limit){this(i,n,limit,null,null,null);}
    EspModel(int i,String n,String limit,String s,String rx,String tx){
        id=i;name=n;note=limit;
        service=uuid(s);notify=uuid(rx);write=uuid(tx);
    }
    static UUID uuid(String s){
        return s==null?null:UUID.fromString(s.length()==4?"0000"+s+"-0000-1000-8000-00805f9b34fb":s);
    }
    boolean acceptsService(UUID candidate){
        if(candidate==null||id<=0||id==109)return false;
        if(service!=null)return service.equals(candidate);
        return candidate.equals(Channels.FFE0)||candidate.equals(Channels.FFF0)||
            candidate.equals(uuid("ff00"))||candidate.equals(uuid("ffe5"))||candidate.equals(Channels.NUS);
    }
    boolean acceptsNotify(UUID candidate,boolean canNotify,boolean hasCcc){
        return canNotify&&hasCcc&&(notify==null||notify.equals(candidate));
    }
    boolean acceptsWrite(UUID candidate,boolean acknowledged,boolean unacknowledged){
        return (acknowledged||id!=107&&unacknowledged)&&(write==null||write.equals(candidate));
    }
    // Call once per eligible RX/TX pair from the same service instance. Never
    // disambiguate by discovery order or combine characteristics across services.
    static final class Channels<T> {
        private static final UUID FFE0=uuid("ffe0"),FFE1=uuid("ffe1"),FFE2=uuid("ffe2");
        private static final UUID FFEC=uuid("ffec"),FFF0=uuid("fff0"),FFF1=uuid("fff1"),FFF2=uuid("fff2");
        private static final UUID NUS=uuid("6e400001-b5a3-f393-e0a9-e50e24dcca9e"),
            NUS_RX=uuid("6e400003-b5a3-f393-e0a9-e50e24dcca9e"),NUS_TX=uuid("6e400002-b5a3-f393-e0a9-e50e24dcca9e");
        private final boolean a8,zhike,suniu;
        private int serialPairs;
        private int candidates,preferred;
        private int initCount,pollCount;
        private T initRx,pollRx;
        T rx,tx,init;
        Channels(EspModel model){a8=model.id==8||model.id==17;zhike=model.id==11;suniu=model.id==6;}
        // A single recognized serial layout can coexist with unrelated writable characteristics.
        // Two plausible layouts or duplicate service instances remain ambiguous.
        private static boolean serialPair(UUID svc,UUID notify,UUID write,boolean shared){
            if(FFE0.equals(svc)){
                if(shared)return notify.equals(write)&&(FFE1.equals(notify)||FFEC.equals(notify));
                return FFE1.equals(notify)&&FFE2.equals(write);
            }
            if(FFF0.equals(svc))return FFF1.equals(notify)&&FFF2.equals(write);
            return NUS.equals(svc)&&NUS_RX.equals(notify)&&NUS_TX.equals(write);
        }
        void offer(UUID service,T r,UUID notify,boolean notification,T w,UUID write,boolean noResponse){
            candidates++;
            if(suniu&&serialPair(service,notify,write,r==w)){
                serialPairs++;
                rx=r;tx=w;
            }else if(a8&&FFE0.equals(service)&&FFE1.equals(notify)&&FFE2.equals(write)&&notification&&noResponse){
                preferred++;
                rx=r;tx=w;
            }else if(candidates==1){rx=r;tx=w;}
            if(zhike&&FFE0.equals(service)&&FFE1.equals(notify)&&notification){
                if(FFE2.equals(write)){initCount++;initRx=r;init=w;}
                if(FFE1.equals(write)){pollCount++;pollRx=r;rx=r;tx=w;}
            }
        }
        boolean found(){return candidates>0;}
        boolean aptPair(){return preferred==1;}
        // The same RX object is required on both pairs, even for identical service UUIDs.
        boolean dualWrite(){return initCount==1&&pollCount==1&&initRx==pollRx;}
        boolean unique(){return candidates==1||serialPairs==1||aptPair()||dualWrite();}
    }
    int interval(boolean online){
        if(id>=101)return id==110?1000:750;
        if(id==2)return 5000;
        if(id==4||id==14)return 500;
        if(id==3)return 350;
        if(!online&&id!=7&&id!=13)return 600;
        return id==18?100:200;
    }
    int mtu(){return id==6?512:id==14?500:id==12?128:247;}
    static EspModel[] list(int page){return page==0?BOARDS:MOTORS;}
    boolean needsCode(){return id==105||id==7;}
    String bindingKey(){return "vehicle.ble.ext."+id;}
    private static boolean prefix(String name,String... words){
        for(String word:words)if(name.startsWith(word)&&(name.length()==word.length()||
            name.charAt(word.length())<'A'||name.charAt(word.length())>'Z'))return true;
        return false;
    }
    // Short brand prefixes such as JK, JH and APT also occur on consumer devices.
    private static final Pattern ACCESSORY=Pattern.compile(
        "耳机|耳麦|音箱|音响|手表|手环|手机|键盘|鼠标|耳塞|手柄|麦克风|眼镜|"+
        "HEAD[ _-]?(?:SET|PHONE)|AIRPODS?|BUDS|EARPHONE|TWS|SPEAKER|AUDIO|WATCH|BAND|PHONE|KEYBOARD|MOUSE|GAMEPAD");
    enum ScanMode {
        AUTO, MODEL, MANUAL;
        boolean visible(EspModel hint,EspModel selected,boolean otherRole){
            return !otherRole&&(this==MANUAL||hint!=null&&(this==AUTO||hint==selected));
        }
        // A name collision must not force the user through another model's binding.
        EspModel selection(EspModel hint){return this==MANUAL?null:hint;}
    }
    // A hint for the picker, never sufficient for a connection or binding.
    // Do not infer brands from shared UART services such as FFE0, FFF0 or FF00.
    static EspModel suggest(int page,String name){
        String n=VehicleBinding.clean(name).toUpperCase(java.util.Locale.ROOT);
        if(ACCESSORY.matcher(n).find())return null;
        if(page==0){
            if(VehicleBinding.type(n)==VehicleBinding.ANT)return BOARDS[0];
            if(prefix(n,"JK","JKBMS","JK02","JK04","极空"))return find(0,101);
            if(prefix(n,"JBD","JBDBMS","嘉佰达"))return find(0,102);
            if(prefix(n,"DALY","DALYBMS","达锂"))return find(0,103);
            if(prefix(n,"YANYANG","彦阳"))return find(0,104);
            if(prefix(n,"LANBAO","蓝宝"))return find(0,105);
            if(prefix(n,"MINGTANG","明唐"))return find(0,106);
            if(prefix(n,"EM02","鹿行"))return find(0,107);
            if(prefix(n,"TIANPOWER","天邦达"))return find(0,108);
            if(n.matches("HBB[0-9]+SOC(0[0-9]{2}|100)"))return find(0,109);
            if(prefix(n,"DL-BMS","DLBMS","电岭"))return find(0,110);
        }else if(page==1){
            if(prefix(n,"APT AUSI","APT_AUSI","APT-AUSI"))return find(1,18);
            if(prefix(n,"APT A8","APT_A8","APT-A8","APTA8"))return find(1,8);
            if(prefix(n,"APT LEGACY","APT_LEGACY","APT-LEGACY","APT 安培旧版"))return find(1,9);
            if(VehicleBinding.type(n)==VehicleBinding.APT)return MOTORS[0];
            if(prefix(n,"APT","安沛","安培"))return find(1,17);
            if(prefix(n,"YUANQU","远驱 FOC","远驱FOC"))return find(1,3);
            if(prefix(n,"FARDRIVER","FAR-DRIVER","远驱"))return find(1,1);
            if(prefix(n,"BLUESTONE","BST","蓝石"))return find(1,2);
            if(prefix(n,"LBMC","LINGBO","凌博"))return find(1,4);
            if(prefix(n,"DATAI","大泰"))return find(1,5);
            if(prefix(n,"SUNIU","速牛"))return find(1,6);
            if(prefix(n,"YANXIN","VITMC","雁鑫"))return find(1,7);
            if(prefix(n,"DUNEN","顿恩"))return find(1,10);
            if(prefix(n,"GEKOO","ZHIKE","智科"))return find(1,11);
            if(prefix(n,"JH","晶汇"))return find(1,12);
            if(prefix(n,"AUSI","玉铖"))return find(1,13);
            if(prefix(n,"JIAZHOU","DS11","DS15","甲胄"))return find(1,14);
            if(prefix(n,"XINDA","昕达"))return find(1,15);
            if(prefix(n,"HOBBYWING","好盈"))return find(1,16);
        }
        return null;
    }
    static EspModel find(int page,int id){
        if(id==-1)return HOTSPOT;
        for(EspModel m:list(page))if(m.id==id)return m;
        return list(page)[0];
    }
}
