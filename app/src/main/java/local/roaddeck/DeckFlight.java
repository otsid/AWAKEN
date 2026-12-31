package local.roaddeck;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.*;

/** Theme preview only. Never capture a window, map, account or vehicle page. */
final class DeckFlight extends Drawable {
    private final Main a;
    private final RectF from=new RectF(),to=new RectF(),frame=new RectF();
    private final Path clip=new Path();
    private final int[] pos=new int[2];
    private View preview;
    private PressFeedback.Tween tween;
    private int generation;
    private float phase;
    DeckFlight(Main host){a=host;}
    void preview(View thumb){preview=thumb;}
    private boolean eligible(){
        return a.visible&&!a.casting()&&a.motion.rich()&&PressFeedback.enabled(a.background);
    }
    private void bounds(View v,RectF out){
        v.getLocationInWindow(pos);
        float w=v.getWidth(),h=v.getHeight();
        for(View node=v;node!=null;){
            w*=node.getScaleX();h*=node.getScaleY();
            ViewParent parent=node.getParent();
            node=parent instanceof View?(View)parent:null;
        }
        out.set(pos[0],pos[1],pos[0]+w,pos[1]+h);
        a.background.getLocationInWindow(pos);out.offset(-pos[0],-pos[1]);
    }
    void capture(int old,int next){
        View thumb=preview;cancel();
        if(old==10&&next==0&&thumb!=null&&thumb.isShown()&&eligible()&&a.motion.themes()){
            bounds(thumb,from);preview=thumb;
        }
    }
    boolean start(View row){
        if(preview==null)return false;
        int ticket=generation;
        a.background.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
            public boolean onPreDraw(){
                a.background.getViewTreeObserver().removeOnPreDrawListener(this);
                if(ticket!=generation)return true;
                if(!eligible()||from.isEmpty()){cancel();return true;}
                bounds(a.wingPage?a.wing:a.mistPage?a.mist:a.gauges,to);
                if(to.isEmpty()){cancel();return true;}
                if(row.isShown()){
                    row.setAlpha(.8f);row.animate().alpha(1).setDuration(a.motion.ms(175))
                        .setInterpolator(PressFeedback.EASE).start();
                }
                phase=0;setBounds(0,0,a.background.getWidth(),a.background.getHeight());
                a.background.getOverlay().add(DeckFlight.this);
                tween=new PressFeedback.Tween(a.background);
                tween.start(315,t->{
                    if(!eligible()){cancel();return;}
                    phase=t;
                    invalidateSelf();
                },DeckFlight.this::cancel);
                return true;
            }
        });
        return true;
    }
    void cancel(){
        generation++;
        if(tween!=null){
            tween.stop();tween=null;
            a.background.getOverlay().remove(this);
        }
        preview=null;
    }
    @Override public void draw(Canvas c){
        if(preview==null)return;
        int w=preview.getWidth(),h=preview.getHeight();
        if(w<=0||h<=0)return;
        float t=phase;
        frame.set(DeckTiming.mix(from.left,to.left,t),DeckTiming.mix(from.top,to.top,t),
                  DeckTiming.mix(from.right,to.right,t),DeckTiming.mix(from.bottom,to.bottom,t));
        float scale=Math.max(frame.width()/w,frame.height()/h);
        float l=frame.centerX()-w*scale/2,top=frame.centerY()-h*scale/2;
        int save=c.save();float radius=Math.min(a.dp(16),frame.height()*.17f);
        clip.rewind();clip.addRoundRect(frame,radius,radius,Path.Direction.CW);c.clipPath(clip);
        c.saveLayerAlpha(frame,Math.round(255*DeckTiming.unit((1-t)*1.55f)));
        c.translate(l,top);c.scale(scale,scale);preview.draw(c);
        c.restoreToCount(save);
    }
    @Override public void setAlpha(int value){}
    @Override public void setColorFilter(ColorFilter filter){}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
