package br.com.financeiropro.app;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.time.LocalDate;
import java.util.*;

/** Pure model, with money in decimal and no inferred future transactions. */
final class NativeIntelligence {
    static final class Month {
        final YearMonth month;
        BigDecimal income=BigDecimal.ZERO,expense=BigDecimal.ZERO,pendingIncome=BigDecimal.ZERO,pendingExpense=BigDecimal.ZERO;
        int count,paidCount;
        Month(YearMonth month){this.month=month;}
        BigDecimal result(){return income.subtract(expense);}
        BigDecimal projected(){return result().add(pendingIncome).subtract(pendingExpense);}
        BigDecimal savingsRate(){return income.signum()==0?null:result().multiply(BigDecimal.valueOf(100)).divide(income,1,RoundingMode.HALF_UP);}
        void add(String type,String status,BigDecimal amount){
            if(amount.signum()<0)throw new IllegalArgumentException("Negative amount");
            if(!("income".equals(type)||"expense".equals(type))||!("paid".equals(status)||"pending".equals(status)))return;
            count++;
            if("paid".equals(status)){paidCount++;if("income".equals(type))income=income.add(amount);else expense=expense.add(amount);}
            else if("income".equals(type))pendingIncome=pendingIncome.add(amount);else pendingExpense=pendingExpense.add(amount);
        }
    }
    static Map<YearMonth,Month> months(YearMonth current){
        Map<YearMonth,Month> result=new LinkedHashMap<>();
        for(int i=-11;i<=3;i++){YearMonth m=current.plusMonths(i);result.put(m,new Month(m));}
        return result;
    }
    static String categoryKey(String value){
        String k=value==null?"":value.trim().replaceAll("\\s+"," ").toLowerCase(new Locale("pt","BR"));
        return k.isEmpty()?"outros":k;
    }
    static BigDecimal projectedBalance(BigDecimal paid,BigDecimal pendingIncome,BigDecimal pendingExpense){
        if(pendingIncome.signum()<0||pendingExpense.signum()<0)throw new IllegalArgumentException("Invalid pending");
        return paid.add(pendingIncome).subtract(pendingExpense);
    }
    static BigDecimal utilization(BigDecimal spent,BigDecimal limit){
        return limit.signum()<=0?null:spent.multiply(BigDecimal.valueOf(100)).divide(limit,1,RoundingMode.HALF_UP);
    }
}
