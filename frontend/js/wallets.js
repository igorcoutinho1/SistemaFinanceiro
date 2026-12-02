import { supabase } from './supabase.js';
import { fetchTransactions, monthRange } from './reports.js';
import { setupCardLimits } from './card-limits.js';

const $ = id => document.getElementById(id);
const brl = n => Number(n).toLocaleString('pt-BR',{style:'currency',currency:'BRL'});
const today = () => { const d=new Date(); return [d.getFullYear(),String(d.getMonth()+1).padStart(2,'0'),String(d.getDate()).padStart(2,'0')].join('-'); };
const dateBR = d => String(d).split('-').reverse().join('/');
const missing = e => e?.code==='PGRST205' || e?.code==='42P01';
const message = e => e?.message || 'Falha inesperada.';

export async function fetchWalletMovements(group,{from,before}={}) {
    const all=[];
    for(let offset=0;;) {
        let q=supabase.from('wallet_movements').select('*').eq('financial_group_id',group);
        if(from) q=q.gte('movement_date',from);
        if(before) q=q.lt('movement_date',before);
        const {data,error}=await q.order('movement_date').order('id').range(offset,offset+499);
        if(error){if(missing(error)) return null;throw error;}
        if(!data?.length) return all;
        all.push(...data);offset+=data.length;
    }
}
export function applyWalletMovements(totals,rows) {
    for(const r of rows || []) {
        const amount=Math.round(Number(r.amount)*100);
        if(!Number.isSafeInteger(amount)||amount<=0) throw Error('Movimentação inválida.');
        for(const [wallet,delta] of [[r.source_wallet,-amount],[r.destination_wallet,amount]]) {
            totals[wallet]=(Math.round((totals[wallet]||0)*100)+delta)/100;
        }
    }
    return totals;
}
export function setupWallets({getGroupId,getRole,onChange}) {
    let version=0,enabled=false,config=null,dirty=false,payment=null,transferId=null,writing=false,cards=[],cardsReady=false,cardEpoch=0,cardRequest=0,newId=null;
    const limits=setupCardLimits({getGroupId});let limitReady=false;
    const status=$('wallet-message'), pane=$('wallet-content');
    const payDialog=$('invoice-dialog'),transferDialog=$('transfer-dialog');
    const say=(s,bad=false)=>{status.textContent=s;status.style.color=bad?'var(--danger)':'var(--success)';};
    const setAvailable = v => {
        enabled=Boolean(v);
        pane.hidden=!enabled;
        $('wallet-install-msg').hidden=enabled;
    };
    function reset(){
        limits.reset();limitReady=false;$('card-limit-fields').hidden=true;$('card-alert-percent').disabled=true;$('card-limit').disabled=true;
        version++;cardEpoch++;cardRequest++;cards=[];cardsReady=false;config=null;dirty=false;payment=null;transferId=null;newId=null;
        $('card-config').reset();$('card-list').replaceChildren();$('card-select').replaceChildren();$('trx-card').replaceChildren();$('card-migration-msg').hidden=true;
        setAvailable(false);status.textContent='';
        for(const id of ['invoice-list','movement-list']) $(id).replaceChildren();
        $('card-close').value='';$('card-due').value='';$('invoice-receipt').value='';
        $('invoice-detail').textContent='';$('transfer-form').reset();
        if(payDialog.open)payDialog.close();if(transferDialog.open)transferDialog.close();
    }
    function node(tag,txt,cls){const n=document.createElement(tag);n.textContent=txt;if(cls)n.className=cls;return n;}
    function button(label,fn){const b=node('button',label,'btn outline');b.type='button';b.addEventListener('click',fn);return b;}
    const cardLabel=id=>{const c=cards.find(x=>x.id===id);return c?c.bank_name+' · '+c.card_name:'Cartão original';};
    function fillCardForm(){
        config=cards.find(c=>c.id===$('card-select').value)||null;
        newId=config?null:crypto.randomUUID();
        $('card-bank').value=config?.bank_name||'';$('card-name').value=config?.card_name||'';
        $('card-close').value=config?.closing_day??'';$('card-due').value=config?.due_day??'';$('card-active').checked=config?.active??true;
        $('card-limit').value=config?.credit_limit??'';$('card-alert-percent').value=config?.alert_percent??80;
        dirty=false;
    }
    function renderCards(){
        const admin=getRole()==='admin',list=$('card-list');list.replaceChildren();
        for(const c of cards){
            const article=node('article','','phase19-card');
            article.append(node('h4',c.bank_name+' · '+c.card_name),node('p','Fechamento: '+(c.closing_day??'—')+' · Vencimento: '+(c.due_day??'—')),node('small',c.active?'Ativo':'Inativo'));
            if(admin)article.append(button('Editar',()=>{$('card-select').value=c.id;fillCardForm();$('card-bank').focus();}));
            list.append(article);
        }
        if(!cards.length)list.append(node('p','Nenhum cartão cadastrado.'));
        const selected=$('card-select').value,chosen=$('trx-card').value;
        const opts=$('card-select');opts.replaceChildren(new Option('Cadastrar novo cartão',''));
        for(const c of cards)opts.add(new Option(cardLabel(c.id),c.id));
        opts.value=cards.some(c=>c.id===selected)?selected:'';
        $('trx-card').replaceChildren(new Option('Selecione o cartão',''));
        for(const c of cards.filter(c=>c.active&&c.closing_day!=null&&c.due_day!=null))$('trx-card').add(new Option(cardLabel(c.id),c.id));
        if([...$('trx-card').options].some(o=>o.value===chosen))$('trx-card').value=chosen;
        $('card-config').hidden=!admin;
        if(!dirty)fillCardForm();
    }
    async function refreshCards(group){
        const epoch=cardEpoch,request=++cardRequest;
        const {data,error}=await supabase.from('credit_cards').select('*').eq('financial_group_id',group).order('bank_name').order('id');
        if(epoch!==cardEpoch||request!==cardRequest||group!==getGroupId())return;
        if(error){
            if(!missing(error))throw error;
            cardsReady=false;cards=[];$('card-migration-msg').hidden=false;$('card-config').hidden=true;$('trx-card').replaceChildren(new Option('Instale a Fase 19',''));$('card-list').replaceChildren();return;
        }
        const nextCards=data||[],unchanged=cardsReady&&JSON.stringify(cards)===JSON.stringify(nextCards),previousReady=limitReady;
        cardsReady=true;cards=nextCards;$('card-migration-msg').hidden=true;
        const probe=await supabase.from('credit_cards').select('credit_limit,alert_percent').eq('financial_group_id',group).limit(0);
        if(epoch!==cardEpoch||request!==cardRequest||group!==getGroupId())return;
        limitReady=!probe.error;
        $('card-limit-fields').hidden=!limitReady;$('card-limit').disabled=!limitReady;$('card-alert-percent').disabled=!limitReady;
        if(!unchanged||previousReady!==limitReady)renderCards();
    }
    function renderInvoices(rows,moves,group){
        const list=$('invoice-list');list.replaceChildren();
        const managed=rows.filter(t=>t.type==='expense'&&t.wallet_name==='Cartão de Crédito'&&t.card_reference_date);
        const legacy=rows.filter(t=>t.type==='expense'&&t.wallet_name==='Cartão de Crédito'&&!t.card_reference_date&&t.status==='pending');
        $('legacy-card-msg').textContent=legacy.length ? legacy.length+' compra(s) antiga(s) pendente(s) permanecem no Dashboard; não foram migradas automaticamente.' : '';
        const bills=new Map();
        for(const t of managed){const key=String(t.card_id||'legacy')+'|'+t.due_date;if(!bills.has(key))bills.set(key,[]);bills.get(key).push(t);}
        for(const [,items] of bills){
            const due=items[0].due_date,cardId=items[0].card_id,label=cardLabel(cardId);
            const pending=items.filter(t=>t.status==='pending');
            const total=items.reduce((s,t)=>s+Math.round(Number(t.amount)*100),0)/100;
            const amount=pending.reduce((s,t)=>s+Math.round(Number(t.amount)*100),0)/100;
            const box=node('article','','phase15-invoice');
            box.append(node('h4',label+' · Fatura '+dateBR(due)),node('p',brl(total)+' · '+(pending.length?'Pendente':'Liquidada')));
            const lines=node('ul','');
            for(const t of items)lines.append(node('li',String(t.title)+' · '+brl(t.amount)+' · '+(t.status==='paid'?'Pago':'Pendente')));
            box.append(lines);
            if(pending.length&&cardsReady&&cardId)box.append(button('Anexar comprovante e pagar '+brl(amount),()=>{
                if(writing||getGroupId()!==group)return;
                payment={group,due,cardId,ids:pending.map(t=>String(t.id)),amount};
                $('invoice-detail').textContent=label+' · Vencimento '+dateBR(due)+' · '+pending.length+' lançamento(s) · '+brl(amount)+' pela Conta Principal';
                $('invoice-receipt').value='';$('invoice-pay-msg').textContent='';
                payDialog.showModal();
            }));
            else {
                const paid=moves.find(w=>w.kind==='invoice_payment'&&w.invoice_due===due&&w.card_id===cardId);
                if(paid)box.append(node('small','Baixa registrada em '+new Date(paid.created_at).toLocaleString('pt-BR')));
            }
            list.append(box);
        }
        if(!bills.size)list.append(node('p','Nenhuma fatura gerenciada neste mês.','report-muted'));
    }
    function renderMoves(rows,group){
        const list=$('movement-list');list.replaceChildren();
        const reversed=new Set(rows.filter(w=>w.reversal_of).map(w=>w.reversal_of));
        for(const w of rows.slice().reverse()){
            const li=node('li','','phase15-movement');
            const kind=w.kind==='invoice_payment'?'Pagamento de fatura · '+cardLabel(w.card_id):w.kind==='reversal'?'Estorno':'Transferência';
            const desc=node('div','');
            desc.append(node('strong',kind+' · '+brl(w.amount)),node('p',dateBR(w.movement_date)+' · '+w.source_wallet+' → '+w.destination_wallet));
            li.append(desc);
            if(w.kind==='transfer'&&!reversed.has(w.id)&&getRole()==='admin')li.append(button('Estornar',()=>void write(async()=>{
                if(getGroupId()!==group)throw Error('Grupo alterado.');
                if(!confirm('Estornar esta transferência? Será registrado um movimento inverso na mesma data.'))return;
                await rpc('phase15_reverse_transfer',{p_group:group,p_id:w.id});
                say('Estorno registrado.');await onChange();await refresh();
            })));
            list.append(li);
        }
        if(!rows.length)list.append(node('li','Nenhuma movimentação interna neste mês.'));
    }
    async function refresh(){
        const group=getGroupId(),month=$('wallet-month').value;
        if(!group||!month)return;
        const v=++version;
        try{
            const range=monthRange(month);
            const moves=await fetchWalletMovements(group,range);
            if(v!==version||group!==getGroupId())return;
            setAvailable(moves!==null);
            if(moves===null)return;
            const [rows]=await Promise.all([fetchTransactions(group,range),refreshCards(group),limits.refresh()]);
            if(v!==version||group!==getGroupId())return;
            $('card-config-note').textContent='Cada cartão tem um ciclo próprio. Alterações valem para novas compras; vencimentos anteriores são preservados.';
            renderInvoices(rows,moves,group);renderMoves(moves,group);
        }catch(e){if(v===version&&group===getGroupId())say(message(e),true);}
    }
    async function rpc(name,args){const {data,error}=await supabase.rpc(name,args);if(error)throw error;return data;}
    async function write(fn,form=null,errorTarget=null){
        if(writing)return;
        writing=true;
        const controls=form?[...form.querySelectorAll('button[type="submit"]')]:[];
        controls.forEach(b=>b.disabled=true);
        try{await fn();}catch(e){if(errorTarget)errorTarget.textContent=message(e);else say(message(e),true);}finally{writing=false;controls.forEach(b=>b.disabled=false);}
    }
    $('wallet-month').value=today().slice(0,7);
    $('wallet-month').addEventListener('change',()=>void refresh());
    $('card-select').addEventListener('change',fillCardForm);
    $('card-config').addEventListener('input',()=>{dirty=true;});
    $('card-config').addEventListener('submit',e=>{e.preventDefault();void write(async()=>{
        const group=getGroupId();if(!group||!cardsReady||getRole()!=='admin')return;
        if(!confirm('Salvar cartão? As compras existentes mantêm seus vencimentos.'))return;
        const id=config?.id||newId||crypto.randomUUID();
        const args={p_group:group,p_id:id,p_revision:config?.revision??null,p_bank:$('card-bank').value,p_name:$('card-name').value,p_close:Number($('card-close').value),p_due:Number($('card-due').value),p_active:$('card-active').checked};
        if(limitReady){
            const raw=$('card-limit').value,limit=raw===''?null:Number(raw),alert=Number($('card-alert-percent').value);
            if((limit!==null&&(!Number.isFinite(limit)||limit<=0||limit>1000000000))||!Number.isInteger(alert)||alert<1||alert>100)throw Error('Informe limite positivo ou vazio e alerta de 1 a 100%.');
            await rpc('phase24_save_card',{...args,p_limit:limit,p_alert:alert});
        }else await rpc('phase19_save_card',args);
        dirty=false;
        if(group!==getGroupId())return;
        dirty=false;say('Configuração salva.');await onChange();await refresh();
    },e.currentTarget);});
    $('open-transfer').addEventListener('click',()=>{
        if(writing||!getGroupId()||!enabled)return;
        transferId=crypto.randomUUID();$('transfer-form').reset();$('transfer-date').value=today();$('transfer-msg').textContent='';transferDialog.showModal();
    });
    $('close-transfer').addEventListener('click',()=>{if(!writing)transferDialog.close();});
    $('transfer-form').addEventListener('submit',e=>{e.preventDefault();void write(async()=>{
        const group=getGroupId(),source=$('transfer-source').value,destination=$('transfer-destination').value,amount=Number($('transfer-amount').value),date=$('transfer-date').value;
        if(!group||!transferId||source===destination||!Number.isFinite(amount)||amount<=0)throw Error('Preencha uma transferência válida.');
        if(!confirm('Transferir '+brl(amount)+' de '+source+' para '+destination+'? Confira o saldo da carteira de origem.'))return;
        await rpc('phase15_transfer',{p_group:group,p_id:transferId,p_source:source,p_destination:destination,p_amount:amount,p_date:date});
        if(group!==getGroupId())return;
        transferDialog.close();transferId=null;say('Transferência registrada.');await onChange();await refresh();
    },e.currentTarget,$('transfer-msg'));});
    $('close-invoice').addEventListener('click',()=>{if(!writing)payDialog.close();});
    $('invoice-form').addEventListener('submit',e=>{e.preventDefault();void write(async()=>{
        const p=payment,file=$('invoice-receipt').files[0];
        if(!p||p.group!==getGroupId())throw Error('Selecione novamente a fatura.');
        const ext={'application/pdf':'pdf','image/jpeg':'jpg','image/png':'png','image/webp':'webp'}[file?.type];
        if(!file||!ext||file.size>10*1024*1024)throw Error('Anexe PDF, JPG, PNG ou WEBP de até 10 MB.');
        if(!confirm('Liquidar toda a fatura de '+brl(p.amount)+'? A baixa não poderá ser desfeita nesta versão.'))return;
        const path='phase15-'+crypto.randomUUID()+'.'+ext;
        const up=await supabase.storage.from('receipts').upload(path,file,{contentType:file.type,upsert:false,cacheControl:'0'});
        if(up.error)throw up.error;
        if(p.group!==getGroupId())throw Error('Grupo alterado durante upload.');
        await rpc('phase19_pay_invoice',{p_group:p.group,p_card:p.cardId,p_due:p.due,p_expected_ids:p.ids,p_amount:p.amount,p_receipt_path:path});
        if(p.group!==getGroupId())return;
        payDialog.close();payment=null;say('Fatura liquidada.');await onChange();await refresh();
    },e.currentTarget,$('invoice-pay-msg'));});
    for(const dialog of [payDialog,transferDialog])dialog.addEventListener('cancel',e=>{if(writing)e.preventDefault();});
    return {reset,setAvailable,isAvailable:()=>enabled,cardsAvailable:()=>cardsReady,cardLabel,refreshCards,refresh,refreshIfVisible:()=> $('view-wallets').style.display!=='none' ? refresh():Promise.resolve()};
}
