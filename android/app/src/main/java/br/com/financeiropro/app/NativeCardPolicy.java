package br.com.financeiropro.app;
import java.math.BigDecimal;
import java.math.RoundingMode;
final class NativeCardPolicy {
 static int number(String value,int max){try{int n=Integer.parseInt(value.trim());if(n>=1&&n<=max)return n;}catch(Exception ignored){}throw new IllegalArgumentException("Informe número entre 1 e "+max+".");}
 static String name(String value){String s=value.trim();if(s.isEmpty()||s.length()>80)throw new IllegalArgumentException("Banco e nome: 1 a 80 caracteres.");return s;}
 static BigDecimal limit(String raw){return raw.trim().isEmpty()?null:NativeWalletPolicy.amount(raw);}
 static BigDecimal percent(BigDecimal used,BigDecimal limit){return limit==null?null:used.multiply(BigDecimal.valueOf(100)).divide(limit,1,RoundingMode.HALF_UP);}
 static String status(BigDecimal used,BigDecimal limit,int alert){if(limit==null)return "Limite não informado";int cmp=used.compareTo(limit);if(cmp>0)return "Limite excedido";if(cmp==0)return "Limite totalmente utilizado";return used.multiply(BigDecimal.valueOf(100)).compareTo(limit.multiply(BigDecimal.valueOf(alert)))>=0?"Percentual de alerta atingido":"Dentro do limite";}
}
