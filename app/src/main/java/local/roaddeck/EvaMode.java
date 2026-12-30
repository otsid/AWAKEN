package local.roaddeck;
final class EvaMode {
    static int shift(int v){return Math.max(20,Math.min(100,Math.round(v/5f)*5));}
    static boolean burst(int mode,boolean old,int speed,int threshold){
        if(mode==1)return false;
        if(mode==2)return true;
        return speed>=shift(threshold)-(old?5:0);
    }
    static int bars(float value){return Math.max(0,Math.min(22,Math.round(value*22f)));}
    private EvaMode(){}
}
