package local.roaddeck;

import android.content.*;
import android.graphics.*;
import android.os.BatteryManager;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;

/** System status and an optional, foreground-only controller indicator. */
final class TopStrip {
    final LinearLayout root;
    final BroadcastReceiver batteryMonitor;
    final PhoneBattery mistBattery,thunderBattery;
    private final PhoneBattery battery;
    int phoneLevel(){return battery.level;}
    private final Main a;
    private final TextView expand,control;
    private final TextClock date;
    private final boolean compact;
    private View brand,brandRule;
    private TextClock clock;
    TopStrip(Main host){
        a=host;
        int width=a.getResources().getConfiguration().screenWidthDp;
        compact=width<560;
        root=new LinearLayout(a){
            private int measuredFor=-1;
            @Override protected void onMeasure(int w,int h){
                int width=MeasureSpec.getSize(w);
                if(width>0&&width!=measuredFor){
                    measuredFor=width;
                    fitDate(width);
                }
                super.onMeasure(w,h);
            }
        };
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackground(new BarSurface(a,BarSurface.HEADER));
        root.setPadding(a.dp(5),0,a.dp(5),0);
        root.setGravity(Gravity.CENTER_VERTICAL);
        boolean tight=width<690;
        if(!compact){
            TextView logo=a.label("AWAKEN",15,Main.WHITE);
            a.skins.font(logo,1);a.skins.icon(logo,9,Main.MINT,26);
            logo.setCompoundDrawablePadding(a.dp(6));logo.setContentDescription("AWAKEN");logo.setHorizontallyScrolling(false);
            logo.setForeground(PressFeedback.newLayer());logo.setOnClickListener(v->{a.showHome();});
            logo.setOnLongClickListener(v->{if(!a.roadMap.driving())a.go(10);return true;});
            logo.setBackground(new BarSurface(a,BarSurface.BRAND));
            logo.setPadding(a.dp(tight?6:11),0,a.dp(tight?6:11),0);
            logo.setIncludeFontPadding(false);
            fixed(logo,tight?91:111,0);
            brand=logo;divider();brandRule=root.getChildAt(root.getChildCount()-1);
        }
        TextClock time=clock=a.clock("HH:mm",22,Main.WHITE);
        a.skins.font(time,1);
        fixed(time,compact||tight?76:79,0);
        date=a.clock("M月d日 EEE",14,Main.SOFT);
        date.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        if(!compact)fixed(date,105,5);
        fixed(a.weather.normal,82,0);

        a.status=new LocationLabel(a);
        a.status.setText("定位");a.skins.text(a.status,Main.SOFT);
        a.skins.icon(a.status,10,Main.MINT,16);
        a.status.setForeground(PressFeedback.newLayer());a.status.setOnClickListener(v->a.enable());
        a.status.setOnLongClickListener(v->{a.hub.details();return true;});
        a.status.setHorizontallyScrolling(false);a.status.setIncludeFontPadding(false);
        root.addView(a.status,new LinearLayout.LayoutParams(0,-1,1));
        battery=new PhoneBattery(a);
        mistBattery=new PhoneBattery(a);thunderBattery=new PhoneBattery(a);
        fixed(battery,width<400?46:compact?53:tight?55:67,6);
        if(!compact)divider();
        expand=a.label("大仪表",15,Main.WHITE);
        expand.setOnClickListener(v->{
            if(a.screen!=0)return;
            a.prefs.edit().putBoolean("dashboard.expanded",!a.prefs.getBoolean("dashboard.expanded",false)).apply();
            a.go(0);
        });
        expand.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,2);
        styleKey(expand,BarSurface.MODE);
        if(!compact)fixed(expand,tight?68:86,0);
        control=a.label(compact?"控制":"控制中心",15,Main.MINT);
        control.setOnClickListener(v->a.desktop.controls());styleKey(control,BarSurface.CONTROL);
        control.setContentDescription("控制中心");
        control.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,2);
        if(!compact){
            control.setPadding(a.dp(8),0,a.dp(9),0);
            control.setCompoundDrawablePadding(a.dp(6));
            a.skins.icon(control,5,Main.MINT,17);
        }
        fixed(control,compact?58:tight?90:108,4);
        batteryMonitor=new BroadcastReceiver(){
            @Override public void onReceive(Context context,Intent intent){
                int value=intent.getIntExtra(BatteryManager.EXTRA_LEVEL,-1);
                int scale=intent.getIntExtra(BatteryManager.EXTRA_SCALE,0);
                int state=intent.getIntExtra(BatteryManager.EXTRA_STATUS,0);
                int level=percent(value,scale);
                boolean charge=charging(state,intent.getIntExtra(BatteryManager.EXTRA_PLUGGED,-1));
                battery.set(level,charge);
                mistBattery.set(level,charge);thunderBattery.set(level,charge);
            }
        };
    }
    static int percent(int value,int scale){
        return value<0||scale<=0?-1:Math.min(100,Math.round(100f*value/scale));
    }
    static boolean charging(int state,int plugged){
        // A power source can be connected while Android has paused charging.
        return plugged!=0&&state==BatteryManager.BATTERY_STATUS_CHARGING;
    }
    private void styleKey(TextView t,int role){
        t.setFocusable(true);t.setForeground(PressFeedback.newLayer());
        t.setBackground(new BarSurface(a,role));
        t.setHorizontallyScrolling(false);t.setIncludeFontPadding(false);
        t.setPadding(a.dp(7),0,a.dp(7),0);
    }
    private void fixed(View v,int width,int gap){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(a.dp(width),-1);
        lp.leftMargin=a.dp(gap);root.addView(v,lp);
    }
    private void divider(){
        View v=new View(a);v.setBackgroundColor(0x38ffffff);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(Math.max(1,a.dp(1)/2),a.dp(17));
        lp.setMargins(a.dp(6),0,a.dp(6),0);root.addView(v,lp);
    }
    private int layoutMode=-1;
    void layout(boolean home,boolean expanded){
        // Theme and reduced-motion changes need not change the header mode.
        a.weather.normal.invalidate();a.weather.mist.invalidate();
        battery.invalidate();
        mistBattery.invalidate();
        int mode=home?(expanded?2:1):0;
        if(layoutMode==mode)return;
        layoutMode=mode;
        if(compact)return;
        // Reserve the dashboard key's space so switching tabs never moves the
        // clock, location, battery or control center. Hidden keys can't take input.
        expand.setVisibility(home?View.VISIBLE:View.INVISIBLE);
        if(home){
            String text=expanded?"还原布局":"大仪表";
            PressFeedback.text(expand,text);
            expand.setContentDescription(text);
        }
    }
    private void fitDate(int width){
        int room=width-root.getPaddingLeft()-root.getPaddingRight();
        // Preserve the clock, live GPS, battery and controls before allocating decoration.
        if(compact){
            boolean narrow=room<a.dp(300);
            clock.getLayoutParams().width=a.dp(narrow?52:76);
            control.getLayoutParams().width=a.dp(narrow?44:58);
        }
        for(int i=0;i<root.getChildCount();i++){
            View child=root.getChildAt(i);
            if(child==brand||child==brandRule||child==date||child==a.weather.normal||child.getVisibility()==View.GONE)continue;
            LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)child.getLayoutParams();
            room-=Math.max(0,lp.width)+lp.leftMargin+lp.rightMargin;
        }
        if(brand!=null){
            LinearLayout.LayoutParams rule=(LinearLayout.LayoutParams)brandRule.getLayoutParams();
            int used=brand.getLayoutParams().width+rule.width+rule.leftMargin+rule.rightMargin;
            boolean show=room>=used+a.dp(84);
            brand.setVisibility(show?View.VISIBLE:View.GONE);
            brandRule.setVisibility(show?View.VISIBLE:View.GONE);
            if(show)room-=used;
        }
        int dp=Math.round(room/a.getResources().getDisplayMetrics().density);
        int weather=WeatherPolicy.barWidth(dp);
        a.weather.normal.getLayoutParams().width=a.dp(weather);
        if(compact)return;
        int space=ShellPolicy.dateWidth(room-a.dp(weather),a.getResources().getDisplayMetrics().density);
        date.setVisibility(space>0?View.VISIBLE:View.GONE);
        if(space==0)return;
        date.getLayoutParams().width=a.dp(space);
        String format=space==105?"M月d日 EEE":"M/d";
        if(!android.text.TextUtils.equals(format,date.getFormat12Hour())){
            date.setFormat12Hour(format);date.setFormat24Hour(format);
        }
    }
    // Measure with the current theme font. Android can wrap before ± even on
    // a single-line TextView, which silently drops the entire accuracy reading.
    private static final class LocationLabel extends TextView {
        private final Main a;
        private final Paint text=new Paint(Paint.ANTI_ALIAS_FLAG);
        LocationLabel(Main owner){
            super(owner);a=owner;setSingleLine(true);setGravity(Gravity.CENTER);
        }
        private void line(Canvas c,String value,float x,float y,float width,float size){
            text.setTextSize(size);
            float span=text.measureText(value);
            if(span>width)text.setTextSize(size*width/span);
            c.drawText(value,x,y-(text.ascent()+text.descent())*.5f,text);
        }
        @Override protected void onDraw(Canvas c){
            String value=getText().toString();
            float w=getWidth(),y=getHeight()*.5f;
            if(w<2||y<2)return;
            text.setColor(getCurrentTextColor());text.setTypeface(getTypeface());
            float size=Math.min(a.dp(13),y*.83f);
            text.setTextSize(size);
            float icon=w>=a.dp(73)?a.dp(16):0;
            float inset=icon==0?0:icon+a.dp(4);
            float available=w-inset-a.dp(2);
            if(available<=0)return;
            float span=text.measureText(value);
            int split=value.lastIndexOf(" ±");
            if(split<0)split=value.indexOf(" · ");
            boolean stack=split>0&&span>available*1.22f;
            float start=stack?0:Math.max(0,(w-inset-span)*.5f);
            if(icon>0){
                android.graphics.drawable.Drawable glyph=getCompoundDrawables()[0];
                c.save();c.translate(start,y-icon*.5f);glyph.draw(c);c.restore();
            }
            if(stack){
                text.setTextAlign(Paint.Align.CENTER);
                float x=inset+available*.5f;
                line(c,value.substring(0,split),x,y*.61f,available,size*.87f);
                line(c,value.substring(split+(value.charAt(split+1)=='±'?1:3)),x,y*1.39f,available,size*.94f);
            }else{
                text.setTextAlign(Paint.Align.LEFT);
                line(c,value,start+inset,y,available,size);
            }
        }
    }
    static final class PhoneBattery extends View {
        private final Main host;
        private int level=-1;
        private boolean charging,known,scheduled;
        private String display="—";
        private float fill;
        private int tint;
        private final PressFeedback.Tween transition=new PressFeedback.Tween(this);
        private final Path bolt=new Path();
        private final Matrix sweepPosition=new Matrix();
        private final Shader sweep=new LinearGradient(-6,0,6,3,
            new int[]{0x00ffffff,0x99ffffff,0xffffffff,0x00ffffff},
            new float[]{0,.53f,.68f,1},Shader.TileMode.CLAMP);
        private final Runnable tick=()->{scheduled=false;invalidate();};
        private int color(){
            Palette theme=host.skins.colors;
            if(!charging&&level>=0&&level<=15)return theme.tint(0xffff8072);
            if(theme.id==Palette.MIST){
                return charging?Palette.mix(theme.accent,0xff72402b,.4f):0xff211e1b;
            }
            return theme.accent;
        }
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        PhoneBattery(Main a){
            super(a);host=a;
            bolt.moveTo(13.6f,4.8f);bolt.lineTo(6.3f,13.7f);bolt.lineTo(10.6f,13.7f);
            bolt.lineTo(9.3f,20.2f);bolt.lineTo(16.8f,10.8f);bolt.lineTo(12.4f,10.8f);
            bolt.close();
        }
        private void stopSweep(){if(scheduled){removeCallbacks(tick);scheduled=false;}}
        @Override public void onVisibilityAggregated(boolean visible){
            super.onVisibilityAggregated(visible);
            if(visible)invalidate();else stopSweep();
        }
        @Override protected void onDetachedFromWindow(){
            stopSweep();super.onDetachedFromWindow();
        }
        void set(int amount,boolean charge){
            if(known&&amount==level&&charge==charging)return;
            boolean smooth=known&&level>=0&&amount>=0;
            float before=fill;
            int from=transition.active()?tint:color();
            level=amount;charging=charge;known=true;
            if(!charge||amount>=100)stopSweep();
            display=level<0?"—":level+"%";
            setContentDescription("手机电量 "+(amount<0?"未知":display)+(charge?" 充电中":""));
            int dest=color();tint=from;
            if(!smooth){transition.stop();fill=Math.max(0,amount);invalidate();return;}
            transition.start(250,t->{
                fill=before+(amount-before)*t;tint=Palette.mix(from,dest,t);invalidate();
            },()->{fill=amount;invalidate();});
        }
        @Override protected void onDraw(Canvas c){
            Palette colors=host.skins.colors;
            boolean mist=colors.id==Palette.MIST;
            // A floating window can take focus while the header is still visible.
            boolean animate=charging&&level<100&&PressFeedback.enabled(this);
            int accent=transition.active()?tint:color();
            float u=Math.min(getWidth()/70f,getHeight()/25f);
            c.save();c.translate(0,(getHeight()-25*u)/2);c.scale(u,u);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.4f);
            p.setColor(charging?accent:mist?0xff211e1b:colors.muted);
            c.drawRoundRect(1,5.5f,22,19.5f,3,3,p);
            p.setStyle(Paint.Style.FILL);c.drawRoundRect(23.5f,9.5f,25.3f,15.5f,1,1,p);
            if(charging){
                p.setColor(Palette.alpha(accent,55));
                c.drawRoundRect(3.2f,7.8f,19.8f,17.2f,1.5f,1.5f,p);
            }
            if(fill>0){
                p.setColor(accent);
                c.drawRoundRect(3.2f,7.8f,3.2f+16.6f*fill/100,17.2f,1.5f,1.5f,p);
            }
            if(animate){
                float t=SystemClock.uptimeMillis()%1500/1500f;
                sweepPosition.setTranslate(-5+32*t,12.5f);
                sweep.setLocalMatrix(sweepPosition);
                p.setColor(Color.WHITE);p.setShader(sweep);
                c.drawRoundRect(3.2f,7.8f,19.8f,17.2f,1.5f,1.5f,p);
                p.setShader(null);
                if(!scheduled){scheduled=true;postOnAnimationDelayed(tick,38);}
            }else stopSweep();
            if(charging){
                p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(1.9f);
                p.setStyle(Paint.Style.FILL_AND_STROKE);p.setColor(0xff211e1b);c.drawPath(bolt,p);
                p.setStyle(Paint.Style.FILL);p.setColor(0xfffffaf1);c.drawPath(bolt,p);
            }
            p.setTypeface(mist?ThemeType.face(colors.id,1):ThemeType.metric(colors.id,1));
            p.setTextSize(mist?15.5f:14);p.setColor(colors.tint(Main.WHITE));
            String text=display;float len=p.measureText(text);
            if(len>39)p.setTextSize(p.getTextSize()*39/len);
            c.drawText(text,30,12.5f-(p.ascent()+p.descent())*.5f,p);c.restore();
        }
    }
}

