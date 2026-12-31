package local.jijian.ime;

import android.app.DownloadManager;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import com.google.mlkit.common.model.RemoteModel;
import com.google.mlkit.nl.translate.TranslateRemoteModel;

// DownloadManager.query is scoped to this app. Ignore rows unrelated to this language.
final class DownloadProgress {
 static final ExecutorService reader=Executors.newSingleThreadExecutor();
 final long bytes,total;
 final String message;
 DownloadProgress(long bytes,long total,String message){
  this.bytes=bytes;this.total=total;this.message=message;
 }
 // Only on explicit download, before ML Kit reattaches to a stale system job.
 static void resetStale(Context context,RemoteModel model){
  if(!(model instanceof TranslateRemoteModel))return;
  String lang=((TranslateRemoteModel)model).getLanguage();
  DownloadManager dm=context.getSystemService(DownloadManager.class);
  if(dm==null)return;
  try(Cursor c=dm.query(new DownloadManager.Query().setFilterByStatus(DownloadManager.STATUS_PAUSED))){
   while(c!=null&&c.moveToNext()){
    if(c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))!=DownloadManager.PAUSED_WAITING_TO_RETRY)continue;
    long modified=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP));
    if(modified<=0||System.currentTimeMillis()-modified<180000L)continue;
    String url=c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_URI));
    if(url==null||!url.matches("https://redirector[.]gvt1[.]com/edgedl/translate/offline/v5/high/r[0-9]+/en_"+java.util.regex.Pattern.quote(lang)+"[.]zip"))continue;
    long done=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
    long size=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
    if(done>=0&&done<size){
     dm.remove(c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)));
     return;
    }
   }
  }catch(RuntimeException ignored){/* Leave recovery to the SDK on restricted devices. */}
 }
 static DownloadProgress read(Context context,RemoteModel model){
  if(!(model instanceof TranslateRemoteModel))return null;
  String lang=((TranslateRemoteModel)model).getLanguage();
  DownloadManager dm=context.getSystemService(DownloadManager.class);
  if(dm==null)return null;
  DownloadManager.Query query=new DownloadManager.Query().setFilterByStatus(
   DownloadManager.STATUS_PENDING|DownloadManager.STATUS_RUNNING|DownloadManager.STATUS_PAUSED);
  try(Cursor c=dm.query(query)){
   while(c!=null&&c.moveToNext()){
    String uri=c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_URI));
    if(uri==null)continue;
    String name=Uri.parse(uri).getLastPathSegment();
    if(!("en_"+lang+".zip").equals(name)&&!(lang+"_en.zip").equals(name))continue;
    long done=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
    long size=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
    int state=c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
    String label="下载中";
    if(state==DownloadManager.STATUS_PENDING)label="排队中";
    if(state==DownloadManager.STATUS_PAUSED){
     switch(c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))){
      case DownloadManager.PAUSED_QUEUED_FOR_WIFI:label="等待 Wi-Fi";break;
      case DownloadManager.PAUSED_WAITING_FOR_NETWORK:label="等待网络";break;
      case DownloadManager.PAUSED_WAITING_TO_RETRY:label="网络中断，等待重试";break;
      default:label="系统已暂停";
     }
    }
    return new DownloadProgress(Math.max(0,done),size,label);
   }
  }catch(RuntimeException ignored){/* Some OEMs do not expose download rows. */}
  return null;
 }
}
