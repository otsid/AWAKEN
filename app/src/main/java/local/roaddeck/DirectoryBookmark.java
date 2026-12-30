package local.roaddeck;
import java.util.ArrayList;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Store only one-way fingerprints and scroll coordinates, never playback extras or titles. */
final class DirectoryBookmark {
    private static final int LIMIT=20;
    static final class Level {
        final String key;
        int first,offset;
        String anchor="-";
        Level(String key){this.key=key;}
    }
    private final ArrayList<Level> levels=new ArrayList<>();
    static String fingerprint(String id){
        if(id==null)return "-";
        try{
            byte[] bytes=MessageDigest.getInstance("SHA-256").digest(id.getBytes(StandardCharsets.UTF_8));
            char[] hex="0123456789abcdef".toCharArray(),out=new char[32];
            for(int i=0;i<16;i++){out[i*2]=hex[(bytes[i]>>>4)&15];out[i*2+1]=hex[bytes[i]&15];}
            return new String(out);
        }catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    static DirectoryBookmark read(String encoded){
        DirectoryBookmark result=new DirectoryBookmark();
        if(encoded==null||encoded.length()>4096||encoded.isEmpty())return result;
        try{
            for(String row:encoded.split(";")){
                String[] values=row.split(",",-1);
                if(result.levels.size()>=LIMIT||values.length!=4||!values[0].matches("[0-9a-f]{32}")||
                   !values[3].matches("-|[0-9a-f]{32}"))return new DirectoryBookmark();
                Level level=new Level(values[0]);
                level.first=Integer.parseInt(values[1]);level.offset=Integer.parseInt(values[2]);level.anchor=values[3];
                if(level.first<0||level.first>1000000||level.offset>0||level.offset< -4096)return new DirectoryBookmark();
                result.levels.add(level);
            }
        }catch(NumberFormatException bad){return new DirectoryBookmark();}
        return result;
    }
    String encode(){
        StringBuilder out=new StringBuilder();
        for(Level l:levels)out.append(l.key).append(',').append(l.first).append(',').append(l.offset).append(',').append(l.anchor).append(';');
        return out.toString();
    }
    void trim(int size){while(levels.size()>size)levels.remove(levels.size()-1);}
    Level enter(int depth,String id){
        String key=fingerprint(id);
        if(depth<levels.size()&&!levels.get(depth).key.equals(key))trim(depth);
        if(depth==levels.size())levels.add(new Level(key));
        return levels.get(depth);
    }
    String next(int depth){return depth<levels.size()?levels.get(depth).key:null;}
    void save(int depth,int first,int offset,String id){
        if(depth<0||depth>=levels.size()||first<0)return;
        Level level=levels.get(depth);level.first=first;
        level.offset=Math.max(-4096,Math.min(0,offset));level.anchor=fingerprint(id);
    }
    static int row(int first,int count,int columns){
        int col=Math.max(1,columns);
        return Math.max(0,Math.min(first,count-1))/col*col;
    }
}
