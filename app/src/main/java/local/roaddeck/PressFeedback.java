package local.roaddeck;

import android.animation.ValueAnimator;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.graphics.drawable.Drawable;
import android.util.StateSet;

/** Neutral momentary feedback. Selection belongs to the individual control,
 * never to this overlay. Use one instance per View, including recycled rows. */
final class PressFeedback {
    private PressFeedback(){}
    static final int DOWN=80, UP=150, PAGE=170, ENTER=160, EXIT=100, PANEL=190;
    static final float PRESSED=.985f;
    static final PathInterpolator EASE=new PathInterpolator(.2f,0f,0f,1f);

    static boolean enabled(View v){
        if(v==null||!(v.getContext() instanceof Main))return false;
        Main a=(Main)v.getContext();
        return a.dashboardActive()&&!a.isFinishing()&&!a.isDestroyed()&&a.motion.enabled()
            &&v.isShown()&&v.getWindowVisibility()==View.VISIBLE&&ValueAnimator.areAnimatorsEnabled();
    }

    static boolean themed(View v){return enabled(v)&&((Main)v.getContext()).motion.themes();}
    static void text(android.widget.TextView view,CharSequence value){
        if(!android.text.TextUtils.equals(view.getText(),value))view.setText(value);
    }

    /** A short visual transition. Detach or hide always applies the final state. */
    static final class Tween implements View.OnAttachStateChangeListener {
        private final View target;
        private ValueAnimator anim;
        private Runnable done;
        Tween(View view){target=view;}
        boolean active(){return anim!=null;}
        void stop(){
            target.removeOnAttachStateChangeListener(this);
            if(anim!=null){
                anim.removeAllListeners();anim.removeAllUpdateListeners();anim.cancel();
                anim=null;done=null;
            }
        }
        void finish(){
            Runnable end=done;stop();if(end!=null)end.run();
        }
        void start(int ms,java.util.function.Consumer<Float> draw,Runnable end){
            start(ms,EASE,draw,end);
        }
        void start(int ms,android.animation.TimeInterpolator curve,java.util.function.Consumer<Float> draw,Runnable end){
            stop();
            if(!enabled(target)){end.run();return;}
            target.addOnAttachStateChangeListener(this);done=end;
            anim=ValueAnimator.ofFloat(0,1);
            anim.setDuration(((Main)target.getContext()).motion.ms(ms));anim.setInterpolator(curve);
            anim.addUpdateListener(v->{if(enabled(target))draw.accept(v.getAnimatedFraction());else finish();});
            anim.addListener(new android.animation.AnimatorListenerAdapter(){
                @Override public void onAnimationEnd(android.animation.Animator v){
                    if(anim==v){target.removeOnAttachStateChangeListener(Tween.this);anim=null;done=null;end.run();}
                }
            });
            anim.start();
        }
        @Override public void onViewDetachedFromWindow(View v){finish();}
        @Override public void onViewAttachedToWindow(View v){}
    }

    static final class StatusColor {
        final android.widget.TextView label;
        private final Tween tween;
        private int key;
        StatusColor(android.widget.TextView t,int initial){label=t;tween=new Tween(t);key=initial;}
        void set(int color){
            if(color==key)return;
            key=color;
            Main host=(Main)label.getContext();
            int from=label.getCurrentTextColor(),to=host.skins.colors.tint(color);
            host.skins.text(label,color);
            if(from==to){tween.stop();return;}
            label.setTextColor(from);
            tween.start(200,t->label.setTextColor(Palette.mix(from,to,t)),
                ()->label.setTextColor(host.skins.colors.tint(key)));
        }
    }

    // Follow drawable state so keyboard, touch cancellation and scrolling share feedback.
    // Never intercept touch events or replace a control's click / long-click listener.
    static final android.animation.TimeInterpolator SPRING=DeckTiming::spring;
    private static final class Press implements View.OnAttachStateChangeListener {
        private View target;
        private ValueAnimator animation;
        private boolean down;
        private float amount;
        private void apply(float value){
            amount=Math.max(0,value);
            if(target!=null){
                float scale=1-(1-PRESSED)*value;
                float squeeze=((Main)target.getContext()).motion.light()?0:.009f*value;
                target.setScaleX(scale+squeeze);target.setScaleY(scale-squeeze);
            }
        }

