import {supabase} from './supabase.js';
import {formatBRL,setAmountTone} from './presentation.js';
import {limitMetrics,monthlySeries,toCents} from './card-limits-model.js';
const $=id=>document.getElementById(id);
const money=n=>formatBRL(n/100);
const node=(tag,txt='',cls='')=>{const n=document.createElement(tag);n.textContent=txt;if(cls)n.className=cls;return n;};
const pct=n=>n.toLocaleString('pt-BR',{maximumFractionDigits:1})+'%';
const monthLabel=m=>new Intl.DateTimeFormat('pt-BR',{month:'short',year:'2-digit',timeZone:'UTC'}).format(new Date(m+'-01T00:00:00Z'));
function metric(parent,label,n,tone=n){const e=node('div','','phase24-metric'),v=node('strong',n===null?'Não informado':money(n));setAmountTone(v,n===null?0:tone);e.append(node('span',label),v);parent.append(e);}
function appendHistory(parent,c,month){
 const details=node('details','','phase24-history');details.append(node('summary','Histórico e próximas faturas (12 meses)'));
 const rows=monthlySeries(month,c.months),wrap=node('div','','report-table-wrap'),table=node('table','','report-table'),head=node('thead'),tr=node('tr');
 wrap.tabIndex=0;wrap.setAttribute('role','region');wrap.setAttribute('aria-label','Faturas de '+c.bank_name+' '+c.card_name);
 for(const label of ['Mês','Pago','Pendente','Total'])tr.append(node('th',label));head.append(tr);table.append(head);const body=node('tbody');
 for(const r of rows){const tr=node('tr'),th=node('th',monthLabel(r.month));th.scope='row';tr.append(th);for(const n of [r.paid,r.pending,r.paid+r.pending]){const td=node('td',money(n));setAmountTone(td,-n);tr.append(td);}body.append(tr);}
 table.append(body);wrap.append(table);details.append(node('p','Valores por vencimento e situação atual, não histórico do limite bancário.','report-muted'),wrap);parent.append(details);
}
export function setupCardLimits({getGroupId}){
 let epoch=0,seq=0;const panel=$('card-limits-content'),msg=$('card-limits-message'),list=$('card-limits-list');
 function reset(){epoch++;seq++;panel.hidden=true;list.replaceChildren();msg.textContent='';$('card-limits-summary').replaceChildren();$('card-limits-legacy').textContent='';}
 async function refresh(){
  const group=getGroupId(),e=epoch,v=++seq;if(!group)return;const valid=()=>e===epoch&&v===seq&&group===getGroupId();
  try{const {data,error}=await supabase.rpc('phase24_overview',{p_group:group});if(!valid())return;if(error)throw error;if(!Array.isArray(data?.cards))throw Error('Resposta inválida.');
   const summary=$('card-limits-summary');summary.replaceChildren();list.replaceChildren();
   let used=0,knownLimit=0,knownUsed=0,known=0,unconfigured=0;
   for(const c of data.cards){
    const m=limitMetrics(c.credit_limit,c.used,c.alert_percent);used+=m.used;if(m.limit!==null){known++;knownLimit+=m.limit;knownUsed+=m.used;}else unconfigured++;
    if(![used,knownLimit,knownUsed].every(Number.isSafeInteger))throw Error('Total fora do limite seguro.');
    const card=node('article','','phase24-card'),top=node('div','','phase24-card-head'),name=node('div'),state=node('span',c.active?'Ativo':'Inativo','badge badge-auto');
    name.append(node('h4',c.bank_name+' · '+c.card_name),node('p','Fecha dia '+(c.closing_day??'—')+' · Vence dia '+(c.due_day??'—'),'report-muted'));top.append(name,state);card.append(top);
    const metrics=node('div','','phase24-metrics');metric(metrics,'Limite cadastrado',m.limit,0);metric(metrics,'Limite utilizado',m.used,-m.used);metric(metrics,'Limite disponível estimado',m.available);card.append(metrics);
    if(m.percent!==null){
     const track=node('div','','phase24-track'),fill=node('div','','phase24-fill');fill.style.width=Math.min(100,m.percent)+'%';fill.dataset.warning=String(['warning','full','over'].includes(m.state));track.append(fill);track.setAttribute('role','progressbar');track.setAttribute('aria-label','Utilização do limite');track.setAttribute('aria-valuemin','0');track.setAttribute('aria-valuemax','100');track.setAttribute('aria-valuenow',String(Math.min(100,m.percent)));track.setAttribute('aria-valuetext',pct(m.percent)+' utilizado');
     const labels={ok:'Dentro do limite',warning:'Atenção: percentual de alerta atingido',full:'Limite totalmente utilizado',over:'Limite excedido'};
     card.append(track,node('p',pct(m.percent)+' utilizado · Alerta em '+c.alert_percent+'%','report-muted'),node('p',labels[m.state],m.state==='ok'?'report-muted':'phase24-warning'));
    }else card.append(node('p','Informe o limite no cadastro para calcular o disponível.','report-muted'));
    const obligations=node('div','','phase24-metrics');metric(obligations,'Em atraso',toCents(c.overdue),-toCents(c.overdue));metric(obligations,'Até o fim do mês (não vencidas)',toCents(c.current_due),-toCents(c.current_due));metric(obligations,'Meses futuros',toCents(c.future),-toCents(c.future));card.append(obligations);
    if(toCents(c.after_horizon)>0)card.append(node('p','Inclui '+money(toCents(c.after_horizon))+' após os seis meses seguintes.','report-muted'));
    if(toCents(c.undated)>0)card.append(node('p','Compromissos sem vencimento: '+money(toCents(c.undated)),'report-muted'));
    card.append(node('p',c.pending_count+' compra(s)/parcela(s) pendente(s).','report-muted'));appendHistory(card,c,data.month);list.append(card);
   }
   metric(summary,'Compromissos dos cartões',used,-used);metric(summary,'Limites informados ('+known+')',known?knownLimit:null,0);metric(summary,'Disponível nos cartões com limite',known?knownLimit-knownUsed:null);
   if(unconfigured)summary.append(node('p',unconfigured+' cartão(ões) sem limite cadastrado. Disponível consolidado é parcial.','report-muted'));
   if(!data.cards.length)list.append(node('p','Cadastre um cartão para começar.','report-muted'));
   const legacy=toCents(data.unassigned_pending);$('card-limits-legacy').textContent=legacy>0?'Compras antigas sem cartão vinculado: '+money(legacy)+'. Não incluídas nos limites individuais ou no total acima.':'';
   panel.hidden=false;msg.textContent='Posição atual dos registros · '+String(data.today).split('-').reverse().join('/');
  }catch(e){if(valid()){panel.hidden=true;list.replaceChildren();$('card-limits-summary').replaceChildren();$('card-limits-legacy').textContent='';msg.textContent=['PGRST202','42883','42703'].includes(e?.code)?'Execute o SQL da Fase 24 para habilitar os indicadores de limite.':'Não foi possível consultar os limites: '+(e?.message||'erro inesperado');}}
 }
 return {reset,refresh};
}
