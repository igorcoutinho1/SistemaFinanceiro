package br.com.financeiropro.app;
final class NativeAccessPolicy {
    static int delay(int value){return value==0||value==30||value==60||value==300?value:30;}
    static boolean relock(long paused,long now,int delay,boolean screenOff){
        return screenOff||(paused>=0&&(now<paused||now-paused>=delay(delay)*1000L));
    }
}
