package local.roaddeck;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.*;
import android.content.pm.ResolveInfo;
import android.media.MediaMetadata;
import android.media.session.*;
import android.media.session.MediaController;
import android.os.SystemClock;
import android.os.Build;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Session-only controls. No catalogue, login page or background start. */
final class Sound {
    final LinearLayout panel;
    private final Main a;
    private final PlayerDirectory directory;
    private final QueueLookup lookup;
    private String checkedPkg;
    private boolean hasDirectory;
    private long lastCheck;
    private boolean hasQueue;
    private final TextView browseButton,searchButton;
    private final Map<String,String> players=new LinkedHashMap<>();
    private final TextView title,subtitle,action;
    private final SeekBar seek;
    private final LinearLayout links;
    private final PlayerFace face;
    private int trackRevision;
    int trackRevision(){return trackRevision;}
    MusicReturn captureReturn(){
        if(!face.isShown()||!face.isLaidOut()||!(panel.getParent() instanceof LinearLayout))return null;
        View side=((LinearLayout)panel.getParent()).getChildAt(0);
        if(side==null||side==panel||!side.isShown())return null;
        face.finishCover();
        return new MusicReturn(a,face,side);
    }
    private String selected="";
    private String lastPlayed="";
    private final Map<String,TextView> sourceButtons=new LinkedHashMap<>();
    private LinearLayout musicPage;
    private String firstSource;
    private Palette pagePalette;
    private long discoveredAt;
    private final MediaSessionManager.OnActiveSessionsChangedListener sessionListener=this::sessionsChanged;
    private boolean listening;
    private MediaController current;
    private MediaSession.Token dragging;
    private android.graphics.Bitmap art;
    private String coverId,coverArtist;
    private final String key="sound7.source";
    private static final String EXTRA="sound7.manual";
    private final Set<String> manual=new LinkedHashSet<>();
    private final Set<String> builtIn=new HashSet<>();
    Sound(Main main){
        a=main;directory=new PlayerDirectory(main);lookup=new QueueLookup(a);
        if(a.prefs.contains(key))a.prefs.edit().remove(key).apply();
        panel=a.box(false,0,0);
        seek=new SeekBar(a);seek.setMax(1000);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int n,boolean user){}
            public void onStartTrackingTouch(SeekBar bar){dragging=current==null?null:current.getSessionToken();}
            public void onStopTrackingTouch(SeekBar bar){
                MediaController c=find();
                if(c!=null&&c.getSessionToken().equals(dragging)&&supports(c,PlaybackState.ACTION_SEEK_TO)){
                    MediaMetadata data=c.getMetadata();
                    long duration=data==null?0:data.getLong(MediaMetadata.METADATA_KEY_DURATION);
                    if(duration>0)c.getTransportControls().seekTo((long)(duration*bar.getProgress()/1000d));
                }
                dragging=null;
            }
        });
        a.play=a.button("",0,Main.WHITE,v->transport(85));
        links=a.box(true,0,0);
        action=a.button("选择播放器",0x18ffffff,Main.MINT,v->{
            if(a.screen!=2){a.go(2);return;}
            if(!a.allowed()){a.connect();return;}
            if(hasQueue)queue();else{lastCheck=0;update();}
        });
        browseButton=a.button("车载目录",0x24ffc68a,Main.MINT,v->browse());
        searchButton=a.button("搜索播放",0x18ffffff,Main.WHITE,v->search());
        for(TextView button:new TextView[]{browseButton,action,searchButton}){
            button.setAutoSizeTextTypeUniformWithConfiguration(11,16,1,2);
            a.add(links,button,1,0);
        }
        face=new PlayerFace(a,seek,links);title=face.title;subtitle=face.artist;
        panel.addView(face,new LinearLayout.LayoutParams(-1,-1));
        discover();
    }
    private void browse(){
        ticket++;
        if(a.screen!=2||!a.visible)return;
        MediaController c=find();
        String pkg=c==null?selected:c.getPackageName();
        if(pkg.isEmpty()||!pkg.equals(checkedPkg)||!directory.supported(pkg)){
            lastCheck=0;update();a.tell("来源已变化，请重新选择");return;
        }
        directory.open(pkg,players.get(pkg));
    }
    private void search(){
        MediaController c=find();
        if(!a.hub.manualPlayback().manual())return;
        if(!same(c)||!supports(c,PlaybackState.ACTION_PLAY_FROM_SEARCH)){
            update();return;
        }
        EditText input=new EditText(a);a.skins.font(input,0);
        input.setSingleLine(true);input.setHint("输入歌名和歌手");input.setSaveEnabled(false);
        if(dialog!=null)dialog.dismiss();
        dialog=new DriveDialog.Builder(a).setTitle(players.get(c.getPackageName())+" · 搜索后直接播放")
            .setView(input).setNegativeButton("取消",null).setPositiveButton("搜索并播放",(d,i)->{
                String q=input.getText().toString().trim();
                MediaController now=find();
                if(q.isEmpty()||a.screen!=2||!a.visible||!a.hub.manualPlayback().manual())return;
                if(now==null||!c.getSessionToken().equals(now.getSessionToken())||!supports(now,PlaybackState.ACTION_PLAY_FROM_SEARCH)){
                    a.tell("播放来源已变化");return;
                }
                try{ticket++;now.getTransportControls().playFromSearch(q,new android.os.Bundle());a.tell("已发送点播请求");}
                catch(RuntimeException ignored){a.tell("播放器未接受点播请求");}
            }).show();
    }
    void style(){
        android.content.res.ColorStateList tint=android.content.res.ColorStateList.valueOf(a.skins.colors.accent);
        face.style();seek.setProgressTintList(tint);seek.setThumbTintList(tint);
        if(art==null)face.setCover(a.vinyl(),false);a.play.setContentDescription(null);update();
    }
    private void sessionsChanged(List<MediaController> ignored){
        if(a.visible)update();
    }
    void startWatching(){
        if(listening||!a.allowed())return;
        try{
            a.getSystemService(MediaSessionManager.class).addOnActiveSessionsChangedListener(
                sessionListener,new ComponentName(a,Main.Listener.class),a.timer);
            listening=true;
        }catch(SecurityException ignored){}
    }
    void leaveMusic(){
        pendingPlayer=null;
        selected="";checkedPkg=null;lastCheck=0;
        ticket++;dragging=null;directory.close();
    }
    void dashboard(boolean home,boolean shortHeight){
        face.mode(a.screen);
    }
    void layout(){
        ticket++;
        directory.close();checkedPkg=null;lastCheck=0;
        if(panel.getParent() instanceof ViewGroup)((ViewGroup)panel.getParent()).removeView(panel);
        update();
    }
    void refreshIfStale(){
        if(SystemClock.elapsedRealtime()-discoveredAt>=30000)discover();
    }
    void discover(){
        discoveredAt=SystemClock.elapsedRealtime();
        musicPage=null;
        if(a.screen!=2)sourceButtons.clear();
        players.clear();
        for(ResolveInfo entry:a.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC),0)){
            if(Desktop.listed(a.getPackageManager(),entry.activityInfo))
                players.put(entry.activityInfo.packageName,Desktop.label(a.getPackageManager(),entry));
        }
        players.put(Desktop.CAR,"QQ 音乐车载版");players.put("com.tencent.qqmusic","QQ 音乐");
        players.put("com.netease.cloudmusic","网易云音乐");players.put("com.kugou.android","酷狗音乐");
        players.put("cn.kuwo.player","酷我音乐");players.put("com.spotify.music","Spotify");
        players.put("com.luna.music","汽水音乐");players.put("com.apple.android.music","Apple Music");
        players.keySet().removeIf(pkg->!a.installed(pkg)||pkg.equals(a.getPackageName()));
        builtIn.clear();builtIn.addAll(players.keySet());
        manual.clear();manual.addAll(a.prefs.getStringSet(EXTRA,Collections.emptySet()));
        for(String pkg:manual){
            if(builtIn.contains(pkg)||pkg.equals(a.getPackageName())||!a.installed(pkg))continue;
            try{
                android.content.pm.PackageManager pm=a.getPackageManager();
                players.put(pkg,pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString());
            }catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
        }
        if(!players.containsKey(selected))selected="";
    }
    private void managePlayers(){
        if(!a.visible||a.screen!=2||a.roadMap.driving())return;
        android.content.pm.PackageManager pm=a.getPackageManager();
        Map<String,String> labels=new LinkedHashMap<>();
        List<ResolveInfo> apps=new ArrayList<>(pm.queryIntentActivities(
            new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0));
        for(ResolveInfo info:apps){
            android.content.pm.ActivityInfo entry=info.activityInfo;
            if(!Desktop.listed(pm,entry))continue;
            if(entry.permission!=null&&a.checkSelfPermission(entry.permission)!=android.content.pm.PackageManager.PERMISSION_GRANTED)continue;
            String pkg=entry.packageName;
            if(builtIn.contains(pkg)||a.getPackageName().equals(pkg)||labels.containsKey(pkg))continue;
            labels.put(pkg,Desktop.label(pm,info));
        }
        List<String> ids=ShellPolicy.byLabel(labels);
        if(ids.isEmpty()){a.tell("没有其他可添加的应用");return;}
        String[] names=new String[ids.size()];
        boolean[] checked=new boolean[ids.size()];
        for(int i=0;i<ids.size();i++){
            names[i]=labels.get(ids.get(i));checked[i]=manual.contains(ids.get(i));
        }
        if(dialog!=null)dialog.dismiss();
        dialog=new DriveDialog.Builder(a)
            .setTitle("添加播放器 · 取消勾选可移除")
            .setMultiChoiceItems(names,checked,(d,i,on)->checked[i]=on)
            .setNegativeButton("取消",null)
            .setPositiveButton("保存",(d,i)->{
                Set<String> next=new LinkedHashSet<>();
                for(int j=0;j<checked.length;j++)if(checked[j])next.add(ids.get(j));
                SharedPreferences.Editor editor=a.prefs.edit().putStringSet(EXTRA,new HashSet<>(next));
                if(!selected.isEmpty()&&!builtIn.contains(selected)&&!next.contains(selected)){
                    selected="";editor.remove(key);
                }
                editor.apply();ticket++;dragging=null;current=null;discover();
                if(a.visible&&a.screen==2)a.go(2);
            }).show();
    }
    boolean recognizes(String pkg){return players.containsKey(pkg);}
    void select(String pkg){
        directory.close();checkedPkg=null;lastCheck=0;
        if(!pkg.isEmpty()&&!recognizes(pkg))return;
        ticket++;selected=pkg;dragging=null;current=null;
    }
    // Use the same in-app source selection as the music page, never its external launch keys.
    String[] castSources(CastMenu menu){
        LinkedHashSet<String> keys=new LinkedHashSet<>();
        keys.add("");
        for(String pkg:sourceButtons.keySet())if(players.containsKey(pkg))keys.add(pkg);
        keys.addAll(players.keySet());
        String[] packages=keys.toArray(new String[0]);
        String[] labels=new String[packages.length];
        int active=0;
        for(int i=0;i<packages.length;i++){
            String pkg=packages[i];
            if(selected.equals(pkg))active=i;
            labels[i]=pkg.isEmpty()?"自动跟随":players.get(pkg);
        }
        menu.openSources(labels,active);
        return packages;
    }
    boolean castSelect(String pkg){
        if(a.screen!=2||!pkg.isEmpty()&&!players.containsKey(pkg))return false;
        select(pkg);update();
        TextView row=sourceButtons.get(pkg);
        if(row!=null)row.requestRectangleOnScreen(new android.graphics.Rect(0,0,row.getWidth(),row.getHeight()),true);
        return selected.equals(pkg);
    }
    private View sourceList(){
        if(!a.wingPage||a.screen!=2||!(panel.getParent() instanceof LinearLayout))return null;
        View first=((LinearLayout)panel.getParent()).getChildAt(0);
        return first==panel?null:first;
    }
    void wingSources(){
        View list=sourceList();
        if(list!=null)list.setVisibility(list.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);
    }
    View full(){
        // onResume and changes to manual sources already refresh the catalogue.
        // Keep the source list and app icons across quick tab switches.
        refreshIfStale();
        String first=selected.isEmpty()?(current==null?"":current.getPackageName()):selected;
        if(musicPage!=null&&pagePalette==a.skins.colors&&first.equals(firstSource)){
            musicPage.getChildAt(0).setVisibility(a.wingPage?View.GONE:View.VISIBLE);
            a.add(musicPage,panel,1.83f,0);
            markSource(current);
            return musicPage;
        }
        sourceButtons.clear();
        LinearLayout content=a.box(true,0,0),side=a.box(false,Main.PANEL,5);
        musicPage=content;firstSource=first;pagePalette=a.skins.colors;
        a.surface(side,Main.PANEL,0x29ffffff,22);
        if(a.wingPage)side.setVisibility(View.GONE);
        a.add(content,side,1,0);a.add(content,panel,1.83f,0);
        LinearLayout heading=a.box(true,0,0);a.add(side,heading,0,40);
        TextView caption=a.label("播放来源",17,Main.WHITE);a.skins.font(caption,1);
        caption.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);caption.setPadding(a.dp(8),0,0,0);
        a.add(heading,caption,1,0);
        TextView add=a.button("＋ 添加",0x24ffc68a,Main.MINT,v->managePlayers());
        add.setContentDescription("添加播放器");a.add(heading,add,0,73);
        ScrollView scroll=new ScrollView(a);a.add(side,scroll,1,0);scroll.setVerticalScrollBarEnabled(false);
        LinearLayout list=a.box(false,0,0);scroll.addView(list);
        source(list,"","自动跟随");
        if(players.containsKey(first))source(list,first,players.get(first));
        for(String pkg:players.keySet())if(!pkg.equals(first))source(list,pkg,players.get(pkg));
        markSource(current);return content;
    }
    private void source(LinearLayout list,String pkg,String name){
        boolean automatic=pkg.isEmpty(),chosen=selected.equals(pkg);
        LinearLayout row=a.box(true,0,0);
        LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,a.dp(46));
        rp.bottomMargin=a.dp(5);list.addView(row,rp);
        TextView key=a.button(name,chosen?0x24ffc68a:0x10ffffff,chosen?Main.MINT:Main.WHITE,
            v->{select(pkg);markSource(current);update();});
        key.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        key.setPadding(a.dp(10),0,a.dp(5),0);key.setCompoundDrawablePadding(a.dp(9));
        key.setAutoSizeTextTypeUniformWithConfiguration(11,16,1,2);
        key.setContentDescription(name);key.setSelected(chosen);
        android.graphics.drawable.Drawable icon=Studio.icon(2,a.skins.colors.accent,a.dp(22));
        if(!automatic)try{icon=a.getPackageManager().getApplicationIcon(pkg);}catch(Exception ignored){}
        if(icon!=null)icon.setBounds(0,0,a.dp(24),a.dp(24));
        key.setCompoundDrawables(icon,null,null,null);
        row.addView(key,new LinearLayout.LayoutParams(0,-1,1));sourceButtons.put(pkg,key);
        if(!automatic){
            TextView launch=a.button("↗",0x0effffff,Main.SOFT,v->openPlayer(pkg));
            launch.setOnLongClickListener(v->{noticeSettings();return true;});
            launch.setContentDescription("外部打开"+name+"，长按设置返回通知");
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(a.dp(44),-1);
            lp.leftMargin=a.dp(5);row.addView(launch,lp);
        }
    }
    static final int NOTIFY_REQUEST=8745;
    private static final int RETURN_ID=38627;
    private static final String CHANNEL="player_return",ASKED="sound7.returnAsked";
    private String pendingPlayer;
    private boolean playerResumed,waitingPermission;

    private void openPlayer(String pkg){
        if(!a.visible||a.screen!=2||waitingPermission)return;
        if(Build.VERSION.SDK_INT>=33&&a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0
                &&!a.prefs.getBoolean(ASKED,false)){
            a.prefs.edit().putBoolean(ASKED,true).apply();
            pendingPlayer=pkg;waitingPermission=true;
            try{
                a.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},NOTIFY_REQUEST);
                return;
            }catch(RuntimeException unavailable){pendingPlayer=null;waitingPermission=false;}
        }
        launchPlayer(pkg);
    }
    void notificationResult(){
        waitingPermission=false;
        resumePendingPlayer();
    }
    void playerPageResumed(){
        playerResumed=true;
        a.getSystemService(NotificationManager.class).cancel(RETURN_ID);
        resumePendingPlayer();
    }
    private void resumePendingPlayer(){
        if(!playerResumed||waitingPermission||pendingPlayer==null)return;
        String pkg=pendingPlayer;pendingPlayer=null;
        if(a.screen==2&&a.visible&&recognizes(pkg)&&!a.isFinishing())launchPlayer(pkg);
    }
    private void launchPlayer(String pkg){
        Intent intent=a.getPackageManager().getLaunchIntentForPackage(pkg);
        if(intent==null||intent.getComponent()==null){a.tell("应用不可用");return;}
        if(!a.desktop.launch(intent.getComponent()))return;
        select("");
        try{
            NotificationManager manager=a.getSystemService(NotificationManager.class);
            manager.createNotificationChannel(new NotificationChannel(CHANNEL,"播放器返回入口",
                NotificationManager.IMPORTANCE_LOW));
            NotificationChannel channel=manager.getNotificationChannel(CHANNEL);
            if(!manager.areNotificationsEnabled()||channel==null||channel.getImportance()==NotificationManager.IMPORTANCE_NONE){
                a.tell("返回通知已关闭，长按 ↗ 可设置");return;
            }
            Intent back=new Intent(a,Main.class).setAction(ShellPolicy.PLAYER_RETURN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent tap=PendingIntent.getActivity(a,RETURN_ID,back,
                PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Notification notice=new Notification.Builder(a,CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("返回 AWAKEN 音乐页")
                .setContentText("点此返回，播放器可继续在后台播放")
                .setContentIntent(tap).setAutoCancel(true).setOnlyAlertOnce(true)
                .setShowWhen(false).setTimeoutAfter(30*60*1000L).build();
            manager.notify(RETURN_ID,notice);
        }catch(RuntimeException unavailable){a.tell("返回通知不可用，请手动返回");}
    }
    private void noticeSettings(){
        NotificationManager manager=a.getSystemService(NotificationManager.class);
        boolean channel=manager.areNotificationsEnabled()&&manager.getNotificationChannel(CHANNEL)!=null;
        Intent settings=new Intent(channel?Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS:
            Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,a.getPackageName());
        if(channel)settings.putExtra(Settings.EXTRA_CHANNEL_ID,CHANNEL);
        a.open(settings);
    }
    private static PlaybackState playback(MediaController c){
        try{return c==null?null:c.getPlaybackState();}
        catch(RuntimeException disconnected){return null;}
    }
    private boolean supports(MediaController c,long action){
        PlaybackState state=playback(c);return state!=null&&(state.getActions()&action)!=0;
    }
    private void markSource(MediaController target){
        PlaybackState state=playback(target);
        markSource(target,state!=null&&state.getState()==PlaybackState.STATE_PLAYING);
    }
    private void markSource(MediaController target,boolean playing){
        if(a.screen!=2)return;
        String actual=target==null?"":target.getPackageName();
        for(Map.Entry<String,TextView> e:sourceButtons.entrySet()){
            String pkg=e.getKey();TextView item=e.getValue();boolean chosen=selected.equals(pkg);
            if(item.isSelected()!=chosen){
                item.setSelected(chosen);
                a.paint(item,chosen?0x24ffc68a:0x10ffffff,16);
                a.skins.text(item,chosen?Main.MINT:Main.WHITE);
            }
            String name=pkg.isEmpty()?"自动跟随":players.get(pkg);if(name==null)continue;
            boolean live=playing&&!pkg.isEmpty()&&pkg.equals(actual);
            String text=live?name+"  ♪":name;
            if(!text.contentEquals(item.getText()))item.setText(text);
        }
    }
    private static final class Session {
        final MediaController controller;
        final PlaybackState state;
        Session(MediaController controller,PlaybackState state){this.controller=controller;this.state=state;}
    }
    private MediaController find(){
        Session s=session(a.allowed());
        return s==null?null:s.controller;
    }
    // Reuse the winning session's state for one refresh. User actions still query it anew.
    private Session session(boolean allowed){
        if(!allowed)return null;
        String filter=ShellPolicy.filter(a.screen,selected);
        Session best=null;
        int score=-1;
        try{
            for(MediaController c:a.getSystemService(MediaSessionManager.class).getActiveSessions(new ComponentName(a,Main.Listener.class))){
                String pkg=c.getPackageName();
                if(!ShellPolicy.accept(filter,pkg,players.containsKey(pkg)))continue;
                PlaybackState st=playback(c);
                if(st==null)continue;
                int state=st.getState();
                if(state==PlaybackState.STATE_ERROR||state==PlaybackState.STATE_NONE)continue;
                int value=ShellPolicy.rank(state==PlaybackState.STATE_PLAYING,
                    state==PlaybackState.STATE_BUFFERING||state==PlaybackState.STATE_CONNECTING,
                    state==PlaybackState.STATE_PAUSED,pkg.equals(lastPlayed));
                if(value>score){score=value;best=new Session(c,st);}
            }
        }catch(SecurityException ignored){return null;}
        return best;
    }
    private boolean same(MediaController next){return next!=null&&current!=null&&next.getSessionToken().equals(current.getSessionToken());}
    void transport(int k){
        lookup.close();ticket++;
        MediaController c=find();
        if(!same(c)){update();a.tell(c==null?"暂无播放会话":"播放来源已变化，请重试");return;}
        try{
            MediaController.TransportControls t=c.getTransportControls();PlaybackState state=c.getPlaybackState();
            if(k==85&&state!=null&&state.getState()==PlaybackState.STATE_PLAYING){t.pause();return;}
            if(!a.hub.manualPlayback().manual())return;
            if(k==88)t.skipToPrevious();else if(k==87)t.skipToNext();else t.play();
        }catch(RuntimeException e){a.tell("播放器暂不可用");}
    }
    private android.app.Dialog dialog;
    private int ticket;
    private static String titleOf(MediaSession.QueueItem q){
        CharSequence name=q.getDescription().getTitle();
        return name==null?"未命名歌曲":name.toString();
    }
    private static boolean identical(MediaSession.QueueItem old,MediaSession.QueueItem fresh){
        if(old==null||fresh==null||old.getQueueId()!=fresh.getQueueId())return false;
        android.media.MediaDescription x=old.getDescription(),y=fresh.getDescription();
        return Objects.equals(x.getMediaId(),y.getMediaId())&&Objects.equals(x.getMediaUri(),y.getMediaUri())
            &&titleOf(old).equals(titleOf(fresh))&&android.text.TextUtils.equals(x.getSubtitle(),y.getSubtitle());
    }
    private static int activeIndex(PlaybackState st,List<MediaSession.QueueItem> items){
        long id=st==null?MediaSession.QueueItem.UNKNOWN_ID:st.getActiveQueueItemId();
        if(id==MediaSession.QueueItem.UNKNOWN_ID)return -1;
        int found=-1;
        for(int i=0;i<items.size();i++)if(items.get(i)!=null&&items.get(i).getQueueId()==id){
            if(found!=-1)return -1;
            found=i;
        }
        return found;
    }
    MediaController activeForQueue(){return find();}
    private static int locate(MediaController c,PlaybackState st,List<MediaSession.QueueItem> list){
        int known=activeIndex(st,list);
        if(known>=0||!QueueMatch.NET.equals(c.getPackageName()))return known;
        MediaMetadata data=c.getMetadata();if(data==null)return -1;
        android.media.MediaDescription now=data.getDescription();
        String label=QueueLookup.key(now);
        QueueMatch.Best best=new QueueMatch.Best();
        for(int i=0;i<list.size();i++){
            MediaSession.QueueItem q=list.get(i);
            if(q!=null)best.add(i,QueueMatch.score(now.getMediaId(),q.getDescription().getMediaId(),label,QueueLookup.key(q.getDescription())));
        }
        return best.index;
    }
    private static String uri(MediaController c,MediaSession.QueueItem q){

        android.media.MediaDescription d=q.getDescription();
        return QueueRoute.providerUri(c.getPackageName(),d.getMediaUri()==null?null:d.getMediaUri().toString(),d.getMediaId());
    }
    private static int route(MediaController c,PlaybackState st,MediaSession.QueueItem q,int index,int active){
        if(q==null||st==null)return QueueRoute.NONE;
        long flags=st.getActions();
        String id=q.getDescription().getMediaId();
        if(QueueRoute.near(c.getPackageName(),active,index,(flags&PlaybackState.ACTION_SKIP_TO_NEXT)!=0)
            &&(flags&(PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM|PlaybackState.ACTION_PLAY_FROM_MEDIA_ID))==0)
            return QueueRoute.ADVANCE;
        return QueueRoute.pick(index,active,
            q.getQueueId()!=MediaSession.QueueItem.UNKNOWN_ID&&(flags&PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM)!=0,
            id!=null&&!id.trim().isEmpty()&&(flags&PlaybackState.ACTION_PLAY_FROM_MEDIA_ID)!=0,
            (flags&PlaybackState.ACTION_PLAY_FROM_URI)!=0&&uri(c,q)!=null,
            (flags&PlaybackState.ACTION_SKIP_TO_PREVIOUS)!=0,
            (flags&PlaybackState.ACTION_SKIP_TO_NEXT)!=0);
    }
    private void queue(){
        try{showQueue();}catch(RuntimeException failed){a.tell("队列暂不可用，请重新连接播放器");}
    }
    private void showQueue(){
        lookup.close();ticket++;
        MediaController c=find();
        if(c!=null&&!same(c)){update();a.tell("播放来源已变化，请重新打开队列");return;}
        String pkg=c==null?selected:c.getPackageName();
        List<MediaSession.QueueItem> list=c==null?null:c.getQueue();
        if(list==null||list.isEmpty()){
            lastCheck=0;update();
            if(hasDirectory)browse();else a.tell("队列已清空，已更新可用操作");
            return;
        }
        PlaybackState st=c.getPlaybackState();
        int active=locate(c,st,list),available=0;
        boolean net=QueueMatch.NET.equals(pkg)&&directory.supported(pkg);
        final int[] routes=new int[list.size()];
        final boolean[] enabled=new boolean[list.size()];
        for(int i=0;i<list.size();i++){
            MediaSession.QueueItem item=list.get(i);
            int choice=route(c,st,item,i,active);
            if(net&&item!=null&&(choice==QueueRoute.NONE||choice==QueueRoute.NEXT||choice==QueueRoute.PREV)&&
                (QueueMatch.usable(item.getDescription().getMediaId())||!QueueLookup.key(item.getDescription()).isEmpty()))choice=QueueMatch.CATALOG;
            boolean resume=choice==QueueRoute.CURRENT&&st.getState()==PlaybackState.STATE_PAUSED
                    &&(st.getActions()&PlaybackState.ACTION_PLAY)!=0;
            enabled[i]=choice!=QueueRoute.NONE&&(choice!=QueueRoute.CURRENT||resume);
            if(enabled[i]&&choice!=QueueRoute.CURRENT)available++;
            routes[i]=choice;
        }
        if(dialog!=null)dialog.dismiss();
        String provider=players.get(c.getPackageName());
        dialog=new QueueSheet(a,c,provider==null?"音乐":provider,list,active,available,routes,enabled,
            i->choose(c,list.get(i)),()->{if(a.visible&&a.screen==2&&!a.isFinishing())queue();},
            directory.supported(c.getPackageName())?this::browse:null);
        dialog.show();
    }
    private void choose(MediaController source,MediaSession.QueueItem item){
        if(!a.visible||a.screen!=2)return;
        try{
            MediaController now=find();
            if(now==null||!source.getSessionToken().equals(now.getSessionToken())){
                a.tell("播放来源已变化，请重新打开队列");return;
            }
            List<MediaSession.QueueItem> currentList=now.getQueue();
            int pos=-1;
            if(currentList!=null)for(int i=0;i<currentList.size();i++)if(identical(item,currentList.get(i))){
                if(pos!=-1){a.tell("条目标识重复，请刷新队列");return;}
                pos=i;
            }
            if(pos<0){a.tell("歌曲已移出队列，请刷新");return;}
            PlaybackState state=now.getPlaybackState();
            int choice=route(now,state,item,pos,locate(now,state,currentList));
            if((choice==QueueRoute.NONE||choice==QueueRoute.NEXT||choice==QueueRoute.PREV)&&QueueMatch.NET.equals(now.getPackageName())&&directory.supported(now.getPackageName()))
                choice=QueueMatch.CATALOG;
            MediaController.TransportControls ctrl=now.getTransportControls();
            String before=signature(now.getMetadata());
            String wanted=QueueRoute.signature(item.getDescription().getTitle(),item.getDescription().getSubtitle());
            int matches=0;
            for(MediaSession.QueueItem q:currentList){
                if(q!=null&&wanted.equals(QueueRoute.signature(q.getDescription().getTitle(),q.getDescription().getSubtitle())))matches++;
            }
            QueueRoute.AudioPolicy policy=a.hub.manualPlayback();
            if(!policy.manual())return;
            int sent=++ticket;
            switch(choice){
                case QueueMatch.CATALOG:{
                    a.tell("正在网易云车载目录匹配歌曲");
                    lookup.start(directory.service(now.getPackageName()),item,policy,()->{
                        if(sent!=ticket)return false;
                        MediaController c=find();
                        return c!=null&&source.getSessionToken().equals(c.getSessionToken());
                    });
                    return;
                }
                case QueueRoute.ADVANCE:{
                    int from=activeIndex(state,currentList);
                    if(!policy.canAdvance(pos-from)){
                        a.tell("语音或视频通话中不连续跳歌，请直接选择下一首");return;
                    }
                    String[] expected=segmentOf(currentList,from,pos-from+1);
                    if(!QueueRoute.segment(expected,0,expected)||!expected[0].equals(before)){
                        a.tell("无法核对当前队列，请刷新");return;
                    }
                    ctrl.skipToNext();
                    if(policy.automatic())advance(sent,now.getSessionToken(),expected,1,0);
                    return;
                }
                case QueueRoute.CURRENT:
                    if(state.getState()==PlaybackState.STATE_PAUSED&&supports(now,PlaybackState.ACTION_PLAY))ctrl.play();
                    else {a.tell("已是当前曲目");return;}
                    break;
                case QueueRoute.QUEUE:ctrl.skipToQueueItem(item.getQueueId());break;
                case QueueRoute.ID:ctrl.playFromMediaId(item.getDescription().getMediaId(),null);break;
                case QueueRoute.URI:ctrl.playFromUri(android.net.Uri.parse(uri(now,item)),null);break;
                case QueueRoute.PREV:ctrl.skipToPrevious();break;
                case QueueRoute.NEXT:ctrl.skipToNext();break;
                default:a.tell("播放器可用操作已变化，请刷新队列");return;
            }
            if(policy.automatic())confirm(sent,now.getSessionToken(),item,0,before,wanted,matches==1,choice==QueueRoute.CURRENT);
            else a.tell("已发送点歌请求");
        }catch(RuntimeException e){a.tell("播放器没有接受本次操作");}
    }
    private static String[] segmentOf(List<MediaSession.QueueItem> list,int from,int count){
        if(list==null||from<0||count<=0||count>6||from+count>list.size())return new String[0];
        String[] result=new String[count];
        for(int i=0;i<count;i++){
            MediaSession.QueueItem row=list.get(from+i);
            if(row==null)return new String[0];
            result[i]=QueueRoute.signature(row.getDescription().getTitle(),row.getDescription().getSubtitle());
        }
        return result;
    }
    private void advance(int sent,MediaSession.Token token,String[] expected,int step,int poll){
        a.timer.postDelayed(()->{
            if(sent!=ticket||!a.visible||a.screen!=2||a.hub.busy()||!a.hasWindowFocus()||a.isFinishing())return;
            try{
                MediaController c=find();
                if(c==null||!token.equals(c.getSessionToken())){a.tell("播放来源已改变，已停止切换");return;}
                PlaybackState st=c.getPlaybackState();
                String actual=signature(c.getMetadata());
                if(st==null||st.getState()==PlaybackState.STATE_ERROR){a.tell("播放器未响应，已停止切换");return;}
                if(!actual.isEmpty()&&!expected[step].equals(actual)&&!expected[step-1].equals(actual)){
                    a.tell("播放顺序改变，已停止切换");return;
                }
                if(expected[step].equals(actual)&&st.getState()==PlaybackState.STATE_PLAYING){
                    if(step==expected.length-1){update();return;}
                    List<MediaSession.QueueItem> list=c.getQueue();
                    int here=list==null?-1:activeIndex(st,list);
                    String[] live=segmentOf(list,here,expected.length-step);
                    if(QueueRoute.segment(expected,step,live)){
                        if((st.getActions()&PlaybackState.ACTION_SKIP_TO_NEXT)==0){a.tell("播放器暂不允许继续切换");return;}
                        c.getTransportControls().skipToNext();
                        advance(sent,token,expected,step+1,0);return;
                    }
                }
                if(poll<10){advance(sent,token,expected,step,poll+1);return;}
                a.tell("未核对到下一首，已停止切换");
            }catch(RuntimeException error){a.tell("队列已断开，已停止切换");}
        },poll==0?320:225);
    }
    private static String signature(MediaMetadata data){
        if(data==null)return "";
        String value=QueueRoute.signature(data.getString(MediaMetadata.METADATA_KEY_TITLE),data.getString(MediaMetadata.METADATA_KEY_ARTIST));
        if(!value.isEmpty())return value;
        android.media.MediaDescription d=data.getDescription();
        return QueueRoute.signature(d.getTitle(),d.getSubtitle());
    }
    private void confirm(int sent,MediaSession.Token token,MediaSession.QueueItem item,int count,
                         String before,String wanted,boolean unique,boolean resumed){
        a.timer.postDelayed(()->{
            if(sent!=ticket||!a.visible||a.screen!=2||a.hub.busy())return;
            try{
            MediaController c=find();
            if(c==null||!token.equals(c.getSessionToken())){a.tell("播放连接已变化，请重新打开队列");return;}
            PlaybackState st=c.getPlaybackState();
            MediaMetadata md=c.getMetadata();
            android.media.MediaDescription desc=md==null?null:md.getDescription();
            String id=item.getDescription().getMediaId();
            String realId=desc==null?null:desc.getMediaId();
            String after=signature(md);
            String requestedUri=uri(c,item);
            String reportedUri=desc==null?null:QueueRoute.providerUri(c.getPackageName(),
                desc.getMediaUri()==null?null:desc.getMediaUri().toString(),realId);
            boolean queueConfirmed=false;
            if(st!=null&&item.getQueueId()!=MediaSession.QueueItem.UNKNOWN_ID&&st.getActiveQueueItemId()==item.getQueueId()){
                List<MediaSession.QueueItem> live=c.getQueue();
                int ix=live==null?-1:activeIndex(st,live);
                queueConfirmed=ix>=0&&identical(item,live.get(ix));
            }
            boolean conflict=requestedUri!=null&&reportedUri!=null&&!requestedUri.equals(reportedUri);
            boolean exact=QueueRoute.resumeIdentity(id,realId,requestedUri,reportedUri,queueConfirmed,
                unique&&!wanted.isEmpty()&&wanted.equals(after),conflict);
            boolean match=exact||(!conflict&&queueConfirmed)||QueueRoute.fallback(wanted,before,after,unique,conflict);
            if(match&&st!=null&&st.getState()==PlaybackState.STATE_PLAYING){update();return;}
            boolean played=resumed;
            if(QueueRoute.resumeSelected(exact,st!=null&&st.getState()==PlaybackState.STATE_PAUSED,
                    st!=null&&(st.getActions()&PlaybackState.ACTION_PLAY)!=0,resumed,
                    !a.hasWindowFocus()||a.isFinishing()||a.isDestroyed(),count)){
                c.getTransportControls().play();
                played=true;
            }
            if(count>=2&&st!=null&&st.getState()==PlaybackState.STATE_ERROR){
                a.tell("播放器返回播放错误，请检查歌曲可用性");return;
            }
            boolean buffering=st!=null&&(st.getState()==PlaybackState.STATE_BUFFERING||st.getState()==PlaybackState.STATE_CONNECTING);
            if(count<(buffering?13:8)){confirm(sent,token,item,count+1,before,wanted,unique,played);return;}
            update();
            if(buffering)a.tell("播放器仍在缓冲");
            else if(match)a.tell(st!=null&&st.getState()==PlaybackState.STATE_PAUSED?"已选中，当前暂停":"已选中，播放器未开始播放");
            else if(after.isEmpty()||before.isEmpty())a.tell("播放器未返回足够的曲目信息");
            else if(after.equals(before))a.tell("播放器仍显示原曲，请刷新队列");
            else a.tell("曲目信息已变化，无法核对目标歌曲");
            }catch(RuntimeException disconnected){a.tell("播放连接中断，请重新选择");}
        },count==0?250:count<3?400:850);
    }
    void cancelSelection(){playerResumed=false;ticket++;lookup.close();}
    void releaseHiddenArt(){
        if(coverVisible())return;
        face.finishCover();face.dropCover();art=null;
    }
    private boolean coverVisible(){return face.isShown()||a.wingPage&&a.screen==0&&!a.wing.wide();}
    void detach(){lookup.close();face.finishCover();
        if(morph!=null)morph.finish();
        if(progressFade!=null)progressFade.finish();
        if(listening){
            try{a.getSystemService(MediaSessionManager.class).removeOnActiveSessionsChangedListener(sessionListener);}
            catch(RuntimeException ignored){}
            listening=false;
        }
        selected="";directory.close();checkedPkg=null;lastCheck=0;ticket++;if(dialog!=null){dialog.dismiss();dialog=null;}dragging=null;current=null;}
    private final PlayShape shape=new PlayShape();
    private PressFeedback.Tween morph;
    private float playing;
    private long trackChanged;
    private static final class PlayShape extends android.graphics.drawable.Drawable {
        final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        final android.graphics.Path path=new android.graphics.Path();
        float phase;
        void drawGlyph(android.graphics.Canvas c,float x,float y,float size,int color){
            paint.setColor(color);int save=c.save();c.translate(x,y);c.scale(size/24,size/24);
            c.translate(DeckTiming.playOffset(phase),0);
            float gap=phase*2.5f,outer=8-phase;
            path.rewind();
            path.moveTo(-outer,-10);path.lineTo(-gap,-5-5*phase);
            path.lineTo(-gap,5+5*phase);path.lineTo(-outer,10);path.close();
            path.moveTo(gap,-5-5*phase);path.lineTo(8-phase,-10*phase);
            path.lineTo(8-phase,10*phase);path.lineTo(gap,5+5*phase);path.close();
            c.drawPath(path,paint);c.restoreToCount(save);
        }
        int tint;
        public void draw(android.graphics.Canvas c){
            android.graphics.Rect r=getBounds();
            drawGlyph(c,r.exactCenterX(),r.exactCenterY(),Math.min(r.width(),r.height()),tint);
        }
        public void setAlpha(int n){paint.setAlpha(n);}
        public void setColorFilter(android.graphics.ColorFilter filter){paint.setColorFilter(filter);}
        public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }
    private void playPhase(float value){
        playing=value;shape.phase=value;shape.invalidateSelf();
        if(a.wingPage)a.wing.music();
        if(a.thunderPage)a.thunder.invalidate();
        if(a.mistPage&&a.mist!=null)a.mist.mediaChanged();
    }
    private void icon(boolean active){
        boolean first=a.play.getContentDescription()==null;
        a.play.setContentDescription(active?"暂停":"播放");
        if(first){
            shape.tint=a.skins.colors.ink;
            android.graphics.drawable.LayerDrawable base=a.centerIcon(13,shape.tint,25,a.skins.colors.accent);
            base.setDrawable(1,shape);a.play.setBackground(base);
        }
        float from=playing,to=active?1:0;
        if(morph==null)morph=new PressFeedback.Tween(a.background);
        morph.stop();
        if(first||!visiblePlayer())playPhase(to);
        else morph.start(185,t->playPhase(DeckTiming.mix(from,to,t)),()->playPhase(to));
    }
    private boolean visiblePlayer(){
        return face.isShown()||a.screen==0&&a.wingPage&&!a.wing.wide()||a.thunderPage||a.screen==0&&a.mistPage&&a.mist!=null&&a.mist.isShown();
    }
    void mistIcon(android.graphics.Canvas c,int color){shape.drawGlyph(c,1387,565,34,color);}
    float trackPhase(){
        if(trackChanged==0||!PressFeedback.enabled(a.background))return 1;
        return DeckTiming.ease(SystemClock.uptimeMillis()-trackChanged,a.motion.ms(240));
    }
    android.graphics.Bitmap mistCover(){return art;}
    void mistSleeveReady(android.graphics.Bitmap sleeve){
        if(a.skins.colors.id==Palette.MIST&&!a.skins.colors.photo&&art==null)face.setCover(sleeve,false);
    }
    void castPage(CastPage p,boolean full){
        View list=sourceList();
        p.split=!full||list!=null&&list.getVisibility()==View.VISIBLE;
        p.title=mistTitle();p.subtitle=mistArtist();
        p.image=a.mistPage&&a.mist!=null?a.mist.musicCover(false):mistCover();
        if(a.wingPage&&full&&p.image==null)p.image=a.vinyl();
        p.progress=mistProgress();p.playing="暂停".equals(a.play.getContentDescription());
        face.castPage(p);
        if(!full)return;
        for(TextView source:sourceButtons.values()){
            if(CastViews.text(source).isEmpty())continue;
            if(source.isSelected())p.index=p.items.size;
            CastPage.Cell cell=p.items.add(source.getText(),"",source.isSelected());
            cell.icon=source.getCompoundDrawables()[0];
        }
        CastViews.labels(p.actions,links);
    }
    String mistTitle(){return title.getText().toString();}
    String mistArtist(){return subtitle.getText().toString();}
    private float mistPosition;
    private PressFeedback.Tween progressFade;
    float mistProgress(){return mistPosition;}
    void update(){
        boolean allowed=a.allowed();
        Session selectedSession=session(allowed);
        MediaController next=selectedSession==null?null:selectedSession.controller;
        PlaybackState state=selectedSession==null?null:selectedSession.state;
        boolean sameSession=same(next);
        boolean idle=next==null&&current==null;
        if(!sameSession){
            dragging=null;
            if(current!=null){
                ticket++;lastCheck=0;checkedPkg=null;
                if(dialog instanceof QueueSheet&&dialog.isShowing())dialog.dismiss();
            }
        }
        current=next;
        android.media.MediaDescription desc=null;
        long duration=0;
        try{
            MediaMetadata data=next==null?null:next.getMetadata();
            if(data!=null){
                desc=data.getDescription();
                duration=data.getLong(MediaMetadata.METADATA_KEY_DURATION);
            }
        }catch(RuntimeException disconnected){/* Retry on the next refresh. */}
        boolean active=state!=null&&state.getState()==PlaybackState.STATE_PLAYING;
        markSource(next,active);
        long actions=state==null?0:state.getActions();
        if(active)lastPlayed=next.getPackageName();
        String name=players.get(next==null?ShellPolicy.filter(a.screen,selected):next.getPackageName());
        CharSequence track=desc!=null&&desc.getTitle()!=null?desc.getTitle():name==null?"音乐":name;
        boolean changed=!android.text.TextUtils.equals(track,title.getText());
        PressFeedback.text(title,track);
        CharSequence artist=desc==null?null:desc.getSubtitle();
        String info=next==null?(allowed?"暂无播放":"请授权播放控制"):
            android.text.TextUtils.isEmpty(artist)?(active?"正在播放":"已暂停"):artist.toString();
        if(!info.contentEquals(subtitle.getText())){
            subtitle.setText(info);a.motion.reveal(subtitle,true);
        }
        if(changed){
            a.motion.reveal(title,true);
            if(a.mistPage&&a.screen==0)trackChanged=SystemClock.uptimeMillis();
        }
        String label=active?"暂停":"播放";
        if(!label.equals(a.play.getContentDescription())){
            icon(active);
        }
        android.graphics.Bitmap image=desc==null?null:desc.getIconBitmap();
        // MediaSession can deliver a fresh Bitmap object for every progress update.
        // Only a track change should restart the crossfade. A late higher-quality
        // image can still replace the current one without flashing the old crop.
        String id=desc==null?null:desc.getMediaId();
        String performer=artist==null?null:artist.toString();
        boolean sameTrack=sameSession&&!changed&&Objects.equals(id,coverId)
            &&Objects.equals(performer,coverArtist);
        if(!sameTrack&&(!idle||changed))trackRevision++;
        coverId=id;coverArtist=performer;
        if(image!=null&&image.isRecycled())image=null;
        if(image==null&&sameTrack&&art!=null&&!art.isRecycled())image=art;
        if(image!=art||face.needsCover()){
            boolean fade=image!=null&&(!sameTrack||art==null);
            art=image;
            face.setCover(image==null?a.vinyl():image,fade);
        }
        if(a.screen==2){
            String pkg=next==null?selected:next.getPackageName();
            long now=SystemClock.elapsedRealtime();
            if(!Objects.equals(pkg,checkedPkg)||lastCheck==0||now-lastCheck>=4500){
                checkedPkg=pkg;lastCheck=now;hasQueue=false;hasDirectory=false;
                try{
                    List<MediaSession.QueueItem> list=next==null?null:next.getQueue();
                    hasQueue=list!=null&&!list.isEmpty();
                    hasDirectory=directory.supported(pkg);
                }catch(RuntimeException ignored){}
            }
            boolean search=(actions&PlaybackState.ACTION_PLAY_FROM_SEARCH)!=0;
            int mask=QueueRoute.buttons(hasQueue,hasDirectory,search,allowed);
            browseButton.setVisibility((mask&QueueRoute.BROWSE)!=0?View.VISIBLE:View.GONE);
            searchButton.setVisibility((mask&QueueRoute.SEARCH)!=0?View.VISIBLE:View.GONE);
            action.setVisibility((mask&QueueRoute.MAIN)!=0?View.VISIBLE:View.GONE);
            PressFeedback.text(action,!allowed?"连接播放控制":hasQueue?"播放队列":next==null?"等待播放器 · 刷新":"仅支持播放控制");
            boolean enabled=!allowed||hasQueue||next==null;
            action.setEnabled(enabled);action.setAlpha(enabled?1f:.78f);
        }else{
            browseButton.setVisibility(View.GONE);searchButton.setVisibility(View.GONE);
            action.setVisibility(View.VISIBLE);action.setEnabled(true);action.setAlpha(1f);PressFeedback.text(action,next==null?"选择播放器":active?"正在播放 · "+name:"播放来源 · "+name);
        }
        long pos=state==null?-1:ShellPolicy.playbackPosition(state.getPosition(),duration,active,
            state.getLastPositionUpdateTime(),SystemClock.elapsedRealtime(),state.getPlaybackSpeed());
        face.setStatus(name,active,pos,duration);
        if(a.thunderPage)a.thunder.invalidate();
        if(a.screen==0&&a.mist!=null)a.mist.mediaChanged();
        if(dragging==null){
            seek.setEnabled(duration>0&&(actions&PlaybackState.ACTION_SEEK_TO)!=0);
            int target=duration>0?(int)Math.max(0,Math.min(1000,1000d*pos/duration)):0;
            boolean smooth=active&&!changed&&target>seek.getProgress()&&target-seek.getProgress()<40;
            seek.setProgress(target,smooth&&PressFeedback.enabled(seek));
            if(a.mistPage&&a.screen==0&&smooth&&PressFeedback.enabled(a.background)){
                float start=mistProgress();
                if(progressFade==null)progressFade=new PressFeedback.Tween(a.background);
                progressFade.start(280,t->{mistPosition=DeckTiming.mix(start,target/1000f,t);a.mist.mediaChanged();},
                    ()->{mistPosition=target/1000f;a.mist.mediaChanged();});
            }else{
                if(progressFade!=null)progressFade.stop();mistPosition=target/1000f;
            }
        }
        if(a.wingPage)a.wing.music();
    }
}
