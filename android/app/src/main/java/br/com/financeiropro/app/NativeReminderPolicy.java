package br.com.financeiropro.app;
import java.time.LocalDate;
final class NativeReminderPolicy {
    static boolean shared(LocalDate due,LocalDate today,boolean five,boolean three,boolean zero,boolean overdue){
        long days=java.time.temporal.ChronoUnit.DAYS.between(today,due);
        return days==5?five:days==3?three:days==0?zero:days==-1&&overdue;
    }
    static boolean matches(LocalDate due,LocalDate today,int days,boolean upcoming,boolean sameDay,boolean overdue){
        return due.isBefore(today)?overdue:due.equals(today)?sameDay:upcoming&&!due.isAfter(today.plusDays(days));
    }
}
