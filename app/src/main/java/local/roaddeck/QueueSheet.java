package local.roaddeck;

import android.graphics.*;
import android.graphics.drawable.*;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

/** Landscape queue surface. The controller and queue snapshot belong to the same session. */
final class QueueSheet extends MotionDialog {
    private final Main a;
    private final Palette palette;
    private final List<MediaSession.QueueItem> items;
    private final int[] modes;
    private final boolean[] enabled;
    private final int accent;
    private final int active;
    private final boolean tight;
    private final int WHITE,SUB;
    private int px(int x){return a.dp(x);}
    private android.graphics.drawable.Drawable shape(int color,int radius){
        if(radius>=14&&radius<=16)return a.skins.surface(color,0,radius,ThemeSurface.ROW);
        GradientDrawable g=new GradientDrawable();
        g.setColor(color);g.setCornerRadius(px(radius));return g;
    }
    private LinearLayout box(boolean row){
        LinearLayout v=new LinearLayout(a);v.setOrientation(row?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER);return v;
    }
    private void put(LinearLayout p,View v,int size,float weight,int gap){
        boolean row=p.getOrientation()==LinearLayout.HORIZONTAL;
        int n=weight>0?0:px(size);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(row?n:-1,row?-1:n,weight);
        if(row)lp.leftMargin=px(gap);else lp.topMargin=px(gap);
        p.addView(v,lp);
    }
    private TextView type(CharSequence text,int sp,int color,boolean bold){
        TextView t=new TextView(a);t.setText(text);t.setTextColor(color);
        ThemeType.apply(t,palette.id,bold?1:0);
        t.setSingleLine(true);t.setTextSize(sp);t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        t.setIncludeFontPadding(false);t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }
    private TextView pill(String label,boolean solid,Runnable tap){
        TextView key=type(label,15,solid?palette.ink:WHITE,true);
        key.setGravity(Gravity.CENTER);key.setBackground(shape(solid?accent:0x18ffffff,15));
        key.setFocusable(true);key.setOnClickListener(v->tap.run());
        key.setForeground(PressFeedback.newLayer());
        key.setAutoSizeTextTypeUniformWithConfiguration(11,15,1,2);return key;
    }
    private static CharSequence name(MediaDescription d,String fallback){
        return d==null||TextUtils.isEmpty(d.getTitle())?fallback:d.getTitle();
    }
    QueueSheet(Main host,MediaController controller,String source,List<MediaSession.QueueItem> list,
               int current,int available,int[] routes,boolean[] selectable,IntConsumer choose,
               Runnable refresh,Runnable browse){
        super(host,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        a=host;palette=a.skins.colors;accent=palette.accent;
        WHITE=palette.id==Palette.MIST?0xff211e1b:0xfffafafa;SUB=palette.id==Palette.MIST?palette.muted:0xffbfc5ce;items=list;active=current;
        modes=routes;enabled=selectable;tight=a.getResources().getConfiguration().screenWidthDp<600;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window=getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.getDecorView().setSystemUiVisibility(5894);
        LinearLayout root=box(false);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Palette.alpha(palette.panel,255),palette.base,Palette.mix(palette.panel,palette.base,.65f)}));
        root.setPadding(px(18),px(9),px(18),px(12));
        root.setOnApplyWindowInsetsListener((v,in)->{
            int l=0,r=0;
            if(android.os.Build.VERSION.SDK_INT>=28&&in.getDisplayCutout()!=null){
                l=in.getDisplayCutout().getSafeInsetLeft();r=in.getDisplayCutout().getSafeInsetRight();
            }
            v.setPadding(Math.max(px(18),l+px(6)),px(9),Math.max(px(18),r+px(6)),px(12));return in;
        });
        LinearLayout head=box(true);put(root,head,46,0,0);
        put(head,pill("‹  返回",false,this::dismiss),tight?60:80,0,0);
        TextView title=type("播放队列",tight?17:21,WHITE,true);
        put(head,title,0,1,tight?8:17);
        if(!tight)put(head,type(items.size()+" 首",14,SUB,false),64,0,0);
        put(head,pill("刷新",false,()->{dismiss();a.timer.post(refresh);}),tight?52:70,0,8);
        if(browse!=null)put(head,pill("车载目录  ›",true,()->{dismiss();a.timer.post(browse);}),tight?87:112,0,9);
        LinearLayout content=box(true);put(root,content,0,1,12);
        LinearLayout card=box(false);
        card.setBackground(a.skins.surface(a.skins.colors.panel,0,22,ThemeSurface.FEATURE));
        card.setPadding(px(14),px(10),px(14),px(12));
        if(!tight)put(content,card,0,1,0);
        MediaMetadata meta=controller.getMetadata();
        MediaDescription desc=meta==null?null:meta.getDescription();
        if(desc==null&&active>=0&&items.get(active)!=null)desc=items.get(active).getDescription();
        PlaybackState state=controller.getPlaybackState();
        boolean playing=state!=null&&state.getState()==PlaybackState.STATE_PLAYING;
        LinearLayout status=box(true);
        put(card,status,22,0,0);
        put(status,new Bars(playing),22,0,0);
        put(status,type(playing?"正在播放":"当前曲目",14,accent,true),0,1,8);
        if(active>=0){
            TextView currentNo=type((active+1)+" / "+items.size(),12,SUB,false);
            currentNo.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);put(status,currentNo,68,0,0);
        }
        FrameLayout sleeve=new FrameLayout(a);
        put(card,sleeve,0,1,7);
        Bitmap image=desc==null?null:desc.getIconBitmap();
        ImageView cover=new ImageView(a);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(shape(palette.base,13));cover.setClipToOutline(true);cover.setElevation(px(5));
        cover.setImageBitmap(image!=null&&!image.isRecycled()?image:a.vinyl());
        sleeve.addView(cover,new FrameLayout.LayoutParams(1,1,Gravity.CENTER));
        sleeve.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int side=Math.min(r-l,b-t);
            if(side>0&&cover.getLayoutParams().width!=side)
                cover.setLayoutParams(new FrameLayout.LayoutParams(side,side,Gravity.CENTER));
        });
        TextView track=type(name(desc,"暂无曲目信息"),19,WHITE,true);track.setGravity(Gravity.CENTER);
        put(card,track,27,0,7);
        CharSequence artist=desc==null?null:desc.getSubtitle();
        TextView sub=type(TextUtils.isEmpty(artist)?source:artist,14,SUB,false);
        sub.setGravity(Gravity.CENTER);put(card,sub,21,0,1);
        LinearLayout pane=box(false);put(content,pane,0,1.94f,tight?0:18);
        LinearLayout info=box(true);put(pane,info,32,0,0);
        put(info,type(source,16,WHITE,true),0,1,8);
        boolean canMatch=false;
        for(int route:routes)if(route==QueueMatch.CATALOG){canMatch=true;break;}
        String label=canMatch?"点歌 · 目录匹配":available==0?"仅查看":available+" 首可切换";
        TextView badge=type(label,13,available==0?SUB:accent,true);
        badge.setGravity(Gravity.CENTER);badge.setBackground(shape(available==0?0x10ffffff:Palette.alpha(accent,28),16));
        put(info,badge,available==0?82:122,0,6);
        ListView rows=new ListView(a){
            @Override protected boolean drawChild(Canvas c,View child,long time){
                int save=c.save();a.motion.focusRow(c,this,child);
                try{return super.drawChild(c,child,time);}finally{c.restoreToCount(save);}
            }
        };
        rows.setDivider(new ColorDrawable(Color.TRANSPARENT));rows.setDividerHeight(px(4));
        rows.setCacheColorHint(0);rows.setVerticalScrollBarEnabled(true);rows.setClipToPadding(false);
        rows.setPadding(0,0,0,px(4));rows.setSelector(android.R.color.transparent);
        rows.setAdapter(new BaseAdapter(){
            public int getCount(){return items.size();}
            public Object getItem(int position){return items.get(position);}
            public long getItemId(int position){return position;}
            @Override public boolean areAllItemsEnabled(){return false;}
            @Override public boolean isEnabled(int position){return enabled[position];}
            @Override public View getView(int position,View recycled,ViewGroup parent){
                Entry row=recycled==null?new Entry():(Entry)recycled.getTag();
                row.bind(position);return row.line;
            }
        });
        rows.setOnItemClickListener((p,v,i,id)->{if(enabled[i]){dismiss();choose.accept(i);}});
        put(pane,rows,0,1,8);
        if(active>0)rows.setSelectionFromTop(active,px(60));
        motion(root,null,8);
        setContentView(root);
        window.setLayout(-1,-1);
    }
    private final class Bars extends View {
        final boolean tall;
        Bars(boolean tall){super(a);this.tall=tall;}
        @Override protected void onDraw(Canvas c){
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(accent);
            float x=getWidth()/9f,y=getHeight()/2f;
            for(int i=0;i<4;i++){
                float h=(tall?new float[]{.4f,.94f,.65f,.34f}:new float[]{.34f,.56f,.82f,.48f})[i]*Math.min(y,px(10));
                c.drawRoundRect(x*(2*i+.5f),y-h,x*(2*i+1.65f),y+h,x,x,p);
            }
        }
    }
    private final class Entry {
        final LinearLayout line=box(true),words=box(false);
        final TextView num=type("",14,SUB,false),name=type("",16,WHITE,true),artist=type("",12,SUB,false);
        final TextView end=type("",13,accent,true);
        final View bars=new Bars(true);
        Entry(){
            line.setTag(this);line.setLayoutParams(new AbsListView.LayoutParams(-1,px(56)));
            line.setPadding(px(8),px(4),px(11),px(4));
            num.setGravity(Gravity.CENTER);end.setGravity(Gravity.CENTER);
            put(line,num,35,0,0);put(line,bars,28,0,3);put(line,words,0,1,8);
            put(words,name,0,1,0);put(words,artist,19,0,0);put(line,end,64,0,6);
        }
        void bind(int index){
            MediaSession.QueueItem item=items.get(index);
            MediaDescription desc=item==null?null:item.getDescription();
            boolean here=index==active,can=enabled[index];
            line.setBackground(shape(here?Palette.alpha(accent,39):can?0x13ffffff:0x08ffffff,14));
            line.setForeground(can?PressFeedback.newLayer():null);
            num.setVisibility(here?View.GONE:View.VISIBLE);bars.setVisibility(here?View.VISIBLE:View.GONE);
            num.setText(String.format(Locale.ROOT,"%02d",index+1));num.setTextColor(a.skins.colors.muted);
            name.setText(QueueSheet.name(desc,"未命名歌曲"));name.setTextColor(here?accent:WHITE);
            CharSequence subtitle=desc==null?null:desc.getSubtitle();
            artist.setText(subtitle);artist.setVisibility(TextUtils.isEmpty(subtitle)?View.GONE:View.VISIBLE);
            end.setVisibility(can||here?View.VISIBLE:View.GONE);
            end.setText(here?(can?"继续":"当前"):modes[index]==QueueMatch.CATALOG?"点歌":modes[index]==QueueRoute.PREV?"上一首":
                modes[index]==QueueRoute.NEXT?"下一首":modes[index]==QueueRoute.ADVANCE?"顺播到此":"播放");
            end.setBackground(can?shape(Palette.alpha(accent,25),15):null);
        }
    }
}
