package local.roaddeck;

import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** Reflow the same live speed, trip and route views, preserving their state and accessibility. */
final class Gauge extends ViewGroup {
    private final Main a;
    private final TextView unit;
    private final DashboardArt.Meter scale;
    private final RideWindow history=new RideWindow();
    RideWindow history(){return history;}
    private final WideDial wide;
    private final ModeBadge mode;
    private final DriveMode.Slot slot=new DriveMode.Slot();
    void gear(DriveMode value){
        mode.bind(value);
        wide.invalidate();
    }
    void duskSplit(float split){
        mode.setTranslationX(-.208f*split*getWidth());
    }
    final EnergyPanel energy;
    private final View duskPanel;
    private boolean expanded,home,standard,layoutDirty=true;
    void invalidateArt(){wide.invalidate();}
    void resetHistory(){history.reset();wide.invalidate();}
    void sample(){
        int km=-1;
        try{km=Integer.parseInt(a.speed.getText().toString());}catch(NumberFormatException ignored){}
        history.sample(android.os.SystemClock.elapsedRealtime(),km);
        if(a.wingPage)a.wing.reading(km);
        if(a.thunderPage)a.thunder.reading(km);
        if(a.mist!=null&&a.mist.isAttachedToWindow())a.mist.reading(km);
        if(expanded||standard)wide.reading(km);
    }
    @Override protected void dispatchDraw(android.graphics.Canvas canvas){
        super.dispatchDraw(canvas);
        a.motion.trim(canvas,getWidth(),getHeight());
    }
    void expanded(boolean value){
        if(expanded!=value||layoutDirty){expanded=value;layoutDirty=false;style();}
        sample();
    }
    Gauge(Main host){
        super(host);a=host;scale=new DashboardArt.Meter(a);
        scale.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(scale);wide=new WideDial(a,history);wide.setVisibility(GONE);addView(wide);energy=new EnergyPanel(a);addView(energy);
        a.speed=a.label("—",102,Main.WHITE);
        a.speed.setIncludeFontPadding(false);
        a.speed.setGravity(Gravity.CENTER);
        a.speed.addTextChangedListener(new TextWatcher(){
            @Override public void beforeTextChanged(CharSequence s,int p,int n,int l){}
            @Override public void onTextChanged(CharSequence s,int p,int n,int l){scale.reading(s);sample();}
            @Override public void afterTextChanged(Editable s){}
        });
        addView(a.speed);
        unit=a.label("km/h",16,Main.MINT);
        a.skins.font(unit,1);addView(unit);
        a.trip=a.button("本次行程   0.00 km",0,Main.WHITE,v->a.resetTrip());
        a.trip.setAutoSizeTextTypeUniformWithConfiguration(11,16,1,2);
        addView(a.trip);a.buildGuidance(this);
        duskPanel=new View(a);
        duskPanel.setContentDescription("暮光 · 切换功率曲线和音乐");
        PressFeedback.attach(duskPanel);
        duskPanel.setOnClickListener(v->wide.nextPanel());
        addView(duskPanel);
        mode=new ModeBadge(a);addView(mode);
        style();
    }
    void enlarge(boolean home){
        if(this.home==home&&!layoutDirty)return;
        this.home=home;layoutDirty=true;
        a.speed.setAutoSizeTextTypeUniformWithConfiguration(11,home?148:102,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        unit.setAutoSizeTextTypeUniformWithConfiguration(11,home?19:16,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        a.trip.setAutoSizeTextTypeUniformWithConfiguration(11,home?19:16,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        changed();
    }
    void changed(){requestLayout();scale.invalidate();wide.invalidate();}
    void style(){
        int style=a.skins.colors.id;
        standard=!expanded&&(style==Palette.DOOM||home&&(ThemeCluster.supports(style)||style==Palette.EVA));
        boolean custom=expanded||standard;
        wide.setStandard(standard);
        wide.setVisibility(custom?VISIBLE:GONE);
        scale.setVisibility(custom?GONE:VISIBLE);
        a.skins.font(a.speed,2);
        a.skins.font(unit,1);
        scale.reading(a.speed.getText());
        a.speed.setAlpha(custom||style==Palette.RUSH?0f:1f);
        unit.setAlpha(custom||style==Palette.RUSH?0f:1f);
        a.trip.setAlpha(custom?0f:1f);
        a.trip.setVisibility(expanded&&ThemeCluster.supports(style)&&style!=Palette.DUSK?GONE:VISIBLE);
        a.trip.setContentDescription(custom?"本次行程，点击重置":null);
        a.speed.setTextColor(style==Palette.SPORT?a.skins.colors.accent:Main.WHITE);
        requestLayout();scale.invalidate();
    }
    private int px(float x){return Math.round(x*getMeasuredWidth()/416);}
    private int py(float y){return Math.round(y*getMeasuredHeight()/168);}
    private void rect(View view,float x,float y,float w,float h,boolean layout){
        int l=px(x),t=py(y),r=px(x+w),b=py(y+h);
        if(layout)view.layout(l,t,r,b);
        else view.measure(MeasureSpec.makeMeasureSpec(r-l,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(b-t,MeasureSpec.EXACTLY));
    }
    private void format(boolean layout){
        formatDial(layout);
        if(!mode.active())return;
        int id=a.skins.colors.id;
        int w=expanded||standard?wide.getMeasuredWidth():getMeasuredWidth();
        slot.layout(id,expanded,a.hasGuidance(),w,getMeasuredHeight(),a.dialInset(wide));
        if(id!=Palette.DUSK)mode.setTranslationX(0);
        if(layout)mode.layout(slot.x,slot.y,slot.x+slot.w,slot.y+slot.h);
        else mode.measure(MeasureSpec.makeMeasureSpec(slot.w,MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(slot.h,MeasureSpec.EXACTLY));
    }
    private void formatDial(boolean layout){
        boolean dusk=(standard||expanded)&&a.skins.colors.id==Palette.DUSK;
        duskPanel.setVisibility(dusk&&!a.hasGuidance()?VISIBLE:GONE);
        if(dusk){
            energy.setVisibility(GONE);
            rect(wide,0,0,416,168,layout);
            boolean guide=a.hasGuidance();
            float span=guide?243:416;
            rect(a.speed,span*.31f,32,span*.38f,67,layout);
            rect(unit,span*.41f,98,span*.18f,18,layout);
            rect(a.trip,span*.29f,117,span*.42f,48,layout);
            rect(duskPanel,257,12,159,144,layout);
            rect(a.guidePanel,250,6,163,156,layout);
            a.guidePanel.setVisibility(guide?VISIBLE:INVISIBLE);
            return;
        }
        boolean split=expanded&&energy.available()&&Palette.energySide(a.skins.colors.id,getMeasuredWidth(),getMeasuredHeight(),getResources().getDisplayMetrics().density,a.hasGuidance());
        energy.setVisibility(split?VISIBLE:GONE);
        if(split){
            int right=Palette.energyWidth(getMeasuredWidth(),getResources().getDisplayMetrics().density);
            int left=getMeasuredWidth()-right-a.dp(9);
            if(layout){
                wide.layout(0,0,left,getMeasuredHeight());
                energy.layout(getMeasuredWidth()-right,0,getMeasuredWidth(),getMeasuredHeight());
            }else{
                int h=MeasureSpec.makeMeasureSpec(getMeasuredHeight(),MeasureSpec.EXACTLY);
                wide.measure(MeasureSpec.makeMeasureSpec(left,MeasureSpec.EXACTLY),h);
                energy.measure(MeasureSpec.makeMeasureSpec(right,MeasureSpec.EXACTLY),h);
            }
            boolean guide=a.hasGuidance();
            float edge=left*416f/getMeasuredWidth();
            float span=edge*(guide?482f/704:1f);
            float center=a.skins.colors.id==Palette.SPORT?span*.81f:span*.25f;
            rect(a.speed,center-span*.18f,15,span*.36f,83,layout);
            rect(unit,Math.min(span-26,center+span*.16f),55,25,24,layout);
            rect(a.guidePanel,span+3,3,Math.max(1,edge-span-5),161,layout);
            a.guidePanel.setVisibility(guide?VISIBLE:INVISIBLE);
            return;
        }
        if((standard||expanded)&&a.skins.colors.id==Palette.EVA){
            rect(wide,0,0,416,168,layout);
            boolean guide=a.hasGuidance();
            rect(a.speed,5,34,standard?153:103,84,layout);
            rect(unit,standard?155:105,92,29,20,layout);
            rect(a.trip,2,121,standard?99:64,47,layout);
            rect(a.guidePanel,standard?204:132,9,standard?208:157,150,layout);
            a.guidePanel.setVisibility(guide?VISIBLE:INVISIBLE);
            return;
        }
        if(standard){
            rect(wide,0,0,416,168,layout);
            boolean guide=a.hasGuidance();
            int style=a.skins.colors.id;
            if(style==Palette.DOOM&&home&&!guide){
                rect(a.speed,4,28,81,68,layout);
                rect(unit,85,68,30,23,layout);
                rect(a.trip,2,136,48,32,layout);
                a.guidePanel.setVisibility(INVISIBLE);
                return;
            }
            float span=guide?250:416;
            float center=style==Palette.DOOM?span*.14f:style==Palette.SPORT?span*.78f:(style==Palette.HALO||style==Palette.PRISM)?span*.5f:span*.27f;
            rect(a.speed,Math.max(0,center-span*.19f),17,style==Palette.DOOM?span*.25f:span*.38f,66,layout);
            rect(unit,center+span*.12f,51,36,22,layout);
            rect(a.trip,5,118,style==Palette.HALO?91:97,46,layout);
            rect(a.guidePanel,255,3,159,110,layout);
            a.guidePanel.setVisibility(guide?VISIBLE:INVISIBLE);
            return;
        }
        if(expanded){
            rect(wide,0,0,416,168,layout);
            if(ThemeCluster.supports(a.skins.colors.id)){
                boolean guide=a.hasGuidance();
                float limit=guide?482:704;
                int id=a.skins.colors.id;
                float cx=id==Palette.DOOM?limit*.14f:id==Palette.SPORT?limit*.81f:(id==Palette.HALO||id==Palette.PRISM)?limit*.50f:limit*.25f;
                rect(a.speed,Math.max(0,cx-limit*.16f)*416/704,15,(id==Palette.DOOM?.25f:.32f)*limit*416/704,70,layout);
                rect(unit,(cx+limit*.16f)*416/704,21,25,22,layout);
                rect(a.trip,5,118,Math.max(53,(limit/4-12)*416/704),47,layout);
                rect(a.guidePanel,290,4,124,159,layout);
                a.guidePanel.setVisibility(guide?VISIBLE:INVISIBLE);return;
            }
            float ratio=Math.min(getMeasuredWidth()/510f,getMeasuredHeight()/190f)*416f/Math.max(1,getMeasuredWidth());
            float edge=8*ratio,wing=208-108*ratio;
            rect(a.trip,edge,29,wing,108,layout);
            rect(a.speed,152,43,112,78,layout);rect(unit,176,116,64,24,layout);
            rect(a.guidePanel,416-edge-wing,29,wing,108,layout);
            a.guidePanel.setVisibility(a.hasGuidance()?VISIBLE:INVISIBLE);
            return;
        }
        rect(scale,0,0,416,168,layout);
        boolean aside=a.hasGuidance();
        int style=a.skins.colors.id;
        if(style==Palette.RUSH){
            rect(a.speed,4,13,159,80,layout);rect(unit,160,68,46,25,layout);
            rect(a.trip,aside?6:106,138,193,29,layout);
            rect(a.guidePanel,211,0,203,101,layout);
        }else if(style==Palette.SPORT){
            float mid=aside?92:208;
            rect(a.speed,mid-91,22,159,91,layout);
            rect(unit,mid+59,69,49,27,layout);
            rect(a.trip,mid-88,102,176,33,layout);
            rect(a.guidePanel,205,2,208,125,layout);
        }else if(style==Palette.HALO){
            float mid=aside?102:208;
            rect(a.speed,mid-80,37,146,90,layout);rect(unit,mid+56,76,47,26,layout);
            rect(a.trip,mid-92,123,184,36,layout);
            rect(a.guidePanel,220,42,191,120,layout);
        }else if(style==Palette.ICE){
            float mid=aside?92:208;
            rect(a.speed,mid-62,22,124,80,layout);rect(unit,mid-32,95,64,24,layout);
            rect(a.trip,mid-89,133,178,34,layout);rect(a.guidePanel,196,4,217,159,layout);
        }else{
            rect(a.speed,4,15,132,88,layout);rect(unit,123,57,54,30,layout);
            rect(a.trip,2,104,181,39,layout);rect(a.guidePanel,189,0,225,166,layout);
        }
        a.guidePanel.setVisibility(aside?View.VISIBLE:View.INVISIBLE);
    }
    @Override protected void onMeasure(int w,int h){
        setMeasuredDimension(MeasureSpec.getSize(w),MeasureSpec.getSize(h));format(false);
    }
    @Override protected void onLayout(boolean change,int l,int t,int r,int b){format(true);}
}
