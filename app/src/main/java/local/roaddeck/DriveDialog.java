package local.roaddeck;

import android.app.Dialog;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.database.DataSetObserver;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Build;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.Locale;

/** RoadDeck-owned surfaces. OS permissions, role pickers and vendor UIs remain external. */
final class DriveDialog extends MotionDialog {
    static final class Builder {
        final Main owner;
        String title="",message="";
        View custom,content;
        SettingsStyle.Icon menuIcon;
        View headerAction;
        boolean passwordInput;
        CharSequence[] items;
        ListAdapter adapter;
        DialogInterface.OnClickListener choice;
        DialogInterface.OnMultiChoiceClickListener multi;
        boolean[] checked;
        int selected=-1;
        boolean single;
        final String[] labels=new String[3];
        final DialogInterface.OnClickListener[] handlers=new DialogInterface.OnClickListener[3];
        Builder(Main a){owner=a;}
        Builder setTitle(String value){title=value;return this;}
        Builder setHeaderAction(View action){headerAction=action;return this;}
        Builder setMenuIcon(SettingsStyle.Icon icon){menuIcon=icon;return this;}
        Builder setMessage(String value){message=value;return this;}
        Builder setCustomTitle(View view){custom=view;return this;}
        Builder setView(View view){content=view;return this;}
        Builder setPasswordInput(EditText field){content=field;passwordInput=true;return this;}
        Builder setItems(CharSequence[] names,DialogInterface.OnClickListener cb){items=names;choice=cb;return this;}
        Builder setAdapter(ListAdapter list,DialogInterface.OnClickListener cb){adapter=list;choice=cb;return this;}
        Builder setSingleChoiceItems(CharSequence[] names,int pos,DialogInterface.OnClickListener cb){
            selected=pos;single=true;return setItems(names,cb);
        }
        Builder setSingleChoiceItems(ListAdapter list,int pos,DialogInterface.OnClickListener cb){
            selected=pos;single=true;return setAdapter(list,cb);
        }
        Builder setMultiChoiceItems(CharSequence[] names,boolean[] values,DialogInterface.OnMultiChoiceClickListener cb){
            items=names;checked=values;multi=cb;return this;
        }
        Builder setPositiveButton(String s,DialogInterface.OnClickListener cb){labels[0]=s;handlers[0]=cb;return this;}
        Builder setNegativeButton(String s,DialogInterface.OnClickListener cb){labels[1]=s;handlers[1]=cb;return this;}
        Builder setNeutralButton(String s,DialogInterface.OnClickListener cb){labels[2]=s;handlers[2]=cb;return this;}
        DriveDialog create(){return new DriveDialog(this);}
        DriveDialog show(){DriveDialog d=create();d.show();return d;}
    }
    private final Builder b;
    private final Main a;
    private final Palette theme;
    private final TextView[] buttons=new TextView[3];
    private final int accent;
    private final boolean compact,places,mapTools,mapChoice,mapSetup,swatches,scan,multi,warning,privacy,search,address;
    private final int TEXT,SECOND,RED;
    private DataSetObserver observer;
    private ListView liveList;
    private EditText input;
    private int dp(int size){return a.dp(size);}
    private static String str(CharSequence x){return x==null?"":x.toString();}
    private int tint(int color,int opacity){return Palette.alpha(color,opacity);}
    private Drawable shape(int fill,int radius,int border){
        if(radius>=14&&radius<24)return a.skins.surface(fill,border,radius,ThemeSurface.KEY);
        GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(theme.radius(radius)));
        if(border!=0)d.setStroke(Math.max(1,dp(1)/2),border);
        return d;
    }
    private LinearLayout box(boolean row){
        LinearLayout l=new LinearLayout(a);l.setOrientation(row?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER_VERTICAL);return l;
    }
    private void put(LinearLayout parent,View child,int size,float weight,int gap){
        boolean row=parent.getOrientation()==LinearLayout.HORIZONTAL;
        int n=size<0?size:dp(size);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(row?n:-1,row?-1:n,weight);
        if(row)lp.leftMargin=dp(gap);else lp.topMargin=dp(gap);
        parent.addView(child,lp);
    }
    private TextView label(String s,int size,int color,boolean bold){
        TextView t=new TextView(a);t.setText(s);t.setSingleLine();t.setHorizontallyScrolling(false);
        t.setEllipsize(TextUtils.TruncateAt.END);t.setIncludeFontPadding(false);
        t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);t.setTextColor(color);
        ThemeType.apply(t,theme.id,bold?1:0);t.setAutoSizeTextTypeUniformWithConfiguration(11,size,1,2);
        return t;
    }
    private void touch(View v,View.OnClickListener click){
        v.setOnClickListener(click);v.setFocusable(true);v.setClipToOutline(true);
        PressFeedback.attach(v);
        v.setFilterTouchesWhenObscured(true);
    }
    private TextView glyph(String symbol,int color){
        TextView x=label(symbol,18,color,true);x.setGravity(Gravity.CENTER);
        x.setBackground(shape(tint(color,32),13,0));return x;
    }
    @Override View[] actionButtons(){return buttons;}
    TextView getButton(int which){return buttons[-1-which];}
    private String caption(){
        if(b.title.isEmpty())return warning?"请确认操作":"AWAKEN提示";
        if(places)return "选择目的地";
        if(mapTools)return "地图快捷操作";
        if(mapChoice)return "选择导航应用";
        if(mapSetup)return "高德内嵌地图";
        if(multi)return "添加播放器";
        if(b.title.startsWith("自定义壁纸"))return "自定义壁纸";
        if(b.title.equals("在AWAKEN内搜索"))return "搜索目的地";
        return b.title;
    }
    private int icon(){
        if(search||places)return 6;
        if(address)return b.title.contains("公司")?8:7;
        if(mapTools||mapChoice||mapSetup||b.title.contains("导航")||b.title.contains("地图"))return 1;
        if(b.title.contains("播放")||b.title.contains("歌曲"))return 2;
        if(b.title.contains("定位"))return 10;
        if(b.title.contains("桌面"))return 0;
        return 5;
    }
    private DriveDialog(Builder opts){
        super(opts.owner,android.R.style.Theme_Material_NoActionBar);
        a=opts.owner;b=opts;theme=a.skins.colors;accent=theme.accent;
        TEXT=theme.id==Palette.MIST?0xff211e1b:0xfff8f9fc;
        SECOND=theme.id==Palette.MIST?theme.muted:0xffc6cddd;
        RED=theme.id==Palette.MIST?0xffa03222:0xffff928c;
        int width=a.getResources().getConfiguration().screenWidthDp;
        int height=a.getResources().getConfiguration().screenHeightDp;
        compact=width<570;
        places="选择目的地".equals(b.title);
        mapTools="内嵌地图".equals(b.title);
        mapChoice=b.title.startsWith("导航应用");
        mapSetup="高德内嵌地图".equals(b.title);
        swatches="强调色".equals(b.title);
        scan=b.custom!=null;multi=b.multi!=null;
        warning="清空".equals(b.labels[0])||"停用".equals(b.labels[0])||"删除".equals(b.labels[0])||"结束导航".equals(b.labels[0]);
        privacy=b.title.contains("导航提示")||b.title.contains("正在播放")||b.title.startsWith("启用高德")||(b.title.startsWith("开始")&&b.title.endsWith("导航？"));
        address=b.title.startsWith("设置：");
        input=editor(b.content);
        search=input!=null&&!b.passwordInput&&!address&&!b.title.contains("Key")&&!b.title.endsWith("登录");
        boolean collection=b.items!=null||b.adapter!=null;
        boolean wide=collection||privacy||b.content!=null;
        int inset=compact?9:18;
        Window window=getWindow();
        window.requestFeature(Window.FEATURE_NO_TITLE);
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setStatusBarColor(Color.TRANSPARENT);window.setNavigationBarColor(Color.TRANSPARENT);
        window.getDecorView().setSystemUiVisibility(5894);
        FrameLayout scrim=new FrameLayout(a);scrim.setBackgroundColor(0xb0040810);
        scrim.setPadding(dp(inset),dp(8),dp(inset),dp(8));
        scrim.setDefaultFocusHighlightEnabled(false);
        scrim.setOnClickListener(v->cancel());
        scrim.setOnApplyWindowInsetsListener((v,in)->{
            int left=dp(inset),right=left,top=dp(8),bottom=top;
            if(Build.VERSION.SDK_INT>=28&&in.getDisplayCutout()!=null){
                left=Math.max(left,in.getDisplayCutout().getSafeInsetLeft()+dp(6));
                right=Math.max(right,in.getDisplayCutout().getSafeInsetRight()+dp(6));
            }
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Insets sys=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime());
                top=Math.max(top,sys.top);bottom=Math.max(bottom,sys.bottom);
                left=Math.max(left,sys.left);right=Math.max(right,sys.right);
            }
            v.setPadding(left,top,right,bottom);return in;
        });
        if(Build.VERSION.SDK_INT>=30)window.setDecorFitsSystemWindows(false);
        int cap=mapTools||places||multi?810:wide?685:550;
        int side=dp(compact?12:18);
        LinearLayout head=box(true),foot=box(true);
        TextView help=b.passwordInput?new TextView(a):null;
        LinearLayout card=new LinearLayout(a){
            @Override protected void onMeasure(int ws,int hs){
                int max=Math.min(dp(cap),MeasureSpec.getSize(ws));
                if(b.passwordInput){
                    // The parent already removes IME and system insets from this measure spec.
                    int room=MeasureSpec.getSize(hs);
                    int fields=dp(54);
                    boolean tight=room<fields+dp(148);
                    head.setVisibility(tight?GONE:VISIBLE);
                    help.setVisibility(room<fields+dp(215)?GONE:VISIBLE);
                    // Some secure keyboards take more space than the normal IME.
                    LinearLayout.LayoutParams actions=(LinearLayout.LayoutParams)foot.getLayoutParams();
                    actions.topMargin=dp(tight?4:8);
                    int normal=dp(height<320?44:49);
                    int available=room-dp(54+2+4+4);
                    actions.height=tight?Math.max(dp(40),Math.min(normal,available)):normal;
                    foot.setVisibility(available<dp(40)?GONE:VISIBLE);
                    setPadding(side,dp(tight?2:10),side,dp(tight?2:12));
                }
                super.onMeasure(MeasureSpec.makeMeasureSpec(max,MeasureSpec.EXACTLY),hs);
            }
        };
        card.setOrientation(LinearLayout.VERTICAL);card.setClickable(true);card.setDefaultFocusHighlightEnabled(false);card.setClipToOutline(true);
        card.setPadding(side,dp(10),side,dp(12));
        card.setBackground(a.skins.surface(Palette.alpha(theme.panel,255),tint(accent,91),23,ThemeSurface.FEATURE));card.setElevation(dp(12));
        scrim.addView(card,new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER));
        put(card,head,height<320?42:48,0,0);
        int signal=warning?RED:accent;
        if(b.menuIcon!=null){
            head.addView(new SettingsStyle(a).badge(b.menuIcon),new LinearLayout.LayoutParams(dp(36),dp(36)));
        }else if(warning||scan){
            TextView marker=glyph(warning?"!":"BT",signal);marker.setTextSize(15);
            head.addView(marker,new LinearLayout.LayoutParams(dp(36),dp(36)));
        }else{
            ImageView marker=new ImageView(a);marker.setImageDrawable(Studio.icon(icon(),signal,dp(22)));
            marker.setScaleType(ImageView.ScaleType.CENTER);marker.setBackground(shape(tint(signal,32),13,0));
            head.addView(marker,new LinearLayout.LayoutParams(dp(36),dp(36)));
        }
        if(scan)put(head,b.custom,0,1,9);
        else put(head,label(caption(),21,TEXT,true),0,1,11);
        if(places||multi||mapTools||swatches){
            TextView count=label(multi?"多选":swatches?"随主题 · 自选":places?count()+" 个地点":count()+" 项",13,theme.muted,false);
            count.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);put(head,count,swatches?98:77,0,8);
        }
        if(b.headerAction!=null)put(head,b.headerAction,compact?74:90,0,6);
        boolean topCancel=(collection||b.menuIcon!=null)&&b.labels[0]==null&&b.labels[2]==null;
        if(topCancel)put(head,button(1),compact?61:79,0,9);
        ScrollView scroll=new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(true);scroll.setClipToPadding(false);scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout body=box(false);body.setGravity(Gravity.TOP);
        scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        if(scan||multi){
            liveList=new ListView(a);
            liveList.setDivider(new ColorDrawable(Color.TRANSPARENT));liveList.setDividerHeight(dp(5));
            liveList.setCacheColorHint(0);liveList.setSelector(new ColorDrawable(Color.TRANSPARENT));
            liveList.setAdapter(new BaseAdapter(){
                public int getCount(){return count();}
                public Object getItem(int i){return name(i);}
                // Scan results only append during one picker session.
                public boolean hasStableIds(){return scan;}
                public long getItemId(int i){return i;}
                public View getView(int i,View old,ViewGroup parent){
                    if(scan&&old!=null&&Integer.valueOf(i).equals(old.getTag()))return old;
                    View choice=option(i);
                    if(scan)choice.setTag(i);
                    PressFeedback.attach(choice);
                    choice.setLayoutParams(new AbsListView.LayoutParams(-1,dp(53)));return choice;
                }
            });
            liveList.setOnItemClickListener((parent,v,i,id)->pick(i));
            if(scan){
                FrameLayout frame=new FrameLayout(a);frame.addView(liveList);
                TextView empty=label("尚未发现设备，确认设备已开启并靠近手机",15,SECOND,false);
                empty.setGravity(Gravity.CENTER);frame.addView(empty);
                liveList.setEmptyView(empty);put(card,frame,165,1,9);
            }else put(card,liveList,192,1,9);
        }else{
            if(b.passwordInput){restyle(input);styleEditor(input);put(body,input,54,0,0);}
            if(!b.message.isEmpty()){
                String content=b.message;
                if(privacy&&content.startsWith("目的地：")){
                    int split=content.indexOf("。高德导航");
                    if(split>0){
                        TextView dest=label(content.substring(0,split),17,accent,true);
                        put(body,dest,34,0,0);content=content.substring(split+1);
                    }
                }
                TextView explanation=help!=null?help:new TextView(a);ThemeType.apply(explanation,theme.id,0);
                explanation.setText(content);explanation.setTextSize(15);
                explanation.setTextColor(privacy?TEXT:SECOND);
                explanation.setLineSpacing(dp(3),1);explanation.setPadding(dp(13),dp(9),dp(13),dp(9));
                explanation.setBackground(shape(privacy?tint(accent,19):0x0bffffff,14,0));
                if(!address)put(body,explanation,-2,0,b.passwordInput?8:0);
                if(address){addForm(body);put(body,explanation,-2,0,7);}
            }
            if(b.content!=null&&!address&&!b.passwordInput)addForm(body);
            if(collection)options(body);
            put(card,scroll,-2,1,b.passwordInput?2:10);
        }
        if(!topCancel){
            foot.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
            put(card,foot,height<320?44:49,0,b.passwordInput?8:11);
            boolean neutral=b.labels[2]!=null;
            if(neutral)put(foot,button(2),0,1.2f,0);
            if(b.labels[1]!=null)put(foot,button(1),0,neutral?.8f:1f,neutral?9:0);
            if(b.labels[0]!=null)put(foot,button(0),0,1.38f,b.labels[1]!=null||neutral?9:0);
        }
        if(input!=null&&!b.passwordInput){
            scrim.addOnLayoutChangeListener((v,l,t,r,bt,ol,ot,orr,ob)->{
                boolean cramped=(bt-t-v.getPaddingBottom()-v.getPaddingTop())<dp(200);
                int vis=cramped?View.GONE:View.VISIBLE;
                if(head.getVisibility()!=vis)head.setVisibility(vis);
                int y=dp(cramped?3:10);
                if(card.getPaddingTop()!=y)card.setPadding(side,y,side,dp(cramped?4:12));
            });
        }
        motion(card,scrim.getBackground(),8);
        setContentView(scrim);window.setLayout(-1,-1);
        setCanceledOnTouchOutside(true);
    }
    private int count(){return b.adapter!=null?b.adapter.getCount():b.items.length;}
    private String name(int i){return b.adapter==null?str(b.items[i]):String.valueOf(b.adapter.getItem(i));}
    private TextView button(int slot){
        boolean primary=slot==0;
        int base=warning?RED:accent;
        String label=b.labels[slot]==null?"关闭":b.labels[slot];
        TextView key=label(label,16,primary?theme.ink:slot==2?accent:TEXT,true);
        key.setGravity(Gravity.CENTER);
        key.setBackground(shape(primary?base:slot==2?tint(accent,25):0x16ffffff,15,0));
        touch(key,v->{
            if(!acceptsInput())return;
            if(b.handlers[slot]!=null)b.handlers[slot].onClick(this,-1-slot);
            dismiss();
        });
        buttons[slot]=key;return key;
    }
    private EditText editor(View v){
        if(v instanceof EditText)return (EditText)v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){EditText e=editor(group.getChildAt(i));if(e!=null)return e;}
        }
        return null;
    }
    private void restyle(View v){
        if(v instanceof TextView)ThemeType.apply((TextView)v,theme.id,0);
        if(v instanceof CheckBox)((CheckBox)v).setButtonTintList(ColorStateList.valueOf(accent));
        if(v instanceof SeekBar){
            SeekBar bar=(SeekBar)v;bar.setProgressTintList(ColorStateList.valueOf(accent));bar.setThumbTintList(ColorStateList.valueOf(accent));
        }
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;for(int i=0;i<group.getChildCount();i++)restyle(group.getChildAt(i));
        }
    }
    private void styleEditor(EditText field){
        field.setTextColor(TEXT);field.setHintTextColor(theme.id==Palette.MIST?SECOND:0xffaeb3c5);
        field.setTextSize(17);field.setMinHeight(dp(54));field.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        field.setPadding(dp(15),dp(7),dp(15),dp(7));
        field.setBackgroundTintList(null);
        field.setBackground(shape(0x12ffffff,15,tint(accent,149)));
    }
    private void addForm(LinearLayout body){
        restyle(b.content);
        if(input!=null){
            styleEditor(input);
            input.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_FLAG_NO_FULLSCREEN|
                (search?EditorInfo.IME_ACTION_SEARCH:EditorInfo.IME_ACTION_DONE));
            input.setOnEditorActionListener((v,action,event)->{
                if(action!=EditorInfo.IME_ACTION_SEARCH&&action!=EditorInfo.IME_ACTION_DONE)return false;
                if(buttons[0]!=null)buttons[0].performClick();
                return true;
            });
        }
        put(body,b.content,b.content==input?56:-2,0,body.getChildCount()>0?8:0);
    }
    private void pick(int i){
        if(!acceptsInput()||i<0||i>=count())return;
        if(multi){
            boolean next=!b.checked[i];b.checked[i]=next;b.multi.onClick(this,i,next);
            ((BaseAdapter)liveList.getAdapter()).notifyDataSetChanged();
        }else{
            if(b.choice!=null)b.choice.onClick(this,i);
            dismiss();
        }
    }
    private void options(LinearLayout body){
        int cols=compact?1:mapTools||swatches?3:places||mapChoice||mapSetup||count()>=4?2:1;
        if(places&&count()==1)cols=1;
        for(int i=0;i<count();i+=cols){
            LinearLayout row=box(true);put(body,row,places||mapSetup?63:mapTools?57:52,0,i==0?0:7);
            for(int j=0;j<cols;j++){
                int index=i+j;
                if(index>=count()){put(row,new View(a),0,1,j==0?0:8);continue;}
                View block=option(index);touch(block,v->pick(index));put(row,block,0,1,j==0?0:8);
            }
        }
    }
    private View option(int index){
        String value=name(index);
        String[] parts=value.split("\\n",2);
        String title=parts[0],detail=parts.length>1?parts[1].trim():"";
        boolean chosen=multi?b.checked[index]:b.single&&index==b.selected;
        boolean danger=value.startsWith("停用")||value.startsWith("清除")||value.startsWith("删除");
        int hue=danger?RED:accent;
        LinearLayout row=box(true);
        row.setBackground(shape(chosen?tint(hue,46):danger?0x20ff7878:0x11ffffff,16,chosen?tint(hue,150):0x14ffffff));
        row.setPadding(dp(10),0,dp(11),0);row.setSelected(chosen);
        if(mapSetup){
            String[] hints={"进入内嵌地图","更新本机凭证","了解数据使用范围","需要再次确认"};
            if(index<4)detail=hints[index];
        }
        if(mapChoice)detail=chosen?"当前使用":"点击切换";
        if(swatches){
            int color=index==0?Palette.COLORS[theme.id]:Palette.COLORS[index-1];
            View dot=new View(a);dot.setBackground(shape(color,30,0x33ffffff));
            row.addView(dot,new LinearLayout.LayoutParams(dp(23),dp(23)));
        }else if(mapTools||mapSetup||mapChoice){
            ImageView icon=new ImageView(a);
            int symbol=mapTools?new int[]{7,8,1,1,1,10,5,6,5}[Math.min(8,index)]:mapChoice?1:index==0?1:5;
            icon.setImageDrawable(Studio.icon(symbol,hue,dp(20)));icon.setScaleType(ImageView.ScaleType.CENTER);
            icon.setBackground(shape(tint(hue,26),12,0));
            if(mapTools&&index>=2&&index<=4){
                TextView spot=glyph(new String[]{"P","油","电"}[index-2],hue);
                row.addView(spot,new LinearLayout.LayoutParams(dp(34),dp(34)));
            }else row.addView(icon,new LinearLayout.LayoutParams(dp(34),dp(34)));
        }else if(!multi){
            TextView num=glyph(scan?"BT":String.format(Locale.ROOT,"%02d",index+1),hue);
            num.setTextSize(13);row.addView(num,new LinearLayout.LayoutParams(dp(34),dp(34)));
        }
        LinearLayout words=box(false);words.setGravity(Gravity.CENTER_VERTICAL);put(row,words,0,1,multi?3:10);
        if(detail.length()>0)words.setPadding(0,dp(6),0,dp(6));
        TextView main=label(title,16,danger?RED:TEXT,true);
        put(words,main,0,1,0);
        if(!detail.isEmpty())put(words,label(detail,13,SECOND,false),0,.84f,0);
        TextView arrow=label(chosen?"✓":multi||b.single?"○":"›",chosen?19:21,chosen?hue:SECOND,true);
        arrow.setGravity(Gravity.CENTER);put(row,arrow,21,0,4);
        return row;
    }
    @Override protected void onStart(){
        super.onStart();
        if(scan&&b.adapter!=null){
            observer=new DataSetObserver(){
                @Override public void onChanged(){((BaseAdapter)liveList.getAdapter()).notifyDataSetChanged();}
                @Override public void onInvalidated(){onChanged();}
            };
            b.adapter.registerDataSetObserver(observer);
        }
    }
    @Override protected void onStop(){
        if(observer!=null){b.adapter.unregisterDataSetObserver(observer);observer=null;}
        super.onStop();
    }
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(focused)getWindow().getDecorView().setSystemUiVisibility(5894);
    }
}

