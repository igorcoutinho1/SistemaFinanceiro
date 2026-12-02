import {fetchTransactions,monthRange} from './reports.js';
import {supabase} from './supabase.js';
import {formatBRL,setAmountTone} from './presentation.js';
import {shiftMonth,monthCells,calendarModel,plus} from './calendar-model.js';
const $=id=>document.getElementById(id);
const today=()=>new Intl.DateTimeFormat('sv-SE',{timeZone:'America/Sao_Paulo',year:'numeric',month:'2-digit',day:'2-digit'}).format(new Date());
const dateLabel=d=>new Intl.DateTimeFormat('pt-BR',{weekday:'long',day:'numeric',month:'long',year:'numeric',timeZone:'UTC'}).format(new Date(d+'T00:00:00Z'));
const monthLabel=m=>new Intl.DateTimeFormat('pt-BR',{month:'long',year:'numeric',timeZone:'UTC'}).format(new Date(m+'-01T00:00:00Z'));
const money=n=>formatBRL(n/100);
const node=(tag,txt='',cls='')=>{const n=document.createElement(tag);n.textContent=txt;if(cls)n.className=cls;return n;};
const ids=['cal-paid-income','cal-pending-income','cal-paid-expense','cal-pending-expense','cal-overdue','cal-net'];
const value=(id,n,tone=n)=>{$(id).textContent=money(n);setAmountTone($(id),tone);};
function button(txt,cb){const b=node('button',txt,'btn outline');b.type='button';b.addEventListener('click',cb);return b;}
async function readCards(group){let offset=0,all=[];while(true){const {data,error}=await supabase.from('credit_cards').select('id,bank_name,card_name').eq('financial_group_id',group).order('id').range(offset,offset+199);if(error)throw error;if(!data?.length)return all;all.push(...data);offset+=data.length;}}
export function setupCalendar({getGroupId,getUserId,onOpenMonth,onOpenInvoices}){
 let epoch=0,seq=0,rows=[],cards=new Map(),loadedMonth='',selected='',model=null,renderedGroup=null,renderedUser=null;
 const month=$('cal-month'),kind=$('cal-kind'),status=$('cal-status'),msg=$('cal-message'),content=$('cal-content'),grid=$('cal-grid'),detail=$('cal-detail');
 function clear(){rows=[];cards.clear();loadedMonth='';model=null;renderedGroup=null;renderedUser=null;grid.replaceChildren();detail.replaceChildren();$('cal-day-heading').textContent='';$('cal-title').textContent='';for(const id of ids){$(id).textContent='—';setAmountTone($(id),0);}content.hidden=true;}
 function reset(){epoch++;seq++;clear();selected=today();month.value=selected.slice(0,7);kind.value='all';status.value='all';msg.textContent='';$('cal-refresh').disabled=false;}
 function validView(){return renderedGroup===getGroupId()&&renderedUser===getUserId()&&loadedMonth===month.value;}
 function renderDetail(){
  detail.replaceChildren();$('cal-day-heading').textContent=dateLabel(selected);
  const d=model.days.get(selected);$('cal-open-month').disabled=!validView();
  if(!d){detail.append(node('p','Nenhum lançamento para este dia com os filtros selecionados.','report-muted'));return;}
  const sum=node('p','Receitas: '+money(d.income)+' · Despesas: '+money(d.expense),'report-muted');detail.append(sum);
  for(const e of d.events){
   const t=e.rows[0],invoice=e.kind==='invoice',item=node('article','','phase25-event'),head=node('div','','phase25-event-head'),title=invoice?'Fatura · '+(cards.get(e.cardId)||'Cartão vinculado'):String(t.title||'Sem descrição');
   const total=plus(e.paid,e.pending),v=node('strong',money(total));setAmountTone(v,e.kind==='income'?total:-total);
   head.append(node('h4',title),v);item.append(head);
   const state=e.pendingCount?(e.paidCount?'Parcialmente liquidada':e.overdue>0?'Em atraso':'Pendente'):(e.kind==='income'?'Recebido':'Pago');
   const badges=node('div','','phase25-tags');badges.append(node('span',state,e.overdue>0?'phase25-late':'report-muted'));
   if(invoice)badges.append(node('span',e.rows.length+' compra(s)/parcela(s)','report-muted'));
   else{badges.append(node('span',String(t.category_name||'Sem categoria')+' · '+String(t.wallet_name||'Carteira não informada'),'report-muted'));if(t.recurrence_id)badges.append(node('span','Recorrente','report-muted'));if(t.installment_info)badges.append(node('span','Parcela '+t.installment_info,'report-muted'));if(t.auto_debit)badges.append(node('span','Baixa automática','report-muted'));}
   item.append(badges);
   if(invoice){
    item.append(node('p','Pago: '+money(e.paid)+' · Pendente: '+money(e.pending),'report-muted'));
    const sub=node('details','','phase25-invoice-details');sub.append(node('summary','Ver compras incluídas no filtro'));
    const ul=node('ul');for(const x of e.rows){const li=node('li',String(x.title||'Compra')+' · '+money(Math.round(Number(x.amount)*100))+' · '+(x.status==='paid'?'Pago':'Pendente')+(x.installment_info?' · '+x.installment_info:''));ul.append(li);}sub.append(ul);item.append(sub);
    item.append(button('Abrir faturas do mês',()=>{if(validView())onOpenInvoices(selected.slice(0,7));}));
   }
   detail.append(item);
  }
 }
 function render(){
  if(!validView())return;const m=loadedMonth,now=today();model=calendarModel(rows,m,now,kind.value,status.value);
  if(!selected.startsWith(m+'-'))selected=now.startsWith(m+'-')?now:m+'-01';
  const t=model.totals;value('cal-paid-income',t.paidIncome);value('cal-pending-income',t.pendingIncome);value('cal-paid-expense',t.paidExpense,-t.paidExpense);value('cal-pending-expense',t.pendingExpense,-t.pendingExpense);value('cal-overdue',t.overdueExpense,-t.overdueExpense);value('cal-net',t.paidIncome-t.paidExpense);
  $('cal-title').textContent=monthLabel(m);$('cal-prev').disabled=m<='2000-01';$('cal-next').disabled=m>='2100-12';
  grid.replaceChildren();
  for(const name of ['Dom','Seg','Ter','Qua','Qui','Sex','Sáb'])grid.append(node('div',name,'phase25-weekday'));
  for(const date of monthCells(m)){
   if(!date){const empty=node('div','','phase25-empty');empty.setAttribute('aria-hidden','true');grid.append(empty);continue;}
   const d=model.days.get(date),b=node('button','','phase25-day');b.type='button';b.dataset.date=date;b.setAttribute('aria-pressed',String(date===selected));if(date===now)b.setAttribute('aria-current','date');
   const count=d?.events.length||0;b.setAttribute('aria-label',dateLabel(date)+', '+count+' evento(s)'+(d?.overdue?', com despesas em atraso':''));
   const top=node('span','','phase25-day-top');top.append(node('strong',String(Number(date.slice(-2)))));if(count)top.append(node('small',String(count),'phase25-count'));b.append(top);
   if(d){const marks=node('span','','phase25-marks');if(d.events.some(e=>e.kind==='income'))marks.append(node('span','R','phase25-income'));if(d.events.some(e=>e.kind==='expense'))marks.append(node('span','D','phase25-expense'));if(d.events.some(e=>e.kind==='invoice'))marks.append(node('span','F','phase25-expense'));if(d.overdue)marks.append(node('span','!','phase25-expense'));b.append(marks);
    const amounts=node('span','','phase25-day-amounts');if(d.income)amounts.append(node('span','+ '+money(d.income),'phase25-income'));if(d.expense)amounts.append(node('span','− '+money(d.expense),'phase25-expense'));b.append(amounts);
   }
   b.addEventListener('click',()=>{if(!validView())return;selected=date;for(const cell of grid.querySelectorAll('[data-date]'))cell.setAttribute('aria-pressed',String(cell.dataset.date===selected));renderDetail();});grid.append(b);
  }
  renderDetail();content.hidden=false;msg.textContent=t.count+' lançamento(s) nos filtros selecionados. Atualizado às '+new Date().toLocaleTimeString('pt-BR')+'.';
 }
 async function refresh(){
  const group=getGroupId(),user=getUserId(),m=month.value,e=epoch,v=++seq;if(!group||!user){clear();return;}
  const valid=()=>e===epoch&&v===seq&&group===getGroupId()&&user===getUserId()&&month.value===m;
  if(loadedMonth!==m||renderedGroup!==group||renderedUser!==user)clear();
  msg.textContent='Carregando calendário…';$('cal-refresh').disabled=true;
  try{
   if(!/^\d{4}-(0[1-9]|1[0-2])$/.test(m)||m<'2000-01'||m>'2100-12')throw Error('Selecione um mês entre 2000 e 2100.');
   const [data,cardRows]=await Promise.all([fetchTransactions(group,{...monthRange(m),columns:'id,due_date,type,status,amount,title,category_name,wallet_name,card_id,card_reference_date,recurrence_id,installment_info,auto_debit'}),readCards(group)]);
   if(!valid())return;rows=data;cards=new Map(cardRows.map(c=>[c.id,c.bank_name+' · '+c.card_name]));loadedMonth=m;renderedGroup=group;renderedUser=user;render();
  }catch(err){if(valid()){clear();msg.textContent='Não foi possível carregar o calendário: '+(err?.message||'erro inesperado');}}finally{if(valid())$('cal-refresh').disabled=false;}
 }
 function changeMonth(m){if(m<'2000-01'||m>'2100-12')return;month.value=m;selected=today().startsWith(m+'-')?today():m+'-01';void refresh();}
 $('cal-prev').addEventListener('click',()=>{if(month.value)changeMonth(shiftMonth(month.value,-1));});$('cal-next').addEventListener('click',()=>{if(month.value)changeMonth(shiftMonth(month.value,1));});
 $('cal-today').addEventListener('click',()=>changeMonth(today().slice(0,7)));month.addEventListener('change',()=>void refresh());$('cal-refresh').addEventListener('click',()=>void refresh());
 for(const el of [kind,status])el.addEventListener('change',()=>{if(validView())render();});
 $('cal-open-month').addEventListener('click',()=>{if(validView())onOpenMonth(selected);});
 reset();return {reset,refresh,refreshIfVisible:()=> $('view-calendar').style.display!=='none'?refresh():Promise.resolve()};
}
