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
  TextView title=new TextView(this);title.setText("极简输入法  0.28\n");title.setTextSize(26);box.addView(title);
  TextView hint=new TextView(this);hint.setText("剪贴板历史仅保存在本机。输入法服务运行时收录系统允许读取的文本，跳过标记为敏感的内容。\n\n手写和翻译首次需下载模型，之后本地运行。中/日/英互译需对应翻译模型（中英互译需 zh、en 两个模型）。中英日语音共用 SenseVoice Small INT8，模型就绪后可离线识别。语音下载失败时会尝试 HF 镜像，并校验文件。\n");box.addView(hint);
  button("1   在系统设置中启用",()->startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
  button("2   选择输入法",()->getSystemService(InputMethodManager.class).showInputMethodPicker());
  models();
  button("允许语音使用麦克风",()->{if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==0)Toast.makeText(this,"已授权",0).show();else requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},1);});
  EditText test=new EditText(this);test.setHint("在这里试打");test.setSaveEnabled(false);box.addView(test,-1,-2);
 }
}
