package br.com.financeiropro.app;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import javax.net.ssl.HttpsURLConnection;

/** Only fixed Supabase HTTPS host; user access token, never a privileged key. */
final class NativeApi {
    private static final String HOST = "https://bwohtlstxxbbinfqbjjm.supabase.co";
    static final long OFFLINE_LIMIT = 24L * 60 * 60 * 1000;
    static final class HttpFailure extends Exception {
        final int status;
        HttpFailure(int status) { super("HTTP "+status); this.status=status; }
    }
    static final class MembershipFailure extends Exception {}
    static String uuid(String value) { return UUID.fromString(value).toString(); }
    private final java.util.function.BooleanSupplier cancelled;
    NativeApi(){this(()->false);}
    NativeApi(java.util.function.BooleanSupplier cancelled){this.cancelled=cancelled;}
    private void checkCancelled() throws java.io.IOException {if(cancelled.getAsBoolean())throw new java.io.IOException("Sync cancelled");}
    private String request(String path, String token, JSONObject body) throws Exception {
        checkCancelled();
        HttpsURLConnection c = (HttpsURLConnection)new URL(HOST+path).openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(12000); c.setReadTimeout(15000);
            c.setRequestProperty("apikey",BuildConfig.SUPABASE_PUBLIC_KEY);
            c.setRequestProperty("Accept","application/json");
            if (token != null) c.setRequestProperty("Authorization","Bearer "+token);
            if (body != null) {
                c.setRequestMethod("POST"); c.setDoOutput(true);
                c.setRequestProperty("Content-Type","application/json");
                byte[] bytes=body.toString().getBytes(StandardCharsets.UTF_8);
                c.setFixedLengthStreamingMode(bytes.length);
                try(OutputStream out=c.getOutputStream()){out.write(bytes);}
            }
            int code=c.getResponseCode();
            if(code<200||code>=300) throw new HttpFailure(code);
            try(InputStream in=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192]; int n;
                while((n=in.read(buf))!=-1){if(out.size()+n>4*1024*1024)throw new java.io.IOException("Response limit");out.write(buf,0,n);}
                return new String(out.toByteArray(),StandardCharsets.UTF_8);
            }
        } finally {c.disconnect();}
    }
    void recover(String email) throws Exception {request("/auth/v1/recover?redirect_to=https%3A%2F%2Ffinancesfamily.vercel.app%2Fsuccess.html",null,new JSONObject().put("email",email));}
    JSONObject login(String email,String password) throws Exception {
        JSONObject session = new JSONObject(request("/auth/v1/token?grant_type=password",null,new JSONObject().put("email",email).put("password",password)));
        JSONObject state=new JSONObject().put("user",uuid(session.getJSONObject("user").getString("id")))
            .put("validated",0).put("rows",new JSONArray());
        updateSession(state,session); return state;
    }
    private void updateSession(JSONObject state,JSONObject session) throws Exception {
        if(!state.getString("user").equals(uuid(session.getJSONObject("user").getString("id"))))throw new MembershipFailure();
        state.put("access",session.getString("access_token")).put("refresh",session.getString("refresh_token"))
            .put("expires",System.currentTimeMillis()+Math.max(0,session.getLong("expires_in"))*1000L);
    }
    void refreshIfNeeded(JSONObject state,NativeStore store) throws Exception {
        if(state.getLong("expires")>System.currentTimeMillis()+60000)return;
        JSONObject session;
        try {
            session=new JSONObject(request("/auth/v1/token?grant_type=refresh_token",null,new JSONObject().put("refresh_token",state.getString("refresh"))));
        } catch(HttpFailure e){if(e.status==400||e.status==401||e.status==403)throw new MembershipFailure();throw e;}
        updateSession(state,session);
        // Persist rotated refresh token before requesting financial data; do not emit stale reminders.
        store.writeWithoutAlerts(state);
    }
    void synchronize(JSONObject state,NativeStore store) throws Exception {synchronize(state,store,null);}
    void synchronize(JSONObject state,NativeStore store,String requestedMonth) throws Exception {synchronize(state,store,requestedMonth,false);}
    void synchronize(JSONObject state,NativeStore store,String requestedMonth,boolean intelligenceRequested) throws Exception {synchronize(state,store,requestedMonth,intelligenceRequested,-1);}
    void synchronize(JSONObject state,NativeStore store,String requestedMonth,boolean intelligenceRequested,int recurringPage) throws Exception {synchronize(state,store,requestedMonth,intelligenceRequested,recurringPage,null);}
    void synchronize(JSONObject state,NativeStore store,String requestedMonth,boolean intelligenceRequested,int recurringPage,JSONObject historyRequest) throws Exception {synchronize(state,store,requestedMonth,intelligenceRequested,recurringPage,historyRequest,0);}
    void synchronize(JSONObject state,NativeStore store,String requestedMonth,boolean intelligenceRequested,int recurringPage,JSONObject historyRequest,int inboxPage) throws Exception {synchronize(state,store,requestedMonth,intelligenceRequested,recurringPage,historyRequest,inboxPage,null);}
    void synchronize(JSONObject state,NativeStore store,String requestedMonth,boolean intelligenceRequested,int recurringPage,JSONObject historyRequest,int inboxPage,JSONObject adminRequest) throws Exception {
        refreshIfNeeded(state,store);
        String token=state.getString("access"),user=uuid(state.getString("user"));
        // Ask Auth for the actual bearer identity, not merely the cached login response.
        JSONObject authUser=new JSONObject(request("/auth/v1/user",token,null));
        if(!NativeIdentity.sameId(user,authUser.optString("id")))throw new MembershipFailure();
        JSONObject member=membership(token,user);
        String group=member.optString("financial_group_id");
        if(!NativeIdentity.membership(user,member.optString("user_id"),state.has("group")?state.optString("group"):null,group,member.optString("role")))throw new MembershipFailure();
        validateOwnership(state);
        if(NativeReleasePolicy.lostAdmin(state.optString("role"),member.optString("role")))throw new MembershipFailure();
        // Revalidate the original owner and group before any financial write.
        JSONArray remaining=flushQueue(state,token);
        LocalDate today=LocalDate.now(ZoneId.of("America/Sao_Paulo"));LocalDate start=today.withDayOfMonth(1);
        JSONArray rows=new JSONArray();
        java.util.HashSet<String> seen=new java.util.HashSet<>();
        for(int offset=0;;offset+=200){
            JSONArray page=new JSONArray(request("/rest/v1/transactions?select=id,financial_group_id,type,status,due_date,amount,title,category_name,wallet_name,created_by,created_by_name,edit_revision,admin_delete_locked,card_reference_date,card_id,installment_series_id,installment_info,recurrence_id,auto_debit,receipt_url"
                +"&financial_group_id=eq."+group+"&due_date=gte."+start+"&due_date=lt."+start.plusMonths(1)
                +"&order=due_date.asc,id.asc&limit=200&offset="+offset,token,null));
            for(int i=0;i<page.length();i++){
                JSONObject row=page.getJSONObject(i);
                if(!group.equals(uuid(row.getString("financial_group_id")))||!seen.add(row.getString("id")))throw new java.io.IOException("Inconsistent snapshot");
                rows.put(row);
            }
            if(page.length()<200)break;
            if(offset>=4800)throw new java.io.IOException("Snapshot limit");
        }
        JSONObject wallet=null;
        try{
            wallet=new JSONObject(request("/rest/v1/rpc/android_wallet_snapshot",token,new JSONObject().put("p_group",group).put("p_before",start.plusMonths(1).toString())));
            validateWallet(wallet,group,start.plusMonths(1).toString());
        }catch(HttpFailure ex){if(ex.status!=404)throw ex;}
        if(wallet==null)state.remove("wallets");else state.put("wallets",wallet);
        JSONObject cards=null;
        try{cards=new JSONObject(request("/rest/v1/rpc/android_card_snapshot",token,new JSONObject().put("p_group",group)));validateCards(cards,group);}
        catch(HttpFailure ex){if(ex.status!=404)throw ex;}
        if(cards==null)state.remove("cards");else state.put("cards",cards);
        JSONObject invoices=null;
        try{invoices=new JSONObject(request("/rest/v1/rpc/android_invoice_snapshot",token,new JSONObject().put("p_group",group)));validateInvoices(invoices,group);}
        catch(HttpFailure ex){if(ex.status!=404)throw ex;}
        if(invoices==null)state.remove("invoices");else state.put("invoices",invoices);
        JSONObject goals=null;
        try{goals=new JSONObject(request("/rest/v1/rpc/android_goal_snapshot",token,new JSONObject().put("p_group",group)));validateGoals(goals,group);}
        catch(HttpFailure ex){if(ex.status!=404)throw ex;}
        if(goals==null)state.remove("goals");else state.put("goals",goals);
        if(requestedMonth!=null&&!requestedMonth.equals(java.time.YearMonth.from(start).toString())){
            java.time.YearMonth requested=NativeCalendar.month(requestedMonth);
            JSONObject calendar=state.optJSONObject("calendar");if(calendar==null)calendar=new JSONObject();
            JSONArray entries=readCalendar(group,token,requested);
            if(entries!=null)calendar.put(requestedMonth,new JSONObject().put("group",group).put("loaded",System.currentTimeMillis()).put("rows",entries));
            else calendar.remove(requestedMonth);
            while(calendar.length()>3||calendar.toString().getBytes(StandardCharsets.UTF_8).length>2*1024*1024){
                String oldest=null;long time=Long.MAX_VALUE;
                java.util.Iterator<String> keys=calendar.keys();while(keys.hasNext()){String k=keys.next();if(k.equals(requestedMonth))continue;long t=calendar.getJSONObject(k).getLong("loaded");if(t<time){time=t;oldest=k;}}
                if(oldest==null){calendar.remove(requestedMonth);break;}calendar.remove(oldest);
            }
            state.put("calendar",calendar);
        }
        JSONObject cachedIntelligence=state.optJSONObject("intelligence");
        if(cachedIntelligence!=null&&!start.toString().equals(cachedIntelligence.optString("month")))state.remove("intelligence");
        if(intelligenceRequested){
            JSONObject old=state.optJSONObject("intelligence");
            long age=old==null?Long.MAX_VALUE:System.currentTimeMillis()-old.optLong("loaded");
            if(old==null||age<0||age>=5*60*1000L||!start.toString().equals(old.optString("month"))){
                try{state.put("intelligence",readIntelligence(group,token,start));}
                catch(MembershipFailure ex){throw ex;}
                catch(HttpFailure ex){if(ex.status==401||ex.status==403)throw ex;state.remove("intelligence");}
                catch(Exception ex){state.remove("intelligence");}
            }
        }
        try{state.put("reminder_preferences",readReminderPreferences(token,user,new JSONObject()));}
        catch(MembershipFailure ex){throw ex;}
        catch(HttpFailure ex){if(ex.status==401||ex.status==403)throw ex;if(ex.status==404)state.remove("reminder_preferences");}
        catch(Exception ex){/* Keep the last validated preference snapshot on transient errors. */}
        state.remove("reminder_boundary");
        if(NativeSyncPolicy.boundary(today)){
            try{state.put("reminder_boundary",readReminderBoundary(group,token,today));}
            catch(MembershipFailure ex){throw ex;}
            catch(HttpFailure ex){if(ex.status==401||ex.status==403)throw ex;}
            catch(Exception ex){checkCancelled();}
        }
        if(recurringPage>=0){
            state.remove("recurring");
            try{state.put("recurring",readRecurring(group,token,recurringPage));}
            catch(MembershipFailure ex){throw ex;}
            catch(HttpFailure ex){if(ex.status==401||ex.status==403)throw ex;}
            catch(Exception ex){checkCancelled();}
        }
        if(historyRequest!=null){
            state.remove("history");
            try{state.put("history",readHistory(group,token,historyRequest));}
            catch(MembershipFailure ex){throw ex;}
            catch(HttpFailure ex){if(ex.status==401||ex.status==403)throw ex;}
            catch(Exception ex){checkCancelled();}
        }
        try{state.put("inbox",readInbox(group,user,token,inboxPage));}
        catch(MembershipFailure ex){throw ex;}
        catch(HttpFailure ex){if(ex.status==401||ex.status==403)throw ex;if(ex.status==404)state.remove("inbox");}
        catch(Exception ex){checkCancelled();}
        state.remove("admin_snapshot");
        if(adminRequest!=null&&NativeAdminPolicy.admin(member.optString("role"))){
            try{state.put("admin_snapshot",readAdmin(group,user,token,adminRequest));}
            catch(MembershipFailure ex){throw ex;}
            catch(HttpFailure ex){if(ex.status==401)throw ex;}
            catch(Exception ex){checkCancelled();}
        }
        checkCancelled();
        // Revalidate membership after pagination before saving or displaying.
        JSONObject end=membership(token,user);
        if(!NativeIdentity.membership(user,end.optString("user_id"),group,end.optString("financial_group_id"),end.optString("role")))throw new MembershipFailure();
        if(NativeReleasePolicy.lostAdmin(state.optString("role"),end.optString("role")))throw new MembershipFailure();
        if(!NativeAdminPolicy.admin(end.optString("role")))state.remove("admin_snapshot");
        JSONObject profile=authUser.optJSONObject("user_metadata");
        String email=NativeProfile.clean(authUser.optString("email",""));
        String name=NativeProfile.display(profile==null?null:profile.optString("full_name",""),end.optString("member_label",""),email);
        state.put("group",group).put("label",name)
            .put("account_email",email).put("role",end.optString("role"))
            .put("month",start.toString()).put("rows",rows).put("outbox",remaining).put("validated",System.currentTimeMillis());
        store.write(state);
    }
    private JSONObject readAdmin(String group,String user,String token,JSONObject criteria) throws Exception {
        int page=criteria.getInt("page"),memberPage=criteria.getInt("member_page");String table=criteria.getString("table"),op=criteria.getString("operation");
        if(!NativeAdminPolicy.table(table)||!NativeAdminPolicy.operation(op))throw new IllegalArgumentException("Filtros inválidos.");
        int offset=NativeAdminPolicy.offset(page),memberOffset=NativeAdminPolicy.offset(memberPage);
        JSONArray rawMembers=new JSONArray(request("/rest/v1/memberships?select=financial_group_id,user_id,role,member_label&financial_group_id=eq."+group+"&order=user_id.asc&limit=51&offset="+memberOffset,token,null));
        if(rawMembers.length()>51)throw new java.io.IOException("Membership page");
        JSONArray members=new JSONArray();
        for(int i=0;i<Math.min(50,rawMembers.length());i++){JSONObject r=rawMembers.getJSONObject(i);if(!NativeIdentity.sameId(group,r.optString("financial_group_id"))||!NativeIdentity.validId(r.optString("user_id"))||!NativeIdentity.validRole(r.optString("role")))throw new MembershipFailure();
            members.put(new JSONObject().put("user_id",r.getString("user_id")).put("role",r.getString("role")).put("label",NativeAdminPolicy.safe(r.optString("member_label",""))));}
        JSONArray rawAudit=new JSONArray(request("/rest/v1/audit_log?select=id,financial_group_id,actor_label,table_name,operation,old_data,new_data,created_at&financial_group_id=eq."+group
            +("all".equals(table)?"":"&table_name=eq."+table)+("all".equals(op)?"":"&operation=eq."+op)+"&order=created_at.desc,id.desc&limit=51&offset="+offset,token,null));
        if(rawAudit.length()>51)throw new java.io.IOException("Audit page");
        JSONArray audit=new JSONArray();
        for(int i=0;i<Math.min(50,rawAudit.length());i++){
            JSONObject r=rawAudit.getJSONObject(i);
            if(!NativeIdentity.sameId(group,r.optString("financial_group_id")))throw new MembershipFailure();
            JSONObject old=r.optJSONObject("old_data"),now=r.optJSONObject("new_data"),diff=new JSONObject();
            String t=r.getString("table_name");
            if(!"family_invites".equals(t)){
                for(String key:NativeAdminPolicy.FIELDS){
                    String a=old==null||old.isNull(key)?null:old.optString(key),b=now==null||now.isNull(key)?null:now.optString(key);
                    if(!java.util.Objects.equals(a,b))diff.put(key,new JSONObject().put("before",a==null?JSONObject.NULL:NativeAdminPolicy.safe(a)).put("after",b==null?JSONObject.NULL:NativeAdminPolicy.safe(b)));
                }
            }
            audit.put(new JSONObject().put("id",r.getLong("id")).put("table",NativeAdminPolicy.safe(t)).put("operation",r.getString("operation")).put("actor",NativeAdminPolicy.safe(r.optString("actor_label",""))).put("created",r.getString("created_at")).put("changes",diff));
        }
        JSONObject result=new JSONObject().put("group",group).put("user",user).put("page",page).put("member_page",memberPage).put("table",table).put("operation",op).put("more",rawAudit.length()>50&&page<1999).put("members_more",rawMembers.length()>50&&memberPage<1999).put("loaded",System.currentTimeMillis()).put("members",members).put("audit",audit);
        validateAdmin(result,group,user);return result;
    }
    private static void validateAdmin(JSONObject snapshot,String group,String user) throws Exception {
        if(!NativeIdentity.sameId(group,snapshot.optString("group"))||!NativeIdentity.sameId(user,snapshot.optString("user")))throw new MembershipFailure();
        NativeAdminPolicy.offset(snapshot.getInt("page"));NativeAdminPolicy.offset(snapshot.getInt("member_page"));
        if(!NativeAdminPolicy.table(snapshot.getString("table"))||!NativeAdminPolicy.operation(snapshot.getString("operation"))||snapshot.getLong("loaded")<=0||!(snapshot.get("more") instanceof Boolean)||!(snapshot.get("members_more") instanceof Boolean)||snapshot.toString().getBytes(StandardCharsets.UTF_8).length>1024*1024)throw new java.io.IOException("Admin snapshot");
        JSONArray members=snapshot.getJSONArray("members"),audit=snapshot.getJSONArray("audit");if(members.length()>50||audit.length()>50)throw new java.io.IOException("Admin limit");
        java.util.Set<String> users=new java.util.HashSet<>();java.util.Set<Long> events=new java.util.HashSet<>();
        for(int i=0;i<members.length();i++){JSONObject r=members.getJSONObject(i);if(!NativeIdentity.validId(r.getString("user_id"))||!users.add(r.getString("user_id"))||!NativeIdentity.validRole(r.getString("role"))||r.getString("label").length()>240)throw new java.io.IOException("Member data");}
        for(int i=0;i<audit.length();i++){JSONObject r=audit.getJSONObject(i);String op=r.getString("operation"),table=r.getString("table");long id=r.getLong("id");
            if(id<=0||!events.add(id)||"all".equals(op)||!NativeAdminPolicy.operation(op)||!("all".equals(snapshot.getString("operation"))||op.equals(snapshot.getString("operation")))||!("all".equals(snapshot.getString("table"))||table.equals(snapshot.getString("table"))))throw new java.io.IOException("Audit data");
            java.time.OffsetDateTime.parse(r.getString("created"));if(r.getString("actor").length()>240||table.length()>240)throw new java.io.IOException("Audit text");
            JSONObject changes=r.getJSONObject("changes");java.util.Iterator<String> keys=changes.keys();while(keys.hasNext()){String k=keys.next();if("family_invites".equals(table)||!java.util.Arrays.asList(NativeAdminPolicy.FIELDS).contains(k))throw new java.io.IOException("Unexpected audit field");JSONObject v=changes.getJSONObject(k);for(String field:new String[]{"before","after"})if(!v.isNull(field)&&v.getString(field).length()>240)throw new java.io.IOException("Audit field length");}
        }
    }
    void adminOperation(JSONObject state,NativeStore store,JSONObject payload) throws Exception {
        JSONObject member=checkedMember(state,store);
        if(!NativeAdminPolicy.admin(member.optString("role")))throw new MembershipFailure();
        String user=state.getString("user"),group=state.getString("group"),token=state.getString("access"),action=payload.getString("action");
        if("remove".equals(action)){
            String target=uuid(payload.getString("target"));
            JSONArray rows=new JSONArray(request("/rest/v1/memberships?select=financial_group_id,user_id,role&financial_group_id=eq."+group+"&user_id=eq."+target+"&limit=2",token,null));
            if(rows.length()!=1)throw new IllegalArgumentException("Integrante indisponível. Atualize a lista.");
            JSONObject row=rows.getJSONObject(0);
            if(!NativeIdentity.sameId(group,row.optString("financial_group_id"))||!NativeIdentity.sameId(target,row.optString("user_id")))throw new MembershipFailure();
            if(!NativeAdminPolicy.canRemove(member.optString("role"),user,target,row.optString("role")))throw new IllegalArgumentException("Não é possível remover a própria conta ou outro administrador.");
            if(!"true".equals(request("/rest/v1/rpc/phase29_remove_member",token,new JSONObject().put("p_group",group).put("p_user",target)).trim()))throw new IllegalArgumentException("Remoção não confirmada. Atualize a lista.");
        }else if("invite".equals(action)){
            String code=payload.getString("code");if(!NativeAdminPolicy.invite(code))throw new IllegalArgumentException("Código inválido.");
            request("/rest/v1/family_invites",token,new JSONObject().put("financial_group_id",group).put("created_by",user).put("invite_code",code));
        }else throw new IllegalArgumentException("Operação inválida.");
        JSONObject end=membership(token,user);
        if(!NativeIdentity.membership(user,end.optString("user_id"),group,end.optString("financial_group_id"),end.optString("role"))||!NativeAdminPolicy.admin(end.optString("role")))throw new MembershipFailure();
        state.remove("admin_snapshot");store.writeWithoutAlerts(state);
    }
    private JSONObject checkedMember(JSONObject state,NativeStore store) throws Exception {
        refreshIfNeeded(state,store);
        String token=state.getString("access"),user=uuid(state.getString("user")),group=uuid(state.getString("group"));
        JSONObject auth=new JSONObject(request("/auth/v1/user",token,null)),member=membership(token,user);
        if(!NativeIdentity.sameId(user,auth.optString("id"))||!NativeIdentity.membership(user,member.optString("user_id"),group,member.optString("financial_group_id"),member.optString("role")))throw new MembershipFailure();
        if(NativeReleasePolicy.lostAdmin(state.optString("role"),member.optString("role")))throw new MembershipFailure();
        return member;
    }
    private void recheckMember(JSONObject state) throws Exception {
        String user=state.getString("user"),group=state.getString("group");
        JSONObject member=membership(state.getString("access"),user);
        if(!NativeIdentity.membership(user,member.optString("user_id"),group,member.optString("financial_group_id"),member.optString("role"))||NativeReleasePolicy.lostAdmin(state.optString("role"),member.optString("role")))throw new MembershipFailure();
    }
    private int unreadCount(String group,String user,String token) throws Exception {
        checkCancelled();
        HttpsURLConnection c=(HttpsURLConnection)new URL(HOST+"/rest/v1/family_notifications?select=id&financial_group_id=eq."+group+"&recipient_id=eq."+user+"&read_at=is.null&limit=1").openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setRequestMethod("HEAD");c.setConnectTimeout(12000);c.setReadTimeout(15000);
            c.setRequestProperty("apikey",BuildConfig.SUPABASE_PUBLIC_KEY);c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Prefer","count=exact");
            int status=c.getResponseCode();if(status<200||status>=300)throw new HttpFailure(status);
            String range=c.getHeaderField("Content-Range");if(range==null||!range.matches(".*\\/[0-9]+"))throw new java.io.IOException("Count unavailable");
            return Integer.parseInt(range.substring(range.lastIndexOf('/')+1));
        }finally{c.disconnect();}
    }
    private JSONObject readInbox(String group,String user,String token,int page) throws Exception {
        if(page<0||page>3999)throw new IllegalArgumentException("Página inválida.");
        JSONArray raw=new JSONArray(request("/rest/v1/family_notifications?select=id,financial_group_id,recipient_id,title,body,created_at,read_at,delivery_result&financial_group_id=eq."+group+"&recipient_id=eq."+user+"&order=created_at.desc,id.desc&limit=26&offset="+(page*25),token,null));
        if(raw.length()>26)throw new java.io.IOException("Inbox page");
        JSONArray rows=new JSONArray();for(int i=0;i<Math.min(25,raw.length());i++)rows.put(raw.getJSONObject(i));
        JSONObject snapshot=new JSONObject().put("group",group).put("user",user).put("page",page).put("unread",unreadCount(group,user,token)).put("loaded",System.currentTimeMillis()).put("more",raw.length()>25&&page<3999).put("rows",rows);
        validateInbox(snapshot,group,user);return snapshot;
    }
    private static void validateInbox(JSONObject snapshot,String group,String user) throws Exception {
        if(!NativeIdentity.sameId(group,snapshot.optString("group"))||!NativeIdentity.sameId(user,snapshot.optString("user")))throw new MembershipFailure();
        if(snapshot.getInt("page")<0||snapshot.getInt("page")>3999||snapshot.getInt("unread")<0||snapshot.getLong("loaded")<=0||!(snapshot.get("more") instanceof Boolean)||snapshot.toString().getBytes(StandardCharsets.UTF_8).length>512*1024)throw new java.io.IOException("Invalid inbox");
        JSONArray rows=snapshot.getJSONArray("rows");if(rows.length()>25)throw new java.io.IOException("Inbox limit");
        java.util.Set<String> ids=new java.util.HashSet<>();
        for(int i=0;i<rows.length();i++){
            JSONObject r=rows.getJSONObject(i);
            if(!NativeIdentity.sameId(group,r.optString("financial_group_id"))||!NativeIdentity.sameId(user,r.optString("recipient_id"))||!NativeIdentity.validId(r.optString("id"))||!ids.add(r.optString("id")))throw new MembershipFailure();
            r.getString("title");r.getString("body");r.getString("created_at");
        }
    }
    void markInbox(JSONObject state,NativeStore store,String id,int page) throws Exception {
        checkedMember(state,store);
        if(id!=null&&!NativeIdentity.validId(id))throw new IllegalArgumentException("Notificação inválida.");
        request("/rest/v1/rpc/phase20_read",state.getString("access"),new JSONObject().put("p_group",state.getString("group")).put("p_id",id==null?JSONObject.NULL:id));
        JSONObject snapshot=readInbox(state.getString("group"),state.getString("user"),state.getString("access"),page);
        recheckMember(state);state.put("inbox",snapshot);store.writeWithoutAlerts(state);
    }
    private JSONObject receiptRow(JSONObject state,String id) throws Exception {
        if(id==null||id.isEmpty()||id.length()>128||!id.matches("[a-zA-Z0-9_-]+"))throw new IllegalArgumentException("Identificador de lançamento inválido.");
        String group=state.getString("group");
        JSONArray rows=new JSONArray(request("/rest/v1/transactions?select=id,financial_group_id,created_by,type,status,amount,card_id,card_reference_date,receipt_url,edit_revision&financial_group_id=eq."+group+"&id=eq."+id+"&limit=2",state.getString("access"),null));
        if(rows.length()!=1)throw new IllegalArgumentException("Lançamento não encontrado ou indisponível.");
        JSONObject row=rows.getJSONObject(0);if(!NativeIdentity.sameId(group,row.optString("financial_group_id"))||!id.equals(row.getString("id")))throw new MembershipFailure();
        return row;
    }
    java.io.File downloadReceipt(android.content.Context context,JSONObject state,NativeStore store,String id) throws Exception {
        checkedMember(state,store);JSONObject row=receiptRow(state,id);
        String path=NativeReceiptPolicy.path(row.optString("receipt_url"),HOST),token=state.getString("access");
        if(!"true".equals(request("/rest/v1/rpc/phase30_can_read_receipt",token,new JSONObject().put("p_path",path)).trim()))throw new IllegalArgumentException("Acesso ao comprovante não autorizado.");
        HttpsURLConnection c=(HttpsURLConnection)new URL(HOST+"/storage/v1/object/authenticated/receipts/"+path).openConnection();
        byte[] bytes;
        try{
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(30000);
            c.setRequestProperty("apikey",BuildConfig.SUPABASE_PUBLIC_KEY);c.setRequestProperty("Authorization","Bearer "+token);
            int status=c.getResponseCode();if(status<200||status>=300)throw new IllegalArgumentException("Comprovante indisponível ou acesso negado.");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>10*1024*1024)throw new IllegalArgumentException("Comprovante de até 10 MB.");out.write(buf,0,n);}bytes=out.toByteArray();
            }
        }finally{c.disconnect();}
        recheckMember(state);
        if(!path.equals(NativeReceiptPolicy.path(receiptRow(state,id).optString("receipt_url"),HOST)))throw new IllegalArgumentException("Comprovante alterado. Consulte novamente.");
        return NativeReceiptCache.create(context,path,bytes);
    }
    void changeReceipt(JSONObject state,NativeStore store,String id,long revision,String mime,byte[] bytes) throws Exception {
        JSONObject member=checkedMember(state,store),row=receiptRow(state,id);
        if(row.getLong("edit_revision")!=revision)throw new IllegalArgumentException("Lançamento alterado. Atualize o histórico.");
        if(!NativeReceiptPolicy.canChange(member.optString("role"),state.getString("user"),row.optString("created_by",""),row.optString("status"),!row.isNull("card_reference_date")))throw new IllegalArgumentException("Sem permissão para alterar este comprovante.");
        String path="phase16-"+UUID.randomUUID()+"."+NativeInvoicePolicy.extension(mime,bytes);
        uploadReceipt(path,mime,bytes,state.getString("access"));
        String reply=request("/rest/v1/rpc/phase16_receipt",state.getString("access"),new JSONObject().put("p_group",state.getString("group")).put("p_id",id).put("p_revision",revision).put("p_path",path));
        new JSONArray("["+reply+"]").getLong(0);
        recheckMember(state);
        if(!path.equals(NativeReceiptPolicy.path(receiptRow(state,id).optString("receipt_url"),HOST)))throw new IllegalArgumentException("Alteração não confirmada. Atualize antes de repetir.");
        state.remove("history");state.remove("calendar");state.remove("invoices");store.writeWithoutAlerts(state);
    }
    void payExpense(JSONObject state,NativeStore store,String id,long revision,String mime,byte[] bytes,java.math.BigDecimal amount,boolean changed) throws Exception {
        JSONObject member=checkedMember(state,store),row=receiptRow(state,id);
        java.math.BigDecimal actual=NativeWalletPolicy.amount(amount.toPlainString());
        if(row.getLong("edit_revision")!=revision||!"expense".equals(row.optString("type"))||!"pending".equals(row.optString("status"))||!row.isNull("card_reference_date")||!row.isNull("card_id"))throw new IllegalArgumentException("Lançamento alterado ou indisponível. Atualize a consulta.");
        if(changed!=(actual.compareTo(new java.math.BigDecimal(row.getString("amount")))!=0))throw new IllegalArgumentException("Valor previsto alterado. Atualize a consulta.");
        if(changed&&!("admin".equals(member.optString("role"))||("member".equals(member.optString("role"))&&state.getString("user").equals(row.optString("created_by")))))throw new IllegalArgumentException("Somente administrador ou autor pode corrigir o valor.");
        String token=state.getString("access"),group=state.getString("group");
        if(changed){
            String ready;
            try{ready=request("/rest/v1/rpc/phase41_payment_ready",token,new JSONObject().put("p_group",group));}
            catch(HttpFailure ex){if(ex.status==404)throw new IllegalArgumentException("Ajuste de valor indisponível. Confirme a migração 041 com o administrador.");throw ex;}
            if(!"true".equals(ready.trim()))throw new IllegalArgumentException("Ajuste de valor indisponível.");
        }
        String path="phase29-"+UUID.randomUUID()+"."+NativeInvoicePolicy.extension(mime,bytes);
        uploadReceipt(path,mime,bytes,token);
        JSONObject args=new JSONObject().put("p_group",group).put("p_id",id).put("p_revision",revision).put("p_path",path);
        if(changed)args.put("p_amount",actual.toPlainString());
        String reply=request("/rest/v1/rpc/"+(changed?"phase41_pay_expense":"phase29_pay_expense"),token,args);
        new JSONArray("["+reply+"]").getLong(0);
        recheckMember(state);JSONObject paid=receiptRow(state,id);
        if(!"paid".equals(paid.optString("status"))||actual.compareTo(new java.math.BigDecimal(paid.getString("amount")))!=0||!path.equals(NativeReceiptPolicy.path(paid.optString("receipt_url"),HOST)))throw new IllegalArgumentException("Pagamento não confirmado. Atualize antes de repetir.");
        state.remove("history");state.remove("calendar");state.remove("invoices");store.writeWithoutAlerts(state);
    }
    NativeReport report(JSONObject state,NativeStore store,NativeReport.Criteria criteria) throws Exception {
        refreshIfNeeded(state,store);
        String token=state.getString("access"),user=uuid(state.getString("user")),group=uuid(state.getString("group"));
        JSONObject auth=new JSONObject(request("/auth/v1/user",token,null)),member=membership(token,user);
        if(!NativeIdentity.sameId(user,auth.optString("id"))||!NativeIdentity.membership(user,member.optString("user_id"),group,member.optString("financial_group_id"),member.optString("role")))throw new MembershipFailure();
        java.util.List<NativeReport.Entry> rows=new java.util.ArrayList<>();java.util.Set<String> seen=new java.util.HashSet<>();
        for(int offset=0;;offset+=200){
            JSONArray page=new JSONArray(request("/rest/v1/transactions?select=id,financial_group_id,type,status,due_date,amount,title,category_name,wallet_name,created_by,created_by_name,installment_info"
                +"&financial_group_id=eq."+group+"&due_date=gte."+criteria.from+"&due_date=lt."+criteria.before+"&type=in.(income,expense)&status=in.(paid,pending)"
                +("me".equals(criteria.scope)?"&created_by=eq."+user:"")+"&order=due_date.asc,id.asc&limit=200&offset="+offset,token,null));
            if(page.length()>200)throw new java.io.IOException("Página inválida");
            for(int i=0;i<page.length();i++){
                JSONObject r=page.getJSONObject(i);
                if(!NativeIdentity.sameId(group,r.optString("financial_group_id")))throw new MembershipFailure();
                String id=r.getString("id"),author=r.isNull("created_by")?"":uuid(r.getString("created_by"));
                if(!seen.add(id)||("me".equals(criteria.scope)&&!user.equals(author)))throw new java.io.IOException("Consulta inconsistente");
                if(rows.size()>=NativeReport.MAX_ROWS)throw new IllegalArgumentException("Mais de 5.000 lançamentos. Reduza o período e gere novamente.");
                rows.add(new NativeReport.Entry(id,author,r.isNull("created_by_name")?"":r.optString("created_by_name"),r.optString("title",""),r.isNull("category_name")?"":r.optString("category_name"),r.isNull("wallet_name")?"":r.optString("wallet_name"),r.getString("type"),r.getString("status"),r.isNull("installment_info")?"":r.optString("installment_info"),LocalDate.parse(r.getString("due_date")),new java.math.BigDecimal(r.getString("amount"))));
            }
            if(page.length()<200)break;
        }
        JSONObject end=membership(token,user);
        if(!NativeIdentity.membership(user,end.optString("user_id"),group,end.optString("financial_group_id"),end.optString("role")))throw new MembershipFailure();
        return new NativeReport(rows,criteria,user);
    }
    private JSONObject readHistory(String group,String token,JSONObject criteria) throws Exception {
        String term=NativeHistoryPolicy.term(criteria.getString("term")),type=criteria.getString("type"),status=criteria.getString("status");
        int page=criteria.getInt("page");if(!NativeHistoryPolicy.type(type)||!NativeHistoryPolicy.status(status))throw new IllegalArgumentException("Filtros inválidos");
        java.math.BigDecimal amount=NativeHistoryPolicy.amount(term);
        JSONObject args=new JSONObject().put("p_group",group).put("p_term",term).put("p_amount",amount==null?JSONObject.NULL:amount.toPlainString()).put("p_status",status).put("p_type",type).put("p_offset",NativeHistoryPolicy.offset(page));
        JSONArray raw=new JSONArray(request("/rest/v1/rpc/phase16_search",token,args));if(raw.length()>51)throw new java.io.IOException("History page");
        JSONArray rows=new JSONArray();
        for(int i=0;i<Math.min(NativeHistoryPolicy.PAGE_SIZE,raw.length());i++){
            JSONObject source=raw.getJSONObject(i),row=new JSONObject();
            for(String k:new String[]{"id","financial_group_id","title","type","status","due_date","amount","category_name","wallet_name","created_by_name","created_by","edit_revision","card_reference_date","card_id","recurrence_id","installment_info"})row.put(k,source.opt(k)==null?JSONObject.NULL:source.opt(k));
            row.put("has_receipt",!source.isNull("receipt_url"));rows.put(row);
        }
        JSONObject result=new JSONObject().put("group",group).put("term",term).put("type",type).put("status",status).put("page",page).put("more",raw.length()>50&&page<NativeHistoryPolicy.MAX_PAGE).put("loaded",System.currentTimeMillis()).put("rows",rows);
        validateHistory(result,group);return result;
    }
    private static void validateHistory(JSONObject snapshot,String group) throws Exception {
        if(!NativeIdentity.sameId(group,snapshot.optString("group")))throw new MembershipFailure();
        NativeHistoryPolicy.term(snapshot.getString("term"));NativeHistoryPolicy.offset(snapshot.getInt("page"));
        String type=snapshot.getString("type"),status=snapshot.getString("status");
        if(!NativeHistoryPolicy.type(type)||!NativeHistoryPolicy.status(status)||snapshot.getLong("loaded")<=0||!(snapshot.get("more") instanceof Boolean))throw new java.io.IOException("History criteria");
        JSONArray rows=snapshot.getJSONArray("rows");if(rows.length()>50||snapshot.toString().getBytes(StandardCharsets.UTF_8).length>512*1024)throw new java.io.IOException("History limit");
        java.util.HashSet<String> ids=new java.util.HashSet<>();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            if(!NativeIdentity.sameId(group,row.optString("financial_group_id"))||row.optString("id").isEmpty()||!ids.add(row.optString("id")))throw new MembershipFailure();
            if(!row.isNull("due_date"))LocalDate.parse(row.getString("due_date"));
            if(new java.math.BigDecimal(row.getString("amount")).signum()<0||!("all".equals(type)||type.equals(row.optString("type")))||!("all".equals(status)||status.equals(row.optString("status")))||!(row.get("has_receipt") instanceof Boolean))throw new java.io.IOException("History row");
        }
    }
    private JSONObject readRecurring(String group,String token,int page) throws Exception {
        if(page<0||page>399)throw new IllegalArgumentException("Página inválida");
        JSONArray raw=new JSONArray(request("/rest/v1/recurring_expenses?select=id,financial_group_id,title,category_name,amount,wallet_name,frequency,first_due,end_date,auto_debit,state,revision&financial_group_id=eq."+group+"&order=created_at.desc,id.desc&limit=26&offset="+(page*25),token,null));
        if(raw.length()>26)throw new java.io.IOException("Recurring page");
        JSONArray rows=new JSONArray();for(int i=0;i<Math.min(25,raw.length());i++)rows.put(raw.getJSONObject(i));
        JSONObject result=new JSONObject().put("group",group).put("page",page).put("more",raw.length()>25&&page<399).put("loaded",System.currentTimeMillis()).put("rows",rows);
        validateRecurring(result,group);return result;
    }
    private static void validateRecurring(JSONObject snapshot,String group) throws Exception {
        if(!NativeIdentity.sameId(group,snapshot.optString("group")))throw new MembershipFailure();
        if(snapshot.getInt("page")<0||snapshot.getInt("page")>399||snapshot.getLong("loaded")<=0||!(snapshot.get("more") instanceof Boolean))throw new java.io.IOException("Recurring page");
        JSONArray rows=snapshot.getJSONArray("rows");if(rows.length()>25)throw new java.io.IOException("Recurring rows");
        java.util.HashSet<String> ids=new java.util.HashSet<>();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            if(!NativeIdentity.sameId(group,row.optString("financial_group_id"))||!NativeIdentity.validId(row.optString("id"))||!ids.add(row.optString("id")))throw new MembershipFailure();
            NativeRecurringPolicy.text(row.getString("title"),160);NativeRecurringPolicy.text(row.getString("category_name"),100);
            java.math.BigDecimal amount=new java.math.BigDecimal(row.getString("amount"));
            if(amount.signum()<=0||amount.compareTo(new java.math.BigDecimal("1000000000"))>0||amount.stripTrailingZeros().scale()>2||!NativeRecurringPolicy.wallet(row.getString("wallet_name"))||row.getLong("revision")<0||!(row.get("auto_debit") instanceof Boolean)||!java.util.Arrays.asList("active","paused","ended").contains(row.getString("state")))throw new java.io.IOException("Recurring data");
            LocalDate first=NativeRecurringPolicy.date(row.getString("first_due")),end=row.isNull("end_date")?null:NativeRecurringPolicy.date(row.getString("end_date"));
            NativeRecurringPolicy.schedule(row.getString("frequency"),first,end,first,false);
        }
    }
    void recurringOperation(JSONObject state,NativeStore store,JSONObject payload) throws Exception {
        refreshIfNeeded(state,store);
        String token=state.getString("access"),user=uuid(state.getString("user")),group=uuid(state.getString("group"));
        JSONObject authUser=new JSONObject(request("/auth/v1/user",token,null)),member=membership(token,user);
        if(!NativeIdentity.sameId(user,authUser.optString("id"))||!NativeIdentity.membership(user,member.optString("user_id"),group,member.optString("financial_group_id"),member.optString("role")))throw new MembershipFailure();
        if(!NativeRecurringPolicy.manages(member.optString("role")))throw new IllegalArgumentException("Somente administradores podem gerenciar recorrências.");
        JSONObject args=new JSONObject(payload.toString()).put("p_group",group);
        String kind=args.getString("_kind");args.remove("_kind");
        if(!NativeIdentity.validId(args.getString("p_id")))throw new IllegalArgumentException("Identificador inválido");
        if(!"save".equals(kind)&&!"state".equals(kind))throw new IllegalArgumentException("Operação inválida");
        // The existing RPCs validate revision, schedule, membership and generate occurrences once on the server.
        String reply=request("/rest/v1/rpc/"+("save".equals(kind)?"phase21_save":"phase21_state"),token,args);
        JSONArray value=new JSONArray("["+reply+"]");
        if("save".equals(kind)){if(!NativeIdentity.sameId(args.getString("p_id"),value.getString(0)))throw new java.io.IOException("Unconfirmed recurrence");}
        else if(value.getLong(0)<0)throw new java.io.IOException("Unconfirmed state");
        JSONObject end=membership(token,user);
        if(!NativeIdentity.membership(user,end.optString("user_id"),group,end.optString("financial_group_id"),end.optString("role")))throw new MembershipFailure();
        state.remove("recurring");state.remove("calendar");state.remove("intelligence");state.remove("history");
        store.writeWithoutAlerts(state);
    }
    private JSONObject readReminderBoundary(String group,String token,LocalDate today) throws Exception {
        LocalDate start=today.withDayOfMonth(1),from=today.getDayOfMonth()==1?today.minusDays(1):start.plusMonths(1),to=today.getDayOfMonth()==1?start:today.plusDays(6);
        JSONArray rows=new JSONArray();
        for(int offset=0;;offset+=200){
            JSONArray page=new JSONArray(request("/rest/v1/transactions?select=id,financial_group_id,type,status,due_date,card_id,card_reference_date"
                +"&financial_group_id=eq."+group+"&type=eq.expense&status=eq.pending&due_date=gte."+from+"&due_date=lt."+to
                +"&order=due_date.asc,id.asc&limit=200&offset="+offset,token,null));
            for(int i=0;i<page.length();i++)rows.put(page.getJSONObject(i));
            if(page.length()<200)break;
            if(offset>=800)throw new java.io.IOException("Reminder boundary limit");
        }
        JSONObject result=new JSONObject().put("group",group).put("day",today.toString()).put("rows",rows);
        validateReminderBoundary(result,group);
        return result;
    }
    private static void validateReminderBoundary(JSONObject snapshot,String group) throws Exception {
        if(!NativeIdentity.sameId(group,snapshot.optString("group")))throw new MembershipFailure();
        LocalDate today=LocalDate.parse(snapshot.getString("day")),start=today.withDayOfMonth(1);
        if(!NativeSyncPolicy.boundary(today))throw new java.io.IOException("Invalid reminder day");
        JSONArray rows=snapshot.getJSONArray("rows");if(rows.length()>1000)throw new java.io.IOException("Reminder boundary limit");
        java.util.HashSet<String> ids=new java.util.HashSet<>();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            if(!NativeIdentity.sameId(group,row.optString("financial_group_id")))throw new MembershipFailure();
            LocalDate date=LocalDate.parse(row.getString("due_date"));
            if(!ids.add(row.getString("id"))||!"expense".equals(row.optString("type"))||!"pending".equals(row.optString("status"))||date.isBefore(today.minusDays(1))||date.isAfter(today.plusDays(5))||date.withDayOfMonth(1).equals(start))throw new java.io.IOException("Invalid reminder row");
        }
    }
    private JSONObject readReminderPreferences(String token,String user,JSONObject payload) throws Exception {
        JSONObject response=new JSONObject(request("/rest/v1/rpc/android_reminder_preferences",token,payload));
        validateReminderPreferences(response,user);
        return response;
    }
    private static void validateReminderPreferences(JSONObject response,String user) throws Exception {
        if(!NativeIdentity.sameId(user,response.optString("user")))throw new MembershipFailure();
        JSONObject pref=response.getJSONObject("preferences");
        for(String k:new String[]{"due5","due3","due0","overdue","invoices"})if(!(pref.get(k) instanceof Boolean))throw new java.io.IOException("Invalid preference");
        Object hour=pref.get("reminder_hour");if(!(hour instanceof Number)||!hour.toString().matches("([0-9]|1[0-9]|2[0-3])"))throw new java.io.IOException("Invalid hour");
        if(!(response.get("saved") instanceof Boolean))throw new java.io.IOException("Invalid preference result");
    }
    boolean saveReminderPreferences(JSONObject state,NativeStore store,JSONObject payload) throws Exception {
        refreshIfNeeded(state,store);
        String token=state.getString("access"),user=uuid(state.getString("user")),group=uuid(state.getString("group"));
        JSONObject authUser=new JSONObject(request("/auth/v1/user",token,null)),member=membership(token,user);
        if(!NativeIdentity.sameId(user,authUser.optString("id"))||!NativeIdentity.membership(user,member.optString("user_id"),group,member.optString("financial_group_id"),member.optString("role")))throw new MembershipFailure();
        JSONObject response=readReminderPreferences(token,user,payload);
        JSONObject end=membership(token,user);
        if(!NativeIdentity.membership(user,end.optString("user_id"),group,end.optString("financial_group_id"),end.optString("role")))throw new MembershipFailure();
        state.put("reminder_preferences",response);store.write(state);
        return response.getBoolean("saved");
    }
    boolean budgetOperation(JSONObject state,NativeStore store,JSONObject payload) throws Exception {
        refreshIfNeeded(state,store);
        String token=state.getString("access"),user=uuid(state.getString("user")),group=uuid(state.getString("group"));
        JSONObject authUser=new JSONObject(request("/auth/v1/user",token,null)),member=membership(token,user);
        if(!NativeIdentity.sameId(user,authUser.optString("id"))||!NativeIdentity.membership(user,member.optString("user_id"),group,member.optString("financial_group_id"),member.optString("role")))throw new MembershipFailure();
        if(!"admin".equals(member.optString("role")))throw new IllegalArgumentException("Somente administradores podem gerenciar orçamentos.");
        JSONObject args=new JSONObject(payload.toString()).put("p_group",group);
        JSONObject reply=new JSONObject(request("/rest/v1/rpc/android_budget_operation",token,args));
        if(!NativeIdentity.sameId(group,reply.optString("group")))throw new MembershipFailure();
        return reply.getBoolean("ok");
    }
    private JSONObject readIntelligence(String group,String token,LocalDate start) throws Exception {
        java.time.YearMonth current=java.time.YearMonth.from(start);
        java.util.Map<java.time.YearMonth,NativeIntelligence.Month> months=NativeIntelligence.months(current);
        java.util.HashSet<String> ids=new java.util.HashSet<>();
        for(int offset=0;;offset+=200){
            JSONArray page=new JSONArray(request("/rest/v1/transactions?select=id,financial_group_id,due_date,type,status,amount"
                +"&financial_group_id=eq."+group+"&due_date=gte."+current.minusMonths(11).atDay(1)+"&due_date=lt."+current.plusMonths(4).atDay(1)
                +"&order=due_date.asc,id.asc&limit=200&offset="+offset,token,null));
            for(int i=0;i<page.length();i++){
                JSONObject r=page.getJSONObject(i);
                if(!NativeIdentity.sameId(group,r.optString("financial_group_id"))||!ids.add(r.getString("id")))throw new MembershipFailure();
                NativeIntelligence.Month month=months.get(java.time.YearMonth.from(LocalDate.parse(r.getString("due_date"))));
                if(month==null)throw new java.io.IOException("Unexpected month");
                month.add(r.getString("type"),r.getString("status"),new java.math.BigDecimal(r.getString("amount")));
            }
            if(page.length()<200)break;
            if(offset>=19800)throw new java.io.IOException("Intelligence limit");
        }
        JSONArray series=new JSONArray();
        for(NativeIntelligence.Month m:months.values())series.put(new JSONObject().put("month",m.month.toString()).put("income",m.income.toPlainString()).put("expense",m.expense.toPlainString())
            .put("pending_income",m.pendingIncome.toPlainString()).put("pending_expense",m.pendingExpense.toPlainString()).put("count",m.count).put("paid_count",m.paidCount));
        JSONArray budgets=new JSONArray();
        boolean budgetsAvailable=true;
        try{
            java.util.Set<String> budgetIds=new java.util.HashSet<>();
            for(int offset=0;;offset+=200){
                JSONArray page=new JSONArray(request("/rest/v1/category_budgets?select=id,financial_group_id,category_name,monthly_limit&financial_group_id=eq."+group+"&order=id.asc&limit=200&offset="+offset,token,null));
                for(int i=0;i<page.length();i++){
                    JSONObject b=page.getJSONObject(i);if(!NativeIdentity.sameId(group,b.optString("financial_group_id"))||!budgetIds.add(b.getString("id")))throw new MembershipFailure();budgets.put(b);
                }
                if(page.length()<200)break;
                if(offset>=800)throw new java.io.IOException("Budget limit");
            }
        }catch(MembershipFailure ex){throw ex;}catch(HttpFailure ex){if(ex.status==401||ex.status==403)throw ex;budgetsAvailable=false;budgets=new JSONArray();}
        JSONArray family=new JSONArray();boolean familyAvailable=true;
        try{family=new JSONArray(request("/rest/v1/rpc/phase26_summary",token,new JSONObject().put("p_group",group).put("p_from",start.toString()).put("p_before",start.plusMonths(1).toString())));}
        catch(HttpFailure ex){if(ex.status==401||ex.status==403)throw ex;familyAvailable=false;}
        JSONObject snapshot=new JSONObject().put("group",group).put("month",start.toString()).put("loaded",System.currentTimeMillis()).put("series",series).put("budgets",budgets).put("budgets_available",budgetsAvailable).put("family",family).put("family_available",familyAvailable);
        try{
            JSONObject evolution=new JSONObject(request("/rest/v1/rpc/android_financial_evolution",token,new JSONObject().put("p_group",group).put("p_month",start.toString())));
            validateEvolution(evolution,group,start);
            snapshot.put("evolution",evolution);
        }catch(MembershipFailure ex){throw ex;}catch(HttpFailure ex){if(ex.status==401||ex.status==403)throw ex;}
        catch(Exception ex){/* Optional module: do not replace missing data with zero. */}
        validateIntelligence(snapshot,group);
        return snapshot;
    }
    private static void validateEvolution(JSONObject e,String group,LocalDate start) throws Exception {
        if(!NativeIdentity.sameId(group,e.optString("group")))throw new MembershipFailure();
        if(!start.toString().equals(e.getString("month")))throw new java.io.IOException("Evolution month");
        new java.math.BigDecimal(e.getString("opening_balance"));
        for(String k:new String[]{"prior_pending_income","prior_pending_expense"})if(new java.math.BigDecimal(e.getString(k)).signum()<0)throw new java.io.IOException("Evolution pending");
        JSONArray points=e.getJSONArray("points");if(points.length()!=15)throw new java.io.IOException("Evolution length");
        long prior=-1;
        for(int i=0;i<15;i++){
            JSONObject point=points.getJSONObject(i);
            if(!start.plusMonths(i-11).toString().equals(point.getString("month")))throw new java.io.IOException("Evolution date");
            long count=point.getLong("paid_count");if(count<0||count<prior)throw new java.io.IOException("Evolution count");prior=count;
            new java.math.BigDecimal(point.getString("paid_balance"));
            for(String k:new String[]{"pending_income","pending_expense"})if(new java.math.BigDecimal(point.getString(k)).signum()<0)throw new java.io.IOException("Evolution amount");
        }
    }
    private static void validateIntelligence(JSONObject value,String group) throws Exception {
        if(!NativeIdentity.sameId(group,value.optString("group")))throw new MembershipFailure();
        if(value.getLong("loaded")<=0||value.toString().getBytes(StandardCharsets.UTF_8).length>512*1024)throw new java.io.IOException("Intelligence size");
        java.time.YearMonth current=java.time.YearMonth.from(LocalDate.parse(value.getString("month")));
        JSONObject evolution=value.optJSONObject("evolution");if(evolution!=null)validateEvolution(evolution,group,current.atDay(1));
        JSONArray series=value.getJSONArray("series"),budgets=value.getJSONArray("budgets"),family=value.getJSONArray("family");
        if(series.length()!=15||budgets.length()>1000||family.length()>1000)throw new java.io.IOException("Intelligence rows");
        for(int i=0;i<15;i++){JSONObject m=series.getJSONObject(i);if(!current.plusMonths(i-11).toString().equals(m.getString("month"))||m.getInt("count")<0||m.getInt("paid_count")<0||m.getInt("paid_count")>m.getInt("count"))throw new java.io.IOException("Intelligence month");
            for(String key:new String[]{"income","expense","pending_income","pending_expense"})if(new java.math.BigDecimal(m.getString(key)).signum()<0)throw new java.io.IOException("Intelligence amount");}
        for(int i=0;i<budgets.length();i++){JSONObject b=budgets.getJSONObject(i);if(!NativeIdentity.sameId(group,b.optString("financial_group_id")))throw new MembershipFailure();if(b.getString("category_name").trim().isEmpty()||new java.math.BigDecimal(b.getString("monthly_limit")).signum()<=0)throw new java.io.IOException("Budget amount");}
        for(int i=0;i<family.length();i++){JSONObject f=family.getJSONObject(i);if(!f.isNull("author_id")&&!NativeIdentity.validId(f.getString("author_id")))throw new java.io.IOException("Family author");if(f.getLong("count")<0)throw new java.io.IOException("Family count");
            for(String key:new String[]{"paid_income","paid_expense","pending_income","pending_expense"})if(new java.math.BigDecimal(f.getString(key)).signum()<0)throw new java.io.IOException("Family amount");}
    }
    private JSONArray readCalendar(String group,String token,java.time.YearMonth month) throws Exception {
        JSONArray rows=new JSONArray();java.util.HashSet<String> seen=new java.util.HashSet<>();int bytes=0;
        for(int offset=0;;offset+=200){
            JSONArray page=new JSONArray(request("/rest/v1/transactions?select=id,financial_group_id,due_date,type,status,amount,title,category_name,wallet_name,card_id,card_reference_date,recurrence_id,installment_info,auto_debit"
              +"&financial_group_id=eq."+group+"&due_date=gte."+month.atDay(1)+"&due_date=lt."+month.plusMonths(1).atDay(1)+"&order=due_date.asc,id.asc&limit=200&offset="+offset,token,null));
            for(int i=0;i<page.length();i++){JSONObject r=page.getJSONObject(i);validateCalendarRow(r,group,month,seen);bytes+=r.toString().getBytes(StandardCharsets.UTF_8).length+1;if(bytes>1024*1024)return null;rows.put(r);}
            if(page.length()<200)return rows;
            if(offset>=4800)return null;
        }
    }
    private static void validateCalendarRow(JSONObject row,String group,java.time.YearMonth month,java.util.Set<String> seen) throws Exception {
        if(!NativeIdentity.sameId(group,row.optString("financial_group_id"))||row.optString("id").isEmpty()||!seen.add(row.optString("id"))||!java.time.YearMonth.from(LocalDate.parse(row.getString("due_date"))).equals(month))throw new MembershipFailure();
        if(new java.math.BigDecimal(row.getString("amount")).signum()<0)throw new java.io.IOException("Invalid calendar amount");
    }
    private JSONArray flushQueue(JSONObject state,String token) throws Exception {
        JSONArray q=NativeQueue.items(state),remaining=new JSONArray();int attempted=0;
        for(int i=0;i<q.length();i++){
            JSONObject item=q.getJSONObject(i),p=NativeQueue.payload(item,state);
            if(NativeMutationPolicy.terminal(item.optString("result"))||attempted>=10){remaining.put(item);continue;}
            attempted++;
            try{
                String kind=item.optString("kind","create");
                if("transfer".equals(kind)||"reverse".equals(kind)){
                    JSONObject args=new JSONObject(p.toString());String operation=args.getString("p_operation");args.remove("p_operation");
                    if("transfer".equals(kind))args.put("p_id",operation);
                    Object result=new org.json.JSONTokener(request("transfer".equals(kind)?"/rest/v1/rpc/phase15_transfer":"/rest/v1/rpc/phase15_reverse_transfer",token,args)).nextValue();
                    if(!(result instanceof String)||!NativeIdentity.validId((String)result)||("transfer".equals(kind)&&!operation.equals(result)))throw new java.io.IOException("Invalid wallet receipt");
                    continue;
                }
                if("purchase".equals(kind)||"payment".equals(kind)){
                    String path="purchase".equals(kind)?"/rest/v1/rpc/android_card_purchase":"/rest/v1/rpc/android_pay_invoice";
                    JSONObject receipt=new JSONObject(request(path,token,p));
                    if("payment".equals(kind)&&"needs_receipt".equals(receipt.optString("result"))){
                        uploadReceipt(p.getString("p_receipt_path"),item.getString("mime"),android.util.Base64.decode(item.getString("receipt"),android.util.Base64.NO_WRAP),token);
                        receipt=new JSONObject(request(path,token,p));
                    }
                    if(!p.getString("p_operation").equals(receipt.getString("operation_id")))throw new java.io.IOException("Invalid invoice receipt");
                    String result=receipt.getString("result");
                    if(NativeMutationPolicy.terminal(result)){item.put("result",result).put("error","Fatura ou cartão alterado. Revise os dados atuais.");item.remove("receipt");item.remove("mime");remaining.put(item);}
                    else if(!"applied".equals(result))throw new java.io.IOException("Invalid invoice result");
                    continue;
                }
                if("goal".equals(kind)){
                    JSONObject receipt=new JSONObject(request("/rest/v1/rpc/android_goal_operation",token,p));
                    if(!p.getString("p_operation").equals(receipt.getString("operation_id"))||!p.getString("p_goal").equals(receipt.getString("goal_id")))throw new java.io.IOException("Invalid goal receipt");
                    String result=receipt.getString("result");
                    if(NativeMutationPolicy.terminal(result)){
                        String reason=receipt.optString("reason");item.put("result",result).put("error","insufficient".equals(reason)?"Saldo insuficiente. Revise e descarte a operação.":"permission".equals(reason)?"Operação não autorizada.":"Caixinha alterada ou indisponível. Revise os dados.");remaining.put(item);
                    }else if(!"applied".equals(result))throw new java.io.IOException("Invalid goal result");
                    continue;
                }
                if("card".equals(kind)){
                    JSONObject receipt=new JSONObject(request("/rest/v1/rpc/android_save_card",token,p));
                    if(!p.getString("p_operation").equals(receipt.getString("operation_id")))throw new java.io.IOException("Invalid card receipt");
                    String result=receipt.getString("result");
                    if(NativeMutationPolicy.terminal(result)){item.put("result",result).put("error","conflict".equals(result)?"Cartão alterado. Revise a configuração atual.":"Operação não autorizada.");remaining.put(item);}
                    else if(!"applied".equals(result)||!p.getString("p_id").equals(receipt.optString("card_id")))throw new java.io.IOException("Invalid card result");
                    continue;
                }
                boolean mutation="mutation".equals(kind);
                JSONObject receipt=new JSONObject(request(mutation?"/rest/v1/rpc/android_mutate_transaction":"/rest/v1/rpc/android_create_transaction",token,p));
                if(!p.getString("p_operation").equals(receipt.getString("operation_id"))||receipt.getString("transaction_id").isEmpty())throw new java.io.IOException("Invalid receipt");
                if(mutation){
                    if(!p.getString("p_id").equals(receipt.getString("transaction_id")))throw new java.io.IOException("Wrong target");
                    String result=receipt.getString("result");
                    if(NativeMutationPolicy.terminal(result)){
                        item.put("result",result).put("error","conflict".equals(result)?"Conflito: lançamento alterado ou removido. Revise a versão atual.":"Operação não autorizada ou lançamento protegido.");
                        remaining.put(item);
                    }else if(!"applied".equals(result))throw new java.io.IOException("Unknown result");
                }
                // Remove only when the fresh snapshot and queue are atomically persisted together.
            }catch(HttpFailure e){
                if(e.status==400||e.status==404||e.status==409||e.status==422){
                    item.put("error",e.status==404?"Servidor ainda não preparado para lançamentos.":"Servidor recusou o lançamento. Tente sincronizar novamente.");
                    remaining.put(item);
                }else throw e;
            }
        }
        return remaining;
    }
    private JSONObject membership(String token,String user) throws Exception {
        JSONArray memberships=new JSONArray(request("/rest/v1/memberships?select=user_id,financial_group_id,role,member_label&user_id=eq."+user,token,null));
        if(memberships.length()!=1)throw new MembershipFailure();
        JSONObject m=memberships.getJSONObject(0);
        if(!NativeIdentity.membership(user,m.optString("user_id"),null,m.optString("financial_group_id"),m.optString("role")))throw new MembershipFailure();
        return m;
    }
    static void validateOwnership(JSONObject state) throws Exception {
        String user=state.optString("user"),group=state.optString("group");
        if(!NativeIdentity.validId(user))throw new MembershipFailure();
        JSONArray rows=state.optJSONArray("rows"),q=NativeQueue.items(state);
        if(!state.has("group")){
            if((rows!=null&&rows.length()>0)||q.length()>0||state.has("calendar")||state.has("intelligence")||state.has("reminder_preferences")||state.has("reminder_boundary")||state.has("recurring")||state.has("history")||state.has("inbox")||state.has("admin_snapshot"))throw new MembershipFailure();
            return;
        }
        if(!NativeIdentity.validId(group)|| (state.has("role")&&!NativeIdentity.validRole(state.optString("role"))))throw new MembershipFailure();
        JSONObject wallet=state.optJSONObject("wallets");if(wallet!=null)validateWallet(wallet,group,LocalDate.parse(state.getString("month")).plusMonths(1).toString());
        JSONObject cards=state.optJSONObject("cards");if(cards!=null)validateCards(cards,group);
        JSONObject invoices=state.optJSONObject("invoices");if(invoices!=null)validateInvoices(invoices,group);
        JSONObject goals=state.optJSONObject("goals");if(goals!=null)validateGoals(goals,group);
        JSONObject intelligence=state.optJSONObject("intelligence");if(intelligence!=null)validateIntelligence(intelligence,group);
        JSONObject boundary=state.optJSONObject("reminder_boundary");if(boundary!=null)validateReminderBoundary(boundary,group);
        JSONObject admin=state.optJSONObject("admin_snapshot");if(admin!=null){if(!NativeAdminPolicy.admin(state.optString("role")))throw new MembershipFailure();validateAdmin(admin,group,user);}
        JSONObject inbox=state.optJSONObject("inbox");if(inbox!=null)validateInbox(inbox,group,user);
        JSONObject history=state.optJSONObject("history");if(history!=null)validateHistory(history,group);
        JSONObject recurrence=state.optJSONObject("recurring");if(recurrence!=null)validateRecurring(recurrence,group);
        JSONObject preferences=state.optJSONObject("reminder_preferences");if(preferences!=null)validateReminderPreferences(preferences,user);
        JSONObject calendar=state.optJSONObject("calendar");
        if(calendar!=null){
            if(calendar.length()>3||calendar.toString().getBytes(StandardCharsets.UTF_8).length>2*1024*1024)throw new java.io.IOException("Calendar cache limit");
            java.util.Iterator<String> keys=calendar.keys();while(keys.hasNext()){String key=keys.next();java.time.YearMonth m=NativeCalendar.month(key);JSONObject c=calendar.getJSONObject(key);
                if(!NativeIdentity.sameId(group,c.optString("group"))||c.getLong("loaded")<=0)throw new MembershipFailure();
                JSONArray entries=c.getJSONArray("rows");if(entries.length()>5000)throw new java.io.IOException("Calendar rows limit");java.util.HashSet<String> seen=new java.util.HashSet<>();
                for(int i=0;i<entries.length();i++)validateCalendarRow(entries.getJSONObject(i),group,m,seen);
            }
        }
        if(rows!=null)for(int i=0;i<rows.length();i++)if(!NativeIdentity.sameId(group,rows.getJSONObject(i).optString("financial_group_id")))throw new MembershipFailure();
        for(int i=0;i<q.length();i++)NativeQueue.payload(q.getJSONObject(i),state);
    }
    static void validateWallet(JSONObject wallet,String group,String before) throws Exception {
        if(!NativeIdentity.sameId(group,wallet.optString("group"))||!before.equals(wallet.optString("before")))throw new MembershipFailure();
        JSONObject balances=wallet.getJSONObject("balances");
        for(String name:new String[]{"Conta Principal","Vale Alimentação","Cartão de Crédito","Reserva","Caixinhas"})new java.math.BigDecimal(balances.getString(name));
        new java.math.BigDecimal(wallet.getString("previous"));new java.math.BigDecimal(wallet.getString("consolidated"));
        JSONArray moves=wallet.getJSONArray("movements");
        if(moves.length()>300||wallet.getLong("movement_count")<moves.length())throw new java.io.IOException("Invalid wallet snapshot");
        for(int i=0;i<moves.length();i++){JSONObject row=moves.getJSONObject(i);if(!NativeIdentity.sameId(group,row.optString("financial_group_id"))||!NativeIdentity.validId(row.optString("id")))throw new MembershipFailure();}
    }
    static void validateCards(JSONObject snapshot,String group) throws Exception {
        if(!NativeIdentity.sameId(group,snapshot.optString("group")))throw new MembershipFailure();
        JSONArray cards=snapshot.getJSONArray("cards");JSONObject overview=snapshot.getJSONObject("overview");
        java.util.HashSet<String> ids=new java.util.HashSet<>();
        for(int i=0;i<cards.length();i++){JSONObject c=cards.getJSONObject(i);if(!NativeIdentity.sameId(group,c.optString("financial_group_id"))||!NativeIdentity.validId(c.optString("id"))||!ids.add(c.optString("id")))throw new MembershipFailure();if(c.optLong("revision",-1)<0)throw new java.io.IOException("Invalid card revision");}
        JSONArray metrics=overview.getJSONArray("cards");java.util.HashSet<String> seen=new java.util.HashSet<>();
        for(int i=0;i<metrics.length();i++){JSONObject c=metrics.getJSONObject(i);if(!ids.contains(c.optString("id"))||!seen.add(c.optString("id")))throw new MembershipFailure();for(String k:new String[]{"used","overdue","current_due","future","after_horizon","undated"})new java.math.BigDecimal(c.getString(k));}
        if(!seen.equals(ids))throw new java.io.IOException("Incomplete card metrics");
        new java.math.BigDecimal(overview.getString("unassigned_pending"));
    }
    private void uploadReceipt(String path,String mime,byte[] bytes,String token) throws Exception {
        checkCancelled();
        String ext=NativeInvoicePolicy.extension(mime,bytes);
        if(!path.matches("phase(15|16|29)-[0-9a-f-]{36}\\."+ext))throw new java.io.IOException("Invalid receipt path");
        HttpsURLConnection c=(HttpsURLConnection)new URL(HOST+"/storage/v1/object/receipts/"+path).openConnection();
        try{c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("apikey",BuildConfig.SUPABASE_PUBLIC_KEY);c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Content-Type",mime);c.setRequestProperty("x-upsert","false");c.setFixedLengthStreamingMode(bytes.length);
            try(OutputStream out=c.getOutputStream()){out.write(bytes);}int code=c.getResponseCode();
            // On ambiguous upload failure, next retry checks the owner-specific server receipt first.
            if(code<200||code>=300)throw new HttpFailure(code);
        }finally{c.disconnect();}
    }
    static void validateInvoices(JSONObject snapshot,String group) throws Exception {
        if(!NativeIdentity.sameId(group,snapshot.optString("group")))throw new MembershipFailure();
        JSONArray rows=snapshot.getJSONArray("rows");if(rows.length()>5000)throw new java.io.IOException("Invoice snapshot limit");
        java.util.HashSet<String> ids=new java.util.HashSet<>();
        for(int i=0;i<rows.length();i++){JSONObject r=rows.getJSONObject(i);if(!NativeIdentity.sameId(group,r.optString("financial_group_id"))||!NativeIdentity.validId(r.optString("card_id"))||r.optString("id").isEmpty()||!ids.add(r.optString("id")))throw new MembershipFailure();LocalDate.parse(r.getString("due_date"));new java.math.BigDecimal(r.getString("amount"));}
    }
    static void validateGoals(JSONObject snapshot,String group) throws Exception {
        if(!NativeIdentity.sameId(group,snapshot.optString("group")))throw new MembershipFailure();
        LocalDate.parse(snapshot.getString("today"));JSONObject wallets=snapshot.getJSONObject("wallets");
        for(String name:new String[]{"Conta Principal","Reserva"})new java.math.BigDecimal(wallets.getString(name));
        JSONArray goals=snapshot.getJSONArray("goals"),history=snapshot.getJSONArray("history");
        java.util.HashSet<String> ids=new java.util.HashSet<>(),moves=new java.util.HashSet<>();
        for(int i=0;i<goals.length();i++){JSONObject g=goals.getJSONObject(i);if(!NativeIdentity.sameId(group,g.optString("financial_group_id"))||!NativeIdentity.validId(g.optString("id"))||!ids.add(g.optString("id")))throw new MembershipFailure();
            if(new java.math.BigDecimal(g.getString("target_amount")).signum()<=0||new java.math.BigDecimal(g.getString("balance")).signum()<0||g.getLong("revision")<0)throw new java.io.IOException("Invalid goal");
            if(!g.isNull("target_date"))LocalDate.parse(g.getString("target_date"));}
        if(history.length()>300||snapshot.getLong("history_count")<history.length())throw new java.io.IOException("Invalid goal history");
        for(int i=0;i<history.length();i++){JSONObject g=history.getJSONObject(i);if(!NativeIdentity.sameId(group,g.optString("financial_group_id"))||!NativeIdentity.validId(g.optString("id"))||!moves.add(g.optString("id"))||!ids.contains(g.optString("goal_id")))throw new MembershipFailure();
            if(!NativeGoalPolicy.wallet(g.optString("wallet_name"))||!("deposit".equals(g.optString("kind"))||"withdrawal".equals(g.optString("kind")))||new java.math.BigDecimal(g.getString("amount")).signum()<=0)throw new java.io.IOException("Invalid movement");LocalDate.parse(g.getString("movement_date"));}
    }
    static boolean offlineAllowed(JSONObject state,long now){
        if(state==null||state.optBoolean("blocked")||!NativeIdentity.validId(state.optString("user"))||!NativeIdentity.validId(state.optString("group"))||!state.has("group")||!state.has("month")||state.optJSONArray("rows")==null)return false;
        long last=state.optLong("validated",0);
        return last>0&&now>=last&&now-last<=OFFLINE_LIMIT;
    }
    void logout(JSONObject state) throws Exception {
        if(state!=null)request("/auth/v1/logout?scope=local",state.getString("access"),new JSONObject());
    }
}
