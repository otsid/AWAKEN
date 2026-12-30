package local.roaddeck;

/** Validate form input before touching encrypted storage. Never include values in errors. */
final class VehicleInput {
    static String vin(String raw){
        String s=raw==null?"":raw.trim();
        return s.matches("[A-Za-z0-9]{10,20}")?s.toUpperCase(java.util.Locale.ROOT):"";
    }

    static String access(String raw){
        String s=raw==null?"":raw.trim();
        if(s.regionMatches(true,0,"Bearer ",0,7))s=s.substring(7).trim();
        return valid(s,8192)&&!"Bearer".equalsIgnoreCase(s)?s:"";
    }

    static boolean valid(String value,int max){
        return value!=null&&!value.isEmpty()&&value.length()<=max
                &&!"null".equalsIgnoreCase(value)&&value.matches("[!-~]+");
    }
}
