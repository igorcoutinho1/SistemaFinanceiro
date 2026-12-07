package br.com.financeiropro.app;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Locale;
final class NativeAdminPolicy {
    static final String[] TABLES={"all","transactions","memberships","family_invites","category_budgets","card_settings","credit_cards","wallet_movements","savings_goals","savings_movements","recurring_expenses"};
    static final String[] LABELS={"Todos os módulos","Lançamentos","Integrantes","Convites","Orçamentos","Cartão antigo","Cartões","Carteiras","Caixinhas","Movimentações de caixinhas","Despesas recorrentes"};
    static final String[] OPERATIONS={"all","INSERT","UPDATE","DELETE"};
    static final String[] OP_LABELS={"Todas as operações","Inclusão","Alteração","Exclusão"};
    static final String[] FIELDS={"title","category_name","card_name","member_label","wallet_name","amount","type","status","due_date","role","monthly_limit","frequency","state","active","auto_debit","close_day","due_day","target_amount"};
    static boolean admin(String role){return "admin".equals(role);}
    static boolean canRemove(String role,String self,String target,String targetRole){return admin(role)&&"member".equals(targetRole)&&self!=null&&!self.isEmpty()&&target!=null&&!target.isEmpty()&&!self.equals(target);}
    static boolean table(String t){return Arrays.asList(TABLES).contains(t);}
    static boolean operation(String op){return Arrays.asList(OPERATIONS).contains(op);}
    static int offset(int page){if(page<0||page>1999)throw new IllegalArgumentException("Página inválida.");return page*50;}
    static boolean invite(String code){return code!=null&&code.matches("FAM-[0-9A-F]{12}");}
    static String newInvite(){byte[] random=new byte[6];new SecureRandom().nextBytes(random);StringBuilder out=new StringBuilder("FAM-");for(byte b:random)out.append(String.format(Locale.ROOT,"%02X",b&255));return out.toString();}
    static String safe(String value){if(value==null)return "";String s=value.replaceAll("[\\p{Cc}\\p{Cf}]"," ");return s.length()>240?s.substring(0,240):s;}
    static String tableLabel(String t){int i=Arrays.asList(TABLES).indexOf(t);return i<0?safe(t):LABELS[i];}
    static String operationLabel(String op){int i=Arrays.asList(OPERATIONS).indexOf(op);return i<0?safe(op):OP_LABELS[i];}
}
