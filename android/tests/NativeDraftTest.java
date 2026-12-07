package br.com.financeiropro.app;
final class NativeDraftTest {
    static NativeDraft d(String type,String status,String date,String amount,String title,String category,String wallet){return new NativeDraft(type,status,date,amount,title,category,wallet);}
    static void check(boolean ok){if(!ok)throw new AssertionError("Draft check failed");}
    static void reject(Runnable r){try{r.run();throw new AssertionError("Expected validation failure");}catch(IllegalArgumentException expected){}}
    public static void main(String[] args){
        NativeDraft a=d("expense","pending","2026-12-02","12,30"," Mercado ","","Conta Principal");
        check(a.amount.toPlainString().equals("12.30"));check(a.title.equals("Mercado"));check(a.category.equals("Geral"));
        check(d("income","paid","2026-12-02","100.10","Extra","Renda","Vale Alimentação").amount.toPlainString().equals("100.10"));
        for(String bad:new String[]{"0","-1","1.001","1.000,00","1e3","1000000001","NaN"})reject(()->d("expense","pending","2026-12-02",bad,"Mercado","Geral","Conta Principal"));
        reject(()->d("expense","pending","2026-02-30","10","Mercado","Geral","Conta Principal"));
        reject(()->d("expense","pending","2026-12-02","10","Mercado","Geral","Cartão de Crédito"));
        reject(()->d("income","paid","2026-12-02","10","VA Automático","Geral","Conta Principal"));
        reject(()->d("expense","pending","2026-12-02","10"," ","Geral","Conta Principal"));
        System.out.println("PASS: 15 draft validation checks");
    }
}
