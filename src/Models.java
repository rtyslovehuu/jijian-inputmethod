package local.jijian.ime;
import android.content.Context;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;

final class Models {
 private static final String URL_ROOT="https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/main/";
 private static final String[] names={"model.int8.onnx","tokens.txt"};
 private static final long[] sizes={239233841L,315894L};
 private static final String[] hashes={"c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51","f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc"};
 static File file(Context c,int i){
  File base=c.getExternalFilesDir(null);
  return new File(new File(base==null?c.getFilesDir():base,"sensevoice-int8"),names[i]);
 }
 static boolean ready(Context c){return file(c,0).length()==sizes[0]&&file(c,1).length()==sizes[1];}
 static boolean valid(File f,int i)throws Exception{
  if(f.length()!=sizes[i])return false;
  MessageDigest digest=MessageDigest.getInstance("SHA-256");
  try(InputStream in=new FileInputStream(f)){
   byte[] b=new byte[131072];int n;
   while((n=in.read(b))!=-1)digest.update(b,0,n);
  }
  StringBuilder hex=new StringBuilder();
  for(byte b:digest.digest())hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
  return hashes[i].equals(hex.toString());
 }
 private static String checked;
 static String stamp(Context c){
  File a=file(c,0),b=file(c,1);
  return a.getPath()+":"+a.length()+":"+a.lastModified()+":"+b.length()+":"+b.lastModified();
 }
 static synchronized boolean verify(Context c)throws Exception{
  String key=stamp(c);
  if(key.equals(checked))return true;
  if(!valid(file(c,0),0)||!valid(file(c,1),1)||!key.equals(stamp(c)))return false;
  checked=key;return true;
 }
 static synchronized boolean download(Context c){
  checked=null;
  try{
   for(int i=0;i<names.length;i++){
    File out=file(c,i);if(valid(out,i))continue;
    out.getParentFile().mkdirs();
    File tmp=new File(out.getParentFile(),names[i]+".part");
    HttpURLConnection con=(HttpURLConnection)new URL(URL_ROOT+names[i]).openConnection();
    con.setConnectTimeout(15000);con.setReadTimeout(45000);
    try(InputStream in=con.getInputStream();FileOutputStream dest=new FileOutputStream(tmp)){
     byte[] b=new byte[131072];int n;long count=0;
     while((n=in.read(b))!=-1){count+=n;if(count>sizes[i])return false;dest.write(b,0,n);}
    }finally{con.disconnect();}
    if(!valid(tmp,i)||!tmp.renameTo(out))return false;
   }
   return true;
  }catch(Exception ex){return false;}
 }
}
