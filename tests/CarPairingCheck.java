package local.roaddeck;

public final class CarPairingCheck {
    public static void main(String[] args){
        for(int mask=0;mask<32;mask++){
            boolean pairing=(mask&1)!=0,direct=(mask&2)!=0,request=(mask&4)!=0;
            boolean network=(mask&8)!=0,address=(mask&16)!=0;
            CarPairing.Stage state=CarPairing.stage(pairing,direct,request,network,address);
            boolean ready=!pairing&&(direct||request&&network&&address);
            assert state.canStart(false,true)==ready;
            assert state.canStart(false,false)==ready;
            assert state.canStart(true,false)==ready;
            assert state.canStart(true,true)==(ready||!pairing&&!direct&&!request);
        }
        String peer="C2:12:34:56:78:AB",other="C2:12:34:56:78:AC";
        assert CarPairing.PREFER_DASHBOARD_OWNER==0;
        assert CarPairing.samePeer(peer,"c2:12:34:56:78:ab");
        assert !CarPairing.samePeer(peer,other)&&!CarPairing.samePeer(peer,null);
        assert peer.equals(CarPairing.reuseTarget(null,peer)); // Group predates this app session.
        assert peer.equals(CarPairing.reuseTarget(peer,null));
        assert peer.equals(CarPairing.reuseTarget("c2:12:34:56:78:ab",peer));
        assert CarPairing.reuseTarget(null,null)==null;
        assert CarPairing.reuseTarget(peer,other)==null;
        for(String invalid:new String[]{null,"","00:00:00:00:00:00","02:00:00:00:00:00",
                "01:12:34:56:78:AB","FF:FF:FF:FF:FF:FF","ZEEHO","78:AB"}){
            assert !CarPairing.usablePeer(invalid);
            assert !CarPairing.samePeer(invalid,invalid);
            assert CarPairing.reuseTarget(null,invalid)==null;
        }
        assert CarPairing.canRecheck(0)&&CarPairing.canRecheck(2);
        for(int reason:new int[]{1,3,4,99})assert !CarPairing.canRecheck(reason);
        assert CarPairing.recheckResult(0,false,false).contains("未返回");
        assert CarPairing.recheckResult(5,false,false).contains("复查 5 次");
        assert CarPairing.recheckResult(1,false,true).contains("保留原连接");
        assert CarPairing.recheckResult(3,true,false).contains("组主角色");
        assert peer.equals(CarPairing.retryTarget(peer,null));
        assert peer.equals(CarPairing.retryTarget(null,peer));
        assert peer.equals(CarPairing.retryTarget(other,peer));
        assert CarPairing.retryTarget(peer,"invalid")==null;
        assert CarPairing.retryTarget(null,null)==null;
        assert CarPairing.actionFailure(0).contains("内部错误");
        assert !CarPairing.actionFailure(0).contains("权限");
        assert CarPairing.actionFailure(1).contains("不支持");
        assert CarPairing.actionFailure(2).contains("忙");
        assert CarPairing.actionFailure(4).contains("权限");
        assert CarPairing.actionFailure(99).contains("(99)");
        assert CarPairing.negotiation(0).contains("取消");
        assert CarPairing.negotiation(2).contains("拒绝");
        assert CarPairing.timeout(false,false,false).startsWith("搜索超时");
        assert CarPairing.timeout(true,false,false).contains("未发送");
        assert CarPairing.timeout(true,true,false).contains("未响应");
        String timeout=CarPairing.timeout(true,true,true);
        assert timeout.contains("组网超时")&&timeout.contains("手机")&&timeout.contains("重新配对");
        for(int mask=0;mask<16;mask++){
            boolean ready=CarPairing.ready((mask&1)!=0,(mask&2)!=0,(mask&4)!=0,(mask&8)!=0);
            assert ready==(mask==3||mask==15);
        }
        System.out.println("Car link: 32 network states, manual selection, owner preference, existing peers, timeouts and membership checks passed");
    }
}
