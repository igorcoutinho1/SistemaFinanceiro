import { supabase } from './supabase.js';

// Realtime INSERT/UPDATE por grupo + consulta periódica para DELETE/reconexão.
// Não assinar DELETE global: eventos de exclusão têm limitações de RLS.
export function createFamilySync({ onRefresh, onStatus }) {
    let channel = null, timer = null, debounce = null, generation = 0;
    let activeGroup = null, running = false, queued = false;
    let realtimeReady = false,forcePending=false;
    function status(value) { onStatus(value); }
    function stop() {
        generation++;
        activeGroup = null;
        clearInterval(timer); clearTimeout(debounce);
        timer = debounce = null;
        queued = false; realtimeReady = false;forcePending=false;
        if (channel) { const old = channel; channel = null; void supabase.removeChannel(old).catch(console.warn); }
        status('Sincronização desconectada');
    }
    // Não interrompe digitação, seleção de campos ou confirmação em diálogos.
    const editing=()=>!!document.querySelector('dialog[open]')||document.getElementById('receipt-modal')?.style.display==='flex'||!!document.activeElement?.closest('input,select,textarea,[contenteditable="true"]');
    async function run() {
        if (!activeGroup || document.hidden) return;
        if(editing()){queued=true;return;}
        if (running) { queued = true; return; }
        const g = generation, group = activeGroup;
        const force=forcePending;forcePending=false;queued=false;running = true;
        try {
            await onRefresh(group,force);
            if (g === generation) status(`${realtimeReady ? 'Realtime ativo' : 'Consulta periódica'} · ${new Date().toLocaleTimeString('pt-BR')}`);
        } catch (e) {
            if (g === generation) status('Falha ao sincronizar · '+(e?.message||'nova tentativa automática'));
            console.warn('Sincronização familiar:', e);
        } finally {
            running = false;
            if (queued) { queued = false; schedule(); }
        }
    }
    function schedule() {
        if (!activeGroup || document.hidden) return;
        clearTimeout(debounce);
        debounce = setTimeout(() => void run(), 850);
    }
    function start(groupId,phase15=false,phase17=false,phase19=false,phase20=false,phase21=false) {
        if (!groupId || activeGroup === groupId) return;
        stop();
        activeGroup = groupId;
        const g = generation;
        status('Conectando sincronização…');
        const filter = `financial_group_id=eq.${groupId}`;
        channel = supabase.channel(`family-${groupId}-${g}`);
        for (const table of ['transactions','category_budgets',...(phase15?['wallet_movements','card_settings']:[]),...(phase17?['savings_goals','savings_movements']:[]),...(phase19?['credit_cards']:[]),...(phase20?['family_notifications']:[]),...(phase21?['recurring_expenses']:[])]) {
            for (const event of ['INSERT','UPDATE']) {
                channel.on('postgres_changes', { event, schema:'public', table, filter }, () => { if (g === generation) schedule(); });
            }
        }
        channel.subscribe(state => {
            if (g !== generation) return;
            realtimeReady = state === 'SUBSCRIBED';
            status(realtimeReady ? 'Realtime conectado' : 'Sincronização por consulta periódica');
            if (realtimeReady) schedule();
        });
        // Realtime ativo: consulta de segurança a cada 60 s; fallback a cada 30 s.
        timer = setInterval(() => {if(!realtimeReady||Math.floor(Date.now()/30000)%2===0)void run();},30000);
    }
    document.addEventListener('focusout',()=>{if(queued)schedule();});
    document.addEventListener('close',()=>{if(queued)schedule();},true);
    window.addEventListener('focus', schedule);
    window.addEventListener('online', schedule);
    document.addEventListener('visibilitychange', () => { if (!document.hidden) schedule(); });
    return { start, stop, schedule,manual:()=>{forcePending=true;void run();} };
}
