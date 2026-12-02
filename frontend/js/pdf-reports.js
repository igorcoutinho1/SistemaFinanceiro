import {supabase} from './supabase.js';
import {fetchTransactions,monthRange} from './reports.js';
import {reportModel} from './phase28-model.js';
import {buildPDF} from './pdf-document.js';
const $=id=>document.getElementById(id);
const monthNow=()=>new Intl.DateTimeFormat('sv-SE',{timeZone:'America/Sao_Paulo',year:'numeric',month:'2-digit'}).format(new Date());
export function setupPdfReports({getGroupId,getUserId,getName}){
 let epoch=0,busy=false,authorSeq=0;const month=$('pdf-month'),period=$('pdf-period'),scope=$('pdf-scope'),author=$('pdf-author'),message=$('pdf-message');
 const range=()=>{const m=month.value;if(!/^\d{4}-(0[1-9]|1[0-2])$/.test(m)||m<'2000-01'||m>'2100-12')throw Error('Escolha um mês válido.');const y=Number(m.slice(0,4));return period.value==='year'?{from:y+'-01-01',before:(y+1)+'-01-01'}:monthRange(m);};
 const context=()=>({g:getGroupId(),u:getUserId(),e:epoch,m:month.value,p:period.value,s:scope.value,a:author.value});
 const valid=c=>c.g&&c.g===getGroupId()&&c.u===getUserId()&&c.e===epoch&&c.m===month.value&&c.p===period.value&&c.s===scope.value;
 function reset(){epoch++;authorSeq++;busy=false;month.value=monthNow();period.value='month';scope.value='family';author.replaceChildren();$('pdf-author-box').hidden=true;$('pdf-name').value='';$('pdf-detail').checked=true;message.textContent='';$('pdf-download').disabled=false;}
 async function authors(){const c=context(),v=++authorSeq;if(!c.g)return;try{const r=range(),{data,error}=await supabase.rpc('phase26_summary',{p_group:c.g,p_from:r.from,p_before:r.before});if(error)throw error;if(!valid(c)||v!==authorSeq)return;const old=author.value;author.replaceChildren(new Option('Selecione um autor',''));for(const a of data||[])author.add(new Option(a.label+(a.role==='unknown'?' (sem autor)':''),a.author_id??'unknown'));if([...author.options].some(o=>o.value===old))author.value=old;message.textContent='Autores atualizados.';}catch(e){if(valid(c)&&v===authorSeq){author.replaceChildren();message.textContent='Não foi possível consultar autores: '+(e.message||e);}}}
 function change(){authorSeq++;author.replaceChildren();$('pdf-author-box').hidden=scope.value!=='author';if(scope.value==='author')void authors();}
 for(const el of [month,period,scope])el.addEventListener('change',change);$('pdf-authors').addEventListener('click',()=>void authors());
 $('pdf-download').addEventListener('click',async()=>{if(busy)return;const c=context();if(!c.g||!c.u)return;const chosen=author.selectedOptions[0]?.textContent||'',name=$('pdf-name').value.trim(),detail=$('pdf-detail').checked;busy=true;$('pdf-download').disabled=true;message.textContent='Preparando PDF…';
 try{if(c.s==='author'&&!c.a)throw Error('Selecione um autor.');const r=range(),all=await fetchTransactions(c.g,{...r,columns:'id,due_date,type,status,amount,title,category_name,wallet_name,installment_info,created_by'});if(!valid(c)||c.a!==author.value)return;
 const seen=new Set(),rows=all.filter(t=>{if(seen.has(String(t.id)))return false;seen.add(String(t.id));return ['income','expense'].includes(t.type)&&['paid','pending'].includes(t.status)&&(c.s==='family'||(c.s==='me'?t.created_by===c.u:c.a==='unknown'?t.created_by==null:t.created_by===c.a));});
 const annual=c.p==='year',label=annual?c.m.slice(0,4):c.m.split('-').reverse().join('/'),scopeName=c.s==='family'?'Toda a família':c.s==='me'?'Meus lançamentos - '+getName():chosen;
 const bytes=buildPDF({period:label,scope:scopeName,family:name,generated:new Date().toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo'}),rows,model:reportModel(rows),detail,annual,monthIndex:Number(c.m.slice(5))-1});
 if(!valid(c))return;const url=URL.createObjectURL(new Blob([bytes],{type:'application/pdf'})),a=document.createElement('a');a.href=url;a.download='financeiro-'+(annual?c.m.slice(0,4):c.m)+'-'+c.s+'.pdf';document.body.append(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),60000);message.textContent='PDF gerado. Confira os downloads do navegador.';
 }catch(e){if(valid(c))message.textContent='Não foi possível gerar PDF: '+(e.message||e);}finally{if(c.e===epoch){busy=false;$('pdf-download').disabled=false;}}});
 reset();return {reset};
}
