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
 interface Progress {void update(long done,long total,String stage);}
 static final long TOTAL=sizes[0]+sizes[1];
 private static final String MIRROR=URL_ROOT.replace("huggingface.co","hf-mirror.com");
 private static final int LIMIT_MS=15*60*1000;
 private static final class IntegrityError extends IOException {
  IntegrityError(){super("文件校验失败");}
 }
 private static void transfer(File tmp,int i,String root,long base,long deadline,Progress progress)throws IOException{
  long offset=tmp.length();
  if(offset>=sizes[i])offset=0;
  String source=root.equals(URL_ROOT)?"主站":"备用站";
  progress.update(base+offset,TOTAL,source+"连接中");
  HttpURLConnection con=(HttpURLConnection)new URL(root+names[i]).openConnection();
  con.setConnectTimeout(12000);con.setReadTimeout(25000);
  con.setRequestProperty("Accept-Encoding","identity");
  con.setUseCaches(false);
  if(offset>0)con.setRequestProperty("Range","bytes="+offset+"-");
  try{
   int status=con.getResponseCode();
   if(!"https".equals(con.getURL().getProtocol()))throw new IOException("下载地址不安全");
   if(status==200)offset=0;
   else if(status==206){
    String range=con.getHeaderField("Content-Range");
    if(!("bytes "+offset+"-"+(sizes[i]-1)+"/"+sizes[i]).equals(range))throw new IOException("续传范围异常");
   }else throw new IOException("HTTP "+status);
   long length=con.getContentLengthLong();
   if(length>=0&&length!=sizes[i]-offset)throw new IOException("下载长度异常");
   try(InputStream in=con.getInputStream();FileOutputStream dest=new FileOutputStream(tmp,offset>0)){
    byte[] buf=new byte[65536];long count=offset,last=0;
    for(int n;(n=in.read(buf))!=-1;){
     long now=android.os.SystemClock.elapsedRealtime();
     if(now>deadline)throw new SocketTimeoutException();
     if(count+n>sizes[i])throw new IOException("文件过大");
     dest.write(buf,0,n);count+=n;
     if(now-last>=200||count==sizes[i]){last=now;progress.update(base+count,TOTAL,source+"下载中");}
    }
    if(count!=sizes[i])throw new EOFException();
   }
  }finally{con.disconnect();}
 }
 static synchronized void download(Context c,Progress progress)throws Exception{
  checked=null;
  long base=0,deadline=android.os.SystemClock.elapsedRealtime()+LIMIT_MS;
  for(int i=0;i<names.length;i++){
   File out=file(c,i);
   if(!valid(out,i)){
    File dir=out.getParentFile();
    if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("存储目录不可用");
    File part=new File(dir,names[i]+".part");
    if(dir.getUsableSpace()<sizes[i]-Math.min(sizes[i],part.length())+8388608)throw new IOException("存储空间不足");
    boolean ok=valid(part,i);
    for(int attempt=0;!ok&&attempt<4;attempt++){
     if(android.os.SystemClock.elapsedRealtime()>deadline)throw new SocketTimeoutException();
     try{
      transfer(part,i,attempt%2==0?URL_ROOT:MIRROR,base,deadline,progress);
      progress.update(base+sizes[i],TOTAL,"校验中");
      if(!valid(part,i))throw new IntegrityError();
      ok=true;
     }catch(IOException e){
      if(attempt==3)throw e;
      Thread.sleep(600L*(attempt+1));
     }
    }
    if(!ok||!part.renameTo(out))throw new IOException("无法保存模型");
   }
   base+=sizes[i];
  }
  checked=stamp(c);
 }
}
