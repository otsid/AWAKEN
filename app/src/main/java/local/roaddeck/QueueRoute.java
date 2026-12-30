package local.roaddeck;

import java.util.regex.Pattern;

/** Do not substitute a row index, queue number or a song title for a provider URI. */
final class QueueRoute {
    static final int NONE=0, CURRENT=1, QUEUE=2, ID=3, URI=4, PREV=5, NEXT=6;
    enum AudioPolicy {
        NORMAL, MANUAL_ONLY, BLOCKED;
        boolean manual(){return this!=BLOCKED;}
        boolean automatic(){return this==NORMAL;}
        // An asynchronous catalogue lookup still belongs to the original tap.
        // Do not carry a selection across a change of call state.
        boolean canResolve(AudioPolicy current){return manual()&&current==this;}
        boolean canAdvance(int distance){return automatic()||manual()&&distance==1;}
    }
    private static final Pattern SPOTIFY=Pattern.compile("spotify:(track|episode):[A-Za-z0-9]{22}");
    private static final Pattern LINK=Pattern.compile("https://open[.]spotify[.]com/(track|episode)/([A-Za-z0-9]{22})(?:[?][^#]*)?");
    static String track(String value){
        if(value==null||value.length()>1024)return null;
        if(SPOTIFY.matcher(value).matches())return value;
        java.util.regex.Matcher link=LINK.matcher(value);
        return link.matches()?"spotify:"+link.group(1)+":"+link.group(2):null;
    }
    static String spotifyUri(String uri,String mediaId){
        String direct=track(uri),id=track(mediaId);
        if(direct!=null&&id!=null&&!direct.equals(id))return null;
        return direct!=null?direct:id;
    }
    // Only send a published media URI back to the same media session.
    static String providerUri(String pkg,String published,String mediaId){
        if(pkg==null||pkg.isEmpty())return null;
        if(pkg.equals("com.spotify.music")){
            String result=spotifyUri(published,mediaId);
            if(result!=null)return result;
            if(track(published)!=null||track(mediaId)!=null)return null;
        }
        if(published==null||published.isEmpty()||published.length()>4096||published.indexOf('\\')>=0)return null;
        try{
            java.net.URI u=new java.net.URI(published);
            if(!u.isAbsolute()||u.getRawUserInfo()!=null||u.getRawSchemeSpecificPart().isEmpty())return null;
            String scheme=u.getScheme().toLowerCase(java.util.Locale.ROOT);
            if("https".equals(scheme))return u.getHost()!=null&&!u.getHost().isEmpty()?published:null;
            if("content".equals(scheme)){
                String auth=u.getRawAuthority();
                return auth!=null&&(auth.equals(pkg)||auth.startsWith(pkg+"."))?published:null;
            }
            switch(scheme){
                case "javascript":case "data":case "file":case "intent":case "android-app":
                case "android.resource":case "http":case "about":case "tel":case "sms":
                case "mailto":case "blob":case "ftp":case "market":case "geo":case "package":
                    return null;
                default:
                    if(u.getRawAuthority()!=null&&u.getRawAuthority().contains("@"))return null;
                    return published;
            }
        }catch(java.net.URISyntaxException invalid){return null;}
    }
    static int pick(int index,int active,boolean byQueue,boolean byId,boolean byUri,
                    boolean previous,boolean next){
        if(index<0)return NONE;
        if(index==active)return CURRENT;
        if(byQueue)return QUEUE;
        if(byId)return ID;
        if(byUri)return URI;
        if(active>=0&&index==active+1&&next)return NEXT;
        if(active>=0&&index==active-1&&previous)return PREV;
        return NONE;
    }
    static String normalized(CharSequence value){
        return value==null?"":java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFKC)
            .trim().toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+"," ");
    }
    static String signature(CharSequence name,CharSequence artist){
        String t=normalized(name),a=normalized(artist);
        return t.isEmpty()||a.isEmpty()?"":t+"\\n"+a;
    }
    static boolean fallback(String requested,String before,String after,boolean unique,boolean conflict){
        return unique&&!conflict&&!requested.isEmpty()&&requested.equals(after)&&!requested.equals(before);
    }
    // A direct track command must never be replaced by a positional skip.
    // No scanning the queue with repeated next/previous events.
    static boolean resumeSelected(boolean exact,boolean paused,boolean canPlay,boolean alreadySent,
                                  boolean blocked,int attempt){
        return exact&&paused&&canPlay&&!alreadySent&&!blocked&&attempt>=1&&attempt<=3;
    }
    static boolean resumeIdentity(String wantedId,String actualId,String wantedUri,String actualUri,
                                  boolean queueConfirmed,boolean sameMetadata,boolean conflict){
        if(conflict)return false;
        if(wantedUri!=null&&actualUri!=null)return wantedUri.equals(actualUri);
        if(wantedId!=null&&!wantedId.isEmpty()&&actualId!=null&&!actualId.isEmpty())
            return wantedId.equals(actualId);
        return queueConfirmed&&sameMetadata;
    }
    static final int MAIN=1,BROWSE=2,SEARCH=4;
    static int buttons(boolean queue,boolean directory,boolean search,boolean allowed){
        int mask=(directory?BROWSE:0)|(search&&allowed?SEARCH:0);
        if(queue||!allowed||mask==0)mask|=MAIN;
        return mask;
    }
    static int directoryRoute(boolean playable,String mediaId,boolean byId,boolean byUri){
        if(!playable||mediaId==null||mediaId.trim().isEmpty())return NONE;
        if(!byId&&byUri)return URI;
        return ID;
    }
    static boolean directoryMatch(String wantedId,String actualId,String wantedUri,String actualUri,
                                  String wanted,String before,String after,boolean unique){
        if(wantedUri!=null&&actualUri!=null)return wantedUri.equals(actualUri);
        if(wantedId!=null&&!wantedId.isEmpty()&&wantedId.equals(actualId))return true;
        boolean conflict=wantedId!=null&&!wantedId.isEmpty()&&actualId!=null&&!actualId.isEmpty();
        return fallback(wanted,before,after,unique,conflict);
    }
    // Limit positional seeking to a short, verifiable path; never issue a burst.
    static final int ADVANCE=7;
    static boolean near(String pkg,int active,int target,boolean next){
        return "com.spotify.music".equals(pkg)&&next&&active>=0&&target>active&&target-active<=5;
    }
    static boolean segment(String[] expected,int offset,String[] live){
        if(offset<0||offset>=expected.length||live.length<expected.length-offset)return false;
        for(int i=offset;i<expected.length;i++){
            if(expected[i]==null||expected[i].isEmpty()||!expected[i].equals(live[i-offset]))return false;
            for(int j=offset;j<i;j++)if(expected[i].equals(expected[j]))return false;
        }
        return true;
    }
    private QueueRoute(){}
}
