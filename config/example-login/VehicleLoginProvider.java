package local.roaddeck;

import org.json.JSONObject;

/** Builds without the local account module keep encrypted JSON import and vehicle sync. */
final class VehicleLoginProvider implements VehicleLogin.Provider {
    public boolean available(){return false;}
    public void sendCode(String phone){throw new UnsupportedOperationException();}
    public JSONObject authenticate(String brand,String account,String proof,boolean sms){
        throw new UnsupportedOperationException();
    }
}
