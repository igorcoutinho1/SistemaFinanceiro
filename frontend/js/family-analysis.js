import {supabase} from './supabase.js';
import {monthRange} from './reports.js';
import {formatBRL,setAmountTone} from './presentation.js';
import {familyTotals} from './family-analysis-model.js';
const $=id=>document.getElementById(id);
const node=(tag,txt='',cls='')=>{const e=document.createElement(tag);e.textContent=txt;if(cls)e.className=cls;return e;};
const money=n=>formatBRL(n/100),pct=n=>n===null?'—':n.toLocaleString('pt-BR',{maximumFractionDigits:1})+'%';
const nowMonth=()=>new Intl.DateTimeFormat('sv-SE',{timeZone:'America/Sao_Paulo',year:'numeric',month:'2-digit'}).format(new Date());
const roles={admin:'Administrador',member:'Membro',former:'Autor fora do grupo atual',unknown:'Registro antigo sem autor'};
const fields=[['paid_income','Receitas recebidas',1],['paid_expense','Despesas pagas',-1],['pending_income','Receitas pendentes',1],['pending_expense','Despesas pendentes',-1],['balance','Balanço liquidado',1],['projected','Balanço projetado',1]];
function metric(parent,label,n,tone){const el=node('div','','phase26-metric'),v=node('strong',money(n));setAmountTone(v,tone);el.append(node('span',label),v);parent.append(el);}
function share(parent,label,n,cls){const l=node('div','','phase26-share'),track=node('div','','phase26-track'),fill=node('div','','phase26-fill '+cls);fill.style.width=Math.max(0,Math.min(100,n??0))+'%';track.append(fill);l.append(node('p',label+' · '+pct(n)),track);parent.append(l);}
export function setupFamilyAnalysis({getGroupId,getUserId}){
 let epoch=0,seq=0,renderedKey='';
 const month=$('fam26-month'),period=$('fam26-period'),msg=$('fam26-message'),content=$('fam26-content'),summary=$('fam26-summary'),list=$('fam26-list');
 function clear(){renderedKey='';summary.replaceChildren();list.replaceChildren();content.hidden=true;}
 function reset(){epoch++;seq++;clear();month.value=nowMonth();period.value='month';msg.textContent='';$('fam26-refresh').disabled=false;}
 async function refresh(){
  const group=getGroupId(),user=getUserId(),m=month.value,mode=period.value,e=epoch,v=++seq;
  if(!group||!user){clear();return;}
  const valid=()=>e===epoch&&v===seq&&group===getGroupId()&&user===getUserId()&&m===month.value&&mode===period.value;
  const key=group+'|'+user+'|'+m+'|'+mode;if(renderedKey!==key)clear();
  msg.textContent='Atualizando planejamento…';$('fam26-refresh').disabled=true;
  try{
   if(!/^\d{4}-(0[1-9]|1[0-2])$/.test(m)||m<'2000-01'||m>'2100-12')throw Error('Selecione um mês válido.');
   const year=Number(m.slice(0,4)),range=mode==='year'?{from:year+'-01-01',before:(year+1)+'-01-01'}:monthRange(m);
   const {data,error}=await supabase.rpc('phase26_summary',{p_group:group,p_from:range.from,p_before:range.before});
   if(!valid())return;if(error)throw error;if(!Array.isArray(data))throw Error('Resposta inválida.');
   const {total,people}=familyTotals(data);summary.replaceChildren();list.replaceChildren();
   for(const [k,label,sign] of fields)metric(summary,label,total[k],sign*total[k]);
   for(const p of people){
    const el=node('article','','phase26-person'),head=node('div','','phase26-person-head');
    head.append(node('h3',p.label+(p.author_id===user?' (você)':'')),node('p',(roles[p.role]||'Integrante')+' · '+p.count+' lançamento(s)','report-muted'));el.append(head);
    const metrics=node('div','','phase26-metrics');for(const [k,label,sign] of fields)metric(metrics,label,p[k],sign*p[k]);el.append(metrics);
    share(el,'Participação nas receitas recebidas',p.incomeShare,'phase26-green');share(el,'Participação nas despesas pagas',p.expenseShare,'phase26-red');list.append(el);
   }
   if(!people.length)list.append(node('p','Nenhum integrante ou lançamento encontrado.','report-muted'));
   renderedKey=key;content.hidden=false;msg.textContent=(mode==='year'?'Ano '+year:'Mês '+m.split('-').reverse().join('/'))+' · '+total.count+' lançamento(s) · atualizado às '+new Date().toLocaleTimeString('pt-BR')+'.';
  }catch(err){if(valid()){clear();msg.textContent=['PGRST202','42883'].includes(err?.code)?'Execute a migração SQL da Fase 26.':'Falha ao consultar planejamento: '+(err?.message||'erro inesperado');}}
  finally{if(valid())$('fam26-refresh').disabled=false;}
 }
 for(const el of [month,period])el.addEventListener('change',()=>void refresh());$('fam26-refresh').addEventListener('click',()=>void refresh());reset();
 return {reset,refresh,refreshIfVisible:()=>$('view-family-analysis').style.display!=='none'?refresh():Promise.resolve()};
}
