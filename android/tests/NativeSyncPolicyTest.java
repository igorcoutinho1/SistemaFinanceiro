package br.com.financeiropro.app;
import java.time.LocalDate;
final class NativeSyncPolicyTest {
    public static void main(String[] args){
        if(NativeSyncPolicy.interval(false,0)!=180000L||NativeSyncPolicy.interval(true,0)!=30000L||NativeSyncPolicy.interval(true,1)!=60000L||NativeSyncPolicy.interval(false,10)!=900000L)throw new AssertionError("interval");
        if(NativeSyncPolicy.due(180999,1000,false,0)||!NativeSyncPolicy.due(181000,1000,false,0)||!NativeSyncPolicy.due(0,1000,false,0))throw new AssertionError("elapsed");
        if(!NativeSyncPolicy.recentlyValidated(120000,1)||NativeSyncPolicy.recentlyValidated(120001,1)||NativeSyncPolicy.recentlyValidated(0,1))throw new AssertionError("freshness");
        if(!NativeSyncPolicy.boundary(LocalDate.of(2026,12,27))||NativeSyncPolicy.boundary(LocalDate.of(2026,12,26))||!NativeSyncPolicy.boundary(LocalDate.of(2027,1,1))||!NativeSyncPolicy.boundary(LocalDate.of(2028,2,25))||NativeSyncPolicy.boundary(LocalDate.of(2028,2,24)))throw new AssertionError("month boundary");
        System.out.println("NativeSyncPolicyTest OK");
    }
}
