package br.com.financeiropro.app;
import java.time.*;
import java.math.BigDecimal;
import java.util.*;
final class NativeCalendar {
 static final YearMonth MIN=YearMonth.of(2000,1),MAX=YearMonth.of(2100,12);
 static YearMonth month(String value){YearMonth m=YearMonth.parse(value);if(m.isBefore(MIN)||m.isAfter(MAX))throw new IllegalArgumentException("Mês fora do intervalo");return m;}
 static List<LocalDate> cells(YearMonth m){List<LocalDate> result=new ArrayList<>();int start=m.atDay(1).getDayOfWeek().getValue()%7;for(int i=0;i<start;i++)result.add(null);for(int d=1;d<=m.lengthOfMonth();d++)result.add(m.atDay(d));while(result.size()%7!=0)result.add(null);return result;}
 static final class Entry {
  final String id,type,status,title,category,wallet,card,installment;final LocalDate date;final BigDecimal amount;final boolean managed,recurring,auto;
  Entry(String id,LocalDate date,String type,String status,BigDecimal amount,String title,String category,String wallet,String card,boolean managed,String installment,boolean recurring,boolean auto){this.id=id;this.date=date;this.type=type;this.status=status;this.amount=amount;this.title=title;this.category=category;this.wallet=wallet;this.card=card;this.managed=managed;this.installment=installment;this.recurring=recurring;this.auto=auto;}
  boolean income(){return "income".equals(type);}
  boolean paid(){return "paid".equals(status);}
  boolean overdue(LocalDate today){return "expense".equals(type)&&"pending".equals(status)&&date.isBefore(today);}
  String kind(){return "expense".equals(type)&&"Cartão de Crédito".equals(wallet)&&managed&&!card.isEmpty()?"invoice":type;}
 }
 static final class Event {
  final String kind,card;final List<Entry> rows=new ArrayList<>();BigDecimal paid=BigDecimal.ZERO,pending=BigDecimal.ZERO;int paidCount,pendingCount;boolean overdue;
  Event(Entry e){kind=e.kind();card=e.card;}
  void add(Entry e,LocalDate today){rows.add(e);if(e.paid()){paid=paid.add(e.amount);paidCount++;}else{pending=pending.add(e.amount);pendingCount++;}overdue|=e.overdue(today);}
  String status(){return pendingCount>0?(paidCount>0?"Parcialmente liquidada":overdue?"Em atraso":"Pendente"):"income".equals(kind)?"Recebido":"Pago";}
 }
 static final class Day {
  final Map<String,Event> events=new LinkedHashMap<>();BigDecimal income=BigDecimal.ZERO,expense=BigDecimal.ZERO;int pending,overdue;
 }
 static final class Result {
  final Map<LocalDate,Day> days=new TreeMap<>();BigDecimal paidIncome=BigDecimal.ZERO,pendingIncome=BigDecimal.ZERO,paidExpense=BigDecimal.ZERO,pendingExpense=BigDecimal.ZERO,overdue=BigDecimal.ZERO;int count;
  BigDecimal net(){return paidIncome.subtract(paidExpense);}
 }
 static Result calculate(List<Entry> rows,YearMonth month,LocalDate today,String kind,String status,String wallet,String category){
  Result r=new Result();Set<String> seen=new HashSet<>();
  for(Entry e:rows){
   if(!YearMonth.from(e.date).equals(month)||!("income".equals(e.type)||"expense".equals(e.type))||!("paid".equals(e.status)||"pending".equals(e.status))||!seen.add(e.id))continue;
   if(!"all".equals(kind)&&!kind.equals(e.kind())||("overdue".equals(status)?!e.overdue(today):!"all".equals(status)&&!status.equals(e.status))||wallet!=null&&!wallet.equals(e.wallet)||category!=null&&!category.equals(e.category))continue;
   if(e.amount.signum()<0)throw new IllegalArgumentException("Valor inválido");
   if(e.income()){if(e.paid())r.paidIncome=r.paidIncome.add(e.amount);else r.pendingIncome=r.pendingIncome.add(e.amount);}else{if(e.paid())r.paidExpense=r.paidExpense.add(e.amount);else r.pendingExpense=r.pendingExpense.add(e.amount);}
   if(e.overdue(today))r.overdue=r.overdue.add(e.amount);r.count++;
   Day d=r.days.computeIfAbsent(e.date,x->new Day());if(e.income())d.income=d.income.add(e.amount);else d.expense=d.expense.add(e.amount);if(!e.paid())d.pending++;if(e.overdue(today))d.overdue++;
   String key="invoice".equals(e.kind())?"card:"+e.card:"trx:"+e.id;d.events.computeIfAbsent(key,x->new Event(e)).add(e,today);
  }return r;
 }
}
