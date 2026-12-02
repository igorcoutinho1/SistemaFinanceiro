// Não registra tokens, senhas ou detalhes da sessão.
const $=id=>document.getElementById(id);
const title=$('confirm-title'),msg=$('confirm-msg'),form=$('reset-password'),back=$('return-login'),submit=$('reset-submit');
const params=new URLSearchParams(location.hash.slice(1)),query=new URLSearchParams(location.search);
const recoveryHint=params.get('type')==='recovery'||query.get('type')==='recovery';
const linkError=params.has('error')||query.has('error')||params.has('error_code')||query.has('error_code');
let recoveryUser=null,busy=false,finished=false;
function showError(){title.textContent='Link indisponível';msg.textContent='O link pode ter expirado. Volte ao login e solicite um novo.';form.hidden=true;back.hidden=false;}
try{
 const {supabase}=await import('./supabase.js');
 if(linkError){showError();}
 else {
  const {data:{subscription}}=supabase.auth.onAuthStateChange((event,session)=>{
   if(finished)return;
   if(event==='PASSWORD_RECOVERY'&&session?.user?.id){
    recoveryUser=session.user.id;title.textContent='Redefinir senha';msg.textContent='Escolha uma nova senha com pelo menos oito caracteres.';form.hidden=false;back.hidden=true;
   }else if(event==='SIGNED_OUT'){recoveryUser=null;showError();}
   else if(event==='INITIAL_SESSION'&&!recoveryUser){
    if(recoveryHint||!session){showError();}
    else{title.textContent='Conta confirmada';msg.textContent='Sua sessão está disponível. Continue para o Financeiro PRO.';back.hidden=false;}
   }
  });
  form.addEventListener('submit',async e=>{
   e.preventDefault();if(!recoveryUser||busy||finished)return;
   const password=$('new-password').value;
   if(password.length<8||password!==$('confirm-password').value){msg.textContent='As senhas devem coincidir e ter pelo menos oito caracteres.';return;}
   busy=true;submit.disabled=true;
   try{
    const {data,error}=await supabase.auth.getUser();
    if(error||data?.user?.id!==recoveryUser)throw Error('invalid session');
    const result=await supabase.auth.updateUser({password});
    if(result.error)throw result.error;
    finished=true;form.reset();form.hidden=true;back.hidden=false;title.textContent='Senha atualizada';msg.textContent='Sua senha foi alterada. Entre novamente para continuar.';
    const {error:signoutError}=await supabase.auth.signOut({scope:'local'});
    if(signoutError)msg.textContent='Senha alterada. Encerre sua sessão antes de entrar novamente.';
    subscription.unsubscribe();
   }catch{msg.textContent='Não foi possível alterar a senha. Verifique os requisitos ou solicite um novo link.';}
   finally{busy=false;submit.disabled=false;}
  });
 }
}catch{showError();}
