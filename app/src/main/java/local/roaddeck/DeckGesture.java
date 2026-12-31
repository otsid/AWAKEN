package local.roaddeck;

import android.graphics.Rect;
import android.view.*;
import android.widget.*;

/** Intercept only a deliberate rail scrub or a rightward return on a supported page. */
final class DeckGesture {
    private final Main a;
    private final int slop;
    private final Rect hit=new Rect();
    private final float density;
    private VelocityTracker velocity;
    private float x,y,origin,step,raw,minCross,maxCross;
    private boolean vertical,rail,dragging,discard;
    private int page;
    private View sheet;

    DeckGesture(Main host){
        a=host;slop=ViewConfiguration.get(a).getScaledTouchSlop();
        density=a.getResources().getDisplayMetrics().density;
    }
    private boolean inside(View v,float px,float py){
        return v!=null&&v.isShown()&&v.getGlobalVisibleRect(hit)&&hit.contains((int)px,(int)py);
    }
    private boolean protectedInput(View v){
        if(!inside(v,x,y))return false;
        if(v instanceof AbsSeekBar||v instanceof EditText||v instanceof HorizontalScrollView
                ||v instanceof Switch||v instanceof SurfaceView||v instanceof TextureView)return true;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=group.getChildCount()-1;i>=0;i--)if(protectedInput(group.getChildAt(i)))return true;
        }
        return false;
    }
    private boolean allowed(){
        return a.visible&&a.motion.enabled()&&android.animation.ValueAnimator.areAnimatorsEnabled()
                &&a.dialogs.isEmpty()&&!a.fullMap&&!a.roadMap.driving()&&!a.hub.riding();
    }
    private void begin(MotionEvent e){
        cancel();discard=false;
        if(!allowed()||e.getPointerCount()!=1)return;
        x=e.getX();y=e.getY();page=a.screen;
        vertical=a.mistPage;rail=false;
        for(int i=0;i<(a.wingPage?6:5);i++){
            if(!inside(a.wingPage?a.wing.focus(i):a.navItem(i),x,y))continue;
            rail=true;
            step=vertical?hit.height():hit.width();
            if(step<=0)return;
            origin=(vertical?hit.exactCenterY():hit.exactCenterX())-i*step;
            minCross=(vertical?hit.left:hit.top)-slop*2;
            maxCross=(vertical?hit.right:hit.bottom)+slop*2;
            raw=i;
            break;
        }
        if(!rail){
            if(page!=10&&page!=12&&page!=2)return;
            if(page==12&&a.vehicle.castPage()>=VehicleCenter.VEHICLES)return;
            if(a.casting()||!a.motion.rich())return;
            View content=a.motionContent();
            if(!inside(content,x,y)||x-hit.left<a.dp(18)||protectedInput(content))return;
            sheet=content;
        }
        velocity=VelocityTracker.obtain();velocity.addMovement(e);
    }
    boolean intercept(MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){begin(e);return false;}
        if(discard)return true;
        if(velocity==null)return false;
        if(!allowed()||a.screen!=page||action==MotionEvent.ACTION_CANCEL||
                e.getPointerCount()!=1||!rail&&(!a.motion.rich()||a.casting())){
            boolean consumed=dragging;
            cancel();return consumed;
        }
        velocity.addMovement(e);
        float dx=e.getX()-x,dy=e.getY()-y;
        boolean alongY=rail&&vertical;
        float primary=alongY?dy:dx,cross=alongY?dx:dy;
        if(!dragging){
            if(action==MotionEvent.ACTION_UP){cancel();return false;}
            if(action!=MotionEvent.ACTION_MOVE||Math.max(Math.abs(dx),Math.abs(dy))<slop*1.5f)return false;
            if(Math.abs(primary)<1.35f*Math.abs(cross)||!rail&&dx<0
                    ||e.getEventTime()-e.getDownTime()>=ViewConfiguration.getLongPressTimeout()){
                cancel();return false;
            }
            dragging=true;
            a.cancelChildTouch(e);
            if(!rail){a.motion.flight.cancel();DeckMotion.clear(sheet);}
        }
        if(rail){
            float across=vertical?e.getX():e.getY();
            if(across<minCross||across>maxCross){cancel();return true;}
            float input=((alongY?e.getY():e.getX())-origin)/step;
            raw=a.wingPage?Math.max(0,Math.min(5,input)):DeckTiming.clampTab(input);
            if(a.wingPage)a.wing.slide(raw);else a.motion.drag(raw);
        }else{
            float t=DeckTiming.unit(dx/sheet.getWidth());
            sheet.setTranslationX(sheet.getWidth()*t*.78f);
            sheet.setScaleX(1-.05f*t);sheet.setScaleY(1-.05f*t);sheet.setAlpha(1-.38f*t);
        }
        if(action==MotionEvent.ACTION_UP){
            velocity.computeCurrentVelocity(1000);
            float speed=alongY?velocity.getYVelocity():velocity.getXVelocity();
            if(rail){
                if(a.wingPage){
                    int destination=LightwingMotion.page(Math.round(raw));
                    a.wing.resetSlide();release();
                    if(destination!=page)a.go(destination);
                    return true;
                }
                int index=DeckTiming.snap(raw,speed/step);
                release();
                if(DeckTiming.pageAt(index)==page)a.motion.settle();
                else if(index==0&&!vertical)a.showHome();
                else a.go(DeckTiming.pageAt(index));
            }else if(DeckTiming.dismiss(dx/density,dy/density,sheet.getWidth()/density,speed/density)){
                release();a.returnFromSwipe();
            }else cancel();
        }
        return true;
    }
    private void release(){
        if(velocity!=null)velocity.recycle();
        velocity=null;dragging=false;sheet=null;
    }
    void cancel(){
        if(dragging){
            discard=true;
            if(rail&&a.wingPage)a.wing.resetSlide();
            else if(rail)a.motion.settle();
            else if(sheet!=null){
                if(PressFeedback.enabled(sheet))sheet.animate().translationX(0).alpha(1).scaleX(1).scaleY(1)
                    .setDuration(a.motion.ms(235)).setInterpolator(PressFeedback.SPRING).start();
                else DeckMotion.clear(sheet);
            }
        }
        release();
    }
}
