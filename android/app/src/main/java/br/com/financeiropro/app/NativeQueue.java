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
        if(!"create".equals(kind)&&!"mutation".equals(kind))throw new NativeApi.MembershipFailure();
        if("mutation".equals(kind)&&(!("edit".equals(p.optString("p_action"))||"delete".equals(p.optString("p_action")))||p.optString("p_id").isEmpty()||p.optLong("p_revision",-1)<0))throw new NativeApi.MembershipFailure();
        return p;
    }
}
