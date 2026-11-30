import { supabase } from './supabase.js';
import { amountTone, setAmountTone } from './presentation.js';

const months = ['Janeiro','Fevereiro','Março','Abril','Maio','Junho','Julho','Agosto','Setembro','Outubro','Novembro','Dezembro'];
const brl = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });
const number = new Intl.NumberFormat('pt-BR', { useGrouping: false, minimumFractionDigits: 2, maximumFractionDigits: 2 });
const money = cents => brl.format(cents / 100);
const decimal = cents => number.format(cents / 100);
const cents = value => {
    const n = Number(value);
    if (value == null || !Number.isFinite(n) || !Number.isSafeInteger(Math.round(n * 100))) {
        throw new Error('Valor monetário inválido no banco de dados.');
    }
    return Math.round(n * 100);
};
const esc = value => String(value ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const $ = id => document.getElementById(id);
const yearDate = year => `${year}-01-01`;

export function monthRange(value) {
    if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(value)) throw new Error('Selecione um mês válido.');
    const [y, m] = value.split('-').map(Number);
    return { from: `${value}-01`, before: `${m === 12 ? y + 1 : y}-${String(m === 12 ? 1 : m + 1).padStart(2,'0')}-01` };
}

// Paginação: não assumir que o limite padrão de 1000 registros seja suficiente.
// Ordenação estável (data e chave primária) e autorização sempre pelo RLS.
export async function fetchTransactions(groupId, { from, before, status, columns = '*' } = {}) {
    if (!groupId) throw new Error('Grupo familiar não identificado.');
    let offset = 0;
    const all = [];
    while (true) {
        let q = supabase.from('transactions').select(columns).eq('financial_group_id', groupId);
        if (from) q = q.gte('due_date', from);
        if (before) q = q.lt('due_date', before);
        if (status) q = q.eq('status', status);
        const { data, error } = await q.order('due_date', { ascending: true }).order('id', { ascending: true }).range(offset, offset + 499);
        if (error) throw error;
        if (!Array.isArray(data)) throw new Error('Resposta inválida ao consultar lançamentos.');
        if (!data.length) return all;
        all.push(...data);
        offset += data.length;
    }
}

export function summarizeYear(rows, priorRows, year) {
    const result = months.map(month => ({ month, income: 0, expense: 0, pending: 0, balance: 0, accumulated: 0 }));
    const categories = new Map();
    let opening = 0;
    for (const t of priorRows) {
        if (t.status !== 'paid') continue;
        if (t.type === 'income') opening += cents(t.amount);
        if (t.type === 'expense') opening -= cents(t.amount);
    }
    for (const t of rows) {
        const date = String(t.due_date ?? '');
        const month = Number(date.slice(5, 7));
        if (!date.startsWith(`${year}-`) || month < 1 || month > 12 || !Number.isInteger(month)) continue;
        const r = result[month - 1];
        const amount = cents(t.amount);
        if (t.status === 'paid' && t.type === 'income') r.income += amount;
        if (t.status === 'paid' && t.type === 'expense') {
            r.expense += amount;
            const category = String(t.category_name || 'Outros').trim() || 'Outros';
            const key = category.toLocaleLowerCase('pt-BR');
            const current = categories.get(key) || { label: category, value: 0 };
            current.value += amount;
            categories.set(key, current);
        }
        if (t.status === 'pending' && t.type === 'expense') r.pending += amount;
    }
    let accumulated = opening;
    const total = { income: 0, expense: 0, pending: 0, balance: 0 };
    for (const r of result) {
        r.balance = r.income - r.expense;
        accumulated += r.balance;
        r.accumulated = accumulated;
        for (const k of Object.keys(total)) total[k] += r[k];
    }
    return { rows: result, total, opening, closing: accumulated, categories: [...categories.values()].sort((a,b) => b.value - a.value) };
}

