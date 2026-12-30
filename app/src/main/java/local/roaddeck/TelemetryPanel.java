package local.roaddeck;

import android.graphics.*;
import android.view.View;
import java.util.Locale;
import static local.roaddeck.RideEnergy.Report.fmt;

/** One read-only drawing surface for the phone and the secondary cast layout. */
final class TelemetryPanel extends View implements CastPage.Trail {
    static final int CELLS=0,ENERGY=1,CONTROLLER=2;
    private final SettingsStyle ui;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String[] cells=new String[32],index=new String[32];
    private final String[] titles=new String[8],values=new String[8];
    private final int hot,cool;
    private String heading="",note="",extra="",footer="",empty="";
    private int mode;
    private AntStatus.Pack pack;
    private RideEnergy.Report report;
    TelemetryPanel(Main a){
        super(a);
        ui=new SettingsStyle(a);
        hot=ui.p.id==Palette.MIST?0xffaa4028:0xffff9f76;
        cool=ui.p.id==Palette.MIST?0xff087361:0xff65deb2;
        for(int i=0;i<index.length;i++)index[i]=Integer.toString(i+1);
    }
    TelemetryPanel(Main a,RideEnergy.Report r){this(a);energy(r,null,true);}
    private void item(int i,String label,String value){titles[i]=label;values[i]=value;}
    private static String degree(Integer v){return v==null?"—":v+"°";}
    private void finish(){
        footer=extra.isEmpty()?note:note+"   /   "+extra;
        StringBuilder s=new StringBuilder(heading);
        for(int i=0;i<titles.length;i++)if(titles[i]!=null)s.append("，").append(titles[i]).append(values[i]);
        setContentDescription(s.append("，").append(footer).toString());invalidate();
    }
    void battery(AntStatus data){
        mode=CELLS;pack=data==null?null:data.pack;
        heading="电芯健康   /   单体电压 mV";
        empty=pack==null?"等待蚂蚁保护板实时数据":"单体电压校验未通过";
        boolean ok=pack!=null&&pack.mv.length>0;
        StringBuilder temps=new StringBuilder();
        if(pack!=null){
            for(int i=0;i<pack.mv.length;i++)cells[i]=Integer.toString(pack.mv[i]);
            for(int i=0;i<pack.probes.length;i++)temps.append("T").append(i+1).append(" ").append(degree(pack.probes[i])).append("    ");
            extra="温差 "+degree(pack.temperatureDelta)+"    MOS "+degree(pack.mos)+"    板温 "+degree(pack.board);
        }
        if(pack==null)extra="";
        note=pack==null?"连接后显示每串电压、均衡和温度探头":temps.toString();
        item(0,"最低",ok?"#"+index[pack.low]+"  "+cells[pack.low]:"—");
        item(1,"最高",ok?"#"+index[pack.high]+"  "+cells[pack.high]:"—");
        item(2,"压差",ok?pack.spread+" mV":"—");
        item(3,"均衡",!ok||pack.balancing<0?"—":pack.balancing==0?"未均衡":Long.bitCount(pack.balancing)+" 串 •");
        item(4,"剩余容量",ok?fmt(pack.leftAh,"Ah"):"—");
        item(5,"总容量",ok?fmt(pack.totalAh,"Ah"):"—");
        item(6,"累计容量",ok?fmt(pack.throughputAh,"Ah"):"—");
        item(7,"最高探头",pack==null?"—":degree(pack.hottest));
        finish();
    }
    void energy(RideEnergy.Report r,AntStatus data,boolean history){
        mode=ENERGY;report=r;
        heading=(history?"骑行报告":"本次能耗")+"   /   功率幅值"+(data==null?"":"   "+fmt(Math.abs(data.displayWatts)/1000,"kW"));
        empty=r==null?"等待骑行时的 GPS 和保护板数据":"该段未获取有效功率，暂无曲线";
        double rate=r==null?Double.NaN:r.efficiency();
        item(0,"净耗电",r==null?"—":r.amount());
        item(1,"平均能耗",fmt(rate,"Wh/km"));
        item(2,"百公里",fmt(rate/10,"kWh"));
        item(3,"行驶充入",r==null?"—":r.recovery());
        item(4,"峰值电流",r!=null&&r.amps>=0?fmt(r.amps,"A"):"—");
        item(5,"峰值功率",r!=null&&r.watts>=0?fmt(r.watts/1000,"kW"):"—");
        item(6,"最大压差",r!=null&&r.spread>=0?r.spread+" mV":"—");
        item(7,history?"采样里程":"估算续航",history?fmt(r.distance/1000,"km"):fmt(r==null?Double.NaN:r.range(data),"km"));
        note=r==null?"行驶采样满 100 米显示均耗":r.estimated?"容量差估算净耗电 · 不推算回收":
            r.distance<=0?"缺少连续有效的能耗数据":"按有向功率积分 · 停车与断连不计";
        extra=r==null?"满 500 米估算续航":"有效 "+String.format(Locale.ROOT,"%.2f km",r.distance/1000);
        finish();
    }
    void controller(AptCapture.Sample s,int wheel,String source){
        mode=CONTROLLER;
        heading="APT A8   /   控制器诊断";
        boolean live=s!=null;
        item(0,"母线电压",live?s.voltage():"—");
        item(1,"电流 · 估算",live?s.current():"—");
        item(2,"电机转速",live?s.speed():"—");
        item(3,"骑行模式",live?s.gear():"—");
        item(4,"控制器温度",live?s.temperature(true):"—");
        item(5,"电机温度",live?s.temperature(false):"—");
        item(6,"故障位 · 待核",live?String.format(Locale.ROOT,"0x%04X",s.fault):"—");
        item(7,"轮速 · 估算",wheel<0?"—":wheel+" km/h");
        throttle=live?s.throttle():-1;
        empty=live?"电门信号超出范围":"等待控制器实时数据";
        pedal=live?"电门估算   "+throttle+"%    /    "+fmt(s.throttleCv*.01,"V"):"";
        note=source;
        extra=!live?"只读":s.tailMatch<0?"帧尾冲突 · 禁用本帧轮速":s.tailMatch>0?"帧尾比对一致 · 未校准":"帧尾待比对 · 未校准";
        finish();
    }
    private int throttle;
    private String pedal;
    private void label(Canvas c,String text,float x,float y,float size,float width,int color,boolean bold){
        p.setTextAlign(Paint.Align.CENTER);p.setFakeBoldText(bold);p.setTextSize(size);p.setColor(color);
        float measured=p.measureText(text);
        if(measured>width)p.setTextSize(size*width/measured);
        c.drawText(text,x,y-(p.ascent()+p.descent())*.5f,p);
    }
    private void bar(Canvas c,float x,float y,float right,float bottom,int color){
        p.setColor(color);c.drawRoundRect(x,y,right,bottom,4,4,p);
    }
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int w=MeasureSpec.getSize(widthSpec);
        int dp=w<ui.a.dp(500)?415:192;
        setMeasuredDimension(w,resolveSize(ui.a.dp(dp),heightSpec));
    }
    @Override protected void onDraw(Canvas c){
        drawPanel(c,getWidth(),getHeight(),getWidth()<ui.a.dp(500));
    }
    @Override public void castRoute(Canvas c,int w,int h){
        drawPanel(c,w,h,false);
    }
    private void drawPanel(Canvas c,int w,int h,boolean compact){
        if(w<=0||h<=0)return;
        int save=c.save();
        c.clipRect(0,0,w,h);
        float height=compact?568:306;
        float scale=Math.min(w/(compact?390f:740f),h/height);
        c.translate(0,(h-height*scale)/2);
        c.scale(scale,scale);
        float width=w/scale;
        p.setColor(ui.paper);c.drawRoundRect(0,0,width,height,18,18,p);
        label(c,heading,width/2,19,21,width-28,ui.accent,true);
        int cols=compact?2:4;
        float col=(width-20)/cols;
        for(int i=0;i<8;i++){
            float left=10+col*(i%cols),top=37+58*(i/cols);
            bar(c,left+3,top,left+col-3,top+54,ui.wash);
            label(c,titles[i],left+col/2,top+14,17,col-14,ui.muted,false);
            label(c,values[i],left+col/2,top+37,23,col-14,ui.ink,true);
        }
        if(compact)c.translate(0,116);
        if(compact&&mode!=CELLS)c.translate(0,60);
        if(mode==CELLS&&pack!=null&&pack.mv.length>0){
            int n=pack.mv.length,columns=compact?(n+3)/4:n>16?(n+1)/2:n;
            float dx=(width-24)/columns;
            for(int i=0;i<n;i++){
                float x=12+dx*(i%columns),y=(compact||n>16?158:185)+59*(i/columns);
                int color=pack.spread==0?ui.accent:i==pack.low?hot:i==pack.high?cool:ui.accent;
                float ratio=(pack.mv[i]-pack.mv[pack.low]+10f)/(pack.spread+20f);
                bar(c,x+4,y+18*(1-ratio),x+dx-4,y+19,color);
                label(c,cells[i],x+dx/2,y+31,18,dx-4,ui.ink,true);
                boolean balancing=pack.balancing>0&&(pack.balancing&(1L<<i))!=0;
                label(c,balancing?"• "+index[i]:index[i],x+dx/2,y+49,16,dx-4,balancing?cool:ui.muted,balancing);
            }
        }else if(mode==ENERGY&&report!=null&&report.watts>=0){
            float dx=(width-36)/report.curve.length;
            bar(c,18,271,width-18,273,ui.line);
            for(int i=0;i<report.curve.length;i++){
                int v=report.curve[i];if(v<0)continue;
                float x=18+dx*(i+.5f),half=Math.min(12,dx*.43f);
                bar(c,x-half,269-(float)(101*v/Math.max(1,report.watts)),x+half,272,ui.accent);
            }
        }else if(mode==CONTROLLER&&throttle>=0){
            label(c,pedal,width/2,197,24,width-44,ui.ink,true);
            bar(c,35,227,width-35,246,ui.wash);
            if(throttle>0)bar(c,35,227,35+(width-70)*throttle/100,246,ui.accent);
        }else label(c,empty,width/2,216,22,width-30,ui.muted,false);
        if(compact){
            if(mode!=CELLS)c.translate(0,-60);
            label(c,note,width/2,410,18,width-24,ui.muted,false);
            label(c,extra,width/2,433,18,width-24,ui.muted,false);
        }else label(c,footer,width/2,289,18,width-24,ui.muted,false);
        c.restoreToCount(save);
    }
}
