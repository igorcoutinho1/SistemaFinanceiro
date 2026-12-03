package br.com.financeiropro.app;
final class NativeMutationPolicyTest {
 static final String U="11111111-1111-4111-8111-111111111111", V="22222222-2222-4222-8222-222222222222";
 static void check(boolean ok){if(!ok)throw new AssertionError("Mutation policy failure");}
 public static void main(String[] args){
  check(NativeMutationPolicy.edit("admin",U,V,"paid"));
  check(NativeMutationPolicy.edit("member",U,U,"pending"));
  check(!NativeMutationPolicy.edit("member",U,V,"pending"));
  check(!NativeMutationPolicy.edit("member",U,U,"paid"));
  check(!NativeMutationPolicy.edit("unknown",U,U,"pending"));
  check(NativeMutationPolicy.delete("admin",U,V,true));
  check(NativeMutationPolicy.delete("member",U,U,false));
  check(!NativeMutationPolicy.delete("member",U,U,true));
  check(!NativeMutationPolicy.delete("member",U,V,false));
  check(NativeMutationPolicy.eligible("expense","pending","Conta Principal","Mercado",false,0));
  check(!NativeMutationPolicy.eligible("expense","pending","Conta Principal","Mercado",true,0));
  check(!NativeMutationPolicy.eligible("expense","pending","Conta Principal","Mercado",false,-1));
  check(!NativeMutationPolicy.eligible("income","pending","Conta Principal","VA Automático",false,0));
  check(!NativeMutationPolicy.eligible("expense","pending","Cartão de Crédito","Mercado",false,0));
  check(NativeMutationPolicy.terminal("conflict")&&NativeMutationPolicy.terminal("denied")&&!NativeMutationPolicy.terminal("applied"));
  System.out.println("PASS: 15 mutation permission checks");
 }
}
