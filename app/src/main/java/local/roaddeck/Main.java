package local.roaddeck;
import android.app.*;
import android.animation.ValueAnimator;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.location.*;
import android.media.AudioManager;import android.media.session.*;import android.media.session.MediaController;import android.media.MediaMetadata;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

public class Main extends Activity implements LocationListener, Guidance.Consumer {
 static final String FINE=android.Manifest.permission.ACCESS_FINE_LOCATION;
 static final int BG=0xff08151d,PANEL=0xf011252e,MINT=0xffffc68a,INK=0xff26190e,WHITE=0xfffffaf1,SOFT=0xffc5d2d6,BLUE=0xffffcd97;
 Desktop desktop; LibraryGrid apps; Sound sound; Preferences settings; VehicleCenter vehicle;
 SharedPreferences prefs; PlatformHub hub; Connectors connectors;  TextView speed,status; Handler timer=new Handler(Looper.getMainLooper());
 Skins skins; LinearLayout background; Gauge gauges;
 final Rect dialCamera=new Rect();
 // Convert the window clearance to dial pixels without including animated translations.
 int dialInset(View dial){
  if(dialCamera.isEmpty()||dial==null)return 0;
  int x=0;
  while(dial!=background){
   x+=dial.getLeft();
   if(!(dial.getParent() instanceof View))return 0;
   dial=(View)dial.getParent();
  }
  return ShellPolicy.cameraGap(dialCamera.right,x);
 }
 Weather weather;
 MessageBanner messages;
 MistHome mist; boolean mistPage;
 LightwingHome wing; boolean wingPage;
 ThunderHome thunder; boolean thunderPage;
 DriveMode lastGear;
 DeckMotion motion;
 private DeckGesture gestures;
 @Override public boolean dispatchTouchEvent(MotionEvent e){
  if(gestures!=null&&gestures.intercept(e))return true;
  if(motion!=null)motion.touch(e);
  return super.dispatchTouchEvent(e);
 }
 void cancelChildTouch(MotionEvent e){
  MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);
  try{super.dispatchTouchEvent(cancel);}finally{cancel.recycle();}
 }
 View navItem(int index){return wingPage?wing.nav(index):thunderPage?thunder.tab(index):mistPage?mist.tabView(index):tabs[index].view;}
 View motionContent(){return mistPage?mist.content:wingPage&&screen!=0?wing.content:pageContainer;}
 void returnFromSwipe(){go(screen==10||screen==12?5:screen==gridDestination?4:0);}

 int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
 LinearLayout box(boolean row,int color,int padding){
  LinearLayout b=new LinearLayout(this); b.setOrientation(row?0:1);b.setGravity(Gravity.CENTER);int p=dp(padding);b.setPadding(p,p,p,p);paint(b,color,22);return b;
 }
 void paint(View v,int color,int r){skins.background(v,color,0,r);}
 void add(LinearLayout b,View v,float weight,int size){boolean row=b.getOrientation()==0;int n=weight>0?0:dp(size);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(row?n:-1,row?-1:n,weight);int m=dp(4);lp.setMargins(m,m,m,m);b.addView(v,lp);}
 TextView label(String s,int scale,int fg){TextView t=new TextView(this);t.setText(s);t.setTextSize(scale);skins.text(t,fg);t.setGravity(Gravity.CENTER);t.setSingleLine();t.setHorizontallyScrolling(false);if(scale>11)t.setAutoSizeTextTypeUniformWithConfiguration(11,scale,1,android.util.TypedValue.COMPLEX_UNIT_SP);return t;}
 TextView button(String s,int bg,int fg,View.OnClickListener action){TextView t=label(s,19,fg);paint(t,bg,16);t.setOnClickListener(action);t.setFocusable(true);PressFeedback.attach(t);return t;}
 protected void onCreate(Bundle state){super.onCreate(state);prefs=getPreferences(0);motion=new DeckMotion(this);desktop=new Desktop(this);skins=new Skins(this);hub=new PlatformHub(this);connectors=new Connectors(this);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BG));
  int windowWidth=getResources().getConfiguration().screenWidthDp;
  int windowHeight=getResources().getConfiguration().screenHeightDp;
  boolean compact=windowWidth<560,stack=ShellPolicy.stackHome(windowWidth,windowHeight);
  boolean shortWindow=ShellPolicy.shortWindow(windowHeight);
  if(!isInMultiWindowMode())setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
  LinearLayout root=box(false,0,0);background=root;
  root.setBackground(skins.art.wall(skins.colors,null));skins.loadPhoto();
  setContentView(root);immersive();
  messages=new MessageBanner(this);
  root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
   if(r-l!=or-ol||b-t!=ob-ot)v.requestApplyInsets();
  });
  root.setOnApplyWindowInsetsListener((view,in)->{
   int l=0,r=0,top=0,bottom=0;
   int stageLeft=0,stageRight=0;
   Rect camera=null;
   if(Build.VERSION.SDK_INT>=28&&in.getDisplayCutout()!=null){
    l=in.getDisplayCutout().getSafeInsetLeft();r=in.getDisplayCutout().getSafeInsetRight();
    top=in.getDisplayCutout().getSafeInsetTop();bottom=in.getDisplayCutout().getSafeInsetBottom();
    List<Rect> holes=in.getDisplayCutout().getBoundingRects();
    if(holes.size()==1)camera=holes.get(0);
   }
   if(isInMultiWindowMode()){
    l=Math.max(l,in.getSystemWindowInsetLeft());r=Math.max(r,in.getSystemWindowInsetRight());
    top=Math.max(top,in.getSystemWindowInsetTop());bottom=Math.max(bottom,in.getSystemWindowInsetBottom());
   }
   dialCamera.setEmpty();
   boolean middle=!isInMultiWindowMode()&&camera!=null&&top==0&&bottom==0&&
       ShellPolicy.middleCamera(view.getWidth(),view.getHeight(),l,r,camera.top,camera.bottom);
   if(edgePreview){
    // Controls avoid transient bars, camera and bottom gesture strip; map pixels may extend beneath them.
    l=Math.max(l,in.getSystemWindowInsetLeft());r=Math.max(r,in.getSystemWindowInsetRight());
    top=Math.max(top,in.getSystemWindowInsetTop());bottom=Math.max(bottom,in.getSystemWindowInsetBottom());
    view.setPadding(0,0,0,0);
    roadMap.previewInsets(l,top,r,bottom);
   }else if(guidanceLayout)view.setPadding(l,top,r,bottom);
   else if(wingPage){
    if(middle){
     int left=LightwingMotion.cameraInset(view.getWidth(),l,60);
     int right=LightwingMotion.cameraInset(view.getWidth(),r,44);
     wing.safeContent(l-left,r-right);
     l=left;r=right;
    }else{
     wing.safeContent(0,0);
    }
    view.setPadding(l,top,r,bottom);
   }
   else if(mistPage||thunderPage){
    if(!isInMultiWindowMode()&&(mistPage||middle)){
     if(middle&&l>0)dialCamera.set(camera);
     l=ShellPolicy.artLeftPadding(view.getWidth(),l,r,middle);
    }
    int w=view.getWidth()-l-r,h=view.getHeight()-top-bottom;
    if(screen==0&&w>0&&h>0){
     int x=ShellPolicy.artInsetX(w,h),y=ShellPolicy.artInsetY(w,h);
     l+=x;r+=x;top+=y;bottom+=y;
    }
    view.setPadding(l,top,r,bottom);
   }else if(!isInMultiWindowMode()&&view.getWidth()>view.getHeight()&&!shortWindow
       &&top==0&&bottom==0&&((l==0&&r==0)||middle)){
    // The header and dock already have 4dp of margin. Keep both full width
    // and reserve only the missing clearance inside the middle row.
    int gap=dp(4);
    view.setPadding(gap,dp(2),gap,dp(5));
    stageLeft=ShellPolicy.cameraGap(l,2*gap);
    stageRight=ShellPolicy.cameraGap(r,2*gap);
    if(screen==0&&l>0&&view.getWidth()>=dp(560)&&view.getHeight()>=dp(320)){
     dialCamera.set(camera);
     dialCamera.right=l+dp(5);
     stageLeft=ShellPolicy.cameraGap(l,Math.round(view.getWidth()*.06f));
    }
   }else{
    int gap=dp(compact?4:12);
    view.setPadding(Math.max(gap,l+dp(4)),top+dp(2),Math.max(gap,r+dp(4)),bottom+dp(shortWindow?2:5));
   }
   if(pageContainer!=null)pageContainer.setPadding(stageLeft,0,stageRight,0);
   if(gauges!=null)gauges.invalidateArt();
   return in;
  });
  boolean tightHome=getResources().getConfiguration().screenHeightDp<332;
  vehicle=new VehicleCenter(this);
  weather=new Weather(this);
  header=new TopStrip(this);
  LinearLayout head=header.root;
  add(root,head,0,shortWindow?34:compact?39:42);
  batteryMonitor=header.batteryMonitor;
  registerReceiver(batteryMonitor,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
  LinearLayout stage=box(true,0,0);pageContainer=stage;add(root,stage,1,0);
  LinearLayout left=box(false,0,0);
  LinearLayout rail=box(false,0,0);
  LinearLayout destinationsHome=box(true,0,0);
  String[] quickNames={"搜索","家","公司"};
  for(int j=0;j<quickNames.length;j++){
   String key=quickNames[j];boolean find=j==0;
   TextView tile=button(key,find?0x24ffc68a:0x18ffffff,find?MINT:WHITE,
       v->{if(find)search(null);else visit(key);});
   tile.setContentDescription(find?"搜索目的地":key);
   tile.setAutoSizeTextTypeUniformWithConfiguration(11,14,1,2);
   if(!find)tile.setOnLongClickListener(v->{search(key);return true;});
   tile.setPadding(dp(3),dp(4),dp(3),dp(4));tile.setCompoundDrawablePadding(dp(2));
   final int glyph=6+j;
   tile.addOnLayoutChangeListener((view,l,t,r,b,ol,ot,orr,ob)->{
    int color=find?skins.colors.accent:WHITE;
    if(Integer.valueOf(color).equals(tile.getTag()))return;
    tile.setTag(color);
    tile.setCompoundDrawablesWithIntrinsicBounds(null,Studio.icon(glyph,color,dp(18)),null,null);
   });
   destinationsHome.addView(tile);
  }
  orientShortcuts(destinationsHome,false);
  gauges=new Gauge(this);add(left,gauges,1,0);
  ViewGroup.LayoutParams gaugeParams=gauges.getLayoutParams();
  VehicleStrip vehicleRail=vehicle.instrument();
  gauges.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,orr,ob)->vehicleRail.syncSide());
  LinearLayout.LayoutParams telemetry=new LinearLayout.LayoutParams(-1,dp(tightHome?43:52));
  telemetry.setMargins(dp(4),0,dp(4),dp(2));left.addView(vehicleRail,telemetry);

  sound=new Sound(this);apps=new LibraryGrid(this);settings=new Preferences(this);
  LinearLayout music=sound.panel;
  // Doom borrows the live controls only while its two-row home is attached.
  LinearLayout doomHome=box(false,0,0),doomTop=box(true,0,0),doomBottom=box(true,0,0);
  add(doomHome,doomTop,1,0);
  add(doomHome,doomBottom,0,ShellPolicy.doomBarHeight(getResources().getConfiguration().screenHeightDp));
  navPage=new NavPage(this);refreshMap();
  android.text.TextWatcher navigationReading=new android.text.TextWatcher(){
   public void beforeTextChanged(CharSequence s,int i,int n,int k){}
   public void onTextChanged(CharSequence s,int i,int start,int count){if(screen==1)navPage.updateRide();}
   public void afterTextChanged(android.text.Editable s){}
  };
  trip.addTextChangedListener(navigationReading);speed.addTextChangedListener(navigationReading);
  LinearLayout bar=motion.new Dock();bar.setOrientation(LinearLayout.HORIZONTAL);
  bar.setBackground(new BarSurface(this,BarSurface.DOCK));add(root,bar,0,56);
  String[] labels={"桌面","导航","音乐","应用","设置"};
  final int[] pages={0,1,2,4,5};
  tabs=new Tab[labels.length];
  for(int j=0;j<labels.length;j++){
   final int dest=pages[j];TextView tab=label(compact?"":labels[j],16,SOFT);
   tab.setContentDescription(labels[j]);tab.setOnClickListener(v->{if(dest==0&&!roadMap.driving()){if(screen!=0||prefs.getBoolean("desktop.map",false))showHome();return;}if(dest!=screen||roadMap.driving())go(dest);});tab.setFocusable(true);PressFeedback.attach(tab);tab.setCompoundDrawablePadding(dp(7));
   tabs[j]=new Tab(tab,dest,compact);
   tab.setHorizontallyScrolling(false);tab.setIncludeFontPadding(false);
   if(!compact)groupLabel(tab,66);bar.addView(tab,new LinearLayout.LayoutParams(0,-1,1));
  }
  roadMap=new RoadMap(this);
  mapHeader=head;mapBar=bar;mapMusic=music;
  gestures=new DeckGesture(this);
  java.util.function.BooleanSupplier homeExpanded=()->(compact&&!stack&&skins.colors.id!=Palette.MIST&&skins.colors.id!=Palette.THUNDER&&skins.colors.id!=Palette.WING)||prefs.getBoolean("dashboard.expanded",false);
  java.util.function.IntConsumer showPage=i->{
   if(screen==1&&roadMap.driving()){roadMap.confirmStop();return;}
   gestures.cancel();
   motion.flight.capture(screen,i);
   if(screen==1){expandMap(false);roadMap.pause();}
   if(wingPage)wing.detachMap();
   boolean embedded=i==1&&useEmbeddedMap();
   if(screen==4&&i!=4)apps.leave();
   settings.cast.pageChanging(i);
   if(i!=gridDestination)gridDestination=-1;
   if(screen==2&&i!=2)sound.leaveMusic();
   if(screen==12&&i!=12)vehicle.leave();
   int previous=screen;
   if(i!=0)messages.clear();
   screen=i;
   if(i==1)refreshMap();
   boolean home=i==0;
   boolean expanded=home&&homeExpanded.getAsBoolean();
   motion.before(i,expanded,gauges,vehicleRail,music);
   boolean useMist=skins.colors.id==Palette.MIST&&!skins.colors.photo;
   boolean bolt=home&&skins.colors.id==Palette.THUNDER&&!skins.colors.photo;
   boolean wings=skins.colors.id==Palette.WING&&!skins.colors.photo&&(home||i==1||i==2||i==4||i==5||i==10||i==12);
   if(wings&&wing==null)wing=new LightwingHome(this,vehicleRail,header);
   if(bolt&&thunder==null)thunder=new ThunderHome(this,vehicleRail,header.thunderBattery);
   if(bolt&&thunderPage){
    thunder.page(expanded,lastGear);vehicleRail.mode(expanded);vehicle.update();return;
   }
   // The Mist dashboard is drawn in place. Avoid rebuilding the hidden gauge,
   // resetting vehicle data or querying media sessions on a layout-only toggle.
   if(useMist&&mistPage&&home&&previous==0&&mist.expanded()!=expanded){
    mist.page(0,expanded);
    return;
   }
   if(useMist&&mist==null)mist=new MistHome(this,vehicleRail,header.mistBattery);
   if(!useMist||!mistPage)stage.removeAllViews();
   if(mist!=null)mist.content.removeAllViews();
   LinearLayout row=useMist?mist.content:wings&&!home?wing.content:stage;
   if(mistPage!=useMist||thunderPage!=bolt||wingPage!=wings){
    wingPage=wings;
    thunderPage=bolt;
    mistPage=useMist;
    head.setVisibility(useMist||bolt||wings?View.GONE:View.VISIBLE);bar.setVisibility(useMist||bolt||wings?View.GONE:View.VISIBLE);
    int gap=useMist||bolt||wings?0:dp(4);
    LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)stage.getLayoutParams();
    lp.setMargins(gap,gap,gap,gap);stage.setLayoutParams(lp);root.requestApplyInsets();
   }
   if((previous==0)!=home)root.requestApplyInsets();
   if(useMist){
    mist.gear(lastGear);mist.page(i,expanded);
    if(mist.getParent()==null)stage.addView(mist,new LinearLayout.LayoutParams(-1,-1));
   }
   if(gauges.getParent()==doomTop){
    doomTop.removeAllViews();doomBottom.removeAllViews();
    left.addView(gauges,0,gaugeParams);left.addView(vehicleRail,1,telemetry);
    orientShortcuts(destinationsHome,false);
   }
   header.layout(home,expanded);
   vehicleRail.mode(expanded);
   int railHeight=dp(tightHome?43:expanded&&ThemeCluster.supports(skins.colors.id)?50:expanded?56:52);
   if(railHeight!=telemetry.height){telemetry.height=railHeight;vehicleRail.setLayoutParams(telemetry);}
   vehicleRail.setVisibility(home?View.VISIBLE:View.GONE);
   if(home||wings)vehicle.update();
   LinearLayout.LayoutParams navParams=(LinearLayout.LayoutParams)bar.getLayoutParams();
   int navHeight=dp(ShellPolicy.dock(windowHeight,home));
   if(navHeight!=navParams.height){navParams.height=navHeight;bar.setLayoutParams(navParams);}
   sound.dashboard(home&&!expanded,tightHome);
   gauges.enlarge(home);gauges.expanded(expanded);
   if(!useMist)motion.select(i,wings?wing:bolt?thunder:bar);
   if(!useMist||tabs[0].palette==null)selectTabs();
   boolean stacked=home&&stack&&!useMist&&!bolt&&!wings&&!expanded;
   stage.setOrientation(stacked?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
   if(wings){
    stage.addView(wing,new LinearLayout.LayoutParams(-1,-1));
    wing.page(expanded,embedded);
   }
   switch(i){
    case 0:
     sound.layout();rail.removeAllViews();
     if(wings)break;
     if(useMist){mist.refresh();break;}
     if(bolt){
      stage.addView(thunder,new LinearLayout.LayoutParams(-1,-1));
      thunder.page(expanded,lastGear);break;
     }
     if(expanded){
      add(row,left,1,0);
     }else if(stacked){
      // A tall split has room below the dial instead of beside it.
      add(row,left,1.15f,0);add(row,rail,1,0);
      rail.addView(music,new LinearLayout.LayoutParams(-1,0,1));
      rail.addView(destinationsHome,new LinearLayout.LayoutParams(-1,dp(50)));
     }else if(skins.colors.id==Palette.DOOM){
      left.removeView(gauges);left.removeView(vehicleRail);
      orientShortcuts(destinationsHome,true);
      LinearLayout.LayoutParams dial=new LinearLayout.LayoutParams(0,-1,7.9f);
      dial.rightMargin=dp(7);
      doomTop.addView(gauges,dial);
      doomTop.addView(destinationsHome,new LinearLayout.LayoutParams(0,-1,1));
      LinearLayout.LayoutParams data=new LinearLayout.LayoutParams(0,-1,1.03f);
      data.rightMargin=dp(7);
      doomBottom.addView(vehicleRail,data);
      doomBottom.addView(music,new LinearLayout.LayoutParams(0,-1,1));
      row.addView(doomHome,new LinearLayout.LayoutParams(-1,-1));
     }else{
      int available=root.getWidth()-root.getPaddingLeft()-root.getPaddingRight();
      int target=ShellPolicy.railWidth(available>0?Math.round(available/getResources().getDisplayMetrics().density):windowWidth);
      add(row,left,1,0);add(row,rail,0,target);
      rail.addView(music,new LinearLayout.LayoutParams(-1,0,1));
      LinearLayout.LayoutParams shortcuts=new LinearLayout.LayoutParams(-1,dp(tightHome?44:50));
      shortcuts.topMargin=dp(7);rail.addView(destinationsHome,shortcuts);
     }
     break;
    case 1:
     if(embedded){
      add(row,roadMap.page,1.68f,0);
      if(!compact&&!wings){sound.layout();add(row,music,1,0);}
      if(dashboardActive())roadMap.activate();
     }else{
      navPage.enter();add(row,navPage,1,0);
     }break;
    case 2:
     sound.layout();add(row,sound.full(),1,0);break;
    case 4:add(row,apps.root,1,0);apps.show();break;
    case 5:add(row,settings.view(),1,0);break;
    case 12:add(row,vehicle.view(),1,0);break;
    case 10:add(row,skins.gallery(),1,0);break;
   }
   long now=SystemClock.uptimeMillis();
   boolean animate=ShellPolicy.animatePage(previous,i,now-lastPage,embedded)&&PressFeedback.enabled(row);
   motion.page(row,previous,i,animate||home&&!useMist&&previous!=i&&now-lastPage>=120&&PressFeedback.enabled(row));
   lastPage=now;
  };
  switcher=i->motion.switchPage(i,showPage,homeExpanded);
  int first=state==null?0:state.getInt("page",0);
  if(!ShellPolicy.page(first)||isInMultiWindowMode()&&first==1)first=0;
  styleDashboard();
  if(state==null&&musicReturn(getIntent()))go(2);
  else if(state==null)showHome();else go(first);
  if(state==null)GeometryLink.offer(this,getIntent());
  if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,this::back);
 }
 private void orientShortcuts(LinearLayout group,boolean vertical){
  group.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
  for(int i=0;i<group.getChildCount();i++){
   LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(vertical?-1:0,vertical?0:-1,1);
   if(i>0){if(vertical)lp.topMargin=dp(6);else lp.leftMargin=dp(6);}
   group.getChildAt(i).setLayoutParams(lp);
  }
 }
 private long lastPage;
 private Tab[] tabs;
 private View pageContainer;
 private void enter(View v,boolean animate){
  v.animate().cancel();
  v.setAlpha(animate?.94f:1f);v.setTranslationY(animate?dp(2):0);
  if(animate)v.animate().alpha(1).translationY(0).setDuration(motion.ms(PressFeedback.PAGE))
      .setInterpolator(PressFeedback.EASE).start();
 }
 void refreshTabs(){
  if(mapBar!=null)mapBar.invalidate();
  if(mapHeader!=null){
   mapHeader.invalidate();
   LinearLayout header=(LinearLayout)mapHeader;
   for(int i=0;i<header.getChildCount();i++)header.getChildAt(i).invalidate();
  }
  selectTabs();
 }
 private void selectTabs(){
  if(tabs!=null)for(Tab tab:tabs)tab.select(screen==tab.dest||(screen==10||screen==12)&&tab.dest==5);
 }
 private final class Tab {
  final TextView view;
  final int dest;
  final boolean compact;
  final Drawable icon;
  Palette palette;
  ValueAnimator animation;
  float progress;
  Tab(TextView t,int index,boolean small){
   view=t;dest=index;compact=small;
   int size=dp(small?22:21);
   icon=new android.graphics.drawable.ScaleDrawable(Studio.icon(index,skins.colors.muted,size),Gravity.CENTER,.12f,.12f);
   icon.setLevel(8500);
   if(small){
    LayerDrawable layer=new LayerDrawable(new Drawable[]{icon});
    layer.setLayerGravity(0,Gravity.CENTER);layer.setLayerSize(0,size,size);
    t.setBackground(layer);
   }else{
    t.setCompoundDrawablesWithIntrinsicBounds(icon,null,null,null);t.setBackground(null);
   }
  }
  void render(float fraction){
   progress=fraction;
   int color=Palette.mix(palette.muted,palette.id==Palette.SPORT?palette.ink:palette.accent,fraction);
   view.setTextColor(color);icon.setTint(color);icon.setLevel(4000+Math.round(6000*fraction));
  }
  void finish(){
   if(animation!=null)animation.cancel();
   render(view.isSelected()?1f:0f);
  }
  void select(boolean active){
   boolean restyle=palette!=skins.colors;
   if(!restyle&&view.isSelected()==active)return;
   palette=skins.colors;
   view.setSelected(active);skins.font(view,active?1:0);
   if(restyle||!PressFeedback.enabled(view)){finish();return;}
   if(animation==null){
    animation=new ValueAnimator();
    animation.setInterpolator(PressFeedback.EASE);
    animation.addUpdateListener(v->render((float)v.getAnimatedValue()));
   }
   animation.cancel();animation.setDuration(motion.ms(PressFeedback.UP));animation.setFloatValues(progress,active?1f:0f);animation.start();
  }
 }
 boolean hasGuidance(){return guidePanel!=null&&(guidePanel.getDisplayedChild()==1||skins.showTrail&&points.size()>1);}
 void styleDashboard(){
  gauges.style();track.invalidate();navPage.style();
  sound.style();
 }
 void surface(View v,int bg,int border,int radius){skins.background(v,bg,border,radius);}
 void groupLabel(TextView t,int clusterWidth){
  t.addOnLayoutChangeListener((v,l,top,r,b,ol,ot,orr,ob)->{
   int side=Math.max(dp(2),(r-l-dp(clusterWidth))/2);
   if(t.getPaddingLeft()!=side)t.setPadding(side,0,side,0);
  });
 }
 TextView badge(String text,int glyph,int color,int scale){
  TextView t=label(text,scale,color);t.setPadding(dp(8),0,dp(6),0);skins.icon(t,glyph,glyph==9?MINT:color,glyph==9?29:19);t.setCompoundDrawablePadding(dp(6));t.setFocusable(true);PressFeedback.attach(t);if(glyph!=9&&glyph!=10)groupLabel(t,glyph==6?117:glyph==7?46:glyph==8?65:151);return t;
 }
 TextClock clock(String format,int size,int color){
  TextClock t=new TextClock(this);
  t.setFormat12Hour(format);t.setFormat24Hour(format);
  t.setGravity(Gravity.CENTER);skins.text(t,color);
  // TextView singleLine alone measures against a horizontally scrolling surface.
  // Let auto-size see the real remaining width, including display cutouts.
  t.setSingleLine(true);t.setHorizontallyScrolling(false);
  t.setIncludeFontPadding(false);
  t.setAutoSizeTextTypeUniformWithConfiguration(9,size,1,android.util.TypedValue.COMPLEX_UNIT_SP);
  return t;
 }
 android.graphics.drawable.LayerDrawable centerIcon(int i,int color,int size,int bg){
  GradientDrawable base=new GradientDrawable();base.setColor(bg);base.setCornerRadius(dp(25));
  android.graphics.drawable.LayerDrawable layer=new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{base,Studio.icon(i,color,dp(size))});
  layer.setLayerGravity(1,Gravity.CENTER);layer.setLayerSize(1,dp(size),dp(size));return layer;
 }
 ImageView skip(boolean next){ImageView key=new ImageView(this);key.setImageDrawable(Studio.icon(next?12:11,WHITE,dp(25)));key.setScaleType(ImageView.ScaleType.CENTER);key.setContentDescription(next?"下一首":"上一首");PressFeedback.roundMedia(key,.44f);key.setOnClickListener(v->transport(next?87:88));return key;}
 BroadcastReceiver batteryMonitor;int screen;java.util.function.IntConsumer switcher;
 private int gridDestination=-1;
 void enterFromGrid(int destination,int map){
  if(roadMap.driving()||screen!=4)return;
  gridDestination=destination;
  if(destination==1)openMapPage(map);else go(destination);
 }
 private TopStrip header;
 void gearIndicator(DriveMode code){
  lastGear=code;gauges.gear(code);
  if(wingPage)wing.refresh();
  if(thunderPage)thunder.gear(code);
  if(mist!=null)mist.gear(code);
 }
 void go(int index){
  if(index!=1||screen!=1)transientMap=-1;
  switcher.accept(ShellPolicy.page(index)?index:0);
 }
 private boolean guidanceLayout,edgePreview;
 private int previousCutoutMode;
 private void guidanceInsets(boolean active){
  boolean preview=active&&!roadMap.driving();
  boolean guidance=active&&roadMap.driving();
  if(guidanceLayout==guidance&&edgePreview==preview)return;
  boolean changed=edgePreview!=preview;
  guidanceLayout=guidance;edgePreview=preview;
  for(View v:new View[]{pageContainer,roadMap.page}){
   int gap=active||(v==pageContainer&&(mistPage||wingPage))?0:dp(4);
   LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)v.getLayoutParams();
   if(lp!=null){lp.setMargins(gap,gap,gap,gap);v.setLayoutParams(lp);}
  }
  if(changed){
   if(Build.VERSION.SDK_INT>=28){
    WindowManager.LayoutParams attrs=getWindow().getAttributes();
    if(preview)previousCutoutMode=attrs.layoutInDisplayCutoutMode;
    int desired=preview?WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES:previousCutoutMode;
    if(attrs.layoutInDisplayCutoutMode!=desired){
     attrs.layoutInDisplayCutoutMode=desired;getWindow().setAttributes(attrs);
    }
   }
   roadMap.edgePreview(preview);
  }
  background.requestApplyInsets();
 }
 boolean fullMap;
 private View mapHeader,mapBar,mapMusic;
 void expandMap(boolean full){
  guidanceInsets(full);
  fullMap=full;
  int display=full?View.GONE:View.VISIBLE;
  mapHeader.setVisibility(mistPage||wingPage?View.GONE:display);mapBar.setVisibility(mistPage||wingPage?View.GONE:display);mapMusic.setVisibility(display);
  if(wingPage)wing.fullMap(full);
  if(mistPage)mist.fullMap(full);
  roadMap.layoutChanged(full);
 }
 void showHome(){
  if(roadMap.driving())return;
  desktop.close();connectors.close();gridDestination=-1;
  transientMap=-1;
  if(prefs.getBoolean("desktop.map",false)&&(RoadMap.EXTERNAL_ONLY||roadMap.enabled()))
   openMapPage(RoadMap.EXTERNAL_ONLY?-1:Directions.AMAP);
  else go(0);
 }
 private boolean musicReturn(Intent intent){
  return intent!=null&&ShellPolicy.musicReturn(intent.getAction(),
      (intent.getFlags()&Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)!=0,roadMap.driving());
 }
 @Override protected void onNewIntent(Intent intent){
  super.onNewIntent(intent);
  if(GeometryLink.offer(this,intent))return;
  if(musicReturn(intent)){
   if(screen!=2)go(2);
   return;
  }
  if(Intent.ACTION_MAIN.equals(intent.getAction())&&intent.hasCategory(Intent.CATEGORY_HOME)){
   setIntent(intent);showHome();
  }
 }
 int castDockTop(){
  if(wingPage)return pageContainer.getTop()+LightwingMotion.y(LightwingMotion.DOCK,wing.getHeight());
  if(thunderPage)return pageContainer.getTop()+thunder.getHeight()*620/720;
  return mapBar!=null&&mapBar.isShown()?mapBar.getTop():-1;
 }
 View castTarget(int focus){
  if(wingPage)return wing.focus(focus);
  if(CastMenu.homeTile(focus)!=null)return navItem(CastMenu.tabIndex(focus));
  if(thunderPage)return thunder.castTarget(focus);
  if(mistPage)return mist.castTarget(focus);
  return focus==3?vehicle.instrument():focus==0?gauges:tabs[focus].view;
 }
 @Override public boolean dispatchKeyEvent(KeyEvent event){
  if(settings!=null&&settings.cast.key(event))return true;
  return super.dispatchKeyEvent(event);
 }
 void backFromCastPage(){
  if(screen==12&&vehicle.castPage()==VehicleCenter.PROFILE){vehicle.openMetric(VehicleCenter.VEHICLES);return;}
  if(screen==10||screen==12){go(5);return;}
  if(screen==4&&apps.back())return;
  go(0);
 }
 private void back(){
  if(screen==12&&vehicle.castDetail()){vehicle.castDetail(false);return;}
  if(casting()&&CastKeys.focusPage(screen,vehicle.castPage())<0){backFromCastPage();return;}
  if(settings.cast.stopDesktop()){tell("已停止投屏");return;}
  if(roadMap.driving()){roadMap.confirmStop();return;}
  if(fullMap){expandMap(false);return;}
  if(screen==0&&prefs.getBoolean("dashboard.expanded",false)){
   prefs.edit().putBoolean("dashboard.expanded",false).apply();go(0);return;
  }
  if(screen==10||screen==12){go(5);return;}
  if(screen==gridDestination){gridDestination=-1;go(4);return;}
  if(screen==4&&apps.back())return;
  if(screen!=0)go(0);else if(!desktop.isHome())finish();
 }
 @Override public void onBackPressed(){back();}
 private Bitmap wingRecord;
 Bitmap vinyl(){
  if(skins.colors.id==Palette.MIST&&!skins.colors.photo&&mist!=null&&mist.sleeve()!=null)return mist.sleeve();
  if(skins.colors.id==Palette.WING&&!skins.colors.photo){
   if(wingRecord==null)wingRecord=LightwingArt.record();
   return wingRecord;
  }
  Bitmap b=Bitmap.createBitmap(400,400,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);Paint p=new Paint(1);p.setShader(new LinearGradient(0,0,400,400,skins.colors.accent,Palette.alpha(skins.colors.panel,255),Shader.TileMode.CLAMP));c.drawPaint(p);p.setShader(null);p.setColor(0xff111725);c.drawCircle(200,200,164,p);p.setStyle(Paint.Style.STROKE);p.setColor(0xff3e5052);p.setStrokeWidth(2);for(int r=72;r<160;r+=9)c.drawCircle(200,200,r,p);p.setStyle(Paint.Style.FILL);p.setColor(skins.colors.accent);c.drawCircle(200,200,55,p);p.setColor(BG);c.drawCircle(200,200,12,p);return b;}
 RoadMap roadMap;int transientMap=-1;
 private NavPage navPage;
 Directions.Mode travelMode(){return Directions.Mode.saved(prefs.getString("navigation.mode",null));}
 TextView modeButton(){
  TextView button=button(travelMode().label,0x24ffc68a,MINT,v->chooseTravelMode());
  button.setContentDescription("导航模式 · "+travelMode().title);
  return button;
 }
 void chooseTravelMode(){
  if(roadMap.driving()){tell("请先结束导航");return;}
  Directions.Mode[] modes=Directions.Mode.values();
  String[] names=new String[modes.length];
  for(int i=0;i<modes.length;i++)names[i]=modes[i].title;
  Directions.Mode current=roadMap.showing()?roadMap.mapMode():travelMode();
  new DriveDialog.Builder(this).setTitle("导航模式").setSingleChoiceItems(names,current.ordinal(),(d,i)->{
   Directions.Mode mode=modes[i];
   if(roadMap.driving()||mode==current&&mode==travelMode())return;
   prefs.edit().putString("navigation.mode",mode.name()).apply();
   refreshMap();
   if(RoadMap.EXTERNAL_ONLY&&screen==5)settings.refresh();
   roadMap.modeChanged(mode);
  }).setNegativeButton("取消",null).show();
 }
 void externalGuideHelp(){
  new DriveDialog.Builder(this).setTitle("外部导航")
   .setMessage("先选手机已安装的地图，再搜索目的地或使用回家、去公司。请在地图中确认路线和出行方式。\n\n完整地图和语音由地图应用提供。开启导航提示后，返回 AWAKEN 可查看兼容的转向通知。仪表显示 AWAKEN 页面，无法控制外部地图的缩放。")
   .setPositiveButton("选择地图",(d,i)->mapPref())
   .setNeutralButton("导航提示",(d,i)->guidanceDialog()).setNegativeButton("关闭",null).show();
 }
 void confirmMapMode(){tell("请在外部地图确认目的地并选择"+travelMode().title+"模式");}

 boolean installed(String pkg){return getPackageManager().getLaunchIntentForPackage(pkg)!=null;}
 int mapIndex(){
  int value=prefs.getInt("map",-1);
  if(value>=0&&value<Directions.NAMES.length)return value;
  for(int i=1;i<Directions.PACKAGES.length;i++)if(installed(Directions.PACKAGES[i]))return i;
  return 0;
 }
 int activeMap(){return transientMap<0?mapIndex():transientMap;}
 boolean useEmbeddedMap(){
  return roadMap.enabled()&&(transientMap<0||transientMap==Directions.AMAP);
 }
 void openMapPage(int provider){
  if(roadMap.driving()){tell("请先结束导航");return;}
  transientMap=provider;
  switcher.accept(1);
 }
 void refreshMap(){
  int i=activeMap();
  navPage.provider(i!=0&&!installed(Directions.PACKAGES[i])?"地图不可用":Directions.NAMES[i]);
 }
 void mapPref(){
  ArrayList<Integer> indexes=new ArrayList<>();ArrayList<String> names=new ArrayList<>();
  for(int i=0;i<Directions.PACKAGES.length;i++)if(i==0||installed(Directions.PACKAGES[i])){
   indexes.add(i);names.add(Directions.NAMES[i]);
  }
  new DriveDialog.Builder(this).setTitle("导航应用 · 已安装").setSingleChoiceItems(names.toArray(new String[0]),indexes.indexOf(mapIndex()),(d,j)->{
   int choice=indexes.get(j);prefs.edit().putInt("map",choice).apply();d.dismiss();
   if(screen==1)openMapPage(choice);else refreshMap();
   if(RoadMap.EXTERNAL_ONLY&&screen==5)settings.refresh();
  }).setNegativeButton("取消",null).show();
 }
 void chooseMapMode(){openMapPage(-1);}
 void launchMap(int provider,String uri){launchMap(provider,uri,null);}
 boolean tryLaunchMap(int provider,String uri){
  Intent intent=new Intent(Intent.ACTION_VIEW,Uri.parse(uri));
  if(provider!=0)intent.setPackage(Directions.PACKAGES[provider]);
  try{startActivity(intent);return true;}catch(ActivityNotFoundException|SecurityException ex){return false;}
 }
 void launchMap(int provider,String uri,String alternate){
  if(!tryLaunchMap(provider,uri)){
   if(alternate!=null){
    new DriveDialog.Builder(this).setTitle("当前地图不支持该操作").setMessage("是否在同一个地图应用内改为普通搜索？")
     .setPositiveButton("搜索",(d,i)->launchMap(provider,alternate)).setNegativeButton("取消",null).show();
    return;
   }
   new DriveDialog.Builder(this).setTitle("地图无法处理这次请求").setMessage("请选择其他导航应用后重试。不会自动向其他应用发送目的地。").setPositiveButton("选择地图",(d,i)->mapPref()).setNegativeButton("取消",null).show();
  }
 }
 void nearby(String q){if(useEmbeddedMap()){go(1);roadMap.search(q,true);return;}int provider=activeMap();launchMap(provider,Directions.search(provider,q,true),provider==Directions.AMAP?Directions.search(provider,q,false):null);}
 Location freshFix(){return hub.latest(true);}
 void visit(String key){visit(key,false);}
 void visit(String key,boolean autoPlan){
  Directions.Mode mode=travelMode();
  int n=activeMap();String pin=prefs.getString("coord."+key,null);
  if(pin!=null){
   try{
    String[] parts=pin.split(",");if(parts.length!=2)throw new IllegalArgumentException();
    if(useEmbeddedMap()){if(screen!=1)go(1);roadMap.saved(Double.parseDouble(parts[0]),Double.parseDouble(parts[1]),key,autoPlan);return;}
    Location fix=freshFix();double[] start=n==Directions.BAIDU&&fix!=null?new double[]{fix.getLatitude(),fix.getLongitude()}:null;
    String request=Directions.route(n,Double.parseDouble(parts[0]),Double.parseDouble(parts[1]),key,start,mode);
    if(mode.manualPoint(n,start!=null))confirmMapMode();
    launchMap(n,request);
   }catch(IllegalArgumentException ex){tell("位置无效，请重新设置");search(key);}return;
  }
  String address=prefs.getString(key,"").trim();if(address.isEmpty()){search(key);return;}
  if(useEmbeddedMap()){if(screen!=1)go(1);roadMap.search(address,false,autoPlan);return;}
  if(mode.manualAddress(n))confirmMapMode();
  launchMap(n,Directions.address(n,address,mode),n==Directions.AMAP&&mode==Directions.Mode.CAR?Directions.search(n,address,false):null);
 }
 void saveHere(String key){
  Location fix=freshFix();if(fix==null){tell("请先开启精确定位，在 GPS 信号良好时重试");return;}
  String point=Directions.point(fix.getLatitude(),fix.getLongitude());
  new DriveDialog.Builder(this).setTitle("把当前位置设为「"+key+"」？").setMessage("GPS 精度约 "+Math.round(fix.getAccuracy())+" 米。坐标仅保存在本机，点击「"+key+"」时交给所选地图，替换原地址。请在停车后确认。").setPositiveButton("保存位置",(d,i)->{
   prefs.edit().remove(key).putString("coord."+key,point).apply();tell("已保存："+key);
  }).setNegativeButton("取消",null).show();
 }
 void search(String key){if(key==null&&useEmbeddedMap()){if(screen!=1)go(1);roadMap.ask();return;}searchFor(key,activeMap());}
 void searchFor(String key,int provider){
  EditText field=new EditText(this);skins.font(field,0);field.setHint("输入地点或完整地址");field.setSingleLine();
  DriveDialog.Builder dialog=new DriveDialog.Builder(this).setView(field).setNegativeButton("取消",null);
  if(key==null){
   if(provider==Directions.AMAP&&!settings.cast.active()&&settings.web.configured()){
    field.setSaveEnabled(false);
    dialog.setNeutralButton("Web 查地址",(d,i)->settings.web.ask(field.getText().toString().trim()));
   }
   dialog.setTitle(Directions.NAMES[provider]+" · 搜索目的地").setPositiveButton("在地图中搜索",(d,i)->{
    String q=field.getText().toString().trim();if(!q.isEmpty()){confirmMapMode();launchMap(provider,Directions.search(provider,q,false));}
   });
  }else{
   boolean pinned=prefs.contains("coord."+key);field.setText(prefs.getString(key,""));
   dialog.setTitle("设置："+key).setMessage(pinned?"已保存 GPS 位置。输入地址可替换，留空保存可删除。":"文字地址交给地图选点；也可用 GPS 保存此处。留空保存可删除。")
    .setNeutralButton("用当前位置",(d,i)->saveHere(key)).setPositiveButton("保存地址",(d,i)->{
     String q=field.getText().toString().trim();
     if(q.isEmpty()){
      if(pinned||prefs.contains(key))new DriveDialog.Builder(this).setMessage("删除「"+key+"」的已存位置？").setNegativeButton("取消",null).setPositiveButton("删除",(a,b)->prefs.edit().remove(key).remove("coord."+key).apply()).show();
     }else{prefs.edit().remove("coord."+key).putString(key,q).apply();tell("已保存："+key);}
    });
  }
  dialog.show();
 }
 public static class Listener extends android.service.notification.NotificationListenerService {
  @Override public void onListenerConnected(){Guidance.connected(this);}
  @Override public void onListenerDisconnected(){Guidance.disconnected(this);MessageBanner.disconnected();}
  @Override public void onDestroy(){Guidance.disconnected(this);MessageBanner.disconnected();super.onDestroy();}
  @Override public void onNotificationPosted(android.service.notification.StatusBarNotification item){Guidance.posted(item);MessageBanner.posted(item);}
  @Override public void onNotificationRemoved(android.service.notification.StatusBarNotification item){Guidance.removed(item);MessageBanner.removed(item);}
 }
 TextView guideSource,guideHead,guideBody,compactHint;
 ViewFlipper guidePanel;
 boolean visible;
 // External video does not need the RoadDeck dashboard, GPS or BLE kept awake.
 boolean casting(){return settings!=null&&settings.cast.dashboard();}
 boolean dashboardActive(){return visible||casting();}
 final Set<MotionDialog> dialogs=new HashSet<>();
 void buildGuidance(ViewGroup dials){
  guidePanel=new ViewFlipper(this);
  track=new Trail();guidePanel.addView(track,new FrameLayout.LayoutParams(-1,-1));
  LinearLayout cue=box(false,0xf010232a,4);
  guideSource=label("",14,MINT);guideHead=label("",24,WHITE);guideBody=label("",16,SOFT);
  for(TextView t:new TextView[]{guideSource,guideHead,guideBody}){
   t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);t.setEllipsize(android.text.TextUtils.TruncateAt.END);
  }
  skins.font(guideHead,1);guideHead.setSingleLine(false);guideHead.setMaxLines(2);
  add(cue,guideSource,0,22);add(cue,guideHead,1,0);add(cue,guideBody,0,26);
  guidePanel.addView(cue,new FrameLayout.LayoutParams(-1,-1));dials.addView(guidePanel);
  compactHint=label("",18,WHITE);compactHint.setVisibility(View.GONE);paint(compactHint,0xf010232a,13);
 }
 @Override public void showGuide(Guidance.Hint item){
  boolean show=item!=null;
  guideSource.setText(show?item.source+" · 导航提示":"");
  guideHead.setText(show?item.head:"");guideBody.setText(show?item.body:"");
  guideBody.setVisibility(show&&!item.body.isEmpty()?View.VISIBLE:View.GONE);
  compactHint.setText(show?item.head:"");compactHint.setVisibility(show?View.VISIBLE:View.GONE);
  if(guidePanel.getDisplayedChild()!=(show?1:0)){
   guidePanel.setDisplayedChild(show?1:0);
   View cue=guidePanel.getChildAt(1);
   enter(cue,show&&PressFeedback.enabled(cue));
  }
  if(gauges!=null)gauges.changed();
  if(navPage!=null)navPage.updateGuide();
  if(wingPage)wing.refresh();
  if(thunderPage)thunder.invalidate();
  if(mistPage&&mist!=null)mist.refresh();
 }
 void syncGuide(){
  boolean opted=prefs.getBoolean("guideConsent",false);
  boolean enabled=opted && allowed();
  navPage.guidance(!opted?"关":enabled?"开":"待授权");
  Guidance.detach(this);showGuide(null);if(visible&&enabled)Guidance.attach(this);
 }
 void guidanceDialog(){
  boolean opted=prefs.getBoolean("guideConsent",false);
  DriveDialog.Builder prompt=new DriveDialog.Builder(this).setTitle("在驾驶舱显示导航提示")
   .setMessage("需要系统通知使用权，系统授权范围包含全部通知。此功能仅在AWAKEN可见时读取高德、百度或 Google 地图标为导航的通知标题和文字，不保存、不上传。没有兼容提示时显示轨迹。请以地图应用的实际指引为准。")
   .setNegativeButton("取消",null);
  if(opted)prompt.setNeutralButton("关闭提示",(d,i)->{prefs.edit().putBoolean("guideConsent",false).apply();syncGuide();});
  if(!opted||!allowed())prompt.setPositiveButton(allowed()?"开启提示":"同意并去授权",(d,i)->{
   prefs.edit().putBoolean("guideConsent",true).apply();syncGuide();
   if(!allowed())open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));else go(0);
  });else prompt.setPositiveButton("查看驾驶舱",(d,i)->go(0));
  prompt.show();
 }
 @Override public Object onRetainNonConfigurationInstance(){
  return settings==null?null:settings.cast.learning();
 }
 @Override protected void onSaveInstanceState(Bundle out){out.putInt("page",screen);super.onSaveInstanceState(out);}
 @Override public void onMultiWindowModeChanged(boolean multi,android.content.res.Configuration config){
  super.onMultiWindowModeChanged(multi,config);if(multi&&switcher!=null&&(screen==1))go(0);
 }
 TextView trip,play;Trail track;double meters;Location prev;ArrayList<Location> points=new ArrayList<>();
 void resetTrip(){new DriveDialog.Builder(this).setMessage("清空本次行程轨迹、里程和能耗？").setPositiveButton("清空",(d,i)->{prev=null;points.clear();meters=0;vehicle.resetEnergy();gauges.resetHistory();gauges.changed();trip.setText("本次行程   0.00 km");track.invalidate();}).setNegativeButton("取消",null).show();}
 void record(Location l){if(!l.hasAccuracy()||l.getAccuracy()>30)return;
  float segment=0;
  if(prev!=null){
   float delta=l.distanceTo(prev);
   double sec=(l.getElapsedRealtimeNanos()-prev.getElapsedRealtimeNanos())/1e9;
   if(sec<=0)return;
   if(sec<12&&delta<Math.max(5,l.getAccuracy()*.7))return;
   if(MotionGate.reasonableDistance(delta,sec,l.getSpeed())){meters+=delta;segment=delta;}
   else {prev=null;return;}
  }
  vehicle.assistant.point(l,segment);
  boolean before=hasGuidance();prev=l;points.add(l);if(points.size()<=2||before!=hasGuidance()){gauges.changed();}if(points.size()>600)points.remove(0);trip.setText(String.format(Locale.US,"本次行程   %.2f km",meters/1000));track.invalidate();}
 class Trail extends View implements CastPage.Trail {
  final Paint pen=new Paint(1);
  Trail(){super(Main.this);}
  void paintTrail(Canvas c,int w,int h){c.drawRoundRect(0,0,w,h,dp(19),dp(19),Studio.ink(skins.colors.tint(0xc410252e)));}
  protected void onDraw(Canvas c){route(c,getWidth(),getHeight(),dp(3),dp(5));}
  public void castRoute(Canvas c,int w,int h){route(c,w,h,4,6);}
  private void route(Canvas c,int w,int h,int stroke,int dot){
   if(!skins.showTrail||points.size()<2)return;
   paintTrail(c,w,h);pen.setColor(skins.colors.accent);
   double a=180,b=-180,u=180,v=-180;
   for(Location l:points){
    a=Math.min(a,l.getLatitude());b=Math.max(b,l.getLatitude());
    u=Math.min(u,l.getLongitude());v=Math.max(v,l.getLongitude());
   }
   double k=Math.cos(Math.toRadians(a)),scale=Math.min(w*.85/Math.max(.0001,(v-u)*k),h*.72/Math.max(.0001,b-a));
   float x=0,y=0;pen.setStrokeWidth(stroke);pen.setStrokeCap(Paint.Cap.ROUND);boolean first=true;
   for(Location l:points){
    float xx=(float)(w*.5+(l.getLongitude()-(u+v)/2)*k*scale),yy=(float)(h*.5-(l.getLatitude()-(a+b)/2)*scale);
    if(!first)c.drawLine(x,y,xx,yy,pen);
    first=false;x=xx;y=yy;
   }
   pen.setColor(WHITE);c.drawCircle(x,y,dot,pen);
  }
 }
 boolean allowed(){
  ComponentName listener=new ComponentName(this,Listener.class);
  try{
   if(Build.VERSION.SDK_INT>=27)return getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(listener);
   // Android 8.0 has no NotificationManager query. Match the exact service in either edition.
   String enabled=Settings.Secure.getString(getContentResolver(),"enabled_notification_listeners");
   if(enabled!=null)for(String entry:enabled.split(":"))
    if(listener.equals(ComponentName.unflattenFromString(entry)))return true;
  }catch(SecurityException denied){return false;}
  return false;
 }
 void connect(){if(allowed()){tell("播放控制已授权");return;}new DriveDialog.Builder(this).setTitle("显示正在播放的歌曲").setMessage("系统的通知使用权允许访问通知内容。音乐控制只查询媒体会话。导航提示须另行开启，开启后才处理地图的导航通知。授权可随时撤销，不影响地图使用。").setPositiveButton("前往设置",(d,i)->open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))).setNegativeButton("暂不",null).show();}
 protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(request==CastPanel.MIRROR_REQUEST){settings.cast.consent(result,data);return;}
  if(request==RideJournal.PICK){vehicle.imports.journal.result(result,data);return;}
  VehicleCloudPage.ImportTarget target=VehicleCloudPage.ImportTarget.fromRequest(request);
  if(target!=null){vehicle.imports.result(target,result,data);return;}
  if(request==VehicleCenter.SAVE_APT){vehicle.saveResult(result,data);return;}
  skins.result(request,result,data);
 }
 void transport(int key){sound.transport(key);}
 private final Runnable refresh=new Runnable(){
  public void run(){
   if(!dashboardActive())return;
   if(visible){weather.tick();Guidance.tick();}
   vehicle.checkRadio();gauges.sample();sound.update();vehicle.update();if(mistPage)mist.refresh();if(thunderPage)thunder.refresh();if(wingPage)wing.refresh();timer.postDelayed(this,1200);
  }
 };
 @Override protected void onStop(){
  visible=false;gestures.cancel();weather.pause();settings.car.stop();settings.web.stop();
  desktop.bluetoothVisibility(false);
  if(casting()){
   settings.cast.hidden();
   if(casting()){
    hub.systemOnly(true);
    vehicle.backgroundCast();
   }
  }else suspendDashboard();
  motion.finish();DeckMotion.clear(pageContainer);if(mist!=null)DeckMotion.clear(mist.content);
  for(Tab tab:tabs)tab.finish();
  for(MotionDialog dialog:new ArrayList<>(dialogs))dialog.finishMotion();
  Guidance.detach(this);showGuide(null);super.onStop();
 }
 void suspendDashboard(){
  messages.detach();
  roadMap.foreground(false);hub.suspend();
  vehicle.suspend();roadMap.stopForeground();
  timer.removeCallbacks(refresh);sound.detach();
 }
 @Override public void onTrimMemory(int level){
  super.onTrimMemory(level);
  if(!casting()&&level>=android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN){
   if(skins!=null){skins.evaClip.trim();skins.doomClip.trim();}
    if(mist!=null)mist.trim();
   if(sound!=null)sound.releaseHiddenArt();
   if(apps!=null&&screen!=4)apps.releaseHiddenGrid();
  }
 }
 @Override protected void onDestroy(){
  messages.detach();
  if(settings!=null){settings.web.stop();settings.car.destroy();settings.cast.stop();}
  for(MotionDialog dialog:new ArrayList<>(dialogs))dialog.dismiss();
  if(mist!=null)mist.release();
  apps.destroy();
  motion.finish();vehicle.destroy();desktop.close();connectors.close();gridDestination=-1;skins.close();hub.stopAll();roadMap.destroy();
  if(batteryMonitor!=null)unregisterReceiver(batteryMonitor);
  super.onDestroy();
 }
 void immersive(){getWindow().getDecorView().setSystemUiVisibility(isInMultiWindowMode()?0:5894);}
 public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);if(focused){immersive();if(screen==5&&settings!=null)settings.refresh();}}
 void tell(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
 void open(Intent i){try{if(i==null)throw new ActivityNotFoundException();startActivity(i);}catch(ActivityNotFoundException|SecurityException e){tell("没有可用的应用，请检查安装情况");}}
 void reset(String msg){hub.speedLabel(msg);}
 void fusedLocationDialog(){
  boolean enabled=prefs.getBoolean("location.amap",false);
  if(enabled){
   new DriveDialog.Builder(this).setTitle("关闭高德融合定位？")
    .setMessage("关闭后恢复系统 GPS / 网络定位。已保存的高德地图 Key 不受影响。")
    .setNegativeButton("取消",null)
    .setPositiveButton("关闭",(d,i)->{prefs.edit().putBoolean("location.amap",false).apply();settings.refresh();hub.reload();}).show();
   return;
  }
  if(!roadMap.enabled()){tell("请先启用高德内嵌地图");roadMap.configure();return;}
  new DriveDialog.Builder(this).setTitle("启用高德融合定位")
   .setMessage("在前台使用高德高精度融合定位，综合卫星、网络、传感器和 Wi‑Fi 信息改善定位与车速响应。高德返回的 GCJ-02 坐标仅用于本机地图、轨迹和车速；不会在后台持续定位。弱网或鉴权失败时会自动回退系统定位。")
   .setNeutralButton("隐私政策",(d,i)->open(new Intent(Intent.ACTION_VIEW,Uri.parse("https://lbs.amap.com/pages/privacy/"))))
   .setNegativeButton("暂不开启",null)
   .setPositiveButton("同意并开启",(d,i)->{
    prefs.edit().putBoolean("location.amap",true).apply();settings.refresh();
    if(checkSelfPermission(FINE)!=0||!prefs.getBoolean("gps",false))enable();
    else hub.reload();
   }).show();
 }
 void enable(){prefs.edit().putBoolean("gps",true).apply();if(checkSelfPermission(FINE)!=0){if(prefs.getBoolean("asked",false)&&!shouldShowRequestPermissionRationale(FINE)){open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));return;}prefs.edit().putBoolean("asked",true).apply();requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION,FINE},1);}else if(!hub.gps.isProviderEnabled("gps"))open(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));else startGps();}
 public void onRequestPermissionsResult(int r,String[] p,int[] g){
  super.onRequestPermissionsResult(r,p,g);
  if(isFinishing())return;
    if(r==Sound.NOTIFY_REQUEST){sound.notificationResult();return;}
  if(settings.car.permissionResult(r))return;
  if(r==VehicleCenter.REQUEST){vehicle.onPermission();return;}
  if(r==BluetoothPanel.PERMISSION){desktop.bluetoothPermission();return;}
  if(r==1&&visible)startGps();
 }
 void startGps(){hub.start();}
 void stopGps(){hub.stop();}
 @Override protected void onStart(){
  super.onStart();settings.cast.shown();
 }
 protected void onResume(){
  super.onResume();visible=true;settings.car.resume();hub.systemOnly(false);settings.refresh();vehicle.resume();startGps();roadMap.foreground(true);weather.resume();
  desktop.bluetoothVisibility(true);
  sound.discover();sound.startWatching();apps.invalidateIndex();if(screen==4)apps.show();
  sound.playerPageResumed();
  refreshMap();syncGuide();messages.sync();timer.removeCallbacks(refresh);timer.post(refresh);
  settings.cast.resumed();
 }
 @Override protected void onPause(){
  if(gestures!=null)gestures.cancel();
  if(settings!=null){settings.cast.pause();settings.car.pause();}
  // An overlay can take focus without hiding the dashboard. Keep a verified
  // controller in sync with the BMS until onStop, but pause trial connections.
  if(!casting()&&!vehicle.controller.bound())vehicle.controller.suspend();
  sound.cancelSelection();super.onPause();
 }
 public void onLocationChanged(Location l){hub.accept(l);}
 public void onProviderDisabled(String provider){hub.providerChanged(provider,false);}
 public void onProviderEnabled(String provider){hub.providerChanged(provider,true);}
 public void onStatusChanged(String provider,int state,Bundle extras){}
}
