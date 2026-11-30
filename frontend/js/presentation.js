export function amountTone(value){
 const n=Number(value);return !Number.isFinite(n)||n===0?'neutral':n>0?'positive':'negative';
}
export function setAmountTone(el,value){el.dataset.amountTone=amountTone(value);}
export function formatBRL(value){return Number(value).toLocaleString('pt-BR',{style:'currency',currency:'BRL'});}
export function signedBRL(value){
 const n=Number(value);return n>0?'+ '+formatBRL(n):n<0?'− '+formatBRL(Math.abs(n)):formatBRL(0);
}
