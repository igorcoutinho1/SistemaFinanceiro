package br.com.financeiropro.app;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;

/** Report calculations use due dates and decimal money, never the device's cached monthly totals. */
final class NativeReport {
    static final int MAX_ROWS=5000;
    static final Locale BR=new Locale("pt","BR");
    static final class Criteria {
        final LocalDate from,before; final String scope,author,format; final boolean detail;
        Criteria(String start,String end,String scope,String author,String format,boolean detail){
            from=LocalDate.parse(start); LocalDate last=LocalDate.parse(end);
            if(from.isBefore(LocalDate.of(2000,1,1))||last.isAfter(LocalDate.of(2100,12,31))||last.isBefore(from)||last.isAfter(from.plusYears(1).minusDays(1)))throw new IllegalArgumentException("Informe um período válido de até um ano (2000 a 2100).");
            before=last.plusDays(1);
            if(!Arrays.asList("family","me","author").contains(scope)||!Arrays.asList("pdf","csv").contains(format))throw new IllegalArgumentException("Formato ou escopo inválido.");
            this.scope=scope;this.author=author.trim();this.format=format;this.detail=detail;
            if("author".equals(scope)&&(this.author.isEmpty()||this.author.length()>200))throw new IllegalArgumentException("Informe o nome exato do autor.");
        }
    }
    static final class Entry {
        final String id,authorId,author,title,category,wallet,type,status,installment;final LocalDate day;final BigDecimal amount;
        Entry(String id,String authorId,String author,String title,String category,String wallet,String type,String status,String installment,LocalDate day,BigDecimal amount){
            this.id=id;this.authorId=authorId;this.author=author;this.title=title;this.category=category;this.wallet=wallet;this.type=type;this.status=status;this.installment=installment;this.day=day;
            if(id.isEmpty()||amount.signum()<0||amount.compareTo(new BigDecimal("1000000000"))>0||amount.stripTrailingZeros().scale()>2||!Arrays.asList("income","expense").contains(type)||!Arrays.asList("paid","pending").contains(status))throw new IllegalArgumentException("Lançamento inválido.");
            this.amount=amount.setScale(2,RoundingMode.UNNECESSARY);
        }
    }
    static final class Totals {
        BigDecimal income=BigDecimal.ZERO,expense=BigDecimal.ZERO,pendingIncome=BigDecimal.ZERO,pendingExpense=BigDecimal.ZERO;
        void add(Entry e){if("paid".equals(e.status)){if("income".equals(e.type))income=income.add(e.amount);else expense=expense.add(e.amount);}else if("income".equals(e.type))pendingIncome=pendingIncome.add(e.amount);else pendingExpense=pendingExpense.add(e.amount);}
        BigDecimal balance(){return income.subtract(expense);}
    }
    final List<Entry> entries=new ArrayList<>();final Totals total=new Totals();
    final Map<String,Totals> categories=new TreeMap<>(),wallets=new TreeMap<>(),months=new TreeMap<>(),authors=new LinkedHashMap<>();
    final Map<String,String> authorLabels=new LinkedHashMap<>();
    NativeReport(List<Entry> rows,Criteria c,String user){
        if(rows.size()>MAX_ROWS)throw new IllegalArgumentException("Reduza o período.");
        Set<String> seen=new HashSet<>(),matching=new HashSet<>();
        if("author".equals(c.scope)){
            for(Entry e:rows)if(e.author.trim().equalsIgnoreCase(c.author))matching.add(e.authorId);
            if(matching.size()!=1)throw new IllegalArgumentException(matching.isEmpty()?"Autor não encontrado no período.":"Nome compartilhado por mais de um autor. Use o relatório familiar.");
        }
        for(Entry e:rows){
            if(!seen.add(e.id)||e.day.isBefore(c.from)||!e.day.isBefore(c.before))throw new IllegalArgumentException("Consulta inconsistente. Tente novamente.");
            if("me".equals(c.scope)&&!user.equals(e.authorId)||"author".equals(c.scope)&&!matching.contains(e.authorId))continue;
            entries.add(e);total.add(e);
            categories.computeIfAbsent(label(e.category,"Outros"),x->new Totals()).add(e);
            wallets.computeIfAbsent(label(e.wallet,"Sem carteira"),x->new Totals()).add(e);
            months.computeIfAbsent(YearMonth.from(e.day).toString(),x->new Totals()).add(e);
            authors.computeIfAbsent(e.authorId,x->new Totals()).add(e);authorLabels.put(e.authorId,label(e.author,"Sem autor identificado"));
        }
    }
    static String label(String s,String fallback){return s==null||s.trim().isEmpty()?fallback:s.trim();}
    static String csvText(String value){
        String s=value==null?"":value;
        if(s.matches("(?s)^[\\s\\p{Cc}\\uFEFF]*[=+\\-@].*")||s.startsWith("\t")||s.startsWith("\r")||s.startsWith("\n"))s="'"+s;
        return "\""+s.replace("\"","\"\"")+"\"";
    }
    static String decimal(BigDecimal value){return value.setScale(2,RoundingMode.UNNECESSARY).toPlainString().replace('.',',');}
    String authorLabel(String id){String name=authorLabels.get(id);int count=0;for(String s:authorLabels.values())if(s.equals(name))count++;return count>1&&!id.isEmpty()?name+" ("+id.substring(0,Math.min(8,id.length()))+")":name;}
}
