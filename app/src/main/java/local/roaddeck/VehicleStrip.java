package local.roaddeck;

import android.graphics.*;
import android.view.*;
import android.widget.LinearLayout;
import java.util.Locale;

/** One responsive readout for both desktop widths. No data fetching or persistence. */
final class VehicleStrip extends LinearLayout {
    private final Main a;
    private final Cell[] cells=new Cell[5];
    private static final String[] LABELS={"电量","电压","功率","前轮胎压","后轮胎压"};
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean wide,merged;
    private boolean sidePanel,lastSide;
    private Snapshot last;
    private final long[] changedAt=new long[5];
    private final Paint tracePaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private float socBefore,socNow,powerBefore,powerNow;
    private long socStart,powerStart,chargeStart;
    private boolean charging;
    private float fraction(float from,float to,long since,long now){
        return a.motion.telemetry()?DeckTiming.mix(from,to,DeckTiming.ease(now-since,a.motion.ms(320))):to;
    }
    float soc(){return fraction(socBefore,socNow,socStart,android.os.SystemClock.uptimeMillis());}
    private void animateReadings(boolean bms,BatteryReadout next,boolean tyres,String front,String rear){
        long now=android.os.SystemClock.uptimeMillis();
        boolean animate=a.motion.telemetry()&&last!=null;
        BatteryReadout old=last==null?null:last.data;
        boolean source=old!=null&&old.cloud!=next.cloud;
        if(!animate||!bms||old.percent<0||next.percent<0||source){
            socBefore=socNow=DeckTiming.percent(next.percent);socStart=0;
        }else if(next.percent!=old.percent){
            socBefore=soc();socNow=DeckTiming.percent(next.percent);socStart=now;
        }
        boolean charge=bms&&("充电中".equals(next.last)||next.live!=null&&next.live.state==2);
        if(charge&&!charging&&animate)chargeStart=now;
        charging=charge;
        double watts=next.live==null?Double.NaN:Math.abs(next.live.watts);
        float power=Double.isFinite(watts)?(float)(watts/(watts+1000)):0;
        if(!animate||source||!bms||!Double.isFinite(watts)){
            powerBefore=powerNow=power;powerStart=0;
        }else if(power!=powerNow){
            powerBefore=fraction(powerBefore,powerNow,powerStart,now);powerNow=power;powerStart=now;
        }
        if(!animate)return;
        if(bms){
            if(source||old.percent!=next.percent)changedAt[0]=now;
            if(source||!old.middle.equals(next.middle))changedAt[1]=now;
            if(source||!old.last.equals(next.last))changedAt[2]=now;
        }
        if(tyres&&!android.text.TextUtils.equals(last.front,front))changedAt[3]=now;
        if(tyres&&!android.text.TextUtils.equals(last.rear,rear))changedAt[4]=now;
    }
    float pulse(int i){
        if(!a.motion.telemetry()||!a.dashboardActive()||a.screen!=0)return 0;
        long now=android.os.SystemClock.uptimeMillis();
        float value=changedAt[i]==0?0:1-DeckTiming.ease(now-changedAt[i],a.motion.ms(i<3?250:490));
        if(i==0&&charging&&chargeStart>0&&now-chargeStart<1800&&!a.motion.light())
            value=Math.max(value,.51f+.45f*(float)Math.cos((now-chargeStart)*Math.PI/450));
        if(value>0||i==0&&socStart>0&&now-socStart<420||i==2&&powerStart>0&&now-powerStart<420){
            if(a.mistPage&&a.mist!=null)a.mist.refreshMetric();
            else if(sidePanel)a.gauges.energy.postInvalidateDelayed(32);
            else cells[i].postInvalidateDelayed(32);
        }
        return value;
    }
    void trace(Canvas c,int i,float x,float y,float w,float h,int color){
        if(last==null||!last.bms||!a.motion.telemetry())return;
        float fill=i==0&&last.data.percent>=0?soc():i==2&&last.data.live!=null?
            fraction(powerBefore,powerNow,powerStart,android.os.SystemClock.uptimeMillis()):0;
        if(fill<=0)return;
        tracePaint.setColor(Palette.alpha(color,195));
        c.drawRoundRect(x,y,x+w*fill,y+h,h/2,h/2,tracePaint);
    }
    private long lastElapsed=Long.MIN_VALUE;
    private double lastMeters=Double.NaN;
    private static final class Snapshot {
        final boolean bms,tyres,manual;
        final BatteryReadout data;
        final String front,rear,frontTemp,rearTemp;
        Snapshot(boolean b,BatteryReadout sample,boolean t,String f,String r,String ft,String rt,boolean m){
            bms=b;data=sample;tyres=t;front=f;rear=r;frontTemp=ft;rearTemp=rt;manual=m;
        }
        boolean matches(boolean b,BatteryReadout sample,boolean t,String f,String r,String ft,String rt,boolean m){
            return bms==b&&data==sample&&tyres==t&&manual==m&&java.util.Objects.equals(f,front)
                &&java.util.Objects.equals(r,rear)&&java.util.Objects.equals(ft,frontTemp)&&java.util.Objects.equals(rt,rearTemp);
        }
    }
    private boolean useSide(){
        return wide&&Palette.energySide(a.skins.colors.id,a.gauges.getMeasuredWidth(),a.gauges.getMeasuredHeight(),
            getResources().getDisplayMetrics().density,a.hasGuidance());
    }
    void syncSide(){
        boolean next=useSide()&&a.gauges.energy.available();
        if(next!=sidePanel){
            sidePanel=next;
            // A switch may happen during layout. Always remeasure the weighted
            // columns on the next traversal, rather than leaving an empty gutter.
            post(()->{a.vehicle.update();requestLayout();invalidate();});
        }
    }
    private final Trip[] trip=new Trip[4];
    private final RideWindow dataWindow;
    private static final String[] NAMES={"本次里程","行程用时","最高车速","速度趋势"};
    private int selectedTheme=-1,selectedColor;
    VehicleStrip(Main host,Runnable bms,Runnable tyres){
        super(host);a=host;setOrientation(HORIZONTAL);setGravity(Gravity.CENTER_VERTICAL);
        setWillNotDraw(false);setClipToOutline(true);
        dataWindow=a.gauges.history();
        for(int i=0;i<trip.length;i++){
            Trip tile=new Trip(i);trip[i]=tile;tile.setVisibility(GONE);
            if(i==0){
                tile.setOnClickListener(v->a.resetTrip());tile.setFocusable(true);
                tile.setForeground(PressFeedback.newLayer());
            }
            addView(tile,new LinearLayout.LayoutParams(0,-1,i==1?1.28f:i==3?1.22f:1.14f));
        }
        for(int i=0;i<cells.length;i++){
            Cell cell=cells[i]=new Cell(i);
            cell.setOnClickListener(v->{if(!a.roadMap.driving())(cell.id<3?bms:tyres).run();});
            cell.setFocusable(true);cell.setForeground(PressFeedback.newLayer());
            addView(cell,new LinearLayout.LayoutParams(0,-1,i==2?1.16f:i<2?1f:1.08f));
        }
        setPadding(a.dp(3),0,a.dp(3),0);
        style();
    }
    private void style(){
        Palette theme=a.skins.colors;
        if(selectedTheme==theme.id&&selectedColor==theme.accent)return;
        selectedTheme=theme.id;selectedColor=theme.accent;
        setBackground(a.skins.surface(theme.panel,Palette.alpha(theme.accent,66),18,ThemeSurface.PANEL));
        for(Cell cell:cells)cell.invalidate();
    }
    int wingPercent(){return last!=null&&last.bms?last.data.percent:-1;}
    double signedPower(long now){
        return LightwingMotion.signedPower(last!=null&&last.bms?last.data.live:null,now);
    }
    String mistValue(int index){
        Cell c=cells[index];
        if(c.getVisibility()!=VISIBLE||c.empty)return "—";
        return c.value+(index>=3?" bar":c.unit.isEmpty()?"":" "+c.unit);
    }
    String mistLabel(int index){
        if(last!=null&&last.data!=null){
            if(index==1)return last.data.middleLabel;
            if(index==2)return last.data.lastLabel;
        }
        return index>=3&&last!=null&&last.manual&&last.tyres?(index==3?"手录前轮":"手录后轮"):LABELS[index];
    }
    void openMetric(int index){cells[index].performClick();}
    void mode(boolean expanded){
        if(wide==expanded&&selectedTheme==a.skins.colors.id&&selectedColor==a.skins.colors.accent)return;
        wide=expanded;style();last=null;
        merged=expanded&&ThemeCluster.supports(a.skins.colors.id);
        for(Trip v:trip){v.setVisibility(merged?VISIBLE:GONE);v.invalidate();}
        invalidate();
        for(Cell cell:cells)cell.invalidate();
        requestLayout();
    }
    void bind(boolean home,boolean bms,BatteryReadout data,boolean tyres,
              String f,String r,String ft,String rt,boolean manual){
        style();
        if(wide&&a.skins.colors.id==Palette.EVA){setVisibility(GONE);return;}
        setVisibility(home&&(merged||bms||tyres)?VISIBLE:GONE);
        if(!home)return;
        boolean changed=last==null||!last.matches(bms,data,tyres,f,r,ft,rt,manual);
        if(changed){
            animateReadings(bms,data,tyres,f,r);
            last=new Snapshot(bms,data,tyres,f,r,ft,rt,manual);
            a.gauges.energy.bind(bms,data,tyres,f,r,ft,rt,manual);
            if(a.skins.colors.id==Palette.DUSK)a.gauges.invalidateArt();
        }
        syncSide();

        if(merged){
            long elapsed=dataWindow.elapsed(android.os.SystemClock.elapsedRealtime());
            if(lastElapsed!=elapsed){
                lastElapsed=elapsed;
                String duration=elapsed<0?"—":elapsed>=3600?
                    String.format(Locale.ROOT,"%d:%02d:%02d",elapsed/3600,elapsed/60%60,elapsed%60):
                    String.format(Locale.ROOT,"%02d:%02d",elapsed/60,elapsed%60);
                trip[1].show(duration,"");
            }
            if(lastMeters!=a.meters){
                lastMeters=a.meters;
                trip[0].show(String.format(Locale.ROOT,"%.2f",a.meters/1000.0),"km");
            }
            trip[2].show(dataWindow.peak()<0?"—":Integer.toString(dataWindow.peak()),"km/h");
            trip[3].show("60","s");
        }
        if(!changed&&lastSide==sidePanel)return;
        lastSide=sidePanel;
        if(sidePanel){bms=false;tyres=false;}
        cells[0].set(bms,data.percent<0?null:Integer.toString(data.percent),"%");
        cells[1].set(bms,data.middle,data.middleUnit);
        cells[2].set(bms,data.last,data.lastUnit);
        cells[3].set(tyres,f,tireSuffix(ft));
        cells[4].set(tyres,r,tireSuffix(rt));
        if(a.wingPage)a.wing.refresh();
        if(a.thunderPage){a.thunder.instruments();a.thunder.invalidate();}
    }

