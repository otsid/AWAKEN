package local.roaddeck;

import java.util.regex.Pattern;

/** Only stable, three-component releases in the dedicated public repository. */
final class ReleasePolicy {
    static final String REPO="otsid/AWAKEN";
    static final String API="https://api.github.com/repos/"+REPO+"/releases/latest";
    static final String SITE="https://github.com/"+REPO+"/releases";
    private static final Pattern VERSION=Pattern.compile("(?:0|[1-9][0-9]{0,5})(?:[.](?:0|[1-9][0-9]{0,5})){2}");
    static boolean valid(String version){return version!=null&&VERSION.matcher(version).matches();}
    static boolean newer(String installed,String candidate){
        if(!valid(installed)||!valid(candidate))return false;
        String[] from=installed.split("[.]"),to=candidate.split("[.]");
        for(int i=0;i<3;i++){
            int diff=Integer.parseInt(to[i])-Integer.parseInt(from[i]);
            if(diff!=0)return diff>0;
        }
        return false;
    }
    static String file(String version){return "AWAKEN-"+version+".apk";}
    static String download(String version){
        if(!valid(version))throw new IllegalArgumentException("version");
        return SITE+"/download/v"+version+"/"+file(version);
    }
    static boolean accepts(String version,String name,String url){
        return valid(version)&&file(version).equals(name)&&download(version).equals(url);
    }
}
