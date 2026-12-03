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
    static JSONObject payload(JSONObject item,JSONObject state) throws Exception {
        JSONObject p=item.getJSONObject("payload");
        if(!state.getString("user").equals(item.getString("owner"))||!state.getString("group").equals(p.getString("p_group")))throw new NativeApi.MembershipFailure();
        return p;
    }
}
