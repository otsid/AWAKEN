package local.roaddeck;

import java.util.Locale;
import java.text.Normalizer;

final class QueueMatch {
    static final String NET="com.netease.cloudmusic";
    static final int CATALOG=8;
    static String text(CharSequence value){
        if(value==null)return "";
        return Normalizer.normalize(value,Normalizer.Form.NFKC).trim().toLowerCase(Locale.ROOT)
            .replaceAll("[\\s\\p{Z}]+"," ");
    }
    static String key(CharSequence title,CharSequence sub){
        String name=text(title),artist=text(sub);
        int split=artist.indexOf(" - ");
        if(split>0)artist=artist.substring(0,split).trim();
        return name.isEmpty()||artist.isEmpty()?"":name+"\n"+artist;
    }
    static boolean usable(String id){
        return id!=null&&!id.trim().isEmpty()&&!id.equals("-1")&&!id.equals("0");
    }
    static int score(String requested,String other,String label,String candidate){
        boolean named=!label.isEmpty()&&label.equals(candidate);
        if(usable(requested)&&requested.equals(other)){
            if(!label.isEmpty()&&!candidate.isEmpty()&&!named)return 0;
            return 2;
        }
        if(usable(requested)&&usable(other)&&requested.matches("[0-9]+")&&other.matches("[0-9]+"))return 0;
        return named?1:0;
    }
    static int folder(CharSequence t){
        String name=text(t).replaceAll("[\\s·]","").replaceFirst("\\([0-9]+\\)$","");
        if(name.equals("我的音乐")||name.equals("我的")||name.equals("mymusic"))return 1;
        if(name.equals("我的歌单")||name.equals("我的播放列表")||name.equals("我创建的歌单"))return 2;
        if(name.equals("我喜欢的音乐")||name.equals("喜欢的音乐")||name.equals("我喜欢")||name.equals("likedsongs"))return 3;
        if(name.equals("当前播放")||name.equals("播放队列")||name.equals("当前播放列表"))return 4;
        return 0;
    }
    static final class Best {
        int index=-1,rank=0;
        void add(int i,int score){
            if(score>rank){rank=score;index=i;}
            else if(score>0&&score==rank)index=-1;
        }
    }
    private QueueMatch(){}
}
