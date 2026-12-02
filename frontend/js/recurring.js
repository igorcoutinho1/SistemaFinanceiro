import {supabase} from './supabase.js';
const $=id=>document.getElementById(id);
const labels={weekly:'Semanal',monthly:'Mensal',bimonthly:'Bimestral',quarterly:'Trimestral',semiannual:'Semestral',annual:'Anual'};
const money=n=>Number(n).toLocaleString('pt-BR',{style:'currency',currency:'BRL'});
const date=s=>s?s.split('-').reverse().join('/'):'Sem término';
const today=()=>new Intl.DateTimeFormat('sv-SE',{timeZone:'America/Sao_Paulo',year:'numeric',month:'2-digit',day:'2-digit'}).format(new Date());
const node=(tag,txt='',cls='')=>{const n=document.createElement(tag);n.textContent=txt;if(cls)n.className=cls;return n;};
const errorText=e=>['PGRST202','PGRST205','42P01','42883'].includes(e?.code)?'Instale a migração SQL da Fase 21.':e?.message||'Não foi possível concluir.';
async function rpc(name,args){const {data,error}=await supabase.rpc(name,args);if(error)throw error;return data;}
export function setupRecurring({getGroupId,getUserId,getRole,onChange}){
 let epoch=0,seq=0,available=false,busy=false,editing=null,draftId=null,rows=[],page=0,more=false;
 const ctx=()=>({g:getGroupId(),u:getUserId(),e:epoch});
 const valid=c=>c.g&&c.g===getGroupId()&&c.u===getUserId()&&c.e===epoch;
 const admin=()=>getRole()==='admin';
 const msg=t=>$('recurring-msg').textContent=t;
 const visible=()=>document.querySelector('[data-target="view-transactions"]')?.classList.contains('active')&&!$('entry-recurring').hidden;
 function clearForm(){
  editing=null;draftId=null;$('recurring-form').reset();$('recurring-first').min=today();$('recurring-first').value=today();
  for(const id of ['recurring-first','recurring-frequency','recurring-end'])$(id).disabled=false;
  $('recurring-edit-note').hidden=true;$('recurring-update-row').hidden=true;$('recurring-update').checked=false;
  $('recurring-form-title').textContent='Nova despesa recorrente';$('recurring-save').textContent='Cadastrar recorrência';
 }
 function reset(){epoch++;seq++;available=false;rows=[];page=0;more=false;$('recurring-list').replaceChildren();$('recurring-editor').hidden=true;msg('');clearForm();pager();}
 function pager(){$('recurring-prev').disabled=page===0;$('recurring-next').disabled=!more;$('recurring-page').textContent='Página '+(page+1);}
 function edit(r){
  if(!admin()||busy)return;clearForm();editing=r;$('recurring-title').value=r.title;$('recurring-category').value=r.category_name;$('recurring-amount').value=r.amount;
  $('recurring-wallet').value=r.wallet_name;$('recurring-frequency').value=r.frequency;$('recurring-first').removeAttribute('min');$('recurring-first').value=r.first_due;$('recurring-end').value=r.end_date||'';
  $('recurring-auto').checked=r.auto_debit;for(const id of ['recurring-first','recurring-frequency','recurring-end'])$(id).disabled=true;
  $('recurring-edit-note').hidden=false;$('recurring-update-row').hidden=false;$('recurring-form-title').textContent='Editar recorrência';$('recurring-save').textContent='Salvar alterações';
  $('recurring-title').focus();$('recurring-editor').scrollIntoView({block:'nearest'});
 }
 async function action(fn){if(busy||!admin()||!available)return;busy=true;$('recurring-save').disabled=true;const c=ctx();try{if(!valid(c))return;await fn(c);}catch(e){if(valid(c))msg(errorText(e));}finally{busy=false;$('recurring-save').disabled=false;}}
 function state(r,a,remove=false){
  const prompt=a==='pause'?'Pausar novas gerações? As despesas já geradas permanecem, inclusive suas baixas automáticas.':a==='resume'?'Retomar a geração? Datas não geradas que já passaram serão ignoradas.':remove?'Encerrar e excluir todos os lançamentos pendentes desta recorrência com vencimento a partir de hoje? Pagos e vencidos serão preservados.':'Encerrar a geração? As despesas já criadas permanecem.';
  if(!confirm(prompt))return;
  void action(async c=>{const n=await rpc('phase21_state',{p_group:c.g,p_id:r.id,p_revision:r.revision,p_action:a,p_remove_future:remove});if(!valid(c))return;clearForm();await refresh();if(valid(c)){msg(remove?'Recorrência encerrada. '+n+' pendente(s) excluído(s).':'Recorrência atualizada.');await onChange();}});
 }
 function render(){
  $('recurring-editor').hidden=!admin()||!available;
  const list=$('recurring-list');list.replaceChildren();
  for(const r of rows){
   const li=node('li','','phase21-item'),info=node('div','','phase21-info'),head=node('div','','phase21-head');
   head.append(node('strong',r.title),node('span',({active:'Ativa',paused:'Pausada',ended:'Encerrada'})[r.state],'badge '+(r.state==='active'?'badge-paid':'badge-pending')));
   info.append(head,node('p',labels[r.frequency]+' · '+r.category_name+' · '+r.wallet_name),node('small','Início: '+date(r.first_due)+' · Término: '+date(r.end_date)+(r.auto_debit?' · Baixa automática no ERP':''),'report-muted'));
   const amount=node('strong',money(r.amount),'val-expense');
   li.append(info,amount);
   if(admin()){
    const actions=node('div','','phase21-actions');const add=(txt,cb)=>{const b=node('button',txt,'btn outline');b.type='button';b.addEventListener('click',cb);actions.append(b);};
    if(r.state!=='ended'){add('Editar',()=>edit(r));add(r.state==='paused'?'Retomar':'Pausar',()=>state(r,r.state==='paused'?'resume':'pause'));add('Encerrar',()=>state(r,'end'));}
    add(r.state==='ended'?'Excluir pendentes futuros':'Encerrar e excluir pendentes',()=>state(r,'end',true));li.append(actions);
   }
   list.append(li);
  }
  if(!rows.length)list.append(node('li','Nenhuma recorrência nesta página.','report-muted'));
  pager();
 }
 async function refresh(){
  const c=ctx(),v=++seq;if(!c.g)return;
  const {data,error}=await supabase.from('recurring_expenses').select('*').eq('financial_group_id',c.g).order('created_at',{ascending:false}).order('id',{ascending:false}).range(page*25,page*25+25);
  if(!valid(c)||v!==seq)return;
  if(error){available=false;$('recurring-editor').hidden=true;$('recurring-list').replaceChildren();msg(errorText(error));return;}
  available=true;more=data.length>25;rows=data.slice(0,25);render();
 }
 $('recurring-form').addEventListener('submit',e=>{
  e.preventDefault();void action(async c=>{
   const amount=Number($('recurring-amount').value),title=$('recurring-title').value.trim(),category=$('recurring-category').value.trim(),first=$('recurring-first').value,end=$('recurring-end').value||null;
   if(!title||!category||!Number.isFinite(amount)||amount<=0||amount>1000000000||!first||(!editing&&first<today())||(end&&end<first))throw Error('Preencha descrição, categoria, valor e datas válidas.');
   if($('recurring-auto').checked&&!confirm('A baixa automática apenas registra como paga no ERP; não consulta nem paga no banco. Confirma?'))return;
   if(editing&&$('recurring-update').checked&&!confirm('Atualizar também os lançamentos pendentes a partir de hoje? Alterações individuais nesses lançamentos serão substituídas.'))return;
   const args={p_group:c.g,p_id:editing?.id||(draftId??=crypto.randomUUID()),p_revision:editing?.revision??null,p_title:title,p_category:category,p_amount:amount,p_wallet:$('recurring-wallet').value,p_frequency:$('recurring-frequency').value,p_first:first,p_end:end,p_auto:$('recurring-auto').checked,p_update_future:$('recurring-update').checked};
   await rpc('phase21_save',args);if(!valid(c))return;clearForm();page=0;await refresh();if(valid(c)){msg('Recorrência salva. Ocorrências geradas até 45 dias à frente.');await onChange();}
  });
 });
 $('recurring-cancel').addEventListener('click',()=>{if(!busy)clearForm();});
 $('recurring-prev').addEventListener('click',()=>{if(page>0){page--;void refresh();}});
 $('recurring-next').addEventListener('click',()=>{if(more){page++;void refresh();}});
 clearForm();return {reset,refresh,refreshIfVisible:()=>visible()?refresh():Promise.resolve(),isAvailable:()=>available};
}
