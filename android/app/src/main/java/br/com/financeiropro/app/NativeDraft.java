package br.com.financeiropro.app;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Validation shared by form and queue. Monetary input accepts decimal comma or dot, never grouping. */
final class NativeDraft {
    final String type,status,date,title,category,wallet;
    final BigDecimal amount;
    NativeDraft(String type,String status,String date,String amount,String title,String category,String wallet){
        this.type=type;this.status=status;this.date=date;this.title=title.trim();this.category=category.trim().isEmpty()?"Geral":category.trim();this.wallet=wallet;
        if(!("income".equals(type)||"expense".equals(type))||!("pending".equals(status)||"paid".equals(status)))throw new IllegalArgumentException("Tipo ou situação inválida.");
        if(!("Conta Principal".equals(wallet)||"Vale Alimentação".equals(wallet)))throw new IllegalArgumentException("Carteira inválida.");
        if(this.title.isEmpty()||this.title.length()>160||this.category.length()>100)throw new IllegalArgumentException("Descrição: 1 a 160 caracteres. Categoria: até 100.");
        if(this.title.equals("Salário Mensal Automático")||this.title.equals("VA Automático")||this.title.startsWith("Salário Automático - ")||this.title.startsWith("VA Automático - "))throw new IllegalArgumentException("Use uma descrição diferente dos lançamentos automáticos.");
        if(!amount.trim().matches("[0-9]{1,10}([,.][0-9]{1,2})?"))throw new IllegalArgumentException("Informe um valor positivo com até duas casas decimais, sem separador de milhares.");
        this.amount=new BigDecimal(amount.trim().replace(',','.')).setScale(2);
        if(this.amount.signum()<=0||this.amount.compareTo(new BigDecimal("1000000000"))>0)throw new IllegalArgumentException("Valor fora do limite permitido.");
        try{LocalDate d=LocalDate.parse(date);if(d.isBefore(LocalDate.of(2020,1,1))||d.isAfter(LocalDate.of(2100,12,31)))throw new IllegalArgumentException();}catch(Exception e){throw new IllegalArgumentException("Data inválida. Use o calendário.");}
    }
}
