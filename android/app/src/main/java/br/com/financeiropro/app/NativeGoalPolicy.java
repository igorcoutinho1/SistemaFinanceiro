package br.com.financeiropro.app;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
final class NativeGoalPolicy {
 static String title(String raw){String s=raw.trim();if(s.isEmpty()||s.length()>100)throw new IllegalArgumentException("Nome: 1 a 100 caracteres.");return s;}
 static String date(String raw){if(raw==null||raw.isEmpty())return null;try{LocalDate d=LocalDate.parse(raw);if(d.isBefore(LocalDate.of(2020,1,1))||d.isAfter(LocalDate.of(2100,12,31)))throw new IllegalArgumentException();return d.toString();}catch(Exception e){throw new IllegalArgumentException("Prazo inválido.");}}
 static boolean manages(String role){return "admin".equals(role);}
 static boolean moves(String role,boolean archived){return NativeIdentity.validRole(role)&&!archived;}
 static boolean archive(String role,boolean archived,BigDecimal balance){return manages(role)&&(archived||balance.signum()==0);}
 static boolean wallet(String name){return "Conta Principal".equals(name)||"Reserva".equals(name);}
 static boolean funds(String kind,BigDecimal amount,BigDecimal balance,BigDecimal free){return amount.signum()>0&&("deposit".equals(kind)?free.compareTo(amount)>=0:"withdrawal".equals(kind)&&balance.compareTo(amount)>=0);}
 static BigDecimal remaining(BigDecimal target,BigDecimal balance){return target.subtract(balance).max(BigDecimal.ZERO);}
 static BigDecimal percent(BigDecimal target,BigDecimal balance){return balance.multiply(BigDecimal.valueOf(100)).divide(target,1,RoundingMode.HALF_UP);}
}
