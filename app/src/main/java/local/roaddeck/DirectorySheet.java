package local.roaddeck;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.browse.MediaBrowser.MediaItem;
import android.os.Build;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.List;
import java.util.function.IntConsumer;

final class DirectorySheet extends MotionDialog {
    private final Main a;
    private final LinearLayout page;
    private final Runnable up;
    private final boolean narrow;
    private GridView list;
    private LinearLayout header;
    int first(){return list==null||list.getChildCount()==0?-1:list.getFirstVisiblePosition();}
    int offset(){return first()<0?0:list.getChildAt(0).getTop()-list.getPaddingTop();}
    void home(Runnable go){
        TextView key=key("目录首页",go);key.setTextColor(a.skins.colors.accent);
        key.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,2);
        a.add(header,key,0,narrow?59:86);
    }
    private int dp(int n){return a.dp(n);}
    private TextView text(CharSequence s,int size,int color){
        TextView t=new TextView(a);t.setText(s);t.setTextColor(a.skins.colors.tint(color));t.setSingleLine();
        ThemeType.apply(t,a.skins.colors.id,size>=18?1:0);t.setTextSize(size);
        t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);t.setEllipsize(TextUtils.TruncateAt.END);return t;
    }
    private Drawable bg(int color,int r){
        if(r>=14)return a.skins.surface(color,0,r,ThemeSurface.ROW);
        GradientDrawable b=new GradientDrawable();b.setColor(color);b.setCornerRadius(dp(r));return b;
    }
    private TextView key(String label,Runnable tap){
        TextView v=text(label,15,Main.WHITE);v.setGravity(Gravity.CENTER);v.setFocusable(true);
        v.setBackground(bg(0x19ffffff,16));v.setOnClickListener(k->tap.run());
        v.setForeground(PressFeedback.newLayer());return v;
    }
    DirectorySheet(Main host,String title,boolean nested,Runnable back,Runnable close,Runnable refresh){
        super(host,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        a=host;up=back;narrow=a.getResources().getConfiguration().screenWidthDp<560;
        Window w=getWindow();w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        page=a.box(false,0,0);
        page.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{Palette.alpha(a.skins.colors.panel,255),a.skins.colors.base,Palette.mix(a.skins.colors.panel,a.skins.colors.base,.65f)}));
        page.setPadding(dp(14),dp(8),dp(14),dp(14));
        page.setOnApplyWindowInsetsListener((v,in)->{
            int l=0,r=0;
            if(Build.VERSION.SDK_INT>=28&&in.getDisplayCutout()!=null){
                l=in.getDisplayCutout().getSafeInsetLeft();r=in.getDisplayCutout().getSafeInsetRight();
            }
            v.setPadding(Math.max(l+dp(5),dp(14)),dp(8),Math.max(r+dp(5),dp(14)),dp(14));return in;
        });
        LinearLayout bar=a.box(true,0,0);header=bar;a.add(page,bar,0,46);
        a.add(bar,key(nested?"‹  上一级":"‹  返回",back),0,nested?79:71);
        TextView head=text(title,narrow?16:21,Main.WHITE);head.setPadding(dp(9),0,0,0);a.add(bar,head,1,0);
        if(refresh!=null)a.add(bar,key("刷新",refresh),0,narrow?53:72);
        if(nested)a.add(bar,key("关闭",close),0,narrow?53:72);
        motion(page,null,8);
        setContentView(page);w.setLayout(-1,-1);w.getDecorView().setSystemUiVisibility(5894);
        setCanceledOnTouchOutside(false);setOnCancelListener(d->back.run());
        if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,back::run);
    }
    @Override public void onBackPressed(){up.run();}
    @Override public void onWindowFocusChanged(boolean f){super.onWindowFocusChanged(f);if(f)getWindow().getDecorView().setSystemUiVisibility(5894);}
    void message(String info,boolean busy,Runnable retry){
        LinearLayout center=a.box(false,0x0cffffff,6);a.add(page,center,1,0);
        if(busy){
            ProgressBar p=new ProgressBar(a);p.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(a.skins.colors.accent));
            center.addView(p,new LinearLayout.LayoutParams(dp(36),dp(36)));
        }
        TextView label=text(info,16,Main.SOFT);label.setGravity(Gravity.CENTER);label.setSingleLine(false);label.setMaxLines(3);
        a.add(center,label,0,62);
        if(retry!=null)center.addView(key("重新加载",retry),new LinearLayout.LayoutParams(dp(136),dp(45)));
    }
    void render(List<MediaItem> items,boolean root,int first,int offset,IntConsumer select){
        boolean categories=root&&items.size()<=6;
        for(MediaItem item:items)if(!item.isBrowsable())categories=false;
        final boolean hero=categories;
        int columns=hero?Math.min(items.size(),narrow?2:items.size()<=4?items.size():3):narrow?1:2;
        int rows=(items.size()+columns-1)/columns;
        // Install the adapter before traversal. Registering it from onLayout can
        // lose requestLayout on AbsListView and leave a populated grid blank.
        final int[] cell={dp(64)};
        GridView grid=new GridView(a){
            @Override protected boolean drawChild(Canvas c,View child,long time){
                int save=c.save();a.motion.focusRow(c,this,child);
                try{return super.drawChild(c,child,time);}finally{c.restoreToCount(save);}
            }
            @Override protected void onMeasure(int widthSpec,int heightSpec){
                int height=MeasureSpec.getSize(heightSpec);
                cell[0]=DirectoryLayout.height(height,rows,dp(10),dp(110),dp(60),dp(84),hero);
                super.onMeasure(widthSpec,heightSpec);
            }
        };
        list=grid;
        grid.setNumColumns(columns);grid.setHorizontalSpacing(dp(13));grid.setVerticalSpacing(dp(10));
        grid.setSelector(new ColorDrawable(Color.TRANSPARENT));grid.setVerticalScrollBarEnabled(false);
        grid.setOnItemClickListener((parent,v,pos,id)->select.accept(pos));
        a.add(page,grid,1,0);
        grid.setAdapter(new BaseAdapter(){
                public int getCount(){return items.size();}
                public Object getItem(int i){return items.get(i);}
                public long getItemId(int i){return i;}
                // GridView measures the first tile separately. Keep that scrap view
                // out of the small cover grid so its outline and children lay out together.
                public int getItemViewType(int i){return hero?Adapter.IGNORE_ITEM_VIEW_TYPE:0;}
                public View getView(int i,View recycled,ViewGroup parent){
                    int height=cell[0];
                    MediaItem entry=items.get(i);
                    android.media.MediaDescription desc=entry.getDescription();
                    String name=TextUtils.isEmpty(desc.getTitle())?"未命名":desc.getTitle().toString();
                    FrameLayout tile=recycled==null?new FrameLayout(a):(FrameLayout)recycled;
                    tile.removeAllViews();tile.setLayoutParams(new AbsListView.LayoutParams(-1,height));
                    tile.setBackground(bg(hero?0xff181d29:0x13ffffff,hero?22:15));tile.setClipToOutline(true);
                    tile.setContentDescription((entry.isBrowsable()?"打开目录 ":"播放歌曲 ")+name);
                    tile.setForeground(PressFeedback.newLayer());
                    int kind=name.contains("推荐")?0:name.contains("我的")||name.contains("喜欢")?3:
                        name.contains("电台")||name.contains("播客")?2:name.contains("歌单")?1:i%4;
                    LinearLayout row=new LinearLayout(a);row.setGravity(Gravity.CENTER_VERTICAL);
                    if(hero){
                        tile.addView(new Art(a,kind),new FrameLayout.LayoutParams(-1,-1));
                        row.setPadding(dp(narrow?10:14),0,dp(10),0);
                        // Art has a dark footer in every theme, including the light MIST palette.
                        TextView label=text(name,21,Color.WHITE);
                        label.setShadowLayer(dp(2),0,dp(1),0x99000000);
                        label.setHorizontallyScrolling(false);
                        label.setAutoSizeTextTypeUniformWithConfiguration(12,22,1,2);
                        row.addView(label,new LinearLayout.LayoutParams(0,-1,1));
                        TextView chevron=text("›",24,Main.WHITE);chevron.setBackground(bg(0x28ffffff,18));chevron.setGravity(Gravity.CENTER);
                        row.addView(chevron,new LinearLayout.LayoutParams(dp(32),dp(32)));
                        tile.addView(row,new FrameLayout.LayoutParams(-1,dp(height<dp(152)?44:65),Gravity.BOTTOM));
                    }else{
                        row.setPadding(dp(8),dp(6),dp(10),dp(6));
                        int side=height-dp(12);View icon;
                        // Providers can supply transparent artwork even for individual songs.
                        String number=DirectoryLayout.songNumber(i,entry.isBrowsable());
                        if(number!=null){
                            TextView num=text(number,15,a.skins.colors.accent);
                            num.setGravity(Gravity.CENTER);num.setHorizontallyScrolling(false);
                            num.setEllipsize(null);num.setPadding(dp(2),0,dp(2),0);
                            num.setAutoSizeTextTypeUniformWithConfiguration(8,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
                            icon=num;
                        }else{
                            Bitmap art=desc.getIconBitmap();
                            if(art!=null&&!art.isRecycled()){
                                ImageView image=new ImageView(a);image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setImageBitmap(art);icon=image;
                            }else icon=new Art(a,kind);
                        }
                        icon.setBackground(bg(0x13ffffff,11));icon.setClipToOutline(true);
                        row.addView(icon,new LinearLayout.LayoutParams(side,side));
                        LinearLayout words=new LinearLayout(a);words.setOrientation(LinearLayout.VERTICAL);words.setPadding(dp(12),0,dp(5),0);
                        row.addView(words,new LinearLayout.LayoutParams(0,-1,1));
                        words.addView(text(name,16,Main.WHITE),new LinearLayout.LayoutParams(-1,0,1));
                        CharSequence sub=desc.getSubtitle();
                        if(!TextUtils.isEmpty(sub)&&!name.contentEquals(sub))
                            words.addView(text(sub,13,Main.SOFT),new LinearLayout.LayoutParams(-1,0,.87f));
                        row.addView(text(entry.isBrowsable()?"›":"▶",entry.isBrowsable()?24:15,a.skins.colors.accent),new LinearLayout.LayoutParams(dp(20),-1));
                        tile.addView(row);
                    }
                    return tile;
                }
            });
        int row=DirectoryBookmark.row(first,items.size(),columns);
        if(row>0||offset<0)grid.setSelectionFromTop(row,Math.max(-dp(58),offset));
    }
    private static final class Art extends View {
        private final int n;
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private static final int[][] colors={{0xff393c94,0xffe47772,0xff342046},{0xff422484,0xff9475e4,0xff271942},
            {0xff0c496a,0xff2abeaf,0xff092d3d},{0xff8e254a,0xfff67a62,0xff411932}};
        Art(Main a,int k){super(a);n=k;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void fill(int c){p.setShader(null);p.setColor(c);p.setStyle(Paint.Style.FILL);}
        void stroke(int c,float w){fill(c);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(w);p.setStrokeCap(Paint.Cap.ROUND);}
        void dot(Canvas c,float x,float y,float r,int color){fill(color);c.drawCircle(x,y,r,p);}
        void fade(float start,float end,int... tint){fill(-1);p.setShader(new LinearGradient(0,start,0,end,tint,null,Shader.TileMode.CLAMP));}
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;
            fade(0,h,colors[n]);c.drawRect(0,0,w,h,p);
            c.save();c.translate(w/2,h*.405f);float scale=Math.min(w/175,h/190);c.scale(scale,scale);c.translate(-90,-90);
            for(int j=0;j<34;j++)dot(c,(j*67+n*17)%183,(j*j*13+7)%133,j%5==0?1.15f:.55f,0x99ffffff);
            if(n==0){
                dot(c,96,74,65,0x16ffcf8c);dot(c,96,74,52,0x29ffdb9a);
                fade(32,112,0xfffff7cd,0xffffad58);c.drawCircle(96,74,41,p);
                for(int j=0;j<4;j++){
                    Path ridge=new Path();ridge.moveTo(-150,260);
                    for(int i=-150;i<=330;i+=3){
                        double y=98+16*j+Math.sin(i*.038+j*1.8)*13+Math.sin(i*.012+1.7)*11+Math.sin(i*.15)*1.2;
                        ridge.lineTo(i,(float)y);
                    }
                    ridge.lineTo(330,260);ridge.close();fill(new int[]{0xffb85b69,0xff824067,0xff502e58,0xff2d2244}[j]);c.drawPath(ridge,p);
                }
                stroke(0xff51274c,1.6f);
                for(int i=0;i<3;i++){
                    int x=38+i*15,y=52+(i%2)*8;
                    Path bird=new Path();bird.moveTo(x-5,y);bird.quadTo(x,y+1,x+1,y+4);bird.quadTo(x+3,y,x+8,y-1);c.drawPath(bird,p);
                }
            }else if(n==1){
                c.rotate(-16,90,92);
                for(int i=0;i<3;i++){fill(new int[]{0x4cffffff,0xffd6bcff,0xff9371d7}[i]);c.drawRoundRect(26+i*6,35+i*8,127+i*6,137+i*8,10,10,p);}
                dot(c,104,99,57,0xff191734);
                for(int k=24;k<=54;k+=3){stroke(0x758e7eca,.65f);c.drawCircle(104,99,k,p);}
                for(int k=0;k<2;k++){fill(0x31e8dcff);c.drawArc(49,44,159,154,188+180*k,42,true,p);}
                dot(c,104,99,21,0xfff397aa);dot(c,104,99,14,0xffffcd99);dot(c,104,99,4,0xff201736);
            }else if(n==2){
                for(int j=0;j<5;j++){stroke(0x45cbfffa,1);c.drawCircle(90,87,52+12*j,p);}
                for(int i=0;i<22;i++){
                    float x=i*8+6;float r=6+16*(float)Math.pow(Math.sin(i*.8),2);
                    stroke(0x80c7fff5,2.7f);c.drawLine(x,87-r,x,87+r,p);
                }
                stroke(0xff102c48,7);c.drawArc(52,44,128,132,0,180,false,p);
                c.drawLine(90,132,90,148,p);c.drawLine(69,149,111,149,p);
                fade(36,120,0xfff1fff7,0xff84ebde);c.drawRoundRect(65,37,115,119,25,25,p);
                stroke(0xff156179,4);
                for(int j=0;j<4;j++){c.drawLine(65,61+11*j,76,61+11*j,p);c.drawLine(104,61+11*j,115,61+11*j,p);}
            }else{
                c.rotate(-12,90,90);
                for(int i=0;i<4;i++){
                    c.save();c.translate(90,91);float k=1.46f-i*.17f;c.scale(k,k);
                    Path heart=new Path();heart.moveTo(0,52);heart.cubicTo(-107,-15,-37,-77,0,-33);
                    heart.cubicTo(37,-77,107,-15,0,52);heart.close();
                    if(i==3)fade(-45,50,0xfffff0ce,0xffff9c81,0xffed415c);else stroke(0x7dffdebd,1.3f);
                    c.drawPath(heart,p);c.restore();
                }
                fill(0xffb03154);c.drawRoundRect(83,68,90,100,3,3,p);
                c.drawOval(70,93,90,108,p);c.drawRoundRect(86,68,106,76,3,3,p);
                stroke(0xfffffbde,2.5f);c.drawLine(148,46,148,65,p);c.drawLine(138,55,157,55,p);
            }
            c.restore();fade(h*.5f,h,0x00030610,0x47050812,0xb20a0714);c.drawRect(0,h*.5f,w,h,p);
        }
    }
}
