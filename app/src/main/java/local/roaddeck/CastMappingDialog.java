package local.roaddeck;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.EnumMap;
import static local.roaddeck.CastMapping.*;

/** Both drafts live only as long as this dialog. Changing tabs does not change the cast source. */
final class CastMappingDialog {
    private final Main a;
    private final SettingsStyle ui;
    private final EnumMap<CastMapping,int[]> original=new EnumMap<>(CastMapping.class);
    private final EnumMap<CastMapping,int[]> draft=new EnumMap<>(CastMapping.class);
    private final TextView[] cells=new TextView[CastKeys.DEFAULTS.length];
    private final TextView[] names=new TextView[5];
    private TextView learn,feedback,hint;
    private final TextView deck,plus,simulate,restore;
    private final java.util.List<CarHost> hosts;
    private CastMapping current=DECK;

    CastMappingDialog(Main host,Runnable test){
        a=host;ui=new SettingsStyle(a);
        for(CastMapping source:values()){
            int[] saved=source.read(key->a.prefs.getInt(key,-1));
            original.put(source,saved);draft.put(source,saved.clone());
        }
        deck=ui.action(DECK.name,false,()->select(DECK));
        hosts=new CarHostLauncher(a).detect();
        plus=ui.action(hosts.size()==1?hosts.get(0).title:"智能车联",false,this::pickHost);
        simulate=ui.action("模拟测试",false,()->{
            if(!java.util.Arrays.equals(original.get(DECK),draft.get(DECK))){
                a.tell("请先保存 AWAKEN 键位再测试");return;
            }
            test.run();
        });
        restore=ui.action("恢复默认",false,()->{
            draft.put(current,current.defaults());select(current);
        });
    }
    private void pickHost(){
        if(hosts.isEmpty()){a.tell(new CarHostLauncher(a).missing());return;}
        if(hosts.size()==1){select(hosts.get(0).mapping);return;}
        String[] names=new String[hosts.size()];
        for(int i=0;i<names.length;i++)names[i]=hosts.get(i).title;
        new DriveDialog.Builder(a).setTitle("选择车联键位").setItems(names,(d,i)->select(hosts.get(i).mapping))
            .setNegativeButton("取消",null).show();
    }
    private void tab(TextView view,boolean active){
        view.setSelected(active);view.setTextColor(active?ui.onAccent:ui.ink);
        ui.surface(view,active?ui.accent:ui.paper,active?0:ui.line,11);
    }
    private void select(CastMapping source){
        current=source;tab(deck,source==DECK);tab(plus,source!=DECK);
        if(hosts.size()>1)plus.setText((source==DECK?"智能车联":source.name)+"  ﹀");
        simulate.setVisibility(source==DECK?View.VISIBLE:View.GONE);
        hint.setText(source!=DECK?"默认 SET 打开列表或确认，上下选，BACK 返回。闲置 "+CarPlusControls.SELECTION_MS/1000+" 秒后 SET 重开列表":"保存后，下次投屏按输入源自动切换");
        if(desktopTest!=null)desktopTest.setVisibility(simulate.getVisibility());
        restore.setContentDescription("恢复 "+source.name+" 默认键位");
        for(int i=0;i<cells.length;i++)update(i);
    }
    private void update(int slot){
        int value=draft.get(current)[slot];
        TextView cell=cells[slot];
        String text=current.labels[current.index(value)];
        boolean changed=value!=original.get(current)[slot];
        cell.setText(value==0&&slot>=10?"关闭":text);
        cell.setContentDescription(current.name+" · "+CastKeys.title(slot)+" · "+cell.getText());
        cell.setTextColor(changed?ui.accent:value==0?ui.muted:ui.ink);
        ui.surface(cell,changed?ui.wash:ui.paper,changed?ui.accent:ui.line,10);
    }
    private void pick(int slot){
        CastMapping source=current;
        int[] choices=draft.get(source);
        new DriveDialog.Builder(a).setTitle(source.name+" · "+CastKeys.title(slot))
            .setSingleChoiceItems(source.labels,source.index(choices[slot]),(d,index)->{
                choices[slot]=source.code(index);update(slot);
            }).setNegativeButton("取消",null).show();
    }
    private LinearLayout row(LinearLayout parent,int height){
        LinearLayout line=new LinearLayout(a);
        parent.addView(line,new LinearLayout.LayoutParams(-1,a.dp(height)));
        return line;
    }
    private void column(LinearLayout line,TextView text,float weight){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,weight);
        int gap=a.dp(3);lp.setMargins(gap,gap,gap,gap);
        text.setGravity(Gravity.CENTER);line.addView(text,lp);
    }
    private TextView desktopTest;
    private void refreshBars(){
        CastPanel cast=a.settings.cast;
        BarKeys.Learn draft=cast.learning();
        boolean compact=a.getResources().getConfiguration().screenWidthDp<500;
        BarKeys codes=cast.physicalKeys();
        for(int i=0;i<5;i++)names[i].setText(CastKeys.BUTTONS[i]+(compact?"":"  "+codes.label(i)));
        learn.setText(draft==null?"车把学习":draft.size()==5?"确认学习结果":"学习中 "+draft.size()+"/5");
        feedback.setText("桌面实时反馈 · "+(a.prefs.getBoolean("cast.bar.feedback",false)?"开":"关"));
    }
    private void study(){
        CastPanel cast=a.settings.cast;
        if(!cast.canStudy())return;
        BarKeys.Learn draft=cast.learning();
        LinearLayout body=a.box(false,0,0);
        BarKeys saved=cast.physicalKeys();
        boolean complete=draft!=null&&draft.size()==5;
        int[] pulses={0};
        for(int i=0;i<5;i++){
            LinearLayout line=row(body,44);
            column(line,ui.label(CastKeys.BUTTONS[i],16,ui.ink,true),.7f);
            column(line,ui.label(draft==null?saved.label(i):draft.row(i),15,ui.ink,false),2);
            if(complete&&(draft.missing()&(1<<i))!=0){
                android.widget.CheckBox pulse=new android.widget.CheckBox(a);
                pulse.setText("单发");pulse.setTextColor(ui.ink);
                final int bit=1<<i;
                pulse.setOnCheckedChangeListener((v,on)->pulses[0]=on?pulses[0]|bit:pulses[0]&~bit);
                column(line,pulse,1);
            }else column(line,ui.label(draft==null?"当前键码":"",13,ui.muted,false),1);
        }
        String hint=complete?"请核对键码。仅当车把只发按下信号时勾选单发，该键按短按处理。保存后两套动作配置都保留。":
            "停车后用极核直连或几何面板投放 AWAKEN 桌面。跟随仪表依次短按五键，结束投屏后回这里确认。学习期间车把操作暂停，手机可停止投屏。";
        DriveDialog.Builder page=new DriveDialog.Builder(a).setTitle("车把学习").setMenuIcon(SettingsStyle.Icon.KEYS)
            .setMessage(hint).setView(body).setNegativeButton(draft==null?"取消":"返回",null);
        if(draft==null){
            page.setPositiveButton("开始学习",(d,i)->{
                cast.learn(new BarKeys.Learn(),null);refreshBars();a.tell("学习已开启，请投放 AWAKEN 桌面");
            }).setNeutralButton("恢复原厂码",(d,i)->new DriveDialog.Builder(a).setTitle("恢复原厂键码？")
                .setMessage("仅恢复车把识别，保留两套短按、长按和双击动作。").setNegativeButton("取消",null)
                .setPositiveButton("恢复",(q,j)->{cast.learn(null,new BarKeys());refreshBars();}).show());
        }else{
            page.setNeutralButton("放弃学习",(d,i)->{cast.learn(null,null);refreshBars();a.tell("已退出学习，保留原键码");});
            if(complete)page.setPositiveButton("确认保存",(d,i)->{
                cast.learn(null,draft.result(pulses[0]));refreshBars();a.tell("已保存车把键码，下次投屏生效");
            });
        }
        page.show();
    }
    void show(){
        LinearLayout body=a.box(false,0,0);
        LinearLayout tabs=row(body,48);
        column(tabs,deck,1);column(tabs,plus,1);
        LinearLayout tools=row(body,44);
        learn=ui.action("车把学习",false,this::study);
        feedback=ui.action("",false,()->{
            boolean next=!a.prefs.getBoolean("cast.bar.feedback",false);
            a.prefs.edit().putBoolean("cast.bar.feedback",next).apply();
            refreshBars();a.tell(next?"下次投放 AWAKEN 桌面时显示车把反馈":"已关闭车把反馈");
        });
        column(tools,learn,1);column(tools,feedback,1);
        LinearLayout header=row(body,32);
        column(header,ui.label("按键",13,ui.muted,false),.85f);
        for(String title:new String[]{"短按","长按 450 ms","双击 280 ms"})
            column(header,ui.label(title,13,ui.muted,false),1);
        int[] order=CastKeys.buttonOrder();
        for(int key=0;key<5;key++){
            LinearLayout line=row(body,52);
            names[key]=ui.label("",15,ui.ink,true);
            column(line,names[key],.85f);
            for(int gesture=0;gesture<3;gesture++){
                int slot=order[key*3+gesture];
                TextView cell=ui.action("",false,()->pick(slot));
                cells[slot]=cell;column(line,cell,1);
            }
        }
        LinearLayout foot=row(body,48);
        hint=ui.label("",14,ui.muted,false);
        column(foot,hint,2.6f);
        column(foot,simulate,1);
        refreshBars();select(current);
        DriveDialog dialog=new DriveDialog.Builder(a).setTitle("五键映射").setMenuIcon(SettingsStyle.Icon.KEYS)
            .setHeaderAction(restore).setView(body).setNegativeButton("取消",null)
            .setNeutralButton("桌面测试",null)
            .setPositiveButton("保存",(d,which)->{
                synchronized(DECK){
                    int[] saved=DECK.read(key->a.prefs.getInt(key,-1));
                    for(int i=0;i<saved.length;i++){
                        int old=original.get(DECK)[i],next=draft.get(DECK)[i];
                        if(old!=next&&old!=saved[i]&&next!=saved[i]){
                            a.tell("键位已在几何面板修改，请重新打开后再保存");return;
                        }
                    }
                    android.content.SharedPreferences.Editor edit=a.prefs.edit();
                    for(CastMapping source:values())
                        source.saveChanges(original.get(source),draft.get(source),edit::putInt);
                    edit.apply();
                }
                a.tell("键位已保存，下次投屏生效");
            }).show();
        desktopTest=dialog.getButton(android.content.DialogInterface.BUTTON_NEUTRAL);
        desktopTest.setOnClickListener(v->{
            if(!dialog.acceptsInput()||current!=DECK)return;
            for(CastMapping source:values())if(!java.util.Arrays.equals(original.get(source),draft.get(source))){
                a.tell("请先保存键位再测试");return;
            }
            dialog.dismiss();
            a.settings.cast.project();
        });
    }
}
