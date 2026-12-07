package br.com.financeiropro.app;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Calculations based only on confirmed transactions of the displayed month. */
final class NativePlanning {
    static final class Result {
        BigDecimal overdue=BigDecimal.ZERO, dueToday=BigDecimal.ZERO, dueSoon=BigDecimal.ZERO;
        BigDecimal projected=BigDecimal.ZERO;
        int overdueCount, todayCount, soonCount;
        final Map<String,BigDecimal> committedByCategory=new TreeMap<>();
    }
    static Result calculate(List<NativeFinance.Entry> entries, LocalDate today) {
        Result r=new Result();
        r.projected=NativeFinance.summarize(entries).projected();
        for (NativeFinance.Entry e:entries) {
            if (!e.expense() || (!e.paid() && !e.pending()) || e.amount.signum()<0) continue;
            r.committedByCategory.merge(e.category,e.amount,BigDecimal::add);
            if (!e.pending()) continue;
            LocalDate due;
            try { due=LocalDate.parse(e.date); } catch (RuntimeException invalid) { continue; }
            if (due.isBefore(today)) {r.overdue=r.overdue.add(e.amount);r.overdueCount++;}
            else if (due.equals(today)) {r.dueToday=r.dueToday.add(e.amount);r.todayCount++;}
            else if (!due.isAfter(today.plusDays(7))) {r.dueSoon=r.dueSoon.add(e.amount);r.soonCount++;}
        }
        return r;
    }
}
