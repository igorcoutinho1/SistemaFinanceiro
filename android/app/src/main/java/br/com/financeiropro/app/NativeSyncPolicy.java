package br.com.financeiropro.app;
import java.time.LocalDate;
final class NativeSyncPolicy {
    static long interval(boolean pending,int failures){
        if(failures>0)return Math.min(900000L,60000L*(1L<<Math.min(failures-1,4)));
        return pending?30000L:180000L;
    }
    static boolean due(long elapsed,long last,boolean pending,int failures){
        return last<=0||elapsed<last||elapsed-last>=interval(pending,failures);
    }
    static boolean recentlyValidated(long now,long validated){
        return validated>0&&now>=validated&&now-validated<120000L;
    }
    static boolean boundary(LocalDate today){
        return today.getDayOfMonth()==1||!today.plusDays(5).withDayOfMonth(1).equals(today.withDayOfMonth(1));
    }
}
