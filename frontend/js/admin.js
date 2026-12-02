import { supabase } from './supabase.js';
const $=id=>document.getElementById(id);
const node=(tag,text='',cls='')=>{const n=document.createElement(tag);n.textContent=text;if(cls)n.className=cls;return n;};
const labels={recurring_expenses:'Despesas recorrentes',transactions:'Lançamentos',memberships:'Integrantes',family_invites:'Convites',category_budgets:'Metas por categoria',card_settings:'Cartão antigo',credit_cards:'Cartões',wallet_movements:'Carteiras',savings_goals:'Caixinhas',savings_movements:'Movimentações de caixinhas'};
const actions={INSERT:'Criou',UPDATE:'Atualizou',DELETE:'Excluiu'};
const fmt=v=>{try{return new Date(v).toLocaleString('pt-BR');}catch{return String(v||'');}};
function describe(r){
 const a=r.old_data||{},b=r.new_data||{};
 if(r.table_name==='transactions'&&r.operation==='UPDATE'){
  if(a.status!==b.status)return b.status==='paid'?'Liquidou lançamento':'Reverteu lançamento';
  if(a.receipt_url!==b.receipt_url)return 'Atualizou comprovante';
 }
 return actions[r.operation]||r.operation;
}
export function setupAdmin({getGroupId,getUserId,getRole}){
 let epoch=0,seq=0,page=0,more=false,busy=false;
 const current=()=>({group:getGroupId(),user:getUserId(),epoch});
 const valid=c=>c.group&&c.group===getGroupId()&&c.user===getUserId()&&c.epoch===epoch&&getRole()==='admin';
 function pager(){$('audit-prev').disabled=page===0;$('audit-next').disabled=!more;$('audit-page').textContent='Página '+(page+1);}
 function reset(){epoch++;seq++;page=0;more=false;$('audit-list').replaceChildren();$('audit-message').textContent='';$('backup-message').textContent='';$('audit-filter').value='all';$('audit-operation').value='all';pager();}
 function applyRole(){$('menu-admin').hidden=getRole()!=='admin';}
 async function refresh(){
  const c=current(),v=++seq;if(!valid(c))return;
  $('audit-message').textContent='Consultando auditoria…';
  try{
   let q=supabase.from('audit_log').select('*').eq('financial_group_id',c.group);
   const f=$('audit-filter').value;if(f!=='all')q=q.eq('table_name',f);
   const op=$('audit-operation').value;if(op!=='all')q=q.eq('operation',op);
   const {data,error}=await q.order('created_at',{ascending:false}).order('id',{ascending:false}).range(page*50,page*50+50);
   if(error)throw error;if(!valid(c)||v!==seq)return;
   more=data.length>50;const list=$('audit-list');list.replaceChildren();
   for(const r of data.slice(0,50)){
    const item=node('li','','phase19-audit-row phase26-audit-row'),d=node('div');
    item.dataset.operation=r.operation;
    const tag=node('span',({INSERT:'Inclusão',UPDATE:'Alteração',DELETE:'Exclusão'})[r.operation]||r.operation,'phase26-audit-tag');tag.dataset.operation=r.operation;d.append(tag);
    const info=r.new_data||r.old_data||{};
    d.append(node('strong',describe(r)+' · '+(labels[r.table_name]||r.table_name)),node('p',[info.title||info.card_name||info.category_name||info.member_label||'',r.actor_label||(r.actor_id===c.user?'Você':r.actor_id?'Usuário '+String(r.actor_id).slice(0,8):'Sistema/SQL'),fmt(r.created_at)].filter(Boolean).join(' · '),'report-muted'));
    const details=node('details');details.append(node('summary','Ver alterações'));
    const diff={};for(const k of new Set([...Object.keys(r.old_data||{}),...Object.keys(r.new_data||{})])){
     const a=r.old_data?.[k],b=r.new_data?.[k];if(JSON.stringify(a)!==JSON.stringify(b))diff[k]={anterior:a??null,novo:b??null};
    }
    details.append(node('pre',JSON.stringify(diff,null,2),'phase19-diff'));d.append(details);item.append(d);list.append(item);
   }
   if(!data.length)list.append(node('li','Nenhum evento registrado nesta página.'));
   $('audit-message').textContent='Auditoria disponível a partir da instalação da Fase 19.';pager();
  }catch(e){if(valid(c)&&v===seq){$('audit-list').replaceChildren();$('audit-message').textContent=['PGRST205','42P01'].includes(e.code)?'Execute o SQL da Fase 19.':e.message||'Erro ao consultar auditoria.';more=false;pager();}}
 }
 for(const id of ['audit-filter','audit-operation'])$(id).addEventListener('change',()=>{page=0;void refresh();});
 $('audit-prev').addEventListener('click',()=>{if(page>0){page--;void refresh();}});
 $('audit-next').addEventListener('click',()=>{if(more){page++;more=false;pager();void refresh();}});
 $('backup-download').addEventListener('click',async()=>{
  const c=current();if(busy||!valid(c))return;
  if(!confirm('Exportar dados financeiros da família? Guarde o arquivo em local protegido.'))return;
  busy=true;$('backup-download').disabled=true;$('backup-message').textContent='Gerando backup…';
  try{
   const {data,error}=await supabase.rpc('phase19_backup',{p_group:c.group});if(error)throw error;
   if(!valid(c))return;if(!data||!data.tables)throw Error('Resposta inválida.');
   const url=URL.createObjectURL(new Blob([JSON.stringify(data,null,2)],{type:'application/json;charset=utf-8'}));
   const a=document.createElement('a');a.href=url;a.download='erp-familiar-backup-'+new Date().toISOString().slice(0,10)+'.json';document.body.append(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),1000);
   $('backup-message').textContent='Backup gerado. Proteja o arquivo: ele contém dados financeiros.';
  }catch(e){if(valid(c))$('backup-message').textContent=e.message||'Falha ao exportar.';}
  finally{busy=false;$('backup-download').disabled=false;}
 });
 return {reset,applyRole,refresh,refreshIfVisible:()=>getRole()==='admin'&&$('view-admin').style.display!=='none'?refresh():Promise.resolve()};
}
