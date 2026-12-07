package br.com.financeiropro.app;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.security.KeyStore;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Private, authenticated encryption at rest. Never writes plaintext or password. */
final class NativeStore {
    static final Object LOCK = new Object();
    private final Context context;
    private static final String ALIAS = "financeiro_native_snapshot_v1";
    private static final int MAX = 24 * 1024 * 1024;
    private final AtomicFile file;
    NativeStore(Context context) {
        this.context=context.getApplicationContext();
        file = new AtomicFile(new File(context.getNoBackupFilesDir(), "native-snapshot.bin"));
    }
    boolean exists() { return file.getBaseFile().exists() || new File(file.getBaseFile().getPath()+".bak").exists(); }
    private KeyStore keyStore() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null); return ks;
    }
    private SecretKey key(boolean create) throws Exception {
        KeyStore ks = keyStore();
        if (ks.containsAlias(ALIAS)) return (SecretKey)ks.getKey(ALIAS,null);
        if (!create) throw new java.security.KeyStoreException("Missing key");
        KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).setRandomizedEncryptionRequired(true).build());
        return gen.generateKey();
    }
    JSONObject read() throws Exception { synchronized(LOCK) {
        byte[] bytes = file.readFully();
        if (bytes.length < 29 || bytes.length > MAX || bytes[0] != 1) throw new java.io.IOException("Invalid cache");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Arrays.copyOfRange(bytes,1,13)));
        JSONObject state=new JSONObject(new String(cipher.doFinal(bytes,13,bytes.length-13),StandardCharsets.UTF_8));
        NativeApi.validateOwnership(state);
        return state;
    }}
    void write(JSONObject value) throws Exception {write(value,true);}
    void writeWithoutAlerts(JSONObject value) throws Exception {write(value,false);}
    private void write(JSONObject value,boolean alerts) throws Exception { synchronized(LOCK) {
        NativeApi.validateOwnership(value);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key(true));
        byte[] encrypted = cipher.doFinal(value.toString().getBytes(StandardCharsets.UTF_8));
        byte[] iv = cipher.getIV();
        if (iv.length != 12 || encrypted.length+13 > MAX) throw new java.io.IOException("Cache limit");
        FileOutputStream out = file.startWrite();
        try { out.write(1); out.write(iv); out.write(encrypted); file.finishWrite(out); }
        catch (Exception e) { file.failWrite(out); throw e; }
        if(alerts)try{NativeNotifications.due(context,value);}catch(RuntimeException ignored){}
    }}
    void clear() throws Exception { synchronized(LOCK) {
        try{NativeNotifications.resetDue(context);}catch(RuntimeException ignored){}
        file.delete();
        keyStore().deleteEntry(ALIAS);
        NativeReportExport.cleanup(context,true);NativeReceiptCache.cleanup(context,true);
        NativeBackgroundSync.setEnabled(context,false);NativeBackgroundSync.clearLoginFlag(context);
    }}
}
