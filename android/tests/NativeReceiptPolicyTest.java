package br.com.financeiropro.app;
final class NativeReceiptPolicyTest {
    public static void main(String[] args){
        String h="https://example.test",prefix=h+"/storage/v1/object/public/receipts/";
        if(!"file.pdf".equals(NativeReceiptPolicy.path(prefix+"file.pdf",h))||!"image/jpeg".equals(NativeReceiptPolicy.mime("a.jpeg")))throw new AssertionError();
        for(String bad:new String[]{prefix+"../a.pdf",prefix+"a.pdf?token=x",prefix+"a%2fb.pdf","https://other.test/a.pdf",prefix+"a.html"}){
            try{NativeReceiptPolicy.path(bad,h);throw new AssertionError(bad);}catch(IllegalArgumentException expected){}
        }
        if(!NativeReceiptPolicy.canChange("admin","a","b","paid",true)||!NativeReceiptPolicy.canChange("member","a","a","paid",false)||NativeReceiptPolicy.canChange("member","a","a","paid",true)||NativeReceiptPolicy.canChange("member","a","b","paid",false)||NativeReceiptPolicy.canChange("admin","a","a","pending",false))throw new AssertionError("permissions");
        System.out.println("NativeReceiptPolicyTest OK");
    }
}
