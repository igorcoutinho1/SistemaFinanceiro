package br.com.financeiropro.app;
final class NativeIdentityTest {
    private static final String U="11111111-1111-4111-8111-111111111111",V="22222222-2222-4222-8222-222222222222",A="aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",B="bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb";
    static void check(boolean b){if(!b)throw new AssertionError("Identity isolation failure");}
    public static void main(String[] args){
        check(NativeIdentity.membership(U,U,null,A,"admin"));
        check(NativeIdentity.membership(V,V,null,A,"member"));
        check(NativeIdentity.membership(V,V,null,B,"admin"));
        check(NativeIdentity.membership(U,U,A,A,"member"));
        check(!NativeIdentity.membership(U,V,A,A,"member"));
        check(!NativeIdentity.membership(U,U,A,B,"admin"));
        check(!NativeIdentity.membership(U,U,A,A,"owner"));
        check(!NativeIdentity.membership(U,U,null,null,"member"));
        check(NativeIdentity.owned(U,A,U,A));
        check(!NativeIdentity.owned(U,A,V,A));
        check(!NativeIdentity.owned(U,A,U,B));
        check(!NativeIdentity.owned("x",A,"x",A));
        check(!NativeIdentity.sameId(null,null));
        check(!NativeIdentity.validId("1-1-1-1-1"));
        check(NativeIdentity.familyCode(A).equals("AAAAAAAA-AAAA"));
        check(!NativeIdentity.familyCode(A).equals(NativeIdentity.familyCode(B)));
        System.out.println("PASS: 16 identity and family isolation model checks");
    }
}
