import {supabase} from './supabase.js';
import {receiptPath,signedUrlAllowed} from './receipt-model.js';
export {receiptPath};
export async function openReceipt(value,valid=()=>true){
 const path=receiptPath(value);
 if(!path||!valid()){alert('Comprovante inválido ou sessão alterada.');return;}
 const tab=window.open('about:blank','_blank');
 if(!tab){alert('Permita a abertura de uma nova aba para visualizar o comprovante.');return;}
 try{
  tab.opener=null;tab.document.title='Comprovante privado';
  tab.document.body.textContent='Verificando acesso ao comprovante…';
  const {data,error}=await supabase.storage.from('receipts').createSignedUrl(path,60);
  if(error||!signedUrlAllowed(data?.signedUrl,path)||!valid())throw Error('Acesso não autorizado');
  if(!tab.closed)tab.location.replace(data.signedUrl);
 }catch{if(!tab.closed)tab.close();if(valid())alert('Comprovante indisponível ou acesso não autorizado. Confira a sessão e a configuração do Storage.');}
}
