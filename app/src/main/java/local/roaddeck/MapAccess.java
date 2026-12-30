package local.roaddeck;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** A bundled value is never a grant. The user can revoke one without editing the APK. */
final class MapAccess {
    static final String ASSET="awaken/amap-android.key";
    enum Source { OFF, PERSONAL, BUNDLED }
    static Source source(boolean consent,boolean personal,boolean optedIn,boolean supplied){
        if(!consent)return Source.OFF;
        if(personal)return Source.PERSONAL;
        return optedIn&&supplied?Source.BUNDLED:Source.OFF;
    }
    static boolean valid(String value){return value!=null&&value.matches("[A-Za-z0-9]{32}");}
    static String read(InputStream input)throws IOException{
        byte[] bytes=new byte[32];
        for(int i=0;i<bytes.length;i++){
            int b=input.read();
            if(b<0)return null;
            bytes[i]=(byte)b;
        }
        if(input.read()!=-1)return null;
        String value=new String(bytes,StandardCharsets.US_ASCII);
        return valid(value)?value:null;
    }
}
