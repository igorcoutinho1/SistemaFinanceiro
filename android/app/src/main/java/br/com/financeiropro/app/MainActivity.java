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

/** Native read-only pilot. All server access is serialized; no financial writes. */
public final class MainActivity extends Activity {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final NativeApi api=new NativeApi();
    private NativeStore store;
    private JSONObject state;
    private boolean unlocked,busy,foreground,onlineLast,connected;
    private long lastAttempt;
    private LinearLayout layout, content;
    private TextView status;
    private Button action,logout;
    private EditText email,password;
    private int fg,bg,muted;
    private NativeUi dashboard;
    private NativeUpdater updater;
    private final Runnable tick=new Runnable(){public void run(){
        if(!foreground)return;
        boolean now=network();
        if(unlocked&&state!=null){
            if(!deviceSecure()){if(dashboard!=null)dashboard.hideData("Bloqueio de tela removido. Encerre a sessão e configure um PIN.");handler.postDelayed(this,5000);return;}
            if(!NativeApi.offlineAllowed(state,System.currentTimeMillis())&&dashboard!=null)dashboard.hideData("Acesso offline expirado. Conecte-se para validar sua família.");
        }
        if(unlocked&&state!=null&&!busy){
            if(!NativeApi.offlineAllowed(state,System.currentTimeMillis())&&!now)showDashboard("Acesso offline expirado. Conecte-se para validar sua família.");
            else if(now&&(!onlineLast||System.currentTimeMillis()-lastAttempt>=60000))sync();
            else if(!now&&onlineLast)showDashboard("Sem internet • dados da última sincronização");
        }
        onlineLast=now;
        handler.postDelayed(this,5000);
    }};
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        store=new NativeStore(this);
        updater=new NativeUpdater(this,this::network,()->foreground&&!busy);
        if(store.exists())showLocked();else showLogin("");
    }
    @Override protected void onResume(){super.onResume();foreground=true;handler.removeCallbacks(tick);handler.post(tick);if(updater!=null)updater.onResume();}
    @Override protected void onPause(){foreground=false;handler.removeCallbacks(tick);super.onPause();}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);worker.shutdown();if(updater!=null)updater.close();super.onDestroy();}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private boolean network(){
        ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
        NetworkCapabilities caps=cm.getNetworkCapabilities(cm.getActiveNetwork());
        return caps!=null&&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }
    private boolean deviceSecure(){return ((KeyguardManager)getSystemService(KEYGUARD_SERVICE)).isDeviceSecure();}
    private void screen(String subtitle){
        dashboard=null;
        boolean dark=NativeUi.isDark(this);
        fg=Color.parseColor(dark?"#F1F5F9":"#172033");bg=Color.parseColor(dark?"#101827":"#F4F5F7");muted=Color.parseColor(dark?"#B8C3D5":"#526078");
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(bg);
        scroll.setOnApplyWindowInsetsListener((v,insets)->{v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;});
        layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);layout.setPadding(dp(20),dp(24),dp(20),dp(24));
        scroll.addView(layout,new ScrollView.LayoutParams(-1,-2));setContentView(scroll);scroll.requestApplyInsets();
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.ic_financeiro);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(64),dp(64));lp.bottomMargin=dp(12);layout.addView(logo,lp);
        TextView brand=label(layout,"Financeiro PRO",28,fg);brand.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);
        label(layout,subtitle,15,muted);
        status=label(layout,"",14,muted);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        action=null;logout=null;email=null;password=null;
    }
    private TextView label(LinearLayout parent,String text,int size,int color){
        TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(color);v.setPadding(0,dp(7),0,dp(7));parent.addView(v,new LinearLayout.LayoutParams(-1,-2));return v;
    }
    private Button button(String text,Runnable run){
        Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setMinHeight(dp(52));b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#1D4ED8")));b.setTextColor(Color.WHITE);b.setOnClickListener(v->run.run());layout.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;
    }
    private EditText field(String hint,int type){
        EditText e=new EditText(this);e.setHint(hint);e.setInputType(type);e.setSingleLine(true);e.setTextColor(fg);e.setHintTextColor(muted);e.setSaveEnabled(false);layout.addView(e,new LinearLayout.LayoutParams(-1,-2));return e;
    }
    private void showLogin(String message){
        unlocked=false;screen("Sua vida financeira, em um só lugar • "+BuildConfig.VERSION_NAME);status.setText(message);
        email=field("E-mail",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        password=field("Senha",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        email.setAutofillHints(View.AUTOFILL_HINT_EMAIL_ADDRESS);password.setAutofillHints(View.AUTOFILL_HINT_PASSWORD);
        action=button("Entrar",()->login());
        button("Verificar atualizações",()->updater.check(true));
        label(layout,"Primeiro acesso exige internet e bloqueio de tela configurado. Use sua conta existente.",14,muted);
    }
    private void showLocked(){
        screen("Dados locais protegidos");status.setText("Confirme o bloqueio de tela para abrir sua última sessão.");
        action=button("Desbloquear",()->{
            KeyguardManager km=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
            if(!km.isDeviceSecure()){status.setText("Configure PIN, padrão ou senha no Android.");return;}
            Intent intent=km.createConfirmDeviceCredentialIntent("Financeiro PRO","Confirme sua identidade");
            if(intent!=null)startActivityForResult(intent,7);
        });
        button("Apagar dados locais e trocar de conta",()->confirmLogout());
        button("Verificar atualizações",()->updater.check(true));
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=7||result!=RESULT_OK||busy)return;
        setBusy(true);worker.execute(()->{
            try{JSONObject loaded=store.read();post(()->{state=loaded;unlocked=true;setBusy(false);if(network())sync();else showDashboard("Sem internet • última sincronização");});}
            catch(Exception e){post(()->{setBusy(false);status.setText("Não foi possível abrir os dados protegidos. Apague os dados locais e entre novamente.");});}
        });
    }
    private void login(){
        if(busy)return;
        if(!deviceSecure()){status.setText("Configure um PIN, padrão ou senha de bloqueio no Android antes de entrar.");return;}
        if(!network()){status.setText("Conecte-se à internet para o primeiro login.");return;}
        String user=email.getText().toString().trim(),pass=password.getText().toString();
        if(user.isEmpty()||pass.isEmpty()){status.setText("Informe e-mail e senha.");return;}
        password.setText("");setBusy(true);status.setText("Autenticando…");
        worker.execute(()->{
            try{JSONObject s=api.login(user,pass);api.synchronize(s,store);post(()->{state=s;unlocked=true;connected=true;lastAttempt=System.currentTimeMillis();setBusy(false);showDashboard("Sincronizado");});}
            catch(Exception e){try{store.clear();}catch(Exception ignored){}post(()->{setBusy(false);status.setText(e instanceof NativeApi.MembershipFailure?"Nenhuma família vinculada. Configure a conta na versão web.":"Não foi possível entrar. Confira sua conta, conexão e tente novamente.");});}
        });
    }
    private void sync(){
        if(busy||!unlocked||state==null)return;
        if(!deviceSecure()){confirmLogout();return;}
        if(!network()){showDashboard("Sem internet • última sincronização");return;}
        lastAttempt=System.currentTimeMillis();setBusy(true);if(dashboard!=null)dashboard.setStatus("Sincronizando…");else if(status!=null)status.setText("Sincronizando…");
        JSONObject current=state;
        worker.execute(()->{
            try{
                // Mutate a private copy, never the UI's current snapshot.
                JSONObject next=new JSONObject(current.toString());api.synchronize(next,store);
                post(()->{state=next;connected=true;setBusy(false);showDashboard("Sincronizado");});
            }catch(Exception e){
                boolean revoked=e instanceof NativeApi.MembershipFailure||(e instanceof NativeApi.HttpFailure&&(((NativeApi.HttpFailure)e).status==401||((NativeApi.HttpFailure)e).status==403));
                if(revoked){try{store.clear();}catch(Exception ignored){}post(()->{state=null;setBusy(false);showLogin("Sessão ou vínculo alterado. Entre novamente.");});}
                else{
                    // If refresh rotated the token, recover the atomically persisted state.
                    JSONObject saved=current;try{saved=store.read();}catch(Exception ignored){}
                    JSONObject retained=saved;post(()->{state=retained;connected=false;setBusy(false);showDashboard("Sem sincronização • tente novamente quando houver conexão");});
                }
            }
        });
    }
    private void showDashboard(String message){
        if(dashboard==null){
            dashboard=new NativeUi(this,this::sync,this::confirmLogout,()->updater.check(true));
            action=null;logout=null;email=null;password=null;status=null;
        }
        dashboard.update(state,message,busy);
        updater.check(false);
    }
    @Override public void onBackPressed(){
        if(dashboard!=null&&dashboard.goHome())return;
        super.onBackPressed();
    }
    private void confirmLogout(){
        if(busy)return;
        new AlertDialog.Builder(this).setTitle("Sair do aplicativo?").setMessage("A cópia local será apagada. Os dados do servidor não serão excluídos.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Sair",(d,w)->{
                JSONObject previous=state;setBusy(true);
                worker.execute(()->{
                    try{store.clear();}catch(Exception e){post(()->{setBusy(false);if(dashboard!=null)dashboard.setStatus("Não foi possível apagar a cópia local. Tente novamente.");else if(status!=null)status.setText("Não foi possível apagar a cópia local. Tente novamente.");});return;}
                    if(previous!=null&&network())try{api.logout(previous);}catch(Exception ignored){}
                    post(()->{state=null;unlocked=false;setBusy(false);showLogin("Sessão local encerrada.");});
                });
            }).show();
    }
    private void setBusy(boolean value){busy=value;if(dashboard!=null)dashboard.setBusy(value);if(action!=null)action.setEnabled(!value);if(logout!=null)logout.setEnabled(!value);}
    private void post(Runnable r){handler.post(()->{if(!isFinishing()&&!isDestroyed())r.run();});}
}
