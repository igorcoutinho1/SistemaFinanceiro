export function paymentAmount(raw){
 const s=String(raw??'').trim();
 if(!/^[0-9]{1,10}([,.][0-9]{1,2})?$/.test(s))throw Error('Informe um valor positivo, sem separador de milhares e com até duas casas decimais.');
 const [whole,fraction='']=s.replace(',','.').split('.');
 const cents=Number(whole)*100+Number(fraction.padEnd(2,'0'));
 if(!Number.isSafeInteger(cents)||cents<=0||cents>100000000000)throw Error('Valor fora do limite.');
 return {cents,decimal:(cents/100).toFixed(2)};
}
export function mayAdjustPayment(role,user,row){return role==='admin'||(role==='member'&&!!user&&row.created_by===user);}
