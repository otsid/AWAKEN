package local.roaddeck;

import android.app.KeyguardManager;
import android.app.Notification;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.provider.Telephony;
import android.service.notification.StatusBarNotification;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

/** UI thread only. Opt-in is independent of navigation and music authorization. */
final class MessageBanner extends View {
    private static final String OPT="dashboard.messagePreview";
    private static MessageBanner attached;
    private final Main a;
    private final KeyguardManager lock;
    private final PowerManager power;
    private final TextPaint pen=new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface medium=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private final Runnable hide=this::clear;
    private MessagePreview current;
    private String sms;
    private final int[] origin=new int[2],mistOrigin=new int[2];
    private final BroadcastReceiver screenOff=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){clear();}
    };
    MessageBanner(Main host){
        super(host);a=host;
        lock=a.getSystemService(KeyguardManager.class);
        power=a.getSystemService(PowerManager.class);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setFocusable(false);setClickable(false);
        a.background.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(current!=null)layout(0,0,r-l,b-t);
        });
    }
    private boolean opted(){return a.prefs.getBoolean(OPT,false);}
    String state(){return !opted()?"已关闭":a.allowed()?"已开启":"待授权";}
    void sync(){
        if(!a.dashboardActive()||!opted()||!a.allowed()){detach();return;}
        if(attached!=null&&attached!=this)attached.detach();
        if(attached!=this){
            a.registerReceiver(screenOff,new IntentFilter(Intent.ACTION_SCREEN_OFF));
            attached=this;
        }
        try{sms=Telephony.Sms.getDefaultSmsPackage(a);}catch(RuntimeException unavailable){sms=null;}
    }
    void detach(){
        if(attached==this){attached=null;a.unregisterReceiver(screenOff);}
        sms=null;clear();
    }
    static void disconnected(){if(attached!=null)attached.clear();}
    static void removed(StatusBarNotification item){
        if(attached!=null&&attached.current!=null&&item!=null&&attached.current.key.equals(item.getKey()))
            attached.clear();
    }
    static void posted(StatusBarNotification item){
        if(attached==null||item==null)return;
        try{attached.receive(item);}catch(RuntimeException malformed){removed(item);}
    }
    private boolean dashboard(){
        return a.screen==0&&a.dashboardActive()&&!a.isFinishing()&&!a.isDestroyed();
    }
    private void receive(StatusBarNotification item){
        if(!dashboard()||!opted()||!android.os.Process.myUserHandle().equals(item.getUser()))return;
        String app=MessagePreview.source(item.getPackageName(),sms);
        if(app==null)return;
        Notification n=item.getNotification();
        // Casting can keep the dashboard active after SCREEN_OFF, even before the lock timeout.
        if(power==null||!power.isInteractive()||lock==null||lock.isKeyguardLocked()
            ||lock.isDeviceLocked()||!a.allowed()){clear();return;}
        if(n==null||n.extras==null||!MessagePreview.eligible(n.category,item.isOngoing(),
            (n.flags&Notification.FLAG_GROUP_SUMMARY)!=0,n.visibility==Notification.VISIBILITY_SECRET,
            System.currentTimeMillis()-item.getPostTime())){removed(item);return;}
        Bundle extras=n.extras;
        CharSequence sender=extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence body=extras.getCharSequence(Notification.EXTRA_TEXT);
        if(TextUtils.isEmpty(body))body=extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
        // MessagingStyle can put a conversation title in EXTRA_TITLE. Use its latest message.
        android.os.Parcelable[] messages=extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        if(messages!=null&&messages.length>0&&messages[messages.length-1] instanceof Bundle){
            Bundle last=(Bundle)messages[messages.length-1];
            CharSequence author=last.getCharSequence("sender");
            if(android.os.Build.VERSION.SDK_INT>=28&&last.get("sender_person") instanceof android.app.Person)
                author=((android.app.Person)last.get("sender_person")).getName();
            if(!TextUtils.isEmpty(author))sender=author;
            if(last.containsKey("text"))body=last.getCharSequence("text");
        }
        MessagePreview next=MessagePreview.fromNotification(item.getKey(),app,sender,body,SystemClock.elapsedRealtime());
        // An in-place update can retract the content without a removal callback.
        if(next==null){removed(item);return;}
        show(next);
    }
    private void show(MessagePreview next){
        if(!dashboard()||next.same(current))return;
        if(current==null){
            layout(0,0,a.background.getWidth(),a.background.getHeight());
            a.background.getOverlay().add(this);
        }
        current=next;invalidate();
        a.timer.removeCallbacks(hide);a.timer.postDelayed(hide,MessagePreview.DURATION);
    }
    void clear(){
        if(current==null)return;
        current=null;
        a.timer.removeCallbacks(hide);
        a.background.getOverlay().remove(this);
    }
    void settings(){
        boolean on=opted(),granted=a.allowed();
        DriveDialog.Builder menu=new DriveDialog.Builder(a).setTitle("仪表消息提醒")
            .setMessage("在标准页、大仪表及其投屏上短暂显示微信、QQ、TIM、企业微信和默认短信应用的新通知，包括发送人和一行正文。车机上的人也能看到。\n\n系统通知使用权覆盖全部通知。此功能不补读历史，不保存消息，不上传到服务器。锁屏时不显示真实消息。")
            .setNegativeButton("取消",null);
        if(on&&!granted)menu.setNeutralButton("重新授权",(d,i)->
            a.open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        else menu.setNeutralButton("预览示例",(d,i)->{
                a.go(0);
                a.timer.postDelayed(()->show(MessagePreview.fromNotification("demo","微信 · 示例","小林",
                    "我到咖啡店了，停车后见。",SystemClock.elapsedRealtime())),450);
            });
        if(on)menu.setPositiveButton("关闭提醒",(d,i)->{
            a.prefs.edit().putBoolean(OPT,false).apply();detach();a.settings.refresh();
        });
        else menu.setPositiveButton(granted?"开启提醒":"同意并去授权",(d,i)->{
            if(!a.visible){a.tell("请在手机上开启消息提醒");return;}
            a.prefs.edit().putBoolean(OPT,true).apply();sync();a.settings.refresh();
            if(!a.allowed())a.open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        });
        menu.show();
    }
    @Override protected void onDraw(Canvas canvas){
        paintBanner(canvas,getWidth(),getHeight(),a.background.getPaddingRight(),a.background.getPaddingTop(),false);
    }
    // The ordinary dashboard and Link copy the overlay with the window. Dedicated
    // AE5 layouts are composed separately, on this same UI thread.
    void cast(Canvas canvas,int width,int height){
        if(current!=null)paintBanner(canvas,width,height,0,0,true);
    }
    private void paintBanner(Canvas c,int width,int height,int right,int top,boolean cast){
        MessagePreview m=current;
        if(m==null||!dashboard()||SystemClock.elapsedRealtime()>=m.until||width<=0||height<=0)return;
        if(a.mistPage&&a.mist!=null&&a.mist.isShown()&&a.mist.getWidth()>0&&a.mist.getHeight()>0){
            int restore=c.save();
            if(cast)c.scale(width/1584f,width/1584f);
            else{
                getLocationInWindow(origin);a.mist.getLocationInWindow(mistOrigin);
                c.translate(mistOrigin[0]-origin[0],mistOrigin[1]-origin[1]);
                c.scale(a.mist.getWidth()/1584f,a.mist.getHeight()/720f);
            }
            mistIsland(c,m,cast);c.restoreToCount(restore);return;
        }
        float unit=Math.min(width/640f,height/360f);
        float w=Math.min(width*.82f,292*unit),x=width-right-w-10*unit,y=top+7*unit;
        Palette p=a.skins.colors;
        int save=c.save();
        c.translate(Math.max(0,x),y);c.scale(unit,unit);w/=unit;
        int radius=p.radius(14);
        pen.setStyle(Paint.Style.FILL);pen.setColor(Palette.alpha(p.panel,249));
        c.drawRoundRect(0,0,w,53,radius,radius,pen);
        pen.setColor(Palette.alpha(p.settingsAccent(),120));pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(1);
        c.drawRoundRect(.5f,.5f,w-.5f,52.5f,radius,radius,pen);
        pen.setStyle(Paint.Style.FILL);pen.setColor(p.settingsAccent());
        c.drawCircle(15,16,3.2f,pen);
        pen.setTypeface(medium);pen.setTextSize(12);
        c.drawText(m.app,24,20,pen);
        float offset=34+pen.measureText(m.app);
        pen.setColor(p.tint(0xfffffaf1));
        line(c,m.sender,offset,20,w-offset-12);
        pen.setTypeface(Typeface.DEFAULT);pen.setTextSize(15);
        line(c,m.body,12,42,w-24);
        c.restoreToCount(save);
    }
    private void mistIsland(Canvas c,MessagePreview m,boolean cast){
        long remaining=Math.max(0,m.until-SystemClock.elapsedRealtime());
        boolean animate=PressFeedback.themed(a.mist);
        float enter=animate?DeckTiming.ease(MessagePreview.DURATION-remaining,230):1;
        // An opaque backing covers the date, weather and multi-line GPS status, never the clock or charge.
        pen.setStyle(Paint.Style.FILL);pen.setColor(0xfff4f0e9);
        c.drawRect(325,5,805,92,pen);
        pen.setColor(0xff25211e);
        float inset=(1-enter)*89;
        c.drawRoundRect(330+inset,18,799-inset,86,34,34,pen);
        if(enter>=1){
            pen.setTypeface(medium);pen.setTextSize(19);pen.setColor(0xffa0e7c7);
            line(c,m.app,352,59,116);
            float start=352+Math.min(116,pen.measureText(m.app))+14;
            pen.setColor(0xfffffdf8);
            if(!m.sender.isEmpty()){
                line(c,m.sender,start,59,111);
                start+=Math.min(111,pen.measureText(m.sender))+15;
            }
            pen.setColor(0xfff2e9df);pen.setTypeface(Typeface.DEFAULT);
            line(c,m.body,start,59,778-start);
            if(animate){
                pen.setColor(0xff89c6a6);
                c.drawRoundRect(363,81,363+403f*remaining/MessagePreview.DURATION,85,2,2,pen);
            }
        }
        if(!cast&&animate)postInvalidateDelayed(enter<1?24:100);
    }
    private void line(Canvas c,String value,float x,float y,float width){
        c.drawText(TextUtils.ellipsize(value,pen,width,TextUtils.TruncateAt.END).toString(),x,y,pen);
    }
}
