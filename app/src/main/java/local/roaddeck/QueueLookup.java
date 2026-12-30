package local.roaddeck;

import android.content.ComponentName;
import android.media.MediaDescription;
import android.media.browse.MediaBrowser;
import android.media.browse.MediaBrowser.MediaItem;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Bundle;
import java.util.*;
import java.util.function.BooleanSupplier;

/** A user tap may resolve one queue entry against the same player's public
 * catalogue. No remote search, UI automation, positional queue IDs or media keys. */
final class QueueLookup {
    private final Main a;
    private MediaBrowser browser;
    private MediaController catalog;
    private BooleanSupplier valid;
    private Runnable timeout;
    private int generation,step;
    private boolean issued;
    private QueueRoute.AudioPolicy selectionPolicy=QueueRoute.AudioPolicy.BLOCKED;
    private final Set<String> seen=new HashSet<>();
    private final ArrayDeque<String> folders=new ArrayDeque<>();
    private String targetId,targetKey;
    private DirectoryBookmark bookmark;
    private boolean ambiguous;
    QueueLookup(Main a){this.a=a;}
    static String key(MediaDescription d){return QueueMatch.key(d.getTitle(),d.getSubtitle());}
    void close(){
        generation++;step++;
        if(timeout!=null)a.timer.removeCallbacks(timeout);
        timeout=null;folders.clear();seen.clear();catalog=null;valid=null;bookmark=null;
        targetKey=targetId=null;issued=false;
        MediaBrowser old=browser;browser=null;
        if(old!=null)try{old.disconnect();}catch(RuntimeException ignored){}
    }
    private boolean alive(int token){
        if(token!=generation||browser==null)return false;
        if(!a.visible||a.screen!=2||!selectionPolicy.canResolve(a.hub.playbackPolicy())||a.isFinishing()||a.isDestroyed()||valid==null||!valid.getAsBoolean()){
            close();return false;
        }
        return true;
    }
    private void error(int token,String message){
        if(token!=generation)return;
        close();if(a.visible&&a.screen==2)a.tell(message);
    }
    private void deadline(int token,long delay,Runnable action){
        if(timeout!=null)a.timer.removeCallbacks(timeout);
        timeout=()->{if(alive(token))action.run();};a.timer.postDelayed(timeout,delay);
    }
    void start(ComponentName service,MediaSession.QueueItem requested,QueueRoute.AudioPolicy policy,BooleanSupplier allowed){
        close();
        selectionPolicy=policy;
        if(service==null||!QueueMatch.NET.equals(service.getPackageName())){a.tell("网易云车载目录不可用");return;}
        int token=generation;valid=allowed;ambiguous=false;
        targetId=requested.getDescription().getMediaId();targetKey=key(requested.getDescription());
        bookmark=DirectoryBookmark.read(a.prefs.getString("directory.v1."+service.flattenToShortString(),""));
        try{
            browser=new MediaBrowser(a,service,new MediaBrowser.ConnectionCallback(){
                @Override public void onConnectionFailed(){error(token,"网易云未接受目录连接");}
                @Override public void onConnectionSuspended(){error(token,"车载连接已断开");}
                @Override public void onConnected(){
                    if(!alive(token))return;
                    try{
                        catalog=new MediaController(a,browser.getSessionToken());
                        if(!QueueMatch.NET.equals(catalog.getPackageName())){error(token,"播放来源不一致");return;}
                        folders.add(browser.getRoot());
                        if(!QueueMatch.usable(targetId)){next(token);return;}
                        int attempt=++step;
                        deadline(token,900,()->next(token));
                        browser.getItem(targetId,new MediaBrowser.ItemCallback(){
                            @Override public void onItemLoaded(MediaItem entry){
                                if(attempt!=step||!alive(token))return;
                                if(entry!=null&&entry.isPlayable()&&targetId.equals(entry.getMediaId())&&score(entry)==2)play(token,entry);
                                else next(token);
                            }
                            @Override public void onError(String key){if(attempt==step&&alive(token))next(token);}
                        });
                    }catch(RuntimeException unavailable){if(!folders.isEmpty())next(token);else error(token,"车载目录暂不可用");}
                }
            },null);
            deadline(token,5500,()->error(token,"连接网易云超时"));
            browser.connect();
        }catch(RuntimeException e){error(token,"无法连接网易云车载服务");}
    }
    private int score(MediaItem item){
        return QueueMatch.score(targetId,item.getMediaId(),targetKey,key(item.getDescription()));
    }
    private void next(int token){
        if(!alive(token)||issued)return;
        int attempt=++step;
        if(folders.isEmpty()||seen.size()>=8){
            error(token,ambiguous?"同名歌曲不止一首，请从车载目录选择":"车载目录中未匹配到这首歌，可先浏览对应歌单再试");return;
        }
        String id=folders.removeFirst();seen.add(id);
        try{
            MediaBrowser.SubscriptionCallback callback=new MediaBrowser.SubscriptionCallback(){
                @Override public void onError(String parent){onChildrenLoaded(parent,Collections.emptyList());}
                @Override public void onChildrenLoaded(String parent,List<MediaItem> items){
                    if(attempt!=step||!alive(token)||!id.equals(parent))return;
                    try{browser.unsubscribe(id,this);}catch(RuntimeException ignored){}
                    QueueMatch.Best best=new QueueMatch.Best();
                    if(items!=null)for(int i=0;i<items.size();i++){
                        MediaItem child=items.get(i);
                        if(child==null||!QueueMatch.usable(child.getMediaId()))continue;
                        if(child.isPlayable()&&!child.isBrowsable())best.add(i,score(child));
                        if(!child.isBrowsable()||seen.contains(child.getMediaId())||folders.contains(child.getMediaId()))continue;
                        int type=QueueMatch.folder(child.getDescription().getTitle());
                        if(type==0&&bookmark.next(1)==null)continue;
                        boolean last=false;
                        if(bookmark.next(1)!=null){
                            String digest=DirectoryBookmark.fingerprint(child.getMediaId());
                            for(int n=1;n<20&&bookmark.next(n)!=null;n++)
                                if(digest.equals(bookmark.next(n))){last=true;break;}
                        }
                        if(type==4||last)folders.addFirst(child.getMediaId());
                        else if(type>0)folders.addLast(child.getMediaId());
                    }
                    if(best.index>=0){play(token,items.get(best.index));return;}
                    if(best.rank>0)ambiguous=true;
                    next(token);
                }
            };
            deadline(token,2600,()->{
                try{browser.unsubscribe(id,callback);}catch(RuntimeException ignored){}
                next(token);
            });
            browser.subscribe(id,callback);
        }catch(RuntimeException failure){error(token,"目录读取失败，请刷新后再试");}
    }
    private void play(int token,MediaItem item){
        if(!alive(token)||issued)return;
        if(!a.hasWindowFocus()){error(token,"已离开播放器，取消点歌");return;}
        step++;issued=true;
        if(timeout!=null)a.timer.removeCallbacks(timeout);
        try{
            MediaDescription description=item.getDescription();
            Bundle extras=description.getExtras()==null?null:new Bundle(description.getExtras());
            PlaybackState st=catalog.getPlaybackState();
            String uri=QueueRoute.providerUri(QueueMatch.NET,description.getMediaUri()==null?null:description.getMediaUri().toString(),item.getMediaId());
            long actions=st==null?0:st.getActions();
            if(uri!=null&&(actions&PlaybackState.ACTION_PLAY_FROM_MEDIA_ID)==0&&(actions&PlaybackState.ACTION_PLAY_FROM_URI)!=0)
                catalog.getTransportControls().playFromUri(android.net.Uri.parse(uri),extras);
            else catalog.getTransportControls().playFromMediaId(item.getMediaId(),extras);
            if(selectionPolicy.automatic())verify(token,item,0,false);
            else {close();a.tell("已发送点歌请求");}
        }catch(RuntimeException failure){error(token,"网易云未接受点歌请求");}
    }
    private void verify(int token,MediaItem item,int count,boolean resumed){
        deadline(token,count==0?350:700,()->{
            try{
                MediaController live=a.sound.activeForQueue();
                boolean done=false;
                for(MediaController c:new MediaController[]{live,catalog}){
                    if(c==null||!QueueMatch.NET.equals(c.getPackageName()))continue;
                    android.media.MediaMetadata metadata=c.getMetadata();
                    if(metadata==null)continue;
                    MediaDescription now=metadata.getDescription();PlaybackState state=c.getPlaybackState();
                    int identity=QueueMatch.score(item.getMediaId(),now.getMediaId(),key(item.getDescription()),key(now));
                    if(identity==0||state==null)continue;
                    if(state.getState()==PlaybackState.STATE_PLAYING){a.sound.update();close();return;}
                    if(c==live&&!resumed&&count>=1&&count<=3&&identity==2&&state.getState()==PlaybackState.STATE_PAUSED
                        &&(state.getActions()&PlaybackState.ACTION_PLAY)!=0&&a.hasWindowFocus()){
                        c.getTransportControls().play();done=true;
                    }
                }
                if(count>=9)error(token,"网易云没有确认播放目标歌曲");
                else verify(token,item,count+1,resumed||done);
            }catch(RuntimeException e){error(token,"播放会话已变化");}
        });
    }
}
