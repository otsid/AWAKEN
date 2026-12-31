package local.roaddeck;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import static android.R.attr.*;

/** Android runtime regression. Only synthetic pixels, no window, permissions or files. */
public final class PressFeedbackCheck {
    private static final int E=state_enabled,P=state_pressed,F=state_focused,H=state_hovered;
    private static final int[][] SEQUENCE={
        {E},{E,P},{E,P,H},{E,H},{E},{E,P},{},{P},{F},{H},
        {E,state_selected},{E,F},{E,F,P},{E,F},{E},{E,P},{E},{E,H},{E}
    };
    private static final int[][] SIZES={
        {693,328},{2144,788}, // SU7 road in design and phone coordinates
        {62,88},{415,77},{167,113},{125,91},{80,135},{54,54},
        {1024,46},{480,82},{240,140},{40,40}
    };
    public static void main(String[] args){
        int checks=0;
        Paint mark=new Paint();
        for(int[] size:SIZES){
            int w=size[0],h=size[1];
            Bitmap pixels=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            Bitmap control=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(pixels),base=new Canvas(control);
            Drawable layer=new PressFeedback.KeyLayer(w>=2000?3f:1f);
            layer.setBounds(0,0,w,h);
            for(int theme:Palette.available()){
                control.eraseColor(Palette.BASE[theme]);
                mark.setColor(Palette.COLORS[theme]);
                base.drawCircle(w*.4f,h*.4f,h*.1f,mark);
                for(int[] state:SEQUENCE){
                    canvas.drawBitmap(control,0,0,null);
                    layer.setState(state);
                    layer.draw(canvas);
                    boolean keyboard=state.length==2&&state[0]==E&&state[1]==F;
                    if(keyboard){
                        if(pixels.sameAs(control))throw new AssertionError("Keyboard cue missing");
                        // No frame on the sides or fill behind the content.
                        int[] row=new int[w],source=new int[w];
                        for(int y=0;y<h;y++){
                            pixels.getPixels(row,0,w,0,y,w,1);
                            control.getPixels(source,0,w,0,y,w,1);
                            for(int x=0;x<w;x++)if(row[x]!=source[x]&&
                                (Math.abs(x-w/2)>31||y<h-19))throw new AssertionError("Unbounded cue");
                        }
                    }else if(!pixels.sameAs(control)){
                        throw new AssertionError("Hit area visible: "+w+"x"+h+" step "+checks);
                    }
                    checks++;
                }
                layer.setState(new int[]{E,P});
                layer.setVisible(false,false);layer.jumpToCurrentState();
                layer.setVisible(true,false);layer.setState(new int[]{E});
                layer.draw(canvas);
                if(!pixels.sameAs(control))throw new AssertionError("Overlay after reuse");
            }
            pixels.recycle();control.recycle();
        }
        System.out.println("themes="+Palette.available().length+" sizes="+SIZES.length+" states="+checks+" passed");
    }
}
