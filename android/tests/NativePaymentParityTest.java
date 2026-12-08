package br.com.financeiropro.app;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;
final class NativePaymentParityTest {
    public static void main(String[] args) throws Exception {
        Map<String,List<NativeFinance.Entry>> rows=new LinkedHashMap<>();
        Map<String,int[]> expected=new LinkedHashMap<>();
        for(String line:Files.readAllLines(Path.of(args[0]))){
            if(line.isBlank()||line.startsWith("#"))continue;
            String[] v=line.split("\\|",-1);
            if(v[0].startsWith("@")){
                int[] exp=new int[5];for(int i=0;i<5;i++)exp[i]=Integer.parseInt(v[i+1]);
                expected.put(v[0].substring(1),exp);
            }else rows.computeIfAbsent(v[0],k->new ArrayList<>()).add(new NativeFinance.Entry("Teste","2026-12-01","Outros","Conta Principal",v[1],v[2],new BigDecimal(v[3])));
        }
        if(expected.size()!=7)throw new AssertionError("fixture count");
        for(Map.Entry<String,int[]> item:expected.entrySet()){
            NativeFinance.Payments p=NativeFinance.payments(rows.getOrDefault(item.getKey(),Collections.emptyList()));
            int[] actual={p.paidAmount.movePointRight(2).intValueExact(),p.pendingAmount.movePointRight(2).intValueExact(),p.paid.size(),p.pending.size(),p.total.signum()==0?-1:p.percent()};
            if(!Arrays.equals(actual,item.getValue()))throw new AssertionError(item.getKey()+" "+Arrays.toString(actual));
        }
        System.out.println("PASS: 7 shared Web/Android payment parity scenarios");
    }
}
