// Read-only monthly payment totals; wallet transfers and income are not expenses.
export function paymentSummary(rows) {
    const paid=[], pending=[];
    let paidCents=0,pendingCents=0;
    for(const t of rows){
        if(t.type!=='expense'||(t.status!=='paid'&&t.status!=='pending'))continue;
        const amount=Number(t.amount);
        if(!Number.isFinite(amount))continue;
        const cents=Math.round(amount*100);
        if(!Number.isSafeInteger(cents)||cents<0)continue;
        if(t.status==='paid'){paid.push(t);paidCents+=cents;}
        else{pending.push(t);pendingCents+=cents;}
    }
    const byDue=(a,b)=>String(a.due_date||'').localeCompare(String(b.due_date||''))||String(a.title||'').localeCompare(String(b.title||''),'pt-BR');
    paid.sort(byDue);pending.sort(byDue);
    const totalCents=paidCents+pendingCents;
    return {paid,pending,paidCents,pendingCents,totalCents,percent:totalCents>0?Math.round(paidCents/totalCents*100):null};
}
