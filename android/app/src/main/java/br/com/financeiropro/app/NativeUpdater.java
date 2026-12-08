package br.com.financeiropro.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import org.json.*;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import javax.net.ssl.HttpsURLConnection;

/** Public release channel only. No financial data, access tokens or installation secrets. */
final class NativeUpdater {
    private static final String REPO="igorcoutinho1/SistemaFinanceiro";
    private static final String CHANNEL="https://raw.githubusercontent.com/"+REPO+"/android-update-channel/android-beta.json";
    private static final String STABLE_CHANNEL="https://raw.githubusercontent.com/"+REPO+"/android-update-channel/android-stable.json";
    private static final String API="https://api.github.com/repos/"+REPO+"/releases?per_page=100";
    private static final String DOWNLOAD="https://github.com/"+REPO+"/releases/download/";
    private static final long MAX_APK=100L*1024*1024;
    private static final java.util.concurrent.locks.ReentrantLock CHECK_LOCK=new java.util.concurrent.locks.ReentrantLock();
    private static final Object APK_LOCK=new Object();
    private static final class ChannelHttpFailure extends IOException {
        final int status;final long retryAt;
        ChannelHttpFailure(int status,long retryAt){super("HTTP "+status);this.status=status;this.retryAt=retryAt;}
    }
    private final Activity a;
    private final BooleanSupplier network,canShow;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private boolean working,automaticRunning,closed,awaitingPermission;
    private AlertDialog dialog;
    private File ready;
    private Release readyRelease;
    private static final class Release {
        final int code;final String name,hash;final long size;
        Release(int code,String name,String hash,long size){this.code=code;this.name=name;this.hash=hash;this.size=size;}
        String url(){return DOWNLOAD+"android-beta-"+code+"/Financeiro-PRO-android-"+code+".apk";}
    }
    NativeUpdater(Activity a,BooleanSupplier network,BooleanSupplier canShow){this.a=a;this.network=network;this.canShow=canShow;}
    void close(){closed=true;worker.shutdownNow();if(dialog!=null)dialog.dismiss();}
    private boolean alive(){return !closed&&!a.isFinishing()&&!a.isDestroyed();}
    private void post(Runnable r){a.runOnUiThread(()->{if(alive())r.run();});}
    private boolean showing(){return dialog!=null&&dialog.isShowing();}
    private void message(String title,String text){if(!alive()||!canShow.getAsBoolean())return;dialog=new AlertDialog.Builder(a).setTitle(title).setMessage(text).setPositiveButton("OK",null).show();}
    private void channelUnavailable(String text){
        if(!alive()||!canShow.getAsBoolean())return;
        dialog=new AlertDialog.Builder(a).setTitle("Atualização indisponível").setMessage(text)
            .setNegativeButton("Fechar",null).setPositiveButton("Releases oficiais",(d,w)->{
                try{a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/"+REPO+"/releases")));}catch(RuntimeException ignored){}
            }).show();
    }
    void check(boolean manual){
        if(!alive()||working||(manual&&(showing()||!canShow.getAsBoolean())))return;
        if(!network.getAsBoolean()){if(manual)message("Sem internet","Conecte-se para verificar atualizações.");return;}
        if(!manual){
            if(!NativeNotifications.wantsUpdates(a)&&!autoWifi(a))return;
            if(automaticRunning||!automaticDue(a,"Primeiro plano"))return;
            automaticRunning=true;
            worker.execute(()->{try{checkAutomatically(a.getApplicationContext(),"Primeiro plano");}catch(Exception ignored){}finally{post(()->automaticRunning=false);}});
            return;
        }
        working=true;
        if(manual)dialog=new AlertDialog.Builder(a).setTitle("Verificando atualizações").setMessage("Consultando o canal oficial do Financeiro PRO…").setCancelable(false).show();
        worker.execute(()->{
            try{
                Release r=manualLookup(a);
                try{if(r!=null)NativeNotifications.update(a,r.code,r.name,false);else NativeNotifications.cancelUpdate(a);}catch(RuntimeException ignored){}
                post(()->{working=false;if(showing())dialog.dismiss();if(!canShow.getAsBoolean())return;
                    if(r==null){if(manual)message("Aplicativo atualizado","Nenhuma versão mais recente está disponível no canal oficial.");return;}
                    dialog=new AlertDialog.Builder(a).setTitle("Atualização disponível").setMessage("Versão "+r.name+"\nTamanho: "+String.format(Locale.US,"%.1f MB",r.size/1048576.0)+"\n\nO APK será verificado antes da instalação. Seus dados locais são preservados quando a assinatura é compatível.")
                        .setNegativeButton("Depois",null).setPositiveButton("Baixar", (d,w)->download(r)).show();
                });
            }catch(Exception e){post(()->{working=false;if(showing())dialog.dismiss();if(manual)channelUnavailable(explain(e));});}
        });
    }
    static boolean autoWifi(Context c){
        return c.getSharedPreferences("native_updates",0).getBoolean("auto_wifi",false);
    }
    private static boolean wifi(Context c){
        ConnectivityManager cm=c.getSystemService(ConnectivityManager.class);
        NetworkCapabilities n=cm.getNetworkCapabilities(cm.getActiveNetwork());
        return n!=null&&n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&n.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)&&n.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
    }
    private static android.content.SharedPreferences updatePrefs(Context c){return c.getSharedPreferences("native_updates",0);}
    private static String automaticKey(String source){return "Segundo plano".equals(source)?"background":"foreground";}
    private static boolean automaticDue(Context c,String source){
        android.content.SharedPreferences p=updatePrefs(c);
        String key=automaticKey(source);
        return NativeUpdatePolicy.automaticDue(System.currentTimeMillis(),p.getLong(key+"_time",0),p.getBoolean(key+"_failed",false),"Primeiro plano".equals(source));
    }
    static void requestRecheck(Context c){updatePrefs(c).edit().remove("foreground_time").remove("background_time").remove("channel_cache_time").apply();}
    private static void recordAutomatic(Context c,String source,boolean failed){
        String key=automaticKey(source);
        updatePrefs(c).edit().putLong(key+"_time",System.currentTimeMillis()).putBoolean(key+"_failed",failed).putString(key+"_status",updatePrefs(c).getString("diagnostic_status","")).apply();
    }
    private static void record(Context c,String status,boolean failed){
        updatePrefs(c).edit().putLong("diagnostic_time",System.currentTimeMillis()).putString("diagnostic_status",status).putBoolean("diagnostic_failed",failed).apply();
    }
    private static Release lookup(Context c) throws Exception {
        try{Release r=latest(c);record(c,r==null?"Nenhuma versão mais recente encontrada":"Versão disponível: "+r.name,false);return r;}
        catch(Exception e){if(!Thread.currentThread().isInterrupted())record(c,explain(e),true);throw e;}
    }
    private static Release manualLookup(Context c) throws Exception {
        CHECK_LOCK.lockInterruptibly();
        try{updatePrefs(c).edit().putString("diagnostic_source","Manual").apply();return lookup(c);}finally{CHECK_LOCK.unlock();}
    }
    static boolean checkInBackground(Context c) throws Exception {return checkAutomatically(c,"Segundo plano");}
    private static boolean checkAutomatically(Context c,String source) throws Exception {
        if(!NativeNotifications.wantsUpdates(c)&&!autoWifi(c))return false;
        CHECK_LOCK.lockInterruptibly();
        try{
            if(!automaticDue(c,source)||Thread.currentThread().isInterrupted())return false;
            updatePrefs(c).edit().putString("diagnostic_source",source).apply();
            try{
                Release r=lookup(c);
                if(Thread.currentThread().isInterrupted())return false;
                if(r==null)NativeNotifications.cancelUpdate(c);
                else{
                    try{NativeNotifications.update(c,r.code,r.name,false);}catch(RuntimeException ignored){}
                    if(autoWifi(c)&&wifi(c)){
                        try{obtain(c,r,true);NativeNotifications.update(c,r.code,r.name,true);}
                        catch(Exception e){if(!Thread.currentThread().isInterrupted())record(c,"Versão "+r.name+" encontrada; download automático pendente",true);throw e;}
                    }
                }
                recordAutomatic(c,source,false);return true;
            }catch(Exception e){if(!Thread.currentThread().isInterrupted())recordAutomatic(c,source,true);throw e;}
        }finally{CHECK_LOCK.unlock();}
    }
    static String diagnostics(Context c){
        android.content.SharedPreferences p=updatePrefs(c);
        long time=p.getLong("diagnostic_time",0);
        String date=time<=0?"Ainda não registrada":java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT,new Locale("pt","BR")).format(new Date(time));
        return "Última consulta: "+date+"\nOrigem: "+p.getString("diagnostic_source","Não registrada")+"\nResultado: "+p.getString("diagnostic_status","Sem consulta registrada")+"\nÚltima consulta em segundo plano: "+diagnosticDate(p.getLong("background_time",0))+"\nResultado em segundo plano: "+p.getString("background_status","Ainda não registrada")+"\n"+NativeNotifications.updateDiagnostics(c);
    }
    private static String diagnosticDate(long time){return time<=0?"Ainda não registrada":java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT,new Locale("pt","BR")).format(new Date(time));}
    static void cleanupInstalled(Context c){
        synchronized(APK_LOCK){
            android.content.SharedPreferences prefs=c.getSharedPreferences("native_updates",0);
            if(prefs.getInt("cleanup_version",-1)==BuildConfig.VERSION_CODE)return;
            File dir=new File(c.getCacheDir(),"updates");
            File[] files=dir.listFiles();
            boolean ok=true;
            if(files!=null)for(File f:files){
                String n=f.getName();
                if(n.equals("update.apk")||n.equals("update.part")||n.matches("update-[0-9]+[.](apk|part)")){
                    int version=-1;
                    if(n.startsWith("update-"))try{version=Integer.parseInt(n.substring(7,n.indexOf('.')));}catch(NumberFormatException ignored){}
                    if(version<=BuildConfig.VERSION_CODE||n.endsWith(".part"))ok&=f.delete()||!f.exists();
                }
            }
            if(ok)prefs.edit().putInt("cleanup_version",BuildConfig.VERSION_CODE).apply();
        }
    }
    private static String explain(Exception e){
        if(e instanceof ChannelHttpFailure){int status=((ChannelHttpFailure)e).status;
            if(status==403||status==429)return "O canal de atualização está temporariamente limitado (HTTP "+status+"). Tente mais tarde ou abra as releases oficiais.";
            return "O canal de atualização retornou HTTP "+status+". Consulte a release oficial.";
        }
        if(e instanceof java.net.UnknownHostException)return "Não foi possível resolver o endereço do GitHub. Confira DNS e conexão.";
        if(e instanceof java.net.SocketTimeoutException)return "A conexão com o GitHub excedeu o tempo limite.";
        if(e instanceof javax.net.ssl.SSLException)return "Não foi possível estabelecer conexão HTTPS segura com o GitHub.";
        if(e instanceof JSONException)return "O manifesto de atualização retornou dados inválidos.";
        if(e instanceof IOException){String detail=e.getMessage();
            if("Invalid manifest".equals(detail)||"Invalid assets".equals(detail))return "O manifesto ou os arquivos da release não correspondem à versão esperada.";
            if("Untrusted host".equals(detail)||"Redirect limit".equals(detail))return "O redirecionamento do GitHub não foi aceito pela validação de segurança.";
        }
        return "Não foi possível consultar ou validar o canal de atualização. Consulte a release oficial e tente novamente.";
    }
    private static Release latest(Context context) throws Exception {
        android.content.SharedPreferences prefs=updatePrefs(context);
        long now=System.currentTimeMillis();
        // Each actual lookup fetches the authoritative public pointer, never a cached negative result.
        Exception primary;
        try{
            // Keep the legacy pointer readable by pre-39 clients. Prefer stable once published.
            String raw;boolean stable=true;
            try{raw=read(STABLE_CHANNEL+"?check="+now,16384);}
            catch(ChannelHttpFailure missing){
                if(!NativeUpdatePolicy.mayUseLegacyPointer(missing.status,BuildConfig.VERSION_CODE,prefs.getInt("channel_highest_code",0)))throw missing;
                stable=false;raw=read(CHANNEL+"?check="+now,16384);
            }
            Release official=parseRelease(context,new JSONObject(raw),-1,-1);
            if(stable!=NativeUpdatePolicy.isStableCode(official.code))throw new IOException("Invalid channel");
            int last=prefs.getInt("channel_highest_code",0);
            if(official.code<Math.max(last,BuildConfig.VERSION_CODE))throw new IOException("Invalid manifest");
            prefs.edit().putString("channel_cache",raw).putLong("channel_cache_time",now)
                .putInt("channel_highest_code",official.code).apply();
            return newer(official);
        }catch(Exception e){primary=e;}
        // REST is a fallback, never a prerequisite for a normal update check.
        if(NativeUpdatePolicy.apiAllowed(now,prefs.getLong("api_retry_at",0))){
            try{Release result=latestFromApi(context);prefs.edit().remove("api_retry_at").apply();return result;}
            catch(ChannelHttpFailure e){
                if(e.status==403||e.status==429)prefs.edit().putLong("api_retry_at",NativeUpdatePolicy.retryAt(now,e.retryAt)).apply();
                primary.addSuppressed(e);
            }catch(Exception e){primary.addSuppressed(e);}
        }
        // Direct probes may establish a newer valid release; absence is not proof of freshness.
        try{Release fallback=probeDirect(context);if(fallback!=null)return fallback;}
        catch(Exception secondary){primary.addSuppressed(secondary);}
        throw primary;
    }
    private static Release newer(Release r){return r.code>BuildConfig.VERSION_CODE?r:null;}
    private static Release probeDirect(Context context) throws Exception {
        Release found=null;int misses=0;
        for(int code=BuildConfig.VERSION_CODE+1;code<=BuildConfig.VERSION_CODE+12&&misses<3;code++){
            if(Thread.currentThread().isInterrupted())throw new IOException("Cancelled");
            try{Release release=readRelease(context,code,-1);found=release;misses=0;}
            catch(ChannelHttpFailure e){if(e.status==404){misses++;continue;}if(found!=null)return found;throw e;}
            catch(Exception e){if(found!=null)return found;throw e;}
        }
        return found;
    }
    private static Release latestFromApi(Context context) throws Exception {
        JSONArray releases=new JSONArray(read(API,8*1024*1024));int best=BuildConfig.VERSION_CODE;JSONObject selected=null;
        for(int i=0;i<releases.length();i++){
            JSONObject r=releases.getJSONObject(i);String tag=r.optString("tag_name");
            if(r.optBoolean("draft")||!tag.matches("android-beta-[1-9][0-9]{0,8}"))continue;
            int code=Integer.parseInt(tag.substring("android-beta-".length()));
            if(!NativeUpdatePolicy.releaseFlagAllowed(code,r.optBoolean("prerelease")))continue;
            if(code>best){best=code;selected=r;}
        }
        if(selected==null)return null;
        String prefix=DOWNLOAD+"android-beta-"+best+"/";
        JSONArray assets=selected.getJSONArray("assets");JSONObject apk=null,meta=null;
        for(int i=0;i<assets.length();i++){JSONObject item=assets.getJSONObject(i);String n=item.optString("name");if(n.equals("Financeiro-PRO-android-"+best+".apk"))apk=item;else if(n.equals("update.json"))meta=item;}
        if(apk==null||meta==null||!apk.optString("browser_download_url").equals(prefix+"Financeiro-PRO-android-"+best+".apk")||!meta.optString("browser_download_url").equals(prefix+"update.json"))throw new IOException("Invalid assets");
        return readRelease(context,best,apk.getLong("size"));
    }
    private static Release readRelease(Context context,int best,long expectedSize) throws Exception {
        String prefix=DOWNLOAD+"android-beta-"+best+"/";
        JSONObject info=new JSONObject(read(prefix+"update.json",16384));
        return parseRelease(context,info,best,expectedSize);
    }
    private static Release parseRelease(Context context,JSONObject info,int expectedCode,long expectedSize) throws Exception {
        int best=info.getInt("versionCode");String name=info.getString("versionName"),hash=info.getString("sha256");long size=info.getLong("size");
        if(best<1||best>999999999||(expectedCode>=0&&best!=expectedCode)||!context.getPackageName().equals(info.getString("packageName"))||!NativeUpdatePolicy.versionAllowed(best,name)||!hash.matches("[a-f0-9]{64}")||size<1||size>MAX_APK||(expectedSize>=0&&size!=expectedSize))throw new IOException("Invalid manifest");
        return new Release(best,name,hash,size);
    }
    private static boolean allowed(URL u){
        String host=u.getHost().toLowerCase(Locale.ROOT);
        return "https".equals(u.getProtocol())&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&
            (host.equals("raw.githubusercontent.com")||host.equals("api.github.com")||host.equals("github.com")||host.equals("release-assets.githubusercontent.com")||host.equals("objects.githubusercontent.com")||host.equals("github-releases.githubusercontent.com"));
    }
    private static HttpsURLConnection open(String value) throws Exception {
        URL url=new URL(value);
        for(int i=0;i<6;i++){
            if(!allowed(url))throw new IOException("Untrusted host");
            HttpsURLConnection c=(HttpsURLConnection)url.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setRequestProperty("User-Agent","Financeiro-PRO-Android");c.setUseCaches(false);c.setRequestProperty("Cache-Control","no-cache");
            if("api.github.com".equals(url.getHost())){c.setRequestProperty("Accept","application/vnd.github+json");c.setRequestProperty("X-GitHub-Api-Version","2022-11-28");}
            int status=c.getResponseCode();if(status>=200&&status<300)return c;
            String next=c.getHeaderField("Location");long retryAt=NativeUpdatePolicy.headerRetryAt(System.currentTimeMillis(),c.getHeaderField("Retry-After"),"0".equals(c.getHeaderField("X-RateLimit-Remaining"))?c.getHeaderField("X-RateLimit-Reset"):null);c.disconnect();if((status==301||status==302||status==303||status==307||status==308)&&next!=null){url=new URL(url,next);continue;}throw new ChannelHttpFailure(status,retryAt);
        }
        throw new IOException("Redirect limit");
    }
    private static String read(String url,int limit) throws Exception {
        HttpsURLConnection c=open(url);try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new IOException("Cancelled");if(out.size()+n>limit)throw new IOException("Response limit");out.write(b,0,n);}return new String(out.toByteArray(),StandardCharsets.UTF_8);
        }finally{c.disconnect();}
    }
    private void download(Release r){
        if(working||!alive())return;
        working=true;dialog=new AlertDialog.Builder(a).setTitle("Baixando atualização").setMessage("Aguarde a verificação do APK…").setCancelable(false).show();
        worker.execute(()->{
            try{
                File file=obtain(a,r,false);
                post(()->{working=false;if(showing())dialog.dismiss();ready=file;readyRelease=r;if(canShow.getAsBoolean())confirmInstall();});
            }catch(Exception e){post(()->{working=false;if(showing())dialog.dismiss();message("Atualização não instalada",e instanceof SignatureMismatch?"A assinatura não corresponde à versão instalada. Use somente o APK oficial com assinatura permanente.":"O download ou a verificação do APK falhou. Nenhuma atualização foi instalada.");});}
        });
    }
    private static File obtain(Context c,Release r,boolean automatic) throws Exception {
        synchronized(APK_LOCK){
            File dir=new File(c.getCacheDir(),"updates"),file=new File(dir,"update-"+r.code+".apk"),part=new File(dir,"update-"+r.code+".part");
            if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Cache unavailable");
            if(file.exists()){
                try{verify(c,file,r);return file;}catch(Exception invalid){if(!file.delete())throw new IOException("Cache unavailable");}
            }
            if(part.exists()&&!part.delete())throw new IOException("Cache unavailable");
            if(automatic&&(!autoWifi(c)||!wifi(c)))throw new IOException("Wi-Fi unavailable");
            try{
                HttpsURLConnection conn=open(r.url());
                try(InputStream in=conn.getInputStream();FileOutputStream out=new FileOutputStream(part)){
                    byte[] b=new byte[65536];long total=0;int n;
                    while((n=in.read(b))!=-1){
                        if(Thread.currentThread().isInterrupted()||(automatic&&(!autoWifi(c)||!wifi(c))))throw new IOException("Cancelled");
                        total+=n;if(total>r.size||total>MAX_APK)throw new IOException("Size limit");out.write(b,0,n);
                    }
                    if(total!=r.size)throw new IOException("Incomplete APK");out.getFD().sync();
                }finally{conn.disconnect();}
                if(!part.renameTo(file))throw new IOException("Cache unavailable");
                verify(c,file,r);
                // Keep only the newest verified APK and the active download, never user files.
                File[] oldFiles=dir.listFiles();
                if(oldFiles!=null)for(File f:oldFiles)if(!f.equals(file)&&f.getName().matches("update-[0-9]+[.](apk|part)")){
                    try{int version=Integer.parseInt(f.getName().substring(7,f.getName().indexOf('.')));if(version<r.code)f.delete();}catch(NumberFormatException ignored){}
                }
                return file;
            }catch(Exception e){part.delete();file.delete();throw e;}
        }
    }
    private static final class SignatureMismatch extends Exception {}
    private static Set<String> certs(PackageInfo info) throws Exception {
        Signature[] signatures=Build.VERSION.SDK_INT>=28?(info.signingInfo==null?null:info.signingInfo.getApkContentsSigners()):info.signatures;
        if(signatures==null||signatures.length==0)throw new SignatureMismatch();
        Set<String> result=new HashSet<>();for(Signature s:signatures)result.add(hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray())));return result;
    }
    private static String hex(byte[] bytes){StringBuilder b=new StringBuilder();for(byte v:bytes)b.append(String.format(Locale.ROOT,"%02x",v&255));return b.toString();}
    @SuppressWarnings("deprecation")
    private static void verify(Context context,File file,Release r) throws Exception {
        if(!file.isFile()||file.length()!=r.size)throw new IOException("Invalid size");
        MessageDigest digest=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(file)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)digest.update(b,0,n);}
        if(!hex(digest.digest()).equals(r.hash))throw new IOException("Invalid digest");
        PackageManager pm=context.getPackageManager();int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
        PackageInfo archive=pm.getPackageArchiveInfo(file.getAbsolutePath(),flags),installed=pm.getPackageInfo(context.getPackageName(),flags);
        if(archive==null||!context.getPackageName().equals(archive.packageName)||!r.name.equals(archive.versionName))throw new IOException("Invalid package");
        long code=Build.VERSION.SDK_INT>=28?archive.getLongVersionCode():archive.versionCode;
        if(code!=r.code||code<=BuildConfig.VERSION_CODE)throw new IOException("Invalid version");
        if(!certs(archive).equals(certs(installed)))throw new SignatureMismatch();
    }
    private void confirmInstall(){
        if(ready==null||readyRelease==null||!canShow.getAsBoolean())return;
        boolean allowed=a.getPackageManager().canRequestPackageInstalls();
        dialog=new AlertDialog.Builder(a).setTitle("APK verificado").setMessage(allowed?"A assinatura, o pacote, a versão e o SHA-256 foram conferidos. Deseja abrir o instalador do Android?":"O Android exige autorização para instalar APKs por este aplicativo. Autorize somente o Financeiro PRO e confirme a instalação.")
            .setNegativeButton("Depois",null).setPositiveButton(allowed?"Instalar":"Autorizar",(d,w)->{
                if(!allowed){try{awaitingPermission=true;a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())));}catch(Exception e){awaitingPermission=false;message("Permissão indisponível","Não foi possível abrir as configurações do Android.");}}
                else install();
            }).show();
    }
    void onResume(){
        if(awaitingPermission){awaitingPermission=false;if(a.getPackageManager().canRequestPackageInstalls()&&canShow.getAsBoolean())confirmInstall();}
    }
    private void install(){
        if(working||ready==null||readyRelease==null)return;
        File file=ready;Release r=readyRelease;working=true;
        worker.execute(()->{try{synchronized(APK_LOCK){verify(a,file,r);}post(()->{working=false;if(!canShow.getAsBoolean())return;try{
            Uri uri=FileProvider.getUriForFile(a,a.getPackageName()+".updates",file);
            Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(intent);
        }catch(Exception e){message("Instalador indisponível","Não foi possível abrir o instalador do Android.");}});}catch(Exception e){post(()->{working=false;message("APK inválido","Baixe a atualização novamente.");});}});
    }
}
