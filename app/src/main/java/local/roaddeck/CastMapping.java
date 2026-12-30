package local.roaddeck;

import java.util.function.ObjIntConsumer;
import java.util.function.ToIntFunction;

/** Stable action IDs per input source. CarLife codes never go through the desktop dispatcher. */
enum CastMapping {
    DECK("AWAKEN","cast.v2.",CastKeys.DEFAULTS,CastKeys.ACTIONS,null),
    PLUS("OPPO Car+","cast.carplus.v1.",
        new int[]{7,6,CarPlusControls.APP_SELECT,14,6,21,22,20,14,7,0,0,0,0,0},
        new String[]{"忽略","向上","向下","向左","向右","确认","返回","上一项","下一项","上一曲","下一曲","应用列表","应用 / 确认"},
        new int[]{0,23,24,21,22,20,14,7,6,15,16,CarPlusControls.APP_HOME,CarPlusControls.APP_SELECT}),
    XIAOMI("小米 CarWith","cast.carwith.v1.",PLUS),
    VIVO("vivo Jovi InCar","cast.jovi.v1.",PLUS),
    BAIDU("百度 CarLife+","cast.baidu.v1.",PLUS);

    final String name;
    final String[] labels;
    private final String prefix;
    private final int[] defaults,codes;
    CastMapping(String name,String prefix,CastMapping base){
        this(name,prefix,base.defaults,base.labels,base.codes);
    }
    CastMapping(String name,String prefix,int[] defaults,String[] labels,int[] codes){
        this.name=name;this.prefix=prefix;this.defaults=defaults;this.labels=labels;this.codes=codes;
    }
    int code(int choice){return codes==null?choice:codes[choice];}
    int index(int value){
        if(codes==null)return value>=0&&value<labels.length?value:-1;
        for(int i=0;i<codes.length;i++)if(codes[i]==value)return i;
        return -1;
    }
    int[] defaults(){return defaults.clone();}
    // Compare only the edited slot. Other edits made since the panel opened survive.
    int[] replace(int[] current,int slot,int expected,int action){
        if(current.length!=defaults.length||slot<0||slot>=current.length||
                current[slot]!=expected||index(action)<0)return null;
        int[] updated=current.clone();
        updated[slot]=action;
        return updated;
    }
    int[] read(ToIntFunction<String> get){
        int[] map=defaults();
        for(int i=0;i<map.length;i++){
            int value=get.applyAsInt(prefix+i);
            if(this==DECK&&value==-1&&i<=10)
                value=CastKeys.setting(i,get.applyAsInt("cast.v1."+i),true);
            if(index(value)>=0)map[i]=value;
        }
        return map;
    }
    void saveChanges(int[] original,int[] draft,ObjIntConsumer<String> write){
        for(int i=0;i<defaults.length;i++){
            if(draft[i]!=original[i]&&index(draft[i])>=0)write.accept(prefix+i,draft[i]);
        }
    }
}
