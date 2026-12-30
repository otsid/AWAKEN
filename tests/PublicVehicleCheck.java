package local.roaddeck;

/** Report the actual staged adapter capabilities, without loading account data or making requests. */
public final class PublicVehicleCheck {
    public static void main(String[] args){
        if(!"AWAKEN".equals(AppEdition.PUBLIC.label))throw new AssertionError("Wrong product name");
        boolean login=VehicleServices.login().available();
        boolean battery=VehicleCenter.CLOUD_BATTERY, tire=VehicleCenter.CLOUD_TIRE;
        boolean mobile=args.length==2&&Boolean.parseBoolean(args[1]);
        if(args.length!=2||mobile&&Boolean.parseBoolean(args[0])||
                (Boolean.parseBoolean(args[0])||mobile)!=(login||VehicleServices.BATTERY||VehicleServices.TIRE))
            throw new AssertionError("Public vehicle service selection mismatch");
        if(!mobile&&!Boolean.parseBoolean(args[0])&&(!VehicleCenter.USER_KEYS||!battery||!tire||login))
            throw new AssertionError("Missing owner-configured cloud or unexpected direct login");
        if(VehicleCenter.USER_KEYS&&(VehicleServices.BATTERY||VehicleServices.TIRE))
            throw new AssertionError("Unexpected second source of authorization");
        if(mobile){
            if(!login||VehicleCenter.USER_KEYS||!battery||!tire||
                    RoadDeckLocal.BATTERY_SECRET.isEmpty()||RoadDeckLocal.TIRE_SECRET.isEmpty())
                throw new AssertionError("Missing approved mobile service");
        }else if(!RoadDeckLocal.BATTERY_SECRET.isEmpty()||!RoadDeckLocal.TIRE_SECRET.isEmpty())
            throw new AssertionError("Private vehicle settings detected");
        System.out.println("login="+login+" battery="+battery+" tire="+tire+" userKeys="+VehicleCenter.USER_KEYS);
    }
}
