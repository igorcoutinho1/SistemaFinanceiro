package br.com.financeiropro.app;
import java.time.LocalDate;
final class NativeReminderPolicyTest {
    public static void main(String[] args){
        LocalDate d=LocalDate.of(2026,12,30);
        if(!NativeReminderPolicy.matches(d.plusDays(3),d,3,true,false,false)||NativeReminderPolicy.matches(d.plusDays(4),d,3,true,true,true)||NativeReminderPolicy.matches(d,d,3,true,false,true)||!NativeReminderPolicy.matches(d,d,3,false,true,false)||NativeReminderPolicy.matches(d.minusDays(1),d,3,true,true,false)||!NativeReminderPolicy.matches(d.minusDays(1),d,3,false,false,true))throw new AssertionError();
        if(!NativeReminderPolicy.shared(d.plusDays(5),d,true,false,false,false)||NativeReminderPolicy.shared(d.plusDays(4),d,true,true,true,true)||!NativeReminderPolicy.shared(d.plusDays(3),d,false,true,false,false)||!NativeReminderPolicy.shared(d,d,false,false,true,false)||!NativeReminderPolicy.shared(d.minusDays(1),d,false,false,false,true)||NativeReminderPolicy.shared(d.minusDays(2),d,true,true,true,true))throw new AssertionError("Shared reminder rules");
        System.out.println("NativeReminderPolicyTest OK");
    }
}
