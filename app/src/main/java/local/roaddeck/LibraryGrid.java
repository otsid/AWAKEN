package local.roaddeck;
import android.content.*;
import android.content.pm.*;
import android.graphics.drawable.Drawable;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

/** Only live launcher entries. No application code, plugins or web pages are loaded. */
final class LibraryGrid {
    final LinearLayout root;
    private final Main a;
    private final ExecutorService loader=Executors.newSingleThreadExecutor();
    private Future<?> pending;
    private volatile int generation,layoutVersion;
    private static final class Catalogue {
        final Map<String,ActivityInfo> index=new HashMap<>();
        final List<String> sorted=new ArrayList<>();
        final Map<String,String> names=new HashMap<>();
        // At most 30 icons. Never share a drawable's bounds or callback across tiles.
        final android.util.LruCache<String,Drawable.ConstantState> icons=new android.util.LruCache<>(30);
        Drawable cached(String key){
            Drawable.ConstantState state=icons.get(key);
            if(state==null)return null;
            try{return state.newDrawable();}
            catch(RuntimeException invalid){icons.remove(key);return null;}
        }
        Drawable loadIcon(String key,PackageManager pm){
            Drawable loaded=cached(key);
            if(loaded!=null)return loaded;
            try{
                Drawable icon=index.get(key).loadIcon(pm);
                Drawable.ConstantState state=icon==null?null:icon.getConstantState();
                if(state!=null)icons.put(key,state);
                return icon;
            }catch(RuntimeException removed){return null;}
        }
    }
    private Catalogue catalogue=new Catalogue();
    private static final String PINS="grid7.pins";
    private final List<String> pinned=new ArrayList<>();
    private int mode,page;
    private String detail;
    private boolean stale=true;
    private long loadedAt;
    void invalidateIndex(){
        stale=true;generation++;
        if(pending!=null){pending.cancel(true);pending=null;}
    }
    void destroy(){invalidateIndex();loader.shutdownNow();}
    void releaseHiddenGrid(){
        if(root.isShown())return;
        invalidateIndex();root.removeAllViews();catalogue=new Catalogue();
    }
    void leave(){
        if(detail!=null||mode==2||pending!=null)invalidateIndex();
        if(detail!=null)root.removeAllViews();
        detail=null;
    }
    // Share the current page across quick tab switches. Requery after returning
    // from another app and bound staleness for package changes while foreground.
    private boolean wingGrid,mistGrid;
    void show(){
        if(wingGrid!=a.wingPage||mistGrid!=a.mistPage){
            mistGrid=a.mistPage;
            wingGrid=a.wingPage;a.paint(root,wingGrid?0:Main.PANEL,22);invalidateIndex();root.removeAllViews();
        }
        if(!a.dashboardActive()||pending!=null)return;
        if(!stale&&android.os.SystemClock.uptimeMillis()-loadedAt<30000)return;
        if(root.getChildCount()==0)a.add(root,a.label("正在加载应用…",16,Main.SOFT),1,0);
        final int ticket=++generation,requestedPage=page,count=columns()*rows();
        final List<String> order=mode==0?null:new ArrayList<>(mode==1?pinned:a.desktop.recentIds());
        // Package queries, sorting and icon inflation must not block the tab animation.
        pending=loader.submit(()->{
            try{
                Catalogue result=load(order,requestedPage,count);
                a.timer.post(()->{
                    if(ticket!=generation)return;
                    pending=null;
                    if(!a.dashboardActive()||a.screen!=4)return;
                    catalogue=result;loadedAt=android.os.SystemClock.uptimeMillis();
                    stale=false;draw();
                });
            }catch(RuntimeException error){
                a.timer.post(()->{
                    if(ticket!=generation)return;
                    pending=null;stale=true;
                    if(!a.dashboardActive()||a.screen!=4)return;
                    if(catalogue.index.isEmpty()){
                        root.removeAllViews();
                        a.add(root,a.button("重新加载应用",Main.PANEL,Main.MINT,v->show()),1,0);
                    }else a.tell("应用列表暂时无法刷新");
                });
            }
        });
    }
    private void enter(String key){
        ActivityInfo info=catalogue.index.get(key);
        if(info==null||a.roadMap.driving())return;
        String pkg=info.packageName;
        int map=Arrays.asList(Directions.PACKAGES).indexOf(pkg);
        a.sound.refreshIfStale();
        switch(ShellPolicy.destination(map>0,a.sound.recognizes(pkg))){
            case NAVIGATION:
                a.enterFromGrid(1,map);return;
            case MUSIC:
                a.sound.select(pkg);a.enterFromGrid(2,-1);return;
            default:
                detail=key;draw();
        }
    }
    private void info(String key){
        ComponentName target=ComponentName.unflattenFromString(key);
        LinearLayout card=a.box(true,0,0);a.add(root,card,1,0);
        LinearLayout identity=a.box(false,0x14ffffff,8);a.add(card,identity,1,0);
        ImageView icon=new ImageView(a);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);a.add(identity,icon,1,0);
        Drawable cached=catalogue.cached(key);
        if(cached!=null)icon.setImageDrawable(cached);
        else loadIcons(card,Collections.singletonMap(key,icon::setImageDrawable));
        TextView name=a.label(catalogue.names.get(key),19,Main.WHITE);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);a.add(identity,name,0,38);
        LinearLayout actions=a.box(false,0,4);a.add(card,actions,1.65f,0);
        a.add(actions,a.label("此应用暂未接入AWAKEN",19,Main.WHITE),1,0);
        a.add(actions,a.label("只有选择外部打开，才会离开桌面",14,Main.SOFT),.8f,0);
        LinearLayout keys=a.box(true,0,0);a.add(actions,keys,1.15f,0);
        a.add(keys,a.button("返回列表",Main.MINT,Main.INK,v->{detail=null;draw();}),1,0);
        a.add(keys,a.button("外部打开",0x18ffffff,Main.WHITE,v->{
            if(!a.roadMap.driving())a.desktop.launch(target);
        }),1,0);
    }
    LibraryGrid(Main main){
        a=main;root=a.box(false,Main.PANEL,5);
        for(String s:a.prefs.getString(PINS,"").split(","))if(!s.isEmpty())pinned.add(s);
    }
    private int columns(){return ShellPolicy.gridColumns(a.getResources().getConfiguration().screenWidthDp);}
    private int rows(){return ShellPolicy.gridRows(a.getResources().getConfiguration().screenHeightDp);}
    private Catalogue load(List<String> order,int requestedPage,int count){
        Catalogue result=new Catalogue();
        PackageManager pm=a.getPackageManager();
        List<ResolveInfo> all=new ArrayList<>(pm.queryIntentActivities(
            new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0));
        for(ResolveInfo r:all){
            if(Thread.currentThread().isInterrupted())return result;
            ActivityInfo x=r.activityInfo;
            if(!Desktop.listed(pm,x)||a.getPackageName().equals(x.packageName))continue;
            if(x.permission!=null&&a.checkSelfPermission(x.permission)!=PackageManager.PERMISSION_GRANTED)continue;
            ComponentName component=new ComponentName(x.packageName,x.name);
            String key=component.flattenToShortString();
            result.index.put(key,x);
            result.names.put(key,Desktop.CAR.equals(x.packageName)?"QQ 音乐车载版":Desktop.label(pm,r));
        }
        // Resolve each label once, then sort without further package manager calls.
        result.sorted.addAll(ShellPolicy.byLabel(result.names));
        List<String> ids=order==null?result.sorted:ShellPolicy.visible(result.index.keySet(),order);
        int first=ShellPolicy.limit(requestedPage,ids.size(),count)*count;
        for(int i=first;i<Math.min(first+count,ids.size());i++){
            if(Thread.currentThread().isInterrupted())break;
            String key=ids.get(i);
            result.loadIcon(key,pm);
        }
        return result;
    }
    void castPage(CastPage p){
        p.kind=CastPage.Kind.APPS;
        View last=root.getChildAt(root.getChildCount()-1);
        if(detail!=null&&last instanceof LinearLayout){
            LinearLayout card=(LinearLayout)last;
            if(card.getChildAt(0) instanceof LinearLayout){
                LinearLayout identity=(LinearLayout)card.getChildAt(0);
                if(identity.getChildAt(0) instanceof ImageView){
                    p.kind=CastPage.Kind.APP_INFO;
                    p.hero=((ImageView)identity.getChildAt(0)).getDrawable();
                    p.title=CastPage.str(catalogue.names.get(detail));
                    CastViews.labels(p.actions,card.getChildAt(1));return;
                }
            }
        }
        p.tabs.add("全部应用","",mode==0);p.tabs.add("常用","",mode==1);p.tabs.add("最近打开","",mode==2);
        if(last instanceof TextView){p.status=CastViews.text((TextView)last);return;}
        if(!(last instanceof Pager))return;
        Pager pager=(Pager)last;
        p.title=(page+1)+" / "+pager.pages;
        LinearLayout grid=(LinearLayout)pager.grids.get(page);
        if(grid==null)return;
        p.rows=grid.getChildCount();
        for(int y=0;y<p.rows;y++){
            LinearLayout row=(LinearLayout)grid.getChildAt(y);
            p.columns=row.getChildCount();
            for(int x=0;x<p.columns;x++)if(row.getChildAt(x) instanceof TextView){
                TextView tile=(TextView)row.getChildAt(x);
                p.items.add(tile.getText()).icon=tile.getCompoundDrawables()[1];
            }
        }
    }
    void castTurn(int step){
        View last=root.getChildAt(root.getChildCount()-1);
        if(last instanceof Pager)((Pager)last).turn(step);
    }
    boolean back(){
        if(detail!=null){detail=null;draw();return true;}
        if(page==0&&mode==0)return false;
        mode=page=0;draw();return true;
    }
    private void draw(){
        layoutVersion++;
        Map<String,ActivityInfo> index=catalogue.index;
        root.removeAllViews();
        if(detail!=null&&index.containsKey(detail)){info(detail);return;}
        detail=null;
        List<String> ids=mode==0?catalogue.sorted:
            ShellPolicy.visible(index.keySet(),mode==1?pinned:a.desktop.recentIds());
        int cols=columns();
        int n=cols*rows();page=ShellPolicy.limit(page,ids.size(),n);
        int pages=Math.max(1,(ids.size()+n-1)/n);
        LinearLayout head=a.box(true,0,0);a.add(root,head,0,wingGrid?39:rows()==1?38:48);
        if(wingGrid&&cols>3){
            TextView caption=a.label("应用",23,Main.WHITE);a.skins.font(caption,1);
            a.add(head,caption,1.1f,0);
        }
        String[] labels=cols<=3?new String[]{"全部","常用","最近"}:new String[]{"全部应用","常用","最近打开"};
        for(int i=0;i<3;i++){
            int ix=i;boolean active=i==mode;
            TextView t=a.button(labels[i],active?Main.MINT:0x14ffffff,active?Main.INK:Main.WHITE,v->{mode=ix;page=0;draw();});
            if(a.skins.colors.id==Palette.THUNDER||a.skins.colors.id==Palette.WING)a.skins.font(t,active?1:0);
            if(mistGrid){
                a.paint(t,active?Main.MINT:0,18);
                a.skins.font(t,active?1:0);
            }
            if(wingGrid){
                a.paint(t,active?0x2257dce6:0,14);a.skins.text(t,active?Main.MINT:Main.SOFT);
                t.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,2);
            }
            t.setSelected(active);a.add(head,t,1,0);
        }
        if(cols>=5&&!wingGrid)a.add(head,a.label("长按固定",13,Main.SOFT),.9f,0);
        TextView prev=a.button("‹",0x12ffffff,Main.WHITE,null);
        TextView next=a.button("›",0x12ffffff,Main.WHITE,null);
        TextView counter=a.label("",14,Main.SOFT);
        prev.setContentDescription("上一页");next.setContentDescription("下一页");
        if(mistGrid){
            counter.setTextColor(a.skins.colors.settingsAccent());
            a.skins.font(counter,1);
            a.paint(prev,0xfffffdf8,18);a.paint(next,0xfffffdf8,18);
        }else if(a.skins.colors.id==Palette.WING){
            counter.setTextColor(a.skins.colors.accent);
            a.paint(prev,0,12);a.paint(next,0,12);prev.setText("‹");next.setText("›");
        }else if(a.skins.colors.id==Palette.THUNDER){
            counter.setTextColor(a.skins.colors.accent);
            prev.setText("❮");next.setText("❯");
        }
        if(cols<=3){
            a.add(head,prev,0,32);a.add(head,counter,0,40);a.add(head,next,0,32);
        }else{
            a.add(head,prev,0,40);a.add(head,counter,0,48);a.add(head,next,0,40);
        }
        Runnable update=()->{
            counter.setText((page+1)+" / "+pages);
            prev.setEnabled(page>0);next.setEnabled(page+1<pages);
            prev.setAlpha(page>0?1f:.35f);next.setAlpha(page+1<pages?1f:.35f);
        };
        update.run();
        if(ids.isEmpty()){
            a.add(root,a.label(mode==1?"在全部应用中长按图标即可固定":mode==2?"还没有从AWAKEN启动的应用":"没有可用应用",17,Main.SOFT),1,0);return;
        }
        Pager pager=new Pager(pages,update,pos->tiles(ids,pos,cols));
        prev.setOnClickListener(v->pager.turn(-1));next.setOnClickListener(v->pager.turn(1));
        root.addView(pager,new LinearLayout.LayoutParams(-1,0,1));
    }
    // The header stays fixed. Only the current grid and its neighbours are kept alive.
    private final class Pager extends FrameLayout {
        private final int pages,slop;
        private final Runnable update;
        private final java.util.function.IntFunction<View> create;
        private final android.util.SparseArray<View> grids=new android.util.SparseArray<>();
        private final PressFeedback.Tween snap=new PressFeedback.Tween(this);
        private final Runnable preload=this::prepareNeighbours;
        private float startX,startY,offset;
        private boolean dragging,cancelled,needsNeighbours=true;

        Pager(int count,Runnable header,java.util.function.IntFunction<View> factory){
            super(a);pages=count;update=header;create=factory;
            slop=ViewConfiguration.get(a).getScaledTouchSlop();
            addGrid(page);
        }
        private void addGrid(int pos){
            View body=create.apply(pos);grids.put(pos,body);addView(body,-1,-1);
        }
        private void prepareNeighbours(){
            if(!needsNeighbours||snap.active())return;
            needsNeighbours=false;
            populate();
        }
        private void settled(){
            move(0);
            if(needsNeighbours&&isAttachedToWindow()){
                removeCallbacks(preload);
                postOnAnimation(preload);
            }
        }
        private void populate(){
            for(int i=grids.size()-1;i>=0;i--){
                if(Math.abs(grids.keyAt(i)-page)>1){
                    removeView(grids.valueAt(i));grids.removeAt(i);
                }
            }
            for(int pos=Math.max(0,page-1);pos<=Math.min(page+1,pages-1);pos++){
                if(grids.get(pos)==null)addGrid(pos);
            }
            move(offset);
        }
        private void move(float dx){
            offset=dx;
            boolean depth=dx!=0&&getWidth()>0&&a.motion.rich();
            for(int i=0;i<grids.size();i++){
                View grid=grids.valueAt(i);
                int delta=grids.keyAt(i)-page;
                float x=delta*getWidth()+dx;
                float distance=depth?1-DeckTiming.focus(x/getWidth()):0;
                grid.setTranslationX(x);
                grid.setScaleX(1-.035f*distance);grid.setScaleY(1-.035f*distance);
                grid.setAlpha(1-.18f*distance);
                grid.setVisibility(delta==0||Math.abs(delta)==1&&delta*dx<0?VISIBLE:INVISIBLE);
            }
        }
        @Override protected void onAttachedToWindow(){
            super.onAttachedToWindow();settled();
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            super.onSizeChanged(w,h,oldW,oldH);snap.stop();settled();
        }
        @Override protected void onDetachedFromWindow(){
            removeCallbacks(preload);snap.stop();move(0);super.onDetachedFromWindow();
        }
        void turn(int step){
            snap.finish();
            if(page+step<0||page+step>=pages)return;
            if(step!=0){
                // Finish pending preload only for a rapid second turn. The regular turn
                // moves two existing grids and builds the next neighbour after settling.
                prepareNeighbours();
                page+=step;offset+=step*getWidth();
                needsNeighbours=true;
                update.run();move(offset);
            }
            float from=offset;
            if(from==0){settled();return;}
            boolean rebound=step==0&&a.motion.rich();
            snap.start(rebound?245:PressFeedback.PAGE,rebound?PressFeedback.SPRING:PressFeedback.EASE,
                t->move(from*(1-t)),this::settled);
        }
        // Interception sends CANCEL to the pressed tile before its click or long press fires.
        private boolean drag(MotionEvent e){
            if(e.getPointerCount()>1)cancelled=true;
            if(cancelled)return true;
            float dx=e.getX()-startX,dy=e.getY()-startY;
            if(!dragging){
                if(Math.max(Math.abs(dx),Math.abs(dy))<=slop)return false;
                if(Math.abs(dx)<Math.abs(dy)){cancelled=true;return true;}
                dragging=true;
            }
            if(dx>0&&page==0||dx<0&&page==pages-1){
                dx*=.12f/(1+Math.abs(dx)/Math.max(1,getWidth()));
            }
            move(Math.max(-getWidth(),Math.min(getWidth(),dx)));
            return true;
        }
        @Override public boolean onInterceptTouchEvent(MotionEvent e){
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    snap.finish();prepareNeighbours();
                    startX=e.getX();startY=e.getY();dragging=cancelled=false;break;
                case MotionEvent.ACTION_POINTER_DOWN:
                case MotionEvent.ACTION_MOVE:return drag(e);
            }
            return false;
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_POINTER_DOWN:
                case MotionEvent.ACTION_MOVE:drag(e);break;
                case MotionEvent.ACTION_UP:
                    float d=getResources().getDisplayMetrics().density;
                    turn(dragging&&!cancelled?ShellPolicy.gridStep(page,pages,
                        (e.getX()-startX)/d,(e.getY()-startY)/d,getWidth()/d,e.getEventTime()-e.getDownTime()):0);
                    break;
                case MotionEvent.ACTION_CANCEL:turn(0);break;
            }
            return true;
        }
    }
    private View tiles(List<String> ids,int position,int cols){
        LinearLayout body=a.box(false,0,0);
        Map<String,java.util.function.Consumer<Drawable>> missing=new LinkedHashMap<>();
        int rows=rows();
        for(int y=0;y<rows;y++){
            LinearLayout row=a.box(true,0,0);a.add(body,row,1,0);
            for(int x=0;x<cols;x++){
                int at=(position*rows+y)*cols+x;
                if(at>=ids.size()){a.add(row,new View(a),1,0);continue;}
                String key=ids.get(at);
                boolean starred=pinned.contains(key);
                String name=catalogue.names.get(key);
                TextView tile=a.button((starred?"★  ":"")+name,starred?0x24ffc68a:0x14ffffff,
                    starred?Main.MINT:Main.WHITE,v->enter(key));
                if(!mistGrid&&(a.skins.colors.id==Palette.MIST||a.skins.colors.id==Palette.DUSK||a.skins.colors.id==Palette.THUNDER)){
                    tile.setHorizontallyScrolling(false);tile.setIncludeFontPadding(false);
                    tile.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,orr,ob)->{
                        int pad=Math.max(0,(b-t-a.dp(56))/2);
                        if(v.getPaddingTop()!=pad)v.setPadding(a.dp(3),pad,a.dp(3),pad);
                    });
                }
                if(wingGrid||mistGrid){
                    a.paint(tile,mistGrid&&starred?0x24ffc68a:0,16);
                    tile.setIncludeFontPadding(false);tile.setGravity(Gravity.CENTER);
                    tile.setPadding(0,0,0,0);
                    a.skins.font(tile,starred?1:0);
                    tile.setCompoundDrawablePadding(a.dp(5));
                }
                tile.setEllipsize(android.text.TextUtils.TruncateAt.END);
                tile.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,2);
                Drawable icon=catalogue.cached(key);
                if(icon==null)missing.put(key,d->setIcon(tile,d));else setIcon(tile,icon);
                tile.setOnLongClickListener(v->{
                    if(starred)pinned.remove(key);else pinned.add(0,key);
                    a.prefs.edit().putString(PINS,String.join(",",pinned)).apply();
                    a.tell(starred?"已取消固定":"已固定到常用");draw();return true;
                });
                a.add(row,tile,1,0);
            }
        }
        if(!missing.isEmpty())loadIcons(body,missing);
        return body;
    }
    private void setIcon(TextView tile,Drawable icon){
        tile.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->fitIcon(tile,icon,b-t));
        fitIcon(tile,icon,tile.getHeight());
    }
    private void fitIcon(TextView tile,Drawable icon,int height){
        int size=height<=0?a.dp(30):Math.min(a.dp(wingGrid?56:mistGrid?48:30),Math.max(0,height-a.dp(23)));
        if(size<a.dp(12))size=0;
        if(size==0){if(tile.getCompoundDrawables()[1]!=null)tile.setCompoundDrawables(null,null,null,null);return;}
        Drawable previous=tile.getCompoundDrawables()[1];
        if(previous==icon&&icon.getBounds().width()==size)return;
        if((wingGrid||mistGrid)&&previous instanceof android.graphics.drawable.LayerDrawable&&previous.getBounds().width()==size
            &&((android.graphics.drawable.LayerDrawable)previous).getDrawable(1)==icon)return;
        if(wingGrid||mistGrid){
            android.graphics.drawable.GradientDrawable plate=new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,mistGrid?new int[]{0xff907059,0xff302822}:new int[]{0xff193949,0xff0a1725});
            plate.setCornerRadius(size*.28f);plate.setStroke(Math.max(1,a.dp(1)/2),mistGrid?0x557c604b:0x5557dce6);
            android.graphics.drawable.LayerDrawable pack=new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{plate,icon});
            int gap=size/7;pack.setLayerInset(1,gap,gap,gap,gap);icon=pack;
        }
        icon.setBounds(0,0,size,size);
        tile.setCompoundDrawables(null,icon,null,null);tile.setCompoundDrawablePadding(a.dp(4));
    }
    private void loadIcons(View body,Map<String,java.util.function.Consumer<Drawable>> missing){
        Catalogue source=catalogue;
        int ticket=generation,layout=layoutVersion;
        loader.execute(()->{
            PackageManager pm=a.getPackageManager();
            Map<String,Drawable> icons=new HashMap<>();
            for(String key:missing.keySet()){
                if(ticket!=generation||layout!=layoutVersion||Thread.currentThread().isInterrupted())return;
                Drawable icon=source.loadIcon(key,pm);
                if(icon!=null)icons.put(key,icon);
            }
            a.timer.post(()->{
                if(ticket!=generation||layout!=layoutVersion||source!=catalogue||body.getParent()==null)return;
                icons.forEach((key,icon)->missing.get(key).accept(icon));
            });
        });
    }
}
