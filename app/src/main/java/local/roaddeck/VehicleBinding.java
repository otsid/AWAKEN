package local.roaddeck;

import java.util.Locale;
import java.util.regex.Pattern;

/** Selection is temporary until a response from the chosen link passes its decoder.
 * Names only narrow discovery. A remembered device never falls back to a name. */
final class VehicleBinding {
    static final int ANT=0,APT=1,NONE=-1;
    private static final Pattern ADDRESS=Pattern.compile("(?:[A-F0-9]{2}:){5}[A-F0-9]{2}");
    private static final Pattern ANT_NAME=Pattern.compile(
        "(?:ANT@BLE[0-9]|ANT[ _-]*BMS|BMS[ _-]*ANT|蚂蚁(?:保护板|BMS)?|ANT[ _-]*[0-9])[A-Z0-9 _.:\\-]*|ANT");
    private static final Pattern APT_NAME=Pattern.compile(
        "APT(?:[ _-]*(?:NEO[ _-]*POLO|F400|[0-9]))[A-Z0-9 _.:\\-]*|APT");
    static String address(String value){
        if(value==null)return "";
        String id=value.trim().toUpperCase(Locale.ROOT).replace('-',':');
        if(!ADDRESS.matcher(id).matches()||id.equals("00:00:00:00:00:00")
                ||id.equals("FF:FF:FF:FF:FF:FF")||id.equals("02:00:00:00:00:00"))return "";
        return id;
    }
    static String clean(String name){
        return name==null?"":name.replaceAll("[\\p{Cc}\\p{Cf}]","").trim();
    }
    static int type(String name){
        String n=clean(name).toUpperCase(Locale.ROOT);
        if(ANT_NAME.matcher(n).matches())return ANT;
        if(APT_NAME.matcher(n).matches())return APT;
        return NONE;
    }
    private final int role;
    private String saved,trial="";
    private boolean automatic;
    private int failures;
    private boolean passive;
    private static final int[] DELAYS={3,6,12,24,30};
    VehicleBinding(int kind,String stored,boolean auto){
        role=kind;saved=address(stored);automatic=bound()&&auto;
    }
    boolean bound(){return !saved.isEmpty();}
    boolean automatic(){return automatic&&bound();}
    // Only an explicitly verified binding may wait indefinitely for a returning vehicle.
    int retrySeconds(){
        if(selected().isEmpty()||bound()&&!automatic()||!bound()&&failures>=3)return 0;
        int delay=DELAYS[failures];
        if(failures<DELAYS.length-1)failures++;
        // Some stacks never deliver autoConnect callbacks. Even at the delay
        // cap, alternate a low-duty wait with a bounded direct attempt.
        passive=automatic()&&failures>=2&&!passive;
        return delay;
    }
    void recovered(){failures=0;passive=false;}
    boolean passive(){return automatic()&&passive;}
    int connectTimeoutMs(){return passive()?45000:14000;}
    // An unverified selection is only queried on the controller page after the user picks it.
    boolean canPollApt(boolean enabled,boolean foreground,boolean controllerPage){
        return role==APT&&enabled&&foreground&&(bound()?automatic():controllerPage&&!trial.isEmpty());
    }
    String selected(){return bound()?saved:trial;}
    boolean matches(String id){return !selected().isEmpty()&&selected().equals(address(id));}
    boolean accepts(String id,String name,String exact,String other){
        String key=address(id);
        if(key.isEmpty()||key.equals(address(other)))return false;
        if(bound())return saved.equals(key);
        int kind=type(name);
        if(exact==null||exact.isEmpty())return kind==role;
        return (kind==NONE||kind==role)&&key.equals(address(exact));
    }
    boolean select(String id,String other){
        String key=address(id);
        if(key.isEmpty()||key.equals(address(other))||bound()&&!matches(key))return false;
        if(!bound())trial=key;
        return true;
    }
    boolean validate(String id,String other,boolean reply){
        if(!reply||bound()||!matches(id)||trial.equals(address(other)))return false;
        saved=trial;trial="";automatic=true;return true;
    }
    void auto(boolean enabled){automatic=bound()&&enabled;recovered();}
    void clear(){automatic=false;trial=saved="";recovered();}
}