        void change(android.graphics.drawable.Drawable layer,boolean pressed){
            if(down==pressed)return;
            View v=layer.getCallback() instanceof View?(View)layer.getCallback():null;
            if(v==null||!v.isEnabled()||v.getForeground()!=layer||!enabled(v)
                ||(v.getClass()==View.class&&v.getBackground()==null)){
                reset();return;
            }
            if(target==null){target=v;v.addOnAttachStateChangeListener(this);}
            down=pressed;
            if(animation!=null)animation.cancel();
            animation=ValueAnimator.ofFloat(amount,pressed?1f:0f);
            DeckMotion mode=((Main)v.getContext()).motion;
            animation.setDuration(mode.ms(pressed?DOWN:mode.light()?UP:195));
            animation.setInterpolator(pressed||mode.light()?EASE:SPRING);
            animation.addUpdateListener(anim->{
                if(v.getForeground()!=layer||!enabled(v)){reset();return;}
                apply((float)anim.getAnimatedValue());
            });
            animation.start();
        }
        void reset(){
            down=false;amount=0;
            if(animation!=null){animation.cancel();animation=null;}
            if(target!=null){
                target.setScaleX(1);target.setScaleY(1);target.invalidate();
                target.removeOnAttachStateChangeListener(this);target=null;
            }
        }
        public void onViewAttachedToWindow(View v){}
        public void onViewDetachedFromWindow(View v){reset();}
    }
    // Touch targets may span an entire instrument or map. Only animate the
    // control itself. Never paint the target rectangle into a phone or cast frame.
    static void attach(View view){attach(view,true);}
    static void attach(View view,boolean active){
        view.setDefaultFocusHighlightEnabled(false);
        Drawable old=view.getForeground();
        if(old instanceof KeyLayer){
            if(active)return;
            old.jumpToCurrentState();
        }
        view.setForeground(active?new KeyLayer(view.getResources().getDisplayMetrics().density):null);
    }

    private static final int[] DOWN_STATE={android.R.attr.state_enabled,android.R.attr.state_pressed};
    private static final int[] FOCUS_STATE={android.R.attr.state_enabled,android.R.attr.state_focused};
    static final class KeyLayer extends Drawable {
        private final Press press=new Press();
        private final android.graphics.Paint ink=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final float density;
        private boolean focused;
        private int opacity=255;
        KeyLayer(float density){this.density=density;}
        @Override public boolean isStateful(){return true;}
        @Override protected boolean onStateChange(int[] state){
            boolean down=StateSet.stateSetMatches(DOWN_STATE,state);
            press.change(this,down);
            boolean next=!down&&StateSet.stateSetMatches(FOCUS_STATE,state);
            if(focused==next)return false;
            focused=next;invalidateSelf();return true;
        }
        @Override public void draw(android.graphics.Canvas canvas){
            if(!focused||opacity==0)return;
            if(getCallback() instanceof View&&((View)getCallback()).isInTouchMode())return;
            // A short, high-contrast keyboard marker, independent of five-key navigation.
            android.graphics.Rect b=getBounds();
            if(b.isEmpty())return;
            float u=Math.min(density,Math.min(b.height()/10f,b.width()/24f));
            float x=b.exactCenterX(),y=b.bottom-4*u;
            ink.setColor(0xff112332);ink.setAlpha(opacity);
            canvas.drawRoundRect(x-10*u,y-2*u,x+10*u,y+2*u,2*u,2*u,ink);
            ink.setColor(0xff57e9d0);ink.setAlpha(opacity);
            canvas.drawRoundRect(x-9*u,y-u,x+9*u,y+u,u,u,ink);
        }
        @Override public void jumpToCurrentState(){press.reset();}
        @Override public boolean setVisible(boolean visible,boolean restart){
            if(!visible)press.reset();
            return super.setVisible(visible,restart);
        }
        @Override public void setAlpha(int value){opacity=value;invalidateSelf();}
        @Override public void setColorFilter(android.graphics.ColorFilter f){ink.setColorFilter(f);invalidateSelf();}
        @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }

    // Keep the round media artwork clipped without shrinking the hit target.
    static void roundMedia(android.view.View key,float radiusFraction){
        attach(key);
        key.setOutlineProvider(new android.view.ViewOutlineProvider(){
            @Override public void getOutline(android.view.View v,android.graphics.Outline out){
                int w=v.getWidth(),h=v.getHeight();
                int r=Math.round(Math.min(w,h)*radiusFraction);
                if(r<=0){out.setEmpty();return;}
                out.setOval(w/2-r,h/2-r,w/2+r,h/2+r);
            }
        });
        key.setClipToOutline(true);
    }
}
