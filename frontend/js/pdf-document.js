// PDF 1.4, fontes padrão WinAnsi, sem CDN ou dependência externa.
// Streams ASCII com textos hexadecimais; offsets xref em bytes ASCII.
const colors={blue:'0.11 0.28 0.60',green:'0.09 0.40 0.20',red:'0.68 0.11 0.11',ink:'0.12 0.16 0.22',gray:'0.35 0.40 0.47',pale:'0.94 0.96 0.98'};
const money=n=>(n/100).toLocaleString('pt-BR',{style:'currency',currency:'BRL'}).replace(/\u00a0/g,' ');
const clean=s=>String(s??'').normalize('NFC').replace(/[\u0000-\u001f\u007f-\u009f]/g,' ').replace(/[–—]/g,'-').replace(/[‘’]/g,"'").replace(/[“”]/g,'"').replace(/[^\x20-\x7e\xa0-\xff]/gu,'?');
const hex=s=>Array.from(clean(s),c=>c.charCodeAt(0).toString(16).padStart(2,'0')).join('');
// Conservative width estimate (Helvetica widest standard glyph < 1 em).
function wrap(s,width,size){const cap=Math.max(1,Math.floor(width/size)),out=[];let line='';for(let w of clean(s).split(/\s+/)){while(w.length>cap){if(line){out.push(line);line='';}out.push(w.slice(0,cap));w=w.slice(cap);}if(!w)continue;if(line.length+w.length+1>cap){out.push(line);line=w;}else line+=(line?' ':'')+w;}if(line||!out.length)out.push(line);return out;}
export function buildPDF({period,scope,family,generated,rows,model,detail,annual,monthIndex}){
 const W=595,H=842,M=40,R=W-M;let pages=[],ops=[],y=0;
 const text=(s,x,top,size=10,bold=false,color='ink')=>ops.push('BT /F'+(bold?2:1)+' '+size+' Tf '+colors[color]+' rg 1 0 0 1 '+x+' '+(H-top)+' Tm <'+hex(s)+'> Tj ET');
 const rect=(x,top,w,h,color)=>ops.push(colors[color]+' rg '+x+' '+(H-top-h)+' '+w+' '+h+' re f');
 const rule=top=>rect(M,top,R-M,0.7,'pale');
 function page(){if(ops.length)pages.push(ops.join('\n'));ops=[];rect(0,0,W,7,'blue');text('FINANCEIRO PRO',M,35,16,true,'blue');text('Relatório financeiro',M,53,10,false,'gray');text('Página '+(pages.length+1),R-75,35,10,false,'gray');rule(65);y=85;text('Documento privado | Dados registrados no ERP',M,H-25,9,false,'gray');}
 function ensure(h){if(y+h>H-48)page();}
 function paragraph(s,size=10,color='gray'){for(const l of wrap(s,R-M,size)){ensure(size+5);text(l,M,y,size,false,color);y+=size+5;}y+=3;}
 function heading(s){ensure(45);y+=8;text(s,M,y,13,true,'blue');y+=19;}
 function line(label,value,color='ink'){ensure(22);text(label,M,y,10);text(value,R-170,y,11,true,color);y+=19;}
 function rowHeader(){rect(M,y-13,R-M,19,'blue');ops.push('BT /F2 9 Tf 1 1 1 rg 1 0 0 1 '+(M+5)+' '+(H-y)+' Tm <'+hex('Vencimento / descrição')+'> Tj ET');for(const [x,s] of [[270,'Tipo / situação'],[393,'Valor (R$)']])ops.push('BT /F2 9 Tf 1 1 1 rg 1 0 0 1 '+x+' '+(H-y)+' Tm <'+hex(s)+'> Tj ET');y+=18;}
 page();paragraph('Período: '+period,12,'ink');paragraph('Abrangência: '+scope,11,'ink');if(family)paragraph('Família: '+family,11,'ink');paragraph('Emitido em: '+generated);heading('Resumo financeiro');
 const t=model.total;line('Receitas recebidas',money(t.income),'green');line('Despesas pagas',money(t.expense),'red');line('Balanço liquidado',money(model.balance),model.balance<0?'red':'green');line('Receitas pendentes',money(t.pendingIncome),'green');line('Despesas pendentes',money(t.pendingExpense),'red');const projected=model.balance+t.pendingIncome-t.pendingExpense;line('Balanço projetado',money(projected),projected<0?'red':'green');
 paragraph('Valores por vencimento e situação atual. Não incluem saldo anterior, transferências ou caixinhas. Faturas são representadas pelas compras, sem duplicar a baixa. Autoria indica cadastro, não pagador.');
 heading('Receitas e despesas liquidadas');const series=annual?model.months:[model.months[monthIndex]];const max=Math.max(1,...series.flatMap(m=>[m.income,m.expense]));ensure(122);const bw=(R-M)/series.length;
 series.forEach((m,i)=>{const x=M+i*bw+4,bar=Math.min(24,(bw-10)/2),a=m.income/max*73,b=m.expense/max*73;rect(x,y+76-a,bar,a,'green');rect(x+bar+2,y+76-b,bar,b,'red');text(annual?String(i+1).padStart(2,'0'):'Mês',x,y+90,9);});y+=105;paragraph('Verde: receitas | Vermelho: despesas',9);
 if(annual){heading('Demonstrativo mensal');for(let i=0;i<12;i++){ensure(20);const m=model.months[i];text(String(i+1).padStart(2,'0'),M,y,10,true);text(money(m.income),M+65,y,10,false,'green');text(money(m.expense),M+225,y,10,false,'red');text(money(m.income-m.expense),M+385,y,10,true,m.income<m.expense?'red':'green');y+=18;}}
 heading('Despesas pagas por categoria');if(!model.categories.length)paragraph('Nenhuma despesa paga no período.');for(const [cat,n] of model.categories){const lines=wrap(cat,300,10);for(let i=0;i<lines.length;i++){ensure(17);text(lines[i],M,y,10);if(i===0)text(money(n),R-150,y,10,true,'red');y+=15;}}
 if(detail){heading('Lançamentos detalhados');if(!rows.length)paragraph('Nenhum lançamento no período.');else{ensure(45);rowHeader();for(const t of rows){
 const desc=wrap(String(t.title||'Sem descrição')+' | '+String(t.category_name||'Sem categoria')+' | '+String(t.wallet_name||'')+(t.installment_info?' | '+t.installment_info:''),220,9);const status=(t.type==='income'?'Receita':'Despesa')+' / '+(t.status==='paid'?'Pago':'Pendente');let pos=0;
 while(pos<desc.length){if(y+35>H-48){page();rowHeader();}if(pos===0){text(String(t.due_date).split('-').reverse().join('/'),M+5,y,9,true);text(status,270,y,9);text(money(Math.round(Number(t.amount)*100)),393,y,10,true,t.type==='income'?'green':'red');y+=13;}else if(pos>0&&y===103){text('Continuação',M+5,y,9,true);y+=13;}while(pos<desc.length&&y+15<=H-48){text(desc[pos++],M+5,y,9);y+=12;}if(pos===desc.length){rule(y);y+=10;}}
 }}}
 pages.push(ops.join('\n'));const objects=['','<< /Type /Catalog /Pages 2 0 R >>','', '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>','<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>'];const kids=[];
 for(const stream of pages){const p=objects.length,c=p+1;kids.push(p+' 0 R');objects.push('<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents '+c+' 0 R >>','<< /Length '+stream.length+' >>\nstream\n'+stream+'\nendstream');}
 objects[2]='<< /Type /Pages /Count '+pages.length+' /Kids ['+kids.join(' ')+'] >>';
 let out='%PDF-1.4\n',offset=[0];for(let i=1;i<objects.length;i++){offset[i]=out.length;out+=i+' 0 obj\n'+objects[i]+'\nendobj\n';}const xref=out.length;out+='xref\n0 '+objects.length+'\n0000000000 65535 f \n';for(let i=1;i<objects.length;i++)out+=String(offset[i]).padStart(10,'0')+' 00000 n \n';out+='trailer\n<< /Size '+objects.length+' /Root 1 0 R >>\nstartxref\n'+xref+'\n%%EOF\n';return out;
}
