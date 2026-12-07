package br.com.financeiropro.app;
import java.time.LocalDate;
import java.math.BigDecimal;
final class NativeInvoicePolicyTest {
 static void check(boolean b){if(!b)throw new AssertionError("Invoice policy");}
 public static void main(String[] args){
 check(NativeInvoicePolicy.due(LocalDate.parse("2026-12-07"),7,15,0).toString().equals("2026-12-15"));
 check(NativeInvoicePolicy.due(LocalDate.parse("2026-12-08"),7,15,0).toString().equals("2027-01-15"));
 check(NativeInvoicePolicy.due(LocalDate.parse("2026-12-07"),7,15,1).toString().equals("2027-01-15"));
 check(NativeInvoicePolicy.due(LocalDate.parse("2028-02-29"),31,31,0).toString().equals("2028-03-31"));
 check(NativeInvoicePolicy.due(LocalDate.parse("2026-12-01"),20,5,0).toString().equals("2027-01-05"));
 check(NativeInvoicePolicy.total(new BigDecimal("12.30"),3).toPlainString().equals("36.90"));
 check(NativeInvoicePolicy.extension("application/pdf",new byte[]{37,80,68,70,45}).equals("pdf"));
 try{NativeInvoicePolicy.extension("image/png",new byte[]{1,2,3});throw new AssertionError();}catch(IllegalArgumentException expected){}
 System.out.println("PASS: 8 invoice policy checks");
 }
}
