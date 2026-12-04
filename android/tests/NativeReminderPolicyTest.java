package br.com.financeiropro.app;
import java.time.LocalDate;
final class NativeReminderPolicyTest {
    public static void main(String[] args){
        LocalDate d=LocalDate.of(2026,12,30);
        if(!NativeReminderPolicy.matches(d.plusDays(3),d,3,true,false,false)||NativeReminderPolicy.matches(d.plusDays(4),d,3,true,true,true)||NativeReminderPolicy.matches(d,d,3,true,false,true)||!NativeReminderPolicy.matches(d,d,3,false,true,false)||NativeReminderPolicy.matches(d.minusDays(1),d,3,true,true,false)||!NativeReminderPolicy.matches(d.minusDays(1),d,3,false,false,true))throw new AssertionError();
        System.out.println("NativeReminderPolicyTest OK");
    }
}
