package br.com.financeiropro.app;
import android.content.Context;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

final class NativeReportExport {
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd/MM/yyyy",NativeReport.BR);
    static void cleanup(Context c,boolean all){
        File dir=new File(c.getCacheDir(),"reports");File[] files=dir.listFiles();if(files!=null)for(File f:files)if(f.isFile()&&f.getName().matches("financeiro-[a-f0-9-]+\\.(pdf|csv)")&&(all||System.currentTimeMillis()-f.lastModified()>24*60*60*1000L))f.delete();
    }
    static File create(Context context,NativeReport report,NativeReport.Criteria criteria) throws Exception{
        cleanup(context,false);
        File dir=new File(context.getCacheDir(),"reports");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Cache indisponível");
        File file=new File(dir,"financeiro-"+UUID.randomUUID()+"."+criteria.format);
        boolean ok=false;try{
            if("csv".equals(criteria.format))csv(file,report,criteria);else pdf(file,report,criteria);
            if(file.length()==0||file.length()>25*1024*1024L)throw new IOException("Relatório excede o limite");ok=true;return file;
        }finally{if(!ok)file.delete();}
    }
    private static String scope(NativeReport.Criteria c){return "me".equals(c.scope)?"Meus lançamentos":"author".equals(c.scope)?"Autor: "+c.author:"Toda a família";}
    private static void line(Writer out,String... cells)throws IOException{
        for(int i=0;i<cells.length;i++){if(i>0)out.write(';');out.write(NativeReport.csvText(cells[i]));}out.write("\r\n");
    }
    private static void numeric(Writer out,String prefix,NativeReport.Totals t)throws IOException{
        out.write(prefix);for(java.math.BigDecimal n:Arrays.asList(t.income,t.expense,t.pendingIncome,t.pendingExpense,t.balance())){out.write(';');out.write(NativeReport.decimal(n));}out.write("\r\n");
    }
    private static void csv(File file,NativeReport r,NativeReport.Criteria c)throws IOException{
        try(Writer out=new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file),StandardCharsets.UTF_8))){
            out.write('\uFEFF');
            if(c.detail){
                line(out,"Data/Vencimento","Tipo","Status","Descrição","Categoria","Carteira","Autor","Parcela","Valor (R$)");
                for(NativeReport.Entry e:r.entries){
                    String[] fields={DATE.format(e.day),"income".equals(e.type)?"Receita":"Despesa","paid".equals(e.status)?"Liquidado":"Pendente",e.title,e.category,e.wallet,e.author,e.installment};
                    for(String s:fields){out.write(NativeReport.csvText(s));out.write(';');}out.write(NativeReport.decimal(e.amount));out.write("\r\n");
                }
            }else{
                line(out,"Agrupamento","Item","Receitas liquidadas","Despesas liquidadas","Receitas pendentes","Despesas pendentes","Resultado liquidado");
                numeric(out,"\"Total\";"+NativeReport.csvText(DATE.format(c.from)+" a "+DATE.format(c.before.minusDays(1))+" - "+scope(c)),r.total);
                for(Map.Entry<String,NativeReport.Totals> e:r.months.entrySet())numeric(out,"\"Mês\";"+NativeReport.csvText(e.getKey()),e.getValue());
                for(Map.Entry<String,NativeReport.Totals> e:r.categories.entrySet())numeric(out,"\"Categoria\";"+NativeReport.csvText(e.getKey()),e.getValue());
                for(Map.Entry<String,NativeReport.Totals> e:r.wallets.entrySet())numeric(out,"\"Carteira\";"+NativeReport.csvText(e.getKey()),e.getValue());
                for(Map.Entry<String,NativeReport.Totals> e:r.authors.entrySet())numeric(out,"\"Autor\";"+NativeReport.csvText(r.authorLabel(e.getKey())),e.getValue());
            }
        }
    }
    private static final class Pages {
        final PdfDocument doc;PdfDocument.Page page; Canvas canvas; final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        int number=0,y;final String period;
        Pages(PdfDocument doc,String period){this.doc=doc;this.period=period;next();}
        void next(){
            finish();page=doc.startPage(new PdfDocument.PageInfo.Builder(595,842,++number).create());canvas=page.getCanvas();
            paint.setColor(Color.rgb(25,50,76));paint.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));paint.setTextSize(20);
            canvas.drawText("Financeiro PRO",36,40,paint);paint.setTextSize(10);paint.setTypeface(Typeface.DEFAULT);
            canvas.drawText(period,36,58,paint);paint.setColor(Color.rgb(195,205,215));canvas.drawLine(36,68,559,68,paint);y=89;
        }
        void finish(){if(page==null)return;paint.setColor(Color.DKGRAY);paint.setTypeface(Typeface.DEFAULT);paint.setTextSize(9);canvas.drawText("Financeiro PRO  |  Página "+number,36,816,paint);doc.finishPage(page);page=null;}
        void text(String raw,int size,boolean bold,int color){
            String s=raw==null?"":raw.replaceAll("[\\p{Cc}\\p{Cf}]"," ");if(s.isEmpty())s=" ";
            while(!s.isEmpty()){
                if(y>778)next();
                paint.setColor(color);paint.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));paint.setTextSize(size);
                int count=paint.breakText(s,true,523,null);if(count<=0)count=1;
                if(count<s.length()&&Character.isHighSurrogate(s.charAt(count-1)))count=Math.max(1,count-1);
                int space=s.lastIndexOf(' ',count-1);if(count<s.length()&&space>count/2)count=space;
                canvas.drawText(s.substring(0,count),36,y,paint);y+=size+6;s=s.substring(count).trim();
            }
        }
        void head(String title){if(y>735)next();y+=9;text(title,14,true,Color.rgb(25,50,76));}
    }
    private static String money(java.math.BigDecimal n){return NumberFormat.getCurrencyInstance(NativeReport.BR).format(n);}
    private static void totals(Pages p,String label,NativeReport.Totals t){
        p.text(label,11,true,Color.DKGRAY);
        p.text("Receitas: "+money(t.income)+"   |   Despesas: "+money(t.expense)+"   |   Resultado: "+money(t.balance()),10,false,Color.DKGRAY);
        p.text("A receber: "+money(t.pendingIncome)+"   |   A pagar: "+money(t.pendingExpense),10,false,Color.DKGRAY);
    }
    private static void pdf(File file,NativeReport r,NativeReport.Criteria c)throws IOException{
        PdfDocument doc=new PdfDocument();Pages p=null;
        try{
            String period=DATE.format(c.from)+" a "+DATE.format(c.before.minusDays(1));
            p=new Pages(doc,"Relatório financeiro  |  "+period);
            p.text(scope(c),13,true,Color.DKGRAY);
            p.text("Gerado em "+ZonedDateTime.now(ZoneId.of("America/Sao_Paulo")).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))+" (Brasília)  |  "+r.entries.size()+" lançamentos",10,false,Color.DKGRAY);
            p.text("Regime por vencimento. Resultado inclui somente liquidados; não representa saldo bancário ou patrimônio. Agrupamentos são visões alternativas, não devem ser somados entre si.",10,false,Color.DKGRAY);
            p.head("Resumo do período");totals(p,"Total",r.total);
            p.head("Comparativo mensal");for(Map.Entry<String,NativeReport.Totals> e:r.months.entrySet())totals(p,e.getKey(),e.getValue());
            p.head("Por categoria");for(Map.Entry<String,NativeReport.Totals> e:r.categories.entrySet())totals(p,e.getKey(),e.getValue());
            p.head("Por carteira");for(Map.Entry<String,NativeReport.Totals> e:r.wallets.entrySet())totals(p,e.getKey(),e.getValue());
            p.head("Por integrante (autor do lançamento)");for(Map.Entry<String,NativeReport.Totals> e:r.authors.entrySet())totals(p,r.authorLabel(e.getKey()),e.getValue());
            if(c.detail){p.head("Lançamentos detalhados");for(NativeReport.Entry e:r.entries){
                p.text(DATE.format(e.day)+"  |  "+("income".equals(e.type)?"Receita":"Despesa")+"  |  "+("paid".equals(e.status)?"Liquidado":"Pendente")+"  |  "+money(e.amount),10,true,Color.DKGRAY);
                p.text(e.title+"  |  "+e.category+"  |  "+e.wallet+"  |  "+e.author+(e.installment.isEmpty()?"":"  |  "+e.installment),10,false,Color.DKGRAY);
            }}
            p.finish();try(OutputStream out=new FileOutputStream(file)){doc.writeTo(out);}
        }finally{try{if(p!=null)p.finish();}finally{doc.close();}}
    }
}
