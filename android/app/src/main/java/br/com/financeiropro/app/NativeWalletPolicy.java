package br.com.financeiropro.app;
import java.math.BigDecimal;
import java.time.LocalDate;
final class NativeWalletPolicy {
 static boolean direction(String a,String b){return ("Conta Principal".equals(a)&&"Reserva".equals(b))||("Reserva".equals(a)&&"Conta Principal".equals(b));}
 static BigDecimal amount(String raw){
  String s=raw.trim();if(!s.matches("[0-9]{1,10}([,.][0-9]{1,2})?"))throw new IllegalArgumentException("Informe um valor positivo, sem separador de milhares e com até duas casas decimais.");
  BigDecimal n=new BigDecimal(s.replace(',','.')).setScale(2);if(n.signum()<=0||n.compareTo(new BigDecimal("1000000000"))>0)throw new IllegalArgumentException("Valor fora do limite.");return n;
 }
 static boolean date(String value,LocalDate today){try{LocalDate d=LocalDate.parse(value);return !d.isBefore(LocalDate.of(2020,1,1))&&!d.isAfter(today);}catch(Exception e){return false;}}
 static boolean reverse(String role,String kind,boolean reversed){return "admin".equals(role)&&"transfer".equals(kind)&&!reversed;}
}
