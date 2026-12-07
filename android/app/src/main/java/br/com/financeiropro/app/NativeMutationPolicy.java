package br.com.financeiropro.app;
final class NativeMutationPolicy {
    static boolean eligible(String type,String status,String wallet,String title,boolean protectedRow,long revision){
        return !protectedRow&&revision>=0&&("income".equals(type)||"expense".equals(type))&&("paid".equals(status)||"pending".equals(status))
            &&("Conta Principal".equals(wallet)||"Vale Alimentação".equals(wallet))&&title!=null
            &&!title.equals("Salário Mensal Automático")&&!title.equals("VA Automático")&&!title.startsWith("Salário Automático - ")&&!title.startsWith("VA Automático - ");
    }
    static boolean edit(String role,String user,String author,String status){return "admin".equals(role)||("member".equals(role)&&NativeIdentity.sameId(user,author)&&"pending".equals(status));}
    static boolean delete(String role,String user,String author,boolean locked){return "admin".equals(role)||("member".equals(role)&&NativeIdentity.sameId(user,author)&&!locked);}
    static boolean terminal(String result){return "conflict".equals(result)||"denied".equals(result);}
}
