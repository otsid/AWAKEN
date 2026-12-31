package local.roaddeck;

import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.drawable.ColorDrawable;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;

/** Illustrative values live only in this view. No connection, player or location request. */
final class DialPreview extends View {
    private final Palette theme;
    private final Main owner;
    private final DuskDial dusk;
    private final ThunderHome thunder;
    private final LightwingArt wing;
    private final LightwingArt.Data sample;
    private final ThemeCluster ktm;
    private long start;
    private boolean manual;
    DialPreview(Main a,Palette p){
        super(a);theme=p;owner=a;
        wing=p.id==Palette.WING?new LightwingArt(a.getAssets()):null;
        sample=wing==null?null:LightwingArt.demo();
        thunder=p.id==Palette.THUNDER?new ThunderHome(a,null,null):null;
        dusk=p.id==Palette.DUSK?new DuskDial():null;
        ktm=p.id==Palette.SPORT?new ThemeCluster(a,null,null):null;
        setContentDescription(Palette.NAMES[p.id]+" · 示例仪表");
    }
    void paint(Canvas c,int width,int height,long elapsed,boolean moving){
        float t=elapsed/1000f;
        if(wing!=null){
            sample.speed=moving?Math.round(26+20*DuskMotion.ease((t-.4f)/2)+27*DuskMotion.ease((t-3)/3)-49*DuskMotion.ease((t-8)/2.5f)):46;
            sample.peak=moving&&t>=6?73:Math.max(68,sample.speed);
            sample.watts=t>=8&&t<10.5f?-1020:sample.speed>65?4680:1350;
            sample.power=sample.watts<0?"-1.02 kW":sample.watts>2000?"4.68 kW":"1.35 kW";
            sample.day=manual?owner.prefs.getBoolean("wing.day",false):t>=10.5f;
            sample.single=owner.prefs.getBoolean("wing.stars",false);
            wing.draw(c,width,height,sample,manual||t>=3,elapsed,moving);
            return;
        }
        if(thunder!=null){
            int speed=ThunderMotion.previewSpeed(elapsed);
            int w=Math.min(width,Math.round(height*2.2f)),h=Math.round(w/2.2f);
            c.save();c.translate((width-w)*.5f,(height-h)*.5f);
            int frame=moving?ThunderMotion.frame(elapsed,true):-1;
            thunder.drawScene(c,w,h,theme,moving?speed:68,elapsed,moving,this,frame);
            c.restore();
            return;
        }
        float accel=DuskMotion.ease((t-1.25f)/3.9f),brake=DuskMotion.ease((t-5.6f)/2.4f);
        int speed=Math.round(72*accel-38*brake);
        if(dusk!=null){
            float cold=DuskMotion.ease((t-5.6f)/.42f)*(1-DuskMotion.ease((t-7.53f)/.45f));
            float split=DuskMotion.ease((t-8)/.35f)*(1-DuskMotion.ease((t-12.3f)/.4f));
            dusk.draw(owner,c,width,height,speed,RideWindow.fraction(speed),theme,elapsed,
                BatteryReadout.EMPTY,moving?DuskMotion.ease(t/1.15f):1,split,t<10.4f?1:2,cold,true,false,t<10.4f?1:DuskMotion.ease((t-10.4f)/.31f));
        }else{
            int h=Math.min(height,Math.round(width*.36f));
            c.save();c.translate(0,(height-h)*.5f);ktm.preview(c,width,h,speed,theme);c.restore();
        }
    }
    private void restart(){
        if(thunder!=null)thunder.releaseShot();
        start=0;manual=false;invalidate();
    }
    @Override protected void onDetachedFromWindow(){
        if(thunder!=null)thunder.releaseShot();
        super.onDetachedFromWindow();
    }
    @Override protected void onDraw(Canvas c){
        boolean enabled=PressFeedback.themed(this);
        long now=SystemClock.elapsedRealtime();
        if(start==0)start=now;
        long t=enabled?now-start:4800;
        paint(c,getWidth(),getHeight(),t,enabled);
        if(enabled&&t<(thunder==null?13000:2*ThunderMotion.SHOT_MS))postInvalidateOnAnimation();
    }
    private void wingChoice(Main a,LinearLayout row,String key,String yes,String no){
        TextView choice=a.button(a.prefs.getBoolean(key,false)?yes:no,0x254dbee0,Main.WHITE,v->{
            boolean on=!a.prefs.getBoolean(key,false);
            a.prefs.edit().putBoolean(key,on).apply();
            ((TextView)v).setText(on?yes:no);manual=true;
            // Replay the acceleration immediately, even after the original preview ended.
            start=SystemClock.elapsedRealtime()-3000;invalidate();
        });
        choice.setContentDescription("大仪表切换"+yes+"或"+no);
        a.add(row,choice,0,65);
    }
    static void show(Main a,int id){
        Dialog dialog=new Dialog(a,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        Window w=dialog.getWindow();w.setBackgroundDrawable(new ColorDrawable(Palette.BASE[id]));
        w.getDecorView().setSystemUiVisibility(5894);
        LinearLayout root=a.box(false,0,5),row=a.box(true,0,0);
        root.setPadding(a.dp(25),a.dp(5),a.dp(25),a.dp(9));
        DialPreview scene=new DialPreview(a,new Palette(id,id==a.skins.colors.id?a.skins.colors.accent:0,false,false));
        a.add(root,row,0,46);
        a.add(row,a.label(Palette.NAMES[id]+"  /  示例数据",16,Main.WHITE),1,0);
        if(id==Palette.WING){
            scene.wingChoice(a,row,"wing.day","日间","夜间");
            scene.wingChoice(a,row,"wing.stars","单束","多束");
        }
        TextView replay=a.button("重播",0x24ffc68a,Main.MINT,v->scene.restart());
        replay.setEnabled(a.motion.themes()&&android.animation.ValueAnimator.areAnimatorsEnabled());
        if(!replay.isEnabled())replay.setText("动效已关闭");
        a.add(row,replay,0,109);
        a.add(row,a.button("关闭",0x18ffffff,Main.WHITE,v->dialog.dismiss()),0,80);
        a.add(root,scene,1,0);dialog.setContentView(root);w.setLayout(-1,-1);dialog.show();
    }
}
