package local.roaddeck;


import android.content.*;
import android.content.pm.*;
import android.media.browse.MediaBrowser;
import android.media.browse.MediaBrowser.MediaItem;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.text.TextUtils;
import android.widget.*;
import java.util.*;

/** On-demand same-package MediaBrowser. Queue and library never share identifiers. */
final class PlayerDirectory {
    private final Main a;
    private final ArrayList<String> path=new ArrayList<>(),titles=new ArrayList<>();
    private MediaBrowser browser;
    private MediaController controller;
    private DirectorySheet dialog;
    private long generation,session;
    private String source;
    private Runnable timeout,playCheck;
    private long playback;
    private DirectoryBookmark mark;
    private String markKey;
    private List<MediaItem> shown;
    private boolean restoring;
    private void cancelPlay(){
        playback++;
        if(playCheck!=null)a.timer.removeCallbacks(playCheck);
        playCheck=null;
    }
    private void persist(){
        if(mark!=null&&markKey!=null)a.prefs.edit().putString(markKey,mark.encode()).apply();
    }
    private void capture(){
        if(dialog==null||shown==null||path.isEmpty()||mark==null)return;
        int row=dialog.first();
        if(row>=0&&row<shown.size()){
            mark.save(path.size()-1,row,dialog.offset(),shown.get(row).getMediaId());persist();
        }
    }
    private void home(){
        if(path.isEmpty())return;
        restoring=false;cancelPlay();shown=null;
        while(path.size()>1){path.remove(path.size()-1);titles.remove(titles.size()-1);}
        mark.trim(0);mark.enter(0,path.get(0));persist();parentPage();
    }
    PlayerDirectory(Main main){a=main;}
    ComponentName service(String pkg){
        if(!ShellPolicy.directoryAllowed(pkg))return null;
        Intent query=new Intent("android.media.browse.MediaBrowserService").setPackage(pkg);
        for(ResolveInfo ri:a.getPackageManager().queryIntentServices(query,0)){
            ServiceInfo s=ri.serviceInfo;
            if(s==null||!s.exported||!s.enabled||!pkg.equals(s.packageName))continue;
            if(s.permission!=null&&a.checkSelfPermission(s.permission)!=PackageManager.PERMISSION_GRANTED)continue;
            return new ComponentName(pkg,s.name);
        }
        return null;
    }
    boolean supported(String pkg){return service(pkg)!=null;}
    private boolean valid(long token){
        return token==generation&&a.visible&&a.screen==2&&!a.isFinishing()&&!a.isDestroyed();
    }
    private void dismiss(){
        if(dialog!=null){DirectorySheet old=dialog;dialog=null;old.dismiss();}
    }
    void close(){
        capture();cancelPlay();shown=null;mark=null;markKey=null;restoring=false;
        recent.clear();
        generation++;session++;
        if(timeout!=null)a.timer.removeCallbacks(timeout);
        dismiss();
        MediaBrowser old=browser;browser=null;controller=null;
        if(old!=null)try{old.disconnect();}catch(RuntimeException ignored){}
        path.clear();titles.clear();
    }
    private void waitFor(long token,String title){
        if(timeout!=null)a.timer.removeCallbacks(timeout);
        timeout=()->{if(valid(token))failed("连接超时，请确认播放器已启动");};
        a.timer.postDelayed(timeout,7500);
        dismiss();
        dialog=new DirectorySheet(a,title,false,this::close,this::close,null);
        dialog.message("正在读取车载目录…",true,null);dialog.show();
    }
    private void failed(String why){
        close();
        if(!a.visible||a.screen!=2||a.isFinishing())return;
        dialog=new DirectorySheet(a,"车载目录",false,this::close,this::close,null);
        dialog.message(why+"。仍可使用已连接的播放控制。",false,null);dialog.show();
    }
    void open(String pkg,String name){
        close();
        ComponentName target=service(pkg);
        if(target==null){failed("没有找到该应用的车载目录");return;}
        source=pkg;
        markKey="directory.v1."+target.flattenToShortString();
        mark=DirectoryBookmark.read(a.prefs.getString(markKey,""));
        restoring=true;
        long token=generation,owner=session;
        waitFor(token,name);
        try{
            browser=new MediaBrowser(a,target,new MediaBrowser.ConnectionCallback(){
                @Override public void onConnected(){
                    if(!valid(token))return;
                    try{
                        controller=new MediaController(a,browser.getSessionToken());
                        if(!source.equals(controller.getPackageName())){failed("播放器来源不匹配");return;}
                        path.add(browser.getRoot());titles.add(name+" · 车载目录");
                        mark.enter(0,browser.getRoot());load();
                    }catch(RuntimeException ex){failed("播放器未允许读取目录");}
                }
                @Override public void onConnectionFailed(){if(valid(token))failed("播放器未接受连接");}
                @Override public void onConnectionSuspended(){
                    if(browser!=null&&session==owner&&a.visible)failed("连接已中断");
                }
            },null);
            browser.connect();
        }catch(RuntimeException ex){failed("系统未能连接播放器");}
    }
    private static final class Snapshot {
        final long time=android.os.SystemClock.elapsedRealtime();
        final ArrayList<MediaItem> items;
        Snapshot(ArrayList<MediaItem> value){items=value;}
    }
    private final java.util.LinkedHashMap<String,Snapshot> recent=new java.util.LinkedHashMap<>();
    private void remember(String id,ArrayList<MediaItem> items){
        recent.remove(id);
        if(items.isEmpty()||items.size()>120)return;
        long bytes=0;
        for(MediaItem item:items){
            android.graphics.Bitmap art=item.getDescription().getIconBitmap();
            if(art!=null&&!art.isRecycled())bytes+=art.getAllocationByteCount();
            if(bytes>2*1024*1024)return;
        }
        while(recent.size()>=4)recent.remove(recent.keySet().iterator().next());
        recent.put(id,new Snapshot(items));
    }
    private void back(){
        if(path.size()<=1){close();return;}
        capture();cancelPlay();shown=null;restoring=false;
        path.remove(path.size()-1);titles.remove(titles.size()-1);mark.trim(path.size());persist();parentPage();
    }
    private void parentPage(){
        String parent=path.get(path.size()-1);
        Snapshot snapshot=recent.get(parent);
        if(snapshot!=null&&DirectoryLayout.fresh(android.os.SystemClock.elapsedRealtime(),snapshot.time)
                &&browser!=null&&browser.isConnected()){
            if(timeout!=null)a.timer.removeCallbacks(timeout);
            show(++generation,titles.get(titles.size()-1),snapshot.items);
        }else load();
    }
    private void load(){
        cancelPlay();shown=null;
        if(browser==null||!browser.isConnected()){failed("连接已中断");return;}
        long token=++generation;
        String id=path.get(path.size()-1),title=titles.get(titles.size()-1);
        if(path.size()==1&&dialog!=null&&dialog.isShowing()&&recent.isEmpty()){
            if(timeout!=null)a.timer.removeCallbacks(timeout);
            timeout=()->{if(valid(token))failed("播放器返回目录超时");};
            a.timer.postDelayed(timeout,7500);
        }else waitFor(token,title);
        try{
            browser.subscribe(id,new MediaBrowser.SubscriptionCallback(){
                @Override public void onError(String parent){onChildrenLoaded(parent,Collections.emptyList());}
                @Override public void onChildrenLoaded(String parent,List<MediaItem> result){
                    if(!valid(token)||!id.equals(parent))return;
                    a.timer.removeCallbacks(timeout);
                    try{browser.unsubscribe(id,this);}catch(RuntimeException ignored){}
                    ArrayList<MediaItem> usable=new ArrayList<>();
                    if(result!=null)for(MediaItem item:result){
                        if(item!=null&&!TextUtils.isEmpty(item.getMediaId())&&(item.isBrowsable()||item.isPlayable()))usable.add(item);
                    }
                    remember(id,usable);
                    if(restoring&&!usable.isEmpty()){
                        String next=mark.next(path.size());
                        if(next!=null){
                            MediaItem folder=null;
                            for(MediaItem child:usable){
                                if(!child.isBrowsable()||path.contains(child.getMediaId()))continue;
                                if(next.equals(DirectoryBookmark.fingerprint(child.getMediaId()))){
                                    if(folder!=null){folder=null;break;}
                                    folder=child;
                                }
                            }
                            if(folder!=null){
                                path.add(folder.getMediaId());
                                CharSequence label=folder.getDescription().getTitle();
                                titles.add(TextUtils.isEmpty(label)?"车载目录":label.toString());
                                load();return;
                            }
                            a.tell("原歌单路径已变化，已返回可用目录");
                        }
                    }
                    show(token,title,usable);
                }
            });
        }catch(RuntimeException e){failed("无法读取该目录");}
    }
    private void show(long token,String title,ArrayList<MediaItem> items){
        dismiss();cancelPlay();restoring=false;
        boolean root=path.size()==1;
        DirectoryBookmark.Level level=mark.enter(path.size()-1,path.get(path.size()-1));
        if(!items.isEmpty()){mark.trim(path.size());persist();}
        shown=items;
        int first=level.first;
        if(!level.anchor.equals("-")&&!items.isEmpty()&&(first>=items.size()||
                !level.anchor.equals(DirectoryBookmark.fingerprint(items.get(first).getMediaId())))){
            for(int j=0;j<items.size();j++){
                if(level.anchor.equals(DirectoryBookmark.fingerprint(items.get(j).getMediaId()))){first=j;break;}
            }
        }
        Runnable reload=()->{if(valid(token)){capture();load();}};
        dialog=new DirectorySheet(a,title,!root,this::back,this::close,reload);
        if(!root)dialog.home(this::home);
        if(items.isEmpty())dialog.message("播放器没有返回可浏览的内容",false,reload);
        else dialog.render(items,root,first,level.offset,i->{
            if(!valid(token)||i<0||i>=items.size())return;
            capture();MediaItem item=items.get(i);
            if(item.isBrowsable()){
                if(path.size()>=20||path.contains(item.getMediaId())){a.tell("无法继续进入此目录");return;}
                CharSequence label=item.getDescription().getTitle();
                path.add(item.getMediaId());titles.add(TextUtils.isEmpty(label)?"车载目录":label.toString());
                mark.trim(path.size()-1);
                load();return;
            }
            requestPlay(item,items);
        });
        dialog.show();
    }
    private static String signature(android.media.MediaDescription d){
        return d==null?"":QueueRoute.signature(d.getTitle(),d.getSubtitle());
    }
    private static android.media.MediaDescription description(MediaController c){
        android.media.MediaMetadata metadata=c==null?null:c.getMetadata();
        return metadata==null?null:metadata.getDescription();
    }
    private static String mediaUri(android.media.MediaDescription d){
        return d==null||d.getMediaUri()==null?null:d.getMediaUri().toString();
    }
    private void requestPlay(MediaItem item,List<MediaItem> items){
        if(controller==null||browser==null||!browser.isConnected()||!source.equals(controller.getPackageName())){
            failed("播放器连接已断开");return;
        }
        try{
            android.media.MediaDescription d=item.getDescription();
            String id=item.getMediaId();
            String uri=QueueRoute.providerUri(source,mediaUri(d),id);
            PlaybackState st=controller.getPlaybackState();
            long flags=st==null?0:st.getActions();
            int route=QueueRoute.directoryRoute(item.isPlayable(),id,(flags&PlaybackState.ACTION_PLAY_FROM_MEDIA_ID)!=0,
                uri!=null&&(flags&PlaybackState.ACTION_PLAY_FROM_URI)!=0);
            if(route==QueueRoute.NONE){a.tell("该条目没有可用的播放标识");return;}
            String before=signature(description(controller)),wanted=signature(d);
            int copies=0;
            if(!wanted.isEmpty())for(MediaItem other:items)
                if(other.isPlayable()&&wanted.equals(signature(other.getDescription())))copies++;
            android.os.Bundle extra=d.getExtras()==null?null:new android.os.Bundle(d.getExtras());
            // Only a user-tapped playable item, sent to its own MediaBrowser controller.
            // PlaybackState may describe the current track rather than catalogue selections.
            QueueRoute.AudioPolicy policy=a.hub.manualPlayback();
            if(!policy.manual())return;
            cancelPlay();long sent=playback;
            if(route==QueueRoute.URI)controller.getTransportControls().playFromUri(android.net.Uri.parse(uri),extra);
            else controller.getTransportControls().playFromMediaId(id,extra);
            if(!policy.automatic()){a.tell("已发送点歌请求");return;}
            a.tell("已请求点歌，正在确认");
            check(sent,item,before,copies==1,0,false);
        }catch(RuntimeException ex){a.tell("播放器未接受点歌请求");}
    }
    private void check(long sent,MediaItem item,String before,boolean unique,int step,boolean resumed){
        playCheck=()->{
            if(sent!=playback||!a.visible||a.screen!=2||dialog==null||!dialog.isShowing()||a.hub.busy())return;
            try{
                if(controller==null||browser==null||!browser.isConnected()||!source.equals(controller.getPackageName())){
                    failed("播放连接已断开");return;
                }
                PlaybackState state=controller.getPlaybackState();
                int status=state==null?PlaybackState.STATE_NONE:state.getState();
                android.media.MediaDescription now=description(controller),wanted=item.getDescription();
                String currentId=now==null?null:now.getMediaId();
                String uri=QueueRoute.providerUri(source,mediaUri(wanted),item.getMediaId());
                String actual=QueueRoute.providerUri(source,mediaUri(now),currentId);
                boolean match=QueueRoute.directoryMatch(item.getMediaId(),currentId,uri,actual,
                    signature(wanted),before,signature(now),unique);
                if(match&&status==PlaybackState.STATE_PLAYING){a.sound.update();return;}
                boolean played=resumed;
                boolean exact=QueueRoute.resumeIdentity(item.getMediaId(),currentId,uri,actual,false,false,false);
                if(QueueRoute.resumeSelected(exact,status==PlaybackState.STATE_PAUSED,
                        state!=null&&(state.getActions()&PlaybackState.ACTION_PLAY)!=0,resumed,
                        !dialog.getWindow().getDecorView().hasWindowFocus()||a.isFinishing()||a.isDestroyed(),step)){
                    controller.getTransportControls().play();
                    played=true;
                }
                if(status==PlaybackState.STATE_ERROR&&step>=2){a.tell("播放器返回播放错误");return;}
                boolean buffering=status==PlaybackState.STATE_BUFFERING||status==PlaybackState.STATE_CONNECTING;
                if(step<(buffering?14:9)){check(sent,item,before,unique,step+1,played);return;}
                if(a.hub.busy())return;
                String message=match&&status==PlaybackState.STATE_PAUSED?"曲目已选中，当前暂停":
                    buffering?"播放器仍在缓冲":now==null?"播放器未返回曲目信息":
                    !before.isEmpty()&&before.equals(signature(now))?"播放器仍显示原曲，未确认切歌":"播放器未确认目标曲目";
                a.tell(message);
            }catch(RuntimeException ex){a.tell("无法获取播放状态");}
        };
        a.timer.postDelayed(playCheck,step==0?250:step<3?400:750);
    }
}
