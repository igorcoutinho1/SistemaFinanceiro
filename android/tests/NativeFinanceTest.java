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
        System.out.println("PASS: 9 native finance model checks");
    }
}
