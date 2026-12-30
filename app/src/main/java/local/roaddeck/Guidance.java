package local.roaddeck;

import android.app.Notification;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** A single visible-activity consumer. Never store a Notification or route text on disk. */
final class Guidance {
    interface Consumer { void showGuide(Hint item); }
    static final class Hint {
        final String key, source, head, body;
        final long time;
        Hint(String key, String source, String head, String body) {
            this.key=key; this.source=source; this.head=head; this.body=body;
            time=SystemClock.elapsedRealtime();
        }
    }
    private static NotificationListenerService service;
    private static Consumer consumer;
    private static Hint last;
    private static String source(String pkg) {
        if("com.autonavi.minimap".equals(pkg)) return "高德地图";
        if("com.baidu.BaiduMap".equals(pkg)) return "百度地图";
        if("com.google.android.apps.maps".equals(pkg)) return "Google 地图";
        return null;
    }
    private static String clean(CharSequence s) {
        if(s==null) return "";
        return s.subSequence(0,Math.min(96,s.length())).toString().replace('\n',' ').trim();
    }
    static void attach(Consumer target) {
        consumer=target;
        last=null;
        if(target!=null) { target.showGuide(null); scan(); }
    }
    static void detach(Consumer target) {
        if(consumer==target){ consumer=null; last=null; }
    }
    static void connected(NotificationListenerService s) { service=s; scan(); }
    static void disconnected(NotificationListenerService s) {
        if(service==s){service=null; clear();}
    }
    private static void scan() {
        if(consumer==null || service==null) return;
        try {
            StatusBarNotification[] items=service.getActiveNotifications();
            if(items!=null) for(StatusBarNotification item:items) {
                long age=System.currentTimeMillis()-item.getPostTime();
                if(age>=0 && age<60000) posted(item);
            }
        } catch(SecurityException | IllegalStateException ignored) { clear(); }
    }
    static void posted(StatusBarNotification item) {
        if(consumer==null || item==null) return;
        String name=source(item.getPackageName());
        if(name==null)return;
        Notification n=item.getNotification();
        if(n==null || !Notification.CATEGORY_NAVIGATION.equals(n.category) || n.extras==null){ removed(item);return; }
        try {
            Bundle e=n.extras;
            String title=clean(e.getCharSequence(Notification.EXTRA_TITLE));
            String text=clean(e.getCharSequence(Notification.EXTRA_TEXT));
            if(text.isEmpty())text=clean(e.getCharSequence(Notification.EXTRA_BIG_TEXT));
            if(title.isEmpty()){title=text;text="";}
            if(title.isEmpty()){removed(item);return;}
            last=new Hint(item.getKey(),name,title,text);
            consumer.showGuide(last);
        } catch(RuntimeException malformed) { removed(item); }
    }
    static void removed(StatusBarNotification item) {
        if(last!=null && item!=null && last.key.equals(item.getKey())) clear();
    }
    static void tick() {
        if(last!=null && SystemClock.elapsedRealtime()-last.time>60000)clear();
    }
    private static void clear() {last=null;if(consumer!=null)consumer.showGuide(null);}
    private Guidance(){}
}
