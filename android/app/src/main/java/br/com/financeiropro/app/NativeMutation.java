package br.com.financeiropro.app;
import org.json.*;
final class NativeMutation {
    static boolean eligible(JSONObject row){
        if(row==null)return false;
        // Older snapshots lack revision/protection metadata: require an online refresh first.
        for(String k:new String[]{"edit_revision","created_by","admin_delete_locked","card_reference_date","card_id","installment_series_id","installment_info","recurrence_id","auto_debit","receipt_url"})if(!row.has(k))return false;
        boolean protectedRow=!row.isNull("card_reference_date")||!row.isNull("card_id")||!row.isNull("installment_series_id")||
            (!row.isNull("installment_info")&&!row.optString("installment_info").trim().isEmpty())||!row.isNull("recurrence_id")||row.optBoolean("auto_debit")||!row.isNull("receipt_url");
        return NativeMutationPolicy.eligible(row.optString("type"),row.optString("status"),row.optString("wallet_name"),row.optString("title"),protectedRow,row.optLong("edit_revision",-1));
    }
    static boolean allowed(JSONObject state,JSONObject row,String action){
        if(!eligible(row)||!NativeIdentity.sameId(state.optString("group"),row.optString("financial_group_id")))return false;
        String role=state.optString("role"),user=state.optString("user"),author=row.optString("created_by");
        return "edit".equals(action)?NativeMutationPolicy.edit(role,user,author,row.optString("status")):
            "delete".equals(action)&&NativeMutationPolicy.delete(role,user,author,row.optBoolean("admin_delete_locked",true));
    }
    static JSONObject find(JSONObject state,String id){
        JSONArray rows=state.optJSONArray("rows");if(rows!=null)for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);if(r!=null&&id.equals(r.optString("id")))return r;}return null;
    }
    static boolean pending(JSONArray q,String id){
        for(int i=0;i<q.length();i++){JSONObject item=q.optJSONObject(i);if(item==null)continue;JSONObject p=item.optJSONObject("payload");if(p!=null&&id.equals(p.optString("p_id")))return true;}return false;
    }
}
