package br.com.financeiropro.app;
import android.content.Context;
import java.io.*;
import java.util.UUID;
final class NativeReceiptCache {
    static void cleanup(Context c,boolean all){
        File[] files=new File(c.getCacheDir(),"receipts").listFiles();
        if(files!=null)for(File f:files)if(f.isFile()&&(all||System.currentTimeMillis()-f.lastModified()>60*60*1000L))f.delete();
    }
    static File create(Context c,String path,byte[] bytes)throws Exception{
        String mime=NativeReceiptPolicy.mime(path),ext=NativeInvoicePolicy.extension(mime,bytes);
        cleanup(c,false);File dir=new File(c.getCacheDir(),"receipts");
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Cache indisponível");
        File f=new File(dir,"comprovante-"+UUID.randomUUID()+"."+ext);boolean ok=false;
        try{try(FileOutputStream out=new FileOutputStream(f)){out.write(bytes);}ok=true;return f;}
        finally{if(!ok)f.delete();}
    }
}
