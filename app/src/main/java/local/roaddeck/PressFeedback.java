package local.roaddeck;

import android.animation.ValueAnimator;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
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
        private void apply(android.graphics.drawable.Drawable layer,float value){
            amount=Math.max(0,value);layer.invalidateSelf();
            if(target!=null){
                float scale=1-(1-PRESSED)*value;
                float squeeze=((Main)target.getContext()).motion.light()?0:.009f*value;
                target.setScaleX(scale+squeeze);target.setScaleY(scale-squeeze);
            }
        }

        void change(android.graphics.drawable.Drawable layer,boolean pressed){
            if(down==pressed)return;
            View v=layer.getCallback() instanceof View?(View)layer.getCallback():null;
            if(!enabled(v)||v.getForeground()!=layer){
                reset();down=pressed;amount=pressed?1:0;layer.invalidateSelf();return;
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
                apply(layer,(float)anim.getAnimatedValue());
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
    private static final int[] DOWN_STATE={android.R.attr.state_enabled,android.R.attr.state_pressed};
    static StateListDrawable newLayer(){
        StateListDrawable states=new StateListDrawable(){
            private final Press press=new Press();
            @Override protected boolean onStateChange(int[] state){
                if(press!=null)press.change(this,StateSet.stateSetMatches(DOWN_STATE,state));
                return super.onStateChange(state);
            }
            @Override public void draw(android.graphics.Canvas canvas){
                super.draw(canvas);
                if(press.amount>0){
                    Drawable bg=getCallback() instanceof View?((View)getCallback()).getBackground():null;
                    if(bg instanceof ThemeSurface)((ThemeSurface)bg).pressed(canvas,press.amount);
                    else canvas.drawColor(Palette.alpha(Color.WHITE,Math.round(43*press.amount)));
                }
            }
            @Override public boolean setVisible(boolean visible,boolean restart){
                if(!visible&&press!=null)press.reset();
                return super.setVisible(visible,restart);
            }
            @Override public void jumpToCurrentState(){
                super.jumpToCurrentState();
                if(press!=null)press.reset();
            }
        };
        states.addState(new int[]{-android.R.attr.state_enabled},new ColorDrawable(Color.TRANSPARENT));
        states.addState(new int[]{android.R.attr.state_pressed},new ColorDrawable(Color.TRANSPARENT));
        GradientDrawable focus=new GradientDrawable();
        float density=android.content.res.Resources.getSystem().getDisplayMetrics().density;
        focus.setColor(Color.TRANSPARENT);
        focus.setCornerRadius(10*density);
        focus.setStroke(Math.max(1,Math.round(1.5f*density)),0xb3ffffff);
        states.addState(new int[]{android.R.attr.state_focused},focus);
        states.addState(new int[]{android.R.attr.state_hovered},new ColorDrawable(0x0effffff));
        states.addState(StateSet.WILD_CARD,new ColorDrawable(Color.TRANSPARENT));
        return states;
    }

    // Clip the visual feedback only. The original rectangular hit target, keyboard
    // focus and accessibility actions still belong to the button itself.
    static void roundMedia(android.view.View key,float radiusFraction){
        key.setDefaultFocusHighlightEnabled(false);
        key.setForeground(new RoundLayer(radiusFraction));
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
    private static final class RoundLayer extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint ink=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final float fraction;
        private boolean down,hover,focus;
        private int opacity=255;
        private final Press press=new Press();
        RoundLayer(float f){fraction=f;}
        @Override public void jumpToCurrentState(){press.reset();}
        @Override public boolean setVisible(boolean visible,boolean restart){
            if(!visible)press.reset();
            return super.setVisible(visible,restart);
        }
        @Override public boolean isStateful(){return true;}
        @Override protected boolean onStateChange(int[] state){
            boolean enabled=false,pressed=false,hovered=false,focused=false;
            for(int attr:state){
                if(attr==android.R.attr.state_enabled)enabled=true;
                if(attr==android.R.attr.state_pressed)pressed=true;
                if(attr==android.R.attr.state_hovered)hovered=true;
                if(attr==android.R.attr.state_focused)focused=true;
            }
            pressed&=enabled;hovered&=enabled;focused&=enabled;
            if(down==pressed&&hover==hovered&&focus==focused)return false;
            press.change(this,pressed);
            down=pressed;hover=hovered;focus=focused;invalidateSelf();return true;
        }
        @Override public void draw(android.graphics.Canvas canvas){
            if(press.amount==0&&!hover&&!focus)return;
            android.graphics.Rect b=getBounds();
            float r=Math.min(b.width(),b.height())*fraction;
            if(r<=0)return;
            float x=b.exactCenterX(),y=b.exactCenterY();
            if(press.amount>0||hover){
                ink.setStyle(android.graphics.Paint.Style.FILL);
                ink.setColor(android.graphics.Color.WHITE);ink.setAlpha(Math.max(Math.round(48*press.amount),hover?22:0)*opacity/255);
                canvas.drawCircle(x,y,r,ink);
            }
            if(focus){
                float width=Math.max(1f,r*.067f);
                ink.setStyle(android.graphics.Paint.Style.STROKE);ink.setStrokeWidth(width);
                ink.setColor(android.graphics.Color.WHITE);ink.setAlpha(184*opacity/255);
                canvas.drawCircle(x,y,Math.max(0,r-width),ink);
            }
        }
        @Override public void setAlpha(int alpha){opacity=alpha;invalidateSelf();}
        @Override public void setColorFilter(android.graphics.ColorFilter f){ink.setColorFilter(f);invalidateSelf();}
        @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }
}
