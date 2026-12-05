package br.com.financeiropro.app;
import java.math.BigDecimal;
final class NativeHistoryPolicy {
    static final int PAGE_SIZE=50,MAX_PAGE=1999;
    static String term(String input){String s=input.trim();if(s.codePointCount(0,s.length())>200)throw new IllegalArgumentException("Pesquisa de até 200 caracteres.");return s;}
    static BigDecimal amount(String input){
        String s=input.trim().replaceFirst("(?i)^R\\$\\s*","");
        if(s.matches("[0-9]{1,3}(\\.[0-9]{3})+(,[0-9]{1,2})?"))s=s.replace(".","").replace(',','.');
        else if(s.matches("[0-9]+([,.][0-9]{1,2})?"))s=s.replace(',','.');
        else return null;
        try{BigDecimal n=new BigDecimal(s);return n.signum()>0&&n.compareTo(new BigDecimal("1000000000"))<=0?n:null;}catch(NumberFormatException e){return null;}
    }
    static boolean type(String s){return "all".equals(s)||"income".equals(s)||"expense".equals(s);}
    static boolean status(String s){return "all".equals(s)||"paid".equals(s)||"pending".equals(s);}
    static int offset(int page){if(page<0||page>MAX_PAGE)throw new IllegalArgumentException("Página inválida");return page*PAGE_SIZE;}
}
