package br.com.financeiropro.app;
final class NativeUpdatePolicyTest {
    public static void main(String[] args){
        if(!NativeUpdatePolicy.due(1,0,false)||NativeUpdatePolicy.due(1800000,1,false)||!NativeUpdatePolicy.due(1800001,1,false)||NativeUpdatePolicy.due(300000,1,true)||!NativeUpdatePolicy.due(300001,1,true)||!NativeUpdatePolicy.due(10,20,false))throw new AssertionError("schedule");
        if(!NativeUpdatePolicy.shouldNotify(24,25,24,false,false)||NativeUpdatePolicy.shouldNotify(24,25,25,false,false)||!NativeUpdatePolicy.shouldNotify(24,25,25,true,false)||NativeUpdatePolicy.shouldNotify(24,25,25,true,true)||NativeUpdatePolicy.shouldNotify(25,25,24,true,false)||NativeUpdatePolicy.shouldNotify(24,25,26,true,false))throw new AssertionError("notification");
        System.out.println("NativeUpdatePolicyTest OK");
    }
}
