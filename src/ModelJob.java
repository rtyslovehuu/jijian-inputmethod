package local.jijian.ime;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import com.google.mlkit.common.MlKitException;
import com.google.mlkit.common.model.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.net.*;

final class ModelJob {
 private static final Handler main=new Handler(Looper.getMainLooper());
 private static final ExecutorService io=Executors.newSingleThreadExecutor();
 private static final long STALL=180000;
 final String title;
 private final RemoteModel model;
 private final Context app;
 private int generation;
 private long started;
 private Runnable observer;
 boolean busy,ready;
 int progress=-1;
 String status="检查中";
 ModelJob(Context c,String title,RemoteModel model){
  this.title=title;this.model=model;app=c.getApplicationContext();
 }
 void observe(Runnable observer){this.observer=observer;if(observer!=null)observer.run();}
 private void refresh(){if(observer!=null)observer.run();}
 private void finish(int id,boolean success,String message){
  if(id!=generation)return;
  ++generation;busy=false;ready=success;progress=-1;
  status=success?"已就绪":message;refresh();
 }
 private String reason(Throwable e){
  for(Throwable cause=e;cause!=null;cause=cause.getCause()){
   if(cause instanceof SocketTimeoutException)return "连接超时";
   if(cause instanceof UnknownHostException||cause instanceof ConnectException)return "无法连接下载站";
   if(cause instanceof javax.net.ssl.SSLException)return "安全连接失败";
   if(cause instanceof java.io.EOFException)return "下载中断";
   if(cause instanceof MlKitException&&((MlKitException)cause).getErrorCode()==MlKitException.NOT_ENOUGH_SPACE)return "存储空间不足";
  }
  if(e instanceof MlKitException)return "模型服务错误 "+((MlKitException)e).getErrorCode();
  if(e!=null&&e.getMessage()!=null&&e.getMessage().matches("HTTP [0-9]+|文件校验失败|存储目录不可用|存储空间不足|无法保存模型|下载长度异常|续传范围异常"))return e.getMessage();
  return "下载失败";
 }
 void check(){
  if(busy)return;
  int id=++generation;busy=true;progress=-1;status="检查中";refresh();
  String missing=model==null?"下载 240 MB":"下载";
  if(model==null){
   io.execute(()->{
    try{
     boolean valid=Models.verify(app);
     main.post(()->finish(id,valid,missing));
    }catch(Exception e){main.post(()->finish(id,false,"校验失败，点此重试"));}
   });
  }else{
   main.postDelayed(()->finish(id,false,"检查超时，点此重试"),15000);
   try{RemoteModelManager.getInstance().isModelDownloaded(model).addOnCompleteListener(t->{
    finish(id,t.isSuccessful()&&Boolean.TRUE.equals(t.getResult()),t.isSuccessful()?missing:"检查失败，点此下载");
   });}catch(RuntimeException e){finish(id,false,"检查失败，点此下载");}
  }
 }
 void start(){
  if(busy||ready)return;
  int id=++generation;busy=true;started=SystemClock.elapsedRealtime();progress=-1;status="准备下载";refresh();
  if(model==null){
   io.execute(()->{
    try{
     Models.download(app,(done,total,stage)->main.post(()->{
      if(generation!=id)return;
      progress=(int)(done*1000/total);
      status=stage+" "+Math.min(99,progress/10)+"%";
      refresh();
     }));
     main.post(()->finish(id,true,""));
    }catch(Exception e){main.post(()->finish(id,false,reason(e)+"，点此重试"));}
   });
   return;
  }
  lastBytes=0;lastActivity=started;DownloadProgress.reader.execute(()->{
   DownloadProgress.resetStale(app,model);
   main.post(()->{if(generation==id){tick(id);request(id,0);}});
  });
 }
 private long lastActivity,lastBytes;
 private boolean probing;
 private void tick(int id){
  if(id!=generation)return;
  long now=SystemClock.elapsedRealtime();
  if(now-lastActivity>=STALL||now-started>=15*60*1000L){
   finish(id,false,"超时，请切换网络重试");return;
  }
  if(!probing){
   probing=true;
   DownloadProgress.reader.execute(()->{
    DownloadProgress p=DownloadProgress.read(app,model);
    main.post(()->{
     probing=false;
     if(id!=generation)return;
     long time=SystemClock.elapsedRealtime();
     if(p!=null&&p.bytes>lastBytes){lastActivity=time;lastBytes=p.bytes;}
     progress=p!=null&&p.total>0?(int)Math.min(999,p.bytes*1000/p.total):-1;
     String label=p==null?"下载中":p.message;
     status=label+(progress<0?" "+(time-started)/1000+" 秒":" "+progress/10+"%");
     refresh();
    });
   });
  }
  main.postDelayed(()->tick(id),1000);
 }
 private void request(int id,int attempt){
  if(generation!=id)return;
  RemoteModelManager m=RemoteModelManager.getInstance();
  try{
   m.download(model,new DownloadConditions.Builder().build()).addOnCompleteListener(t->{
    if(generation!=id){if(t.isSuccessful()&&!busy&&!ready)check();return;}
    if(t.isSuccessful()){finish(id,true,"");return;}
    if(attempt==0){main.postDelayed(()->request(id,1),2000);return;}
    finish(id,false,reason(t.getException())+"，点此重试");
   });
  }catch(RuntimeException e){finish(id,false,"服务异常，点此重试");}
 }
}
