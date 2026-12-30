package local.roaddeck;

public final class VehicleInputCheck {
    public static void main(String[] args){
        assert VehicleInput.vin(" testvin123 ").equals("TESTVIN123");
        assert VehicleInput.vin("12345678901234567890").length()==20;
        for(String bad:new String[]{null,"","short","123456789012345678901","ABCDEF 123","ABCD/12345","123456789ß"})
            assert VehicleInput.vin(bad).isEmpty();
        assert VehicleInput.access(" beARer mock-value.123 ").equals("mock-value.123");
        assert VehicleInput.access("Sample+_/-=").equals("Sample+_/-=");
        for(String bad:new String[]{null,"","null","Bearer ","Bearer null","Bearer BEARER","A B","A\r\nB","中文"})
            assert VehicleInput.access(bad).isEmpty();
        for(int size:new int[]{128,256,8192}){
            String max=new String(new char[size]).replace('\0','a');
            assert VehicleInput.valid(max,size);
            assert !VehicleInput.valid(max+"a",size);
        }
        System.out.println("Vehicle form validation passed");
    }
}
