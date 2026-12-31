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
 void voiceModel(){
  Button b=new Button(this);box.addView(b,-1,-2);
  String label="中英日离线语音 · SenseVoice INT8";
  b.setEnabled(false);b.setText(label+" · 校验中");
  b.setOnClickListener(v->{b.setEnabled(false);b.setText(label+" · 下载中");
   new Thread(()->{boolean ok=Models.download(getApplicationContext());
    runOnUiThread(()->{b.setEnabled(!ok);b.setText(label+(ok?" · 已就绪":" · 重试下载"));});
   }).start();
  });
  new Thread(()->{
   boolean valid=false;try{valid=Models.verify(getApplicationContext());}catch(Exception ignored){}
   final boolean ok=valid;
   runOnUiThread(()->{b.setEnabled(!ok);b.setText(label+(ok?" · 已就绪":" · 下载 240 MB"));});
  }).start();
 }
 void model(String label,RemoteModel model){
  RemoteModelManager manager=RemoteModelManager.getInstance();
  Button b=new Button(this);box.addView(b,-1,-2);b.setText(label+" · 检查中");b.setEnabled(false);
  manager.isModelDownloaded(model).addOnCompleteListener(this,t->{boolean ok=t.isSuccessful()&&Boolean.TRUE.equals(t.getResult());b.setText(label+(ok?" · 已就绪":" · 下载"));b.setEnabled(!ok);});
  b.setOnClickListener(v->{b.setEnabled(false);b.setText(label+" · 下载中");manager.download(model,new DownloadConditions.Builder().build()).addOnCompleteListener(this,t->{b.setText(label+(t.isSuccessful()?" · 已就绪":" · 下载失败，点此重试"));b.setEnabled(!t.isSuccessful());});});
 }
 public void onCreate(Bundle state){
  super.onCreate(state);ScrollView scroll=new ScrollView(this);box=new LinearLayout(this);box.setOrientation(1);box.setPadding(48,120,48,120);scroll.addView(box);setContentView(scroll);
  TextView title=new TextView(this);title.setText("极简输入法  0.27\n");title.setTextSize(26);box.addView(title);
  TextView hint=new TextView(this);hint.setText("剪贴板历史仅保存在本机。输入法服务运行时收录系统允许读取的文本，跳过标记为敏感的内容。\n\n手写和翻译首次需下载模型，之后本地运行。中/日/英互译需对应翻译模型（中英互译需 zh、en 两个模型）。中英日语音共用 SenseVoice Small INT8，模型就绪后可离线识别。\n");box.addView(hint);
  button("1   在系统设置中启用",()->startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
  button("2   选择输入法",()->getSystemService(InputMethodManager.class).showInputMethodPicker());
  model("中文手写",chinese());model("中文翻译",new TranslateRemoteModel.Builder("zh").build());model("日语翻译",new TranslateRemoteModel.Builder("ja").build());model("英文翻译",new TranslateRemoteModel.Builder("en").build());
  voiceModel();
  button("允许语音使用麦克风",()->{if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==0)Toast.makeText(this,"已授权",0).show();else requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},1);});
  EditText test=new EditText(this);test.setHint("在这里试打");test.setSaveEnabled(false);box.addView(test,-1,-2);
 }
}
