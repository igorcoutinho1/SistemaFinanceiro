package br.com.financeiropro.app;
import java.time.LocalDate;
import java.util.Arrays;
final class NativeRecurringPolicy {
    static final String[] FREQUENCIES={"weekly","monthly","bimonthly","quarterly","semiannual","annual"};
    static final String[] LABELS={"Semanal","Mensal","Bimestral","Trimestral","Semestral","Anual"};
    static final String[] WALLETS={"Conta Principal","Vale Alimentação"};
    static boolean manages(String role){return "admin".equals(role);}
    static boolean frequency(String f){return Arrays.asList(FREQUENCIES).contains(f);}
    static boolean wallet(String w){return Arrays.asList(WALLETS).contains(w);}
    static String text(String value,int max){
        String s=value.trim();if(s.isEmpty()||s.codePointCount(0,s.length())>max)throw new IllegalArgumentException("Informe descrição e categoria válidas.");return s;
    }
    static LocalDate date(String s){
        try{LocalDate d=LocalDate.parse(s);if(d.isBefore(LocalDate.of(2000,1,1))||d.isAfter(LocalDate.of(2100,12,31)))throw new IllegalArgumentException();return d;}
        catch(RuntimeException e){throw new IllegalArgumentException("Informe uma data válida (AAAA-MM-DD).");}
    }
    static void schedule(String frequency,LocalDate first,LocalDate end,LocalDate today,boolean creation){
        if(!frequency(frequency)||first==null||(creation&&first.isBefore(today))||(end!=null&&end.isBefore(first)))throw new IllegalArgumentException("Confira a frequência e as datas. Uma nova série deve começar hoje ou depois.");
    }
    static boolean action(String state,String action,boolean remove){
        if(remove&&!"end".equals(action))return false;
        return ("pause".equals(action)&&"active".equals(state))||("resume".equals(action)&&"paused".equals(state))||("end".equals(action)&&("active".equals(state)||"paused".equals(state)||("ended".equals(state)&&remove)));
    }
    static String label(String f){int i=Arrays.asList(FREQUENCIES).indexOf(f);return i<0?"Desconhecida":LABELS[i];}
}
