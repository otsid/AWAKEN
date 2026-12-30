package local.roaddeck;

import java.util.LinkedHashSet;
import org.json.JSONArray;
import org.json.JSONObject;

/** Read-only verification. No account identifier, response body or token is retained in Fleet. */
final class ZeehoAccount {
    private static final String INVALID="车辆列表格式异常";
    private static final String OWNER="无法确认授权账号，请核对账号资料";
    private static final String EXPIRED="极核授权已失效，请更新令牌";
    interface Directory {
        Fleet vehicles(String access,String expectedOwner);
    }
    static final class Selection {
        final Fleet fleet;
        private final String access;
        private Selection(Fleet fleet,String access){this.fleet=fleet;this.access=access;}
        VehicleToken choose(int index)throws Exception{
            if(index<0||index>=fleet.size())throw new VehicleLogin.Rejected();
            return VehicleToken.zeeho(fleet.vehicle(index),access,"AUTO");
        }
    }

    // A login reply alone is never sufficient to create a saved vehicle.
    static Selection authenticate(VehicleLogin.ZeehoPhone provider,Directory directory,String phone,char[] proof)throws Exception{
        try{
            String code=new String(proof);
            if(!VehicleLogin.valid(VehicleToken.ZEEHO,phone,code,true))throw new VehicleLogin.Rejected();
            JSONObject result=provider.loginByPhone(phone,code);
            if(result==null)throw new VehicleLogin.Rejected();
            if("429".equals(result.optString("code")))throw new VehicleLogin.Throttled();
            if(!"10000".equals(result.optString("code")))throw new VehicleLogin.Rejected();
            JSONObject data=result.optJSONObject("data");
            if(data==null)throw new VehicleLogin.Rejected();
            JSONObject info=data.optJSONObject("tokenInfo");
            Object raw=info==null?null:info.opt("access_token");
            if(raw==null||raw==JSONObject.NULL)raw=data.opt("access_token");
            if(raw==null||raw==JSONObject.NULL)raw=data.opt("token");
            String access=raw instanceof String?VehicleInput.access((String)raw):"";
            if(access.isEmpty())throw new VehicleLogin.Rejected();
            String owner=ownerOf(result,data,info);
            if(owner==null)throw new VehicleLogin.Rejected();
            Fleet fleet=directory.vehicles(access,owner);
            if(fleet.error.isEmpty()&&!fleet.identified)fleet=new Fleet(OWNER);
            return new Selection(fleet,fleet.error.isEmpty()?access:"");
        }finally{java.util.Arrays.fill(proof,'\0');}
    }
    static final class Fleet {
        private final String[] vehicles;
        final String error;
        private final boolean identified;
        private Fleet(String error){this.error=error;vehicles=new String[0];identified=false;}
        private Fleet(boolean identified,String[] vehicles){this.identified=identified;this.vehicles=vehicles;error="";}
        String check(String vin){
            if(!error.isEmpty())return error;
            for(String id:vehicles)if(id.equals(vin))return "";
            return "车辆不在此账号的车辆列表中，请核对车架号";
        }
        int size(){return vehicles.length;}
        String vehicle(int index){return vehicles[index];}
    }

    static Fleet verify(ZeehoCloud.Reply reply,String expectedOwner){
        if(reply.auth)return new Fleet(EXPIRED);
        if(reply.json==null)return new Fleet(reply.error);
        return parse(reply.json,expectedOwner);
    }
    static Fleet parse(JSONObject result,String expectedOwner){
        if(result==null)return new Fleet(INVALID);
        String code=result.optString("code","");
        if(!"10000".equals(code)){
            if("401".equals(code)||ZeehoCloud.isAuthText(code+" "+result.optString("message","")))
                return new Fleet(EXPIRED);
            if("429".equals(code))return new Fleet("请求过于频繁，请稍后再试");
            return new Fleet("极核未授权读取车辆列表");
        }
        JSONArray rows=result.optJSONArray("data");
        if(rows==null||rows.length()>200)return new Fleet(INVALID);
        if(rows.length()==0)return new Fleet("此账号尚未绑定车辆");
        LinkedHashSet<String> vins=new LinkedHashSet<>();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row==null||!(row.opt("vinNo") instanceof String))return new Fleet(INVALID);
            String vin=VehicleInput.vin(row.optString("vinNo"));
            if(vin.isEmpty()||row.has("vin")&&!vin.equals(VehicleInput.vin(row.optString("vin"))))
                return new Fleet(INVALID);
            vins.add(vin);
        }
        // Vehicle owners can differ on shared vehicles. Only trust account-level fields.
        String owner=ownerOf(result);
        if(owner==null||expectedOwner!=null&&!expectedOwner.isEmpty()&&!expectedOwner.equals(owner))return new Fleet(OWNER);
        return new Fleet(!owner.isEmpty(),vins.toArray(new String[0]));
    }
    private static String ownerOf(JSONObject... layers){
        String owner="";
        for(JSONObject layer:layers)for(String field:new String[]{"uid","userId","userid"}){
            if(layer==null||layer.isNull(field))continue;
            Object raw=layer.opt(field);
            if(!(raw instanceof String||raw instanceof Integer||raw instanceof Long))return null;
            String id=raw.toString();
            if(!VehicleInput.valid(id,128)||"0".equals(id)||!owner.isEmpty()&&!owner.equals(id))
                return null;
            owner=id;
        }
        return owner;
    }
}
