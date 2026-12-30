package local.roaddeck;

import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** The settings and vehicle pages use the same surfaces, focus rings and icons. */
final class SettingsStyle {
    enum Icon { DESKTOP, NAV, DEVICE, CAR, WALL, LAYOUT, LIGHT, MOTION,
        MAP, ROUTE, HOUSE, WORK, BELL, GPS, FUSION, INFO, CAST, KEYS, BLUETOOTH,
        MUSIC, CONTROL, SYSTEM, RIDE, CHART, BOARD, CHIP, BIKE, PIN, BACK, MORE, SCAN, WIFI }
    final Main a;
    final Palette p;
    final int paper,ink,muted,accent,onAccent,line,wash,panel;
    SettingsStyle(Main host){
        a=host;p=a.skins.colors;
        boolean light=p.id==Palette.MIST;
        ink=p.tint(Main.WHITE);muted=p.muted;
        paper=light?0xfffffdf9:Palette.mix(p.panel,p.base,.22f);
        panel=light?0xffeae3db:Palette.mix(p.base,p.panel,.55f);
        line=Palette.mix(paper,ink,light?.13f:.16f);
        accent=p.settingsAccent();
        onAccent=Color.luminance(accent)>.18f?0xff101418:0xfffffdf9;
        wash=Palette.mix(paper,accent,light?.12f:.14f);
    }
    GradientDrawable shape(int fill,int edge,int radius){
        GradientDrawable d=new GradientDrawable();
        d.setColor(fill);d.setCornerRadius(a.dp(p.radius(radius)));
        if(edge!=0)d.setStroke(Math.max(1,a.dp(1)/2),edge);
        return d;
    }
    void surface(View v,int fill,int edge,int radius){
        v.setBackground(shape(fill,edge,radius));
        v.setClipToOutline(true);
    }
    TextView label(String name,int size,int color,boolean bold){
        TextView t=new TextView(a);
        t.setText(name);t.setTextColor(color);t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        t.setSingleLine();t.setHorizontallyScrolling(false);t.setIncludeFontPadding(false);
        t.setAutoSizeTextTypeUniformWithConfiguration(10,size,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);return t;
    }
    void clickable(View v,Runnable task){
        v.setOnClickListener(x->task.run());v.setFocusable(true);
        v.setForeground(PressFeedback.newLayer());
    }
    TextView tab(String name,Icon icon,boolean selected,boolean rail,boolean compact,Runnable task){
        int fg=selected?onAccent:ink;
        TextView t=label(name,rail?17:15,fg,true);
        t.setSelected(selected);clickable(t,task);
        surface(t,selected?accent:rail?Color.TRANSPARENT:paper,selected||rail?0:line,12);
        if(rail&&!compact){
            t.setPadding(a.dp(12),0,a.dp(8),0);
            t.setCompoundDrawablesWithIntrinsicBounds(symbol(icon,fg,20),null,
                icon==Icon.CAR?symbol(Icon.MORE,muted,14):null,null);
            t.setCompoundDrawablePadding(a.dp(9));
        }else{
            t.setGravity(Gravity.CENTER);
            if(!compact){
                t.setCompoundDrawablesWithIntrinsicBounds(symbol(icon,fg,17),null,null,null);
                t.setCompoundDrawablePadding(a.dp(4));t.setPadding(a.dp(9),0,a.dp(5),0);
            }
        }
        return t;
    }
    TextView action(String name,boolean primary,Runnable task){
        TextView t=label(name,15,primary?onAccent:ink,true);
        t.setGravity(Gravity.CENTER);clickable(t,task);
        surface(t,primary?accent:paper,primary?0:line,12);
        return t;
    }
    ImageView badge(Icon icon){
        ImageView view=new ImageView(a);view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        view.setImageDrawable(symbol(icon,accent,20));surface(view,wash,0,11);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return view;
    }
    // Rasterize each line icon at its display density once when a page is built.
    Drawable symbol(Icon icon,int color,int size){
        int px=a.dp(size);
        switch(icon){
            case NAV:return Studio.icon(1,color,px);
            case DESKTOP:return Studio.icon(4,color,px);
            case HOUSE:return Studio.icon(7,color,px);
            case WORK:return Studio.icon(8,color,px);
            case GPS:return Studio.icon(10,color,px);
            case MUSIC:return Studio.icon(2,color,px);
            case CONTROL:return Studio.icon(5,color,px);
            case RIDE:return Studio.icon(0,color,px);
        }
        Bitmap image=Bitmap.createBitmap(px,px,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(image);c.scale(px/24f,px/24f);
        Paint b=new Paint(Paint.ANTI_ALIAS_FLAG);b.setStyle(Paint.Style.STROKE);b.setStrokeWidth(1.8f);
        b.setStrokeCap(Paint.Cap.ROUND);b.setStrokeJoin(Paint.Join.ROUND);b.setColor(color);
        switch(icon){
            case LAYOUT:
                c.drawRoundRect(2,4,22,20,3,3,b);
                c.drawLine(10,5,10,19,b);c.drawLine(11,12,21,12,b);break;
            case WALL:
                c.drawRoundRect(2,3,22,21,4,4,b);c.drawCircle(8,9,1.6f,b);
                c.drawPath(Studio.line(3,18,8,13,11,16,16,10,22,16),b);break;
            case DEVICE:
                c.drawRoundRect(5,2,19,22,3,3,b);c.drawLine(10,18,14,18,b);break;
            case LIGHT:
                c.drawCircle(12,12,5,b);
                for(int i=0;i<8;i++){c.drawLine(12,2,12,4,b);c.rotate(45,12,12);}break;
            case MOTION:
                c.drawLine(3,8,8,8,b);c.drawLine(1,12,6,12,b);c.drawLine(3,16,8,16,b);
                c.drawPath(Studio.line(12,4,22,12,12,20,12,4),b);break;
            case MAP:
                c.drawPath(Studio.line(2,6,9,3,15,6,22,3,22,18,15,21,9,18,2,21,2,6),b);
                c.drawLine(9,3,9,18,b);c.drawLine(15,6,15,21,b);break;
            case ROUTE:
                c.drawCircle(5,18,2.5f,b);c.drawCircle(19,6,2.5f,b);
                c.drawArc(4,6,10,12,90,180,false,b);c.drawArc(14,12,20,18,-90,180,false,b);
                c.drawLine(7,6,16,6,b);c.drawLine(7,12,17,12,b);c.drawLine(8,18,17,18,b);break;
            case BELL:
                c.drawArc(5,4,19,18,180,180,false,b);
                c.drawPath(Studio.line(5,11,5,14,3,17,21,17,19,14,19,11),b);
                c.drawArc(10,17,14,21,10,160,false,b);c.drawLine(12,2,12,4,b);break;
            case FUSION:
                c.drawCircle(8,12,6,b);c.drawCircle(16,12,6,b);break;
            case INFO:
                c.drawCircle(12,12,9.5f,b);c.drawLine(12,11,12,17,b);c.drawPoint(12,7,b);break;
            case CAR:case BIKE:
                c.drawCircle(5.5f,16.5f,3.5f,b);c.drawCircle(18.5f,16.5f,3.5f,b);
                c.drawPath(Studio.line(5,16,10,10,15,10,18,16,11,16,7,7,4,7),b);
                c.drawPath(Studio.line(15,10,13,5,17,5),b);break;
            case BLUETOOTH:c.drawPath(Studio.line(5,6,18,17,11,22,11,2,18,7,5,18),b);break;
            case SCAN:
                for(int i=0;i<4;i++){
                    c.drawPath(Studio.line(3,8,3,4,4,3,8,3),b);c.rotate(90,12,12);
                }
                c.drawLine(3,12,21,12,b);c.drawLine(8,8,16,8,b);c.drawLine(8,16,13,16,b);break;
            case WIFI:
                for(int radius=5;radius<=15;radius+=5)
                    c.drawArc(12-radius,20-radius,12+radius,20+radius,228,84,false,b);
                b.setStyle(Paint.Style.FILL);c.drawCircle(12,20,1.5f,b);break;
            case CAST:
                c.drawPath(Studio.line(3,10,3,4,21,4,21,19,13,19),b);
                c.drawArc(-5,12,11,28,270,90,false,b);c.drawArc(-1,16,7,24,270,90,false,b);
                c.drawPoint(3,20,b);break;
            case KEYS:
                c.drawCircle(12,12,3,b);
                c.drawPath(Studio.line(9,5,12,2,15,5),b);c.drawPath(Studio.line(9,19,12,22,15,19),b);
                c.drawPath(Studio.line(5,9,2,12,5,15),b);c.drawPath(Studio.line(19,9,22,12,19,15),b);break;
            case SYSTEM:
                c.drawCircle(12,12,3.5f,b);c.drawCircle(12,12,8,b);
                for(int i=0;i<8;i++){c.drawLine(12,2,12,4,b);c.rotate(45,12,12);}break;
            case CHART:
                c.drawPath(Studio.line(2,13,7,13,10,5,14,19,17,11,22,11),b);break;
            case BOARD:
                c.drawRoundRect(2,6,20,18,2,2,b);c.drawLine(22,10,22,14,b);
                c.drawPath(Studio.line(12,9,9,12,13,12,10,15),b);break;
            case CHIP:
                c.drawRoundRect(5,5,19,19,3,3,b);c.drawRect(9,9,15,15,b);
                for(int i=0;i<4;i++){c.drawLine(9,2,9,5,b);c.drawLine(15,2,15,5,b);c.rotate(90,12,12);}break;
            case PIN:
                c.drawArc(4,2,20,18,140,260,false,b);c.drawPath(Studio.line(6,15,12,22,18,15),b);
                c.drawCircle(12,10,3,b);break;
            case MORE:c.drawPath(Studio.line(9,6,15,12,9,18),b);break;
            case BACK:c.drawPath(Studio.line(15,5,8,12,15,19),b);break;
        }
        return new BitmapDrawable(a.getResources(),image);
    }
}
