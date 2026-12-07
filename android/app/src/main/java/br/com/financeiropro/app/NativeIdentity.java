package br.com.financeiropro.app;
import java.util.UUID;

/** Pure validation for authenticated identity, membership and local ownership. */
final class NativeIdentity {
    static boolean validId(String s){
        if(s==null)return false;
        try{return UUID.fromString(s).toString().equals(s);}catch(IllegalArgumentException e){return false;}
    }
    static boolean sameId(String a,String b){return validId(a)&&validId(b)&&a.equals(b);}
    static boolean validRole(String role){return "admin".equals(role)||"member".equals(role);}
    static boolean membership(String user,String memberUser,String expectedGroup,String actualGroup,String role){
        return sameId(user,memberUser)&&validId(actualGroup)&&validRole(role)&&(expectedGroup==null||sameId(expectedGroup,actualGroup));
    }
    static boolean owned(String user,String group,String owner,String operationGroup){
        return sameId(user,owner)&&sameId(group,operationGroup);
    }
    static String familyCode(String group){
        return validId(group)?group.substring(0,8).toUpperCase(java.util.Locale.ROOT)+"-"+group.substring(32).toUpperCase(java.util.Locale.ROOT):"Não validada";
    }
}
