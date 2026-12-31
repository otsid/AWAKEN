package local.roaddeck;

import android.graphics.*;
import android.graphics.drawable.*;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import java.util.Locale;

/** Choosing a row only changes this page. The dashboard switches on explicit apply. */
final class ThemeGallery extends LinearLayout {
    private final Main a;
    private final Skins skins;
    private final Palette active;
    private final int[] ids=Palette.available();
    private final int paper,ink,line,accent;
    private final ImageView hero;
    private final TextView title,apply,option,count;
    private final ListView list;
    private final Catalog catalog=new Catalog();
    // Keep memory bounded independently of the number of presets.
    private final LruCache<Integer,Bitmap> large=new LruCache<>(2),small=new LruCache<>(12);
    private int selected,rowHeight;
    private boolean narrow;
    private final LinearLayout shelf,caption,tools;
    private final HorizontalScrollView scroller;

    ThemeGallery(Main owner,Skins settings){
        super(owner);a=owner;skins=settings;active=skins.colors;selected=active.id;
        boolean light=active.id==Palette.MIST;
        paper=light?0xfffffdf9:Palette.mix(active.panel,active.base,.22f);
        ink=active.tint(Main.WHITE);
        line=Palette.mix(paper,ink,light?.13f:.16f);
        accent=light&&active.accent!=Palette.COLORS[Palette.MIST]?Palette.COLORS[Palette.MIST]:active.accent;
        setOrientation(VERTICAL);
        shelf=row();addView(shelf,new LayoutParams(-1,0,1));
        LinearLayout showcase=new LinearLayout(a);
        showcase.setOrientation(VERTICAL);
        showcase.setBackground(shape(paper,line,16));
        showcase.setClipToOutline(true);
        shelf.addView(showcase,new LayoutParams(0,-1,1));
        hero=new ImageView(a);
        hero.setScaleType(ImageView.ScaleType.FIT_CENTER);
        hero.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        showcase.addView(hero,new LayoutParams(-1,0,1));
        caption=row();caption.setPadding(dp(12),0,dp(7),0);
        showcase.addView(caption,new LayoutParams(-1,dp(48)));
        title=text("",18,ink,true);title.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        caption.addView(title,new LayoutParams(0,-1,1));
        count=text("",12,active.muted,false);
        caption.addView(count,new LayoutParams(dp(56),-1));
        option=action("",v->special(selected,false));
        caption.addView(option,new LayoutParams(dp(84),dp(34)));
        apply=action("",v->{
            if(isCurrent(selected))return;
            a.motion.flight.preview(hero);
            skins.theme(selected);
        });
        LayoutParams button=new LayoutParams(dp(92),dp(35));button.leftMargin=dp(6);
        caption.addView(apply,button);

        list=new ListView(a);
        list.setDivider(new ColorDrawable(Color.TRANSPARENT));list.setDividerHeight(dp(5));
        list.setCacheColorHint(Color.TRANSPARENT);
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));list.setVerticalScrollBarEnabled(true);
        list.setScrollBarStyle(SCROLLBARS_INSIDE_OVERLAY);
        list.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        list.setAdapter(catalog);
        list.setOnItemClickListener((parent,v,pos,id)->show(ids[pos],true));
        list.setOnItemLongClickListener((parent,v,pos,id)->special(ids[pos],true));
        LayoutParams side=new LayoutParams(dp(216),-1);side.leftMargin=dp(10);
        shelf.addView(list,side);
        list.setSelection(indexOf(selected));

        scroller=new HorizontalScrollView(a);
        scroller.setFillViewport(true);scroller.setHorizontalScrollBarEnabled(false);
        scroller.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        LayoutParams strip=new LayoutParams(-1,dp(48));strip.topMargin=dp(9);
        addView(scroller,strip);
        tools=row();scroller.addView(tools,new FrameLayout.LayoutParams(-2,-1));
        tool("动效",0,1.04f,v->{skins.toggleMotion();toggle((TextView)v,"动效",skins.motion);});
        tool("强调色",1,.94f,v->skins.accent());
        tool("自定义壁纸",2,1.3f,v->skins.custom());
        tool("轨迹",3,1.04f,v->{skins.toggleTrail();toggle((TextView)v,"轨迹",skins.showTrail);});
        tool(active.dim?"调亮":"调暗",4,.81f,v->{skins.dim();a.go(10);});
        tool("恢复默认",5,1.1f,v->skins.resetGallery());
        toggle((TextView)tools.getChildAt(0),"动效",skins.motion);
        toggle((TextView)tools.getChildAt(3),"轨迹",skins.showTrail);
        if(active.photo)tools.getChildAt(2).setBackground(shape(Palette.mix(paper,accent,.13f),accent,12));
        show(selected,false);
    }
    private int dp(int value){return a.dp(value);}
    private LinearLayout row(){
        LinearLayout v=new LinearLayout(a);v.setGravity(Gravity.CENTER_VERTICAL);return v;
    }
    private GradientDrawable shape(int color,int border,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));
        if(border!=0)d.setStroke(Math.max(1,dp(1)),border);
        return d;
    }
    private TextView text(String value,int size,int color,boolean strong){
        TextView v=new TextView(a);v.setSingleLine(true);v.setIncludeFontPadding(false);
        v.setGravity(Gravity.CENTER);v.setTextColor(color);v.setText(value);
        v.setTypeface(Typeface.create(strong?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        v.setAutoSizeTextTypeUniformWithConfiguration(10,size,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);return v;
    }
    private TextView action(String name,View.OnClickListener click){
        TextView v=text(name,15,ink,true);
        v.setFocusable(true);v.setOnClickListener(click);v.setForeground(PressFeedback.newLayer());
        v.setBackground(shape(paper,line,10));v.setClipToOutline(true);return v;
    }
    private void tool(String name,int icon,float weight,View.OnClickListener click){
        TextView v=action(name,click);
        v.setBackground(shape(paper,line,12));v.setPadding(dp(6),0,dp(6),0);
        v.setCompoundDrawablePadding(dp(5));
        v.setCompoundDrawablesWithIntrinsicBounds(new Symbol(icon,icon==1?active.accent:ink),null,null,null);
        if(icon==5)v.setTextColor(active.muted);
        LayoutParams params=new LayoutParams(0,-1,weight);
        if(icon>0)params.leftMargin=dp(6);
        tools.addView(v,params);
    }
    private void toggle(TextView v,String name,boolean on){
        v.setText(name+" · "+(on?"开":"关"));v.setSelected(on);
        v.setBackground(shape(on?Palette.mix(paper,accent,.12f):paper,on?Palette.mix(paper,accent,.45f):line,12));
        v.setTextColor(on?accent:ink);
        v.getCompoundDrawables()[0].setTint(on?accent:ink);
    }
    @Override protected void onMeasure(int w,int h){
        int width=MeasureSpec.getSize(w),height=MeasureSpec.getSize(h);
        boolean compact=height<dp(245);
        narrow=width<dp(510);
        int side=narrow?Math.min(dp(142),width*36/100):Math.max(dp(184),Math.min(dp(295),width*34/100));
        list.getLayoutParams().width=side;
        int bar=compact?dp(41):dp(46);
        scroller.getLayoutParams().height=bar;
        tools.getLayoutParams().width=Math.max(width,dp(566));
        int room=height-bar-((LayoutParams)scroller.getLayoutParams()).topMargin;
        rowHeight=Palette.galleryRow(room,ids.length,list.getDividerHeight(),dp(44),dp(62));
        caption.getLayoutParams().height=compact?dp(41):dp(49);
        count.setVisibility(width-side>=dp(368)?VISIBLE:GONE);
        apply.getLayoutParams().width=narrow?dp(74):dp(92);
        option.setVisibility(width-side>=dp(300)&&hasOption(selected)?VISIBLE:GONE);
        super.onMeasure(w,h);
    }
    void castPage(CastPage p){
        p.kind=CastPage.Kind.GALLERY;p.index=indexOf(selected);
        p.title=CastViews.text(title);p.status=count.getText().toString();p.hero=hero.getDrawable();
        for(int id:ids)p.items.add(Palette.NAMES[id],isCurrent(id)?"使用中":"",id==selected);
        CastViews.add(p.actions,option);CastViews.add(p.actions,apply);
        CastViews.labels(p.notes,tools);
    }
    void castTurn(int step){
        int pos=(indexOf(selected)+step+ids.length)%ids.length;
        show(ids[pos],true);
        list.setSelection(pos);
    }
    private int indexOf(int id){
        for(int i=0;i<ids.length;i++)if(ids[i]==id)return i;
        return 0;
    }
    private boolean isCurrent(int id){return active.id==id&&!active.photo;}
    private boolean hasOption(int id){return id==Palette.WING||id==Palette.THUNDER||id==Palette.SPORT||id==Palette.DUSK||id==Palette.EVA||id==Palette.DOOM||id==Palette.RUSH;}
    private boolean special(int id,boolean hold){
        if(id==Palette.WING||id==Palette.THUNDER||id==Palette.DUSK||id==Palette.SPORT)DialPreview.show(a,id);
        else if(id==Palette.RUSH)skins.rushSettings();
        else if(id==Palette.DOOM)DoomDial.preview(a);
        else if(id==Palette.EVA){
            if(hold||!isCurrent(id))EvaDial.preview(a);else skins.evaOptions();
        }else return false;
        return true;
    }
    private void show(int id,boolean animate){
        if(animate&&selected==id)return;
        selected=id;
        boolean current=isCurrent(id);
        title.setText(Palette.NAMES[id]);
        count.setText(String.format(Locale.ROOT,"%02d / %02d",indexOf(id)+1,ids.length));
        option.setText(id==Palette.RUSH?"光轨设置":id==Palette.EVA&&current?"形态设置":"动效预览");
        apply.setEnabled(!current);
        apply.setText(current?"使用中":"应用主题");
        apply.setTextColor(current?accent:active.ink);
        apply.setBackground(shape(current?Palette.mix(paper,accent,.12f):active.accent,0,10));
        apply.setCompoundDrawablePadding(dp(4));
        apply.setCompoundDrawablesWithIntrinsicBounds(current?new Symbol(6,accent):null,null,null,null);
        hero.setBackgroundColor(Palette.BASE[id]);
        hero.setImageBitmap(preview(id,false));
        if(animate){
            catalog.notifyDataSetChanged();
            if(a.motion.rich())a.motion.reveal(hero,false);
        }
        requestLayout();
    }
    private Bitmap preview(int id,boolean mini){
        LruCache<Integer,Bitmap> cache=mini?small:large;
        Bitmap found=cache.get(id);if(found!=null)return found;
        Bitmap full=large.get(id);
        if(mini&&full!=null)found=Bitmap.createScaledBitmap(full,230,108,true);
        else{
            int width=mini?230:1150;
            found=Bitmap.createBitmap(width,mini?108:540,Bitmap.Config.ARGB_8888);
            Canvas c=new Canvas(found);c.drawColor(Palette.BASE[id]);
            if(id==Palette.WING){
                new LightwingArt().draw(c,width,found.getHeight(),LightwingArt.demo(),false,0,false,null);
                cache.put(id,found);return found;
            }
            c.scale(width/460f,width/460f);c.translate(0,-27);
            if(id==Palette.MIST)MistHome.thumbnail(a,c);
            else skins.art.thumbnail(c,new Palette(id,isCurrent(id)?active.accent:0,active.dim,false));
        }
        cache.put(id,found);return found;
    }
    private final class Catalog extends BaseAdapter {
        public int getCount(){return ids.length;}
        public Integer getItem(int pos){return ids[pos];}
        public long getItemId(int pos){return ids[pos];}
        public boolean hasStableIds(){return true;}
        public View getView(int pos,View reuse,ViewGroup parent){
            Entry item=reuse==null?new Entry():(Entry)reuse;
            item.bind(ids[pos]);return item;
        }
    }
    private final class Entry extends LinearLayout {
        private final ImageView logo,mark;
        private final TextView label;
        Entry(){
            super(ThemeGallery.this.a);setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(6),dp(5),dp(8),dp(5));
            setForeground(PressFeedback.newLayer());setClipToOutline(true);
            logo=new ImageView(a);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);logo.setClipToOutline(true);
            addView(logo,new LayoutParams(dp(71),-1));
            label=text("",16,ink,true);label.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
            label.setPadding(dp(10),0,dp(3),0);
            addView(label,new LayoutParams(0,-1,1));
            mark=new ImageView(a);addView(mark,new LayoutParams(dp(19),dp(19)));
        }
        void bind(int id){
            boolean chosen=selected==id,applied=isCurrent(id);
            setLayoutParams(new AbsListView.LayoutParams(-1,rowHeight));
            setContentDescription(Palette.NAMES[id]);
            setBackground(shape(chosen?Palette.mix(paper,accent,.12f):paper,chosen?accent:line,12));
            logo.setVisibility(narrow?GONE:VISIBLE);
            if(!narrow){
                logo.setBackground(shape(Palette.BASE[id],0,7));logo.setImageBitmap(preview(id,true));
            }
            label.setText(Palette.NAMES[id]);label.setTextColor(chosen?accent:ink);
            mark.setVisibility(applied||chosen?VISIBLE:INVISIBLE);
            mark.setBackground(applied?shape(accent,0,20):null);
            mark.setImageDrawable(new Symbol(applied?6:7,applied?active.ink:accent));
        }
    }
    private final class Symbol extends Drawable {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int kind;
        Symbol(int id,int color){
            kind=id;p.setColor(color);p.setStrokeWidth(1.9f);p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
        }
        @Override public void draw(Canvas c){
            Rect b=getBounds();int save=c.save();
            c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);
            switch(kind){
                case 0:
                    c.drawLine(3,8,8,8,p);c.drawLine(1,12,6,12,p);c.drawLine(3,16,8,16,p);
                    c.drawPath(Studio.line(12,4,22,12,12,20,12,4),p);break;
                case 1:
                    p.setStyle(Paint.Style.FILL);c.drawCircle(12,12,7,p);
                    p.setStyle(Paint.Style.STROKE);p.setColor(ink);c.drawCircle(12,12,10,p);p.setColor(active.accent);break;
                case 2:
                    c.drawRoundRect(2,3,22,21,4,4,p);c.drawCircle(8,9,1.6f,p);
                    c.drawPath(Studio.line(3,18,8,13,11,16,16,10,22,16),p);break;
                case 3:
                    c.drawCircle(5,18,2.5f,p);c.drawCircle(19,6,2.5f,p);
                    c.drawArc(4,6,10,12,90,180,false,p);c.drawArc(14,12,20,18,-90,180,false,p);
                    c.drawLine(7,6,16,6,p);c.drawLine(7,12,17,12,p);c.drawLine(8,18,17,18,p);break;
                case 4:
                    c.drawCircle(12,12,5,p);
                    for(int i=0;i<8;i++){c.drawLine(12,2,12,4,p);c.rotate(45,12,12);}
                    break;
                case 5:
                    c.drawArc(4,4,21,21,205,291,false,p);c.drawPath(Studio.line(3,3,3,9,9,9),p);break;
                case 6:c.drawPath(Studio.line(5,12,10,17,19,7),p);break;
                case 7:c.drawPath(Studio.line(9,6,15,12,9,18),p);break;
            }
            c.restoreToCount(save);
        }
        @Override public void setTint(int color){p.setColor(color);invalidateSelf();}
        @Override public void setAlpha(int value){p.setAlpha(value);invalidateSelf();}
        @Override public void setColorFilter(ColorFilter filter){p.setColorFilter(filter);invalidateSelf();}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        @Override public int getIntrinsicWidth(){return dp(17);}
        @Override public int getIntrinsicHeight(){return dp(17);}
    }
}
