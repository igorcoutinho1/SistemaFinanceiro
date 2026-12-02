import { supabase } from './supabase.js';
import { canDelete } from './family-analysis-model.js';

const $=id=>document.getElementById(id);
const brl=n=>Number(n).toLocaleString('pt-BR',{style:'currency',currency:'BRL'});
const errorText=e=>['PGRST202','42703'].includes(e?.code)?'Execute o SQL da Fase 16 e recarregue.':(e?.message||'Falha inesperada.');
const wallets=['Conta Principal','Vale Alimentação','Cartão de Crédito','Reserva'];
export function safeReceiptUrl(value){
    try{const u=new URL(value);if(u.origin==='https://bwohtlstxxbbinfqbjjm.supabase.co'&&u.pathname.startsWith('/storage/v1/object/public/receipts/'))return u.href;}catch{}
    return '';
}
export function parseSearchAmount(value){
    const s=String(value||'').trim().replace(/^R\$\s*/i,'');
    let n;
    if(/^\d{1,3}(\.\d{3})+(,\d{1,2})?$/.test(s))n=Number(s.replace(/\./g,'').replace(',','.'));
    else if(/^\d+([,.]\d{1,2})?$/.test(s))n=Number(s.replace(',','.'));
    else return null;
    return Number.isFinite(n)&&n>0&&n<=1000000000?n:null;
}
const node=(tag,txt,cls)=>{const e=document.createElement(tag);e.textContent=txt??'';if(cls)e.className=cls;return e;};
const button=(txt,fn)=>{const b=node('button',txt,'btn outline');b.type='button';b.addEventListener('click',fn);return b;};
const autoIncome=t=>t.type==='income'&&(/^(Salário Automático - |VA Automático - )/.test(t.title||'')||['Salário Mensal Automático','VA Automático'].includes(t.title));
export function setupHistory({getGroupId,getUserId,getRole,getCardLabel,onDelete,onChange,onOpenMonth}){
    let generation=0,context=0,page=0,hasMore=false,criteria=null,active=null,writing=false;
    const edit=$('edit-dialog'),receipt=$('history-receipt-dialog');
    const current=()=>({group:getGroupId(),user:getUserId(),context});
    const valid=c=>c&&c.group&&c.group===getGroupId()&&c.user===getUserId()&&c.context===context;
    const canEdit=t=>!!t&&t.edit_revision!=null&&!(t.card_reference_date&&t.status==='paid')&&(getRole()==='admin'||(t.created_by===getUserId()&&t.status==='pending'));
    const canReceipt=t=>!!t&&t.edit_revision!=null&&t.status==='paid'&&(getRole()==='admin'||(!t.card_reference_date&&t.created_by===getUserId()));
    function close(){if(edit.open)edit.close();if(receipt.open)receipt.close();active=null;$('history-file').value='';$('edit-form').reset();}
    function pager(){
        $('history-prev').disabled=page===0||!criteria;
        $('history-next').disabled=!hasMore;
        $('history-page').textContent='Página '+(page+1);
    }
    function reset(){
        generation++;context++;page=0;criteria=null;hasMore=false;close();
        $('history-search').reset();$('history-results').replaceChildren();$('history-message').textContent='Pesquise em todo o histórico familiar.';$('phase16-feedback').textContent='';pager();
    }
    async function rpc(name,args){const {data,error}=await supabase.rpc(name,args);if(error)throw error;return data;}
    async function search(){
        const c=current(),seq=++generation;
        if(!c.group||!criteria)return;
        const args={...criteria,p_group:c.group,p_offset:page*50};
        $('history-message').textContent='Consultando histórico…';
        try{
            const data=await rpc('phase16_search',args);
            if(!valid(c)||seq!==generation)return;
            if(!Array.isArray(data))throw Error('Resposta inválida.');
            hasMore=data.length>50;
            const rows=data.slice(0,50),list=$('history-results');list.replaceChildren();
            for(const t of rows){
                const li=node('li','','phase16-result'),details=node('div','');
                details.append(node('strong',t.title),node('p',String(t.due_date||'').split('-').reverse().join('/')+' · '+(t.type==='income'?'Receita':'Despesa')+' · '+brl(t.amount)+' · '+(t.status==='paid'?'Pago':'Pendente')),node('p',[t.category_name,t.wallet_name,t.card_id?getCardLabel(t.card_id):null,t.created_by_name].filter(Boolean).join(' · ')));
                const actions=node('div','','phase16-actions');
                actions.append(button('Ver mês',()=>{if(valid(c))onOpenMonth(t.due_date);}));
                if(canEdit(t))actions.append(button('Editar',()=>{if(valid(c))openEdit(t);}));
                if(canDelete(t,getRole(),getUserId()))actions.append(button('Excluir',()=>{if(valid(c))onDelete(t);}));
                if(canReceipt(t))actions.append(button(t.receipt_url?'Trocar comprovante':'Anexar comprovante',()=>{if(valid(c))openReceipt(t);}));
                const url=safeReceiptUrl(t.receipt_url);
                if(url){const a=node('a','Ver comprovante','receipt-link');a.href=url;a.target='_blank';a.rel='noopener noreferrer';actions.append(a);}
                li.append(details,actions);list.append(li);
            }
            $('history-message').textContent=rows.length?rows.length+' lançamento(s) nesta página.':'Nenhum lançamento encontrado.';
            pager();
        }catch(e){if(valid(c)&&seq===generation){$('history-results').replaceChildren();hasMore=false;pager();$('history-message').textContent=errorText(e);}}
    }
    function openEdit(t){
        if(writing||!canEdit(t)||!getGroupId())return;
        const w=t.wallet_name||'Conta Principal';
        if(!wallets.includes(w))return alert('Carteira antiga não suportada pelo editor.');
        close();active={...current(),t,mode:'edit'};
        $('edit-title').value=t.title||'';$('edit-amount').value=t.amount;$('edit-date').value=t.due_date;
        $('edit-category').value=t.category_name||'Geral';$('edit-wallet').value=w;
        const automatic=autoIncome(t),card=Boolean(t.card_reference_date);
        $('edit-title').disabled=$('edit-category').disabled=automatic;
        $('edit-date').disabled=$('edit-wallet').disabled=automatic||card;
        $('edit-note').textContent=card?'Data e carteira seguem a fatura. Edite somente esta parcela.':automatic?'Receita automática: somente o valor pode ser corrigido.':t.status==='paid'?'Lançamento liquidado: a correção altera saldos e relatórios. Confira o comprovante.':'A edição afeta somente este lançamento.';
        $('edit-message').textContent='';edit.showModal();
    }
    function openReceipt(t){
        if(writing||!canReceipt(t)||!getGroupId())return;
        close();active={...current(),t,mode:'receipt'};
        $('history-receipt-note').textContent=t.card_reference_date?'O comprovante será substituído em toda a fatura.':'O novo arquivo será associado ao lançamento sem alterar valor ou status.';
        $('history-receipt-message').textContent='';receipt.showModal();
    }
    async function write(form,target,fn){
        if(writing)return;writing=true;
        const b=form.querySelector('button[type="submit"]');b.disabled=true;
        const c=active;
        try{await fn(c);}catch(e){if(valid(c)&&active===c)$(target).textContent=errorText(e);}finally{writing=false;b.disabled=false;}
    }
    async function finish(c,msg){
        if(!valid(c))return;
        close();$('phase16-feedback').textContent=msg;
        try{await onChange();}catch(e){if(valid(c))$('phase16-feedback').textContent=msg+' Atualize a página para consultar os saldos.';}
    }
    $('history-search').addEventListener('submit',e=>{
        e.preventDefault();page=0;hasMore=false;
        const term=$('history-term').value.trim();
        criteria={p_term:term,p_amount:parseSearchAmount(term),p_status:$('history-status').value,p_type:$('history-type').value};
        pager();void search();
    });
    $('history-prev').addEventListener('click',()=>{if(page>0){page--;pager();void search();}});
    $('history-next').addEventListener('click',()=>{if(hasMore){page++;hasMore=false;pager();void search();}});
    $('edit-cancel').addEventListener('click',()=>{if(!writing)close();});
    $('history-receipt-cancel').addEventListener('click',()=>{if(!writing)close();});
    for(const d of [edit,receipt])d.addEventListener('cancel',e=>{e.preventDefault();if(!writing)close();});
    $('edit-form').addEventListener('submit',e=>{e.preventDefault();void write(e.currentTarget,'edit-message',async c=>{
        if(!valid(c)||c.mode!=='edit'||!canEdit(c.t))throw Error('Abra o lançamento novamente.');
        const t=c.t,amount=Number($('edit-amount').value);
        if(!Number.isFinite(amount)||amount<=0)throw Error('Valor inválido.');
        if(!confirm(t.status==='paid'?'Confirmar correção de lançamento liquidado? Saldos e relatórios serão recalculados.':'Confirmar edição deste lançamento?'))return;
        await rpc('phase16_edit',{p_group:c.group,p_id:String(t.id),p_revision:t.edit_revision,p_title:$('edit-title').value,p_amount:amount,p_date:$('edit-date').value,p_category:$('edit-category').value,p_wallet:$('edit-wallet').value});
        await finish(c,'Lançamento atualizado.');
    });});
    $('history-receipt-form').addEventListener('submit',e=>{e.preventDefault();void write(e.currentTarget,'history-receipt-message',async c=>{
        if(!valid(c)||c.mode!=='receipt'||!canReceipt(c.t))throw Error('Abra o comprovante novamente.');
        const f=$('history-file').files[0],ext={'application/pdf':'pdf','image/jpeg':'jpg','image/png':'png','image/webp':'webp'}[f?.type];
        if(!f||!ext||f.size>10*1024*1024)throw Error('Anexe PDF, JPG, PNG ou WEBP de até 10 MB.');
        if(!confirm('Confirmar novo comprovante? O arquivo anterior não será excluído automaticamente.'))return;
        const path='phase16-'+crypto.randomUUID()+'.'+ext;
        const {error}=await supabase.storage.from('receipts').upload(path,f,{contentType:f.type,upsert:false});
        if(error)throw error;
        if(!valid(c))throw Error('Grupo alterado durante o envio.');
        await rpc('phase16_receipt',{p_group:c.group,p_id:String(c.t.id),p_revision:c.t.edit_revision,p_path:path});
        await finish(c,'Comprovante atualizado.');
    });});
    return {reset,canEdit,canReceipt,openEdit,openReceipt,refreshIfVisible:()=>criteria&&$('view-history').style.display!=='none'?search():Promise.resolve()};
}
