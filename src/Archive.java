package local.jijian.ime;
import android.database.*;
import android.database.sqlite.*;
import android.net.Uri;
import android.util.*;
import java.io.*;
import java.util.*;
import java.security.*;
import java.nio.charset.StandardCharsets;
class Archive {
 static final int LOAD=71,JSON=72,TXT=73,LOCK=74;
 final Clips store;
 final Uri uri;
 final SQLiteDatabase db;
 final android.content.ContentResolver files;
 Archive(Clips s,Uri u){store=s;uri=u;files=s.context.getContentResolver();db=s.getWritableDatabase();}
 InputStream open()throws IOException{return new BufferedInputStream(files.openInputStream(uri));}
 static boolean locked(InputStream in)throws IOException{
  in.mark(4);byte[] b=new byte[4];int n=in.read(b);if(n==4&&Arrays.equals(b,Vault.MAGIC))return true;
  in.reset();return false;
 }
 static class NeedPassword extends IOException{}
 long total,added;
 void item(String s,int flag,boolean load)throws IOException{
  if(flag< -1||flag>1)throw new IOException();
  total++;if(!load||s.isEmpty())return;
  if(DatabaseUtils.longForQuery(db,"SELECT EXISTS(SELECT 1 FROM clips WHERE body=?)",new String[]{s})==0){
   Clips.insert(db,s,flag);added++;
  }
 }
 void parse(InputStream source,char[] pwd,boolean load)throws Exception{
  boolean enc=locked(source);
  if(enc&&pwd==null)throw new NeedPassword();
  InputStream raw=enc?Vault.decrypt(source,pwd):source;
  BufferedReader reader=new BufferedReader(new InputStreamReader(raw,StandardCharsets.UTF_8.newDecoder()));
  reader.mark(1);if(reader.read()!=0xfeff)reader.reset();
  reader.mark(2048);int ch=reader.read();for(int i=0;i<2046&&ch>=0&&Character.isWhitespace(ch);i++)ch=reader.read();reader.reset();
  if(enc||ch=='['&&!"text/plain".equals(files.getType(uri))){
   JsonReader json=new JsonReader(reader);json.beginArray();
   while(json.hasNext()){
    if(json.peek()==JsonToken.STRING)item(json.nextString(),-1,load);
    else{
     json.beginObject();String body=null;int tag=-1;
     while(json.hasNext()){
      String name=json.nextName();
      if("body".equals(name))body=json.nextString();else if("manual".equals(name))tag=json.nextInt();else json.skipValue();
     }
     json.endObject();if(body==null)throw new IOException();item(body,tag,load);
    }
   }
   json.endArray();if(json.peek()!=JsonToken.END_DOCUMENT)throw new IOException();
  }else{
   StringBuilder b=new StringBuilder();String line;
   while((line=reader.readLine())!=null){
    if(line.trim().isEmpty()){if(b.length()>0){item(b.toString(),-1,load);b.setLength(0);}}
    else{if(b.length()>0)b.append('\n');b.append(line);}
   }
   if(b.length()>0)item(b.toString(),-1,load);
  }
 }
 String load(char[] pwd)throws Exception{
  try(InputStream in=open()){
   db.beginTransaction();
   try{parse(in,pwd,true);db.setTransactionSuccessful();}finally{db.endTransaction();}
  }
  return "共 "+total+" 条，新增 "+added+" 条，跳过 "+(total-added)+" 条";
 }
 String save(int code,char[] pwd)throws Exception{
  MessageDigest a=MessageDigest.getInstance("SHA-256"),b=MessageDigest.getInstance("SHA-256");
  long count=0,serial=Clips.serial(db);
  try(OutputStream raw=files.openOutputStream(uri,"wt");
      OutputStream out=new DigestOutputStream(new BufferedOutputStream(raw),a);
      Writer w=new BufferedWriter(new OutputStreamWriter(code==LOCK?Vault.encrypt(out,pwd):out,StandardCharsets.UTF_8))){
   long id=0;
   if(code!=TXT)w.write("[");
   while(true){
    try(Cursor c=db.rawQuery("SELECT id,body,manual FROM clips WHERE id>? AND id<=? ORDER BY id LIMIT 128",new String[]{""+id,""+serial})){
     if(!c.moveToFirst())break;
     do{
      id=c.getLong(0);String s=c.getString(1);int mark=c.getInt(2);
      if(code==TXT){if(count>0)w.write("\n\n");w.write(s);}
      else{
       if(count>0)w.write(",");
       String q=org.json.JSONObject.quote(s);
       if(mark<0)w.write(q);else w.write("{\"body\":"+q+",\"manual\":"+mark+"}");
      }
      count++;
     }while(c.moveToNext());
    }
   }
   if(code!=TXT)w.write("]");
  }
  try(InputStream in=new DigestInputStream(open(),b)){
   if(code==TXT){byte[] buf=new byte[32768];while(in.read(buf)!=-1){}}
   else parse(new BufferedInputStream(in),pwd,false);
  }
  if(!MessageDigest.isEqual(a.digest(),b.digest())||code!=TXT&&count!=total)throw new IOException();
  if(code!=TXT)store.prefs.edit().putLong("since",System.currentTimeMillis()).putLong("serial",serial).remove("warn").apply();
  return "已导出并校验 "+count+" 条"+(code==TXT?"（TXT 不保留密钥标记）":"");
 }
}
