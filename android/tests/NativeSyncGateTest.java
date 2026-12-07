package br.com.financeiropro.app;
final class NativeSyncGateTest {
    public static void main(String[] args){
        NativeSyncGate gate=new NativeSyncGate();Object a=new Object(),b=new Object();
        long original=gate.enter(a);
        if(gate.beginBackground())throw new AssertionError("visible");
        gate.busy(a,true);gate.leave(a);
        if(gate.beginBackground())throw new AssertionError("foreground operation pending");
        gate.busy(a,false);
        if(!gate.beginBackground()||gate.beginBackground())throw new AssertionError("exclusive background");
        if(gate.enter(a)==original)throw new AssertionError("stale UI must reload");
        gate.endBackground();
        if(gate.beginBackground())throw new AssertionError("resumed");
        gate.enter(b);gate.remove(a);
        if(gate.beginBackground())throw new AssertionError("second activity");
        gate.remove(b);if(!gate.beginBackground())throw new AssertionError("idle");
        gate.endBackground();System.out.println("NativeSyncGateTest OK");
    }
}
