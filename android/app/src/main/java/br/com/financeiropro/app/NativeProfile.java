package br.com.financeiropro.app;
final class NativeProfile {
 static String clean(String value){if(value==null)return "";String s=value.trim();return s.isEmpty()||"null".equalsIgnoreCase(s)||"undefined".equalsIgnoreCase(s)?"":s;}
 static String display(String full,String label,String email){for(String v:new String[]{full,label,email}){String s=clean(v);if(!s.isEmpty())return s;}return "Integrante";}
}
