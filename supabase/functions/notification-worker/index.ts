import { createClient } from "npm:@supabase/supabase-js@2.49.4";
import { timingSafeEqual } from "node:crypto";
import { Buffer } from "node:buffer";
const env=(k:string)=>Deno.env.get(k)||"";
const db=createClient(env("SUPABASE_URL"),env("SUPABASE_SERVICE_ROLE_KEY"),{auth:{persistSession:false,autoRefreshToken:false}});
const workerSecret=env("PHASE20_WORKER_SECRET"),telegramSecret=env("TELEGRAM_WEBHOOK_SECRET"),token=env("TELEGRAM_BOT_TOKEN");
const apiKey=env("BREVO_API_KEY"),sender=env("BREVO_SENDER_EMAIL"),senderName=env("BREVO_SENDER_NAME")||"Financeiro PRO";
const detail="Abra o Financeiro PRO e consulte a central de notificações. Você pode desativar este canal nas configurações.";
function equal(a:string|null,b:string){if(!a||b.length<32)return false;const x=Buffer.from(a),y=Buffer.from(b);return x.length===y.length&&timingSafeEqual(x,y);}
async function telegram(chat:string,text:string){
 if(!token||!(/^[1-9][0-9]{0,19}$/.test(chat)))return false;
 const r=await fetch("https://api.telegram.org/bot"+token+"/sendMessage",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({chat_id:chat,text}),redirect:"error",signal:AbortSignal.timeout(5000)});
 const j=await r.json();return r.ok&&j.ok===true;
}
async function email(to: string, title: string) {
 if (!apiKey || !sender || !to) {console.error("BREVO_CONFIG_INCOMPLETA");return false;}
 try {
  const r=await fetch("https://api.brevo.com/v3/smtp/email",{method:"POST",headers:{"api-key":apiKey,"Content-Type":"application/json","Accept":"application/json"},body:JSON.stringify({sender:{name:senderName,email:sender},to:[{email:to}],subject:"Financeiro PRO — "+title,textContent:title+"\n\n"+detail}),redirect:"error",signal:AbortSignal.timeout(10000)});
  if(!r.ok){const data=await r.json().catch(()=>({}));console.error("BREVO_ERRO",{status:r.status,code:String(data.code||"desconhecido").replace(/[^a-zA-Z0-9_-]/g,"").slice(0,60)});}
  else console.info("BREVO_SUCESSO",r.status);
  return r.ok;
 }catch{console.error("BREVO_FALHA_CONEXAO");return false;}
}
Deno.serve(async req=>{
 if(req.method!=="POST")return new Response("Method not allowed",{status:405});
 try{
  if(equal(req.headers.get("X-Telegram-Bot-Api-Secret-Token"),telegramSecret)){
   const update=await req.json(),m=update?.message;
   if(m?.chat?.type==="private"&&String(m.chat.id)===String(m.from?.id)){
    const code=/^\/start ([0-9a-f]{32})$/.exec(String(m.text||""))?.[1];
    if(code){const {data,error}=await db.rpc("phase20_bind_telegram",{p_code:code,p_chat:String(m.chat.id)});if(error)throw error;
     await telegram(String(m.chat.id),data?"Financeiro PRO: Telegram vinculado.":"Financeiro PRO: código inválido, expirado ou chat já vinculado.");}
   }
   return new Response("ok");
  }
  if(!equal(req.headers.get("X-Worker-Secret"),workerSecret))return new Response("Unauthorized",{status:401});
  // Não consumir a fila se nenhum canal externo estiver configurado.
  if(!token&&(!apiKey||!sender))return Response.json({processed:0,reason:"no configured channel"});
  const {data,error}=await db.rpc("phase20_claim");if(error)throw error;
  for(let i=0;i<(data||[]).length;i+=5)await Promise.all((data||[]).slice(i,i+5).map(async (id:string)=>{
   try{
    const {data:t,error:e}=await db.rpc("phase20_targets",{p_id:id});if(e)throw e;
    const tasks:Promise<string>[]=[];
    if(t?.telegram)tasks.push(telegram(t.telegram,"Financeiro PRO — "+t.title+"\n\n"+detail).then(ok=>"Telegram: "+(ok?"aceito":"falha")).catch(()=>"Telegram: falha"));
    if(t?.email)tasks.push(email(t.email,t.title).then(ok=>"E-mail: "+(ok?"aceito":"falha")).catch(()=>"E-mail: falha"));
    const results=await Promise.all(tasks);
    await db.from("family_notifications").update({delivery_result:results.join("; ")||"Sem canal ativo ou aviso cancelado"}).eq("id",id);
   }catch{await db.from("family_notifications").update({delivery_result:"Falha no processamento"}).eq("id",id);}
  }));
  return Response.json({processed:(data||[]).length});
 }catch{return new Response("Processing failed",{status:500});}
});
