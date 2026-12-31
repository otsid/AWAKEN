package local.roaddeck;

import java.util.UUID;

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
        new EspModel(8,"APT A8","兼容 F400 的 A8 状态帧。自动重连和日志请选 APT F400。"),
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
    static EspModel find(int page,int id){
        if(id==-1)return HOTSPOT;
        for(EspModel m:list(page))if(m.id==id)return m;
        return list(page)[0];
    }
}
