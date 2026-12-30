package local.roaddeck;

/** Per-vehicle monotonic schedule. Manual refresh is independent of this gate. */
final class CloudRefresh {
    private long next;
    private int failures;
    void reset(){next=0;failures=0;}
    boolean due(long now){return now>=next;}
    void complete(long now,boolean ok,boolean charging,boolean auth){
        failures=ok?0:Math.min(4,failures+1);
        long minutes=ok?(charging?3:15):Math.min(30,5<<(failures-1));
        next=auth?Long.MAX_VALUE:now+minutes*60000L;
    }
}
