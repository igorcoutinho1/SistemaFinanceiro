import {supabase} from './supabase.js';
const $=id=>document.getElementById(id);
const fields=['payment','income','due5','due3','due0','overdue','invoices','email_enabled','telegram_enabled'];
const errorText=e=>['PGRST202','PGRST205','42P01','42883'].includes(e?.code)?'Execute o SQL da Fase 20.':e?.message||'Falha inesperada.';
const node=(tag,text='',cls='')=>{const n=document.createElement(tag);n.textContent=text;if(cls)n.className=cls;return n;};
async function rpc(name,args={}){const {data,error}=await supabase.rpc(name,args);if(error)throw error;return data;}
export function setupNotifications({getGroupId,getUserId}){
 let epoch=0,seq=0,settingsSeq=0,ready=false,busy=false,page=0,more=false,dirty=false;
 const ctx=()=>({g:getGroupId(),u:getUserId(),e:epoch});
 const valid=c=>c.g&&c.g===getGroupId()&&c.u===getUserId()&&c.e===epoch;
 function status(s){$('notify-msg').textContent=s;}
 function badge(n){$('notify-count').textContent=n>99?'99+':String(n);$('notify-count').hidden=n===0;}
 function pager(){$('notify-prev').disabled=page===0;$('notify-next').disabled=!more;$('notify-page').textContent='Página '+(page+1);}
 function reset(){epoch++;seq++;settingsSeq++;ready=false;dirty=false;page=0;more=false;badge(0);$('notify-list').replaceChildren();$('notify-form').reset();$('notify-form').hidden=true;$('notify-link').hidden=true;$('notify-link').removeAttribute('href');$('notify-status').textContent='';$('notify-channel-status').textContent='';$('notify-email').textContent='';$('notify-telegram-connect').disabled=true;$('notify-telegram-unlink').disabled=true;status('');pager();}
 function renderSettings(s){
  ready=true;$('notify-form').hidden=false;
  $('notify-whatsapp').value=s.whatsapp||'';$('notify-hour').value=String(s.reminder_hour);
  for(const k of fields)$('notify-'+k).checked=Boolean(s[k]);
  $('notify-email').textContent=s.email?(s.email+(s.email_confirmed?' · confirmado':' · não confirmado')):'Sem e-mail cadastrado';
  $('notify-email_enabled').disabled=!s.email_confirmed;
  $('notify-telegram_enabled').disabled=!s.telegram_linked;
  $('notify-telegram-connect').disabled=!s.telegram_bot;
  $('notify-telegram-unlink').disabled=!s.telegram_linked;
  $('notify-channel-status').textContent=s.telegram_linked?'Telegram vinculado.':s.telegram_bot?'Telegram disponível para vincular.':'Telegram aguarda configuração do bot.';
  dirty=false;
 }
 async function loadSettings(force=false){
  const c=ctx(),v=++settingsSeq;if(!c.g)return;
  try{const s=await rpc('phase20_settings');if(!valid(c)||v!==settingsSeq)return;ready=true;if(force||!dirty)renderSettings(s);}
  catch(e){if(valid(c)&&v===settingsSeq){ready=false;status(errorText(e));}}
 }
 async function refresh(strict=false){
  const c=ctx(),v=++seq;if(!c.g)return;
  try{
   const [count,rows]=await Promise.all([supabase.from('family_notifications').select('id',{count:'exact',head:true}).eq('financial_group_id',c.g).eq('recipient_id',c.u).is('read_at',null),supabase.from('family_notifications').select('*').eq('financial_group_id',c.g).eq('recipient_id',c.u).order('created_at',{ascending:false}).order('id',{ascending:false}).range(page*25,page*25+25)]);
   if(count.error||rows.error)throw count.error||rows.error;if(!valid(c)||v!==seq)return;badge(count.count||0);more=rows.data.length>25;
   const list=$('notify-list');list.replaceChildren();
   for(const r of rows.data.slice(0,25)){
    const li=node('li','','phase20-item'),info=node('div');
    info.append(node('strong',r.title),node('p',r.body),node('small',new Date(r.created_at).toLocaleString('pt-BR')+(r.read_at?' · Lida':' · Nova'),'report-muted'));
    if(r.delivery_result)info.append(node('p',r.delivery_result,'report-muted'));
    li.append(info);
    if(!r.read_at){li.classList.add('phase20-unread');const b=node('button','Marcar como lida','btn outline');b.type='button';b.addEventListener('click',async()=>{try{if(!valid(c))return;await rpc('phase20_read',{p_group:c.g,p_id:r.id});await refresh();}catch(e){if(valid(c))$('notify-status').textContent=errorText(e);}});li.append(b);}
    list.append(li);
   }
   if(!rows.data.length)list.append(node('li','Nenhuma notificação nesta página.','report-muted'));
   $('notify-status').textContent='Avisos exclusivos da sua família.';pager();
  }catch(e){if(valid(c)&&v===seq){$('notify-status').textContent=errorText(e);if(strict)throw e;}}
 }
 async function action(fn){if(busy)return;busy=true;const c=ctx();try{if(!valid(c))throw Error('Entre novamente.');await fn(c);}catch(e){if(valid(c))status(errorText(e));}finally{busy=false;}}
 $('notify-form').addEventListener('input',()=>{dirty=true;});
 $('notify-form').addEventListener('submit',e=>{e.preventDefault();void action(async c=>{
  const p={whatsapp:$('notify-whatsapp').value.trim().replace(/[\s()-]/g,''),reminder_hour:Number($('notify-hour').value)};
  for(const k of fields)p[k]=$('notify-'+k).checked&&!$('notify-'+k).disabled;
  const s=await rpc('phase20_save',{p});if(valid(c)){renderSettings(s);status('Preferências salvas.');}
 });});
 $('notify-telegram-connect').addEventListener('click',()=>void action(async c=>{
  const url=await rpc('phase20_telegram_link',{p_unlink:false});if(!valid(c))return;
  if(!/^https:\/\/t\.me\/[A-Za-z0-9_]{5,32}\?start=[0-9a-f]{32}$/.test(url))throw Error('Link inválido.');
  $('notify-link').href=url;$('notify-link').hidden=false;status('Abra o Telegram e toque em Iniciar em até 10 minutos. Depois atualize as preferências. Não compartilhe o link.');
 }));
 $('notify-telegram-unlink').addEventListener('click',()=>void action(async c=>{if(!confirm('Desvincular o Telegram desta conta?'))return;await rpc('phase20_telegram_link',{p_unlink:true});if(valid(c)){$('notify-link').hidden=true;$('notify-link').removeAttribute('href');await loadSettings(true);status('Telegram desvinculado.');}}));
 $('notify-reload').addEventListener('click',()=>{if(!dirty||confirm('Descartar preferências ainda não salvas?'))void loadSettings(true);});
 $('notify-test').addEventListener('click',()=>void action(async c=>{if(dirty)throw Error('Salve suas preferências primeiro.');await rpc('phase20_test',{p_group:c.g});if(valid(c)){status('Teste registrado. A entrega externa depende da configuração do servidor.');page=0;await refresh();}}));
 $('notify-all-read').addEventListener('click',async()=>{const c=ctx();try{if(!valid(c))return;await rpc('phase20_read',{p_group:c.g,p_id:null});await refresh();}catch(e){if(valid(c))$('notify-status').textContent=errorText(e);}});
 $('notify-prev').addEventListener('click',()=>{if(page>0){page--;pager();void refresh();}});
 $('notify-next').addEventListener('click',()=>{if(more){page++;more=false;pager();void refresh();}});
 return {reset,loadSettings,refresh,isAvailable:()=>ready};
}
