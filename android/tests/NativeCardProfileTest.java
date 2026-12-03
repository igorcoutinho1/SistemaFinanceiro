package br.com.financeiropro.app;
import java.math.BigDecimal;
final class NativeCardProfileTest {
 static void check(boolean b){if(!b)throw new AssertionError("Card/profile test failed");}
 static void reject(Runnable r){try{r.run();throw new AssertionError("Invalid input accepted");}catch(IllegalArgumentException ok){}}
 public static void main(String[] args){
 check(NativeProfile.display("Nome Completo","null","a@example.com").equals("Nome Completo"));
 check(NativeProfile.display(null," Integrante A ","a@example.com").equals("Integrante A"));
 check(NativeProfile.display("null","NULL","a@example.com").equals("a@example.com"));
 check(NativeProfile.display(" ","undefined",null).equals("Integrante"));
 check(NativeProfile.clean("null").isEmpty());
 check(NativeCardPolicy.number("31",31)==31);reject(()->NativeCardPolicy.number("32",31));reject(()->NativeCardPolicy.number("0",100));
 check(NativeCardPolicy.number("100",100)==100);check(NativeCardPolicy.name(" Banco ").equals("Banco"));reject(()->NativeCardPolicy.name(" "));
 check(NativeCardPolicy.limit("")==null);check(NativeCardPolicy.limit("1000,50").toPlainString().equals("1000.50"));reject(()->NativeCardPolicy.limit("0"));
 BigDecimal limit=new BigDecimal("1000");check(NativeCardPolicy.percent(new BigDecimal("850"),limit).toPlainString().equals("85.0"));
 check(NativeCardPolicy.status(new BigDecimal("799"),limit,80).equals("Dentro do limite"));
 check(NativeCardPolicy.status(new BigDecimal("800"),limit,80).equals("Percentual de alerta atingido"));
 check(NativeCardPolicy.status(limit,limit,80).equals("Limite totalmente utilizado"));
 check(NativeCardPolicy.status(new BigDecimal("1100"),limit,80).equals("Limite excedido"));
 check(NativeCardPolicy.status(BigDecimal.ZERO,null,80).equals("Limite não informado"));
 System.out.println("PASS: 20 card/profile checks");
 }
}
