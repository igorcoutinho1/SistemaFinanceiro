import { supabase } from './supabase.js';
import { setAmountTone } from './presentation.js';
import { canDelete } from './family-analysis-model.js';
const $=id=>document.getElementById(id);
const brl=n=>Number(n).toLocaleString('pt-BR',{style:'currency',currency:'BRL'});
const cents=n=>{const c=Math.round(Number(n)*100);if(!Number.isSafeInteger(c))throw Error('Valor inválido');return c;};
const dateBR=d=>String(d||'').split('-').reverse().join('/');
const missing=e=>['PGRST202','PGRST205','42703','42883'].includes(e?.code);
const errorText=e=>missing(e)?'Execute a migração SQL da Fase 18 e recarregue.':e?.message||'Falha inesperada.';
const node=(tag,txt='',cls='')=>{const n=document.createElement(tag);n.textContent=txt;if(cls)n.className=cls;return n;};
async function rpc(name,args){const {data,error}=await supabase.rpc(name,args);if(error)throw error;return data;}
export function projectBalance(data){return (cents(data.paid_balance)+cents(data.pending_income)-cents(data.pending_expense))/100;}
export function setupPlanning({getGroupId,getUserId,getRole,onChange,onOpenMonth}){
 let context=0,overviewSeq=0,deleteSeq=0,available=false,active=null,rows=[],busy=false;
 const dialog=$('delete-series-dialog');
 const current=()=>({group:getGroupId(),user:getUserId(),context});
 const valid=c=>c&&c.group&&c.group===getGroupId()&&c.user===getUserId()&&c.context===context;
 function close(){deleteSeq++;active=null;rows=[];if(dialog.open)dialog.close();$('delete-series-list').replaceChildren();$('delete-series-msg').textContent='';$('delete-series-confirm').disabled=true;}
 function reset(){
  context++;overviewSeq++;available=false;close();
  $('phase18-panel').hidden=true;$('phase18-install').hidden=true;$('phase18-alert-list').replaceChildren();$('phase18-overview-msg').textContent='';$('phase18-feedback').textContent='';
  for(const id of ['project-total','project-paid','project-income','project-expense','alert-overdue','alert-upcoming','alert-auto'])$(id).textContent='—';
 }
 async function refresh(group,before,saved){
  const c=current(),v=++overviewSeq;if(!group||group!==c.group)return;
  try{
   const d=await rpc('phase18_overview',{p_group:group,p_before:before});
   if(!valid(c)||v!==overviewSeq)return;
   if(!d||!Array.isArray(d.alerts))throw Error('Resposta inválida.');
   available=true;$('phase18-install').hidden=true;$('phase18-panel').hidden=false;
   const projected=projectBalance(d);
   $('project-total').textContent=brl(projected);setAmountTone($('project-total'),projected);
   $('project-paid').textContent=brl(d.paid_balance);$('project-income').textContent=brl(d.pending_income);$('project-expense').textContent=brl(d.pending_expense);
   setAmountTone($('project-paid'),d.paid_balance);setAmountTone($('project-income'),d.pending_income);setAmountTone($('project-expense'),-Number(d.pending_expense));
   $('project-note').textContent='Inclui pendências anteriores ao mês: receitas '+brl(d.prior_pending_income)+' e despesas '+brl(d.prior_pending_expense)+'. Saldo fora das caixinhas: '+brl((cents(projected)-cents(saved||0))/100)+'. Não representa saldo bancário disponível.';
   $('alert-overdue').textContent=d.overdue_count+' · '+brl(d.overdue_amount);
   $('alert-upcoming').textContent=d.upcoming_count+' · '+brl(d.upcoming_amount);
   $('alert-auto').textContent=String(d.auto_count);
   const list=$('phase18-alert-list');list.replaceChildren();
   for(const a of d.alerts){
    const li=node('li','','phase18-alert-row'),info=node('div');
    info.append(node('strong',a.title),node('p',dateBR(a.due_date)+' · '+a.wallet_name+' · '+(a.due_date<d.today?'Vencida':a.due_date===d.today?'Vence hoje':'A vencer')+(a.auto_debit?' · Débito automático':''),'report-muted'));
    const b=node('button','Ver mês','btn outline');b.type='button';b.addEventListener('click',()=>{if(valid(c))onOpenMonth(a.due_date);});
    li.append(info,node('strong',brl(a.amount)),b);list.append(li);
   }
   if(!d.alerts.length)list.append(node('li','Nenhuma despesa vencida ou a vencer nos próximos 3 dias.'));
   $('phase18-overview-msg').textContent=Number(d.overdue_count)+Number(d.upcoming_count)>d.alerts.length?'Exibindo as primeiras 50 contas. Os totais incluem todas.':'Alertas de todo o histórico, independentemente do mês filtrado.';
  }catch(e){
   if(!valid(c)||v!==overviewSeq)return;
   available=false;$('phase18-panel').hidden=true;$('phase18-install').hidden=false;$('phase18-install').textContent=errorText(e);
  }
 }
 function selected(){
  if(!active)return [];
  if($('delete-series-mode').value!=='legacy')return rows;
  const ids=new Set([...$('delete-series-list').querySelectorAll('input:checked')].map(x=>x.value));
  return rows.filter(r=>ids.has(String(r.id)));
 }
 function selectionSummary(){
  const items=selected(),total=items.reduce((n,r)=>n+cents(r.amount),0)/100;
  $('delete-series-summary').textContent=items.length+' lançamento(s) selecionado(s) · '+brl(total);
  $('delete-series-confirm').disabled=busy||!items.length;
 }
 async function preview(){
  const c=active,v=++deleteSeq;if(!valid(c))return;
  rows=[];$('delete-series-list').replaceChildren();selectionSummary();$('delete-series-msg').textContent='Consultando parcelas…';
  const mode=$('delete-series-mode').value;
  try{
   const data=await rpc('phase18_preview_delete',{p_group:c.group,p_id:c.id,p_mode:mode});
   if(!valid(c)||active!==c||v!==deleteSeq)return;
   if(!Array.isArray(data))throw Error('Resposta inválida.');
   rows=data;
   for(const r of rows){
    const li=node('li','','phase18-delete-row'),label=node('label');
    if(mode==='legacy'){
     const check=node('input');check.type='checkbox';check.value=String(r.id);check.addEventListener('change',selectionSummary);label.append(check);
    }
    label.append(node('span',r.title+' · '+(r.installment_info||'Único')+' · '+dateBR(r.due_date)+' · '+brl(r.amount)+' · '+(r.status==='paid'?'Pago':'Pendente')));
    li.append(label);$('delete-series-list').append(li);
   }
   $('delete-series-msg').textContent=mode==='legacy'?'Compras antigas podem ter descrições iguais. Marque somente as parcelas que reconhece; nenhuma foi pré-selecionada.':rows.length?(getRole()==='member'?'Confira os lançamentos próprios permitidos. Parcelas protegidas ficam de fora.':'Confira a lista antes de confirmar.'):'Nenhuma parcela disponível.';
   selectionSummary();
  }catch(e){if(valid(c)&&active===c&&v===deleteSeq)$('delete-series-msg').textContent=errorText(e);}
 }
 function openDelete(t){
  if(busy||!canDelete(t,getRole(),getUserId())||!getGroupId())return;
  if(!available){alert('Execute a migração SQL da Fase 18 e recarregue.');return;}
  close();active={...current(),id:String(t.id)};
  $('delete-series-title').textContent=t.title+' · '+(t.installment_info||'Lançamento único');
  const select=$('delete-series-mode');select.replaceChildren();
  const add=(value,label)=>{const o=node('option',label);o.value=value;select.append(o);};
  add('single','Excluir somente este lançamento');
  if(t.installment_series_id){add('future','Excluir esta e as próximas parcelas pendentes');add('all','Excluir todas as parcelas pendentes');}
  else if(/^[1-9][0-9]{0,2}\/[1-9][0-9]{0,2}$/.test(t.installment_info||''))add('legacy','Selecionar parcelas antigas relacionadas');
  dialog.showModal();void preview();
 }
 $('delete-series-mode').addEventListener('change',()=>void preview());
 $('delete-series-cancel').addEventListener('click',()=>{if(!busy)close();});
 dialog.addEventListener('cancel',e=>{e.preventDefault();if(!busy)close();});
 $('delete-series-form').addEventListener('submit',async e=>{
  e.preventDefault();const c=active,items=selected(),mode=$('delete-series-mode').value;
  if(busy||!valid(c)||!items.length||items.some(t=>!canDelete(t,getRole(),getUserId())))return;
  if(!confirm('Excluir permanentemente '+items.length+' lançamento(s)?'+(items.some(r=>r.status==='paid')?' Esta operação altera saldos de registros pagos.':'')))return;
  busy=true;$('delete-series-mode').disabled=true;selectionSummary();
  try{
   const n=await rpc('phase18_delete',{p_group:c.group,p_id:c.id,p_mode:mode,p_expected:items.map(r=>({id:String(r.id),revision:r.edit_revision}))});
   if(!valid(c))return;
   close();$('phase18-feedback').textContent=n+' lançamento(s) excluído(s).';
   try{await onChange();}catch{if(valid(c))$('phase18-feedback').textContent=n+' lançamento(s) excluído(s). Atualize a página.';}
  }catch(e){if(valid(c)&&active===c)$('delete-series-msg').textContent=errorText(e);}
  finally{busy=false;$('delete-series-mode').disabled=false;selectionSummary();}
 });
 return {reset,refresh,isAvailable:()=>available,openDelete};
}
