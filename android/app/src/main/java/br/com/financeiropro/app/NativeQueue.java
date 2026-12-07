package br.com.financeiropro.app;
import org.json.*;
import java.util.UUID;

/** Queue lives in the same encrypted atomic snapshot as the session. No plaintext journal. */
final class NativeQueue {
    static final int MAX=100;
    static JSONArray items(JSONObject state){JSONArray q=state==null?null:state.optJSONArray("outbox");return q==null?new JSONArray():q;}
    static int count(JSONObject state){return items(state).length();}
    static void enqueue(JSONObject state,NativeDraft d) throws Exception {
        JSONArray q=items(state);
        if(q.length()>=MAX)throw new IllegalStateException("Fila cheia. Sincronize antes de cadastrar mais.");
        JSONObject p=new JSONObject().put("p_group",NativeApi.uuid(state.getString("group"))).put("p_operation",UUID.randomUUID().toString())
            .put("p_type",d.type).put("p_status",d.status).put("p_due",d.date).put("p_amount",d.amount.toPlainString())
            .put("p_title",d.title).put("p_category",d.category).put("p_wallet",d.wallet);
        q.put(new JSONObject().put("owner",NativeApi.uuid(state.getString("user"))).put("payload",p));
        state.put("outbox",q);
    }
    static void mutate(JSONObject state,String id,long revision,String action,NativeDraft draft) throws Exception {
        JSONArray q=items(state);JSONObject row=NativeMutation.find(state,id);
        if(q.length()>=MAX||NativeMutation.pending(q,id)||row==null||row.optLong("edit_revision",-1)!=revision||!NativeMutation.allowed(state,row,action))throw new IllegalArgumentException("Lançamento desatualizado, protegido ou com operação pendente.");
        if("edit".equals(action)&&(draft==null||!draft.type.equals(row.optString("type"))||!draft.status.equals(row.optString("status"))))throw new IllegalArgumentException("Tipo e situação não podem ser alterados.");
        JSONObject p=new JSONObject().put("p_group",state.getString("group")).put("p_operation",UUID.randomUUID().toString())
            .put("p_id",id).put("p_revision",revision).put("p_action",action)
            .put("p_title",draft==null?JSONObject.NULL:draft.title).put("p_amount",draft==null?JSONObject.NULL:draft.amount.toPlainString())
            .put("p_date",draft==null?JSONObject.NULL:draft.date).put("p_category",draft==null?JSONObject.NULL:draft.category).put("p_wallet",draft==null?JSONObject.NULL:draft.wallet);
        q.put(new JSONObject().put("owner",state.getString("user")).put("kind","mutation").put("label",row.optString("title")).put("payload",p));state.put("outbox",q);
    }
    static void wallet(JSONObject state,String kind,String source,String destination,String amount,String date,String target) throws Exception {
        JSONArray q=items(state);if(q.length()>=MAX)throw new IllegalArgumentException("Fila cheia. Sincronize antes.");
        JSONObject snapshot=state.optJSONObject("wallets");if(snapshot==null)throw new IllegalArgumentException("Sincronize as carteiras primeiro.");
        JSONObject p=new JSONObject().put("p_group",state.getString("group")).put("p_operation",UUID.randomUUID().toString());
        if("transfer".equals(kind)){
            if(!NativeWalletPolicy.direction(source,destination)||!NativeWalletPolicy.date(date,java.time.LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo"))))throw new IllegalArgumentException("Carteira ou data inválida.");
            p.put("p_source",source).put("p_destination",destination).put("p_amount",NativeWalletPolicy.amount(amount).toPlainString()).put("p_date",date);
        }else if("reverse".equals(kind)){
            JSONObject found=null;JSONArray moves=snapshot.getJSONArray("movements");for(int i=0;i<moves.length();i++){JSONObject row=moves.getJSONObject(i);if(target.equals(row.optString("id")))found=row;}
            if(found==null||!NativeWalletPolicy.reverse(state.optString("role"),found.optString("kind"),found.optBoolean("reversed",true)))throw new IllegalArgumentException("Estorno não autorizado.");
            for(int i=0;i<q.length();i++){JSONObject item=q.getJSONObject(i);if("reverse".equals(item.optString("kind"))&&target.equals(item.getJSONObject("payload").optString("p_id")))throw new IllegalArgumentException("Estorno já está na fila.");}
            p.put("p_id",target);
        }else throw new IllegalArgumentException("Operação inválida.");
        q.put(new JSONObject().put("owner",state.getString("user")).put("kind",kind).put("payload",p));state.put("outbox",q);
    }
    static void card(JSONObject state,JSONObject input) throws Exception {
        JSONArray q=items(state);if(q.length()>=MAX)throw new IllegalArgumentException("Fila cheia.");
        if(!"admin".equals(state.optString("role")))throw new IllegalArgumentException("Somente administrador gerencia cartões.");
        JSONObject snapshot=state.optJSONObject("cards");if(snapshot==null)throw new IllegalArgumentException("Sincronize os cartões primeiro.");
        String id=input.getString("p_id");if(!NativeIdentity.validId(id))throw new IllegalArgumentException("Cartão inválido.");
        JSONObject current=null;JSONArray cards=snapshot.getJSONArray("cards");for(int i=0;i<cards.length();i++){JSONObject c=cards.getJSONObject(i);if(id.equals(c.optString("id")))current=c;}
        if(current==null?!input.isNull("p_revision"):input.isNull("p_revision")||current.getLong("revision")!=input.getLong("p_revision"))throw new IllegalArgumentException("Cartão alterado. Sincronize e revise.");
        for(int i=0;i<q.length();i++){JSONObject item=q.getJSONObject(i);if("card".equals(item.optString("kind"))&&id.equals(item.getJSONObject("payload").optString("p_id")))throw new IllegalArgumentException("Já existe uma operação deste cartão na fila.");}
        JSONObject p=new JSONObject().put("p_group",state.getString("group")).put("p_operation",UUID.randomUUID().toString()).put("p_id",id).put("p_revision",input.isNull("p_revision")?JSONObject.NULL:input.getLong("p_revision"))
            .put("p_bank",NativeCardPolicy.name(input.getString("p_bank"))).put("p_name",NativeCardPolicy.name(input.getString("p_name")))
            .put("p_close",NativeCardPolicy.number(input.getString("p_close"),31)).put("p_due",NativeCardPolicy.number(input.getString("p_due"),31)).put("p_active",input.getBoolean("p_active"))
            .put("p_alert",NativeCardPolicy.number(input.getString("p_alert"),100));
        java.math.BigDecimal limit=NativeCardPolicy.limit(input.optString("p_limit",""));p.put("p_limit",limit==null?JSONObject.NULL:limit.toPlainString());
        q.put(new JSONObject().put("owner",state.getString("user")).put("kind","card").put("payload",p));state.put("outbox",q);
    }
    static void invoice(JSONObject state,String kind,JSONObject input,byte[] receipt,String mime) throws Exception {
        JSONArray q=items(state);if(q.length()>=MAX)throw new IllegalArgumentException("Fila cheia.");
        JSONObject p=new JSONObject(input.toString());String operation=UUID.randomUUID().toString();String card=p.getString("p_card");
        if(!NativeIdentity.validId(card))throw new IllegalArgumentException("Cartão inválido.");
        JSONObject snapshot=state.optJSONObject("invoices");if(snapshot==null||snapshot.optBoolean("overflow"))throw new IllegalArgumentException("Sincronize as faturas primeiro.");
        JSONObject item=new JSONObject().put("owner",state.getString("user")).put("kind",kind);
        if("purchase".equals(kind)){
            JSONObject cards=state.optJSONObject("cards"),current=null;if(cards!=null){JSONArray list=cards.getJSONArray("cards");for(int i=0;i<list.length();i++){JSONObject c=list.getJSONObject(i);if(card.equals(c.optString("id")))current=c;}}
            if(current==null||!current.optBoolean("active")||current.isNull("closing_day")||current.isNull("due_day")||current.getLong("revision")!=p.getLong("p_revision"))throw new IllegalArgumentException("Cartão desatualizado.");
            NativeDraft draft=new NativeDraft("expense","pending",p.getString("p_date"),p.getString("p_amount"),p.getString("p_title"),p.getString("p_category"),"Conta Principal");
            p.put("p_title",draft.title).put("p_category",draft.category).put("p_amount",draft.amount.toPlainString());
            NativeInvoicePolicy.total(draft.amount,p.getInt("p_count"));
        }else if("payment".equals(kind)){
            for(int i=0;i<q.length();i++){JSONObject x=q.getJSONObject(i);if("payment".equals(x.optString("kind"))&&!NativeMutationPolicy.terminal(x.optString("result")))throw new IllegalArgumentException("Já há um pagamento aguardando confirmação. Sincronize primeiro.");}
            String ext=NativeInvoicePolicy.extension(mime,receipt);String due=p.getString("p_due");
            JSONArray ids=new JSONArray();java.math.BigDecimal total=java.math.BigDecimal.ZERO;JSONArray rows=snapshot.getJSONArray("rows");
            for(int i=0;i<rows.length();i++){JSONObject r=rows.getJSONObject(i);if(card.equals(r.optString("card_id"))&&due.equals(r.optString("due_date"))&&"pending".equals(r.optString("status"))){ids.put(r.getString("id"));total=total.add(new java.math.BigDecimal(r.getString("amount")));}}
            if(ids.length()==0||!ids.toString().equals(p.getJSONArray("p_expected_ids").toString())||total.compareTo(new java.math.BigDecimal(p.getString("p_amount")))!=0)throw new IllegalArgumentException("Fatura alterada. Revise antes de pagar.");
            p.put("p_receipt_path","phase15-"+operation+"."+ext);item.put("mime",mime).put("receipt",android.util.Base64.encodeToString(receipt,android.util.Base64.NO_WRAP));
        }else throw new IllegalArgumentException("Operação inválida.");
        p.put("p_group",state.getString("group")).put("p_operation",operation);item.put("payload",p);q.put(item);state.put("outbox",q);
    }
    static void goal(JSONObject state,JSONObject input) throws Exception {
        JSONArray q=items(state);if(q.length()>=MAX)throw new IllegalArgumentException("Fila cheia.");
        JSONObject snap=state.optJSONObject("goals");if(snap==null)throw new IllegalArgumentException("Sincronize as caixinhas primeiro.");
        String id=input.getString("p_goal"),action=input.getString("p_action"),role=state.optString("role");
        if(!NativeIdentity.validId(id))throw new IllegalArgumentException("Caixinha inválida.");
        JSONObject current=null;JSONArray list=snap.getJSONArray("goals");for(int i=0;i<list.length();i++){JSONObject g=list.getJSONObject(i);if(id.equals(g.optString("id")))current=g;}
        for(int i=0;i<q.length();i++){JSONObject x=q.getJSONObject(i);if("goal".equals(x.optString("kind"))&&!NativeMutationPolicy.terminal(x.optString("result"))&&id.equals(x.getJSONObject("payload").optString("p_goal")))throw new IllegalArgumentException("Já existe uma operação desta caixinha na fila.");}
        JSONObject p=new JSONObject().put("p_group",state.getString("group")).put("p_operation",UUID.randomUUID().toString()).put("p_goal",id).put("p_action",action);
        for(String k:new String[]{"p_revision","p_title","p_target","p_date","p_archived","p_kind","p_wallet","p_amount"})p.put(k,JSONObject.NULL);
        String label=current==null?"Nova caixinha":current.getString("title");
        if("save".equals(action)){
            if(!NativeGoalPolicy.manages(role))throw new IllegalArgumentException("Somente administrador gerencia metas.");
            if(current==null?!input.isNull("p_revision"):current.optBoolean("archived")||input.isNull("p_revision")||current.getLong("revision")!=input.getLong("p_revision"))throw new IllegalArgumentException("Meta alterada. Sincronize.");
            String date=NativeGoalPolicy.date(input.isNull("p_date")?null:input.getString("p_date"));
            p.put("p_revision",input.isNull("p_revision")?JSONObject.NULL:input.getLong("p_revision")).put("p_title",NativeGoalPolicy.title(input.getString("p_title"))).put("p_target",NativeWalletPolicy.amount(input.getString("p_target")).toPlainString()).put("p_date",date==null?JSONObject.NULL:date);
            label=p.getString("p_title");
        }else if("archive".equals(action)){
            if(current==null||!NativeGoalPolicy.archive(role,current.optBoolean("archived"),new java.math.BigDecimal(current.getString("balance")))||current.getLong("revision")!=input.getLong("p_revision")||input.getBoolean("p_archived")==current.optBoolean("archived"))throw new IllegalArgumentException("Arquivamento não autorizado.");
            p.put("p_revision",current.getLong("revision")).put("p_archived",input.getBoolean("p_archived"));
        }else if("move".equals(action)){
            if(current==null||!NativeGoalPolicy.moves(role,current.optBoolean("archived")))throw new IllegalArgumentException("Caixinha indisponível.");
            String kind=input.getString("p_kind"),wallet=input.getString("p_wallet");if(!NativeGoalPolicy.wallet(wallet))throw new IllegalArgumentException("Carteira inválida.");
            java.math.BigDecimal amount=NativeWalletPolicy.amount(input.getString("p_amount")),balance=new java.math.BigDecimal(current.getString("balance")),free=new java.math.BigDecimal(snap.getJSONObject("wallets").getString(wallet));
            if(!NativeGoalPolicy.funds(kind,amount,balance,free))throw new IllegalArgumentException("Saldo confirmado insuficiente.");
            p.put("p_kind",kind).put("p_wallet",wallet).put("p_amount",amount.toPlainString());
        }else throw new IllegalArgumentException("Operação inválida.");
        q.put(new JSONObject().put("owner",state.getString("user")).put("kind","goal").put("label",label).put("payload",p));state.put("outbox",q);
    }
    static void discardResolved(JSONObject state,String operation) throws Exception {
        JSONArray q=items(state),next=new JSONArray();boolean found=false;
        for(int i=0;i<q.length();i++){JSONObject item=q.getJSONObject(i);JSONObject p=payload(item,state);
            if(operation.equals(p.optString("p_operation"))&&NativeMutationPolicy.terminal(item.optString("result"))){found=true;continue;}next.put(item);}
        if(!found)throw new IllegalArgumentException("Operação não pode ser descartada.");state.put("outbox",next);
    }
    static JSONObject payload(JSONObject item,JSONObject state) throws Exception {
        JSONObject p=item.getJSONObject("payload");
        if(!NativeIdentity.owned(state.optString("user"),state.optString("group"),item.optString("owner"),p.optString("p_group")))throw new NativeApi.MembershipFailure();
        if(!NativeIdentity.validId(p.optString("p_operation")))throw new NativeApi.MembershipFailure();
        String kind=item.optString("kind","create");
        if(!"create".equals(kind)&&!"mutation".equals(kind)&&!"transfer".equals(kind)&&!"reverse".equals(kind)&&!"card".equals(kind)&&!"purchase".equals(kind)&&!"payment".equals(kind)&&!"goal".equals(kind))throw new NativeApi.MembershipFailure();
        if("mutation".equals(kind)&&(!("edit".equals(p.optString("p_action"))||"delete".equals(p.optString("p_action")))||p.optString("p_id").isEmpty()||p.optLong("p_revision",-1)<0))throw new NativeApi.MembershipFailure();
        if("reverse".equals(kind)&&!NativeIdentity.validId(p.optString("p_id")))throw new NativeApi.MembershipFailure();
        if("transfer".equals(kind)&&!NativeWalletPolicy.direction(p.optString("p_source"),p.optString("p_destination")))throw new NativeApi.MembershipFailure();
        if("card".equals(kind)&&!NativeIdentity.validId(p.optString("p_id")))throw new NativeApi.MembershipFailure();
        if(("purchase".equals(kind)||"payment".equals(kind))&&!NativeIdentity.validId(p.optString("p_card")))throw new NativeApi.MembershipFailure();
        if("payment".equals(kind)&&!NativeMutationPolicy.terminal(item.optString("result"))&&(!item.has("receipt")||!p.optString("p_receipt_path").matches("phase15-"+p.optString("p_operation")+"\\.(pdf|jpg|png|webp)")))throw new NativeApi.MembershipFailure();
        if("goal".equals(kind)&&(!NativeIdentity.validId(p.optString("p_goal"))||!("save".equals(p.optString("p_action"))||"archive".equals(p.optString("p_action"))||"move".equals(p.optString("p_action")))))throw new NativeApi.MembershipFailure();
        return p;
    }
}
