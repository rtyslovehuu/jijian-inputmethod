package local.jijian.ime;

import android.content.Context;
import android.media.*;
import android.os.*;
import com.k2fsa.sherpa.onnx.*;
import java.util.Arrays;
import java.util.concurrent.*;

final class Voice {
 interface Callbacks {void onPartial(String s);void onResult(String s);void onError(String s);void onDone();}
 private final Context context;
 private final String lang;
 private final Callbacks cb;
 private volatile boolean running=true,cancelled;
 private final Handler main=new Handler(Looper.getMainLooper());
 private static final int RATE=16000;
 private static OfflineRecognizer recognizer;
 private static String current;
 Voice(Context c,String language,Callbacks callbacks){
  context=c.getApplicationContext();lang="cn".equals(language)?"zh":language;cb=callbacks;
 }
 static boolean ready(Context c,String lang){return Models.ready(c);}
 static synchronized void load(Context c,String language)throws Exception{
  String version=Models.stamp(c);
  if(recognizer!=null&&version.equals(current))return;
  if(!Models.verify(c))throw new java.io.IOException("模型校验失败");
  if(recognizer!=null){recognizer.release();recognizer=null;}
  OfflineRecognizerConfig config=new OfflineRecognizerConfig();
  OfflineModelConfig model=config.getModelConfig();
  model.setSenseVoice(new OfflineSenseVoiceModelConfig(Models.file(c,0).getPath(),"auto",true));
  model.setTokens(Models.file(c,1).getPath());
  model.setNumThreads(3);
  recognizer=new OfflineRecognizer(null,config);
  current=version;
 }
 private static final Handler idle=new Handler(Looper.getMainLooper());
 private static final Runnable unload=()->new Thread(Voice::releaseIdle,"voice-idle").start();
 private static final java.util.concurrent.atomic.AtomicInteger clients=new java.util.concurrent.atomic.AtomicInteger();
 private static synchronized void releaseIdle(){
  if(clients.get()==0&&recognizer!=null){recognizer.release();recognizer=null;current=null;}
 }
 private static void use(int delta){
  idle.removeCallbacks(unload);
  if(clients.addAndGet(delta)==0)idle.postDelayed(unload,120000);
 }
 static synchronized String decode(Context c,String language,float[] samples)throws Exception{
  load(c,language);
  OfflineStream stream=recognizer.createStream();
  try{
   stream.acceptWaveform(samples,RATE);
   recognizer.decode(stream);
   return recognizer.getResult(stream).getText().replaceAll("<\\|[^|]*\\|>","").trim();
  }finally{stream.release();}
 }
 void start(){new Thread(this::record,"sense-capture").start();}
 private void record(){
  use(1);
  AudioRecord mic=null;
  ExecutorService worker=Executors.newSingleThreadExecutor();
  Future<?> partial=null;
  java.util.ArrayDeque<Future<?>> segments=new java.util.ArrayDeque<>();
  try{
   Future<?> loading=worker.submit(()->{load(context,lang);return null;});
   if(!running)return;
   int size=Math.max(AudioRecord.getMinBufferSize(RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT),RATE*2);
   mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,size);
   if(mic.getState()!=AudioRecord.STATE_INITIALIZED)throw new IllegalStateException();
   mic.startRecording();
   if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException();
   postPartial("");
   short[] frame=new short[800];
   float[] buffer=new float[18*RATE];
   int used=0,quiet=0,next=RATE;
   boolean speech=false;
   StringBuilder complete=new StringBuilder();
   while(running){
    int n=mic.read(frame,0,Math.min(frame.length,buffer.length-used));
    if(n<0)throw new java.io.IOException();
    if(n==0)continue;
    double energy=0;
    for(int i=0;i<n;i++){float v=frame[i]/32768f;buffer[used++]=v;energy+=v*v;}
    if(energy>n*0.00001){quiet=0;speech=true;}else quiet=Math.min(buffer.length,quiet+n);
    if(loading!=null&&loading.isDone()){loading.get();loading=null;}
    if(partial!=null&&partial.isDone()){partial.get();partial=null;}
    while(!segments.isEmpty()&&segments.peek().isDone())segments.remove().get();
    if(!speech&&used>RATE/2){
     System.arraycopy(buffer,used-RATE/4,buffer,0,RATE/4);used=RATE/4;
    }
    if(used==buffer.length||(speech&&quiet>=RATE*3/5&&used>=RATE)||(speech&&quiet>=RATE/5&&used>=RATE*12)){
     if(speech){
      if(segments.size()>=4)throw new IllegalStateException();
      float[] chunk=Arrays.copyOf(buffer,Math.max(RATE/4,used-Math.max(0,quiet-RATE/5)));
      segments.add(worker.submit(()->{
       if(cancelled)return null;
       complete.append(decode(context,lang,chunk)).append("en".equals(lang)?" ":"");
       if(running)postPartial(complete.toString());
       return null;
      }));
     }
     used=quiet=0;next=RATE;speech=false;
    }else if(speech&&quiet<RATE/4&&used>=next&&partial==null&&loading==null&&segments.isEmpty()){
     float[] copy=Arrays.copyOf(buffer,used);
     partial=worker.submit(()->{if(running){String preview=decode(context,lang,copy);if(running)postPartial(complete.toString()+preview);}return null;});next=used+Math.min(RATE*4,Math.max(RATE,used/2));
    }
   }
   mic.stop();mic.release();mic=null;
   if(cancelled)return;
   postPartial("正在识别…");
   if(!speech&&segments.isEmpty()&&partial==null){if(complete.length()==0)return;}
   if(partial!=null)partial.cancel(false);
   if(loading!=null)loading.get();
   for(Future<?> f:segments)f.get();
   if(cancelled)return;
   if(speech&&used>RATE/8)complete.append(decode(context,lang,Arrays.copyOf(buffer,used)));
   String result=complete.toString().trim();
   main.post(()->{if(!cancelled&&!result.isEmpty())cb.onResult(result);});
  }catch(Exception|LinkageError e){
   main.post(()->{if(!cancelled)cb.onError("离线语音失败，请检查模型和麦克风权限");});
  }finally{
   if(mic!=null)mic.release();
   worker.shutdownNow();
   use(-1);
   main.post(()->{if(!cancelled)cb.onDone();});
  }
 }
 private void postPartial(String s){main.post(()->{if(!cancelled)cb.onPartial(s);});}
 void stop(){running=false;}
 void close(){cancelled=true;running=false;}
}
