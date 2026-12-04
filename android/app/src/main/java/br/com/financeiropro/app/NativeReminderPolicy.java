package br.com.financeiropro.app;
import java.time.LocalDate;
final class NativeReminderPolicy {
    static boolean matches(LocalDate due,LocalDate today,int days,boolean upcoming,boolean sameDay,boolean overdue){
        return due.isBefore(today)?overdue:due.equals(today)?sameDay:upcoming&&!due.isAfter(today.plusDays(days));
    }
}
