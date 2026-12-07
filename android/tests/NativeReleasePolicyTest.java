package br.com.financeiropro.app;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
final class NativeReleasePolicyTest {
    static void eq(BigDecimal a,BigDecimal b){if(a.compareTo(b)!=0)throw new AssertionError("Financial parity: "+a+" != "+b);}
    public static void main(String[] args){
        if(!NativeReleasePolicy.adminFresh("admin",true,301000,1000)||NativeReleasePolicy.adminFresh("admin",true,301001,1000)||NativeReleasePolicy.adminFresh("admin",false,2000,1000)||NativeReleasePolicy.adminFresh("member",true,2000,1000)||NativeReleasePolicy.adminFresh("admin",true,999,1000)||NativeReleasePolicy.adminFresh("admin",true,2000,0))throw new AssertionError("Administrative freshness");
        if(!NativeReleasePolicy.lostAdmin("admin","member")||NativeReleasePolicy.lostAdmin("admin","admin")||NativeReleasePolicy.lostAdmin("member","admin"))throw new AssertionError("Role change");
        if(!NativeReleasePolicy.reveal(true,true,false,true,1,1)||NativeReleasePolicy.reveal(false,true,false,true,1,1)||NativeReleasePolicy.reveal(true,false,false,true,1,1)||NativeReleasePolicy.reveal(true,true,true,true,1,1)||NativeReleasePolicy.reveal(true,true,false,false,1,1)||NativeReleasePolicy.reveal(true,true,false,true,1,2))throw new AssertionError("Session epoch");
        List<NativeFinance.Entry> monthly=new ArrayList<>();List<NativeReport.Entry> report=new ArrayList<>();
        String[][] rows={{"income","paid","1000.10"},{"expense","paid","45.26"},{"expense","pending","20.01"},{"income","pending","90.03"},{"expense","paid","99.99"}};
        for(int i=0;i<rows.length;i++){String[] r=rows[i];BigDecimal amount=new BigDecimal(r[2]);monthly.add(new NativeFinance.Entry("Teste","2026-12-07","Categoria","Conta Principal",r[0],r[1],amount));report.add(new NativeReport.Entry(""+i,"a","Autor","Teste","Categoria","Conta Principal",r[0],r[1],"",LocalDate.of(2026,12,7),amount));}
        NativeFinance.Summary s=NativeFinance.summarize(monthly);
        NativeReport.Totals t=new NativeReport(report,new NativeReport.Criteria("2026-12-01","2026-12-31","family","","pdf",true),"a").total;
        eq(s.income,t.income);eq(s.expense,t.expense);eq(s.pendingIncome,t.pendingIncome);eq(s.pendingExpense,t.pendingExpense);eq(s.result(),t.balance());eq(s.projected(),t.balance().add(t.pendingIncome).subtract(t.pendingExpense));eq(s.result(),new BigDecimal("854.85"));
        System.out.println("NativeReleasePolicyTest OK");
    }
}
