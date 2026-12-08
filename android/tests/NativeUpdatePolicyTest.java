package br.com.financeiropro.app;
final class NativeUpdatePolicyTest {
    public static void main(String[] args){
        if(!NativeUpdatePolicy.due(1,0,false)||NativeUpdatePolicy.due(1800000,1,false)||!NativeUpdatePolicy.due(1800001,1,false)||NativeUpdatePolicy.due(300000,1,true)||!NativeUpdatePolicy.due(300001,1,true)||!NativeUpdatePolicy.due(10,20,false))throw new AssertionError("schedule");
        if(!NativeUpdatePolicy.shouldNotify(24,25,24,false,false)||NativeUpdatePolicy.shouldNotify(24,25,25,false,false)||!NativeUpdatePolicy.shouldNotify(24,25,25,true,false)||NativeUpdatePolicy.shouldNotify(24,25,25,true,true)||NativeUpdatePolicy.shouldNotify(25,25,24,true,false)||NativeUpdatePolicy.shouldNotify(24,25,26,true,false))throw new AssertionError("notification");
        if(!NativeUpdatePolicy.cacheFresh(1000,999)||NativeUpdatePolicy.cacheFresh(61000,1000)||NativeUpdatePolicy.cacheFresh(999,1000)||NativeUpdatePolicy.cacheFresh(1000,0))throw new AssertionError("cache TTL");
        if(NativeUpdatePolicy.apiAllowed(1000,1001)||!NativeUpdatePolicy.apiAllowed(1001,1001)||NativeUpdatePolicy.retryAt(1000,0)!=3601000||NativeUpdatePolicy.retryAt(1000,9000000)!=9000000)throw new AssertionError("API backoff");
        if(NativeUpdatePolicy.headerRetryAt(1000,"120","300")!=300000||NativeUpdatePolicy.headerRetryAt(1000,"invalid",null)!=0)throw new AssertionError("retry headers");
        if(NativeUpdatePolicy.automaticDue(60000,1,false,true)||!NativeUpdatePolicy.automaticDue(60001,1,false,true)||NativeUpdatePolicy.automaticDue(60001,1,false,false)||!NativeUpdatePolicy.automaticDue(1800001,1,false,false)||!NativeUpdatePolicy.automaticDue(300001,1,true,false))throw new AssertionError("independent foreground/background timing");
        if(!NativeUpdatePolicy.shouldNotify(36,37,36,false,false)||!NativeUpdatePolicy.shouldNotify(36,37,37,true,false)||NativeUpdatePolicy.shouldNotify(37,37,36,true,false))throw new AssertionError("upgrade 36 to 37");
        if(!NativeUpdatePolicy.versionAllowed(38,"2.0.7-beta")||!NativeUpdatePolicy.versionAllowed(39,"2.1.0-beta")||NativeUpdatePolicy.versionAllowed(39,"2.1.0")||!NativeUpdatePolicy.versionAllowed(40,"2.1.0")||NativeUpdatePolicy.versionAllowed(40,"2.1.0-beta")||NativeUpdatePolicy.versionAllowed(40,"2.1.0-rc"))throw new AssertionError("stable version transition");
        if(!NativeUpdatePolicy.releaseFlagAllowed(39,true)||NativeUpdatePolicy.releaseFlagAllowed(39,false)||!NativeUpdatePolicy.releaseFlagAllowed(40,false)||NativeUpdatePolicy.releaseFlagAllowed(40,true))throw new AssertionError("release flags");
        if(!NativeUpdatePolicy.mayUseLegacyPointer(404,39,39)||NativeUpdatePolicy.mayUseLegacyPointer(403,39,39)||NativeUpdatePolicy.mayUseLegacyPointer(404,40,39)||NativeUpdatePolicy.mayUseLegacyPointer(404,39,40))throw new AssertionError("channel fallback");
        if(!NativeUpdatePolicy.shouldNotify(38,39,38,false,false)||!NativeUpdatePolicy.shouldNotify(39,40,39,false,false))throw new AssertionError("bridge updates");
        System.out.println("NativeUpdatePolicyTest OK");
    }
}
