import assert from 'node:assert/strict';
import { readFileSync, readdirSync } from 'node:fs';
const load=async name=>import('data:text/javascript;base64,'+Buffer.from(readFileSync(new URL('../frontend/js/'+name+'.js',import.meta.url),'utf8')).toString('base64'));
const {paymentSummary}=await load('payments-model');
const {calendarModel,monthCells,shiftMonth}=await load('calendar-model');
const {limitMetrics}=await load('card-limits-model');
const {canDelete,familyTotals}=await load('family-analysis-model');
const {syncResult,receiptExtension}=await load('phase29-model');
const {receiptPath,signedUrlAllowed}=await load('receipt-model');
const rows=new Map(),expected=new Map();
for(const line of readFileSync(new URL('./fixtures/payment-parity.txt',import.meta.url),'utf8').split(/\r?\n/)){
 if(!line||line.startsWith('#'))continue;
 const [name,...v]=line.split('|');
 if(name.startsWith('@'))expected.set(name.slice(1),v.map(Number));
 else {if(!rows.has(name))rows.set(name,[]);const group=rows.get(name);group.push({id:String(group.length+1),title:'Teste',due_date:'2026-12-01',type:v[0],status:v[1],amount:v[2]});}
}
for(const [name,exp] of expected){
 const data=rows.get(name)||[], p=paymentSummary(data),cal=calendarModel(data,'2026-12','2026-12-08');
 assert.deepEqual([p.paidCents,p.pendingCents,p.paid.length,p.pending.length,p.percent??-1],exp,name);
 assert.equal(cal.totals.paidExpense,p.paidCents,name);
 assert.equal(cal.totals.pendingExpense,p.pendingCents,name);
}
assert.equal(expected.size,7);
assert.equal(monthCells('2028-02').filter(Boolean).length,29);
assert.equal(shiftMonth('2026-12',1),'2027-01');
assert.equal(shiftMonth('2027-01',-1),'2026-12');
assert.equal(limitMetrics(100,80).state,'warning');
assert.equal(limitMetrics(100,100).state,'full');
assert.equal(limitMetrics(100,120).available,-2000);
assert.equal(limitMetrics(null,10).state,'unset');
assert.throws(()=>limitMetrics(0,10));
const entry={edit_revision:1,created_by:'test-a',admin_delete_locked:false,type:'expense',status:'pending'};
assert.equal(canDelete(entry,'member','test-a'),true);
assert.equal(canDelete(entry,'member','test-b'),false);
assert.equal(canDelete({...entry,admin_delete_locked:true},'member','test-a'),false);
assert.equal(canDelete({...entry,recurrence_id:'test-r'},'member','test-a'),false);
assert.equal(canDelete({...entry,card_reference_date:'2026-12-01',status:'paid'},'admin','test-a'),false);
const family=familyTotals([{paid_income:'100.10',paid_expense:'20.20',pending_income:'5.00',pending_expense:'10.00',count:2},{paid_income:'10.00',paid_expense:'0.10',pending_income:'0.00',pending_expense:'4.00',count:1}]);
assert.equal(family.total.balance,8980);assert.equal(family.total.projected,8080);assert.equal(family.total.count,3);
const stamp={finance:{revision:1},day:'2026-12-01',notifications:1};
assert.equal(syncResult(stamp,{role:'member',stamp},'member'),'none');
assert.equal(syncResult(stamp,{role:'admin',stamp},'member'),'revoked');
assert.equal(syncResult(stamp,null,'member'),'revoked');
assert.equal(syncResult(stamp,{role:'member',stamp:{...stamp,notifications:2}},'member'),'notifications');
assert.equal(syncResult(stamp,{role:'member',stamp:{...stamp,finance:{revision:2}}},'member'),'full');
assert.equal(syncResult(stamp,{role:'member',stamp},'member',true),'full');
assert.equal(receiptExtension('application/pdf',10*1024*1024),'pdf');
assert.equal(receiptExtension('application/pdf',10*1024*1024+1),null);
assert.equal(receiptExtension('text/html',100),null);
assert.equal(receiptPath('https://example.com/receipt.pdf'),null);
assert.equal(signedUrlAllowed('https://example.com/receipt.pdf','receipt.pdf'),false);
const output=new URL('../frontend/public/',import.meta.url);
assert.deepEqual(readdirSync(output).sort(),['css','icons','index.html','js','manifest.json','success.html','sw.js','version.json']);
for(const dir of ['css','js','icons'])assert.deepEqual(readdirSync(new URL(dir+'/',output)).sort(),readdirSync(new URL('../frontend/'+dir+'/',import.meta.url)).sort());
const version=JSON.parse(readFileSync(new URL('version.json',output),'utf8')).version;
assert.equal(version,readFileSync(new URL('../VERSION',import.meta.url),'utf8').trim());
assert.ok(readFileSync(new URL('index.html',output),'utf8').includes('<title>Financeiro PRO '+version+'</title>'));
console.log('PASS: payment/calendar parity fixtures, card limits, family totals, local permissions, sync decisions, receipts and static output');
