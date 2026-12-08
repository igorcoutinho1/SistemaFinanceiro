package br.com.financeiropro.app;
final class NativeUpdatePolicy {
    static final long NORMAL=30*60*1000L, RETRY=5*60*1000L;
    static final long CACHE_TTL=60_000L, API_MIN_WAIT=60*60*1000L;
    static boolean cacheFresh(long now,long last){return last>0&&now>=last&&now-last<CACHE_TTL;}
    static boolean apiAllowed(long now,long until){return until<=now;}
    static long retryAt(long now,long serverAt){return Math.max(now+API_MIN_WAIT,serverAt);}
    static long headerRetryAt(long now,String retryAfter,String reset){
        long at=0;
        try{long seconds=Long.parseLong(retryAfter);if(seconds>=0&&seconds<=86400*7)at=now+seconds*1000L;}catch(Exception ignored){
            try{at=java.time.ZonedDateTime.parse(retryAfter,java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli();}catch(Exception ignoredDate){}
        }
        try{long epoch=Long.parseLong(reset);if(epoch>0&&epoch<Long.MAX_VALUE/1000)at=Math.max(at,epoch*1000L);}catch(Exception ignored){}
        return at;
    }
    static boolean due(long now,long last,boolean failed){
        return last<=0||now<last||now-last>=(failed?RETRY:NORMAL);
    }
    static boolean automaticDue(long now,long last,boolean failed,boolean foreground){
        return last<=0||now<last||now-last>=(foreground?60_000L:(failed?RETRY:NORMAL));
    }
    // Code 39 is the last legacy-compatible bridge. Stable builds start at 40.
    static boolean isStableCode(int code){return code>=40;}
    static boolean versionAllowed(int code,String name){
        return code>0&&name!=null&&name.matches(isStableCode(code)?"[0-9]+\\.[0-9]+\\.[0-9]+":"[0-9]+\\.[0-9]+\\.[0-9]+-beta");
    }
    static boolean releaseFlagAllowed(int code,boolean prerelease){return code>0&&prerelease!=isStableCode(code);}
    static boolean mayUseLegacyPointer(int status,int installed,int highest){return status==404&&!isStableCode(installed)&&!isStableCode(highest);}
    static boolean shouldNotify(int installed,int candidate,int previous,boolean ready,boolean previousReady){
        return candidate>installed&&(candidate>previous||(candidate==previous&&ready&&!previousReady));
    }
}
