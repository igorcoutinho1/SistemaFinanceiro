package br.com.financeiropro.app;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Map;
final class NativeIntelligenceTest {
    static BigDecimal n(String value){return new BigDecimal(value);}
    static void eq(String expected,BigDecimal actual){if(actual==null||n(expected).compareTo(actual)!=0)throw new AssertionError(actual);}
    public static void main(String[] args){
        YearMonth current=YearMonth.of(2026,12);
        Map<YearMonth,NativeIntelligence.Month> months=NativeIntelligence.months(current);
        if(months.size()!=15||!months.containsKey(YearMonth.of(2026,1))||!months.containsKey(YearMonth.of(2027,3)))throw new AssertionError();
        NativeIntelligence.Month m=months.get(current);
        if(m.savingsRate()!=null)throw new AssertionError();
        m.add("income","paid",n("6500"));m.add("expense","paid",n("4800"));
        m.add("expense","pending",n("800"));m.add("income","pending",n("500"));
        m.add("expense","cancelled",n("123"));
        eq("1700",m.result());eq("1400",m.projected());eq("26.2",m.savingsRate());
        eq("120",NativeIntelligence.utilization(n("480"),n("400")));
        if(NativeIntelligence.utilization(n("1"),n("0"))!=null||m.count!=4||m.paidCount!=2)throw new AssertionError();
        if(!"alimentação".equals(NativeIntelligence.categoryKey(" ALIMENTAÇÃO ")))throw new AssertionError();
        eq("1250",NativeIntelligence.projectedBalance(n("1000"),n("500"),n("250")));
        eq("-350",NativeIntelligence.projectedBalance(n("-100"),n("50"),n("300")));
        eq("0",NativeIntelligence.projectedBalance(n("0"),n("0"),n("0")));
        boolean invalid=false;try{NativeIntelligence.projectedBalance(n("10"),n("-1"),n("0"));}catch(IllegalArgumentException ex){invalid=true;}
        if(!invalid)throw new AssertionError("Negative pending accepted");
        System.out.println("NativeIntelligenceTest OK");
    }
}
