package br.com.financeiropro.app;
import java.time.LocalDate;
final class NativeRecurringPolicyTest {
    static void reject(Runnable f){boolean ok=false;try{f.run();}catch(IllegalArgumentException e){ok=true;}if(!ok)throw new AssertionError("Expected rejection");}
    public static void main(String[] args){
        LocalDate d=LocalDate.of(2026,12,5);
        NativeRecurringPolicy.schedule("monthly",d,d.plusMonths(3),d,true);
        NativeRecurringPolicy.schedule("annual",d.minusYears(1),null,d,false);
        reject(()->NativeRecurringPolicy.schedule("monthly",d.minusDays(1),null,d,true));
        reject(()->NativeRecurringPolicy.schedule("weekly",d,d.minusDays(1),d,true));
        reject(()->NativeRecurringPolicy.schedule("daily",d,null,d,true));
        reject(()->NativeRecurringPolicy.date("2026-02-30"));
        reject(()->NativeRecurringPolicy.text(" ",160));
        if(!NativeRecurringPolicy.manages("admin")||NativeRecurringPolicy.manages("member")||NativeRecurringPolicy.wallet("Reserva")||!NativeRecurringPolicy.wallet("Vale Alimentação"))throw new AssertionError("role/wallet");
        if(!NativeRecurringPolicy.action("active","pause",false)||!NativeRecurringPolicy.action("paused","resume",false)||!NativeRecurringPolicy.action("ended","end",true)||NativeRecurringPolicy.action("ended","resume",false)||NativeRecurringPolicy.action("active","pause",true))throw new AssertionError("state");
        System.out.println("NativeRecurringPolicyTest OK");
    }
}