/** Paint the two rails and their controls without changing touch bounds or insets. */
final class BarSurface extends android.graphics.drawable.Drawable {
    static final int HEADER=0,DOCK=1,BRAND=2,MODE=3,CONTROL=4,TAB=5;
    private final Main host;
    private final int role;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final float density;
    private int opacity=255;
    private LinearGradient gradient;
    private Palette cached;
    private float width,height;
    BarSurface(Main a,int kind){
        host=a;role=kind;density=a.getResources().getDisplayMetrics().density;
    }
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
    @Override public void setAlpha(int value){if(value!=opacity){opacity=value;invalidateSelf();}}
    @Override public int getAlpha(){return opacity;}
    private void ink(int color){
        paint.setShader(null);paint.setStyle(Paint.Style.FILL);paint.setColor(color);
        paint.setAlpha(Color.alpha(color)*opacity/255);
    }
    private void stroke(int color,float size){
        ink(color);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(size);
    }
    private void shape(float l,float t,float r,float b,float cut,int id){
        path.rewind();
        if(id==Palette.SPORT){
            path.moveTo(l+cut,t);path.lineTo(r,t);path.lineTo(r-cut,b);path.lineTo(l,b);
        }else if(id==Palette.EVA||id==Palette.DOOM&&cut>0){
            path.moveTo(l+cut,t);path.lineTo(r,t);path.lineTo(r,b-cut);
            path.lineTo(r-cut,b);path.lineTo(l,b);path.lineTo(l,t+cut);
        }else{
            path.addRoundRect(l,t,r,b,cut,cut,Path.Direction.CW);
        }
        path.close();
    }
    private void slashes(Canvas c,float x,float y,float length,int count,int color){
        for(int i=0;i<count;i++){
            float at=x+5*i;
            path.rewind();path.moveTo(at,y+length);path.lineTo(at+length*.42f,y);
            path.rLineTo(2.5f,0);path.rLineTo(-length*.42f,length);path.close();
            ink(Palette.alpha(color,Math.max(50,235-i*43)));c.drawPath(path,paint);
        }
    }
    // One continuous horizon behind the dock. The selection travels with DeckMotion.
    private void thunder(Canvas c,Palette p){
        float w=width,h=height;
        if(role<=DOCK){
            ink(p.base);c.drawRect(0,0,w,h,paint);
            float y=role==HEADER?h-1:1;
            stroke(Palette.alpha(p.accent,75),.8f);c.drawLine(0,y,w,y,paint);
            if(role==HEADER)for(int i=-2;i<=2;i++){
                stroke(Palette.alpha(p.accent,178-51*Math.abs(i)),1.4f);
                c.drawLine(w*.5f+i*5,y,w*.5f+i*5+3,y-5,paint);
            }
            return;
        }
        if(role==BRAND)return;
        boolean tab=role==TAB;
        float k=Math.min(w*.17f,h*.39f),y=tab?0:3;
        path.rewind();path.moveTo(k,y);path.lineTo(w,y);path.lineTo(w-k,h-y);path.lineTo(0,h-y);path.close();
        ink(Palette.alpha(p.accent,tab?38:role==CONTROL?46:18));c.drawPath(path,paint);
        stroke(Palette.alpha(p.accent,tab?255:128),tab?2:.9f);
        c.drawLine(1,h-y-1,w-k,h-y-1,paint);
    }
    private void dusk(Canvas c,Palette p){
        float w=width,h=height;
        if(role==BRAND)return;
        boolean tab=role==TAB,rail=role<=DOCK;
        float x=tab?5:rail?.6f:2,y=tab?3:rail?.6f:3;
        shape(x,y,w-x,h-y,Math.min((h-2*y)*.5f,rail?17:22),p.id);
        if(tab||rail){ink(Color.WHITE);paint.setShader(gradient);}
        else ink(Palette.alpha(p.accent,role==CONTROL?35:16));
        c.drawPath(path,paint);
        if(!tab){
            stroke(Palette.alpha(p.accent,rail?53:role==CONTROL?100:57),.7f);c.drawPath(path,paint);
        }
        if(tab){
            float center=w*.5f,span=Math.min(29,w*.22f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            stroke(Palette.alpha(p.accent,25),6);c.drawLine(center-span,h-4,center+span,h-4,paint);
            stroke(p.accent,1.65f);c.drawLine(center-span,h-4,center+span,h-4,paint);
            paint.setStrokeCap(Paint.Cap.BUTT);
        }else if(role==HEADER){
            for(int i=-18;i<=18;i++){
                float at=w*.5f+i*4;
                float u=1-Math.abs(i)/19f;
                stroke(Palette.alpha(p.accent,(int)(108*u)),1);
                c.drawLine(at,h-1,at+1,h-1-3*u,paint);
            }
        }
    }
    private void rail(Canvas c,Palette p,boolean top){
        float w=width,h=height;
        boolean rush=p.id==Palette.RUSH,eva=p.id==Palette.EVA;
        float edge=top?h-.6f:.6f;
        shape(.6f,.6f,w-.6f,h-.6f,rush?13:eva?9:0,p.id);
        ink(Color.WHITE);paint.setShader(gradient);c.drawPath(path,paint);
        stroke(Palette.alpha(p.accent,rush?54:eva?69:46),.8f);c.drawPath(path,paint);
        if(!top){
            for(int i=1;i<5;i++){
                float x=i*w/5;
                stroke(Palette.alpha(p.muted,56),.8f);
                if(eva){
                    c.drawLine(x,h/2-8,x,h/2-2,paint);c.drawLine(x,h/2+2,x,h/2+8,paint);
                }else c.drawLine(x+(rush?0:3),h*.32f,x-(rush?0:3),h*.68f,paint);
            }
        }else if(!rush){
            stroke(Palette.alpha(p.accent,135),1);
            c.drawLine(12,edge,Math.min(w*.25f,128),edge,paint);
            if(eva)c.drawLine(w-84,edge,w-12,edge,paint);
        }
    }
    private void control(Canvas c,Palette p){
        boolean brand=role==BRAND,primary=role==CONTROL;
        boolean rush=p.id==Palette.RUSH,eva=p.id==Palette.EVA;
        float inset=brand?1:2;
        float l=inset,r=width-inset,t=3,b=height-3;
        shape(l,t,r,b,rush?10:eva?6:8,p.id);
        if(brand&&p.id==Palette.DOOM)return;
        ink(primary?Palette.alpha(p.accent,eva?48:38):brand?Palette.alpha(p.accent,22):0x0effffff);
        c.drawPath(path,paint);
        if(!brand||eva){
            stroke(primary?Palette.alpha(p.accent,138):brand?Palette.alpha(p.accent,66):0x32ffffff,.85f);
            c.drawPath(path,paint);
        }
        if(brand){
            if(rush){
                stroke(Palette.alpha(p.accent,190),1.4f);
                c.drawLine(12,b,width*.57f,b,paint);
                stroke(Palette.alpha(p.accent,105),1);c.drawLine(width*.6f,b,width*.8f,b,paint);
            }else if(eva){
                stroke(p.accent,1.6f);c.drawLine(l,t+6,l+6,t,paint);c.drawLine(l+6,t,l+16,t,paint);
                c.drawLine(r,b-6,r-6,b,paint);c.drawLine(r-6,b,r-16,b,paint);
            }else{
                stroke(p.accent,2.2f);c.drawLine(l+8,t,l,b,paint);
            }
        }
    }
    private void selected(Canvas c,Palette p){
        float w=width,h=height;
        boolean rush=p.id==Palette.RUSH,eva=p.id==Palette.EVA;
        boolean roomy=w>=118;
        float l=5,r=w-5,t=4,b=h-4;
        shape(l,t,r,b,rush?10:eva?9:10,p.id);
        ink(Color.WHITE);paint.setShader(gradient);c.drawPath(path,paint);
        if(p.id==Palette.DOOM){
            stroke(Palette.alpha(p.accent,190),.9f);c.drawPath(path,paint);
            stroke(p.accent,1.6f);c.drawLine(l+10,t,l+w*.36f,t,paint);
        }else if(rush){
            stroke(Palette.alpha(p.accent,116),.9f);c.drawPath(path,paint);
            float center=w*.5f,span=Math.min(w*.27f,36);
            for(int i=3;i>0;i--){
                stroke(Palette.alpha(p.accent,33),i*2.5f);c.drawLine(center-span,t,center+span,t,paint);
            }
            stroke(p.accent,2.1f);c.drawLine(center-span,t,center+span,t,paint);
            if(roomy){
                stroke(Palette.alpha(p.accent,130),1);
                c.drawLine(11,h/2,21,h/2,paint);c.drawLine(w-21,h/2,w-11,h/2,paint);
            }
        }else if(eva){
            stroke(Palette.alpha(p.accent,143),1);c.drawPath(path,paint);
            stroke(p.accent,2);
            c.drawLine(l,t+9,l+9,t,paint);c.drawLine(l+9,t,l+25,t,paint);
            c.drawLine(r,b-9,r-9,b,paint);c.drawLine(r-9,b,r-25,b,paint);
            if(roomy)slashes(c,r-20,b-11,7,3,p.accent);
        }else{
            stroke(Palette.alpha(p.accent,230),1);c.drawPath(path,paint);
            if(roomy){
                stroke(p.ink,1.7f);
                for(int i=0;i<3;i++)c.drawLine(r-10-i*4,t+5,r-13-i*4,t+14,paint);
            }
        }
    }
    @Override public void draw(Canvas canvas){
        if(opacity==0)return;
        Rect bounds=getBounds();float w=bounds.width()/density,h=bounds.height()/density;
        if(w<16||h<12)return;
        Palette p=host.skins.colors;
        if(cached!=p||width!=w||height!=h){
            cached=p;width=w;height=h;
            if(role==TAB){
                int color=p.accent;
                if(p.id==Palette.SPORT)gradient=new LinearGradient(0,0,w,h,color,
                    Palette.mix(color,0xffffffff,.19f),Shader.TileMode.CLAMP);
                else if(p.id==Palette.DUSK)gradient=new LinearGradient(0,0,0,h,
                    Palette.alpha(color,4),Palette.alpha(color,p.dim?33:57),Shader.TileMode.CLAMP);
                else if(p.id==Palette.RUSH)gradient=new LinearGradient(0,0,0,h,
                    Palette.alpha(color,99),Palette.alpha(color,20),Shader.TileMode.CLAMP);
                else gradient=new LinearGradient(0,h,w,0,Palette.alpha(color,64),Palette.alpha(color,17),Shader.TileMode.CLAMP);
            }else if(role<=DOCK){
                int a=Palette.mix(p.base,p.panel,p.dim?.45f:.83f),b=Palette.mix(p.base,p.panel,.18f);
                if(p.id==Palette.DUSK)gradient=new LinearGradient(0,0,0,h,b,
                    Palette.mix(a,p.accent,p.dim?.025f:.063f),Shader.TileMode.CLAMP);
                else gradient=new LinearGradient(0,0,w,0,new int[]{a,b,a},null,Shader.TileMode.CLAMP);
            }
        }
        canvas.save();canvas.translate(bounds.left,bounds.top);canvas.scale(density,density);
        if(p.id==Palette.WING){
            boolean shell=role<=DOCK,tab=role==TAB;
            float inset=shell?1:4,radius=Math.min(21,h*.47f);
            ink(shell?p.panel:Palette.alpha(p.accent,tab?61:24));
            canvas.drawRoundRect(inset,inset,w-inset,h-inset,radius,radius,paint);
            if(tab){
                ink(p.accent);canvas.drawRoundRect(w*.38f,h-5,w*.62f,h-2,2,2,paint);
            }
        }else if(p.id==Palette.THUNDER)thunder(canvas,p);
        else if(p.id==Palette.DUSK)dusk(canvas,p);
        else if(role<=DOCK)rail(canvas,p,role==HEADER);
        else if(role==TAB)selected(canvas,p);
        else control(canvas,p);
        canvas.restore();
    }
}
