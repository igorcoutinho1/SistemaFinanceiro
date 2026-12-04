package br.com.financeiropro.app;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.List;
final class NativePlanningTest {
    static NativeFinance.Entry e(String date,String type,String status,String amount) {
        return new NativeFinance.Entry("Teste",date,"Casa","Banco",type,status,new BigDecimal(amount));
    }
    static void eq(String want,BigDecimal actual) {if(new BigDecimal(want).compareTo(actual)!=0)throw new AssertionError(actual);}
    public static void main(String[] args) {
        LocalDate today=LocalDate.of(2026,12,3);
        NativePlanning.Result r=NativePlanning.calculate(List.of(
            e("2026-12-01","expense","pending","10"),
            e("2026-12-03","expense","pending","20"),
            e("2026-12-10","expense","pending","30"),
            e("2026-12-11","expense","pending","40"),
            e("2026-12-02","expense","paid","50"),
            e("2026-12-01","income","paid","200"),
            e("2026-12-05","income","pending","100")),today);
        eq("10",r.overdue);eq("20",r.dueToday);eq("30",r.dueSoon);eq("150",r.projected);
        eq("150",r.committedByCategory.get("Casa"));
        if(r.overdueCount!=1||r.todayCount!=1||r.soonCount!=1)throw new AssertionError();
        eq("0",NativePlanning.calculate(List.of(),today).projected);
        System.out.println("NativePlanningTest OK");
    }
}
