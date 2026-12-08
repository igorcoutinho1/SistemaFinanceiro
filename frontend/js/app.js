import { supabase } from './supabase.js';
import { setupReports, fetchTransactions, monthRange } from './reports.js';
import { createFamilySync } from './family-sync.js';
import { setupWallets, fetchWalletMovements, applyWalletMovements } from './wallets.js';
import { setupHistory } from './history.js';
import {receiptPath,openReceipt} from './receipt-viewer.js';
import { setupGoals, fetchGoalDeltas, applyGoalDeltas } from './goals.js';
import { setupPlanning } from './planning.js';
import { setupAdmin } from './admin.js';
import { setupNotifications } from './notifications.js';
import { setupRecurring } from './recurring.js';
import { setupIntelligence } from './intelligence.js';
import { setupCalendar } from './calendar.js';
import { setupFamilyAnalysis } from './family-analysis.js';
import {setupPdfReports} from './pdf-reports.js';
import {receiptExtension,syncResult} from './phase29-model.js';
import {paymentAmount,mayAdjustPayment} from './payment-real-model.js';
import { canDelete } from './family-analysis-model.js';
import { amountTone, setAmountTone, formatBRL, signedBRL } from './presentation.js';
import { paymentSummary } from './payments-model.js';
/* FASE 14 */

const ui = {
    authContainer: document.getElementById('auth-container'), appLayout: document.getElementById('app-layout'),
    loginForm: document.getElementById('login-form'), registerForm: document.getElementById('register-form'),
    forgotForm: document.getElementById('forgot-form'), authMsg: document.getElementById('auth-msg'),
    userName: document.getElementById('user-name'), userRoleBadge: document.getElementById('user-role-badge'),
    transactionsList: document.getElementById('transactions-list'), btnAddTrx: document.getElementById('btn-add-trx'),
    summaryTotal: document.getElementById('summary-total'), summaryPrevious: document.getElementById('summary-previous'),
    summaryIncome: document.getElementById('summary-income'), summaryExpense: document.getElementById('summary-expense'),
    walletBalancesContainer: document.getElementById('wallet-balances-container'),
    filterMonth: document.getElementById('filter-month'), filterWallet: document.getElementById('filter-wallet'),
    categoryCharts: document.getElementById('category-charts-container'),
    btnSaveSettings: document.getElementById('btn-save-settings'), settingsMsg: document.getElementById('settings-msg'),
    setSalary: document.getElementById('set-salary'), setVa: document.getElementById('set-va'), setVaDay: document.getElementById('set-va-day'),
    adminBudgetsPanel: document.getElementById('admin-budgets-panel'), budgetCategory: document.getElementById('budget-category'),
    budgetLimit: document.getElementById('budget-limit'), btnSaveBudget: document.getElementById('btn-save-budget'),
    budgetMsg: document.getElementById('budget-msg'), budgetsList: document.getElementById('budgets-list'),
    adminFamilyPanel: document.getElementById('admin-family-panel'), memberFamilyPanel: document.getElementById('member-family-panel'),
    btnGenerateInvite: document.getElementById('btn-generate-invite'), inviteCodeBox: document.getElementById('invite-code-box'),
    generatedInviteCode: document.getElementById('generated-invite-code'), btnCopyInvite: document.getElementById('btn-copy-invite'),
    familyMsg: document.getElementById('family-msg'), familyMembersList: document.getElementById('family-members-list'),
    inviteCodeInput: document.getElementById('invite-code-input'), btnRedeemInvite: document.getElementById('btn-redeem-invite'),
    joinFamilyMsg: document.getElementById('join-family-msg'),
    receiptModal: document.getElementById('receipt-modal'), receiptFile: document.getElementById('receipt-file'),
    btnCancelReceipt: document.getElementById('btn-cancel-receipt'), btnConfirmReceipt: document.getElementById('btn-confirm-receipt'),
    receiptMsg: document.getElementById('receipt-msg')
};

let currentGroupId = null;
let currentUserId = null;
let currentUserRole = 'member';
let userMetadata = {};
let pendingTransactionIdToPay = null;
let pendingPayment = null;
const receiptAmount=document.getElementById('receipt-amount'),receiptExpected=document.getElementById('receipt-expected'),receiptAmountNote=document.getElementById('receipt-amount-note');
let receiptBusy=false;
let currentMonthTransactions = [];
let groupBudgets = [];
let activeStatusFilter = 'all';
let activeWalletFilter = 'all';
let dashboardQueue = Promise.resolve();
let authGeneration = 0;
let authInitializing = false;
const reports = setupReports({ getGroupId: () => currentGroupId, getMonth: () => ui.filterMonth.value });
const wallets = setupWallets({getGroupId:()=>currentGroupId,getRole:()=>currentUserRole,onChange:()=>loadTransactions({automate:false,strict:true})});
const historyModule=setupHistory({getGroupId:()=>currentGroupId,getUserId:()=>currentUserId,getRole:()=>currentUserRole,getCardLabel:id=>wallets.cardLabel(id),onDelete:t=>planning.openDelete(t),onChange:()=>loadTransactions({automate:false,strict:true}),onOpenMonth:date=>{
    if(!date)return;
    ui.filterMonth.value=date.slice(0,7);
    document.querySelector('.status-filter-btn[data-status="all"]').click();
    ui.filterWallet.value='all';ui.filterWallet.dispatchEvent(new Event('change'));
    document.querySelector('.menu-item[data-target="view-dashboard"]').click();
    void loadTransactions({automate:false});
}});
const goalsModule=setupGoals({getGroupId:()=>currentGroupId,getUserId:()=>currentUserId,getRole:()=>currentUserRole,onChange:()=>loadTransactions({automate:false,strict:true})});
const planning=setupPlanning({getGroupId:()=>currentGroupId,getUserId:()=>currentUserId,getRole:()=>currentUserRole,onChange:()=>loadTransactions({automate:false,strict:true}),onOpenMonth:date=>{
    if(!date)return;
    ui.filterMonth.value=date.slice(0,7);
    document.querySelector('.status-filter-btn[data-status="all"]').click();
    ui.filterWallet.value='all';ui.filterWallet.dispatchEvent(new Event('change'));
    document.querySelector('.menu-item[data-target="view-dashboard"]').click();
    void loadTransactions({automate:false});
}});
const adminModule=setupAdmin({getGroupId:()=>currentGroupId,getUserId:()=>currentUserId,getRole:()=>currentUserRole});
const notifications=setupNotifications({getGroupId:()=>currentGroupId,getUserId:()=>currentUserId});
const recurring=setupRecurring({getGroupId:()=>currentGroupId,getUserId:()=>currentUserId,getRole:()=>currentUserRole,onChange:()=>loadTransactions({automate:false,strict:true})});
const intelligence=setupIntelligence({getGroupId:()=>currentGroupId,getUserId:()=>currentUserId});
const calendar=setupCalendar({getGroupId:()=>currentGroupId,getUserId:()=>currentUserId,onOpenMonth:date=>{
    if(!date)return;
    ui.filterMonth.value=date.slice(0,7);
    document.querySelector('.status-filter-btn[data-status="all"]').click();
    ui.filterWallet.value='all';ui.filterWallet.dispatchEvent(new Event('change'));
    document.querySelector('.menu-item[data-target="view-dashboard"]').click();
    void loadTransactions({automate:false});
},onOpenInvoices:month=>{
    document.getElementById('wallet-month').value=month;
    document.querySelector('.menu-item[data-target="view-wallets"]').click();
}});
const familyAnalysis=setupFamilyAnalysis({getGroupId:()=>currentGroupId,getUserId:()=>currentUserId});
const pdfReports=setupPdfReports({getGroupId:()=>currentGroupId,getUserId:()=>currentUserId,getName:()=>userMetadata.full_name||ui.userName.textContent});
let syncStamp=null;
const familySync = createFamilySync({
    onStatus: value => { document.getElementById('family-sync-status').textContent = value; },
    onRefresh: async (group,force=false) => {
        const user = currentUserId;
        if (!user || group !== currentGroupId) return;
        const {data,error}=await supabase.rpc('phase29_sync',{p_group:group});
        if(user!==currentUserId||group!==currentGroupId)return;
        if(error)throw new Error(['PGRST202','42883'].includes(error.code)?'Instale o SQL da Fase 29 para sincronizar.':error.message);
        const decision=syncResult(syncStamp,data,currentUserRole,force);
        if(decision==='revoked'){
            resetFamilyContext();
            ui.appLayout.style.display='none';ui.authContainer.style.display='flex';
            ui.authMsg.textContent='Seu vínculo familiar mudou. Entre novamente.';
            await supabase.auth.signOut();return;
        }
        if(decision==='full'){
            await loadTransactions({automate:false,strict:true});
            if(group===currentGroupId&&user===currentUserId&&currentUserRole==='admin')await loadFamilyMembers();
        }else if(decision==='notifications')await notifications.refresh(true);
        if(group===currentGroupId&&user===currentUserId)syncStamp=data.stamp;
    }
});
document.getElementById('sync-now').addEventListener('click',()=>familySync.manual());
function resetFamilyContext() {
    familySync.stop();syncStamp=null;pdfReports.reset();
    currentGroupId = null;
    currentUserRole = 'member';
    currentMonthTransactions = [];
    clearPayments();
    groupBudgets = [];
    pendingTransactionIdToPay = null;pendingPayment=null;receiptAmount.value='';receiptExpected.textContent='';receiptAmountNote.textContent='';
    ui.receiptModal.style.display = 'none';
    ui.receiptFile.value = '';
    ui.inviteCodeBox.style.display = 'none';
    ui.generatedInviteCode.textContent = '';
    for (const el of [ui.transactionsList,ui.walletBalancesContainer,ui.categoryCharts,ui.familyMembersList,ui.budgetsList]) el.replaceChildren();
    for (const el of [ui.summaryIncome,ui.summaryExpense,ui.summaryPrevious,ui.summaryTotal]) {el.textContent = '—';setAmountTone(el,0);}
    document.getElementById('btn-export-month-csv').disabled = true;
    ui.btnAddTrx.disabled = true;
    reports.reset();
    wallets.reset();
    historyModule.reset();
    goalsModule.reset();
    planning.reset();
    adminModule.reset();adminModule.applyRole();notifications.reset();recurring.reset();intelligence.reset();calendar.reset();familyAnalysis.reset();setEntryMode('single');
    if(document.querySelector('.menu-item[data-target="view-admin"]').classList.contains('active'))document.querySelector('.menu-item[data-target="view-dashboard"]').click();
    document.getElementById('goal-dashboard-note').hidden=true;
    document.getElementById('wallet-migration-note').hidden=true;
}

