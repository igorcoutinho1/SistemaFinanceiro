package br.com.financeiropro.app;
final class NativeReceiptPolicy {
    static String path(String value,String host){
        String prefix=host+"/storage/v1/object/public/receipts/";
        if(value==null||!value.startsWith(prefix))throw new IllegalArgumentException("Comprovante antigo ou inválido.");
        String path=value.substring(prefix.length());
        if(!path.matches("[a-zA-Z0-9_-]{1,150}\\.(pdf|jpg|jpeg|png|webp)"))throw new IllegalArgumentException("Formato de comprovante não suportado.");
        return path;
    }
    static boolean canChange(String role,String user,String author,String status,boolean invoice){
        return "paid".equals(status)&&("admin".equals(role)||("member".equals(role)&&!invoice&&user!=null&&!user.isEmpty()&&user.equals(author)));
    }
    static String mime(String path){
        if(path.endsWith(".pdf"))return "application/pdf";
        if(path.endsWith(".jpg")||path.endsWith(".jpeg"))return "image/jpeg";
        if(path.endsWith(".png"))return "image/png";
        if(path.endsWith(".webp"))return "image/webp";
        throw new IllegalArgumentException("Formato inválido.");
    }
}
