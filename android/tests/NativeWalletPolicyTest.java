package br.com.financeiropro.app;
import java.time.LocalDate;
final class NativeWalletPolicyTest {
 static void check(boolean b){if(!b)throw new AssertionError("Wallet policy failed");}
 public static void main(String[] args){
  check(NativeWalletPolicy.direction("Conta Principal","Reserva"));check(NativeWalletPolicy.direction("Reserva","Conta Principal"));check(!NativeWalletPolicy.direction("Reserva","Reserva"));check(!NativeWalletPolicy.direction("Vale Alimentação","Reserva"));
  check(NativeWalletPolicy.amount("12,35").toPlainString().equals("12.35"));check(NativeWalletPolicy.amount("0.01").toPlainString().equals("0.01"));
  for(String s:new String[]{"0","-1","1e3","1.000,00","1.001","1000000001"}){try{NativeWalletPolicy.amount(s);throw new AssertionError("Invalid amount accepted");}catch(IllegalArgumentException ok){}}
  LocalDate today=LocalDate.of(2026,12,3);check(NativeWalletPolicy.date("2026-12-03",today));check(!NativeWalletPolicy.date("2026-12-04",today));check(!NativeWalletPolicy.date("2026-02-30",today));
  check(NativeWalletPolicy.reverse("admin","transfer",false));check(!NativeWalletPolicy.reverse("member","transfer",false));check(!NativeWalletPolicy.reverse("admin","transfer",true));check(!NativeWalletPolicy.reverse("admin","invoice_payment",false));
  System.out.println("PASS: 19 wallet policy checks");
 }
}