function escapeHtml(str) {
    return String(str ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

function getFirstName() {
    return (userMetadata.full_name || ui.userName.textContent || 'Titular').trim().split(' ')[0];
}

const menuItems = document.querySelectorAll('.menu-item');
const views = document.querySelectorAll('.app-view');
menuItems.forEach(item => {
    item.addEventListener('click', () => {
        menuItems.forEach(btn => btn.classList.remove('active'));
        views.forEach(view => view.style.display = 'none');
        item.classList.add('active');
        const target = item.getAttribute('data-target');
        document.getElementById(target).style.display = 'block';
        if (currentGroupId && target === 'view-reports') void reports.refresh();
        if (currentGroupId && target === 'view-wallets') void wallets.refresh();
        if (currentGroupId && target === 'view-history') void historyModule.refreshIfVisible();
        if (currentGroupId && target === 'view-goals') void goalsModule.refresh();
        if (currentGroupId && target === 'view-admin' && currentUserRole==='admin') void adminModule.refresh();
        if (currentGroupId && target === 'view-transactions' && entryMode==='recurring') void recurring.refresh();
        if (currentGroupId && target === 'view-calendar') void calendar.refresh();
        if (currentGroupId && target === 'view-family-analysis') void familyAnalysis.refresh();
        if (currentGroupId && target === 'view-intelligence') void intelligence.refresh();
        if (currentGroupId && target === 'view-notifications') void notifications.refresh();
        if (currentGroupId && target === 'view-settings') void notifications.loadSettings();
        if (currentGroupId && target === 'view-dashboard') familySync.schedule();
    });
});

const now = new Date();
ui.filterMonth.value = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`;
document.getElementById('trx-date').value = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
ui.filterMonth.addEventListener('change', () => { clearPayments(); if (currentGroupId) loadTransactions(); });

document.querySelectorAll('.status-filter-btn').forEach(btn => {
    btn.addEventListener('click', () => {
        document.querySelectorAll('.status-filter-btn').forEach(b => {
            b.classList.remove('primary');
            b.classList.add('outline');
        });
        btn.classList.remove('outline');
        btn.classList.add('primary');
        activeStatusFilter = btn.getAttribute('data-status');
        renderTransactionsList();
    });
});

ui.filterWallet.addEventListener('change', (e) => {
    activeWalletFilter = e.target.value;
    renderTransactionsList();
});

const authHeading=document.getElementById('auth-heading');
const authSubtitle=document.getElementById('auth-subtitle');
let secondaryBusy=false;
const authForms=[ui.loginForm,ui.registerForm,ui.forgotForm];
function resetPasswordVisibility(){
    for(const button of document.querySelectorAll('[data-password-target]')){
        const field=document.getElementById(button.dataset.passwordTarget);
        field.type='password';button.textContent='Mostrar';button.setAttribute('aria-label','Mostrar senha');button.setAttribute('aria-pressed','false');
    }
}
for(const button of document.querySelectorAll('[data-password-target]')){
    button.addEventListener('click',()=>{
        const field=document.getElementById(button.dataset.passwordTarget);
        const visible=field.type==='password';
        field.type=visible?'text':'password';
        button.textContent=visible?'Ocultar':'Mostrar';
        button.setAttribute('aria-label',visible?'Ocultar senha':'Mostrar senha');
        button.setAttribute('aria-pressed',String(visible));
    });
}
function hideAuthForms() {
    for(const form of authForms)form.style.display='none';
    resetPasswordVisibility();ui.authMsg.textContent='';
}
function switchAuth(form,heading,subtitle,focus=false){
    hideAuthForms();form.style.display='block';
    authHeading.textContent=heading;authSubtitle.textContent=subtitle;
    if(focus)form.querySelector('input')?.focus();
}
function openLogin(focus=false){switchAuth(ui.loginForm,'Acesse sua conta','Organize suas finanças em família.',focus);}
function authLink(id,run){
    document.getElementById(id).addEventListener('click',e=>{e.preventDefault();if(!loginBusy&&!secondaryBusy)run();});
}
authLink('show-register',()=>switchAuth(ui.registerForm,'Crie sua conta','Comece a organizar suas finanças em família.',true));
for(const id of ['show-login-from-reg','show-login-from-forgot'])authLink(id,()=>openLogin(true));
authLink('show-forgot',()=>switchAuth(ui.forgotForm,'Recupere sua senha','Informe o e-mail usado na sua conta.',true));
function setSecondaryBusy(form,busy){
    secondaryBusy=busy;form.setAttribute('aria-busy',String(busy));
    form.querySelector('button[type="submit"]').disabled=busy;
}
function authFeedback(message,tone='text'){
    ui.authMsg.style.color='var(--'+tone+')';ui.authMsg.textContent=message;
}

let loginBusy=false;
const authBox=document.getElementById('login-view'),progress=document.getElementById('login-progress'),loginSubmit=document.getElementById('login-submit');
function loginStage(stage){
    const busy=stage!=='idle';
    loginBusy=busy;authBox.dataset.loading=String(busy);if(busy)resetPasswordVisibility();
    progress.hidden=!busy;loginSubmit.disabled=busy;
    if(busy){
        document.getElementById('login-progress-title').textContent=stage==='auth'?'Autenticando…':'Preparando seu painel…';
        document.getElementById('login-progress-detail').textContent=stage==='auth'?'Verificando sua sessão com segurança.':'Carregando seu vínculo familiar e os dados autorizados.';
        ui.authMsg.textContent='';
    }
}
function showLogin(){
    loginStage('idle');openLogin();
    document.getElementById('login-password').value='';
}
// Não executar consultas Supabase dentro do callback síncrono de Auth.
supabase.auth.onAuthStateChange((event, session) => {
    if (!session) {
        authGeneration++;
        authInitializing = false;
        resetFamilyContext();
        currentUserId = null;
        userMetadata = {};
        if(event!=='INITIAL_SESSION'||!loginBusy)showLogin();
        ui.authContainer.style.display = 'flex';
        ui.appLayout.style.display = 'none';
        return;
    }
    const user = session.user;
    const sameUser = currentUserId === user.id;
    if (!sameUser) {
        authGeneration++;
        authInitializing = false;
        resetFamilyContext();
    }
    currentUserId = user.id;
    userMetadata = user.user_metadata || {};
    ui.userName.textContent = userMetadata.full_name || user.email;
    if (sameUser && (currentGroupId || authInitializing)) return;
    ui.setSalary.value = userMetadata.fixed_salary || '';
    ui.setVa.value = userMetadata.fixed_va || '';
    ui.setVaDay.value = userMetadata.va_day || '';
    const generation = authGeneration;
    authInitializing = true;
    loginStage('loading');
    ui.authContainer.style.display = 'flex';
    ui.appLayout.style.display = 'none';
    setTimeout(async () => {
        if (generation !== authGeneration || currentUserId !== user.id) return;
        try {
            await initDashboard(user);
            if (generation !== authGeneration || !currentGroupId) return;
            loginStage('idle');
            document.getElementById('login-password').value='';
            ui.authContainer.style.display = 'none';
            ui.appLayout.style.display = 'flex';
            ui.appLayout.classList.remove('login-enter');
            void ui.appLayout.offsetWidth;
            ui.appLayout.classList.add('login-enter');
        } catch (e) {
            if (generation !== authGeneration) return;
            resetFamilyContext();
            ui.authMsg.style.color = 'var(--danger)';
            showLogin();
            ui.authMsg.style.color='var(--danger)';
            ui.authMsg.textContent = 'Não foi possível carregar sua família. Confira a conexão e tente novamente.';
        } finally {
            if (generation === authGeneration) authInitializing = false;
        }
    }, 0);
});

ui.loginForm.addEventListener('submit', async (e) => {
    e.preventDefault();if(loginBusy||secondaryBusy)return;
    const email=document.getElementById('login-email').value.trim(),password=document.getElementById('login-password').value;
    loginStage('auth');
    try{
        const {data,error}=await supabase.auth.signInWithPassword({email,password});
        if(error||!data?.session)throw Error('Login não concluído');
        // O evento SIGNED_IN controla o carregamento e a transição.
    }catch{
        if(!authInitializing&&!currentGroupId){
            loginStage('idle');ui.authMsg.style.color='var(--danger)';
            ui.authMsg.textContent='Não foi possível entrar. Confira seu e-mail, senha e conexão.';
        }
    }
});

ui.registerForm.addEventListener('submit', async (e) => {
    e.preventDefault();if(secondaryBusy||loginBusy)return;
    setSecondaryBusy(ui.registerForm,true);resetPasswordVisibility();authFeedback('Criando conta…');
    try{
        const {error}=await supabase.auth.signUp({
            email:document.getElementById('reg-email').value.trim(),
            password:document.getElementById('reg-password').value,
            options:{data:{full_name:document.getElementById('reg-name').value.trim()},emailRedirectTo:`${window.location.origin}/success.html`}
        });
        if(error)throw error;
        document.getElementById('reg-password').value='';
        if(!loginBusy&&ui.registerForm.style.display!=='none')authFeedback('Confira seu e-mail para continuar o cadastro.','success');
    }catch{
        if(!loginBusy&&ui.registerForm.style.display!=='none')authFeedback('Não foi possível criar a conta. Confira os campos e a conexão ou tente recuperar a senha.','danger');
    }finally{setSecondaryBusy(ui.registerForm,false);}
});
ui.forgotForm.addEventListener('submit', async (e) => {
    e.preventDefault();if(secondaryBusy||loginBusy)return;
    setSecondaryBusy(ui.forgotForm,true);authFeedback('Enviando link…');
    try{
        const {error}=await supabase.auth.resetPasswordForEmail(document.getElementById('forgot-email').value.trim(),{redirectTo:`${window.location.origin}/success.html`});
        if(error)throw error;
        if(!loginBusy&&ui.forgotForm.style.display!=='none')authFeedback('Se o e-mail estiver cadastrado, você receberá as instruções de recuperação. Confira também o spam.','success');
    }catch{
        if(!loginBusy&&ui.forgotForm.style.display!=='none')authFeedback('Não foi possível solicitar a recuperação. Confira a conexão e tente novamente.','danger');
    }finally{setSecondaryBusy(ui.forgotForm,false);}
});

document.getElementById('btn-logout').addEventListener('click', () => {
    if (confirm('Tem a certeza que deseja sair?')) supabase.auth.signOut();
});

ui.btnSaveSettings.addEventListener('click', async () => {
    if (!confirm('Deseja atualizar a inteligência financeira do seu perfil?')) return;
    ui.settingsMsg.textContent = 'Salvando automações...';
    ui.settingsMsg.style.color = 'var(--text)';
    const { data, error } = await supabase.auth.updateUser({
        data: {
            fixed_salary: parseFloat(ui.setSalary.value) || 0,
            fixed_va: parseFloat(ui.setVa.value) || 0,
            va_day: parseInt(ui.setVaDay.value) || 1
        }
    });
    if (error) { ui.settingsMsg.style.color = 'var(--danger)'; ui.settingsMsg.textContent = 'Erro: ' + error.message; }
    else {
        userMetadata = data.user.user_metadata;
        ui.settingsMsg.style.color = 'var(--success)';
        ui.settingsMsg.textContent = 'Salvo com sucesso!';
        await loadTransactions();
    }
});

function applyRoleUI() {
    const isAdmin = currentUserRole === 'admin';
    adminModule.applyRole();
    ui.userRoleBadge.textContent = isAdmin ? '👑 Administrador' : '👤 Membro';
    ui.userRoleBadge.className = isAdmin ? 'badge badge-paid' : 'badge badge-auto';
    ui.adminBudgetsPanel.style.display = isAdmin ? 'block' : 'none';
    ui.adminFamilyPanel.style.display = isAdmin ? 'block' : 'none';
    ui.memberFamilyPanel.style.display = isAdmin ? 'none' : 'block';
}

async function initDashboard(user) {
    resetFamilyContext();
    const generation = authGeneration;
    const stillCurrent = () => generation === authGeneration && currentUserId === user.id;
    const displayName = (user.user_metadata && user.user_metadata.full_name) || user.email;
    const {data,error}=await supabase.rpc('phase31_bootstrap',{p_label:displayName});
    if (!stillCurrent()) return;
    if(error)throw error;
    if (!stillCurrent()) return;
    if (!data?.financial_group_id || !['admin','member'].includes(data.role)) throw new Error('Vínculo ou permissão inválida.');
    currentGroupId = data.financial_group_id;
    currentUserRole = data.role;
    applyRoleUI();
    if (currentUserRole === 'admin') await loadFamilyMembers();
    if (!stillCurrent()) return;
    await loadTransactions({ strict: true });
    if (!stillCurrent() || currentGroupId !== data.financial_group_id) return;
    ui.btnAddTrx.disabled = false;
    document.getElementById('btn-export-month-csv').disabled = false;
    await notifications.loadSettings();
    await notifications.refresh();
    if (!stillCurrent()) return;
    await recurring.refresh();
    if (!stillCurrent()) return;
    familySync.start(currentGroupId, wallets.isAvailable(), goalsModule.isAvailable(),wallets.cardsAvailable(),notifications.isAvailable(),recurring.isAvailable());
}

async function loadBudgets() {
    const group = currentGroupId, user = currentUserId;
    const { data, error } = await supabase.from('category_budgets').select('*').eq('financial_group_id', group).order('category_name', { ascending: true });
    if (error) throw error;
    if (group !== currentGroupId || user !== currentUserId) return;
    groupBudgets = data || [];
    if (currentUserRole === 'admin' && ui.budgetsList) {
        if (groupBudgets.length === 0) {
            ui.budgetsList.innerHTML = '<li style="color:var(--muted); font-size:13px;">Nenhuma meta cadastrada.</li>';
        } else {
            ui.budgetsList.innerHTML = groupBudgets.map(b => `
                <li class="expense-item type-expense" style="padding: 10px 14px;">
                    <div class="item-info"><strong>📂 ${escapeHtml(b.category_name)}</strong></div>
                    <div class="item-value"><div style="font-weight:700; color:var(--primary-hover);">Teto: R$ ${Number(b.monthly_limit).toFixed(2).replace('.', ',')}</div></div>
                    <div class="actions-cell"><button class="btn-icon btn-delete-budget" data-id="${b.id}" title="Excluir meta">🗑️</button></div>
                </li>
            `).join('');
        }
    }
}

ui.btnSaveBudget.addEventListener('click', async () => {
    if (currentUserRole !== 'admin') return;
    const cat = ui.budgetCategory.value.trim();
    const limit = parseFloat(ui.budgetLimit.value);
    if (!cat || isNaN(limit) || limit <= 0) {
        ui.budgetMsg.style.color = 'var(--danger)';
        ui.budgetMsg.textContent = 'Informe uma categoria válida e um limite maior que zero.';
        return;
    }
    if (!confirm(`Definir teto mensal de R$ ${limit.toFixed(2)} para a categoria "${cat}"?`)) return;

    ui.btnSaveBudget.disabled = true;
    const { error } = await supabase.from('category_budgets').upsert(
        { financial_group_id: currentGroupId, category_name: cat, monthly_limit: limit },
        { onConflict: 'financial_group_id,category_name' }
    );
    ui.btnSaveBudget.disabled = false;

    if (error) {
        ui.budgetMsg.style.color = 'var(--danger)';
        ui.budgetMsg.textContent = 'Erro ao salvar meta: ' + error.message;
    } else {
        ui.budgetCategory.value = '';
        ui.budgetLimit.value = '';
        ui.budgetMsg.style.color = 'var(--success)';
        ui.budgetMsg.textContent = 'Meta salva com sucesso!';
        await loadTransactions();
    }
});

ui.budgetsList.addEventListener('click', async (e) => {
    const btn = e.target.closest('.btn-delete-budget');
    if (!btn || currentUserRole !== 'admin') return;
    if (confirm('Deseja remover este limite de categoria?')) {
        await supabase.from('category_budgets').delete().eq('id', btn.getAttribute('data-id'));
        await loadTransactions();
    }
});

async function loadFamilyMembers() {
    const group = currentGroupId, user = currentUserId;
    const { data, error } = await supabase.from('memberships').select('user_id, role, member_label').eq('financial_group_id', group);
    if (error) throw error;
    if (group !== currentGroupId || user !== currentUserId) return;
    if (!data || data.length === 0) {
        ui.familyMembersList.innerHTML = '<li style="color:var(--muted); font-size:13px;">Nenhum membro adicional vinculado.</li>';
        return;
    }
    ui.familyMembersList.innerHTML = data.map(m => {
        const roleTag = m.role === 'admin' ? '<span class="badge badge-paid">👑 Admin</span>' : '<span class="badge badge-auto">👤 Membro</span>';
        const removeBtn = (m.role !== 'admin' && m.user_id !== currentUserId)
            ? `<button class="btn-icon btn-remove-member" data-uid="${m.user_id}" title="Remover do grupo">🗑️</button>` : '';
        return `<li class="expense-item type-income" style="padding: 10px 14px;">
            <div class="item-info"><strong>${escapeHtml(m.member_label || 'Integrante')}</strong> ${roleTag}</div>
            <div class="actions-cell">${removeBtn}</div>
        </li>`;
    }).join('');
}

ui.familyMembersList.addEventListener('click', async (e) => {
    const btn = e.target.closest('.btn-remove-member');
    if (!btn) return;
    if (confirm('Deseja desvincular este membro do grupo familiar?')) {
        const group=currentGroupId,user=currentUserId;btn.disabled=true;
        try{
            const {data,error}=await supabase.rpc('phase29_remove_member',{p_group:group,p_user:btn.getAttribute('data-uid')});
            if(group!==currentGroupId||user!==currentUserId)return;
            if(error||data!==true)throw Error(error?.message||'O membro não foi removido.');
            ui.familyMsg.style.color='var(--success)';ui.familyMsg.textContent='Integrante desvinculado.';
            await loadFamilyMembers();familySync.schedule();
        }catch(e){if(group===currentGroupId&&user===currentUserId){ui.familyMsg.style.color='var(--danger)';ui.familyMsg.textContent=e.message||'Falha ao desvincular.';}}
        finally{btn.disabled=false;}
    }
});

ui.btnGenerateInvite.addEventListener('click', async () => {
    ui.familyMsg.textContent = 'Gerando código...';
    const randomPart = Array.from(crypto.getRandomValues(new Uint8Array(6)),b=>b.toString(16).padStart(2,'0')).join('').toUpperCase();
    const inviteCode = `FAM-${randomPart}`;
    const { error } = await supabase.from('family_invites').insert([{
        financial_group_id: currentGroupId,
        invite_code: inviteCode,
        created_by: currentUserId
    }]);
    if (error) {
        ui.familyMsg.style.color = 'var(--danger)';
        ui.familyMsg.textContent = 'Erro ao gerar convite: ' + error.message;
    } else {
        ui.familyMsg.textContent = '';
        ui.generatedInviteCode.textContent = inviteCode;
        ui.inviteCodeBox.style.display = 'block';
    }
});

ui.btnCopyInvite.addEventListener('click', () => {
    navigator.clipboard.writeText(ui.generatedInviteCode.textContent);
    ui.btnCopyInvite.textContent = '✅ Copiado!';
    setTimeout(() => { ui.btnCopyInvite.textContent = '📋 Copiar'; }, 2000);
});

ui.btnRedeemInvite.addEventListener('click', async () => {
    const code = ui.inviteCodeInput.value.trim().toUpperCase();
    if (!code) { ui.joinFamilyMsg.style.color = 'var(--danger)'; ui.joinFamilyMsg.textContent = 'Digite o código de convite.'; return; }
    if (!confirm('Ao vincular-se a um grupo familiar, sua visualização passará a exibir o painel compartilhado. Deseja continuar?')) return;

    ui.btnRedeemInvite.disabled = true;
    ui.joinFamilyMsg.style.color = 'var(--text)';
    ui.joinFamilyMsg.textContent = 'Validando código...';

    const label = userMetadata.full_name || ui.userName.textContent || 'Membro';
    const { data, error } = await supabase.rpc('redeem_family_invite', { p_code: code, p_name: label });
    ui.btnRedeemInvite.disabled = false;

    if (error || !data || !data.success) {
        ui.joinFamilyMsg.style.color = 'var(--danger)';
        ui.joinFamilyMsg.textContent = (data && data.message) || (error && error.message) || 'Código inválido.';
    } else {
        ui.joinFamilyMsg.style.color = 'var(--success)';
        ui.joinFamilyMsg.textContent = data.message;
        ui.inviteCodeInput.value = '';
        const { data: userData } = await supabase.auth.getUser();
        if (userData && userData.user) {
            try { await initDashboard(userData.user); }
            catch (e) {
                resetFamilyContext();
                ui.joinFamilyMsg.style.color = 'var(--danger)';
                ui.joinFamilyMsg.textContent = 'Convite aceito, mas não foi possível carregar o grupo. Saia e entre novamente: ' + (e.message || e);
            }
        }
    }
});

function getFifthBusinessDay(year, month) {
    let count = 0; let day = 1;
    while (count < 5) {
        const wd = new Date(year, month - 1, day).getDay();
        if (wd !== 0 && wd !== 6) count++;
        if (count < 5) day++;
    }
    return `${year}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
}

function renderWalletBalances(walletTotals) {
    const icons={'Conta Principal':'🏦','Vale Alimentação':'🛒','Cartão de Crédito':'💳','Reserva':'💼','Caixinhas':'🎯'};
    ui.walletBalancesContainer.innerHTML=Object.entries(walletTotals).map(([wallet,val])=>`<div class="wallet-balance"><div class="wallet-balance-label">${icons[wallet]||'💼'} ${escapeHtml(wallet)}</div><div class="wallet-balance-value amount-${amountTone(val)}">${formatBRL(val)}</div></div>`).join('');
}

function renderCategoryCharts(categoryTotals) {
    const budgetMap = {};
    groupBudgets.forEach(b => {
        budgetMap[b.category_name.trim().toLowerCase()] = { label: b.category_name.trim(), limit: Number(b.monthly_limit) };
    });

    const mergedCategories = {};
    Object.entries(budgetMap).forEach(([key, info]) => {
        mergedCategories[key] = { label: info.label, spent: 0, limit: info.limit };
    });

    Object.entries(categoryTotals).forEach(([cat, val]) => {
        const key = cat.trim().toLowerCase();
        if (mergedCategories[key]) {
            mergedCategories[key].spent += val;
        } else {
            mergedCategories[key] = { label: cat.trim(), spent: val, limit: null };
        }
    });

    const entries = Object.values(mergedCategories);
    const totalDespesasGeral = Object.values(categoryTotals).reduce((a, b) => a + b, 0);

    if (entries.length === 0) {
        ui.categoryCharts.innerHTML = '<p style="color:var(--muted); font-size: 13px;">Nenhuma despesa ou meta registada neste mês.</p>';
        return;
    }

    ui.categoryCharts.innerHTML = entries.sort((a, b) => b.spent - a.spent).map(item => {
        if (item.limit && item.limit > 0) {
            const rawPct = (item.spent / item.limit) * 100;
            const barWidth = Math.min(rawPct, 100);
            let barColor = 'var(--success)';
            let alertBadge = '';

            if (rawPct >= 100) {
                barColor = 'var(--danger)';
                alertBadge = '<span class="badge badge-limit" style="margin-left:6px;">🚨 Limite Excedido</span>';
            } else if (rawPct >= 80) {
                barColor = 'var(--primary)';
                alertBadge = '<span class="badge badge-pending" style="margin-left:6px;">⚠️ Próximo do Teto</span>';
            }

            return `<div style="margin-bottom: 12px;">
                <div class="chart-label">
                    <span>${escapeHtml(item.label)} ${alertBadge}</span>
                    <span class="chart-value">R$ ${item.spent.toFixed(2)} <span style="color:var(--muted); font-weight:normal; font-size:12px;">/ R$ ${item.limit.toFixed(2)} (${rawPct.toFixed(0)}%)</span></span>
                </div>
                <div class="chart-bar-bg"><div class="chart-bar-fill" style="width: ${barWidth}%; background-color: ${barColor};"></div></div>
            </div>`;
        } else {
            const pct = totalDespesasGeral > 0 ? (item.spent / totalDespesasGeral) * 100 : 0;
            return `<div style="margin-bottom: 12px;">
                <div class="chart-label">
                    <span>${escapeHtml(item.label)} <span style="font-size:11px; color:var(--muted); font-weight:normal;">(sem meta)</span></span>
                    <span class="chart-value">R$ ${item.spent.toFixed(2)} <span style="color:var(--muted); font-weight:normal; font-size:12px;">(${pct.toFixed(0)}%)</span></span>
                </div>
                <div class="chart-bar-bg"><div class="chart-bar-fill" style="width: ${pct}%;"></div></div>
            </div>`;
        }
    }).join('');
}

function clearPayments() {
    const panel=document.getElementById('payments-panel');
    panel.hidden=true;
    for(const status of ['paid','pending']){
        document.getElementById('payments-'+status+'-details').open=false;
        document.getElementById('payments-'+status+'-list').replaceChildren();
        document.getElementById('payments-'+status).textContent='—';
        document.getElementById('payments-'+status+'-count').textContent='';
    }
    document.getElementById('payments-percent').textContent='—';
    document.getElementById('payments-progress').value=0;
    document.getElementById('payments-total').textContent='';
    document.getElementById('payments-context').textContent='';
}
function renderPayments(rows,month) {
    const m=paymentSummary(rows);
    const put=(id,value)=>{document.getElementById(id).textContent=value;};
    const monthDate=new Date(month+'-01T12:00:00');
    put('payments-context',monthDate.toLocaleDateString('pt-BR',{month:'long',year:'numeric'})+' • despesas por vencimento');
    for(const status of ['paid','pending']){
        const items=m[status];
        put('payments-'+status,formatBRL(m[status+'Cents']/100));
        put('payments-'+status+'-count',items.length+' lançamento(s)');
        put('payments-'+status+'-summary',(status==='paid'?'Ver contas pagas':'Ver contas pendentes')+' ('+items.length+')');
        const list=document.getElementById('payments-'+status+'-list');
        const fragment=document.createDocumentFragment();
        for(const t of items){
            const li=document.createElement('li');
            const info=document.createElement('div'),title=document.createElement('strong'),meta=document.createElement('small'),value=document.createElement('span');
            title.textContent=t.title||'Lançamento';
            const due=String(t.due_date||'');
            const date=/^\d{4}-\d{2}-\d{2}$/.test(due)?due.split('-').reverse().join('/'):due;
            meta.textContent='Vencimento: '+date+' · '+(t.wallet_name||'Conta Principal');
            value.textContent=formatBRL(Number(t.amount));
            info.append(title,meta);li.append(info,value);fragment.append(li);
        }
        if(!items.length){const li=document.createElement('li');li.textContent=status==='paid'?'Nenhuma despesa paga neste mês.':'Nenhuma despesa pendente neste mês.';fragment.append(li);}
        list.replaceChildren(fragment);
    }
    put('payments-percent',m.percent===null?'Sem compromissos':m.percent+'%');
    const progress=document.getElementById('payments-progress');progress.value=m.percent??0;progress.hidden=m.percent===null;
    put('payments-total',m.totalCents===0?'Nenhum valor a liquidar no mês.':formatBRL(m.paidCents/100)+' pagos de '+formatBRL(m.totalCents/100));
    document.getElementById('payments-panel').hidden=false;
}
function renderTransactionsList() {
    const isAdmin = currentUserRole === 'admin';
    const filtered = currentMonthTransactions.filter(t => {
        const matchStatus = activeStatusFilter === 'all' || t.status === activeStatusFilter;
        const matchWallet = activeWalletFilter === 'all' || (t.wallet_name || 'Conta Principal') === activeWalletFilter;
        return matchStatus && matchWallet;
    });

    if (filtered.length === 0) {
        ui.transactionsList.innerHTML = '<p style="text-align:center; color:var(--muted); padding: 20px;">Nenhum lançamento encontrado para os filtros selecionados.</p>';
        return;
    }

    ui.transactionsList.innerHTML = filtered.map(t => {
        const isIncome = t.type === 'income';
        const sign = isIncome ? '+' : '-';
        const typeClass = isIncome ? 'type-income' : 'type-expense';
        const colorClass = isIncome ? 'val-income' : 'val-expense';
        const statusClass = t.status === 'paid' ? '' : 'status-pending';
        const statusBadge = t.status === 'paid' ? '<span class="badge badge-paid">Pago</span>' : '<span class="badge badge-pending">Pendente</span>';
        const autoDebitBadge = t.auto_debit ? '<span class="badge badge-auto">🔄 Débito Auto</span>' : '';
        const toggleIcon = t.status === 'paid' ? '✅' : '⏳';
        const dateObj = new Date(t.due_date + 'T00:00:00');
        const dateStr = dateObj.toLocaleDateString('pt-BR').substring(0, 5);
        const installText = t.installment_info ? ` <i>(${escapeHtml(t.installment_info)})</i>` : '';
        const receiptHtml = receiptPath(t.receipt_url) ? `<button type="button" class="receipt-link btn-view-receipt" data-id="${escapeHtml(t.id)}">📎 Ver comprovante</button>` : (t.receipt_url?'<span class="report-muted">Comprovante antigo indisponível</span>':'');
        const authorTag = t.created_by_name ? `<span class="author-tag">👤 ${escapeHtml(t.created_by_name)}</span>` : '';
        const managedCard=Boolean(t.card_reference_date);
        const deleteBtnHtml = canDelete(t,currentUserRole,currentUserId) ? `<button class="btn-icon btn-delete" data-id="${t.id}" title="Excluir" style="font-size: 16px;">🗑️</button>` : '';

        return `<li class="expense-item ${typeClass} ${statusClass}">
            <div class="item-info">
                <div class="item-header"><strong>${escapeHtml(t.title)} ${installText}</strong> ${statusBadge} ${t.recurrence_id?'<span class="badge badge-auto">🔄 Recorrente</span>':''} ${autoDebitBadge} ${receiptHtml}</div>
                <div class="item-meta"><span>📅 ${dateStr}</span><span>📂 ${escapeHtml(t.category_name)}</span><span>💼 ${escapeHtml(t.wallet_name)}</span>${t.card_id?`<span>💳 ${escapeHtml(wallets.cardLabel(t.card_id))}</span>`:''}${authorTag}${currentUserRole==='member'&&t.created_by===currentUserId&&t.admin_delete_locked===true?'<span class="badge badge-auto" title="Protegido contra exclusão por membro">🔒 Protegido</span>':''}</div>
            </div>
            <div class="item-value"><div class="${colorClass}">${sign} R$ ${Number(t.amount).toFixed(2)}</div></div>
            <div class="actions-cell">
                ${managedCard ? `<span class="badge badge-auto" title="Liquidação pela aba Carteiras e Faturas">💳 Fatura</span>` : `<button class="btn-icon btn-toggle-status" data-id="${t.id}" data-status="${t.status}" data-type="${t.type}" title="Pagar / Receber / Pendente">${toggleIcon}</button>`}
                ${historyModule.canEdit(t) ? `<button class="btn-icon btn-edit" data-id="${escapeHtml(t.id)}" title="Editar lançamento" aria-label="Editar lançamento">✏️</button>` : ''}
                ${historyModule.canReceipt(t) ? `<button class="btn-icon btn-manage-receipt" data-id="${escapeHtml(t.id)}" title="Gerenciar comprovante" aria-label="Gerenciar comprovante">📎</button>` : ''}
                ${deleteBtnHtml}
            </div>
        </li>`;
    }).join('');
}

// Serializa atualizações e evita que eventos Realtime executem automações.
function loadTransactions({ automate = true, strict = false } = {}) {
    const group = currentGroupId, user = currentUserId, month = ui.filterMonth.value;
    const job = dashboardQueue.catch(() => {}).then(async () => {
        if (!group || group !== currentGroupId || user !== currentUserId || month !== ui.filterMonth.value) return;
        await loadTransactionsInternal(group,user,month,automate);
        if (group === currentGroupId && user === currentUserId) {
            await reports.refreshIfVisible();
            await wallets.refreshIfVisible();
            await historyModule.refreshIfVisible();
            await goalsModule.refreshIfVisible();
            await adminModule.refreshIfVisible();
            await notifications.refresh();
            await recurring.refreshIfVisible();
            await intelligence.refreshIfVisible();
            await calendar.refreshIfVisible();
            await familyAnalysis.refreshIfVisible();
        }
    });
    dashboardQueue = job;
    // Exibe erros também para os handlers legados que não possuem try/catch.
    job.catch(e => {
        console.error('Falha ao consultar lançamentos:', e);
        if (group === currentGroupId && user === currentUserId && month === ui.filterMonth.value) {
            document.getElementById('family-sync-status').textContent = 'Falha ao carregar dados · tente atualizar';
        }
    });
    return automate && !strict ? job.catch(() => {}) : job;
}
async function loadTransactionsInternal(group,user,month,automate) {
    const stillCurrent = () => group === currentGroupId && user === currentUserId && month === ui.filterMonth.value;
    await loadBudgets();
    if (!stillCurrent()) return;

    const [yyyyStr, mmStr] = month.split('-');
    const startDate = `${yyyyStr}-${mmStr}-01`;
    const maxDays = new Date(yyyyStr, mmStr, 0).getDate();
    const range = monthRange(month);
    let data = await fetchTransactions(group, range);
    if (!stillCurrent()) return;
    if (automate) {

    let needsRefresh = false;
    const todayReal = new Date();
    const todayStr = `${todayReal.getFullYear()}-${String(todayReal.getMonth() + 1).padStart(2, '0')}-${String(todayReal.getDate()).padStart(2, '0')}`;

    const firstName = getFirstName();
    const salaryTitle = `Salário Automático - ${firstName}`;
    const vaTitle = `VA Automático - ${firstName}`;

    const hasSalary = data.some(t => (t.created_by === user || (!t.created_by && t.title === 'Salário Mensal Automático')) && t.type === 'income' && t.category_name === 'Salário' && (t.title === salaryTitle || t.title === 'Salário Mensal Automático'));
    const hasVA = data.some(t => (t.created_by === user || (!t.created_by && t.title === 'VA Automático')) && t.type === 'income' && t.category_name === 'Vale Alimentação' && (t.title === vaTitle || t.title === 'VA Automático'));

    if (stillCurrent() && !hasSalary && userMetadata.fixed_salary > 0) {
        const date5th = getFifthBusinessDay(parseInt(yyyyStr), parseInt(mmStr));
        const stat = date5th <= todayStr ? 'paid' : 'pending';
        const { error: automationError } = await supabase.from('transactions').insert([{
            financial_group_id: group, type: 'income', status: stat, due_date: date5th,
            amount: userMetadata.fixed_salary, title: salaryTitle, category_name: 'Salário',
            wallet_name: 'Conta Principal', created_by: user, created_by_name: firstName
        }]);
        if (automationError) throw automationError;
        needsRefresh = true;
    }

    if (stillCurrent() && !hasVA && userMetadata.fixed_va > 0) {
        const safeDay = Math.max(1, Math.min(maxDays, Number.parseInt(userMetadata.va_day, 10) || 1));
        const dateVA = `${yyyyStr}-${mmStr}-${String(safeDay).padStart(2, '0')}`;
        const stat = dateVA <= todayStr ? 'paid' : 'pending';
        const { error: automationError } = await supabase.from('transactions').insert([{
            financial_group_id: group, type: 'income', status: stat, due_date: dateVA,
            amount: userMetadata.fixed_va, title: vaTitle, category_name: 'Vale Alimentação',
            wallet_name: 'Vale Alimentação', created_by: user, created_by_name: firstName
        }]);
        if (automationError) throw automationError;
        needsRefresh = true;
    }

    for (const t of data) {
        if (!stillCurrent()) return;
        if (!t.recurrence_id && !t.card_reference_date && t.status === 'pending' && t.auto_debit && t.due_date <= todayStr) {
            const { error: autoError } = await supabase.from('transactions').update({ status: 'paid' }).eq('id', t.id).eq('financial_group_id',group).eq('status','pending');
            if (autoError) throw autoError;
            needsRefresh = true;
        }
    }

    if (needsRefresh && stillCurrent()) data = await fetchTransactions(group,range);
    } // fim da automação (não executada na sincronização de leitura)
    if (!stillCurrent()) return;
    const pastData = await fetchTransactions(group, { before: startDate, status:'paid', columns:'id,due_date,amount,type,wallet_name' });
    if (!stillCurrent()) return;
    await wallets.refreshCards(group);
    if (!stillCurrent()) return;
    currentMonthTransactions = data;
    let previousBalance = 0;
    const walletTotals = { 'Conta Principal': 0, 'Vale Alimentação': 0, 'Cartão de Crédito': 0, 'Reserva': 0 };

    if (pastData) {
        pastData.forEach(t => {
            const delta = t.type === 'income' ? Number(t.amount) : -Number(t.amount);
            previousBalance += delta;
            const w = t.wallet_name || 'Conta Principal';
            walletTotals[w] = (walletTotals[w] || 0) + delta;
        });
    }

    let totalIncome = 0; let totalExpense = 0; const categoryTotals = {};
    data.forEach(t => {
        const isIncome = t.type === 'income';
        const amt = Number(t.amount);
        if (t.status === 'paid') {
            const w = t.wallet_name || 'Conta Principal';
            walletTotals[w] = (walletTotals[w] || 0) + (isIncome ? amt : -amt);
        }
        if (isIncome) {
            if (t.status === 'paid') totalIncome += amt;
        } else {
            if (t.status === 'paid') totalExpense += amt;
            const cat = (t.category_name || 'Outros').trim();
            categoryTotals[cat] = (categoryTotals[cat] || 0) + amt;
        }
    });

    const movements = await fetchWalletMovements(group,{before:range.before});
    if (!stillCurrent()) return;
    wallets.setAvailable(movements!==null);
    document.getElementById('wallet-migration-note').hidden=movements!==null;
    if(movements!==null) applyWalletMovements(walletTotals,movements);
    else delete walletTotals.Reserva;
    const goalDeltas=await fetchGoalDeltas(group,range.before);
    if(!stillCurrent())return;
    goalsModule.setAvailable(goalDeltas!==null);
    const goalNote=document.getElementById('goal-dashboard-note');
    goalNote.hidden=goalDeltas===null;
    if(goalDeltas!==null){
        const saved=applyGoalDeltas(walletTotals,goalDeltas);
        const free=(walletTotals['Conta Principal']||0)+(walletTotals.Reserva||0);
        const fmt=n=>n.toLocaleString('pt-BR',{style:'currency',currency:'BRL'});
        goalNote.textContent='Reservado nas caixinhas: '+fmt(saved)+' · Conta Principal + Reserva (fora das caixinhas): '+fmt(free)+'. O saldo consolidado inclui os objetivos.';
    }
    renderWalletBalances(walletTotals);
    renderCategoryCharts(categoryTotals);
    renderTransactionsList();

    const finalTotalBalance = previousBalance + (totalIncome - totalExpense);
    ui.summaryIncome.textContent = `R$ ${totalIncome.toFixed(2).replace('.', ',')}`;
    ui.summaryExpense.textContent = `R$ ${totalExpense.toFixed(2).replace('.', ',')}`;
    ui.summaryPrevious.textContent = signedBRL(previousBalance);
    ui.summaryTotal.textContent = formatBRL(finalTotalBalance);
    ui.summaryIncome.textContent = formatBRL(totalIncome);
    ui.summaryExpense.textContent = formatBRL(totalExpense);
    setAmountTone(ui.summaryPrevious,previousBalance);setAmountTone(ui.summaryTotal,finalTotalBalance);
    setAmountTone(ui.summaryIncome,totalIncome);setAmountTone(ui.summaryExpense,-totalExpense);
    renderPayments(data,month);
    await planning.refresh(group,range.before,walletTotals.Caixinhas||0);
}

let entryMode='single';
function setEntryMode(mode){
    if(!['single','installment','recurring'].includes(mode))return;
    entryMode=mode;
    const recurringMode=mode==='recurring',installmentMode=mode==='installment';
    document.getElementById('entry-standard').hidden=recurringMode;
    document.getElementById('entry-recurring').hidden=!recurringMode;
    document.getElementById('entry-installment-field').hidden=!installmentMode;
    const count=document.getElementById('trx-installments');
    if(!recurringMode){if(!installmentMode)count.value='1';else if(Number(count.value)<2)count.value='2';}
    document.getElementById('entry-mode-note').textContent=recurringMode?'Contas fixas com geração automática. Administradores gerenciam as programações.':installmentMode?'Número definido de parcelas mensais. Informe o valor de cada parcela.':'Um único lançamento de receita ou despesa.';
    document.querySelectorAll('[data-entry-mode]').forEach(b=>{const active=b.dataset.entryMode===mode;b.classList.toggle('primary',active);b.classList.toggle('outline',!active);b.setAttribute('aria-pressed',String(active));});
    if(recurringMode&&currentGroupId)void recurring.refresh();
}
document.querySelectorAll('[data-entry-mode]').forEach(b=>b.addEventListener('click',()=>setEntryMode(b.dataset.entryMode)));
setEntryMode('single');
function isManagedCardForm(){
    return document.getElementById('trx-type').value==='expense' && document.getElementById('trx-wallet').value==='Cartão de Crédito';
}
function updateCardForm(){
    const managed=isManagedCardForm(),status=document.getElementById('trx-status'),auto=document.getElementById('trx-autodebit');
    status.disabled=managed;auto.disabled=managed;
    if(managed){status.value='pending';auto.checked=false;}
    document.getElementById('trx-date-label').textContent=managed?'Data da compra':'Data / Vencimento';
    document.getElementById('card-purchase-note').hidden=!managed;
    document.getElementById('trx-card-field').hidden=!managed;
    document.getElementById('trx-card').required=managed;
}
for(const id of ['trx-type','trx-wallet'])document.getElementById(id).addEventListener('change',updateCardForm);
updateCardForm();
ui.btnAddTrx.addEventListener('click', async () => {
    if (!currentGroupId || !currentUserId) return alert('Grupo familiar não carregado.');
    if (!confirm('Deseja gravar este(s) lançamento(s) financeiro(s)? Verifique se os valores estão corretos.')) return;
    const type = document.getElementById('trx-type').value;
    if(entryMode==='recurring')return;
    const installments = entryMode==='installment'?Number(document.getElementById('trx-installments').value):1;
    if(!Number.isInteger(installments)||(entryMode==='installment'&&installments<2))return alert('Informe pelo menos duas parcelas inteiras.');
    const baseTitle = document.getElementById('trx-title').value;
    const amount = Number(document.getElementById('trx-amount').value);
    const baseDate = document.getElementById('trx-date').value;
    const selectedStatus = document.getElementById('trx-status').value;
    const isAutoDebit = document.getElementById('trx-autodebit').checked;
    const managedCard=isManagedCardForm();
    const cardId=document.getElementById('trx-card').value;
    if(managedCard&&(!wallets.cardsAvailable()||!cardId))return alert('Selecione um cartão ativo em Carteiras e Faturas. Instale a Fase 19 se necessário.');

    if (!baseTitle.trim() || !Number.isFinite(amount) || amount<=0 || amount>1000000000 || Math.abs(amount*100-Math.round(amount*100))>0.00001 || !baseDate || installments<1 || installments>360) return alert('Preencha data, valor positivo, descrição e parcelas válidas.');
    ui.btnAddTrx.textContent = 'Processando...';
    ui.btnAddTrx.disabled = true;

    if(installments>1&&!planning.isAvailable()){
        ui.btnAddTrx.textContent='Gravar Lançamento';ui.btnAddTrx.disabled=false;
        return alert('Instale a migração SQL da Fase 18 antes de cadastrar parcelamentos.');
    }
    const seriesId=installments>1?crypto.randomUUID():null;
    const recordsToInsert = [];
    const [yyyy, mm, dd] = baseDate.split('-').map(Number);
    const authorName = getFirstName();
    const catName = (document.getElementById('trx-category').value || 'Geral').trim();

    for (let i = 0; i < installments; i++) {
        let newM = mm + i;
        const newY = yyyy + Math.floor((newM - 1) / 12);
        newM = ((newM - 1) % 12) + 1;
        const maxDays = new Date(newY, newM, 0).getDate();
        const newD = dd > maxDays ? maxDays : dd;
        recordsToInsert.push({
            financial_group_id: currentGroupId, type, status: (i === 0 ? selectedStatus : 'pending'),
            auto_debit: isAutoDebit, due_date: `${newY}-${String(newM).padStart(2, '0')}-${String(newD).padStart(2, '0')}`,
            amount, title: baseTitle, category_name: catName,
            wallet_name: document.getElementById('trx-wallet').value || 'Conta Principal',
            installment_info: installments > 1 ? `${i + 1}/${installments}` : null,
            ...(seriesId?{installment_series_id:seriesId}:{}),
            created_by: currentUserId, created_by_name: authorName,
            ...(managedCard ? {card_id:cardId,card_reference_date:baseDate,card_installment_offset:i,status:'pending',auto_debit:false}: {})
        });
    }

    const query=supabase.from('transactions').insert(recordsToInsert);
    const {data:inserted,error}=await (managedCard?query.select('due_date'):query);
    ui.btnAddTrx.textContent = 'Gravar Lançamento';
    ui.btnAddTrx.disabled = false;

    if (error) alert('Erro: ' + error.message);
    else {
        document.getElementById('trx-title').value = '';
        document.getElementById('trx-amount').value = '';
        setEntryMode('single');
        document.getElementById('trx-autodebit').checked = false;
        ui.filterMonth.value = (managedCard && inserted?.length ? inserted.map(t=>t.due_date).sort()[0] : baseDate).slice(0,7);
        document.querySelector('.menu-item[data-target="view-dashboard"]').click();
        await loadTransactions();
    }
});

ui.btnCancelReceipt.addEventListener('click', () => {
    if(receiptBusy)return;
    ui.receiptModal.style.display = 'none';
    ui.receiptFile.value = '';
    pendingTransactionIdToPay = null;pendingPayment=null;receiptAmount.value='';receiptExpected.textContent='';receiptAmountNote.textContent='';
});
receiptAmount.addEventListener('input',()=>{
    if(!pendingPayment)return;
    try{const diff=paymentAmount(receiptAmount.value).cents-pendingPayment.cents;receiptAmountNote.textContent=diff===0?'Igual ao valor previsto.':'Diferença: '+(diff>0?'+':'')+formatBRL(diff/100);}
    catch(e){receiptAmountNote.textContent=e.message;}
});

ui.btnConfirmReceipt.addEventListener('click', async () => {
    if(receiptBusy)return;
    const file=ui.receiptFile.files[0],ext=receiptExtension(file?.type,file?.size);
    const group=currentGroupId,user=currentUserId,id=pendingTransactionIdToPay;
    const t=currentMonthTransactions.find(x=>String(x.id)===id);
    if(!ext){ui.receiptMsg.textContent='Anexe PDF, JPG, PNG ou WEBP de até 10 MB.';return;}
    if(!group||!user||!t||!pendingPayment||pendingPayment.group!==group||pendingPayment.user!==user||pendingPayment.id!==id||t.status!=='pending'||t.card_reference_date||t.card_id||t.edit_revision!==pendingPayment.revision){ui.receiptMsg.textContent='Lançamento desatualizado. Abra novamente.';return;}
    let actual;try{actual=paymentAmount(receiptAmount.value);}catch(e){ui.receiptMsg.textContent=e.message;return;}
    const changed=actual.cents!==pendingPayment.cents;
    if(changed&&!mayAdjustPayment(currentUserRole,user,t)){ui.receiptMsg.textContent='Somente administrador ou autor pode corrigir o valor.';return;}
    const valid=()=>group===currentGroupId&&user===currentUserId&&id===pendingTransactionIdToPay;
    receiptBusy=true;ui.btnConfirmReceipt.disabled=true;ui.btnCancelReceipt.disabled=true;ui.receiptMsg.textContent='Enviando comprovante…';
    try{
        if(changed){const {data:ready,error}=await supabase.rpc('phase41_payment_ready',{p_group:group});if(error||ready!==true)throw Error('Ajuste de valor ainda indisponível. Confirme a instalação da migração 041 com o administrador. Nenhum pagamento foi registrado.');}
        if(!valid())return;
        const path='phase29-'+crypto.randomUUID()+'.'+ext;
        const {error:up}=await supabase.storage.from('receipts').upload(path,file,{contentType:file.type,upsert:false,cacheControl:'0'});
        if(up)throw up;
        if(!valid())return;
        const args={p_group:group,p_id:id,p_revision:pendingPayment.revision,p_path:path};
        const {error}=await supabase.rpc(changed?'phase41_pay_expense':'phase29_pay_expense',changed?{...args,p_amount:actual.decimal}:args);
        if(error)throw error;
        if(!valid())return;
        ui.receiptModal.style.display='none';ui.receiptFile.value='';ui.receiptMsg.textContent='';pendingTransactionIdToPay=null;pendingPayment=null;receiptAmount.value='';receiptExpected.textContent='';receiptAmountNote.textContent='';
        await loadTransactions({automate:false,strict:true});
    }catch(e){if(valid()){ui.receiptMsg.style.color='var(--danger)';ui.receiptMsg.textContent='Não foi possível registrar pagamento: '+(e.message||e);}else if(group===currentGroupId&&user===currentUserId){alert('Pagamento registrado; não foi possível atualizar a tela. Consulte o lançamento antes de repetir.');}}
    finally{receiptBusy=false;ui.btnConfirmReceipt.disabled=false;ui.btnCancelReceipt.disabled=false;familySync.schedule();}
});

ui.transactionsList.addEventListener('click', async (e) => {
    const btn = e.target.closest('button');
    if (!btn) return;
    const id = btn.getAttribute('data-id');
    if(btn.classList.contains('btn-view-receipt')){
        const group=currentGroupId,user=currentUserId,t=currentMonthTransactions.find(row=>String(row.id)===id);
        if(t&&group&&user)void openReceipt(t.receipt_url,()=>group===currentGroupId&&user===currentUserId);
        return;
    }
    if(btn.classList.contains('btn-edit')||btn.classList.contains('btn-manage-receipt')){
        const t=currentMonthTransactions.find(row=>String(row.id)===id);
        if(btn.classList.contains('btn-edit'))historyModule.openEdit(t);else historyModule.openReceipt(t);
        return;
    }

    if (btn.classList.contains('btn-toggle-status')) {
        const currentStatus = btn.getAttribute('data-status');
        const type = btn.getAttribute('data-type');
        if (currentStatus === 'pending') {
            if (type === 'expense') {
                const t=currentMonthTransactions.find(x=>String(x.id)===id);
                if(!t||t.status!=='pending'||t.card_reference_date||t.card_id||t.edit_revision==null)return alert('Lançamento desatualizado. Atualize os dados.');
                let expected;try{expected=paymentAmount(String(t.amount));}catch(e){return alert(e.message);}
                pendingTransactionIdToPay = id;pendingPayment={id,group:currentGroupId,user:currentUserId,revision:t.edit_revision,cents:expected.cents};
                receiptExpected.textContent='Valor previsto: '+formatBRL(expected.cents/100);
                receiptAmount.value=expected.decimal.replace('.',',');receiptAmount.readOnly=!mayAdjustPayment(currentUserRole,currentUserId,t);
                receiptAmountNote.textContent=receiptAmount.readOnly?'Somente administrador ou autor pode corrigir o valor.':'Igual ao valor previsto.';
                ui.receiptFile.value='';ui.receiptModal.style.display = 'flex';
                ui.receiptMsg.textContent = '';
                return;
            } else if (!confirm('Confirma o recebimento deste valor? O seu saldo será atualizado.')) return;
        } else if (!confirm('Deseja reverter para PENDENTE? O valor sairá do seu saldo e o comprovante continuará salvo.')) return;

        const group=currentGroupId,user=currentUserId,t=currentMonthTransactions.find(x=>String(x.id)===id);
        if(!t||t.status!==currentStatus||t.edit_revision==null)return alert('Lançamento desatualizado. Atualize os dados.');
        btn.disabled=true;btn.textContent='...';
        const {error}=await supabase.from('transactions').update({status:currentStatus==='paid'?'pending':'paid'}).eq('id',id).eq('financial_group_id',group).eq('status',currentStatus).eq('edit_revision',t.edit_revision).select('id').single();
        if(group!==currentGroupId||user!==currentUserId)return;
        btn.disabled=false;
        if (error) alert('Não foi possível alterar o status: ' + error.message);
        await loadTransactions();
    }

    if (btn.classList.contains('btn-delete')) {
        planning.openDelete(currentMonthTransactions.find(t=>String(t.id)===id));
    }
});
