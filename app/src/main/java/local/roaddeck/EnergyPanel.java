package local.roaddeck;

import android.graphics.*;
import android.view.*;
import java.util.Locale;

/** Dedicated right-hand telemetry. Does not poll hardware or retain historical readings. */
final class EnergyPanel extends ViewGroup {
    private final Main a;
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect=new RectF();
    private final Path path=new Path();
    private final View charge,output,wheels;
    private boolean bms,tyres,rush,manual;
    private float batteryLevel;
    private int percent=-1,hot,muted;
    private float u;
    private String firstLabel="",secondLabel="",firstValue="—",secondValue="—",firstUnit="",secondUnit="",front="—",rear="—",frontC="",rearC="";
    private static final int WHITE=0xfffcfbff;
    EnergyPanel(Main host){
        super(host);a=host;setWillNotDraw(false);
        charge=zone(0);output=zone(0);wheels=zone(VehicleCenter.VEHICLES);
        setVisibility(GONE);
    }
    private View zone(int page){
        View v=new View(a);v.setFocusable(true);v.setForeground(PressFeedback.newLayer());
        v.setOnClickListener(k->{if(a.screen==0&&!a.roadMap.driving()){
            if(page==0)a.vehicle.openBattery();else a.vehicle.openMetric(page);
        }});
        addView(v);return v;
    }
    private String number(String raw){
        if(raw==null||raw.isEmpty()||raw.contains("—")||raw.contains("--"))return "—";
        return raw;
    }
    private String temperature(String val){
        String v=number(val);
        return v.equals("—")?"":v.replace("°C","").replace("℃","").trim()+"°C";
    }
    void bind(boolean showBms,BatteryReadout data,boolean showTires,String f,String r,String ft,String rt,boolean byHand){
        boolean changed=bms!=showBms||tyres!=showTires;
        bms=showBms;tyres=showTires;manual=byHand;
        percent=data.percent;
        firstLabel=data.cloud?data.middleLabel:data.lastLabel;
        firstValue=data.cloud?data.middle:data.last;
        firstUnit=data.cloud?data.middleUnit:data.lastUnit;
        secondLabel=data.cloud?data.lastLabel:data.middleLabel;
        secondValue=data.cloud?data.last:data.middle;
        secondUnit=data.cloud?data.lastUnit:data.middleUnit;
        front=number(f);rear=number(r);
        frontC=front.equals("—")?"":temperature(ft);rearC=rear.equals("—")?"":temperature(rt);
        charge.setContentDescription("车辆电量 "+(percent<0?"暂无数据":percent+"%"));
        output.setContentDescription(firstLabel+" "+firstValue+" "+firstUnit+"，"+secondLabel+" "+secondValue+" "+secondUnit);
        wheels.setContentDescription((manual?"手录 ":"")+"前轮胎压 "+front+" bar "+frontC+"，后轮胎压 "+rear+" bar "+rearC);
        if(changed){requestLayout();a.gauges.requestLayout();}
        invalidate();
    }
    boolean available(){return bms||tyres;}
    private void slot(View v,int l,int t,int r,int b,boolean visible,boolean layout){
        v.setVisibility(visible?VISIBLE:GONE);
        if(!visible)return;
        if(layout)v.layout(l,t,r,b);
        else v.measure(MeasureSpec.makeMeasureSpec(Math.max(0,r-l),MeasureSpec.EXACTLY),
                       MeasureSpec.makeMeasureSpec(Math.max(0,b-t),MeasureSpec.EXACTLY));
    }
    private void arrange(boolean layout){
        int w=getMeasuredWidth(),h=getMeasuredHeight();
        boolean light=a.skins.colors.id==Palette.RUSH;
        int base=tyres?Math.round(h*(light?.642f:.632f)):h;
        int split=Math.round(w*.494f),divider=Math.round(base*.51f);
        slot(charge,0,0,light?split:w,light?base:divider,bms,layout);
        slot(output,light?split:0,light?0:divider,w,base,bms,layout);
        slot(wheels,0,bms?base:0,w,h,tyres,layout);
    }
    @Override protected void onMeasure(int w,int h){
        setMeasuredDimension(MeasureSpec.getSize(w),MeasureSpec.getSize(h));arrange(false);
    }
    @Override protected void onLayout(boolean change,int l,int t,int r,int b){arrange(true);}
    private void ink(int color){pen.setStyle(Paint.Style.FILL);pen.setColor(color);pen.setShader(null);}
    private void line(Canvas c,float l,float t,float r,float b,int color,float width){
        ink(color);pen.setStrokeWidth(width);c.drawLine(l,t,r,b,pen);
    }
    private void text(Canvas c,String value,float x,float y,float size,float max,int color,int role,boolean right){
        ink(color);pen.setTextAlign(right?Paint.Align.RIGHT:Paint.Align.LEFT);
        pen.setTypeface(ThemeType.metric(a.skins.colors.id,role));pen.setTextSize(size*u);
        float n=pen.measureText(value);
        if(n>max&&n>0)pen.setTextSize(size*u*Math.max(1,max)/n);
        c.drawText(value,x,y-(pen.ascent()+pen.descent())*.5f,pen);
    }
    private void stroke(int color,float thickness){
        ink(color);pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(thickness);
        pen.setStrokeJoin(Paint.Join.ROUND);pen.setStrokeCap(Paint.Cap.ROUND);
    }
    private void rounded(Canvas c,float x,float y,float w,float h,float radius,int color){
        ink(color);rect.set(x,y,x+w,y+h);c.drawRoundRect(rect,radius,radius,pen);
    }
    private void halo(Canvas c,float x,float y,float r,int color){
        ink(WHITE);pen.setShader(new RadialGradient(x,y,r,color,Palette.alpha(color,0),Shader.TileMode.CLAMP));
        c.drawCircle(x,y,r,pen);
    }
    private void middle(Canvas c,String s,float x,float y,float sz,float max,int color,int weight){
        text(c,s,x,y,sz,max,color,weight,false);
    }
    private void centered(Canvas c,String value,float x,float y,float size,float max,int color,int role){
        ink(color);pen.setTextAlign(Paint.Align.CENTER);
        pen.setTypeface(ThemeType.metric(a.skins.colors.id,role));pen.setTextSize(size*u);
        float n=pen.measureText(value);
        if(n>max&&n>0)pen.setTextSize(size*u*max/n);
        c.drawText(value,x,y-(pen.ascent()+pen.descent())*.5f,pen);
    }
    private void reading(Canvas c,String val,String suffix,float x,float cy,float max,float size,int color){
        if(suffix.isEmpty()||"—".equals(val)){text(c,val,x,cy,size,max,"—".equals(val)?muted:WHITE,2,false);return;}
        float suffixWidth=(suffix.length()==1?10:suffix.length()==2?18:20)*u;
        text(c,val,x,cy,size,Math.max(u,max-suffixWidth-3*u),val.equals("—")?muted:WHITE,2,false);
        float span=pen.measureText(val);
        text(c,suffix,x+span+3*u,cy+2*u,10,suffixWidth,color,1,false);
    }
    private void race(Canvas c,float w,float bottom){
        float k=12*u;
        path.reset();path.moveTo(0,u);path.lineTo(w-k,u);path.lineTo(w-u,k);
        path.lineTo(w-u,bottom-2*u);path.lineTo(0,bottom-2*u);path.close();
        ink(WHITE);pen.setShader(new LinearGradient(0,0,w,bottom,0xff20242a,0xff0d1015,Shader.TileMode.CLAMP));
        c.drawPath(path,pen);
        line(c,0,u,w-k,u,hot,1.4f*u);line(c,w-k,u,w-u,k,hot,1.4f*u);
        float mid=bottom*.51f;
        line(c,9*u,mid,w-9*u,mid,0x36ffffff,.75f*u);
        text(c,"车辆电量",10*u,mid*.28f,11,w*.42f,muted,1,false);
        reading(c,percent<0?"—":Integer.toString(percent),"%",9*u,mid*.685f,w*.40f,26,hot);
        float left=w*.45f,right=w-13*u,seg=(right-left-4*u)/16;
        float top=mid*.42f,base=mid*.82f;
        for(int i=0;i<16;i++){
            float x=left+i*seg;
            path.reset();path.moveTo(x,base);path.lineTo(x+5*u,top);
            path.lineTo(x+5*u+seg*.73f,top);path.lineTo(x+seg*.73f,base);path.close();
            ink(percent>=0&&batteryLevel*16>i?hot:0xff3c4048);c.drawPath(path,pen);
        }
        for(int i=0;i<=4;i++){
            float x=left+5*u+i*4*seg;
            line(c,x,top-2*u,x,top-6*u,i==4?hot:0x96bdc0ca,.85f*u);
        }
        line(c,w*.52f,mid+8*u,w*.52f,bottom-10*u,0x38ffffff,.8f*u);
        for(int i=0;i<2;i++){
            float x=i==0?10*u:w*.52f+10*u;
            String tag=i==0?firstLabel:secondLabel;
            float ty=mid+(bottom-mid)*.28f;
            line(c,x,ty+3*u,x+3*u,ty-3*u,hot,2.3f*u);
            text(c,tag,x+8*u,ty,11,w*.33f,muted,1,false);
            reading(c,i==0?firstValue:secondValue,i==0?firstUnit:secondUnit,x,mid+(bottom-mid)*.68f,
                (i==0?w*.52f:w*.48f)-16*u,20,hot);
        }
    }
    private void light(Canvas c,float w,float bottom){
        float cx=w*.24f,cy=bottom*.50f,r=Math.min(w*.201f,bottom*.413f);
        halo(c,cx,cy,r*1.52f,Palette.alpha(hot,39));
        rect.set(cx-r,cy-r,cx+r,cy+r);
        for(int j=0;j<40;j++){
            boolean lit=percent>=0&&batteryLevel*40>j;
            stroke(lit?hot:0xff4d415f,3.2f*u);pen.setStrokeCap(Paint.Cap.BUTT);
            c.drawArc(rect,128+j*7.1f,5.4f,false,pen);
        }
        float inner=r-5*u;
        rect.set(cx-inner,cy-inner,cx+inner,cy+inner);
        stroke(Palette.alpha(hot,89),.75f*u);c.drawArc(rect,128,284,false,pen);
        if(percent>0){
            stroke(hot,1.7f*u);c.drawArc(rect,128,284*batteryLevel,false,pen);
        }
        centered(c,percent<0?"—":percent+"%",cx,cy,21,r*1.5f,WHITE,2);
        centered(c,"电量",cx,cy+r*.77f,10.5f,r*1.18f,hot,1);
        float l=w*.535f;
        line(c,l,bottom*.5f,w-10*u,bottom*.5f,Palette.alpha(hot,73),.8f*u);
        for(int j=0;j<2;j++){
            float top=bottom*.5f*j;
            text(c,j==0?firstLabel:secondLabel,l,top+bottom*.145f,10.8f,w*.37f,muted,0,false);
            reading(c,j==0?firstValue:secondValue,j==0?firstUnit:secondUnit,l,top+bottom*.339f,w-l-7*u,19.5f,hot);
        }
    }
    private void tyres(Canvas c,float w,float top,float bottom){
        float mid=w/2,cy=(top+bottom)*.5f,band=bottom-top;
        if(rush){
            rounded(c,2*u,top+u,w-4*u,band-2*u,12*u,0xff1d172c);
            halo(c,mid,cy,band*.71f,Palette.alpha(hot,32));
            line(c,mid,cy-12*u,mid,cy+12*u,0x75b8a8d5,1.5f*u);
            for(int j=0;j<2;j++){
                float y=cy+(j==0?-10:10)*u;
                rect.set(mid-4*u,y-7*u,mid+4*u,y+7*u);
                stroke(j==0?hot:0xffb8a9da,1.3f*u);c.drawRoundRect(rect,3*u,3*u,pen);
                line(c,mid-2*u,y,mid+2*u,y,hot,u);
                float dir=j==0?-1:1;
                line(c,mid+dir*5*u,y,mid+dir*12*u,y,Palette.alpha(hot,151),u);
            }
        }else{
            rounded(c,0,top+2*u,w,band-2*u,3*u,0xff17191e);
            line(c,0,top+2*u,w,top+2*u,Palette.alpha(hot,145),u);
            line(c,mid,top+10*u,mid,bottom-8*u,0x38ffffff,u);
        }
        for(int j=0;j<2;j++){
            float start=j==0?10*u:mid+(rush?16:10)*u;
            float room=mid-(rush?24:18)*u;
            String name=j==0?"前轮":"后轮";
            String stamp=j==0?frontC:rearC;
            String label=manual?name+"·手录":name+"胎压";
            float labelY=cy-10*u,numberY=cy+10*u;
            float right=start+room;
            text(c,label,start,labelY,10.4f,stamp.isEmpty()?room:room*.60f,muted,0,false);
            if(!stamp.isEmpty())text(c,stamp,right,labelY,10,room*.37f,hot,1,true);
            reading(c,j==0?front:rear,"bar",start,numberY,room,20,hot);
        }
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;
        Palette p=a.skins.colors;rush=p.id==Palette.RUSH;
        VehicleStrip strip=a.vehicle.instrument();
        batteryLevel=strip.soc();
        float pulse=bms?Math.max(strip.pulse(0),Math.max(strip.pulse(1),strip.pulse(2))):0;
        if(tyres)pulse=Math.max(pulse,Math.max(strip.pulse(3),strip.pulse(4)));
        hot=Palette.mix(p.accent,WHITE,pulse*.4f);muted=p.muted;u=Math.min(w/199f,h/162f);
        if(rush){
            rect.set(0,0,w,h);ink(WHITE);
            pen.setShader(new LinearGradient(0,0,w,h,0xff241938,0xff100d1e,Shader.TileMode.CLAMP));
            c.drawRoundRect(rect,14*u,14*u,pen);
            stroke(Palette.alpha(hot,87),u);rect.inset(.75f*u,.75f*u);c.drawRoundRect(rect,14*u,14*u,pen);
        }
        float lower=tyres?wheels.getTop():h;
        if(bms){if(rush)light(c,w,lower);else race(c,w,lower);}
        if(tyres)tyres(c,w,lower,h);
    }
}
