package br.com.financeiropro.app;
import java.math.BigDecimal;
final class NativeHistoryPolicyTest {
    static void eq(String input,String expected){BigDecimal actual=NativeHistoryPolicy.amount(input);if(expected==null?actual!=null:actual==null||actual.compareTo(new BigDecimal(expected))!=0)throw new AssertionError(input);}
    public static void main(String[] args){
        eq("R$ 1.234,56","1234.56");eq("1234.56","1234.56");eq("119,90","119.90");eq("1.234","1234");eq("Internet",null);eq("0",null);eq("-10",null);eq("1,234",null);eq("1000000001",null);
        if(NativeHistoryPolicy.offset(1)!=50||!NativeHistoryPolicy.type("income")||NativeHistoryPolicy.type("other")||!NativeHistoryPolicy.status("pending")||NativeHistoryPolicy.status("other")||!"abc".equals(NativeHistoryPolicy.term(" abc ")))throw new AssertionError();
        try{NativeHistoryPolicy.offset(-1);throw new AssertionError();}catch(IllegalArgumentException expected){}
        System.out.println("NativeHistoryPolicyTest OK");
    }
}
