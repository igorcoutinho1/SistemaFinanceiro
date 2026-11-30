import { supabase } from './supabase.js';
import { setAmountTone } from './presentation.js';
const $=id=>document.getElementById(id);
const brl=n=>Number(n).toLocaleString('pt-BR',{style:'currency',currency:'BRL'});
const cents=n=>{const c=Math.round(Number(n)*100);if(!Number.isSafeInteger(c))throw Error('Valor inválido.');return c;};
const missing=e=>['PGRST202','PGRST205','42P01','42883'].includes(e?.code);
const msg=e=>missing(e)?'Execute a migração SQL da Fase 17.':e?.message||'Falha inesperada.';
const node=(tag,text='',cls='')=>{const n=document.createElement(tag);n.textContent=text;if(cls)n.className=cls;return n;};
const btn=(text,fn)=>{const b=node('button',text,'btn outline');b.type='button';b.addEventListener('click',fn);return b;};
const dateBR=d=>d?String(d).split('-').reverse().join('/'):'Sem prazo';
async function rpc(name,args){const {data,error}=await supabase.rpc(name,args);if(error)throw error;return data;}
export async function fetchGoalDeltas(group,before){
 try{return await rpc('phase17_wallet_totals',{p_group:group,p_before:before});}
 catch(e){if(missing(e))return null;throw e;}
}
export function applyGoalDeltas(totals,rows){
 let saved=0;
 for(const r of rows||[]){
  const d=cents(r.delta);
  totals[r.wallet_name]=(cents(totals[r.wallet_name]||0)+d)/100;
  saved-=d;
 }
 totals.Caixinhas=saved/100;
 return saved/100;
}
export function setupGoals({getGroupId,getUserId,getRole,onChange}){
 let context=0,seq=0,available=false,active=null,busy=false,page=0,more=false;
 const goalDialog=$('goal-dialog'),moveDialog=$('goal-move-dialog');
 const current=()=>({group:getGroupId(),user:getUserId(),context});
 const valid=c=>c&&c.group&&c.group===getGroupId()&&c.user===getUserId()&&c.context===context;
 const admin=()=>getRole()==='admin';
 function say(text,bad=false){$('goals-message').textContent=text;$('goals-message').style.color=bad?'var(--danger)':'var(--success)';}
 function setAvailable(v){available=Boolean(v);$('goals-content').hidden=!available;$('goals-install').hidden=available;$('goal-add').hidden=!available||!admin();}
 function close(){if(goalDialog.open)goalDialog.close();if(moveDialog.open)moveDialog.close();active=null;}
 function pager(){$('goal-prev').disabled=page===0;$('goal-next').disabled=!more;$('goal-page').textContent='Página '+(page+1);}
 function reset(){
  context++;seq++;page=0;more=false;close();setAvailable(false);
  $('goals-list').replaceChildren();$('goal-history').replaceChildren();
  for(const id of ['goals-total','goals-free-main','goals-free-reserve'])$(id).textContent='—';
  say('');$('goal-form').reset();$('goal-move-form').reset();pager();
 }
 function openGoal(g=null){
  if(busy||!available||!admin()||!getGroupId())return;
  close();active={...current(),mode:'goal',id:g?.id||crypto.randomUUID(),revision:g?.revision??null};
  $('goal-form').reset();$('goal-name').value=g?.title||'';$('goal-target').value=g?.target_amount||'';$('goal-date').value=g?.target_date||'';
  $('goal-heading').textContent=g?'Editar caixinha':'Nova caixinha';$('goal-form-msg').textContent='';goalDialog.showModal();
 }
 function openMove(g,kind){
  if(busy||!available||g.archived||!getGroupId())return;
  close();active={...current(),mode:'move',goal:g.id,kind,id:crypto.randomUUID()};
  $('goal-move-form').reset();$('goal-move-heading').textContent=kind==='deposit'?'Guardar dinheiro':'Resgatar dinheiro';
  $('goal-move-detail').textContent=g.title+' · Saldo '+brl(g.balance);
  $('goal-wallet-label').textContent=kind==='deposit'?'Carteira de origem':'Carteira de destino';
  $('goal-move-amount').max=kind==='withdrawal'?String(Math.min(Number(g.balance),1000000000)):'1000000000';
  $('goal-move-msg').textContent='';moveDialog.showModal();
 }
 function render(s,c){
  const list=$('goals-list');list.replaceChildren();
  $('goals-total').textContent=brl(s.goals.reduce((n,g)=>n+cents(g.balance),0)/100);
  $('goals-free-main').textContent=brl(s.wallets['Conta Principal']);$('goals-free-reserve').textContent=brl(s.wallets.Reserva);
  setAmountTone($('goals-total'),s.goals.reduce((n,g)=>n+cents(g.balance),0));setAmountTone($('goals-free-main'),s.wallets['Conta Principal']);setAmountTone($('goals-free-reserve'),s.wallets.Reserva);
  for(const g of s.goals){
   const target=cents(g.target_amount),balance=cents(g.balance),pct=target>0?balance/target*100:0;
   const article=node('article','','phase17-goal'),header=node('div','','phase17-goal-head');
   header.append(node('h3',g.title),node('span',g.archived?'Arquivada':pct>=100?'Meta atingida':pct.toFixed(1).replace('.',',')+'%','badge '+(pct>=100?'badge-paid':'badge-auto')));
   const bar=node('progress');bar.max=100;bar.value=Math.max(0,Math.min(100,pct));bar.setAttribute('aria-label','Progresso de '+g.title);
   article.append(header,node('p',brl(g.balance)+' de '+brl(g.target_amount),'phase17-amount'),bar,node('p','Faltam '+brl(Math.max(0,target-balance)/100)+' · '+dateBR(g.target_date),'report-muted'));
   if(!g.archived&&g.target_date&&g.target_date<s.today&&pct<100)article.append(node('p','Prazo vencido','phase17-overdue'));
   const actions=node('div','','phase17-actions');
   if(!g.archived){
    actions.append(btn('Guardar dinheiro',()=>{if(valid(c))openMove(g,'deposit');}));
    const withdraw=btn('Resgatar',()=>{if(valid(c))openMove(g,'withdrawal');});withdraw.disabled=balance<=0;actions.append(withdraw);
    if(admin())actions.append(btn('Editar',()=>{if(valid(c))openGoal(g);}));
   }
   if(admin()&&(g.archived||balance===0))actions.append(btn(g.archived?'Reativar':'Arquivar',()=>void archive(g,c)));
   article.append(actions);list.append(article);
  }
  if(!s.goals.length)list.append(node('p','Nenhuma caixinha criada.','report-muted'));
 }
 async function refresh(){
  const c=current(),v=++seq;if(!c.group)return;
  try{
   const s=await rpc('phase17_snapshot',{p_group:c.group});
   if(!valid(c)||v!==seq)return;
   if(!Array.isArray(s?.goals)||!s.wallets)throw Error('Resposta inválida.');
   setAvailable(true);render(s,c);
   const {data,error}=await supabase.from('savings_movements').select('*').eq('financial_group_id',c.group).order('created_at',{ascending:false}).order('id',{ascending:false}).range(page*50,page*50+50);
   if(error)throw error;
   if(!valid(c)||v!==seq)return;
   more=data.length>50;const list=$('goal-history');list.replaceChildren();
   const names=new Map(s.goals.map(g=>[g.id,g.title]));
   for(const m of data.slice(0,50)){
    const li=node('li','','phase17-history-row'),d=node('div');
    d.append(node('strong',(m.kind==='deposit'?'Valor guardado':'Resgate')+' · '+(names.get(m.goal_id)||'Caixinha')),node('p',dateBR(m.movement_date)+' · '+m.wallet_name+(m.created_by===c.user?' · Você':' · Integrante da família'),'report-muted'));
    li.append(d,node('strong',brl(m.amount)));list.append(li);
   }
   if(!data.length)list.append(node('li','Nenhuma movimentação nesta página.'));
   pager();
  }catch(e){if(valid(c)&&v===seq){if(missing(e))setAvailable(false);else say(msg(e),true);}}
 }
 async function write(form,target,fn){
  if(busy)return;busy=true;const c=active,b=form.querySelector('button[type="submit"]');b.disabled=true;
  try{if(!valid(c))throw Error('Sessão alterada. Abra novamente.');await fn(c);}
  catch(e){if(valid(c)&&active===c)$(target).textContent=msg(e);}
  finally{busy=false;b.disabled=false;}
 }
 async function finish(c,text){
  if(!valid(c))return;close();say(text);page=0;
  try{await onChange();}catch(e){if(valid(c))say(text+' Atualize o Dashboard.',true);}
  if(valid(c))await refresh();
 }
 async function archive(g,c){
  if(busy||!valid(c)||!admin())return;
  if(!confirm(g.archived?'Reativar esta caixinha?':'Arquivar esta caixinha vazia? O histórico será preservado.'))return;
  busy=true;try{await rpc('phase17_archive',{p_group:c.group,p_id:g.id,p_revision:g.revision,p_archived:!g.archived});await finish(c,g.archived?'Caixinha reativada.':'Caixinha arquivada.');}
  catch(e){if(valid(c))say(msg(e),true);}finally{busy=false;}
 }
 $('goal-add').addEventListener('click',()=>openGoal());
 $('goal-prev').addEventListener('click',()=>{if(page>0){page--;pager();void refresh();}});
 $('goal-next').addEventListener('click',()=>{if(more){page++;more=false;pager();void refresh();}});
 for(const [d,id] of [[goalDialog,'goal-cancel'],[moveDialog,'goal-move-cancel']]){
  $(id).addEventListener('click',()=>{if(!busy)close();});
  d.addEventListener('cancel',e=>{e.preventDefault();if(!busy)close();});
 }
 $('goal-form').addEventListener('submit',e=>{e.preventDefault();void write(e.currentTarget,'goal-form-msg',async c=>{
  if(c.mode!=='goal'||!admin())throw Error('Sem permissão.');
  if(!confirm('Salvar esta meta familiar?'))return;
  await rpc('phase17_save_goal',{p_group:c.group,p_id:c.id,p_revision:c.revision,p_title:$('goal-name').value,p_target:Number($('goal-target').value),p_date:$('goal-date').value||null});
  await finish(c,'Meta salva.');
 });});
 $('goal-move-form').addEventListener('submit',e=>{e.preventDefault();void write(e.currentTarget,'goal-move-msg',async c=>{
  if(c.mode!=='move')throw Error('Operação inválida.');
  const amount=Number($('goal-move-amount').value),wallet=$('goal-wallet').value;
  if(!Number.isFinite(amount)||amount<=0)throw Error('Valor inválido.');
  if(!confirm((c.kind==='deposit'?'Guardar ':'Resgatar ')+brl(amount)+' · '+wallet+'?'))return;
  await rpc('phase17_move',{p_group:c.group,p_id:c.id,p_goal:c.goal,p_kind:c.kind,p_wallet:wallet,p_amount:amount});
  await finish(c,c.kind==='deposit'?'Dinheiro guardado com sucesso.':'Resgate registrado.');
 });});
 return {reset,setAvailable,isAvailable:()=>available,refresh,refreshIfVisible:()=>$('view-goals').style.display!=='none'?refresh():Promise.resolve()};
}
