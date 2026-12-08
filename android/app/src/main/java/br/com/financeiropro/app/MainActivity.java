package br.com.financeiropro.app;

import android.app.Activity;
import android.app.KeyguardManager;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import org.json.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Serialized local persistence and server synchronization. */
public final class MainActivity extends Activity {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=NativeBackgroundSync.WORKER;
    private long backgroundEpoch;
    private final NativeApi api=new NativeApi();
    private NativeStore store;
    private JSONObject state;
    private boolean unlocked,busy,foreground,onlineLast,connected;
    private long lastAttempt,pausedAt=-1,authEpoch;
    private int syncFailures;
    private boolean relockRequired,screenOff,authPending;
    private android.os.CancellationSignal biometricSignal;
    private final android.content.BroadcastReceiver screenReceiver=new android.content.BroadcastReceiver(){
        @Override public void onReceive(android.content.Context c,Intent i){
            if(Intent.ACTION_SCREEN_OFF.equals(i.getAction())){screenOff=true;authEpoch++;if(unlocked||busy&&store.exists())lockSession();if(biometricSignal!=null)biometricSignal.cancel();}
        }
    };
    private LinearLayout layout, content;
    private TextView status;
    private Button action,logout;
    private EditText email,password;
    private TextView passwordToggle;
    private ProgressBar authProgress;
    private boolean passwordVisible;
    private final NativePassword hiddenPassword=new NativePassword();
    private int fg,bg,muted;
    private NativeUi dashboard;
    private NativeUpdater updater;
    private final Runnable tick=new Runnable(){public void run(){
        if(!foreground)return;
        boolean now=network();
        if(dashboard!=null)dashboard.protectAdmin(now);
        if(unlocked&&state!=null){
            if(!deviceSecure()){NativeNotifications.cancelDue(MainActivity.this);if(dashboard!=null)dashboard.hideData("Bloqueio de tela removido. Encerre a sessão e configure um PIN.");handler.postDelayed(this,5000);return;}
            if(!NativeApi.offlineAllowed(state,System.currentTimeMillis())){NativeNotifications.cancelDue(MainActivity.this);if(dashboard!=null)dashboard.hideData("Acesso offline expirado. Conecte-se para validar sua família.");}
        }
        if(unlocked&&state!=null&&!busy&&(dashboard==null||!dashboard.editing())){
            if(!NativeApi.offlineAllowed(state,System.currentTimeMillis())&&!now)showDashboard("Acesso offline expirado. Conecte-se para validar sua família.");
            else if(now&&(!onlineLast||NativeSyncPolicy.due(android.os.SystemClock.elapsedRealtime(),lastAttempt,NativeBackgroundSync.hasPending(state),syncFailures)))sync();
            else if(!now&&onlineLast)showDashboard("Sem internet • dados da última sincronização");
        }
        onlineLast=now;
        handler.postDelayed(this,5000);
    }};
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        store=new NativeStore(this);
        backgroundEpoch=NativeBackgroundSync.GATE.enter(this);
        NativeBackgroundSync.schedule(this);
        android.content.IntentFilter filter=new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF);
        if(android.os.Build.VERSION.SDK_INT>=33)registerReceiver(screenReceiver,filter,android.content.Context.RECEIVER_NOT_EXPORTED);else registerReceiver(screenReceiver,filter);
        NativeNotifications.schedule(this);
        worker.execute(()->{NativeUpdater.cleanupInstalled(this);NativeReportExport.cleanup(this,false);NativeReceiptCache.cleanup(this,false);});
        updater=new NativeUpdater(this,this::network,()->foreground&&!busy&&(dashboard==null||!dashboard.editing()));
        if(store.exists())showLocked();else showLogin("");
    }
    @Override protected void onStart(){
        super.onStart();long observed=NativeBackgroundSync.GATE.enter(this);
        if(observed!=backgroundEpoch){backgroundEpoch=observed;state=null;if(store.exists())lockSession();else showLogin("Entre para validar sua sessão.");}
    }
    @Override protected void onStop(){
        NativeBackgroundSync.GATE.leave(this);NativeBackgroundSync.requestPending(this,state);super.onStop();
    }
    @Override protected void onResume(){
        super.onResume();foreground=true;
        if((unlocked||busy&&store.exists()&&!authPending)&&NativeAccessPolicy.relock(pausedAt,android.os.SystemClock.elapsedRealtime(),lockDelay(this),screenOff))lockSession();
        pausedAt=-1;screenOff=false;
        handler.removeCallbacks(tick);handler.post(tick);if(updater!=null){updater.onResume();updater.check(false);}
    }
    static int lockDelay(android.content.Context c){return NativeAccessPolicy.delay(c.getSharedPreferences("native_security",0).getInt("lock_delay",30));}
    static boolean biometricEnabled(android.content.Context c){return c.getSharedPreferences("native_security",0).getBoolean("biometric",true);}
    private void lockSession(){
        authEpoch++;relockRequired=true;unlocked=false;
        if(dashboard!=null)dashboard.hideData("Sessão bloqueada");
        showLocked();setBusy(busy);
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==1700){NativeNotifications.refreshUpdates(this);if(updater!=null)updater.check(false);}
        if(request==1700&&unlocked&&state!=null)worker.execute(()->{
            synchronized(NativeStore.LOCK){try{NativeNotifications.due(this,store.read());}catch(Exception ignored){}}
        });
    }
    @Override protected void onPause(){setPasswordVisible(false);foreground=false;if(unlocked)pausedAt=android.os.SystemClock.elapsedRealtime();handler.removeCallbacks(tick);super.onPause();}
    @Override protected void onDestroy(){unregisterReceiver(screenReceiver);if(biometricSignal!=null)biometricSignal.cancel();handler.removeCallbacksAndMessages(null);NativeBackgroundSync.GATE.remove(this);if(updater!=null)updater.close();super.onDestroy();}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private boolean network(){
        ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
        NetworkCapabilities caps=cm.getNetworkCapabilities(cm.getActiveNetwork());
        return caps!=null&&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }
    private boolean deviceSecure(){return ((KeyguardManager)getSystemService(KEYGUARD_SERVICE)).isDeviceSecure();}
    private android.graphics.drawable.GradientDrawable authShape(int fill,int stroke,int radius){
        android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(1),stroke);return d;
    }
    private void screen(String subtitle){
        dashboard=null;passwordVisible=false;passwordToggle=null;authProgress=null;
        boolean dark=NativeUi.isDark(this);
        fg=Color.parseColor(dark?"#F1F5F9":"#172033");bg=Color.parseColor(dark?"#101827":"#F4F5F7");muted=Color.parseColor(dark?"#B8C3D5":"#526078");
        int card=Color.parseColor(dark?"#1C2738":"#FFFFFF"),border=Color.parseColor(dark?"#334155":"#DFE6EF");
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(bg);scroll.setClipToPadding(false);
        scroll.setOnApplyWindowInsetsListener((v,i)->{
            if(android.os.Build.VERSION.SDK_INT>=30){android.graphics.Insets safe=i.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout()|android.view.WindowInsets.Type.ime());v.setPadding(safe.left,safe.top,safe.right,safe.bottom);}
            else v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;
        });
        FrameLayout center=new FrameLayout(this);center.setPadding(dp(16),dp(24),dp(16),dp(24));scroll.addView(center,new ScrollView.LayoutParams(-1,-2));
        layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);layout.setPadding(dp(24),dp(20),dp(24),dp(22));layout.setBackground(authShape(card,border,18));layout.setElevation(dp(3));
        final LinearLayout authCard=layout;
        center.addView(authCard,new FrameLayout.LayoutParams(-1,-2,android.view.Gravity.CENTER));
        center.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{int target=Math.min(dp(430),Math.max(1,r-l-center.getPaddingLeft()-center.getPaddingRight()));if(authCard.getLayoutParams().width!=target){android.view.ViewGroup.LayoutParams lp=authCard.getLayoutParams();lp.width=target;authCard.setLayoutParams(lp);}});
        TextView theme=label(layout,dark?"Tema claro":"Tema escuro",13,Color.parseColor(dark?"#93C5FD":"#1D4ED8"));theme.setGravity(android.view.Gravity.END);theme.setMinHeight(dp(44));theme.setFocusable(true);
        theme.setOnClickListener(v->{if(busy)return;String typedEmail=email==null?"":email.getText().toString();boolean loginScreen=email!=null;getSharedPreferences("native_appearance",MODE_PRIVATE).edit().putInt("theme",dark?1:2).apply();if(loginScreen){showLogin("Tema alterado. Digite novamente a senha.");email.setText(typedEmail);}else showLocked();});
        NativeLoginMark logo=new NativeLoginMark(this);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(76),dp(76));lp.gravity=android.view.Gravity.CENTER_HORIZONTAL;lp.bottomMargin=dp(12);layout.addView(logo,lp);
        TextView brand=label(layout,"Financeiro PRO",28,Color.parseColor(dark?"#93C5FD":"#1D4ED8"));brand.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);brand.setGravity(android.view.Gravity.CENTER);
        label(layout,subtitle,14,muted).setGravity(android.view.Gravity.CENTER);
        authProgress=new ProgressBar(this);LinearLayout.LayoutParams progressParams=new LinearLayout.LayoutParams(dp(32),dp(32));progressParams.gravity=android.view.Gravity.CENTER_HORIZONTAL;layout.addView(authProgress,progressParams);authProgress.setVisibility(View.GONE);
        status=label(layout,"",14,muted);status.setGravity(android.view.Gravity.CENTER);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        layout.setFocusableInTouchMode(true);setContentView(scroll);layout.requestFocus();scroll.requestApplyInsets();
        action=null;logout=null;email=null;password=null;
    }
    private TextView label(LinearLayout parent,String text,int size,int color){
        TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(color);v.setPadding(0,dp(7),0,dp(7));parent.addView(v,new LinearLayout.LayoutParams(-1,-2));return v;
    }
    private Button button(String text,Runnable run){
        Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setMinHeight(dp(52));b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#1D4ED8")));b.setTextColor(Color.WHITE);b.setOnClickListener(v->run.run());layout.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;
    }
    private EditText field(String hint,int type){
        EditText e=new EditText(this);e.setHint(hint);e.setSingleLine(true);e.setInputType(type);e.setTextColor(fg);e.setHintTextColor(muted);e.setSaveEnabled(false);e.setMinHeight(dp(50));e.setPadding(dp(12),dp(8),dp(12),dp(8));e.setBackground(authShape(bg,Color.parseColor(NativeUi.isDark(this)?"#475569":"#CBD5E1"),10));return e;
    }
    private void setPasswordVisible(boolean visible){
        if(password==null)return;
        passwordVisible=visible;int start=password.getSelectionStart(),end=password.getSelectionEnd();
        password.setTransformationMethod(visible?android.text.method.SingleLineTransformationMethod.getInstance():hiddenPassword);
        int size=password.length();if(start>=0&&end>=0)password.setSelection(Math.min(start,size),Math.min(end,size));
        if(passwordToggle!=null){passwordToggle.setText(visible?"Ocultar":"Mostrar");passwordToggle.setContentDescription(visible?"Ocultar senha":"Mostrar senha");}
    }
    private void showLogin(String message){
        unlocked=false;relockRequired=false;screen("Organize suas finanças, juntos.");status.setText(message);
        label(layout,"E-mail",14,fg);email=field("seu@email.com",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);layout.addView(email,new LinearLayout.LayoutParams(-1,-2));
        label(layout,"Senha",14,fg);LinearLayout passRow=new LinearLayout(this);passRow.setOrientation(LinearLayout.HORIZONTAL);passRow.setGravity(android.view.Gravity.CENTER_VERTICAL);layout.addView(passRow,new LinearLayout.LayoutParams(-1,-2));
        password=field("Sua senha",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);password.setTypeface(android.graphics.Typeface.DEFAULT);passRow.addView(password,new LinearLayout.LayoutParams(0,-2,1));
        passwordToggle=new TextView(this);passwordToggle.setTextColor(Color.parseColor(NativeUi.isDark(this)?"#93C5FD":"#1D4ED8"));passwordToggle.setTextSize(13);passwordToggle.setGravity(android.view.Gravity.CENTER);passwordToggle.setMinHeight(dp(48));passwordToggle.setPadding(dp(10),0,0,0);passwordToggle.setFocusable(true);passRow.addView(passwordToggle,new LinearLayout.LayoutParams(-2,-2));passwordToggle.setOnClickListener(v->{if(!busy)setPasswordVisible(!passwordVisible);});setPasswordVisible(false);
        TextView forgot=label(layout,"Esqueceu a senha?",13,Color.parseColor(NativeUi.isDark(this)?"#93C5FD":"#1D4ED8"));forgot.setGravity(android.view.Gravity.END);forgot.setMinHeight(dp(44));forgot.setOnClickListener(v->recoverPassword());
        email.setAutofillHints(View.AUTOFILL_HINT_EMAIL_ADDRESS);password.setAutofillHints(View.AUTOFILL_HINT_PASSWORD);
        action=button("Entrar",()->login());
        button("Verificar atualizações",()->updater.check(true));
        if(state!=null&&NativeQueue.count(state)>0)button("Descartar fila local e trocar de conta",()->confirmLogout());
        label(layout,"Use sua própria conta. Primeiro acesso requer internet e bloqueio de tela. Cadastro e convites ainda pela web.",12,muted).setGravity(android.view.Gravity.CENTER);
        label(layout,BuildConfig.VERSION_NAME+" • Acesso protegido",12,muted).setGravity(android.view.Gravity.CENTER);
    }
    private void recoverPassword(){
        if(busy||email==null)return;String address=email.getText().toString().trim();if(!android.util.Patterns.EMAIL_ADDRESS.matcher(address).matches()){status.setText("Informe seu e-mail cadastrado.");return;}if(!network()){status.setText("Conecte-se para solicitar a recuperação.");return;}
        setPasswordVisible(false);setBusy(true);status.setText("Solicitando recuperação…");worker.execute(()->{try{api.recover(address);post(()->{setBusy(false);status.setText("Se houver uma conta para este e-mail, você receberá instruções para redefinir a senha.");});}catch(Exception ex){post(()->{setBusy(false);status.setText("Não foi possível solicitar a recuperação. Tente novamente.");});}});
    }
    private void showLocked(){
        unlocked=false;screen("Dados locais protegidos");status.setText("Confirme sua identidade para abrir a última sessão.");
        action=button(biometricEnabled(this)&&android.os.Build.VERSION.SDK_INT>=30?"Desbloquear com biometria ou PIN":"Desbloquear com PIN, padrão ou senha",this::authenticateLocal);
        button("Apagar dados locais e trocar de conta",()->confirmLogout());
        button("Verificar atualizações",()->updater.check(true));
        setBusy(busy);
    }
    private void authenticateLocal(){
        if(busy||authPending)return;
        if(!deviceSecure()){status.setText("Configure PIN, padrão ou senha no Android.");return;}
        if(android.os.Build.VERSION.SDK_INT>=30&&biometricEnabled(this)){
            int allowed=android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG|android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL;
            android.hardware.biometrics.BiometricManager manager=getSystemService(android.hardware.biometrics.BiometricManager.class);
            if(manager!=null&&manager.canAuthenticate(allowed)==android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS){
                try{
                    android.os.CancellationSignal signal=new android.os.CancellationSignal();biometricSignal=signal;authPending=true;
                    new android.hardware.biometrics.BiometricPrompt.Builder(this).setTitle("Financeiro PRO").setSubtitle("Desbloqueie sua sessão protegida").setAllowedAuthenticators(allowed).build()
                        .authenticate(signal,getMainExecutor(),new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback(){
                            @Override public void onAuthenticationSucceeded(android.hardware.biometrics.BiometricPrompt.AuthenticationResult r){if(biometricSignal!=signal)return;biometricSignal=null;authPending=false;openProtectedSession();}
                            @Override public void onAuthenticationError(int code,CharSequence message){if(biometricSignal!=signal)return;biometricSignal=null;authPending=false;if(status!=null)status.setText("Autenticação não concluída. Toque em desbloquear para tentar novamente.");}
                        });return;
                }catch(RuntimeException e){authPending=false;biometricSignal=null;}
            }
        }
        KeyguardManager km=getSystemService(KeyguardManager.class);
        Intent intent=km.createConfirmDeviceCredentialIntent("Financeiro PRO","Confirme sua identidade");
        if(intent!=null){authPending=true;try{startActivityForResult(intent,7);}catch(RuntimeException e){authPending=false;status.setText("Não foi possível abrir a autenticação do Android.");}}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==81){if(dashboard!=null)dashboard.receiptSelected(result==RESULT_OK&&data!=null?data.getData():null);return;}
        if(request!=7||!authPending)return;
        authPending=false;if(result==RESULT_OK)openProtectedSession();
    }
    private void openProtectedSession(){
        if(busy||!deviceSecure())return;
        final long epoch=authEpoch;pausedAt=-1;screenOff=false;
        setBusy(true);worker.execute(()->{
            try{if(!store.exists()){post(()->{state=null;setBusy(false);showLogin("Entre para validar sua sessão.");});return;}JSONObject snapshot=store.read();final JSONObject loaded=NativeBackgroundSync.requiresLogin(this)?NativeBackgroundSync.blocked(snapshot):snapshot;post(()->{state=loaded;setBusy(false);if(epoch!=authEpoch){lockSession();return;}relockRequired=false;screenOff=false;pausedAt=-1;unlocked=true;if(loaded.optBoolean("blocked")){showLogin("Valide novamente a mesma conta para recuperar a fila local.");}else if(network())sync();else showDashboard("Sem internet • última sincronização");});}
            catch(Exception e){post(()->{setBusy(false);if(status!=null)status.setText("Não foi possível abrir os dados protegidos. Apague os dados locais e entre novamente.");});}
        });
    }
    private void login(){
        if(busy)return;
        if(!deviceSecure()){status.setText("Configure um PIN, padrão ou senha de bloqueio no Android antes de entrar.");return;}
        if(!network()){status.setText("Conecte-se à internet para o primeiro login.");return;}
        String user=email.getText().toString().trim(),pass=password.getText().toString();
        if(user.isEmpty()||pass.isEmpty()){status.setText("Informe e-mail e senha.");return;}
        setPasswordVisible(false);password.setText("");setBusy(true);status.setText("Autenticando…");
        JSONObject retained=state;final long loginEpoch=authEpoch;
        worker.execute(()->{
            try{JSONObject s=api.login(user,pass);
                if(NativeQueue.count(retained)>0){
                    if(!NativeIdentity.sameId(s.optString("user"),retained.optString("user")))throw new NativeApi.MembershipFailure();
                    s.put("group",retained.getString("group")).put("outbox",NativeQueue.items(retained));
                }
                api.synchronize(s,store);NativeBackgroundSync.clearLoginFlag(this);post(()->{state=s;if(loginEpoch!=authEpoch||!foreground||!deviceSecure()){setBusy(false);lockSession();return;}relockRequired=false;unlocked=true;connected=true;syncFailures=0;lastAttempt=android.os.SystemClock.elapsedRealtime();setBusy(false);showDashboard("Sincronizado");});}
            catch(Exception e){
                if(NativeQueue.count(retained)==0)try{store.clear();}catch(Exception ignored){}
                post(()->{setBusy(false);if(status==null||loginEpoch!=authEpoch)return;status.setText(NativeQueue.count(retained)>0?"Fila protegida. Entre com a mesma conta e família para recuperar os lançamentos.":e instanceof NativeApi.MembershipFailure?"Nenhuma família vinculada. Configure a conta na versão web.":"Não foi possível entrar. Confira sua conta, conexão e tente novamente.");});
            }
        });
    }
    private void sync(){
        if(!foreground||busy||!unlocked||state==null)return;
        if(!deviceSecure()){confirmLogout();return;}
        if(!network()){showDashboard("Sem internet • última sincronização");return;}
        lastAttempt=android.os.SystemClock.elapsedRealtime();setBusy(true);if(dashboard!=null)dashboard.setStatus("Sincronizando…");else if(status!=null)status.setText("Sincronizando…");
        JSONObject current=state;
        String requestedMonth=dashboard==null?null:dashboard.requestedCalendarMonth();
        boolean intelligenceRequested=dashboard!=null&&dashboard.intelligenceRequested();
        int recurringPage=dashboard==null?-1:dashboard.requestedRecurringPage();
        JSONObject historyRequest=dashboard==null?null:dashboard.requestedHistory();
        int inboxPage=dashboard==null?0:dashboard.requestedInboxPage();
        JSONObject adminRequest=dashboard==null?null:dashboard.requestedAdmin();
        worker.execute(()->{
            try{
                // Mutate a private copy, never the UI's current snapshot.
                JSONObject next=new JSONObject(current.toString());api.synchronize(next,store,requestedMonth,intelligenceRequested,recurringPage,historyRequest,inboxPage,adminRequest);
                post(()->{state=next;connected=true;syncFailures=0;lastAttempt=android.os.SystemClock.elapsedRealtime();setBusy(false);showDashboard("Sincronizado");});
            }catch(Exception e){
                boolean revoked=e instanceof NativeApi.MembershipFailure||(e instanceof NativeApi.HttpFailure&&(((NativeApi.HttpFailure)e).status==401||((NativeApi.HttpFailure)e).status==403));
                if(revoked){
                    if(NativeQueue.count(current)>0){
                        NativeBackgroundSync.revoke(this,store,current);
                        JSONObject blocked=current;try{blocked=NativeBackgroundSync.blocked(current);}catch(Exception ignored){}
                        JSONObject protectedState=blocked;
                        post(()->{state=protectedState;setBusy(false);showLogin("Sessão ou vínculo alterado. Fila local preservada; entre com a mesma conta.");});
                    }else{NativeBackgroundSync.revoke(this,store,current);post(()->{state=null;setBusy(false);showLogin("Sessão ou vínculo alterado. Entre novamente.");});}
                }
                else{
                    // If refresh rotated the token, recover the atomically persisted state.
                    JSONObject saved=current;try{saved=store.read();}catch(Exception ignored){}
                    JSONObject retained=saved;post(()->{state=retained;connected=false;syncFailures=Math.min(10,syncFailures+1);lastAttempt=android.os.SystemClock.elapsedRealtime();setBusy(false);showDashboard("Sem sincronização • nova tentativa automática");});
                }
            }
        });
    }
    private void showDashboard(String message){
        if(relockRequired||!unlocked||(!foreground&&NativeAccessPolicy.relock(pausedAt,android.os.SystemClock.elapsedRealtime(),lockDelay(this),screenOff))){lockSession();return;}
        if(dashboard==null){
            dashboard=new NativeUi(this,this::sync,this::confirmLogout,()->updater.check(true),this::saveDraft,this::saveMutation,this::discardMutation,this::saveWallet,this::saveCard,this::saveInvoice,this::saveGoal,this::saveBudget,this::saveReminderPreferences,this::saveRecurring,this::exportReport,this::markInbox,this::receiptOperation,this::expensePayment,this::adminOperation);
            action=null;logout=null;email=null;password=null;passwordToggle=null;authProgress=null;status=null;
        }
        if(!deviceSecure()){dashboard.hideData("Bloqueio de tela removido. Encerre a sessão e configure um PIN.");return;}
        dashboard.update(state,NativeQueue.count(state)>0&&message.equals("Sincronizado")?"Há lançamentos aguardando envio":message,busy);
        updater.check(false);
    }
    private void saveDraft(NativeDraft draft,java.util.function.Consumer<String> result){
        if(busy||!unlocked||!deviceSecure()||!NativeApi.offlineAllowed(state,System.currentTimeMillis())){result.accept("Aguarde a sincronização ou valide a sessão online.");return;}
        if(NativeQueue.count(state)>=NativeQueue.MAX){result.accept("Fila cheia. Sincronize antes de cadastrar mais.");return;}
        JSONObject current=state;setBusy(true);
        worker.execute(()->{
            try{
                JSONObject next=new JSONObject(current.toString());
                NativeQueue.enqueue(next,draft);
                store.write(next);
                post(()->{state=next;setBusy(false);result.accept(null);showDashboard("Lançamento salvo no dispositivo");if(network())sync();});
            }catch(Exception e){post(()->{setBusy(false);result.accept("Não foi possível gravar no armazenamento protegido. Nenhum lançamento foi enviado.");});}
        });
    }
    private void adminOperation(JSONObject payload,java.util.function.Consumer<String> result){
        if(state==null||!NativeAdminPolicy.admin(state.optString("role"))){result.accept("Acesso exclusivo de administrador.");return;}
        privateOperation(next->{api.adminOperation(next,store,payload);return null;},result,true);
    }
    private void markInbox(String id,int page,java.util.function.Consumer<String> result){
        privateOperation((next)->{api.markInbox(next,store,id,page);return null;},result,false);
    }
    private void receiptOperation(String id,long revision,android.net.Uri uri,boolean view,java.util.function.Consumer<String> result){
        privateOperation(next->{
            if(view)return api.downloadReceipt(this,next,store,id);
            if(uri==null||!"content".equals(uri.getScheme()))throw new IllegalArgumentException("Selecione um arquivo.");
            String mime=getContentResolver().getType(uri);
            byte[] bytes;try(java.io.InputStream in=getContentResolver().openInputStream(uri);java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
                if(in==null)throw new IllegalArgumentException("Arquivo indisponível.");
                byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>10*1024*1024)throw new IllegalArgumentException("Comprovante de até 10 MB.");out.write(buf,0,n);}bytes=out.toByteArray();
            }
            api.changeReceipt(next,store,id,revision,mime,bytes);return null;
        },result,!view);
    }
    private void expensePayment(String id,long revision,android.net.Uri uri,java.math.BigDecimal amount,boolean changed,java.util.function.Consumer<String> result){
        privateOperation(next->{
            if(uri==null||!"content".equals(uri.getScheme()))throw new IllegalArgumentException("Selecione um arquivo.");
            String mime=getContentResolver().getType(uri);
            byte[] bytes;try(java.io.InputStream in=getContentResolver().openInputStream(uri);java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
                if(in==null)throw new IllegalArgumentException("Arquivo indisponível.");
                byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>10*1024*1024)throw new IllegalArgumentException("Comprovante de até 10 MB.");out.write(buf,0,n);}bytes=out.toByteArray();
            }
            api.payExpense(next,store,id,revision,mime,bytes,amount,changed);return null;
        },result,true);
    }
    interface PrivateOperation {java.io.File run(JSONObject next)throws Exception;}
    private void privateOperation(PrivateOperation operation,java.util.function.Consumer<String> result,boolean refresh){
        if(!foreground||busy||!unlocked||relockRequired||!deviceSecure()||!NativeApi.offlineAllowed(state,System.currentTimeMillis())||!network()){result.accept("Conecte-se e valide a sessão.");return;}
        JSONObject current=state;long epoch=authEpoch;setBusy(true);
        worker.execute(()->{
            java.io.File output=null;String error=null;boolean denied=false;
            try{output=operation.run(new JSONObject(current.toString()));}
            catch(Exception ex){denied=ex instanceof NativeApi.MembershipFailure||(ex instanceof NativeApi.HttpFailure&&((NativeApi.HttpFailure)ex).status==401);if(denied){NativeBackgroundSync.revoke(this,store,current);error="Sessão ou vínculo alterado.";}
                else error=ex instanceof IllegalArgumentException?ex.getMessage():"Operação não confirmada. Atualize a consulta antes de tentar novamente.";}
            JSONObject recovered=null;try{if(store.exists())recovered=store.read();}catch(Exception ignored){}
            final JSONObject latest=recovered;final java.io.File file=output;final String msg=error;final boolean revoked=denied;
            handler.post(()->{
                if(isFinishing()||isDestroyed()){if(file!=null)file.delete();return;}
                state=latest;setBusy(false);
                if(revoked||latest==null){if(file!=null)file.delete();if(dashboard!=null)dashboard.hideData("Sessão precisa de validação");showLogin("Entre novamente para validar a conta.");return;}
                if(!NativeReleasePolicy.reveal(foreground,unlocked,relockRequired,deviceSecure(),epoch,authEpoch)||!NativeApi.offlineAllowed(latest,System.currentTimeMillis())){if(file!=null)file.delete();result.accept("Operação interrompida para proteger a sessão. Consulte novamente.");return;}
                if(msg!=null){result.accept(msg);return;}
                if(file!=null){
                    try{
                        android.net.Uri content=androidx.core.content.FileProvider.getUriForFile(this,BuildConfig.APPLICATION_ID+".updates",file);
                        Intent open=new Intent(Intent.ACTION_VIEW).setDataAndType(content,NativeReceiptPolicy.mime(file.getName())).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        open.setClipData(android.content.ClipData.newRawUri("Comprovante privado",content));
                        startActivity(Intent.createChooser(open,"Abrir comprovante"));result.accept(null);
                    }catch(RuntimeException ex){file.delete();result.accept("Nenhum visualizador compatível disponível.");}
                    return;
                }
                result.accept(null);showDashboard("Operação confirmada");if(refresh&&network())sync();
            });
        });
    }
    private void exportReport(NativeReport.Criteria criteria,java.util.function.Consumer<String> result){
        if(!foreground||busy||!unlocked||relockRequired||!deviceSecure()||!NativeApi.offlineAllowed(state,System.currentTimeMillis())||!network()){
            result.accept("Conecte-se e valide a sessão para gerar o relatório.");return;
        }
        JSONObject current=state;long epoch=authEpoch;setBusy(true);
        worker.execute(()->{
            java.io.File output=null;String error=null;boolean revoked=false;
            try{JSONObject next=new JSONObject(current.toString());NativeReport report=api.report(next,store,criteria);output=NativeReportExport.create(this,report,criteria);}
            catch(Exception ex){
                revoked=NativeBackgroundSync.revoked(ex);
                if(revoked){NativeBackgroundSync.revoke(this,store,current);error="Sessão ou vínculo alterado.";}
                else if(ex instanceof IllegalArgumentException)error=ex.getMessage();
                else error="Não foi possível consultar todos os dados ou gerar o arquivo. Tente novamente.";
            }
            JSONObject recovered=null;try{if(store.exists())recovered=store.read();}catch(Exception ignored){}
            final JSONObject latest=recovered;final String msg=error;final boolean denied=revoked;final java.io.File file=output;
            handler.post(()->{
                if(isFinishing()||isDestroyed()){if(file!=null)file.delete();return;}
                state=latest;setBusy(false);
                if(denied||latest==null){if(file!=null)file.delete();if(dashboard!=null)dashboard.hideData("Sessão precisa de validação");showLogin("Entre novamente para validar a conta.");return;}
                if(!NativeReleasePolicy.reveal(foreground,unlocked,relockRequired,deviceSecure(),epoch,authEpoch)||!NativeApi.offlineAllowed(latest,System.currentTimeMillis())){if(file!=null)file.delete();result.accept("Exportação cancelada para proteger a sessão.");return;}
                if(msg!=null||file==null){result.accept(msg==null?"Relatório indisponível.":msg);return;}
                try{
                    android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(this,BuildConfig.APPLICATION_ID+".updates",file);
                    Intent share=new Intent(Intent.ACTION_SEND).setType("pdf".equals(criteria.format)?"application/pdf":"text/csv").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    share.setClipData(android.content.ClipData.newRawUri("Relatório Financeiro PRO",uri));
                    startActivity(Intent.createChooser(share,"Compartilhar ou salvar relatório"));
                    result.accept(null);
                }catch(RuntimeException ex){file.delete();result.accept("Nenhum aplicativo disponível para receber o relatório.");}
            });
        });
    }
    private void saveRecurring(JSONObject payload,java.util.function.Consumer<String> result){
        if(busy||!unlocked||!deviceSecure()||!NativeApi.offlineAllowed(state,System.currentTimeMillis())||!network()){
            result.accept("Conecte-se e valide a sessão para gerenciar recorrências.");return;
        }
        if(!NativeRecurringPolicy.manages(state.optString("role"))){result.accept("Somente administradores podem gerenciar recorrências.");return;}
        JSONObject current=state;setBusy(true);
        worker.execute(()->{
            String error=null;boolean revoked=false;
            try{JSONObject next=new JSONObject(current.toString());api.recurringOperation(next,store,payload);}
            catch(Exception ex){
                revoked=NativeBackgroundSync.revoked(ex);
                if(revoked){NativeBackgroundSync.revoke(this,store,current);error="Sessão ou vínculo alterado.";}
                else if(ex instanceof IllegalArgumentException)error=ex.getMessage();
                else if(ex instanceof NativeApi.HttpFailure&&((NativeApi.HttpFailure)ex).status==404)error="Recorrências indisponíveis. Confira a migração 021 existente.";
                else error="Operação não confirmada. Consulte a lista antes de cadastrar novamente. Se repetir este formulário sem mudanças, o identificador da série será mantido.";
            }
            JSONObject recovered=null;try{if(store.exists())recovered=store.read();}catch(Exception ignored){}
            final JSONObject latest=recovered;final String msg=error;final boolean denied=revoked;
            post(()->{
                state=latest;setBusy(false);
                if(denied||latest==null){if(dashboard!=null)dashboard.hideData("Sessão precisa de validação");showLogin("Entre novamente para validar a conta.");return;}
                if(!unlocked||relockRequired)return;
                result.accept(msg);
                if(msg==null){showDashboard("Recorrência confirmada");if(network())sync();}
            });
        });
    }
    private void saveReminderPreferences(JSONObject payload,java.util.function.Consumer<String> result){
        if(busy||!unlocked||!deviceSecure()||!NativeApi.offlineAllowed(state,System.currentTimeMillis())||!network()){
            result.accept("Conecte-se à internet e valide a sessão para alterar as preferências compartilhadas.");return;
        }
        JSONObject current=state;setBusy(true);
        worker.execute(()->{
            String error=null;
            try{
                JSONObject next=new JSONObject(current.toString());
                if(!api.saveReminderPreferences(next,store,payload))error="As preferências foram alteradas em outro dispositivo. Confira os valores atualizados antes de salvar novamente.";
            }catch(NativeApi.HttpFailure ex){error=ex.status==404?"Instale a migração 040 no Supabase.":"Não foi possível confirmar as preferências. Sincronize antes de repetir.";}
            catch(Exception ex){error="Não foi possível confirmar as preferências. Sincronize antes de repetir.";}
            JSONObject recovered=current;try{recovered=store.read();}catch(Exception ignored){}
            final JSONObject latest=recovered;final String msg=error;
            post(()->{state=latest;setBusy(false);result.accept(msg);if(unlocked){showDashboard(msg==null?"Preferências salvas":"Confira as preferências");if(network())sync();}});
        });
    }
    private void saveBudget(JSONObject payload,java.util.function.Consumer<String> result){
        if(busy||!unlocked||!deviceSecure()||!NativeApi.offlineAllowed(state,System.currentTimeMillis())||!network()){
            result.accept("Conecte-se à internet e valide a sessão antes de alterar orçamentos.");return;
        }
        if(!"admin".equals(state.optString("role"))){result.accept("Somente administradores podem gerenciar orçamentos.");return;}
        JSONObject current=state;setBusy(true);
        worker.execute(()->{
            String error=null;boolean confirmed=false;
            try{JSONObject next=new JSONObject(current.toString());
                confirmed=api.budgetOperation(next,store,payload);
                if(!confirmed)error="O orçamento já existe ou foi alterado. Atualize a consulta antes de tentar novamente.";
                next.remove("intelligence");store.write(next);
            }catch(NativeApi.HttpFailure ex){
                error=ex.status==404?"Migração 038 de orçamentos ainda não instalada no Supabase.":ex.status==401||ex.status==403?"Operação não autorizada. Valide novamente sua sessão.":"Não foi possível confirmar a operação. Sincronize antes de repetir.";
            }catch(IllegalArgumentException ex){error=ex.getMessage();}
            catch(Exception ex){error="Não foi possível confirmar a operação. Sincronize antes de repetir.";}
            JSONObject recovered=current;try{recovered=store.read();}catch(Exception ignored){}final JSONObject latest=recovered;
            final boolean saved=confirmed;final String msg=error;
            post(()->{state=latest;setBusy(false);if(saved)result.accept(null);else result.accept(msg==null?"Operação não confirmada.":msg);
                if(unlocked&&network()){if(state!=null)state.remove("intelligence");sync();}
            });
        });
    }
    private void saveGoal(JSONObject payload,java.util.function.Consumer<String> result){changeQueue(next->NativeQueue.goal(next,payload),result,true);}
    private void saveInvoice(String kind,JSONObject payload,android.net.Uri uri,java.util.function.Consumer<String> result){
        changeQueue(next->{
            byte[] bytes=null;String mime=null;
            if("payment".equals(kind)){
                if(uri==null||!"content".equals(uri.getScheme()))throw new IllegalArgumentException("Selecione um comprovante.");
                mime=getContentResolver().getType(uri);
                try(java.io.InputStream in=getContentResolver().openInputStream(uri);java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
                    if(in==null)throw new IllegalArgumentException("Arquivo indisponível.");
                    byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>10*1024*1024)throw new IllegalArgumentException("Comprovante de até 10 MB.");out.write(buf,0,n);}bytes=out.toByteArray();
                }
            }
            NativeQueue.invoice(next,kind,payload,bytes,mime);
        },result,true);
    }
    private void saveCard(JSONObject payload,java.util.function.Consumer<String> result){changeQueue(next->NativeQueue.card(next,payload),result,true);}
    private void saveWallet(String kind,String source,String destination,String amount,String date,String target,java.util.function.Consumer<String> result){
        changeQueue(next->NativeQueue.wallet(next,kind,source,destination,amount,date,target),result,true);
    }
    private void saveMutation(String id,long revision,String action,NativeDraft draft,java.util.function.Consumer<String> result){
        changeQueue(next->NativeQueue.mutate(next,id,revision,action,draft),result,true);
    }
    private void discardMutation(String operation,java.util.function.Consumer<String> result){
        changeQueue(next->NativeQueue.discardResolved(next,operation),result,false);
    }
    interface QueueChange {void apply(JSONObject next) throws Exception;}
    private void changeQueue(QueueChange change,java.util.function.Consumer<String> result,boolean send){
        if(busy||!unlocked||!deviceSecure()||!NativeApi.offlineAllowed(state,System.currentTimeMillis())){result.accept("Aguarde a sincronização ou valide a sessão online.");return;}
        JSONObject current=state;setBusy(true);
        worker.execute(()->{
            try{JSONObject next=new JSONObject(current.toString());change.apply(next);store.write(next);
                post(()->{state=next;setBusy(false);result.accept(null);showDashboard(send?"Alteração salva no dispositivo":"Operação descartada");if(send&&network())sync();});
            }catch(IllegalArgumentException e){post(()->{setBusy(false);result.accept(e.getMessage());});}
            catch(Exception e){post(()->{setBusy(false);result.accept("Não foi possível gravar a fila protegida.");});}
        });
    }
    @Override public void onBackPressed(){
        if(dashboard!=null&&dashboard.goHome())return;
        super.onBackPressed();
    }
    private void confirmLogout(){
        if(busy)return;
        new AlertDialog.Builder(this).setTitle("Sair do aplicativo?").setMessage("A cópia local será apagada, inclusive todos os lançamentos que ainda aguardam sincronização. Os dados do servidor não serão excluídos. Sincronize antes de sair se desejar preservá-los.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Sair",(d,w)->{
                JSONObject previous=state;setBusy(true);
                worker.execute(()->{
                    JSONObject logoutState=previous;try{if(store.exists())logoutState=store.read();}catch(Exception ignored){}
                    try{store.clear();}catch(Exception e){post(()->{setBusy(false);if(dashboard!=null)dashboard.setStatus("Não foi possível apagar a cópia local. Tente novamente.");else if(status!=null)status.setText("Não foi possível apagar a cópia local. Tente novamente.");});return;}
                    if(logoutState!=null&&network())try{api.logout(logoutState);}catch(Exception ignored){}
                    post(()->{state=null;unlocked=false;setBusy(false);showLogin("Sessão local encerrada.");});
                });
            }).show();
    }
    private void setBusy(boolean value){busy=value;NativeBackgroundSync.GATE.busy(this,value);if(!value&&!foreground)NativeBackgroundSync.requestPending(this,state);if(authProgress!=null)authProgress.setVisibility(value?View.VISIBLE:View.GONE);if(email!=null)email.setEnabled(!value);if(password!=null)password.setEnabled(!value);if(passwordToggle!=null)passwordToggle.setEnabled(!value);if(dashboard!=null)dashboard.setBusy(value);if(action!=null)action.setEnabled(!value);if(logout!=null)logout.setEnabled(!value);}
    private void post(Runnable r){handler.post(()->{if(!isFinishing()&&!isDestroyed())r.run();});}
}
