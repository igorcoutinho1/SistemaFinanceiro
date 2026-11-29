import { supabase } from './supabase.js';
import { fetchTransactions, monthRange } from './reports.js';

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
    let version=0,enabled=false,config=null,dirty=false,payment=null,transferId=null,writing=false;
    const status=$('wallet-message'), pane=$('wallet-content');
    const payDialog=$('invoice-dialog'),transferDialog=$('transfer-dialog');
    const say=(s,bad=false)=>{status.textContent=s;status.style.color=bad?'var(--danger)':'var(--success)';};
    const setAvailable = v => {
        enabled=Boolean(v);
        pane.hidden=!enabled;
        $('wallet-install-msg').hidden=enabled;
    };
    function reset(){
        version++;config=null;dirty=false;payment=null;transferId=null;
        setAvailable(false);status.textContent='';
        for(const id of ['invoice-list','movement-list']) $(id).replaceChildren();
        $('card-close').value='';$('card-due').value='';$('invoice-receipt').value='';
        $('invoice-detail').textContent='';$('transfer-form').reset();
        if(payDialog.open)payDialog.close();if(transferDialog.open)transferDialog.close();
    }
    function node(tag,txt,cls){const n=document.createElement(tag);n.textContent=txt;if(cls)n.className=cls;return n;}
    function button(label,fn){const b=node('button',label,'btn outline');b.type='button';b.addEventListener('click',fn);return b;}
    function renderInvoices(rows,moves,group){
        const list=$('invoice-list');list.replaceChildren();
        const managed=rows.filter(t=>t.type==='expense'&&t.wallet_name==='Cartão de Crédito'&&t.card_reference_date);
        const legacy=rows.filter(t=>t.type==='expense'&&t.wallet_name==='Cartão de Crédito'&&!t.card_reference_date&&t.status==='pending');
        $('legacy-card-msg').textContent=legacy.length ? legacy.length+' compra(s) antiga(s) pendente(s) permanecem no Dashboard; não foram migradas automaticamente.' : '';
        const bills=new Map();
        for(const t of managed){if(!bills.has(t.due_date))bills.set(t.due_date,[]);bills.get(t.due_date).push(t);}
        for(const [due,items] of bills){
            const pending=items.filter(t=>t.status==='pending');
            const total=items.reduce((s,t)=>s+Math.round(Number(t.amount)*100),0)/100;
            const amount=pending.reduce((s,t)=>s+Math.round(Number(t.amount)*100),0)/100;
            const box=node('article','','phase15-invoice');
            box.append(node('h4','Fatura '+dateBR(due)),node('p',brl(total)+' · '+(pending.length?'Pendente':'Liquidada')));
            const lines=node('ul','');
            for(const t of items)lines.append(node('li',String(t.title)+' · '+brl(t.amount)+' · '+(t.status==='paid'?'Pago':'Pendente')));
            box.append(lines);
            if(pending.length)box.append(button('Anexar comprovante e pagar '+brl(amount),()=>{
                if(writing||getGroupId()!==group)return;
                payment={group,due,ids:pending.map(t=>String(t.id)),amount};
                $('invoice-detail').textContent='Vencimento '+dateBR(due)+' · '+pending.length+' lançamento(s) · '+brl(amount)+' pela Conta Principal';
                $('invoice-receipt').value='';$('invoice-pay-msg').textContent='';
                payDialog.showModal();
            }));
            else {
                const paid=moves.find(w=>w.kind==='invoice_payment'&&w.invoice_due===due);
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
            const kind=w.kind==='invoice_payment'?'Pagamento de fatura':w.kind==='reversal'?'Estorno':'Transferência';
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
            const [cfg,rows]=await Promise.all([supabase.from('card_settings').select('closing_day,due_day').eq('financial_group_id',group).maybeSingle(),fetchTransactions(group,range)]);
            if(cfg.error)throw cfg.error;
            if(v!==version||group!==getGroupId())return;
            config=cfg.data;
            if(!dirty){$('card-close').value=config?.closing_day??'';$('card-due').value=config?.due_day??'';}
            $('card-save').hidden=getRole()!=='admin';
            $('card-close').disabled=$('card-due').disabled=getRole()!=='admin';
            $('card-config-note').textContent=config?'Novas compras seguem o ciclo configurado. Compras existentes mantêm o vencimento.':'Cartão sem configuração. O administrador deve definir os dias.';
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
    $('card-config').addEventListener('input',()=>{dirty=true;});
    $('card-config').addEventListener('submit',e=>{e.preventDefault();void write(async()=>{
        const group=getGroupId();if(!group||getRole()!=='admin')return;
        if(!confirm('Alterar ciclo para novas compras? As existentes não serão modificadas.'))return;
        await rpc('phase15_save_card',{p_group:group,p_close:Number($('card-close').value),p_due:Number($('card-due').value)});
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
        const up=await supabase.storage.from('receipts').upload(path,file,{contentType:file.type,upsert:false});
        if(up.error)throw up.error;
        if(p.group!==getGroupId())throw Error('Grupo alterado durante upload.');
        await rpc('phase15_pay_invoice',{p_group:p.group,p_due:p.due,p_expected_ids:p.ids,p_amount:p.amount,p_receipt_path:path});
        if(p.group!==getGroupId())return;
        payDialog.close();payment=null;say('Fatura liquidada.');await onChange();await refresh();
    },e.currentTarget,$('invoice-pay-msg'));});
    for(const dialog of [payDialog,transferDialog])dialog.addEventListener('cancel',e=>{if(writing)e.preventDefault();});
    return {reset,setAvailable,isAvailable:()=>enabled,refresh,refreshIfVisible:()=> $('view-wallets').style.display!=='none' ? refresh():Promise.resolve()};
}