    private static String tireSuffix(String temperature){
        return temperature==null?"bar":"bar "+temperature;
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        float h=getHeight();boolean first=true;
        if(merged){
            paint.setColor(0x27ffffff);paint.setStrokeWidth(Math.max(1,a.dp(1)*.5f));
            for(int i=1;i<trip.length;i++){
                float x=trip[i].getLeft();c.drawLine(x,h*.20f,x,h*.80f,paint);
            }
        }
        for(Cell cell:cells){
            if(cell.getVisibility()!=VISIBLE)continue;
            if(first&&merged){
                float x=cell.getLeft();
                paint.setColor(Palette.alpha(a.skins.colors.accent,133));paint.setStrokeWidth(Math.max(1,a.dp(1)));
                c.drawLine(x,h*.13f,x,h*.87f,paint);
            }
            if(!first){
                paint.setStyle(Paint.Style.FILL);paint.setStrokeWidth(Math.max(1,a.dp(1)*.55f));
                paint.setColor(cell.id==3?Palette.alpha(a.skins.colors.accent,94):0x2affffff);
                c.drawLine(cell.getLeft(),h*.21f,cell.getLeft(),h*.79f,paint);
            }
            first=false;
        }
    }
    private final class Trip extends View {
        final int id;
        final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path trace=new Path();
        String val="—",unit="";
        Trip(int i){super(VehicleStrip.this.a);id=i;}
        void show(String text,String suffix){
            if(id!=3&&getContentDescription()!=null&&val.equals(text)&&unit.equals(suffix))return;
            val=text;unit=suffix;
            setContentDescription(NAMES[id]+" "+val+" "+unit);
            invalidate();
        }
        void styleText(String text,int role,float size,float limit,int color){
            ink.setStyle(Paint.Style.FILL);ink.setTypeface(ThemeType.metric(a.skins.colors.id,role));
            ink.setTextSize(size);ink.setColor(color);
            float measured=ink.measureText(text);
            if(measured>limit&&measured>0)ink.setTextSize(size*Math.max(1,limit)/measured);
        }
        void drawLabel(Canvas canvas,String text,float x,float y){
            canvas.drawText(text,x,y-(ink.ascent()+ink.descent())*.5f,ink);
        }
        private void tripIcon(Canvas c,float x,float y,float size,int color){
            c.save();c.translate(x,y-size/2);c.scale(size/24,size/24);
            ink.setStyle(Paint.Style.STROKE);ink.setColor(color);
            ink.setStrokeWidth(1.8f);ink.setStrokeJoin(Paint.Join.ROUND);
            trace.rewind();
            if(id==0){
                trace.moveTo(2,17);trace.lineTo(2,8);trace.lineTo(7,3);trace.lineTo(17,3);
                trace.lineTo(22,8);trace.lineTo(22,17);trace.lineTo(17,17);trace.lineTo(17,12);
                trace.lineTo(7,12);trace.lineTo(7,17);trace.close();
                c.drawLine(8,21,16,21,ink);c.drawLine(8,7,16,7,ink);
            }else if(id==1){
                c.drawCircle(12,12,10,ink);
                trace.moveTo(12,5);trace.lineTo(12,12);trace.lineTo(17,15);
            }else if(id==2){
                c.drawArc(1,3,23,25,154,232,false,ink);
                c.drawLine(12,4,12,7,ink);c.drawLine(12,16,18,9,ink);
            }else{
                trace.moveTo(1,18);trace.lineTo(7,12);trace.lineTo(12,16);
                trace.lineTo(19,6);trace.lineTo(23,10);
            }
            c.drawPath(trace,ink);c.restore();
        }
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight();
            if(w<=1||h<=1)return;
            float u=Math.min(getResources().getDisplayMetrics().density,h/48f);
            Palette p=a.skins.colors;float space=w-Math.min(w*.12f,10*u);
            float icon=p.id==Palette.DOOM&&space>=60*u?16*u:0;
            String title=id==3&&space-icon>=77*u?"趋势 · 60s":NAMES[id];
            styleText(title,0,11.7f*u,space-icon,p.muted);
            float titleX=(w-ink.measureText(title)-icon)*.5f;
            drawLabel(c,title,titleX+icon,h*.285f);
            if(icon>0)tripIcon(c,titleX,h*.285f,12*u,p.accent);
            if(id==3){
                long now=android.os.SystemClock.elapsedRealtime();
                int max=20,count=0;
                for(int k=0;k<60;k++){int v=dataWindow.speed(now,k);if(v>=0){count++;max=Math.max(max,v);}}
                if(count==0){
                    styleText("—",1,17*u,space,0xffbfc6d0);
                    drawLabel(c,"—",(w-ink.measureText("—"))/2,h*.695f);return;
                }
                float l=(w-space)/2+3*u,r=w-l,base=h*.835f;
                ink.setColor(0x3affffff);ink.setStrokeWidth(u*.65f);c.drawLine(l,base,r,base,ink);
                trace.reset();boolean open=false;float x=l,y=base;
                for(int k=59;k>=0;k--){
                    int v=dataWindow.speed(now,k);
                    if(v<0){open=false;continue;}
                    x=l+(r-l)*(59-k)/59f;y=base-h*.30f*v/max;
                    if(open)trace.lineTo(x,y);else trace.moveTo(x,y);
                    open=true;
                }
                ink.setStyle(Paint.Style.STROKE);ink.setColor(p.accent);ink.setStrokeWidth(1.5f*u);
                ink.setStrokeJoin(Paint.Join.ROUND);c.drawPath(trace,ink);
                ink.setStyle(Paint.Style.FILL);c.drawCircle(x,y,2.2f*u,ink);return;
            }
            float gap=unit.isEmpty()?0:3*u;
            styleText(unit,0,10*u,space*.38f,p.muted);float tail=ink.measureText(unit);
            styleText(val,1,18*u,space-tail-gap,val.equals("—")?0xffbfc6d0:Main.WHITE);
            float digits=ink.measureText(val),x=(w-digits-gap-tail)*.5f;
            drawLabel(c,val,x,h*.695f);
            if(!unit.isEmpty()){
                styleText(unit,0,10*u,space*.38f,p.muted);drawLabel(c,unit,x+digits+gap,h*.735f);
            }
        }
    }
    private final class Cell extends View {
        final int id;
        final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path=new Path();
        String value="—",unit="",label="";
        boolean empty=true;
        Cell(int n){super(VehicleStrip.this.a);id=n;setClickable(true);}
        void set(boolean enabled,String number,String suffix){
            setVisibility(enabled?VISIBLE:GONE);
            if(!enabled)return;
            boolean missing=number==null||number.trim().isEmpty()||number.contains("—")||number.contains("--");
            String next=missing?"—":number;
            if(missing)suffix="";
            String caption=mistLabel(id);
            if(value.equals(next)&&unit.equals(suffix)&&label.equals(caption))return;
            empty=missing;value=next;unit=suffix;label=caption;
            setContentDescription(label+" "+(empty?"暂无数据":value+" "+unit));
            invalidate();
        }
        private void font(int role,float size,int color){
            pen.setColor(color);pen.setStyle(Paint.Style.FILL);pen.setTextSize(size);
            pen.setTypeface(ThemeType.metric(a.skins.colors.id,role));pen.setLetterSpacing(0);
        }
        private void write(Canvas c,String text,float x,float y){
            c.drawText(text,x,y-(pen.ascent()+pen.descent())/2,pen);
        }
        private void icon(Canvas c,float x,float y,float size,int color){
            c.save();c.translate(x,y);c.scale(size/24f,size/24f);
            pen.setStyle(Paint.Style.STROKE);pen.setColor(color);
            pen.setStrokeWidth(1.9f);pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeJoin(Paint.Join.ROUND);
            path.reset();
            if(id==0){
                c.drawRoundRect(1.5f,5.5f,20,18.5f,3,3,pen);c.drawLine(22.5f,10,22.5f,14,pen);
                for(int i=0;i<3;i++)c.drawLine(6+4.5f*i,9,6+4.5f*i,15,pen);
            }else if(id==1&&last!=null&&last.data.cloud){
                c.drawCircle(5,17,3,pen);c.drawCircle(19,7,3,pen);
                path.moveTo(8,17);path.lineTo(15,17);path.quadTo(19,17,19,13);
                path.moveTo(16,7);path.lineTo(9,7);path.quadTo(5,7,5,11);c.drawPath(path,pen);
            }else if(id==1||id==2&&last!=null&&last.data.cloud){
                path.moveTo(14,1.8f);path.lineTo(4,13);path.lineTo(11,13);path.lineTo(9,22);
                path.lineTo(20,10);path.lineTo(13,10);path.close();c.drawPath(path,pen);
            }else if(id==2){
                c.drawArc(2,4,22,24,150,240,false,pen);
                c.drawLine(12,14,17,9,pen);pen.setStyle(Paint.Style.FILL);c.drawCircle(12,14,2,pen);
            }else{
                c.drawRoundRect(5,2,19,22,5,5,pen);
                c.drawLine(8,7,16,7,pen);c.drawLine(8,17,16,17,pen);
                float d=id==3?-1:1;
                c.drawLine(9,12-1.6f*d,12,12+1.6f*d,pen);c.drawLine(12,12+1.6f*d,15,12-1.6f*d,pen);
            }
            c.restore();
        }
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            Palette theme=a.skins.colors;float w=getWidth(),h=getHeight();
            if(w<1||h<1)return;
            float density=getResources().getDisplayMetrics().density;
            float u=Math.min(density,h/48f);
            boolean roomy=wide&&!merged&&w>u*117;
            float pad=Math.min(7*u,w*.06f);
            float icon=(roomy?21:merged?12:14)*u;
            float left=roomy?pad+icon+9*u:pad;
            float room=w-left-pad;
            float labelSize=(roomy?12.5f:11.7f)*u;
            float labelWidth=roomy?room:room-icon-4*u;
            font(0,labelSize,theme.muted);
            float measure=pen.measureText(label);
            if(measure>labelWidth)pen.setTextSize(labelSize*labelWidth/measure);
            float cluster=pen.measureText(label)+(roomy?0:icon+4*u);
            float labelX=roomy?left:(w-cluster)*.5f;
            if(roomy){
                pen.setColor(Palette.alpha(theme.accent,24));pen.setStyle(Paint.Style.FILL);
                c.drawCircle(pad+icon*.5f,h*.50f,icon*.73f,pen);
                icon(c,pad,(h-icon)*.5f,icon,theme.accent);
            }else{
                icon(c,labelX,h*.285f-icon*.5f,icon,theme.accent);labelX+=icon+4*u;
            }
            pen.setColor(theme.muted);pen.setStyle(Paint.Style.FILL);
            write(c,label,labelX,h*.285f);
            float valSize=(roomy?21.5f:18.5f)*u;
            float unitSize=(merged?10:11)*u;
            font(0,unitSize,theme.muted);
            float maxUnitWidth=room*0.62f;
            if(pen.measureText(unit)>maxUnitWidth){
                unitSize*=maxUnitWidth/pen.measureText(unit);
                font(0,unitSize,theme.muted);
            }
            float unitWidth=pen.measureText(unit),gap=unit.isEmpty()?0:4*u;
            font(1,valSize,empty?0xffbfc6d0:Main.WHITE);
            float max=Math.max(1,room-gap-unitWidth);
            if(pen.measureText(value)>max)pen.setTextSize(valSize*max/pen.measureText(value));
            float digits=pen.measureText(value);
            float x=roomy?left:(w-digits-gap-unitWidth)*.5f;
            float pulse=pulse(id);
            if(!empty){
                pen.setColor(Palette.mix(Main.WHITE,theme.accent,pulse*.72f));
                trace(c,id,w*.18f,h*.946f,w*.64f,1.25f*u,theme.accent);
            }
            write(c,value,x,h*.695f+u*pulse);
            font(0,unitSize,theme.muted);write(c,unit,x+digits+gap,h*.73f);
        }
    }
}
