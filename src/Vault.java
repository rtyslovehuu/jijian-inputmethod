package local.jijian.ime;
import java.io.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
final class Vault {
 static final byte[] MAGIC={74,74,66,49};
 static final class Key {
  final SecretKeySpec key;
  final byte[] salt=new byte[16];
  int seq;
  Key(char[] pwd,InputStream in,OutputStream out)throws Exception{
   if(in==null){new SecureRandom().nextBytes(salt);out.write(MAGIC);out.write(salt);}
   else new DataInputStream(in).readFully(salt);
   PBEKeySpec spec=new PBEKeySpec(pwd,salt,600000,256);
   try{key=new SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(),"AES");}
   finally{spec.clearPassword();}
  }
  byte[] crypt(int mode,byte[] data,int size)throws IOException{
   if(seq<0)throw new IOException();
   try{
    Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
    byte[] nonce=java.nio.ByteBuffer.allocate(12).put(salt,0,8).putInt(seq++).array();
    c.init(mode,key,new GCMParameterSpec(128,nonce));
    return c.doFinal(data,0,size);
   }catch(GeneralSecurityException e){throw new IOException(e);}
  }
 }
 static OutputStream encrypt(OutputStream out,char[] pwd)throws Exception{
  Key k=new Key(pwd,null,out);DataOutputStream dest=new DataOutputStream(out);
  return new OutputStream(){
   byte[] buf=new byte[65536];int n;
   void block()throws IOException{byte[] b=k.crypt(Cipher.ENCRYPT_MODE,buf,n);dest.writeInt(b.length);dest.write(b);n=0;}
   public void write(int x)throws IOException{buf[n++]=(byte)x;if(n==buf.length)block();}
   public void write(byte[] b,int o,int len)throws IOException{
    while(len>0){int l=Math.min(len,buf.length-n);System.arraycopy(b,o,buf,n,l);o+=l;n+=l;len-=l;if(n==buf.length)block();}
   }
   public void close()throws IOException{if(n>0)block();block();dest.close();}
  };
 }
 static InputStream decrypt(InputStream in,char[] pwd)throws Exception{
  Key k=new Key(pwd,in,null);DataInputStream src=new DataInputStream(in);
  return new InputStream(){
   byte[] buf=new byte[0];int i;boolean done;
   boolean ready()throws IOException{
    if(done)return false;
    if(i==buf.length){
     int n=src.readInt();if(n<16||n>65552)throw new IOException();
     byte[] b=new byte[n];src.readFully(b);buf=k.crypt(Cipher.DECRYPT_MODE,b,n);i=0;
     if(buf.length==0){if(src.read()!=-1)throw new IOException();done=true;return false;}
    }
    return true;
   }
   public int read()throws IOException{return ready()?buf[i++]&255:-1;}
   public int read(byte[] b,int off,int n)throws IOException{
    if(n==0)return 0;if(!ready())return -1;
    int l=Math.min(n,buf.length-i);System.arraycopy(buf,i,b,off,l);i+=l;return l;
   }
  };
 }
}
