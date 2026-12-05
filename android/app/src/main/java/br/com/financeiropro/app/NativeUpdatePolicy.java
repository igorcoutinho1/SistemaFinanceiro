package br.com.financeiropro.app;
final class NativeUpdatePolicy {
    static final long NORMAL=30*60*1000L, RETRY=5*60*1000L;
    static boolean due(long now,long last,boolean failed){
        return last<=0||now<last||now-last>=(failed?RETRY:NORMAL);
    }
    static boolean shouldNotify(int installed,int candidate,int previous,boolean ready,boolean previousReady){
        return candidate>installed&&(candidate>previous||(candidate==previous&&ready&&!previousReady));
    }
}
