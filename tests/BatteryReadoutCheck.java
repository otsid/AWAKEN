package local.roaddeck;

final class BatteryReadoutCheck {
    public static void main(String[] args){
        BatteryReadout[] clouds={
            new BatteryReadout(88,56.0,BatteryReadout.charging(1),1000),
            new BatteryReadout(0,0.0,"已充满",1100),
            new BatteryReadout(74,67.7,"未充电",1200)
        };
        BatteryReadout ble=new BatteryReadout(AntStatus.decode(AntStatusCheck.test(3,10),1600));
        for(BatteryReadout primary:clouds){
            assert BatteryReadout.choose(null,primary,1500)==primary;
            assert primary.middleLabel.equals("续航")&&primary.lastLabel.equals("充电状态");
            assert primary.middleUnit.equals("km")&&primary.lastUnit.isEmpty();
            assert BatteryReadout.choose(ble,primary,1601)==ble;
            assert ble.percent==72&&ble.middleLabel.equals("电压")&&ble.middle.equals("72.0");
            assert ble.lastLabel.equals("功率")&&ble.last.equals("+72")&&ble.lastUnit.equals("W");
            assert BatteryReadout.choose(null,primary,2000)==primary;
            assert BatteryReadout.choose(ble,primary,1600+AntStatus.TTL)==primary;
            assert BatteryReadout.choose(null,primary,primary.time+AntStatus.CLOUD_TTL)==BatteryReadout.EMPTY;
            assert BatteryReadout.choose(null,primary,primary.time-1)==BatteryReadout.EMPTY;
        }
        assert clouds[0].middle.equals("56")&&clouds[0].last.equals("充电中");
        assert clouds[1].percent==0&&clouds[1].middle.equals("0");
        assert clouds[2].middle.equals("67.7")&&clouds[2].last.equals("未充电");
        assert BatteryReadout.EMPTY.middle.equals("—")&&BatteryReadout.EMPTY.last.equals("—");
        assert BatteryReadout.charging(2).equals("已充满")&&BatteryReadout.charging(null).equals("—");
        assert BatteryReadout.matches("niu","TEST-1","niu","test-1");
        assert !BatteryReadout.matches("niu","TEST-1","ninebot","TEST-1");
        assert !BatteryReadout.matches("niu","AAA1234","niu","BBB1234");
        assert !BatteryReadout.matches("niu","","niu","");
        System.out.println("Battery display: three cloud sources, BLE takeover, expiry and vehicle identity passed");
    }
}
