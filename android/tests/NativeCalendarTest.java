package br.com.financeiropro.app;
import java.time.*;import java.math.*;import java.util.*;
final class NativeCalendarTest {
 static void check(boolean b){if(!b)throw new AssertionError("Calendar check failed");}
 static NativeCalendar.Entry e(String id,String day,String type,String status,String amount,String wallet,String card,boolean managed){return new NativeCalendar.Entry(id,LocalDate.parse(day),type,status,new BigDecimal(amount),"Teste","Casa",wallet,card,managed,"",false,false);}
 public static void main(String[] args){
 YearMonth m=NativeCalendar.month("2026-12");LocalDate today=LocalDate.parse("2026-12-03");
 List<LocalDate> cells=NativeCalendar.cells(m);check(cells.size()==35);check(cells.get(0)==null&&cells.get(1)==null&&cells.get(2).equals(m.atDay(1)));check(NativeCalendar.cells(YearMonth.of(2028,2)).contains(LocalDate.parse("2028-02-29")));check(m.plusMonths(1).toString().equals("2027-01"));
 NativeCalendar.Entry a=e("a","2026-12-01","income","paid","100","Conta Principal","",false),b=e("b","2026-12-02","expense","pending","20","Reserva","",false),c=e("c","2026-12-15","expense","paid","30","Cartão de Crédito","card",true),d=e("d","2026-12-15","expense","pending","40","Cartão de Crédito","card",true),f=e("f","2026-12-03","expense","pending","10","Conta Principal","",false);
 List<NativeCalendar.Entry> rows=Arrays.asList(a,b,c,d,f,a,e("x","2027-01-01","expense","pending","999","Reserva","",false));
 NativeCalendar.Result r=NativeCalendar.calculate(rows,m,today,"all","all",null,null);check(r.count==5);check(r.paidIncome.compareTo(new BigDecimal("100"))==0);check(r.pendingExpense.compareTo(new BigDecimal("70"))==0);check(r.overdue.compareTo(new BigDecimal("20"))==0);check(r.net().compareTo(new BigDecimal("70"))==0);check(r.days.get(d.date).events.size()==1);check(r.days.get(d.date).events.values().iterator().next().status().equals("Parcialmente liquidada"));
 check(NativeCalendar.calculate(rows,m,today,"invoice","all",null,null).count==2);check(NativeCalendar.calculate(rows,m,today,"expense","overdue",null,null).count==1);check(NativeCalendar.calculate(rows,m,today,"all","all","Reserva",null).count==1);check(NativeCalendar.calculate(rows,m,today,"all","all",null,"Outra").count==0);
 try{NativeCalendar.month("1999-12");throw new AssertionError();}catch(IllegalArgumentException ok){}
 System.out.println("PASS: 16 calendar model checks");
 }
}
