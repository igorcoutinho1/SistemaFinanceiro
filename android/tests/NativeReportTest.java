package br.com.financeiropro.app;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
final class NativeReportTest{
 static NativeReport.Entry row(String id,String author,String type,String status,String amount){return new NativeReport.Entry(id,author,author,"teste","Alimentação","Conta Principal",type,status,"",LocalDate.of(2026,12,5),new BigDecimal(amount));}
 static void eq(String n,BigDecimal v){if(v.compareTo(new BigDecimal(n))!=0)throw new AssertionError(v);}
 public static void main(String[] args){
  NativeReport.Criteria c=new NativeReport.Criteria("2026-12-01","2026-12-31","family","","csv",true);
  List<NativeReport.Entry> rows=Arrays.asList(row("1","a","income","paid","100.10"),row("2","b","expense","paid","20.20"),row("3","a","expense","pending","10.01"),row("4","b","income","pending","40"));
  NativeReport r=new NativeReport(rows,c,"a");eq("79.90",r.total.balance());eq("10.01",r.total.pendingExpense);eq("40",r.total.pendingIncome);eq("20.20",r.categories.get("Alimentação").expense);
  NativeReport me=new NativeReport(rows,new NativeReport.Criteria("2026-12-01","2026-12-31","me","","pdf",false),"a");if(me.entries.size()!=2)throw new AssertionError();eq("100.10",me.total.balance());
  NativeReport other=new NativeReport(rows,new NativeReport.Criteria("2026-12-01","2026-12-31","author","b","pdf",false),"a");if(other.entries.size()!=2)throw new AssertionError();
  if(!NativeReport.csvText(" =SUM(A1)").equals("\"' =SUM(A1)\"")||!NativeReport.csvText("a\"b").equals("\"a\"\"b\"")||!NativeReport.decimal(new BigDecimal("-10.20")).equals("-10,20"))throw new AssertionError("csv");
  try{new NativeReport(Arrays.asList(rows.get(0),rows.get(0)),c,"a");throw new AssertionError();}catch(IllegalArgumentException expected){}
  try{new NativeReport.Criteria("2026-01-01","2027-01-01","family","","pdf",true);throw new AssertionError();}catch(IllegalArgumentException expected){}
  System.out.println("NativeReportTest OK");
 }
}
