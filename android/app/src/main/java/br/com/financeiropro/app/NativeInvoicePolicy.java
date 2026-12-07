package br.com.financeiropro.app;
import java.time.LocalDate;
import java.time.YearMonth;
import java.math.BigDecimal;
final class NativeInvoicePolicy {
 static LocalDate due(LocalDate purchase,int close,int due,int offset){
  if(close<1||close>31||due<1||due>31||offset<0||offset>359)throw new IllegalArgumentException("Ciclo inválido.");
  YearMonth m=YearMonth.from(purchase);
  if(purchase.isAfter(m.atDay(Math.min(close,m.lengthOfMonth()))))m=m.plusMonths(1);
  m=m.plusMonths(offset);LocalDate c=m.atDay(Math.min(close,m.lengthOfMonth())),d=m.atDay(Math.min(due,m.lengthOfMonth()));
  if(!d.isAfter(c)){m=m.plusMonths(1);d=m.atDay(Math.min(due,m.lengthOfMonth()));}return d;
 }
 static BigDecimal total(BigDecimal per,int count){if(count<1||count>360)throw new IllegalArgumentException("De 1 a 360 parcelas.");return per.multiply(BigDecimal.valueOf(count));}
 static String extension(String mime,byte[] bytes){
  if(bytes==null||bytes.length==0||bytes.length>10*1024*1024)throw new IllegalArgumentException("Comprovante de até 10 MB.");
  if("application/pdf".equals(mime)&&bytes.length>=5&&bytes[0]==37&&bytes[1]==80&&bytes[2]==68&&bytes[3]==70&&bytes[4]==45)return "pdf";
  if("image/jpeg".equals(mime)&&bytes.length>=3&&(bytes[0]&255)==255&&(bytes[1]&255)==216&&(bytes[2]&255)==255)return "jpg";
  if("image/png".equals(mime)&&bytes.length>=8&&(bytes[0]&255)==137&&bytes[1]==80&&bytes[2]==78&&bytes[3]==71&&bytes[4]==13&&bytes[5]==10&&bytes[6]==26&&bytes[7]==10)return "png";
  if("image/webp".equals(mime)&&bytes.length>=12&&bytes[0]==82&&bytes[1]==73&&bytes[2]==70&&bytes[3]==70&&bytes[8]==87&&bytes[9]==69&&bytes[10]==66&&bytes[11]==80)return "webp";
  throw new IllegalArgumentException("Selecione PDF, JPG, PNG ou WEBP válido.");
 }
}
