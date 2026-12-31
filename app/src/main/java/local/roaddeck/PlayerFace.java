package local.roaddeck;

import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import android.text.TextUtils;
import java.util.Locale;

/** One set of real controls; each surface has its own layout and cover size. */
final class PlayerFace extends ViewGroup {
    private final Main a;
    private final ImageView art;
    private final PressFeedback.Tween coverFade;
    void finishCover(){coverFade.finish();}
    void dropCover(){art.setImageDrawable(null);}
    boolean needsCover(){return art.getDrawable()==null;}
    void setCover(Bitmap next,boolean animate){
        coverFade.finish();
        Drawable before=art.getDrawable();
        if(!animate||before==null||!PressFeedback.enabled(art)||!art.isLaidOut()){
            art.setImageBitmap(next);return;
        }
        // Fade the old crop over the new bitmap. Do not build chains of TransitionDrawables.
        BitmapDrawable prev=before instanceof BitmapDrawable?(BitmapDrawable)before:null;
        if(prev==null||prev.getBitmap().isRecycled()){art.setImageBitmap(next);return;}
        BitmapDrawable ghost=new BitmapDrawable(getResources(),prev.getBitmap());
        final Matrix matrix=new Matrix(art.getImageMatrix());
        ghost.setBounds(before.getBounds());
        Drawable layer=new Drawable(){
            @Override public void draw(Canvas c){
                if(ghost.getBitmap().isRecycled())return;
                int save=c.save();c.concat(matrix);ghost.draw(c);c.restoreToCount(save);
            }
            @Override public void setAlpha(int n){ghost.setAlpha(n);invalidateSelf();}
            @Override public void setColorFilter(ColorFilter filter){ghost.setColorFilter(filter);}
            @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        };
        layer.setBounds(0,0,art.getWidth(),art.getHeight());
        art.setImageBitmap(next);art.getOverlay().add(layer);
        coverFade.start(150,t->layer.setAlpha(Math.round(255*(1-t))),()->art.getOverlay().remove(layer));
    }
    final TextView title,artist;
    private final TextView origin,elapsed,total;
    private final ImageView previous,next;
    private final View toggle;
    private final SeekBar seek;
    private final LinearLayout links;
    private final Meter meter;
    private final Rect[] bounds=new Rect[13];
    private final SeekBar volume;
    private boolean wingMusic(){return mode==2&&a.skins.colors.id==Palette.WING&&!a.skins.colors.photo;}
    private void updateVolume(){
        if(!wingMusic()||volume.isPressed())return;
        android.media.AudioManager audio=a.getSystemService(android.media.AudioManager.class);
        if(audio==null)return;
        int channel=android.media.AudioManager.STREAM_MUSIC;
        volume.setEnabled(!audio.isVolumeFixed());
        volume.setMax(audio.getStreamMaxVolume(channel));
        volume.setProgress(audio.getStreamVolume(channel));
    }
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private int shade,mode=-1;
    private int dp(int v){return a.dp(v);}
    void musicGeometry(MusicReturn.Layout out){
        out.measure(this,art,title,artist,previous,toggle,next,seek);
    }
    // Only the disappearing controls. No album bitmap, player list or window capture.
    Picture outgoingControls(){
        if(android.os.Build.VERSION.SDK_INT<28)return null;
        Picture result=new Picture();
        Canvas canvas=result.beginRecording(getWidth(),getHeight());
        for(View v:new View[]{meter,origin,elapsed,seek,total,links}){
            if(v.getVisibility()!=VISIBLE||v.getWidth()==0||v.getHeight()==0)continue;
            int saved=canvas.save();
            canvas.translate(v.getLeft(),v.getTop());
            canvas.clipRect(0,0,v.getWidth(),v.getHeight());
            v.draw(canvas);
            canvas.restoreToCount(saved);
        }
        result.endRecording();
        return result;
    }
    void castPage(CastPage p){
        p.provider=CastViews.text(origin);p.elapsed=CastViews.text(elapsed);p.duration=CastViews.text(total);
    }
    private TextView line(int size,int color,int weight){
        TextView t=a.label("",size,color);a.skins.font(t,weight);
        t.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
        t.setTextSize(size);t.setSingleLine(true);t.setHorizontallyScrolling(false);
        t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);t.setIncludeFontPadding(false);
        t.setEllipsize(TextUtils.TruncateAt.END);return t;
    }
    private void openMusic(View v){
        v.setOnClickListener(x->{if(a.screen!=2&&!a.roadMap.driving())a.go(2);});
        v.setForeground(PressFeedback.newLayer());
    }
    PlayerFace(Main host,SeekBar progress,LinearLayout actions){
        super(host);a=host;seek=progress;links=actions;
        setWillNotDraw(false);
        for(int i=0;i<bounds.length;i++)bounds[i]=new Rect();
        art=new ImageView(a);coverFade=new PressFeedback.Tween(art);art.setContentDescription("专辑封面");
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        a.paint(art,0xff1e3541,15);art.setClipToOutline(true);
        title=line(20,Main.WHITE,1);artist=line(14,Main.SOFT,0);
        origin=line(12,Main.MINT,1);elapsed=line(11,Main.SOFT,0);total=line(11,Main.SOFT,0);
        total.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        for(TextView t:new TextView[]{elapsed,total})t.setAutoSizeTextTypeUniformWithConfiguration(9,11,1,2);
        meter=new Meter(a);
        previous=a.skip(false);next=a.skip(true);
        toggle=a.play;
        PressFeedback.roundMedia(toggle,.5f);
        for(View v:new View[]{art,title,artist,origin})openMusic(v);
        for(View v:new View[]{art,title,artist,meter,origin,elapsed,total,seek,previous,toggle,next,links})addView(v);
        volume=new SeekBar(a);volume.setRotation(-90);volume.setVisibility(GONE);
        volume.setContentDescription("媒体音量");addView(volume);
        volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar bar){}
            public void onStopTrackingTouch(SeekBar bar){updateVolume();}
            public void onProgressChanged(SeekBar bar,int value,boolean user){
                if(!user||!wingMusic()||a.screen!=2||!a.visible)return;
                android.media.AudioManager audio=a.getSystemService(android.media.AudioManager.class);
                if(audio!=null)try{audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC,value,0);}
                catch(SecurityException denied){a.tell("请使用系统音量键");}
            }
        });
        seek.setPadding(dp(7),0,dp(7),0);
        seek.setSplitTrack(false);seek.setThumbOffset(dp(6));
        seek.setContentDescription("播放进度");
        style();
    }
    void style(){
        shade=a.skins.colors.accent;
        boolean wing=a.skins.colors.id==Palette.WING&&!a.skins.colors.photo;
        setBackground(wing?null:a.skins.surface(a.skins.colors.panel,Palette.alpha(shade,73),22,ThemeSurface.FEATURE));
        setClipToOutline(!wing);
        volume.setProgressTintList(android.content.res.ColorStateList.valueOf(shade));
        GradientDrawable thumb=new GradientDrawable();boolean bolt=a.skins.colors.id==Palette.THUNDER;
        thumb.setShape(bolt?GradientDrawable.RECTANGLE:GradientDrawable.OVAL);
        if(bolt)thumb.setCornerRadius(dp(2));
        thumb.setColor(shade);thumb.setSize(dp(bolt?6:12),dp(bolt?16:12));seek.setThumb(thumb);seek.setThumbOffset(dp(bolt?3:6));
        boolean mist=a.skins.colors.id==Palette.MIST;
        int color=bolt||a.skins.colors.id==Palette.WING?shade:mist?0xff211e1b:Main.WHITE;
        previous.setImageDrawable(Studio.icon(11,color,dp(25)));
        next.setImageDrawable(Studio.icon(12,color,dp(25)));
        seek.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(mist?0x403c2c23:0x39ffffff));
        meter.invalidate();invalidate();
    }
    private static String stamp(long ms){
        if(ms<0)return "—";
        long sec=ms/1000;
        return String.format(Locale.ROOT,"%d:%02d",sec/60,sec%60);
    }
    void setStatus(String provider,boolean active,long position,long duration){
        updateVolume();
        String source=TextUtils.isEmpty(provider)?"AWAKEN音乐":provider;
        if(wingMusic())source="播放来源   ·   "+source+"   ⌄";
        if(!source.contentEquals(origin.getText()))origin.setText(source);
        meter.active(active);
        String start=stamp(duration>0&&position>=0?Math.min(duration,position):-1);
        String end=stamp(duration>0?duration:-1);
        if(!start.contentEquals(elapsed.getText()))elapsed.setText(start);
        if(!end.contentEquals(total.getText()))total.setText(end);
    }
    void mode(int screen){
        int value=screen==2?2:screen==1?1:0;
        if(value==mode&&volume.getVisibility()==(wingMusic()?VISIBLE:GONE))return;
        mode=value;
        links.setVisibility(value==2?VISIBLE:GONE);
        volume.setVisibility(wingMusic()?VISIBLE:GONE);
        for(View v:new View[]{art,title,artist,origin}){
            v.setClickable(value!=2);v.setFocusable(value!=2);
            v.setForeground(value==2?null:PressFeedback.newLayer());
        }
        if(wingMusic()){
            origin.setOnClickListener(v->a.sound.wingSources());origin.setFocusable(true);
            origin.setForeground(PressFeedback.newLayer());updateVolume();
        }else if(value!=2)openMusic(origin);
        requestLayout();invalidate();
    }
    private void slot(View view,int x,int y,int w,int h){
        int i=indexOfChild(view);
        w=Math.max(0,w);h=Math.max(0,h);
        bounds[i].set(x,y,x+w,y+h);
        if(view.getVisibility()!=GONE)view.measure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(h,MeasureSpec.EXACTLY));
    }
    private void size(TextView v,int sp){
        float pixels=android.util.TypedValue.applyDimension(2,sp,getResources().getDisplayMetrics());
        if(Math.abs(v.getTextSize()-pixels)>.25f)v.setTextSize(sp);
    }
    private boolean doomHome(){return mode==0&&a.skins.colors.id==Palette.DOOM;}
    @Override protected void onMeasure(int ws,int hs){
        int w=MeasureSpec.getSize(ws),h=MeasureSpec.getSize(hs);setMeasuredDimension(w,h);
        if(w<=0||h<=0)return;
        if(wingMusic()){wingLayout(w,h);return;}
        boolean bar=doomHome();
        elapsed.setGravity((bar?Gravity.END:Gravity.START)|Gravity.CENTER_VERTICAL);
        total.setGravity((bar?Gravity.START:Gravity.END)|Gravity.CENTER_VERTICAL);
        boolean big=mode==2&&w>=dp(310),nav=mode==1;
        if(nav&&a.skins.colors.id==Palette.MIST&&w>=dp(168)&&h>=dp(230)){
            mistNavigation(w,h);return;
        }
        title.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        artist.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        if(bar){
            doomBar(w,h);return;
        }
        int inset=Math.min(w/13,dp(big?16:12));
        int gap=dp(big?15:10),top=dp(h<dp(165)?6:10);
        int actionH=mode==2?Math.min(dp(47),h/4):0;
        int keyH=Math.min(dp(big?52:nav?52:46),Math.max(1,(h-actionH)*31/100));
        int keyY=h-top-actionH-keyH;
        int progressH=Math.min(dp(31),Math.max(1,(h-actionH)/5));
        int progressY=keyY-progressH-dp(2);
        int available=Math.max(1,progressY-top);
        int cover=big?Math.min(Math.min(h-actionH-top*2,w*36/100),dp(176)):
            Math.min(Math.min(available-dp(2),w*34/100),dp(nav?92:70));
        cover=Math.max(1,cover);
        int cy=big?(h-actionH-cover)/2:top+(available-cover)/2;
        slot(art,inset,cy,cover,cover);
        int x=inset+cover+gap,body=Math.max(1,w-inset-x);
        int leftEdge=big?x:inset;
        boolean tiny=available<dp(58);
        int cap=tiny?0:Math.min(dp(big?22:19),available/4);
        int artistH=Math.min(dp(big?24:20),available*29/100);
        int titleH=Math.min(dp(big?38:nav?32:29),available-artistH-cap);
        int baseline=top+Math.max(0,(available-titleH-artistH-cap)/2);
        size(title,big?Math.min(26,Math.max(16,Math.round(titleH/getResources().getDisplayMetrics().density)-4)):tiny?14:nav?20:18);
        size(artist,tiny?11:big?15:13);
        size(origin,big?13:11);
        slot(meter,x,baseline,dp(15),cap);
        slot(origin,x+dp(20),baseline,body-dp(20),cap);
        slot(title,x,baseline+cap,body,titleH);
        slot(artist,x,baseline+cap+titleH,body,artistH);
        int space=w-inset-leftEdge;
        int timeW=Math.min(dp(big?50:40),space/4);
        slot(elapsed,leftEdge,progressY,timeW,progressH);
        slot(seek,leftEdge+timeW,progressY,space-2*timeW,progressH);
        slot(total,w-inset-timeW,progressY,timeW,progressH);
        int side=Math.min(keyH,space/3),center=leftEdge+space/2;
        int delta=Math.min(dp(big?86:nav?75:61),(space-side)/2);
        slot(previous,center-delta-side/2,keyY,side,keyH);
        slot(toggle,center-side/2,keyY,side,keyH);
        slot(next,center+delta-side/2,keyY,side,keyH);
        slot(links,inset-dp(4),h-actionH-dp(4),w-2*inset+dp(8),actionH);
    }
    private void wingLayout(int w,int h){
        int side=Math.min(w*37/100,h*84/100),left=(w*41/100-side)/2;
        int x=w*45/100,space=w*42/100,center=x+space/2;
        slot(art,left,(h-side)/2,side,side);
        slot(meter,x,0,0,0);
        size(origin,13);size(title,Math.min(32,Math.max(18,Math.round(h*.15f/getResources().getDisplayMetrics().density))));
        size(artist,15);
        slot(origin,x,0,space,h*15/100);
        slot(title,x,h*15/100,space,h*18/100);
        slot(artist,x,h*33/100,space,h*11/100);
        int key=Math.min(h*19/100,space/4);
        slot(previous,center-space/4-key/2,h*46/100,key,key);
        slot(toggle,center-key/2,h*46/100,key,key);
        slot(next,center+space/4-key/2,h*46/100,key,key);
        int stamp=Math.min(dp(44),space/5);
        elapsed.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);total.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        slot(elapsed,x,h*65/100,stamp,h*15/100);
        slot(seek,x+stamp,h*65/100,space-2*stamp,h*15/100);
        slot(total,x+space-stamp,h*65/100,stamp,h*15/100);
        slot(links,x-dp(4),h*81/100,space+dp(8),h*19/100);
        int length=h*72/100,thickness=Math.min(dp(48),w/11);
        slot(volume,w*94/100-length/2,(h-thickness)/2,length,thickness);
    }
    private void doomBar(int w,int h){
        int inset=Math.min(dp(8),h/7);
        int cover=Math.min(h-2*inset,w/6);
        int side=Math.min(Math.min(h-2*inset,w/8),dp(46));
        int right=w-inset,keys=right-3*side;
        int x=inset+cover+inset,body=keys-x-inset;
        int titleH=h*40/100,subH=h*27/100;
        boolean shortBar=h<dp(52);
        size(title,shortBar?13:15);size(origin,shortBar?9:10);
        slot(art,inset,(h-cover)/2,cover,cover);
        slot(title,x,inset/2,body,titleH-inset/2);
        int timeW=Math.min(dp(28),body/4),gap=Math.min(dp(10),body/10);
        slot(origin,x,titleH,body-2*timeW-gap-dp(3),subH);
        slot(elapsed,x+body-2*timeW-gap,titleH,timeW,subH);
        slot(total,x+body-timeW,titleH,timeW,subH);
        int pad=Math.min(dp(6),inset);
        slot(seek,x-pad,titleH+subH,body+2*pad,h-titleH-subH);
        int y=(h-side)/2;
        slot(previous,keys,y,side,side);
        slot(toggle,keys+side,y,side,side);
        slot(next,keys+2*side,y,side,side);
        slot(artist,0,0,0,0);slot(meter,0,0,0,0);slot(links,0,0,0,0);
    }
    // Reserve space for the transport controls before sizing the cover.
    private void mistNavigation(int w,int h){
        int inset=Math.min(w/12,dp(15));
        int side=Math.min(dp(52),Math.min(h/5,(w-2*inset)/3));
        int keyY=h-dp(12)-side,center=w/2;
        int delta=Math.min(dp(76),(w-2*inset-side)/2);
        int progressH=dp(30),progressY=keyY-progressH-dp(3);
        int stampW=Math.min(dp(39),w/5);
        int titleH=dp(28),artistH=dp(21),cap=dp(18);
        int cover=Math.min(w-2*inset,progressY-titleH-artistH-cap-dp(24));
        int y=Math.max(dp(9),(progressY-cover-titleH-artistH-cap-dp(9))/2);
        slot(art,(w-cover)/2,y,cover,cover);
        y+=cover+dp(8);
        size(origin,11);size(title,20);size(artist,13);
        int brand=Math.min(w-2*inset-dp(20),(int)Math.ceil(origin.getPaint().measureText(origin.getText().toString()))+dp(3));
        int start=(w-brand-dp(20))/2;
        slot(meter,start,y,dp(15),cap);
        slot(origin,start+dp(20),y,brand,cap);
        title.setGravity(Gravity.CENTER);artist.setGravity(Gravity.CENTER);
        slot(title,inset,y+cap,w-2*inset,titleH);
        slot(artist,inset,y+cap+titleH,w-2*inset,artistH);
        slot(elapsed,inset,progressY,stampW,progressH);
        slot(seek,inset+stampW,progressY,w-2*(inset+stampW),progressH);
        slot(total,w-inset-stampW,progressY,stampW,progressH);
        slot(previous,center-delta-side/2,keyY,side,side);
        slot(toggle,center-side/2,keyY,side,side);
        slot(next,center+delta-side/2,keyY,side,side);
        slot(links,0,h,w,0);
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        for(int i=0;i<getChildCount();i++){
            Rect box=bounds[i];getChildAt(i).layout(box.left,box.top,box.right,box.bottom);
        }
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        int w=getWidth(),h=getHeight();
        if(w<2||h<2)return;
        ink.setStyle(Paint.Style.FILL);
        if(wingMusic()){
            ink.setShader(new RadialGradient(w*.20f,h*.5f,w*.37f,0x76a54a1a,0x00a54a1a,Shader.TileMode.CLAMP));
            c.drawRect(0,0,w,h,ink);ink.setShader(null);
            ink.setColor(0xff162d42);
            float x=w*.94f,r=Math.min(w*.028f,h*.065f);
            c.drawRoundRect(x-r,h*.1f,x+r,h*.9f,r,r,ink);
            return;
        }
        float radius=Math.max(1,Math.max(h,w*.76f));
        ink.setShader(new RadialGradient(w*.17f,h*.07f,radius,Palette.alpha(shade,40),Palette.alpha(shade,0),Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,h,ink);ink.setShader(null);
        if(doomHome()){
            float x=(elapsed.getRight()+total.getLeft())*.5f;
            float y=(elapsed.getTop()+elapsed.getBottom())*.5f;
            float dy=Math.min(dp(4),elapsed.getHeight()*.3f);
            ink.setColor(elapsed.getCurrentTextColor());
            ink.setStrokeWidth(Math.max(1,dp(1)*.8f));
            c.drawLine(x-dy*.34f,y+dy,x+dy*.34f,y-dy,ink);
        }
        ink.setColor(a.skins.colors.id==Palette.MIST?0xbafffdf8:0x13ffffff);
        for(int i=0;i<2;i++){
            View key=i==0?previous:next;
            float cx=(key.getLeft()+key.getRight())*.5f,cy=(key.getTop()+key.getBottom())*.5f;
            c.drawCircle(cx,cy,Math.min(key.getHeight(),key.getWidth())*.44f,ink);
        }
    }
    private static final class Meter extends View{
        final Main a;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);boolean on;
        Meter(Main owner){super(owner);a=owner;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void active(boolean value){if(on!=value){on=value;invalidate();}}
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight();
            p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(w*.133f);p.setColor(a.skins.colors.accent);
            for(int i=0;i<4;i++){
                float r=on?new float[]{.16f,.35f,.22f,.29f}[i]:.065f;
                float x=w*(i+.5f)/4;c.drawLine(x,h*(.5f-r),x,h*(.5f+r),p);
            }
        }
    }
}
