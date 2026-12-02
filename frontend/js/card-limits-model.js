export function toCents(v){const n=Math.round(Number(v)*100);if(v==null||!Number.isSafeInteger(n)||n<0)throw Error('Valor monetário inválido');return n;}

export function limitMetrics(limit,used,threshold=80){const u=toCents(used),l=limit==null?null:toCents(limit);if(l===0||!Number.isInteger(Number(threshold))||threshold<1||threshold>100)throw Error('Configuração de limite inválida');return {used:u,limit:l,available:l===null?null:l-u,percent:l===null?null:u/l*100,state:l===null?'unset':u>l?'over':u===l?'full':u/l*100>=threshold?'warning':'ok'};}

export function shiftMonth(m,offset){if(!/^\d{4}-(0[1-9]|1[0-2])$/.test(m))throw Error('Mês inválido');const [y,n]=m.split('-').map(Number),i=y*12+n-1+offset;return String(Math.floor(i/12)).padStart(4,'0')+'-'+String(i%12+1).padStart(2,'0');}

export function monthlySeries(month,rows){const map=new Map(rows.map(r=>[r.month,r]));return Array.from({length:12},(_,i)=>{const m=shiftMonth(month,i-5),r=map.get(m);return {month:m,paid:toCents(r?.paid??0),pending:toCents(r?.pending??0)};});}
