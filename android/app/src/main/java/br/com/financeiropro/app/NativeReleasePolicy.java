package br.com.financeiropro.app;
final class NativeReleasePolicy {
    static final long ADMIN_TTL=5*60*1000L;
    static boolean adminFresh(String role,boolean online,long now,long loaded){
        return "admin".equals(role)&&online&&loaded>0&&now>=loaded&&now-loaded<=ADMIN_TTL;
    }
    static boolean lostAdmin(String previous,String actual){return "admin".equals(previous)&&!"admin".equals(actual);}
    static boolean reveal(boolean foreground,boolean unlocked,boolean relock,boolean secure,long started,long current){
        return foreground&&unlocked&&!relock&&secure&&started==current;
    }
}
