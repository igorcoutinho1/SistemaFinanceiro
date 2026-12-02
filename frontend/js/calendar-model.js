export function shiftMonth(m,offset){if(!/^\d{4}-(0[1-9]|1[0-2])$/.test(m))throw Error('Mês inválido');const [y,n]=m.split('-').map(Number),i=y*12+n-1+offset;return String(Math.floor(i/12)).padStart(4,'0')+'-'+String(i%12+1).padStart(2,'0');}

export function monthCells(m){if(!/^\d{4}-(0[1-9]|1[0-2])$/.test(m))throw Error('Mês inválido');const [y,n]=m.split('-').map(Number);const first=new Date(Date.UTC(y,n-1,1)).getUTCDay(),days=new Date(Date.UTC(y,n,0)).getUTCDate(),size=Math.ceil((first+days)/7)*7;return Array.from({length:size},(_,i)=>i>=first&&i<first+days?m+'-'+String(i-first+1).padStart(2,'0'):null);}

export function cents(v){const n=Math.round(Number(v)*100);if(v==null||!Number.isSafeInteger(n)||n<0)throw Error('Valor monetário inválido');return n;}

export function plus(a,b){const n=a+b;if(!Number.isSafeInteger(n))throw Error('Total fora do limite seguro');return n;}

export function calendarModel(rows,month,today,kind='all',status='all'){
 const days=new Map(),totals={paidIncome:0,pendingIncome:0,paidExpense:0,pendingExpense:0,overdueExpense:0,count:0};
 const dates=new Set(monthCells(month).filter(Boolean)),seen=new Set();
 for(const t of rows){
  if(!dates.has(t.due_date)||!['income','expense'].includes(t.type)||!['paid','pending'].includes(t.status))continue;
  if(seen.has(String(t.id)))continue;seen.add(String(t.id));
  const invoice=t.type==='expense'&&t.wallet_name==='Cartão de Crédito'&&Boolean(t.card_reference_date)&&Boolean(t.card_id);
  const k=invoice?'invoice':t.type,overdue=t.status==='pending'&&t.type==='expense'&&t.due_date<today;
  if(kind!=='all'&&kind!==k)continue;
  if(status==='overdue'?!overdue:status!=='all'&&status!==t.status)continue;
  const amount=cents(t.amount),key=(t.status==='paid'?'paid':'pending')+(t.type==='income'?'Income':'Expense');
  totals[key]=plus(totals[key],amount);if(overdue)totals.overdueExpense=plus(totals.overdueExpense,amount);totals.count++;
  let d=days.get(t.due_date);if(!d){d={date:t.due_date,income:0,expense:0,pending:0,overdue:0,events:new Map()};days.set(t.due_date,d);}
  d[t.type]=plus(d[t.type],amount);if(t.status==='pending')d.pending++;if(overdue)d.overdue++;
  const id=invoice?'card:'+t.card_id:'trx:'+t.id;
  let e=d.events.get(id);if(!e){e={id,kind:k,cardId:invoice?t.card_id:null,rows:[],paid:0,pending:0,overdue:0,paidCount:0,pendingCount:0};d.events.set(id,e);}
  e.rows.push(t);e[t.status]=plus(e[t.status],amount);e[t.status+'Count']++;if(overdue)e.overdue=plus(e.overdue,amount);
 }
 return {totals,days:new Map([...days].map(([k,d])=>[k,{...d,events:[...d.events.values()]}]))};
}
