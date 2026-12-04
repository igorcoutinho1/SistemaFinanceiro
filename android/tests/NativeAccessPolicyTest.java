package br.com.financeiropro.app;
final class NativeAccessPolicyTest {
    public static void main(String[] args){
        if(!NativeAccessPolicy.relock(100,100,0,false)||NativeAccessPolicy.relock(100,30099,30,false)||!NativeAccessPolicy.relock(100,30100,30,false)||!NativeAccessPolicy.relock(100,101,300,true)||!NativeAccessPolicy.relock(100,99,300,false)||NativeAccessPolicy.relock(-1,100,0,false)||NativeAccessPolicy.delay(999)!=30)throw new AssertionError();
        System.out.println("NativeAccessPolicyTest OK");
    }
}
