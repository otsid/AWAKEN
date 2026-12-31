package local.roaddeck;

import android.graphics.Canvas;
import android.view.View;

/** Same artwork and hit target for dashboard modes. Mist also paints it on its native cast canvas. */
final class ModeBadge extends View {
    private final Main a;
    private final GearArt art=new GearArt();
    private final PressFeedback.Tween shift=new PressFeedback.Tween(this);
    private DriveMode mode;
    private float offset;
    ModeBadge(Main a){
        super(a);this.a=a;
        setVisibility(GONE);
        setForeground(PressFeedback.newLayer());
        setOnClickListener(v->a.vehicle.stopDashboard());
        setClickable(false);setFocusable(false);
    }
    boolean active(){return mode!=null;}
    void bind(DriveMode value){
        value=DriveMode.dashboard(value);
        if(value==mode)return;
        boolean change=mode!=null&&value!=null;
        mode=value;shift.stop();offset=0;
        setVisibility(active()?VISIBLE:GONE);
        boolean stop=active()&&a.vehicle.canStopDashboard();
        setClickable(stop);setFocusable(stop);
        setContentDescription(active()?mode.name()+(stop?"，点击关闭自动读取":""):null);
        if(change&&a.motion.telemetry()&&isShown()){
            shift.start(155,t->{offset=.12f*(1-t);invalidate();},()->{offset=0;invalidate();});
        }
        invalidate();
    }
    @Override protected void onDraw(Canvas c){
        paintAt(c,0,0,getWidth(),getHeight());
    }
    void paintAt(Canvas c,float left,float top,float w,float h){
        if(!active()||w<=0||h<=0)return;
        int id=a.skins.colors.id;
        art.draw(c,id,mode,left,top,w,h,ThemeType.metric(id,2),false,offset);
    }
}
