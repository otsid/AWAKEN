package local.roaddeck;

/** Directory grid sizing, row labels and session-only folder reuse. */
final class DirectoryLayout {
    static String songNumber(int position,boolean browsable){
        if(browsable)return null;
        int number=position+1;
        return number<10?"0"+number:Integer.toString(number);
    }
    static int height(int pixels,int rows,int gap,int minCard,int minList,int maxList,boolean hero){
        int lines=hero?Math.max(1,rows):4;
        int space=Math.max(0,pixels-gap*(lines-1))/lines;
        return hero?Math.max(minCard,space):Math.max(minList,Math.min(maxList,space));
    }
    static boolean fresh(long now,long loaded){
        return loaded>=0&&now>=loaded&&now-loaded<60000L;
    }
    private DirectoryLayout(){}
}
