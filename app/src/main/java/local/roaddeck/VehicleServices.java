package local.roaddeck;

/** Default wiring for local builds. The public build can substitute its own reviewed adapter. */
final class VehicleServices {
    static final boolean BATTERY=!RoadDeckLocal.BATTERY_SECRET.isEmpty();
    static final boolean TIRE=!RoadDeckLocal.TIRE_SECRET.isEmpty();

    static VehicleLogin.Provider login(){return new VehicleLoginProvider();}

    static ZeehoAccount.Fleet vehicles(String access,String expectedOwner){
        ZeehoCloud.Reply reply=ZeehoCloud.vehicles(access,BATTERY?RoadDeckLocal.BATTERY_SECRET:RoadDeckLocal.TIRE_SECRET);
        return ZeehoAccount.verify(reply,expectedOwner);
    }

    static ZeehoBatteryClient.Reading battery(String token,String vin,boolean includeRides){
        return ZeehoBatteryClient.fetch(token,vin,includeRides);
    }
    static ZeehoTireClient.Result tires(String token,String vin,String sensor){
        return ZeehoTireClient.fetch(token,vin,sensor);
    }
}
