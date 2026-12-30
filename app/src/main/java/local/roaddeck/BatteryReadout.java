package local.roaddeck;

import java.util.Locale;

/** One source supplies the entire dashboard row. A missing field never comes from another bike. */
final class BatteryReadout {
    static final BatteryReadout EMPTY=new BatteryReadout(-1,null,"—",0);
    final int percent;
    final boolean cloud;
    final long time;
    final String middleLabel,lastLabel,middle,last,middleUnit,lastUnit;
    final AntStatus live;

    BatteryReadout(int soc,Double km,String charging,long at){
        live=null;cloud=true;time=at;
        percent=soc>=0&&soc<=100?soc:-1;
        middleLabel="续航";lastLabel="充电状态";
        middle=km==null||!Double.isFinite(km)||km<0?"—":
                String.format(Locale.ROOT,km%1==0?"%.0f":"%.1f",km);
        middleUnit="—".equals(middle)?"":"km";
        last="未充电".equals(charging)||"充电中".equals(charging)||"已充满".equals(charging)?charging:"—";
        lastUnit="";
    }
    BatteryReadout(AntStatus ble){
        live=ble;cloud=false;time=ble.time;percent=ble.percent;
        middleLabel="电压";lastLabel=ble.powerLabel();
        middle=Double.isFinite(ble.volts)?String.format(Locale.ROOT,"%.1f",ble.volts):"—";
        middleUnit="V";last=ble.powerNumber(true);lastUnit=ble.kilowatts()?"kW":"W";
    }
    static String charging(Integer state){
        return state==null?"—":state==1?"充电中":state==2?"已充满":state==0?"未充电":"—";
    }
    static BatteryReadout choose(BatteryReadout ble,BatteryReadout primary,long now){
        if(ble!=null&&ble.live!=null&&!ble.live.cloud&&ble.live.fresh(now))return ble;
        return primary!=null&&primary.cloud&&now>=primary.time&&now-primary.time<AntStatus.CLOUD_TTL?primary:EMPTY;
    }
    static boolean matches(String brand,String id,String otherBrand,String otherId){
        return brand.equals(otherBrand)&&!id.isEmpty()&&id.equalsIgnoreCase(otherId);
    }
}
