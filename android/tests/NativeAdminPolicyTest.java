package br.com.financeiropro.app;
final class NativeAdminPolicyTest{
 public static void main(String[] args){
  if(!NativeAdminPolicy.canRemove("admin","a","b","member")||NativeAdminPolicy.canRemove("admin","a","a","member")||NativeAdminPolicy.canRemove("admin","a","b","admin")||NativeAdminPolicy.canRemove("member","a","b","member"))throw new AssertionError("roles");
  if(!NativeAdminPolicy.invite(NativeAdminPolicy.newInvite())||NativeAdminPolicy.invite("FAM-123")||NativeAdminPolicy.invite("FAM-abcdef123456"))throw new AssertionError("invite");
  if(!NativeAdminPolicy.table("transactions")||NativeAdminPolicy.table("transactions&x")||!NativeAdminPolicy.operation("DELETE")||NativeAdminPolicy.operation("all&x")||NativeAdminPolicy.offset(2)!=100)throw new AssertionError("filters");
  try{NativeAdminPolicy.offset(2000);throw new AssertionError();}catch(IllegalArgumentException expected){}
  if(!"a b".equals(NativeAdminPolicy.safe("a\nb"))||NativeAdminPolicy.safe(new String(new char[500]).replace('\0','a')).length()!=240)throw new AssertionError("safe");
  System.out.println("NativeAdminPolicyTest OK");
 }
}