// Texto não confiável não deve ser executado como fórmula pelo Excel.
// Campos numéricos são gerados separadamente e preservam sinal e vírgula decimal.
export function csvText(value) {
    let s = String(value ?? '');
    if (/^[\s\uFEFF\u0000-\u001f]*[=+\-@]/u.test(s) || /^[\t\r\n]/.test(s)) s = "'" + s;
    return '"' + s.replace(/"/g, '""') + '"';
}
const csv = lines => '\uFEFF' + lines.join('\r\n') + '\r\n';
const line = values => values.map(csvText).join(';');
const dateBR = value => String(value ?? '').split('-').reverse().join('/');

export function transactionsCSV(rows) {
    return csv([
        line(['Data/Vencimento','Tipo','Status','Descrição','Categoria','Carteira','Valor (R$)','Débito automático','Parcela','Autor','Comprovante anexado']),
        ...rows.map(t => [
            ...[dateBR(t.due_date), t.type === 'income' ? 'Receita' : 'Despesa', t.status === 'paid' ? 'Pago' : 'Pendente', t.title, t.category_name, t.wallet_name || 'Conta Principal'].map(csvText),
            decimal(cents(t.amount)),
            ...[t.auto_debit ? 'Sim' : 'Não', t.installment_info, t.created_by_name, t.receipt_url ? 'Sim' : 'Não'].map(csvText)
        ].join(';'))
    ]);
}
export function summaryCSV(report) {
    return csv([
        line(['Mês','Receitas pagas (R$)','Despesas pagas (R$)','Despesas pendentes (R$)','Balanço mensal (R$)','Saldo acumulado real (R$)']),
        ...report.rows.map(r => [csvText(r.month), ...[r.income,r.expense,r.pending,r.balance,r.accumulated].map(decimal)].join(';')),
        [csvText('Total do ano'), ...[report.total.income,report.total.expense,report.total.pending,report.total.balance,report.closing].map(decimal)].join(';')
    ]);
}
function downloadCSV(content, filename) {
    const url = URL.createObjectURL(new Blob([content], { type: 'text/csv;charset=utf-8;' }));
    const a = document.createElement('a');
    a.href = url; a.download = filename;
    document.body.appendChild(a); a.click(); a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
}

function render(report) {
    $('rep-year-income').textContent = money(report.total.income);
    $('rep-year-expense').textContent = money(report.total.expense);
    $('rep-year-balance').textContent = money(report.total.balance);
    $('rep-year-pending').textContent = money(report.total.pending);
    $('report-opening').textContent = money(report.opening);
    $('report-closing').textContent = money(report.closing);
    for(const [id,value] of [['rep-year-income',report.total.income],['rep-year-expense',-report.total.expense],['rep-year-balance',report.total.balance],['rep-year-pending',-report.total.pending],['report-opening',report.opening],['report-closing',report.closing]])setAmountTone($(id),value);
    $('annual-monthly-tbody').innerHTML = report.rows.map(r => `<tr><th scope="row">${r.month}</th><td class="amount-${amountTone(r.income)}">${money(r.income)}</td><td class="amount-${amountTone(-r.expense)}">${money(r.expense)}</td><td class="amount-${amountTone(-r.pending)}">${money(r.pending)}</td><td class="amount-${amountTone(r.balance)}">${money(r.balance)}</td><td class="amount-${amountTone(r.accumulated)}">${money(r.accumulated)}</td></tr>`).join('');
    const max = Math.max(1, ...report.rows.flatMap(r => [r.income,r.expense]));
    const h = n => Math.min(100,Math.max(0,n/max*100));
    $('annual-visual-chart').innerHTML = report.rows.map(r => `<div class="annual-month" title="${r.month}: receitas ${money(r.income)}; despesas ${money(r.expense)}"><div class="annual-bar-pair"><div class="annual-bar annual-income" style="height:${h(r.income)}%"></div><div class="annual-bar annual-expense" style="height:${h(r.expense)}%"></div></div><span>${r.month.slice(0,3)}</span></div>`).join('');
    const totalExpense = report.total.expense;
    $('annual-category-charts').innerHTML = report.categories.length ? report.categories.map(c => {
        const pct = totalExpense > 0 ? Math.max(0,Math.min(100,c.value/totalExpense*100)) : 0;
        return `<div class="chart-label"><span>${esc(c.label)}</span><span>${money(c.value)}</span></div><div class="chart-bar-bg"><div class="chart-bar-fill" style="width:${pct}%"></div></div>`;
    }).join('') : '<p class="report-muted">Nenhuma despesa paga neste ano.</p>';
}

export function setupReports({ getGroupId, getMonth }) {
    const yearInput = $('report-year');
    const yearButton = $('btn-export-year-csv');
    const summaryButton = $('btn-export-summary-csv');
    const monthButton = $('btn-export-month-csv');
    const message = $('report-message');
    let version = 0;
    let busy = false;
    yearInput.value = new Date().getFullYear();
    function year() {
        const y = Number(yearInput.value);
        if (!Number.isInteger(y) || y < Number(yearInput.min) || y > Number(yearInput.max)) throw new Error('Informe um ano válido (2020 a 2100).');
        return y;
    }
    function reset() {
        version++;
        for (const id of ['rep-year-income','rep-year-expense','rep-year-balance','rep-year-pending','report-opening','report-closing']) $(id).textContent = '—';
        for (const id of ['annual-monthly-tbody','annual-visual-chart','annual-category-charts']) $(id).replaceChildren();
        message.textContent = '';
        yearButton.disabled = summaryButton.disabled = true;
    }
    async function readReport(group, y) {
        const [rows, prior] = await Promise.all([
            fetchTransactions(group, { from: yearDate(y), before: yearDate(y+1), columns: 'id,due_date,type,status,amount,category_name' }),
            fetchTransactions(group, { before: yearDate(y), status:'paid', columns:'id,due_date,type,status,amount' })
        ]);
        return summarizeYear(rows, prior, y);
    }
    async function refresh() {
        const id = ++version;
        const group = getGroupId();
        if (!group) { reset(); return; }
        yearButton.disabled = summaryButton.disabled = true;
        message.textContent = 'Atualizando relatório…';
        try {
            const y = year();
            const report = await readReport(group,y);
            if (id !== version || group !== getGroupId()) return;
            render(report);
            message.textContent = `Atualizado às ${new Date().toLocaleTimeString('pt-BR')}. Regime por vencimento, somente liquidados nos saldos.`;
            yearButton.disabled = summaryButton.disabled = busy;
        } catch (e) {
            if (id !== version || group !== getGroupId()) return;
            reset(); message.textContent = `Não foi possível carregar o relatório: ${e.message || e}`;
        }
    }
    async function exportFile(kind) {
        const group = getGroupId();
        if (!group || busy) return;
        const buttons = [yearButton,summaryButton,monthButton];
        busy = true; buttons.forEach(b => b.disabled = true);
        try {
            let content, filename;
            if (kind === 'month') {
                const m = getMonth();
                content = transactionsCSV(await fetchTransactions(group, monthRange(m)));
                filename = `financeiro-lancamentos-${m}.csv`;
            } else {
                const y = year();
                if (kind === 'summary') content = summaryCSV(await readReport(group,y));
                else content = transactionsCSV(await fetchTransactions(group,{from:yearDate(y),before:yearDate(y+1)}));
                filename = `financeiro-${kind === 'summary' ? 'resumo' : 'lancamentos'}-${y}.csv`;
            }
            if (group !== getGroupId()) throw new Error('O grupo familiar mudou. Faça a exportação novamente.');
            downloadCSV(content,filename);
        } catch (e) { alert(`Não foi possível exportar: ${e.message || e}`); }
        finally {
            busy = false;
            monthButton.disabled = !getGroupId();
            if (getGroupId() && $('view-reports').style.display !== 'none') void refresh();
        }
    }
    yearInput.addEventListener('change', () => void refresh());
    monthButton.addEventListener('click', () => void exportFile('month'));
    yearButton.addEventListener('click', () => void exportFile('year'));
    summaryButton.addEventListener('click', () => void exportFile('summary'));
    reset();
    return { reset, refresh, refreshIfVisible: () => $('view-reports').style.display !== 'none' ? refresh() : Promise.resolve() };
}
