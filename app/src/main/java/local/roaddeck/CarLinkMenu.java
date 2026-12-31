package local.roaddeck;

import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** Only the active step carries the accent. Choosing a tab never starts a connection. */
final class CarLinkMenu extends LinearLayout {
    private final Main a;
    private final SettingsStyle ui;
    private final LinearLayout tabs,manualActions;
    private final TextView automatic,manual,connect,project,connection,next,one,two;
    private boolean manualMode;
    private static final String NATIVE="cast.zeeho.native";
    private final TextView protocol,input,display,rate;
    private final LinearLayout outputRow;
    private static final String FULL="cast.direct.full",FAST="cast.direct.60";
    private static final String BALANCED="cast.direct.balanced";
    private boolean fullscreen,fast,balanced;
    private PxcWire.Mode mode;
    private Feed feed=Feed.DECK;
    enum Feed {
        DECK("AWAKEN 桌面"), MIRROR("手机镜像"), PLUS("智能车联"), PATTERN("动态测试图");
        final String label;
        Feed(String label){this.label=label;}
    }
    private Runnable onConflict;
    private CarPairing.Stage stage;
    private boolean wifi,remembered;

    CarLinkMenu(Main host,Runnable direct,Runnable hotspot,Runnable cast,Runnable other){
        super(host);a=host;ui=new SettingsStyle(a);
        boolean stacked=getResources().getConfiguration().screenWidthDp<500;
        boolean compact=!stacked&&getResources().getConfiguration().screenHeightDp<404;
        setOrientation(stacked?VERTICAL:HORIZONTAL);
        int space=a.dp(stacked?8:18);
        int vertical=a.dp(compact?3:6);
        setPadding(0,vertical,0,vertical);
        LinearLayout left=column(),right=column();
        addView(left,stacked?new LayoutParams(-1,-2):new LayoutParams(0,-2,1));
        View rule=new View(a);rule.setBackgroundColor(ui.line);
        int hair=Math.max(1,a.dp(1)/2);
        LayoutParams lp=stacked?new LayoutParams(-1,hair):new LayoutParams(hair,-1);
        if(stacked)lp.setMargins(0,space,0,space);else lp.setMargins(space,0,space,0);
        addView(rule,lp);
        addView(right,stacked?new LayoutParams(-1,-2):new LayoutParams(0,-2,1));

        one=heading(left,"1","连接车机 Wi-Fi");
        two=heading(right,"2","投屏到仪表");
        tabs=new LinearLayout(a);tabs.setPadding(a.dp(3),a.dp(3),a.dp(3),a.dp(3));
        ui.surface(tabs,ui.panel,ui.line,11);
        automatic=button("自动连接",()->select(false));
        manual=button("手动连接",()->select(true));
        tabs.addView(automatic,new LayoutParams(0,-1,1));
        tabs.addView(manual,new LayoutParams(0,-1,1));
        left.addView(tabs,slot(44,10));
        connection=label("",15);left.addView(connection,slot(44,10));
        connect=button("",hotspot);left.addView(connect,slot(48,12));
        manualActions=new LinearLayout(a);
        TextView p2p=button("Wi-Fi 直连",direct),options=button("其他方式",other);
        paint(p2p,true);paint(options,false);
        manualActions.addView(p2p,new LayoutParams(0,-1,1));
        LayoutParams rest=new LayoutParams(0,-1,1);rest.leftMargin=a.dp(8);
        manualActions.addView(options,rest);left.addView(manualActions,slot(48,12));
        mode=a.prefs.getBoolean(NATIVE,false)?PxcWire.Mode.ZEEHO:PxcWire.Mode.ANDROID;
        protocol=button("",this::chooseProtocol);
        input=button("",this::chooseFeed);
        paint(protocol,false);paint(input,false);
        int row=compact?36:44,gap=compact?4:6;
        right.addView(protocol,slot(row,gap));right.addView(input,slot(row,gap));
        fullscreen=a.prefs.getBoolean(FULL,true);fast=a.prefs.getBoolean(FAST,true);balanced=a.prefs.getBoolean(BALANCED,false);
        outputRow=new LinearLayout(a);
        display=button("",()->chooseOutput(true));rate=button("",()->chooseOutput(false));
        paint(display,false);paint(rate,false);
        outputRow.addView(display,new LayoutParams(0,-1,1.12f));
        LayoutParams otherHalf=new LayoutParams(0,-1,1);otherHalf.leftMargin=a.dp(6);
        outputRow.addView(rate,otherHalf);right.addView(outputRow,slot(row,gap));
        refreshChoices();
        // In landscape, keep the network hint under step 1 so the entire
        // projection button fits above the footer on 360 dp tall displays.
        next=label("",14);(stacked?right:left).addView(next,slot(32,6));
        project=button("",cast);right.addView(project,slot(compact?42:48,gap));
    }
    private CarHost host;
    CarHost host(){return host;}
    Feed feed(){return feed;}
    PxcWire.Mode mode(){return mode;}
    private boolean adjustable(){return feed==Feed.DECK||feed==Feed.PLUS||feed==Feed.PATTERN;}
    private boolean nativeMode(){return mode==PxcWire.Mode.ZEEHO;}
    private boolean priority(){return fast&&(!nativeMode()||!balanced);}
    PxcWire.Output output(){
        return adjustable()?new PxcWire.Output(fullscreen,fast?60:30,priority()):PxcWire.Output.UNCHANGED;
    }
    private void chooseOutput(boolean screen){
        CharSequence[] options=screen?new String[]{"全屏 · 优先 1024×600","原始比例 · 按仪表分配区域"}:
            nativeMode()?new String[]{"60 帧优先","30 FPS · 降低负载","自适应 · 最高 60 FPS"}:
            new String[]{"60 帧优先","30 FPS · 降低负载"};
        new DriveDialog.Builder(a).setTitle(screen?"输出模式":"帧率上限")
            .setMessage(screen?"全屏优先请求 1024×600。仪表限高时，桌面自动重排，智能车联等比显示，边缘可能留黑。":
                "以仪表协商和拉帧为准。60 帧优先保留协商帧率上限，实际速度取决于画面更新、编码和网络。"+
                (nativeMode()?"自适应会按负载降低帧率和码率。":""))
            .setSingleChoiceItems(options,screen?(fullscreen?0:1):!fast?1:priority()?0:2,(d,i)->{
                if(screen){
                    fullscreen=i==0;
                    a.prefs.edit().putBoolean(FULL,fullscreen).apply();
                }else{
                    fast=i!=1;balanced=i==2;
                    a.prefs.edit().putBoolean(FAST,fast).putBoolean(BALANCED,balanced).apply();
                }
                refreshChoices();
            }).setNegativeButton("取消",null).show();
    }
    private void refreshChoices(){
        outputRow.setVisibility(adjustable()?VISIBLE:GONE);
        display.setText((fullscreen?"全屏":"原始比例")+"  ﹀");
        String choice=!fast?"30 FPS":priority()?"60 帧优先":"自适应";
        rate.setText(choice+"  ﹀");
        display.setContentDescription("输出模式 · "+(fullscreen?"全屏":"原始比例"));
        rate.setContentDescription("帧率上限 · "+choice);
        protocol.setText("协议 · "+mode.label+"  ﹀");
        input.setText("画面 · "+(host==null?feed.label:host.title)+"  ﹀");
    }
    private void chooseProtocol(){
        new DriveDialog.Builder(a).setTitle("选择互联协议")
            .setItems(new String[]{"Android 互联\n原有模式 · 9 字节应答","极核原生互联\nAE5 / AE5i Pro · 自动协商"},(d,i)->{
                mode=i==0?PxcWire.Mode.ANDROID:PxcWire.Mode.ZEEHO;
                a.prefs.edit().putBoolean(NATIVE,i==1).apply();
                refreshChoices();
            }).setNegativeButton("取消",null).show();
    }
    private void chooseFeed(){
        CarHostLauncher launcher=new CarHostLauncher(a);
        java.util.List<CarHost> found=launcher.detect();
        new DriveDialog.Builder(a).setTitle("选择投屏画面")
            .setItems(new String[]{"AWAKEN 桌面\n支持仪表五键","手机镜像\n需要系统授权 · 只传画面",
                "智能车联\n"+CarHost.summary(found),"动态测试图\n彩条与帧计数 · 不采集屏幕"},(d,i)->{
                Feed selected=Feed.values()[i];
                if(selected!=Feed.PLUS){host=null;feed=selected;refreshChoices();return;}
                if(found.isEmpty()){a.tell(launcher.missing());return;}
                if(found.size()==1){chooseHost(found.get(0));return;}
                String[] names=new String[found.size()];
                for(int j=0;j<names.length;j++)names[j]=found.get(j).title;
                new DriveDialog.Builder(a).setTitle("选择智能车联").setItems(names,(dialog,index)->chooseHost(found.get(index)))
                    .setNegativeButton("取消",null).show();
            }).setNegativeButton("取消",null).show();
    }
    private void chooseHost(CarHost value){
        CarHostLauncher launcher=new CarHostLauncher(a);
        if(!launcher.available(value)){a.tell(launcher.missing());return;}
        host=value;feed=Feed.PLUS;refreshChoices();
    }
    private LayoutParams slot(int height,int top){
        LayoutParams lp=new LayoutParams(-1,a.dp(height));lp.topMargin=a.dp(top);return lp;
    }
    private LinearLayout column(){
        LinearLayout column=new LinearLayout(a);column.setOrientation(VERTICAL);return column;
    }
    private TextView label(String text,int size){
        TextView t=ui.label(text,size,ui.muted,false);t.setGravity(Gravity.CENTER);return t;
    }
    private TextView button(String text,Runnable task){
        TextView t=label(text,16);ui.clickable(t,task);t.setFilterTouchesWhenObscured(true);return t;
    }
    private TextView heading(LinearLayout column,String index,String title){
        LinearLayout row=new LinearLayout(a);row.setGravity(Gravity.CENTER_VERTICAL);
        TextView number=label(index,15);int size=a.dp(26);
        row.addView(number,new LayoutParams(size,size));
        TextView text=ui.label(title,18,ui.ink,true);text.setPadding(a.dp(10),0,0,0);
        row.addView(text,new LayoutParams(0,-1,1));
        column.addView(row,slot(32,0));return number;
    }
    View records(Runnable open){
        TextView records=button("投屏记录",open);
        records.setTextColor(ui.accent);
        return records;
    }
    private void paint(TextView t,boolean primary){
        ui.surface(t,primary?ui.accent:ui.paper,primary?0:ui.line,12);
        t.setTextColor(primary?ui.onAccent:ui.ink);
    }
    private void tab(TextView t,boolean selected){
        t.setSelected(selected);t.setTextColor(selected?ui.ink:ui.muted);
        ui.surface(t,selected?ui.line:0,0,9);
    }
    private void select(boolean value){
        if(manualMode==value)return;
        manualMode=value;render();
    }
    void update(CarPairing.Stage value,boolean hasWifi,boolean saved){
        if(stage==value&&wifi==hasWifi&&remembered==saved)return;
        stage=value;wifi=hasWifi;remembered=saved;render();
    }
    void portWarning(Runnable action){
        if((action==null)==(onConflict==null))return;
        onConflict=action;
        next.setOnClickListener(action==null?null:v->action.run());
        PressFeedback.attach(next,action!=null);
        next.setClickable(action!=null);next.setFocusable(action!=null);
        next.setFilterTouchesWhenObscured(true);
        next.setTextColor(action==null?ui.muted:ui.accent);
        render();
    }
    private void render(){
        boolean idle=stage==CarPairing.Stage.IDLE;
        boolean ready=stage.canStart(manualMode,wifi);
        boolean manualIdle=idle&&manualMode;
        tab(automatic,!manualMode);tab(manual,manualMode);
        tabs.setVisibility(idle?VISIBLE:GONE);
        connection.setVisibility(idle?GONE:VISIBLE);
        manualActions.setVisibility(manualIdle?VISIBLE:GONE);
        connect.setVisibility(manualIdle?GONE:VISIBLE);
        connect.setText(idle?(remembered?"连接已存热点":"立即连接"):stage.action);
        connection.setText(stage.status);
        paint(connect,idle);
        next.setText(onConflict!=null?"投屏端口被占用 · 点此处理":ready?(idle?"确认已连本车热点后继续":"请核对本车仪表后投屏"):
                (idle?"请先连接车机 Wi-Fi":"正在等待连接完成"));
        project.setText(ready&&idle?"使用当前 Wi-Fi":"开始投屏");
        project.setEnabled(ready);project.setAlpha(ready?1f:.42f);paint(project,ready&&!idle);
        one.setTextColor(ready&&!idle?ui.muted:ui.accent);
        two.setTextColor(ready?ui.accent:ui.muted);
        ui.surface(one,ready&&!idle?ui.panel:ui.wash,0,13);
        ui.surface(two,ready?ui.wash:ui.panel,0,13);
    }
}
