package local.jijian.ime;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import com.google.mlkit.common.model.*;
import com.google.mlkit.nl.translate.*;
import com.google.mlkit.vision.digitalink.recognition.*;
public class Setup extends Activity {
 static DigitalInkRecognitionModel chinese(){return DigitalInkRecognitionModel.builder(DigitalInkRecognitionModelIdentifier.ZH_HANI_CN).build();}
 LinearLayout box;
 Button button(String label,Runnable action){Button b=new Button(this);b.setText(label);b.setOnClickListener(v->action.run());box.addView(b,-1,-2);return b;}
 private static ModelJob[] jobs;
 private final java.util.ArrayList<Runnable> renders=new java.util.ArrayList<>();
 void models(){
  if(jobs==null)jobs=new ModelJob[]{
   new ModelJob(this,"中文手写",chinese()),
   new ModelJob(this,"中文翻译",new TranslateRemoteModel.Builder("zh").build()),
   new ModelJob(this,"日语翻译",new TranslateRemoteModel.Builder("ja").build()),
   new ModelJob(this,"英文翻译",new TranslateRemoteModel.Builder("en").build()),
   new ModelJob(this,"中英日语音 · SenseVoice",null)
  };
  for(ModelJob job:jobs){
   Button action=button(job.title,job::start);
   action.setAllCaps(false);
   ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
   bar.setMax(1000);bar.setContentDescription(job.title+"下载进度");
   box.addView(bar,-1,-2);
   renders.add(()->{
    action.setText(job.title+" · "+job.status);action.setEnabled(!job.busy&&!job.ready);
    bar.setVisibility(job.busy?android.view.View.VISIBLE:android.view.View.GONE);
    bar.setIndeterminate(job.progress<0);
    if(job.progress>=0)bar.setProgress(job.progress);
   });
  }
 }
 @Override protected void onStart(){
  super.onStart();
  for(int i=0;i<jobs.length;i++){
   ModelJob job=jobs[i];job.observe(renders.get(i));
   if(!job.busy&&(!job.ready||i==jobs.length-1))job.check();
  }
 }
 @Override protected void onStop(){
  for(ModelJob job:jobs)job.observe(null);
  super.onStop();
 }
 public void onCreate(Bundle state){
  super.onCreate(state);ScrollView scroll=new ScrollView(this);box=new LinearLayout(this);box.setOrientation(1);box.setPadding(48,120,48,120);scroll.addView(box);setContentView(scroll);
  TextView title=new TextView(this);title.setText("极简输入法  0.34\n");title.setTextSize(26);box.addView(title);
  TextView hint=new TextView(this);hint.setText("剪贴板历史仅保存在本机。输入法服务运行时收录系统允许读取的文本，跳过标记为敏感的内容。\n\n手写和翻译首次需下载模型，之后本地运行。中/日/英互译需对应翻译模型（中英互译需 zh、en 两个模型）。中英日语音共用 SenseVoice Small INT8，模型就绪后可离线识别。语音下载失败时会尝试 HF 镜像，并校验文件。\n");box.addView(hint);
  button("1   在系统设置中启用",()->startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
  button("2   选择输入法",()->getSystemService(InputMethodManager.class).showInputMethodPicker());
  models();
  button("允许语音使用麦克风",()->{if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==0)Toast.makeText(this,"已授权",0).show();else requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},1);});
  stats=new TextView(this);stats.setPadding(10,20,10,20);box.addView(stats);
  button("导出加密备份 · 保留密钥标记",()->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,"clips.jjb"),74));
  button("导入极简剪贴板备份 · JSON / TXT / JJB",()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),71));
  button("导出剪贴板 · JSON 保留换行",()->exportClips(true));
  button("导出剪贴板 · TXT 空行分条",()->exportClips(false));
  EditText test=new EditText(this);test.setHint("在这里试打");test.setSaveEnabled(false);box.addView(test,-1,-2);
 }

 void exportClips(boolean json){
  new android.app.AlertDialog.Builder(this).setMessage("将导出全部剪贴板明文，可能包含密码。请保存到可信位置。TXT 用空行分条，保留普通换行。条目本身含空行请用 JSON。")
   .setNegativeButton("取消",null).setPositiveButton("选择位置",(d,w)->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(json?"application/json":"text/plain").putExtra(Intent.EXTRA_TITLE,json?"clips.json":"clips.txt"),json?72:73)).show();
 }
 TextView stats;
 static final java.util.concurrent.ExecutorService transfers=java.util.concurrent.Executors.newSingleThreadExecutor();
 protected void onResume(){super.onResume();updateStats();}
 void updateStats(){
  transfers.execute(()->{
   try(Clips store=new Clips(this)){
    long n=Clips.count(store.getReadableDatabase());
    String size=android.text.format.Formatter.formatFileSize(this,getDatabasePath("clips.db").length());
    String msg="剪贴板 "+n+" 条 · 数据库 "+size+"  "+store.warning();
    runOnUiThread(()->stats.setText(msg));
   }catch(Exception e){runOnUiThread(()->stats.setText("无法读取剪贴板，请检查存储空间"));}
  });
 }
 protected void onActivityResult(int code,int status,Intent result){
  super.onActivityResult(code,status,result);
  if(code<71||code>74||status!=RESULT_OK||result==null||result.getData()==null)return;
  if(code==74)password(code,result.getData());else transfer(code,result.getData(),null);
 }
 void password(int code,android.net.Uri uri){
  LinearLayout layout=new LinearLayout(this);layout.setOrientation(1);
  EditText first=new EditText(this),second=new EditText(this);
  for(EditText e:new EditText[]{first,second}){
   e.setInputType(129);e.setSaveEnabled(false);e.setImportantForAutofill(8);layout.addView(e);
  }
  first.setHint("备份密码");second.setHint("再次输入密码");if(code==71)second.setVisibility(8);
  android.app.AlertDialog d=new android.app.AlertDialog.Builder(this).setTitle(code==71?"解密备份":"设置密码（遗忘无法找回）").setView(layout).setNegativeButton("取消",null).setPositiveButton("确定",null).create();
  d.show();d.getButton(-1).setOnClickListener(v->{
   if(first.length()<8){first.setError("至少 8 个字符");return;}
   if(code!=71&&!android.text.TextUtils.equals(first.getText(),second.getText())){second.setError("两次密码不一致");return;}
   char[] pwd=new char[first.length()];first.getText().getChars(0,pwd.length,pwd,0);first.setText("");second.setText("");d.dismiss();transfer(code,uri,pwd);
  });
 }
 void transfer(int code,android.net.Uri uri,char[] pwd){
  transfers.execute(()->{
   String msg;
   try(Clips store=new Clips(this)){
    Archive a=new Archive(store,uri);msg=code==71?a.load(pwd):a.save(code,pwd);
   }catch(Archive.NeedPassword e){runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())password(code,uri);});return;}
   catch(Exception e){msg=code==71?"未导入，请检查密码、文件和剩余空间":"写入或校验失败，请勿使用本次备份";}
   finally{if(pwd!=null)java.util.Arrays.fill(pwd,(char)0);}
   String message=msg;
   runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()){updateStats();new android.app.AlertDialog.Builder(this).setMessage(message).setPositiveButton("确定",null).show();}});
  });
 }
}