/** Animate only presentation. Selection and validation still run synchronously. */
abstract class MotionDialog extends Dialog {
    private final Main owner;
    private View surface;
    private Drawable backdrop;
    private int distance;
    private boolean closing;
    private ValueAnimator transition;
    MotionDialog(Main a,int theme){
        super(a,theme);
        owner=a;
        getWindow().setWindowAnimations(0);
    }
    final void motion(View view,Drawable shade,int offset){
        surface=view;backdrop=shade;distance=owner.dp(offset);
    }
    final boolean acceptsInput(){return !closing&&isShowing();}
    private void frame(float value){
        float opacity=DeckTiming.unit(value);
        surface.setAlpha(opacity);
        surface.setTranslationY(distance*(1-value));
        if(backdrop!=null){
            backdrop.setAlpha(Math.round(255*opacity));
            float scale=1-(owner.motion.light()?.015f:owner.motion.tech()?.095f:.068f)*(1-value);
            surface.setScaleX(scale);surface.setScaleY(scale);
        }
    }
    private void stopTransition(){
        if(transition!=null){
            transition.removeAllListeners();transition.cancel();transition=null;
        }
    }
    private void play(float from,float to,int duration){
        stopTransition();
        transition=ValueAnimator.ofFloat(from,to);
        transition.setDuration(owner.motion.ms(duration+(to>from?40:20)));
        transition.setInterpolator(to>from&&owner.motion.rich()?PressFeedback.SPRING:PressFeedback.EASE);
        transition.addUpdateListener(anim->frame((float)anim.getAnimatedValue()));
        transition.addListener(new AnimatorListenerAdapter(){
            @Override public void onAnimationEnd(Animator animation){
                transition=null;
                if(closing)finishMotion();
            }
        });
        transition.start();
    }
    @Override public void show(){
        if(isShowing())return;
        closing=false;
        super.show();
        owner.dialogs.add(this);
        if(owner.settings!=null)owner.settings.cast.dialogChanged();
        // Dialog.show can return before the first window traversal.
        surface.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
            @Override public boolean onPreDraw(){
                surface.getViewTreeObserver().removeOnPreDrawListener(this);
                if(acceptsInput()&&PressFeedback.enabled(surface)){
                    owner.motion.pivot(surface);frame(0);
                    play(0,1,backdrop==null?PressFeedback.PANEL:PressFeedback.ENTER);
                }
                return true;
            }
        });
    }
    @Override public void dismiss(){
        if(!isShowing())return;
        if(!PressFeedback.enabled(surface)){closing=true;finishMotion();return;}
        if(closing)return;
        closing=true;
        // Includes form buttons that install custom validation in onShow.
        for(View child:actionButtons())if(child!=null)child.setEnabled(false);
        play(surface.getAlpha(),0,PressFeedback.EXIT);
    }
    private static final View[] NONE=new View[0];
    View[] actionButtons(){return NONE;}
    @Override public boolean dispatchTouchEvent(MotionEvent e){owner.motion.touch(e);return closing||super.dispatchTouchEvent(e);}
    @Override public boolean dispatchKeyEvent(KeyEvent e){return closing||super.dispatchKeyEvent(e);}
    @Override public void cancel(){if(!closing)super.cancel();}
    final void finishMotion(){
        stopTransition();
        if(closing){
            super.dismiss();
            for(View child:actionButtons())if(child!=null)child.setEnabled(true);
        }
        frame(1);
    }
    @Override protected void onStop(){
        stopTransition();
        owner.dialogs.remove(this);
        if(owner.settings!=null)owner.settings.cast.dialogChanged();
        super.onStop();
    }
}
