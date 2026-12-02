import {fetchTransactions,monthRange} from './reports.js';
import {supabase} from './supabase.js';
import {setAmountTone,formatBRL} from './presentation.js';
import {shiftMonth,analyze,summarize,categoryKey,cents} from './intelligence-model.js';
const $=id=>document.getElementById(id);
const money=n=>formatBRL(n/100);
const pct=n=>n.toLocaleString('pt-BR',{minimumFractionDigits:1,maximumFractionDigits:1})+'%';
const label=m=>new Intl.DateTimeFormat('pt-BR',{month:'short',year:'numeric',timeZone:'UTC'}).format(new Date(m+'-01T00:00:00Z'));
const todayMonth=()=>new Intl.DateTimeFormat('sv-SE',{year:'numeric',month:'2-digit',timeZone:'America/Sao_Paulo'}).format(new Date());
const node=(tag,txt='',cls='')=>{const n=document.createElement(tag);n.textContent=txt;if(cls)n.className=cls;return n;};
const ids=['intel-income','intel-expense','intel-balance','intel-rate','intel-pending','intel-projected','intel-year-income','intel-year-expense','intel-year-balance'];
const lists=['intel-trend','intel-table','intel-categories','intel-tips','intel-forecast','intel-budgets'];
function value(id,n,tone=n){$(id).textContent=money(n);setAmountTone($(id),tone);}
function line(parent,name,n,tone=n){const el=node('div','','phase23-line'),v=node('strong',money(n));setAmountTone(v,tone);el.append(node('span',name),v);parent.append(el);}
function tip(title,body){const el=node('li','','phase23-tip');el.append(node('strong',title),node('p',body));$('intel-tips').append(el);}
function bar(n,max,cls){const e=node('div','','annual-bar '+cls);e.style.height=Math.max(0,Math.min(100,n/Math.max(1,max)*100))+'%';return e;}
async function readBudgets(group){let offset=0,all=[];while(true){const {data,error}=await supabase.from('category_budgets').select('id,category_name,monthly_limit').eq('financial_group_id',group).order('id').range(offset,offset+199);if(error)throw error;if(!data.length)return all;all.push(...data);offset+=data.length;}}
function render(r,future,budgets,selected,current){
 const {focus:b,previous:p,year,prior,trend}=r;
 for(const id of lists)$(id).replaceChildren();
 value('intel-income',b.income);value('intel-expense',b.expense,-b.expense);value('intel-balance',b.balance);value('intel-pending',b.pendingExpense,-b.pendingExpense);value('intel-projected',b.projected);
 $('intel-rate').textContent=r.rate===null?'—':pct(r.rate);setAmountTone($('intel-rate'),r.rate??0);
 value('intel-year-income',year.income);value('intel-year-expense',year.expense,-year.expense);value('intel-year-balance',year.income-year.expense);
 $('intel-note').textContent=r.closed?'Mês encerrado no calendário; dados conforme registros no ERP.':'Mês em andamento; comparações de crescimento com meses completos não são exibidas.';
 $('intel-coverage').textContent=label(trend[0].month)+' a '+label(selected)+' · '+year.coverage+'/12 meses com registros liquidados.';
 $('intel-compare').textContent=r.monthlyComparable&&p.expense>0?'Despesas pagas: '+pct((b.expense-p.expense)/p.expense*100)+' frente ao mês anterior.':'Comparação mensal indisponível: mês atual, ausência de registros liquidados ou base anterior igual a zero.';
 $('intel-annual-compare').textContent=r.annualComparable&&prior.expense>0?'Despesas pagas: '+pct((year.expense-prior.expense)/prior.expense*100)+' frente aos 12 meses anteriores.':'Comparação anual requer 24 meses com registros liquidados, base anterior positiva e mês encerrado.';
 const max=Math.max(1,...trend.flatMap(m=>[m.income,m.expense]));
 for(const m of trend){const e=node('div','','annual-month'),bars=node('div','','annual-bar-pair');e.title=label(m.month)+': '+(m.count?money(m.income)+' / '+money(m.expense):'Sem registros');bars.append(bar(m.income,max,'annual-income'),bar(m.expense,max,'annual-expense'));e.append(bars,node('span',label(m.month)));$('intel-trend').append(e);
  const tr=node('tr'),th=node('th',label(m.month));th.scope='row';tr.append(th);
  for(const [n,tone] of [[m.income,m.income],[m.expense,-m.expense],[m.balance,m.balance],[m.cumulative,m.cumulative]]){const td=node('td',m.count?money(n):'—');if(m.count)setAmountTone(td,tone);tr.append(td);}tr.append(node('td',m.count?String(m.count):'Sem registros'));$('intel-table').append(tr);
 }
 for(const c of b.categories.slice(0,10)){const e=node('div','','phase23-category'),h=node('div','','phase23-line');h.append(node('span',c.label),node('strong',money(c.value)+' · '+pct(c.value/Math.max(1,b.expense)*100),'val-expense'));const track=node('div','','chart-bar-bg'),fill=node('div','','chart-bar-fill');fill.style.width=c.value/Math.max(1,b.expense)*100+'%';track.append(fill);e.append(h,track);$('intel-categories').append(e);}
 if(!b.categories.length)$('intel-categories').append(node('p','Nenhuma despesa paga registrada.','report-muted'));
 if(!b.count)tip('Ainda não há lançamentos','Ausência de registros não significa ausência de gastos reais.');
 else{
  if(b.income===0)tip('Receita liquidada não registrada','A taxa de economia não pode ser calculada sem receitas liquidadas.');
  else if(b.balance<0)tip('Despesas superiores às receitas',money(-b.balance)+' de diferença. Confira os compromissos antes de assumir novas despesas.');
  else tip('Resultado do mês','Balanço registrado de '+money(b.balance)+'. Não equivale ao saldo bancário.');
  if(b.pendingExpense>0)tip('Contas pendentes',money(b.pendingExpense)+' ainda pendentes no mês. Confira os vencimentos.');
  if(b.projected<0)tip('Projeção mensal negativa','Se todas as pendências forem liquidadas, o balanço será '+money(b.projected)+', sem saldo anterior.');
  if(b.categories.length&&b.expense>0){const c=b.categories[0];tip('Maior categoria de despesas',c.label+' representa '+pct(c.value/b.expense*100)+' dos gastos pagos. Uma redução hipotética de 10% equivaleria a '+money(Math.round(c.value*.1))+', se viável. Preserve despesas essenciais.');}
  if(r.monthlyComparable&&b.expense>p.expense)tip('Aumento nas despesas',money(b.expense-p.expense)+' a mais que no mês anterior. Confira gastos pontuais e sazonais.');
  if(b.recurring>0)tip('Despesas recorrentes',money(b.recurring)+' em despesas pagas vinculadas às programações. Revise contratos e serviços sem uso.');
 }
 if(budgets===null)$('intel-budgets').append(node('p','Metas indisponíveis nesta consulta.','report-muted'));
 else if(selected!==current)$('intel-budgets').append(node('p','Metas são analisadas apenas no mês atual, pois não há histórico de limites.','report-muted'));
 else{const unique=new Map();for(const x of budgets)unique.set(categoryKey(x.category_name),x);for(const [k,x] of unique){const limit=cents(x.monthly_limit),spent=b.categories.find(c=>c.key===k)?.value||0,e=node('div','','phase23-budget');e.append(node('strong',x.category_name));line(e,'Pago',spent,-spent);line(e,'Meta mensal',limit,0);line(e,spent>limit?'Excedido':'Restante',Math.abs(limit-spent),limit-spent);$('intel-budgets').append(e);if(spent>limit)tip('Meta excedida',x.category_name+': '+money(spent-limit)+' acima da meta mensal.');}if(!unique.size)$('intel-budgets').append(node('p','Nenhuma meta cadastrada.','report-muted'));}
 for(const m of future){const e=node('div','','phase23-forecast-card');e.append(node('h4',label(m.month)));if(!m.count)e.append(node('p','Sem lançamentos registrados.','report-muted'));else{line(e,'Receitas pendentes',m.pendingIncome);line(e,'Despesas pendentes',m.pendingExpense,-m.pendingExpense);line(e,'Receitas liquidadas',m.income);line(e,'Despesas liquidadas',m.expense,-m.expense);line(e,'Balanço previsto',m.projected);}$('intel-forecast').append(e);}
}
export function setupIntelligence({getGroupId,getUserId}){
 let epoch=0,seq=0,renderedKey='';const month=$('intel-month'),msg=$('intel-msg'),panel=$('intel-content');
 function clear(){renderedKey='';for(const id of ids){$(id).textContent='—';setAmountTone($(id),0);}for(const id of lists)$(id).replaceChildren();for(const id of ['intel-note','intel-coverage','intel-compare','intel-annual-compare'])$(id).textContent='';panel.hidden=true;}
 function reset(){epoch++;seq++;clear();msg.textContent='';month.max=todayMonth();month.value=month.max;$('intel-refresh').disabled=false;}
 function visible(){return $('view-intelligence').style.display!=='none';}
 async function refresh(){const group=getGroupId(),user=getUserId(),g=epoch,v=++seq,current=todayMonth(),selected=month.value;month.max=current;if(!group||!user){clear();return;}const valid=()=>g===epoch&&v===seq&&group===getGroupId()&&user===getUserId()&&selected===month.value;
 const key=group+'|'+user+'|'+selected+'|'+current;if(renderedKey!==key)clear();
 msg.textContent='Atualizando análise…';$('intel-refresh').disabled=true;
 try{if(!/^\d{4}-(0[1-9]|1[0-2])$/.test(selected)||selected<'2020-01'||selected>current)throw Error('Escolha um mês de 2020 até o atual.');
 const columns='id,due_date,type,status,amount,category_name,recurrence_id';
 const [rows,future,budgets]=await Promise.all([fetchTransactions(group,{from:shiftMonth(selected,-23)+'-01',before:monthRange(selected).before,columns}),fetchTransactions(group,{from:shiftMonth(current,1)+'-01',before:shiftMonth(current,4)+'-01',columns}),selected===current?readBudgets(group).catch(()=>null):Promise.resolve([])]);
 if(!valid())return;render(analyze(rows,selected,current),summarize(future,[1,2,3].map(n=>shiftMonth(current,n))),budgets,selected,current);renderedKey=key;panel.hidden=false;msg.textContent='Atualizado às '+new Date().toLocaleTimeString('pt-BR')+'. Dados conforme vencimentos e status do ERP.';
 }catch(e){if(valid()){clear();msg.textContent='Falha ao carregar análise: '+(e?.message||'erro inesperado');}}finally{if(valid())$('intel-refresh').disabled=false;}}
 month.addEventListener('change',()=>void refresh());$('intel-refresh').addEventListener('click',()=>void refresh());reset();return {reset,refresh,refreshIfVisible:()=>visible()?refresh():Promise.resolve()};
}
