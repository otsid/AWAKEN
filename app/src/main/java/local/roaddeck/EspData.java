package local.roaddeck;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Protocol units match telemetry.c. Missing, expired and zero are distinct. */
final class EspData {
    static final int NONE=Integer.MIN_VALUE, SOC=0,MV=1,CURRENT=2,TEMP=3,DELTA=4,
        RPM=5,SPEED=6,GEAR=7,POWER=8,MOTOR=9,THROTTLE=10,FAULT=11;
    // Internal marker from an identified F400 live page only. Never accepted from HTTP.
    private static final int REVERSE=256;
    private static final int[] LOW={0,1,-300000,-60,0,0,0,1,-500000,-60,0,0};
    private static final int[] HIGH={100,650000,300000,250,6000,65535,4000,254,500000,250,100,65535};
    private final int[] values=new int[12];
    private final long[] stamps=new long[12];
    final int ttl;
    EspData(int lifetime){ttl=lifetime;clear();}
    void clear(){Arrays.fill(values,NONE);}
    // A zero reading is still live. Suniu F0 and F1 never contain these fields.
    static boolean suniuRealtime(int[] incoming){
        return incoming!=null&&incoming.length==LOW.length&&
            ((incoming[CURRENT]>=LOW[CURRENT]&&incoming[CURRENT]<=HIGH[CURRENT])||
             (incoming[RPM]>=LOW[RPM]&&incoming[RPM]<=HIGH[RPM]));
    }
    boolean mergeController(int id,int[] incoming,long now){
        if(incoming==null||incoming.length!=values.length)return false;
        // A complete status page supersedes its last gear even if invalid. FarDriver,
        // YuanQu, Suniu and Hobbywing send separate pages with independent lifetimes.
        if(id==4||id==8||id==9||id==11||id==14||id==17||id==18)values[GEAR]=NONE;
        // A new live page supersedes the speed from the previous page, including
        // invalid / absent values. Separate gear and parameter pages do not.
        if(WheelSpeed.hasDeviceSpeed(id)&&(incoming[RPM]!=NONE||id==6&&suniuRealtime(incoming))){
            values[SPEED]=NONE;
            values[RPM]=NONE;
        }
        return merge(incoming,now,id==8||id==17);
    }
    boolean merge(int[] incoming,long now){return merge(incoming,now,false);}
    private boolean merge(int[] incoming,long now,boolean apt){
        boolean any=false;
        if(incoming==null||incoming.length!=values.length)return false;
        for(int i=0;i<values.length;i++){
            int v=incoming[i];
            if(v==NONE)continue;
            boolean reverse=apt&&i==GEAR&&v==REVERSE;
            if(!reverse&&(v<LOW[i]||v>HIGH[i])){values[i]=NONE;continue;}
            values[i]=v;stamps[i]=now;any=true;
        }
        return any;
    }
    long stamp(int i){return values[i]==NONE?0:stamps[i];}
    // A gear/fault page or an acknowledgement cannot verify a newly chosen device.
    boolean verifies(int id,long now){
        if(id==6)return get(CURRENT,now)!=NONE||get(RPM,now)!=NONE;
        if(id>=101)return get(SOC,now)!=NONE||get(MV,now)!=NONE;
        return id>0&&(get(RPM,now)!=NONE||get(MV,now)!=NONE||get(CURRENT,now)!=NONE||
            get(POWER,now)!=NONE||get(SPEED,now)!=NONE);
    }
    int get(int i,long now){
        long age=now-stamps[i];
        return age>=0&&age<ttl?values[i]:NONE;
    }
    DriveMode gear(long now){
        int n=get(GEAR,now);
        return n==REVERSE?DriveMode.R:DriveMode.level(n);
    }
    String text(int i,long now){
        int n=get(i,now);
        if(n==NONE)return "—";
        switch(i){
            case GEAR:return gear(now).name();
            case SOC: case THROTTLE:return n+"%";
            case TEMP: case MOTOR:return n+" °C";
            case CURRENT:return String.format(Locale.ROOT,"%.1f A",n/100.0);
            case MV:return String.format(Locale.ROOT,"%.2f V",n/1000.0);
            case SPEED:return String.format(Locale.ROOT,"%.1f km/h",n/10.0);
            case DELTA:return n+" mV";
            case POWER:return n+" W";
            case RPM:return n+" rpm";
            default:return Integer.toString(n);
        }
    }
    private static int number(Object n){
        if(!(n instanceof Number))return NONE;
        double d=((Number)n).doubleValue();
        return d==(int)d&&Math.abs(d)<10000000?(int)d:NONE;
    }
    static final class Snapshot {
        final int[] board=new int[12],motor=new int[12];
        final boolean batteryOnline,controllerOnline;
        final String gps;
        Snapshot(String json)throws JSONException{
            JSONObject j=new JSONObject(json);
            if(!(j.opt("version") instanceof String)||!(j.opt("gps_fix") instanceof Boolean)
                ||!(j.opt("controller_online") instanceof Boolean)||
                !("online".equals(j.opt("bms"))||"offline".equals(j.opt("bms"))))
                throw new JSONException("Unexpected status");
            batteryOnline="online".equals(j.opt("bms"));
            controllerOnline=Boolean.TRUE.equals(j.opt("controller_online"));
            Arrays.fill(board,NONE);Arrays.fill(motor,NONE);
            if(batteryOnline){
                board[SOC]=number(j.opt("soc_percent"));
                board[MV]=number(j.opt("pack_voltage_mv"));
                int amps=number(j.opt("current_deci_amps"));
                if(amps!=NONE)board[CURRENT]=amps*10;
                board[DELTA]=number(j.opt("delta_cell_voltage_mv"));
                JSONArray temperatures=j.optJSONArray("bms_temperatures_c");
                if(temperatures!=null)for(int i=0;i<Math.min(6,temperatures.length());i++){
                    int t=number(temperatures.opt(i));
                    if(t>=LOW[TEMP]&&t<=HIGH[TEMP])board[TEMP]=Math.max(t,board[TEMP]);
                }
            }
            String unit=j.optString("speed_unit","");
            boolean mph="mph".equals(unit),known=mph||"km/h".equals(unit);
            if(controllerOnline){
                motor[RPM]=number(j.opt("controller_rpm"));
                if(!j.has("controller_gear_valid")||Boolean.TRUE.equals(j.opt("controller_gear_valid")))
                    motor[GEAR]=number(j.opt("controller_gear"));
                motor[POWER]=number(j.opt("controller_power_w"));
                motor[TEMP]=number(j.opt("controller_temp_c"));
                motor[MOTOR]=number(j.opt("motor_temp_c"));
                int speed=number(j.opt("controller_speed_deci_units"));
                if(known&&speed>=0)motor[SPEED]=mph?(int)Math.round(speed*1.609344):speed;
            }
            String status=j.getBoolean("gps_fix")?"GPS 已定位":"GPS 未定位";
            if(Boolean.TRUE.equals(j.opt("gps_satellite_info_valid"))){
                int used=number(j.opt("gps_satellites_used")),seen=number(j.opt("gps_satellites_visible"));
                if(used>=0&&seen>=used&&seen<=255)status+=" · 卫星 "+used+"/"+seen;
            }
            String speed=j.optString("speed","");
            if(known&&speed.matches("[0-9]{1,3}(\\.[0-9])?")&&Double.parseDouble(speed)*(mph?1.609344:1)<=400)
                status+=" · 仪表 "+speed+" "+unit;
            gps=status;
        }
    }
    // Fixed-size ESP-IDF httpd_resp_send response. Refuse redirects and ambiguous lengths.
    static Snapshot read(InputStream in)throws Exception{
        ByteArrayOutputStream head=new ByteArrayOutputStream();
        int tail=0;
        do{
            int c=in.read();
            if(c<0||head.size()>=4096)throw new IOException();
            head.write(c);tail=tail<<8|c;
        }while(tail!=0x0d0a0d0a);
        String[] lines=head.toString("US-ASCII").split("\r\n");
        if(!lines[0].matches("HTTP/1\\.[01] 200( .*)?"))throw new IOException();
        int length=-1;
        boolean json=false;
        for(int i=1;i<lines.length;i++){
            String key=lines[i].toLowerCase(Locale.ROOT);
            if(key.startsWith("transfer-encoding:"))throw new IOException();
            if(key.startsWith("content-length:")){
                if(length!=-1)throw new IOException();
                length=Integer.parseInt(key.substring(15).trim());
                if(length<2||length>16384)throw new IOException();
            }
            if(key.startsWith("content-type:"))json=key.substring(13).trim().split(";")[0].equals("application/json");
        }
        if(!json||length<2)throw new IOException();
        byte[] bytes=new byte[length];
        new DataInputStream(in).readFully(bytes);
        return new Snapshot(new String(bytes,StandardCharsets.UTF_8));
    }
}
