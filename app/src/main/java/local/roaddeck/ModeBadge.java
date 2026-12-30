package local.roaddeck;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Same artwork and hit target for dashboard modes. Mist also paints it on its native cast canvas. */
final class ModeBadge extends View {
    private final Main a;
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    private final PressFeedback.Tween shift=new PressFeedback.Tween(this);
    private DriveMode mode;
    private float offset;
    ModeBadge(Main a){
        super(a);this.a=a;
        setVisibility(GONE);setFocusable(true);
        setForeground(PressFeedback.newLayer());
        setOnClickListener(v->a.vehicle.stopDashboard());
        ink.setTextAlign(Paint.Align.CENTER);
    }
    boolean active(){return mode!=null;}
    void bind(DriveMode value){
        if(value==mode)return;
        boolean change=mode!=null&&value!=null;
        mode=value;shift.stop();offset=0;
        setVisibility(active()?VISIBLE:GONE);
        setContentDescription(active()?mode.name()+"，点击关闭自动读取":null);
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
        float radius=Math.min(w,h)*(id==Palette.SPORT||id==Palette.EVA?.09f:id==Palette.DUSK?.5f:.24f);
        ink.setColor(mode.color);
        c.drawRoundRect(left,top,left+w,top+h,radius,radius,ink);
        ink.setColor(mode==DriveMode.SPORT?0xffffffff:0xff151410);
        ink.setTypeface(ThemeType.metric(id,2));ink.setFakeBoldText(!ink.getTypeface().isBold());
        String text=mode.name();
        ink.setTextSize(100);
        float width=ink.measureText(text);
        float size=Math.min(h*(mode==DriveMode.R?.75f:.66f),w*84/Math.max(1,width));
        ink.setTextSize(size);
        c.drawText(text,left+w/2,top+h*(.5f+offset)-(ink.ascent()+ink.descent())*.5f,ink);
    }
}
