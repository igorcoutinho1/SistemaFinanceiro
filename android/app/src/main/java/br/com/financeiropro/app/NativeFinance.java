package br.com.financeiropro.app;

import java.math.BigDecimal;
import java.util.*;
import java.text.Normalizer;

/** Pure Java monthly calculations; no Android dependencies. */
final class NativeFinance {
    static final class Entry {
        final String title,date,category,wallet,type,status;
        final BigDecimal amount;
        Entry(String title,String date,String category,String wallet,String type,String status,BigDecimal amount){
            this.title=title;this.date=date;this.category=category;this.wallet=wallet;this.type=type;this.status=status;this.amount=amount;
        }
        boolean income(){return "income".equals(type);}
        boolean expense(){return "expense".equals(type);}
        boolean paid(){return "paid".equals(status);}
        boolean pending(){return "pending".equals(status);}
    }
    static final class Summary {
        BigDecimal income=BigDecimal.ZERO,expense=BigDecimal.ZERO,pendingIncome=BigDecimal.ZERO,pendingExpense=BigDecimal.ZERO;
        BigDecimal result(){return income.subtract(expense);}
        BigDecimal projected(){return result().add(pendingIncome).subtract(pendingExpense);}
    }
    static Summary summarize(List<Entry> entries){
        Summary s=new Summary();
        for(Entry e:entries){
            if(e.income()&&e.paid())s.income=s.income.add(e.amount);
            else if(e.expense()&&e.paid())s.expense=s.expense.add(e.amount);
            else if(e.income()&&e.pending())s.pendingIncome=s.pendingIncome.add(e.amount);
            else if(e.expense()&&e.pending())s.pendingExpense=s.pendingExpense.add(e.amount);
        }
        return s;
    }
    static final class Payments {
        final List<Entry> paid,pending;
        final BigDecimal paidAmount,pendingAmount,total;
        Payments(List<Entry> rows){
            paid=filter(rows,"",5);pending=filter(rows,"",6);
            Summary s=summarize(rows);paidAmount=s.expense;pendingAmount=s.pendingExpense;total=paidAmount.add(pendingAmount);
        }
        int percent(){return total.signum()<=0?0:paidAmount.multiply(BigDecimal.valueOf(100)).divide(total,0,java.math.RoundingMode.HALF_UP).intValue();}
    }
    static Payments payments(List<Entry> rows){return new Payments(rows);}
    static String normalize(String value){return Normalizer.normalize(value,Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT);}
    static List<Entry> filter(List<Entry> rows,String query,int filter){
        String q=normalize(query.trim());List<Entry> result=new ArrayList<>();
        for(Entry e:rows){
            if(filter==1&&!e.income()||filter==2&&!e.expense()||filter==3&&!e.paid()||filter==4&&!e.pending()||filter==5&&!(e.expense()&&e.paid())||filter==6&&!(e.expense()&&e.pending()))continue;
            if(q.isEmpty()||normalize(e.title+" "+e.category+" "+e.wallet+" "+e.date).contains(q))result.add(e);
        }
        return result;
    }
    static Map<String,BigDecimal> categories(List<Entry> rows){
        Map<String,BigDecimal> result=new HashMap<>();
        for(Entry e:rows)if(e.expense()&&e.paid())result.merge(e.category,e.amount,BigDecimal::add);
        return result;
    }
    static Map<String,Summary> wallets(List<Entry> rows){
        Map<String,List<Entry>> grouped=new TreeMap<>();
        for(Entry e:rows)grouped.computeIfAbsent(e.wallet,k->new ArrayList<>()).add(e);
        Map<String,Summary> result=new LinkedHashMap<>();
        grouped.forEach((k,v)->result.put(k,summarize(v)));return result;
    }
}
