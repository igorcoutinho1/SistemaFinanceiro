package br.com.financeiropro.app;
import java.math.BigDecimal;
import java.util.*;
final class NativeFinanceTest {
    static NativeFinance.Entry e(String title,String type,String status,String amount){return new NativeFinance.Entry(title,"2026-12-01","Alimentação","Conta Principal",type,status,new BigDecimal(amount));}
    static void check(boolean ok){if(!ok)throw new AssertionError("Finance model assertion failed");}
    public static void main(String[] args){
        List<NativeFinance.Entry> rows=Arrays.asList(e("Salário","income","paid","1000.10"),e("Mercado","expense","paid","300.20"),e("Conta","expense","pending","100.30"),e("Extra","income","pending","50.40"));
        NativeFinance.Summary s=NativeFinance.summarize(rows);
        check(s.result().compareTo(new BigDecimal("699.90"))==0);
        check(s.projected().compareTo(new BigDecimal("650.00"))==0);
        check(NativeFinance.filter(rows,"salario",0).size()==1);
        check(NativeFinance.filter(rows,"alimentacao",2).size()==2);
        check(NativeFinance.filter(rows,"",3).size()==2);
        check(NativeFinance.filter(rows,"",4).size()==2);
        check(NativeFinance.categories(rows).get("Alimentação").compareTo(new BigDecimal("300.20"))==0);
        check(NativeFinance.wallets(rows).get("Conta Principal").result().compareTo(s.result())==0);
        check(NativeFinance.summarize(Collections.emptyList()).result().signum()==0);
        NativeFinance.Payments payments=NativeFinance.payments(rows);
        check(payments.paid.size()==1&&payments.pending.size()==1);
        check(payments.paidAmount.compareTo(new BigDecimal("300.20"))==0);
        check(payments.pendingAmount.compareTo(new BigDecimal("100.30"))==0);
        check(payments.total.compareTo(new BigDecimal("400.50"))==0&&payments.percent()==75);
        check(NativeFinance.filter(rows,"",5).get(0).title.equals("Mercado"));
        check(NativeFinance.filter(rows,"",6).get(0).title.equals("Conta"));
        check(NativeFinance.payments(Collections.emptyList()).percent()==0);
        check(NativeFinance.payments(Arrays.asList(e("Paga","expense","paid","0.10"),e("Paga","expense","paid","0.20"))).paidAmount.compareTo(new BigDecimal("0.30"))==0);
        check(NativeFinance.payments(Arrays.asList(e("Paga","expense","paid","1.00"))).percent()==100);
        check(NativeFinance.payments(Arrays.asList(e("Pendente","expense","pending","1.00"))).percent()==0);
        System.out.println("PASS: native finance and payment center checks");
    }
}
