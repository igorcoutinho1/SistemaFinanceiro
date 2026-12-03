package br.com.financeiropro.app;
import java.math.BigDecimal;
final class NativeGoalPolicyTest {
 static BigDecimal n(String s){return new BigDecimal(s);}
 static void check(boolean b){if(!b)throw new AssertionError("Goal policy failed");}
 static void reject(Runnable r){try{r.run();throw new AssertionError("Invalid input accepted");}catch(IllegalArgumentException ok){}}
 public static void main(String[] args){
 check(NativeGoalPolicy.title(" Viagem ").equals("Viagem"));reject(()->NativeGoalPolicy.title(" "));
 check(NativeGoalPolicy.date("")==null);check(NativeGoalPolicy.date("2028-02-29").equals("2028-02-29"));reject(()->NativeGoalPolicy.date("2027-02-29"));
 check(NativeGoalPolicy.manages("admin"));check(!NativeGoalPolicy.manages("member"));check(NativeGoalPolicy.moves("member",false));check(!NativeGoalPolicy.moves("member",true));check(!NativeGoalPolicy.moves("unknown",false));
 check(NativeGoalPolicy.archive("admin",false,n("0")));check(!NativeGoalPolicy.archive("admin",false,n("1")));check(NativeGoalPolicy.archive("admin",true,n("0")));check(!NativeGoalPolicy.archive("member",false,n("0")));
 check(NativeGoalPolicy.wallet("Reserva"));check(!NativeGoalPolicy.wallet("Cartão de Crédito"));
 check(NativeGoalPolicy.funds("deposit",n("50"),n("0"),n("50")));check(!NativeGoalPolicy.funds("deposit",n("51"),n("0"),n("50")));
 check(NativeGoalPolicy.funds("withdrawal",n("20"),n("20"),n("0")));check(!NativeGoalPolicy.funds("withdrawal",n("21"),n("20"),n("100")));
 check(NativeGoalPolicy.remaining(n("100"),n("120")).signum()==0);check(NativeGoalPolicy.percent(n("1000"),n("250")).toPlainString().equals("25.0"));
 System.out.println("PASS: 22 goal policy checks");
 }
}
