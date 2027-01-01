package local.jijian.ime;
import android.inputmethodservice.InputMethodService;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import android.text.InputType;
import java.util.*;
import java.util.concurrent.*;
import com.google.mlkit.nl.translate.*;

public class Keyboard extends InputMethodService {
 final Words words=new Words();
 final ExecutorService db=Executors.newSingleThreadExecutor();
 Clips clips;
 Voice voice;
 boolean japanese;int dir=0;
 static final String[] DIR_SRC={"zh","zh","ja","en"},DIR_DST={"ja","en","zh","zh"},DIR_LABEL={"中→日","中→英","日→中","英→中"};
 String voicePartial="";
 TextView heard;
 Translator translator,cachedTranslator;
 int cachedDirection=-1;
 final android.os.Handler cacheHandler=new android.os.Handler(android.os.Looper.getMainLooper());
 final Runnable releaseTranslator=()->{
  if(translator==null&&cachedTranslator!=null){cachedTranslator.close();cachedTranslator=null;}
 };
 int session;
 final ClipboardManager.OnPrimaryClipChangedListener clipboardListener=this::capture;
 void clipTask(Runnable job){
  db.execute(()->{try{job.run();}catch(RuntimeException e){
   cacheHandler.post(()->toast(e instanceof android.database.sqlite.SQLiteFullException?"存储空间不足，剪贴板写入失败":"剪贴板操作失败，请检查空间后重试"));
  }});
 }
 Runnable pendingPaste;long pendingId;
 void cancelPaste(){if(pendingPaste!=null)cacheHandler.removeCallbacks(pendingPaste);pendingPaste=null;}
 void tapClip(long id,String text,TextView body){
  if(pendingPaste!=null&&pendingId==id){
   cancelPaste();int token=session;
   clipTask(()->{
    boolean marked=clips.marked(id);
    cacheHandler.post(()->{
     if(token!=session||!body.isAttachedToWindow())return;
     PopupMenu menu=new PopupMenu(this,body);
     menu.getMenu().add(marked?"取消密钥标记":"标记为密钥").setOnMenuItemClickListener(mi->{
      clipTask(()->clips.mark(id,text,marked?0:1));offset=0;refresh();return true;
     });menu.show();
    });
   });return;
  }
  if(pendingPaste!=null){Runnable old=pendingPaste;cancelPaste();old.run();}
  pendingId=id;int token=session;
  pendingPaste=()->{pendingPaste=null;if(token==session&&panel.equals("clips")&&!multi)send(text);};
  cacheHandler.postDelayed(pendingPaste,ViewConfiguration.getDoubleTapTimeout());
 }
 void capture(){
  if(secret||db.isShutdown())return;
  ClipData clip=Clips.current(this);if(clip==null)return;
  clipTask(()->clips.capture(clip));
 }
 void toast(String text){Toast.makeText(this,text,Toast.LENGTH_SHORT).show();}
 void settings(){startActivity(new Intent(this,Setup.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
 void listen(){listen(null);}
 void listen(String forceLang){
  if(voice!=null)return;
  if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=0){toast("请点击允许语音使用麦克风");settings();return;}
  final String lang=forceLang!=null?forceLang:(japanese?"ja":en?"en":"cn");
  if(!Voice.ready(this,lang)){toast("请先在设置页下载 SenseVoice 语音模型");settings();return;}
  int token=session;
  voice=new Voice(this,lang,new Voice.Callbacks(){
   public void onPartial(String s){if(token==session&&voice!=null&&!s.equals(voicePartial)){voicePartial=s;if(heard!=null)heard.setText(s.isEmpty()?"正在听…":s);}}
   public void onResult(String s){if(token==session)send(s);}
   public void onError(String s){if(token==session)toast(s);}
   public void onDone(){if(token==session){voice=null;voicePartial="";draw();}}
  });
  voicePartial="正在启动麦克风…";
  voice.start();
 }
 void switchPanel(String name){
  flush();suggests=null;panel=name;
  if(name.equals("keys"))numeric=false;
  if(name.equals("clips")){clipTask(clips::remind);capture();refresh();}else draw();
 }
 void topBar(){
  LinearLayout r=row();
  boolean keys=panel.equals("keys"),ink=panel.equals("ink"),num=panel.equals("num");
  if(!secret)keyw(r,"剪贴板",()->switchPanel("clips"),1.5f);
  if(!secret&&!ink)key(r,"手写",()->switchPanel("ink"));
  if(!keys&&!ink)key(r,"26键",()->switchPanel("keys"));
  if(!keys&&!ink&&!num)key(r,"数字",()->switchPanel("num"));
  if(num||panel.equals("faces"))key(r,"符号",()->switchPanel("sym"));
  if(num&&!secret)holdVoice(key(r,"🎙",()->toast("按住说话")),null);
  if(!secret&&!drafting)key(r,"文字编辑",()->{acceptInk();flush();editReturn=panel;selecting=false;panel="editor";draw();});
  if(!secret&&!drafting)key(r,"翻译",()->{
   flush();InputConnection ic=getCurrentInputConnection();CharSequence v=ic==null?null:ic.getSelectedText(0);
   dir=japanese?2:3;beginDraft(-1,v==null?"":v.toString());
  });
  if(!secret&&(!drafting||editing>=0)&&!panel.equals("faces"))keyw(r,"☺",()->switchPanel("faces"),.85f).setContentDescription("表情");
  keyw(r,"⌄",()->requestHideSelf(0),.85f).setContentDescription("收起键盘");
  for(int i=0;i<r.getChildCount();i++){
   TextView t=(TextView)r.getChildAt(i);
   ((LinearLayout.LayoutParams)t.getLayoutParams()).weight=1;
   t.setGravity(Gravity.CENTER);t.setHorizontallyScrolling(false);t.setMaxLines(1);t.setPadding(0,0,0,0);
   t.setAutoSizeTextTypeUniformWithConfiguration(6,t.length()==1?20:t.length()==4?12:14,1,2);
  }

 }
 Pad activePad;
 LinearLayout inkChoices,inkTools;
 String inkText="";
 InputConnection inkHost;
 int penCursor;
 void markInkPosition(){
  inkHost=getCurrentInputConnection();penCursor=draftCursor;
 }
 void finishInk(){
  inkText="";inkHost=null;
  if(activePad!=null)activePad.clearInk();
  if(inkChoices!=null){inkChoices.removeAllViews();inkChoices.setVisibility(View.GONE);inkTools.setVisibility(View.VISIBLE);}
 }
 void acceptInk(){
  String s=inkText;
  boolean valid=drafting?penCursor==draftCursor:inkHost!=null&&inkHost==getCurrentInputConnection();
  finishInk();
  if(valid&&!s.isEmpty())send(s);
 }
 void handwriting(){
  topBar();
  inkTools=(LinearLayout)root.getChildAt(root.getChildCount()-1);
  LinearLayout choices=inkChoices=row();choices.setVisibility(View.GONE);
  Pad pad=activePad=new Pad(this,items->{
   if(choices!=inkChoices||!choices.isAttachedToWindow())return;
   choices.removeAllViews();suggests=null;
   if(items.isEmpty()){return;}
   inkText=items.get(0);
   inkTools.setVisibility(View.GONE);choices.setVisibility(View.VISIBLE);
   int count=items.get(0).length()>3?2:items.get(0).length()>1?4:6;
   for(int i=0;i<Math.min(count,items.size());i++){
    String s=items.get(i);
    smallKey(choices,s,()->{inkText=s;acceptInk();}).setAutoSizeTextTypeUniformWithConfiguration(9,18,1,2);
   }
  });
  LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.HORIZONTAL);
  body.addView(pad,new LinearLayout.LayoutParams(0,-1,84));
  LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
  body.addView(col,new LinearLayout.LayoutParams(0,-1,16));
  Runnable erase=()->{
   boolean pending=pad.hasInk();
   finishInk();
   if(!pending)back();
  };
  repeat(keyv(col,"⌫",erase),erase);
  for(String s:new String[]{"，","。","@","？","！"}){
   final String p=s;slideCursor(keyv(col,p,()->{send(p);suggests=null;draw();}));
  }
  root.addView(body,-1,dp(5*height()));
  LinearLayout foot=row();
  keyw(foot,"符",()->{panel="sym";draw();},1f);
  keyw(foot,"123",()->{panel="num";draw();},1f);
  spaceKey(foot,2.2f,()->{send(" ");suggests=null;draw();});
  keyw(foot,"26键",()->{panel="keys";draw();},1.2f);
  keyw(foot,drafting?"↵":"发送",()->{acceptInk();if(!raw.isEmpty())choose(raw,raw.length());else if(drafting)send("\n");else if(!sendDefaultEditorAction(true))sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);},1.3f);
 }
 void translate(){
  if(!raw.isEmpty()){flush();draw();}
  if(!drafting)return;
  String text=draftText;if(text.trim().isEmpty()){toast("请输入要翻译的文字");return;}
  if(translator!=null)return;
  cacheHandler.removeCallbacks(releaseTranslator);
  if(cachedTranslator==null||cachedDirection!=dir){
   releaseTranslator.run();
   cachedTranslator=Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(DIR_SRC[dir]).setTargetLanguage(DIR_DST[dir]).build());
   cachedDirection=dir;
  }
  Translator job=cachedTranslator;
  translator=job;toast("正在本机翻译");
  job.translate(text).addOnCompleteListener(t->{
   if(translator!=job)return;translator=null;cacheHandler.postDelayed(releaseTranslator,60000);
   if(!t.isSuccessful()){toast("翻译失败，请检查对应翻译模型是否已下载");return;}
   if(!drafting||!draftText.equals(text)||!raw.isEmpty()){toast("原文已修改，请重新翻译");return;}
   String output=t.getResult();root.removeAllViews();LinearLayout buttons=row();
   key(buttons,"改原文",this::draw);key(buttons,"复制",()->{getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("翻译",output));toast("已复制");});key(buttons,"取消",()->{reset();draw();});
   ScrollView sc=new ScrollView(this);TextView preview=new TextView(this);preview.setText(output);preview.setTextSize(20);preview.setTextColor(0xff173657);preview.setPadding(30,24,30,24);sc.addView(preview);root.addView(sc,-1,dp(5*height()));
  });
 }
 Map<String,Integer> lookup(){if(nine)return words.t9(raw);return japanese?words.japanese(raw):words.choices(raw);}
 LinearLayout root;
 FrameLayout host;
 String raw="",query="",panel="keys";
 boolean en,shift,numeric,secret,multi,confirm,nine;
 List<String> suggests;
 
 int offset,request,start;
 long editing;
 boolean drafting;
 String draftText="";
 int draftCursor;
 TextView draftBox;
 Map<Long,String> rows=new LinkedHashMap<>(),selected=new LinkedHashMap<>();
 public void onCreate(){
  super.onCreate();clips=new Clips(this);
  getSystemService(ClipboardManager.class).addPrimaryClipChangedListener(clipboardListener);
  new Thread(()->{words.load(getApplicationContext());new android.os.Handler(getMainLooper()).post(()->{if(root!=null&&!raw.isEmpty()){start=0;candidates();}});},"dictionary").start();
 }
 public void onDestroy(){if(host!=null)host.removeCallbacks(hideLandMenu);getSystemService(ClipboardManager.class).removePrimaryClipChangedListener(clipboardListener);reset();cacheHandler.removeCallbacks(releaseTranslator);releaseTranslator.run();db.execute(clips::close);db.shutdown();super.onDestroy();}
 public void onConfigurationChanged(android.content.res.Configuration c){
  super.onConfigurationChanged(c);glyphs.evictAll();
  Window w=getWindow()==null?null:getWindow().getWindow();
  if(w!=null)w.setLayout(WindowManager.LayoutParams.MATCH_PARENT,land()?WindowManager.LayoutParams.MATCH_PARENT:WindowManager.LayoutParams.WRAP_CONTENT);
  if(root!=null)draw();
 }
 public void onConfigureWindow(Window win,boolean isFullscreen,boolean isCandidatesOnly){
  super.onConfigureWindow(win,isFullscreen,isCandidatesOnly);
  if(land())win.setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.MATCH_PARENT);
 }
 public View onCreateInputView(){
  host=new FrameLayout(this){
   protected void onMeasure(int w,int h){
    super.onMeasure(w,h);
    if(land()||root==null||voice!=null)return;
    View strip=panel.equals("ink")?null:candidateStrip;
    if(strip==null)return;
    int extra=dp(height())*(panel.equals("ink")?1:2);
    if(strip.getVisibility()!=GONE)extra-=strip.getMeasuredHeight();
    setMeasuredDimension(getMeasuredWidth(),resolveSize(getMeasuredHeight()+Math.max(0,extra),h));
   }
   protected void onLayout(boolean changed,int l,int t,int r,int b){
    super.onLayout(changed,l,t,r,b);
    if(this==host&&land())landChromeUpdate();
   }
  };
  root=new LinearLayout(this){
   protected void onMeasure(int w,int h){
    super.onMeasure(w,land()?MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED):h);
   }
  };root.setOrientation(1);root.setBackgroundColor(0xffe2e7ed);root.setPadding(dp(2),dp(3),dp(2),dp(4));
  host.addView(root,new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,FrameLayout.LayoutParams.WRAP_CONTENT));
  draw();return host;
 }
 public boolean onEvaluateFullscreenMode(){return false;}
 void reset(){cancelPaste();stopRepeat();finishInk();category=0;session++;if(voice!=null){voice.close();voice=null;}voicePartial="";if(translator!=null){translator.close();translator=null;cachedTranslator=null;}request++;raw=query="";suggests=null;drafting=false;draftText="";draftCursor=0;draftBox=null;panel="keys";selected.clear();rows.clear();offset=start=0;multi=confirm=shift=false;}
 public void onFinishInputView(boolean finishing){if(host!=null)host.removeCallbacks(hideLandMenu);landMenu=landAdjust=false;reset();if(root!=null)root.removeAllViews();super.onFinishInputView(finishing);}
 public void onStartInputView(EditorInfo info,boolean restarting){
  super.onStartInputView(info,restarting);reset();int c=info.inputType&15,v=info.inputType&4080;
  secret=(c==1&&(v==128||v==144||v==224))||(c==2&&v==16)||(info.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0;
  numeric=c==2||c==3||c==4;if(numeric)panel="num";en=secret||v==InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS||v==InputType.TYPE_TEXT_VARIATION_URI;rememberMode=!secret&&!numeric&&!en;
  if(en)japanese=false;
  if(rememberMode){
   SharedPreferences p=getSharedPreferences("layout",0);
   panel=p.getString("panel","keys");en=p.getBoolean("en",false);japanese=p.getBoolean("ja",false);
  }
  draw();
 }
 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 GradientDrawable roundField(){GradientDrawable g=new GradientDrawable();g.setCornerRadius(dp(16));g.setColor(0xffffffff);g.setStroke(dp(1),0xffc9d4e0);return g;}
 int height(){return land()?34:47;}
 LinearLayout row(){LinearLayout r=new LinearLayout(this);root.addView(r,-1,dp(height()));return r;}
 TextView key(LinearLayout r,String label,Runnable action){
  boolean caps=label.equals("⇧")||label.equals("⬆");
  boolean icon=caps||label.equals("↵")||label.equals("↶")||label.equals("⌄");
  TextView t=icon?new TextView(this){
   final android.graphics.Paint ink=new android.graphics.Paint(1);
   final android.graphics.Path path=new android.graphics.Path();
   protected void onDraw(android.graphics.Canvas c){
    float u=Math.min(getWidth()/34f,getHeight()/34f)*(label.equals("↵")?.75f:1f);
    ink.setColor(label.equals("↶")?0xff60656d:label.equals("⬆")?0xff19283a:0xff8b9aa8);ink.setStyle(android.graphics.Paint.Style.STROKE);
    ink.setStrokeWidth((caps?1.25f:1.9f)*u);ink.setStrokeCap(android.graphics.Paint.Cap.ROUND);
    ink.setStrokeJoin(android.graphics.Paint.Join.ROUND);
    c.save();c.translate(getScrollX()+getWidth()/2f,getScrollY()+getHeight()/2f);path.reset();
    if(caps){
     if(label.equals("⬆"))ink.setStyle(android.graphics.Paint.Style.FILL_AND_STROKE);
     path.moveTo(0,-10*u);path.lineTo(10.5f*u,0);path.lineTo(5*u,0);path.lineTo(5*u,10*u);
     path.lineTo(-5*u,10*u);path.lineTo(-5*u,0);path.lineTo(-10.5f*u,0);path.close();
    }else if(label.equals("⌄")){
     path.moveTo(-10*u,-4*u);path.lineTo(0,5*u);path.lineTo(10*u,-4*u);
    }else{
     float y=label.equals("↵")?4*u:-4*u;
     c.drawLine(-11*u,y,-5*u,y-6*u,ink);
     c.drawLine(-11*u,y,-5*u,y+6*u,ink);
     if(y>0){c.drawLine(-11*u,y,11*u,y,ink);c.drawLine(11*u,y,11*u,-8*u,ink);}
     else{path.moveTo(-11*u,y);path.lineTo(5*u,y);path.quadTo(11*u,y,11*u,3*u);path.lineTo(11*u,8*u);}
    }
    c.drawPath(path,ink);c.restore();
   }
  }:new TextView(this);
  if(icon)t.setContentDescription(label.equals("↵")?"回车":label);
  t.setText(icon?" ":label);t.setTextSize(label.length()==1?19:14);t.setTextColor(0xff19283a);t.setGravity(17);t.setSingleLine();
  GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(dp(7));bg.setColor(0xfffdfefe);
  t.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x441060ba),bg,null));
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,1);p.setMargins(dp(2),dp(2),dp(2),dp(2));r.addView(t,p);t.setOnClickListener(v->action.run());return t;
 }
 void send(String s){
  if(!inkText.isEmpty())acceptInk();
  if(drafting){int c=Math.max(0,Math.min(draftCursor,draftText.length()));draftText=draftText.substring(0,c)+s+draftText.substring(c);draftCursor=c+s.length();showDraft();}
  else if(getCurrentInputConnection()!=null)getCurrentInputConnection().commitText(s,1);
 }
 // IME windows cannot rely on taking focus from the host editor.
 class DraftField extends TextView {
  final android.graphics.Paint caret=new android.graphics.Paint();
  float down,last;boolean dragging;
  DraftField(){
   super(Keyboard.this);
   setTextSize(16);setTextColor(0xff19334a);setHintTextColor(0xff697f93);
   setHint(editing<0?"输入原文":editing==0?"搜索内容":"编辑内容");
   setPadding(dp(10),dp(7),dp(10),dp(7));setBackground(roundField());
   setGravity(Gravity.TOP|Gravity.START);setMaxLines(land()?2:5);
   caret.setColor(0xff1474e8);caret.setStrokeWidth(dp(2));
  }
  protected void onDraw(android.graphics.Canvas canvas){
   super.onDraw(canvas);
   android.text.Layout l=getLayout();if(l==null)return;
   int c=Math.min(draftCursor,getText().length()),line=l.getLineForOffset(c);
   float x=getTotalPaddingLeft()+l.getPrimaryHorizontal(c);
   int y=getTotalPaddingTop();
   canvas.drawLine(x,y+l.getLineTop(line),x,y+l.getLineBottom(line),caret);
  }
  public boolean onTouchEvent(MotionEvent e){
   float y=e.getY();
   switch(e.getActionMasked()){
    case MotionEvent.ACTION_DOWN:down=last=y;dragging=false;break;
    case MotionEvent.ACTION_MOVE:
     dragging|=Math.abs(y-down)>ViewConfiguration.get(getContext()).getScaledTouchSlop();
     if(dragging && getLayout()!=null){
      int max=Math.max(0,getLayout().getHeight()+getPaddingTop()+getPaddingBottom()-getHeight());
      scrollTo(0,Math.max(0,Math.min(max,getScrollY()+Math.round(last-y))));
      last=y;
     }
     break;
    case MotionEvent.ACTION_UP:
     if(!dragging){finishInk();
      draftCursor=clamp(getOffsetForPosition(e.getX(),y),0,draftText.length());
      if(draftCursor>0&&draftCursor<draftText.length()&&Character.isLowSurrogate(draftText.charAt(draftCursor)))draftCursor--;
      invalidate();
     }
   }
   return true;
  }
 }
 void showDraft(){
  TextView box=draftBox;if(box==null)return;
  draftCursor=Math.max(0,Math.min(draftCursor,draftText.length()));
  if(!android.text.TextUtils.equals(box.getText(),draftText))box.setText(draftText);
  box.invalidate();
  box.post(()->{if(box==draftBox)box.bringPointIntoView(draftCursor);});
 }
 void draftHeader(){
  draftBox=new DraftField();root.addView(draftBox,-1,-2);showDraft();
  LinearLayout r=row();
  for(int d:editing<0?new int[]{-1,1}:new int[]{-1,-2,2,1}){
   Runnable step=()->{
    if(Math.abs(d)==1){moveCursor(d);return;}
    acceptInk();flush();
    android.text.Layout l=draftBox==null?null:draftBox.getLayout();if(l==null)return;
    int c=Math.min(draftCursor,l.getText().length()),line=l.getLineForOffset(c)+d/2;
    if(line>=0&&line<l.getLineCount()){draftCursor=l.getOffsetForHorizontal(line,l.getPrimaryHorizontal(c));showDraft();}
   };
   repeat(key(r,d==-1?"◀":d==1?"▶":d==-2?"▲":"▼",step),step);
  }
  if(editing<0){
   keyw(r,DIR_LABEL[dir],()->{if(translator==null){flush();dir=(dir+1)%4;draw();}},1.6f);
   key(r,"粘贴",()->{
    ClipData clip=Clips.current(this);
    CharSequence text=clip==null||clip.getItemCount()==0?null:clip.getItemAt(0).getText();
    if(text==null)toast("剪贴板为空");else{flush();send(text.toString());draw();}
   });
   key(r,"翻译",this::translate);key(r,"返回",()->{reset();draw();});
  }else{
   key(r,editing==0?"搜索":"保存",()->finishDraft(true));key(r,"取消",()->finishDraft(false));
  }
 }
 void back(){
  if(suggests!=null&&candidateStrip!=null)candidateStrip.setVisibility(View.GONE);
  suggests=null;
  if(!raw.isEmpty()){raw=raw.substring(0,raw.length()-1);start=0;candidates();}
  else if(drafting){if(draftCursor>0){int b0=boundary(-1);draftText=draftText.substring(0,b0)+draftText.substring(draftCursor);draftCursor=b0;showDraft();}}
  else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
 }
 void choose(String text,int count){send(text);raw=raw.substring(count);start=0;suggests=raw.isEmpty()&&!drafting?words.next(text):null;draw();}
 TextView smallKey(LinearLayout r,String label,Runnable action){TextView t=key(r,label,action);t.setTextSize(15);return t;}
 LinearLayout candidateStrip;
 final Deque<Integer> previous=new ArrayDeque<>();
 void fixed(TextView t,int w){
  LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)t.getLayoutParams();
  p.width=Math.max(1,w-2*dp(2));p.weight=0;t.setLayoutParams(p);
 }
 final android.graphics.Paint glyphPaint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
 final android.util.LruCache<Integer,Boolean> glyphs=new android.util.LruCache<>(4096);
 boolean renderable(String word){
  for(int i=0;i<word.length();){
   int cp=word.codePointAt(i);i+=Character.charCount(cp);
   Boolean ok=glyphs.get(cp);
   if(ok==null){ok=cp!=0xfffd&&cp!=0x25a1&&glyphPaint.hasGlyph(new String(Character.toChars(cp)));glyphs.put(cp,ok);}
   if(!ok)return false;
  }
  return true;
 }
 void candidates(){
  if(candidateStrip==null)return;
  candidateStrip.removeAllViews();
  candidateStrip.setVisibility(raw.isEmpty()?View.GONE:View.VISIBLE);
  if(start==0)previous.clear();
  if(raw.isEmpty())return;
  Map<String,Integer> found=lookup();List<String> list=new ArrayList<>();
  for(String word:found.keySet())if(renderable(word))list.add(word);
  if(start>=list.size()){start=0;previous.clear();}
  int width=candidateStrip.getWidth();
  if(width<=0)width=(land()?root.getLayoutParams().width:screenWidth())-2*dp(2);
  int nav=Math.min(dp(38),width/6),limit=width-nav;
  android.text.TextPaint paint=new android.text.TextPaint();
  paint.setTextSize(android.util.TypedValue.applyDimension(2,16,getResources().getDisplayMetrics()));
  int pos=start;
  for(int line=0;line<2;line++){
   LinearLayout r=new LinearLayout(this);candidateStrip.addView(r,-1,dp(height()));
   int left=limit;
   if(line==0){
    if(!previous.isEmpty()){
     fixed(key(r,"‹",()->{start=previous.pop();candidates();}),nav);left-=nav;
    }
    int rw=Math.min(left,Math.max(dp(42),(int)Math.ceil(paint.measureText(raw))+dp(14)));
    if(left-rw<dp(42))rw=left;
    TextView code=smallKey(r,raw,()->choose(raw,raw.length()));fixed(code,rw);
    code.setSingleLine(false);code.setMaxLines(2);code.setHorizontallyScrolling(false);
    code.setAutoSizeTextTypeUniformWithConfiguration(5,15,1,1);left-=rw;
   }
   while(pos<list.size()){
    String word=list.get(pos);
    int w=Math.min(limit,Math.max(dp(38),(int)Math.ceil(paint.measureText(word))+dp(14)));
    if(w>left)break;
    TextView t=smallKey(r,word,()->choose(word,found.get(word)));fixed(t,w);
    t.setAutoSizeTextTypeUniformWithConfiguration(5,16,1,1);
    left-=w;pos++;
   }
   r.addView(new View(this),left,1);
   if(line==0)fixed(key(r,"×",()->{raw="";start=0;candidates();}),nav);
   else if(pos<list.size()){int next=pos;fixed(key(r,"›",()->{previous.push(start);start=next;candidates();}),nav);}
  }
 }
 int boundary(int dir){
  android.icu.text.BreakIterator it=android.icu.text.BreakIterator.getCharacterInstance();
  it.setText(draftText);return dir>0?it.following(draftCursor):it.preceding(draftCursor);
 }
 void moveCursor(int dir){
  finishInk();
  if(drafting){
   if(dir>0?draftCursor<draftText.length():draftCursor>0)draftCursor=boundary(dir);
   showDraft();return;
  }
  InputConnection ic=getCurrentInputConnection();if(ic==null)return;
  int code=dir>0?KeyEvent.KEYCODE_DPAD_RIGHT:KeyEvent.KEYCODE_DPAD_LEFT;
  ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,code));
  ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,code));
 }
 void slideCursor(TextView t){
  t.setOnTouchListener(new View.OnTouchListener(){
   float x0;int last;boolean moved;
   public boolean onTouch(View v,MotionEvent e){
    switch(e.getActionMasked()){
     case MotionEvent.ACTION_DOWN:x0=e.getRawX();last=0;moved=false;v.setPressed(true);return true;
     case MotionEvent.ACTION_CANCEL:v.setPressed(false);return true;
     case MotionEvent.ACTION_UP:
      v.setPressed(false);
      if(!moved&&Math.abs(e.getRawX()-x0)<dp(18)&&e.getY()>-dp(8)&&e.getY()<v.getHeight()+dp(8))v.performClick();
      return true;
     case MotionEvent.ACTION_MOVE:
      int n=(int)((e.getRawX()-x0)/dp(18));
      if(n!=last){moved=true;v.setPressed(false);v.cancelLongPress();}
      while(last!=n){int step=n>last?1:-1;moveCursor(step);last+=step;}
    }
    return true;
   }
  });
 }
 void letter(LinearLayout r,String s){
  TextView t=key(r,shift?s.toUpperCase(Locale.ROOT):s,()->{
   String out=shift?s.toUpperCase(Locale.ROOT):s;
   if(!numeric&&!en){if(raw.length()<64)raw+=out;start=0;suggests=null;
    candidates();}
   else{send(out);suggests=null;if(shift){shift=false;draw();}}
  });
  slideCursor(t);
 }
 void line(String chars){LinearLayout r=row();for(char ch:chars.toCharArray())letter(r,String.valueOf(ch));}
 void punct(LinearLayout row,String label,Runnable action,float weight){
  TextView t=keyw(row,label,action,weight);
  android.graphics.Rect b=new android.graphics.Rect();
  t.getPaint().getTextBounds(label,0,label.length(),b);
  android.graphics.Paint.FontMetrics f=t.getPaint().getFontMetrics();
  int dx=Math.round(t.getPaint().measureText(label)-2*b.exactCenterX());
  int dy=Math.round(f.ascent+f.descent-2*b.exactCenterY());
  t.setIncludeFontPadding(false);t.setPadding(Math.max(dx,0),Math.max(dy,0),Math.max(-dx,0),Math.max(-dy,0));
 }
 TextView keyw(LinearLayout r,String label,Runnable action,float w){
  TextView t=key(r,label,action);
  LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)t.getLayoutParams();p.weight=w;t.setLayoutParams(p);return t;
 }
 static class SpaceKey extends TextView{
  SpaceKey(Context c){super(c);}
  @Override protected void onDraw(android.graphics.Canvas cv){
   super.onDraw(cv);
   float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;
   android.graphics.Paint p=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
   p.setColor(0xff8b9aa8);p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(h*0.04f);p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
   float cx=w/2f;float top=h*0.18f;float bw=h*0.078f;float mh=h*0.30f;
   cv.drawRoundRect(new android.graphics.RectF(cx-bw,top,cx+bw,top+mh),bw,bw,p);
   cv.drawArc(new android.graphics.RectF(cx-bw*1.9f,top+mh*0.55f,cx+bw*1.9f,top+mh*1.45f),15,150,false,p);
   cv.drawLine(cx,top+mh*1.25f,cx,top+mh*1.55f,p);
   android.graphics.Path path=new android.graphics.Path();
   float y2=h*0.80f;float half=w*0.11f;
   path.moveTo(cx-half,y2-h*0.09f);path.lineTo(cx-half,y2);path.lineTo(cx+half,y2);path.lineTo(cx+half,y2-h*0.09f);
   cv.drawPath(path,p);
  }
 }
 TextView spaceKey(LinearLayout r,float w,Runnable action){
  SpaceKey t=new SpaceKey(this);
  GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(dp(7));bg.setColor(0xfffdfefe);
  t.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x441060ba),bg,null));
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,w);p.setMargins(dp(2),dp(2),dp(2),dp(2));
  r.addView(t,p);
  t.setOnClickListener(v->action.run());
  t.setContentDescription("空格");if(!secret)holdVoice(t,"sym".equals(panel)||"ink".equals(panel)?"cn":null);
  return t;
 }
 void holdVoice(TextView t,String lang){
  t.setOnLongClickListener(v->{
   if(voice!=null)return true;
   acceptInk();flush();listen(lang);
   if(voice!=null){
    FrameLayout overlay=new FrameLayout(this);overlay.setBackgroundColor(0xffe2e7ed);
    heard=new TextView(this);heard.setGravity(17);heard.setTextSize(20);heard.setTextColor(0xff163a5f);
    heard.setText("正在听 · 松开结束");overlay.addView(heard,-1,-1);
    host.addView(overlay,-1,-1);
   }
   return true;
  });
  t.setOnTouchListener((v,e)->{
   if(voice!=null){
    if(e.getActionMasked()==MotionEvent.ACTION_UP){voice.stop();if(heard!=null)heard.setText("识别中…");}
    if(e.getActionMasked()==MotionEvent.ACTION_CANCEL){session++;voice.close();voice=null;draw();}
   }
   return false;
  });
 }
 TextView keyv(LinearLayout col,String label,Runnable action){
  TextView t=new TextView(this);t.setText(label);t.setTextSize(label.length()==1?19:14);t.setTextColor(0xff19283a);t.setGravity(17);t.setSingleLine();
  GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(dp(7));bg.setColor(0xfffdfefe);
  t.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x441060ba),bg,null));
  t.setIncludeFontPadding(false);t.setPadding(0,0,0,0);
  t.setTextSize(land()?14:18);
  t.setContentDescription(label);
  {
   t.setText(" ");
   t.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
    t.getBackground(),new android.graphics.drawable.Drawable(){
     public void draw(android.graphics.Canvas canvas){
      android.graphics.Paint paint=t.getPaint();
      android.graphics.Rect ink=new android.graphics.Rect();
      paint.getTextBounds(label,0,label.length(),ink);
      paint.setColor(t.getCurrentTextColor());
      canvas.drawText(label,getBounds().exactCenterX()-ink.exactCenterX(),getBounds().exactCenterY()-ink.exactCenterY(),paint);
     }
     public void setAlpha(int a){}
     public void setColorFilter(android.graphics.ColorFilter f){}
     public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }
   }));
  }
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,0,label.equals("⌫")?1.24f:1);p.setMargins(dp(2),dp(1),dp(2),dp(1));col.addView(t,p);t.setOnClickListener(v->action.run());return t;
 }
 void symKeys(String chars){LinearLayout r=row();for(char ch:chars.toCharArray()){String s=String.valueOf(ch);TextView t=key(r,s,()->{send(s);suggests=null;});slideCursor(t);}}
 Runnable cancelRepeat;
 void stopRepeat(){if(cancelRepeat!=null)cancelRepeat.run();cancelRepeat=null;}
 void repeat(TextView t,Runnable step){
  class Hold implements Runnable,View.OnTouchListener,View.OnAttachStateChangeListener {
   boolean down,longPress;int token;
   void stop(){down=false;t.setPressed(false);t.removeCallbacks(this);}
   public void run(){
    if(!down||token!=session||!t.isAttachedToWindow())return;
    longPress=true;step.run();if(down)t.postDelayed(this,120);
   }
   public boolean onTouch(View v,MotionEvent e){
    int action=e.getActionMasked();
    if(action==MotionEvent.ACTION_DOWN){
     stopRepeat();cancelRepeat=this::stop;token=session;down=true;longPress=false;
     t.setPressed(true);t.postDelayed(this,ViewConfiguration.getLongPressTimeout());
    }else if(action==MotionEvent.ACTION_CANCEL||e.getX()<0||e.getY()<0||e.getX()>=v.getWidth()||e.getY()>=v.getHeight())stop();
    else if(action==MotionEvent.ACTION_UP){boolean click=down&&!longPress;stop();if(click)t.performClick();}
    return true;
   }
   public void onViewAttachedToWindow(View v){}
   public void onViewDetachedFromWindow(View v){stop();}
  }
  Hold hold=new Hold();t.setOnTouchListener(hold);t.addOnAttachStateChangeListener(hold);
 }
 void suggestRow(){
  LinearLayout r=new LinearLayout(this);candidateStrip.addView(r,-1,dp(height()));
  suggests=new ArrayList<>(suggests);suggests.removeIf(w->!renderable(w));
  int n=Math.min(suggests.size(),land()?8:5);
  for(int i=0;i<n;i++){String s=suggests.get(i);smallKey(r,s,()->{send(s);suggests=words.next(s);draw();});}
  key(r,"×",()->{suggests=null;draw();});
 }
 void numPanel(){
  topBar();
  symKeys("123");
  symKeys("456");
  symKeys("789");
  LinearLayout b=row();
  keyw(b,".",()->send("."),1f);
  TextView zk=keyw(b,"0",()->{send("0");suggests=null;},1f);slideCursor(zk);
  TextView dk=keyw(b,"⌫",this::back,1f);repeat(dk,this::back);
 }
 boolean englishSymbols;
 String editReturn="keys";boolean selecting;
 int anchor=-1,tip=-1;
 void toggleSelection(){
  InputConnection ic=getCurrentInputConnection();
  if(ic==null)return;
  if(selecting){
   if(tip>=0)ic.setSelection(tip,tip);
   selecting=false;
  }else{
   ExtractedText e=ic.getExtractedText(new ExtractedTextRequest(),0);
   tip=anchor=e==null||e.selectionEnd<0?-1:e.startOffset+e.selectionEnd;
   selecting=true;
  }
  draw();
 }
 void editorAction(int action){
  InputConnection ic=getCurrentInputConnection();
  if(ic!=null&&!ic.performContextMenuAction(action))toast("当前输入框不支持此操作");
  if(selecting){selecting=false;draw();}
 }
 void stepEditor(int code){
  InputConnection ic=getCurrentInputConnection();if(ic==null)return;
  ExtractedText e=ic.getExtractedText(new ExtractedTextRequest(),0);
  if(e==null||e.text==null||e.selectionStart<0||e.selectionEnd<0){
   if(!selecting){sendDownUpKeyEvents(code);return;}
   CharSequence before=ic.getTextBeforeCursor(65536,0),after=ic.getTextAfterCursor(65536,0);
   if(before==null||after==null||before.length()>=65536){toast("无法定位光标");return;}
   e=new ExtractedText();e.selectionStart=before.length();
   CharSequence selected=ic.getSelectedText(0);
   e.text=before.toString()+(selected==null?"":selected.toString())+after;
   e.selectionEnd=e.text.length()-after.length();
  }
  String text=e.text.toString();int offset=e.startOffset;
  int a=e.selectionStart,b=e.selectionEnd;
  if(Math.max(a,b)>text.length())return;
  if(selecting&&anchor<0)tip=anchor=b+offset;
  int pos=selecting?tip-offset:b;
  if(pos<0||pos>text.length())return;
  int target=pos;
  if(!selecting&&a!=b)target=code==19||code==21?Math.min(a,b):Math.max(a,b);
  else if(code==21||code==22){
   java.text.BreakIterator it=java.text.BreakIterator.getCharacterInstance();
   it.setText(text);int n=code==21?it.preceding(pos):it.following(pos);
   if(n!=-1)target=n;
  }else{
   int start=text.lastIndexOf('\n',pos-1)+1,end=text.indexOf('\n',pos);
   if(code==19){
    int prev=text.lastIndexOf('\n',start-2)+1;
    target=start==0?0:Math.min(start-1,prev+pos-start);
   }else{
    int next=end<0?-1:text.indexOf('\n',end+1);
    target=end<0?text.length():Math.min(next<0?text.length():next,end+1+pos-start);
   }
   if(target>0&&target<text.length()&&Character.isLowSurrogate(text.charAt(target)))target--;
  }
  int next=target+offset;
  if(ic.setSelection(selecting?Math.min(anchor,next):next,selecting?Math.max(anchor,next):next))tip=next;
  else toast("当前输入框不支持选区定位");
 }
 void arrow(LinearLayout r,String s,int code){
  Runnable a=()->stepEditor(code);repeat(key(r,s,a),a);
 }
 void editor(){
  LinearLayout title=row();
  TextView heading=keyw(title,"文字编辑",()->{},4);heading.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);heading.setPadding(dp(16),0,0,0);heading.setTextSize(19);heading.setBackground(null);
  TextView ret=key(title,"↶",()->{selecting=false;panel=editReturn;draw();});ret.setBackground(null);ret.setContentDescription("返回");
  LinearLayout body=row();body.getLayoutParams().height=dp(5*height());
  LinearLayout left=new LinearLayout(this),right=new LinearLayout(this);
  left.setOrientation(1);right.setOrientation(1);
  body.addView(left,new LinearLayout.LayoutParams(0,-1,84));body.addView(right,new LinearLayout.LayoutParams(0,-1,16));
  GradientDrawable plate=new GradientDrawable();plate.setColor(0xffffffff);plate.setCornerRadius(dp(7));plate.setStroke(1,0xffd2d9e1);left.setBackground(plate);left.setClipToOutline(true);
  for(int i=0;i<4;i++){
   LinearLayout r=new LinearLayout(this);left.addView(r,new LinearLayout.LayoutParams(-1,0,1));
   if(i==0||i==2){
    r.addView(new View(this),new LinearLayout.LayoutParams(0,-1,1));
    arrow(r,i==0?"↑":"↓",i==0?19:20);
    r.addView(new View(this),new LinearLayout.LayoutParams(0,-1,1));
   }
   if(i==1){arrow(r,"←",21);key(r,selecting?"取消选择":"开始选择",this::toggleSelection);arrow(r,"→",22);}

   if(i==3){key(r,"全选",()->editorAction(android.R.id.selectAll));key(r,"复制",()->editorAction(android.R.id.copy));}
   for(int j=0;j<r.getChildCount();j++){
    if(!(r.getChildAt(j) instanceof TextView))continue;
    TextView t=(TextView)r.getChildAt(j);
    GradientDrawable fill=new GradientDrawable();fill.setColor(0xffffffff);
    if(i==3||i==1&&j==1){fill.setStroke(1,0xffd9dfe5);if(i==1){fill.setCornerRadius(dp(7));if(selecting)fill.setColor(0xffdbe7f6);}}
    else{t.setTextSize(land()?20:29);t.setTextColor(selecting?0xff2875ff:0xff60656d);}
    t.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x331060ba),fill,null));
    ((LinearLayout.LayoutParams)t.getLayoutParams()).setMargins(0,0,0,0);
   }
   LinearLayout side=new LinearLayout(this);right.addView(side,new LinearLayout.LayoutParams(-1,0,1));
   if(i==0){Runnable erase=()->{back();if(selecting){selecting=false;draw();}};repeat(key(side,"⌫",erase),erase);}
   if(i==1)key(side,"剪切",()->editorAction(android.R.id.cut));
   if(i==2)key(side,"粘贴",()->editorAction(android.R.id.paste));
   if(i==3)key(side,"↵",()->send("\n"));
  }
 }
 void symPanel(){
  topBar();
  String chars=englishSymbols?",.?!;:'\"()[]{}<>/@#&*_+-=\\|$%~^":"，。？！、；：“”‘’（）【】《》…—·～￥$%@#&*_+-=\\/|<>";
  for(char c:(englishSymbols?"「」『』℃°±×÷":"「」℃").toCharArray()){if(chars.length()%10==0)break;if(chars.indexOf(c)<0)chars+=c;}
  int cols=10;
  LinearLayout grid=new LinearLayout(this){
   protected void onMeasure(int w,int h){
    int size=MeasureSpec.getSize(w)/cols;
    for(int i=0;i<getChildCount();i++){
    LinearLayout row=(LinearLayout)getChildAt(i);row.getLayoutParams().height=size;
    for(int j=0;j<row.getChildCount();j++){
     LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)row.getChildAt(j).getLayoutParams();
     lp.setMargins(0,0,0,0);lp.width=size;lp.weight=0;
    }
     row.getLayoutParams().width=cols*size;
    }
    super.onMeasure(w,h);
   }
  };
  grid.setOrientation(1);grid.setGravity(Gravity.CENTER_HORIZONTAL);root.addView(grid,-1,-2);
  for(int i=0;i<chars.length();i+=cols){
   LinearLayout r=new LinearLayout(this);r.setWeightSum(cols);grid.addView(r,-1,dp(height()));
   for(int j=i;j<Math.min(i+cols,chars.length());j++){
    String symbol=chars.substring(j,j+1);TextView cell=key(r,symbol,()->send(symbol));
    GradientDrawable bg=new GradientDrawable();bg.setColor(0xfffdfefe);bg.setStroke(1,0xffe2e7ed);
    cell.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x441060ba),bg,null));slideCursor(cell);
   }
  }
  LinearLayout b=row();
  keyw(b,englishSymbols?"中符":"英符",()->{englishSymbols=!englishSymbols;draw();},1f);
  spaceKey(b,3f,()->send(" "));
  repeat(keyw(b,"⌫",this::back,1f),this::back);
 }
 void nineKeys(){
  String[][] rows={{"1，","2abc","3def"},{"4ghi","5jkl","6mno"},{"7pqrs","8tuv","9wxyz"}};
  for(String[] row:rows){
   LinearLayout r=row();
   for(String label:row){
    final String d=label.substring(0,1);
    key(r,label,()->{
     if(d.equals("1")){send("，");suggests=null;}
     else if(raw.length()<20){raw=raw+d;start=0;suggests=null;}
     draw();
    });
   }
  }
  LinearLayout r4=row();
  key(r4,"符",()->{panel="sym";draw();});
  key(r4,"0",()->{if(raw.isEmpty())send(" ");else flush();start=0;draw();});
  key(r4,"⌫",this::back);
  LinearLayout b=row();
  keyw(b,"26键",()->{nine=false;draw();},1f);
  spaceKey(b,2.5f,()->{if(raw.isEmpty())send(" ");else{flush();draw();}});
  keyw(b,"↵",()->{acceptInk();if(!raw.isEmpty())choose(raw,raw.length());else if(drafting)send("\n");else if(!sendDefaultEditorAction(true))sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);},1f);
 }
 boolean land(){return getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;}
 int lastRootHeight;
 int landX=-1,landY,landWidth,landHeight;
 float landAlpha=1f,landH=1f;
 boolean landAdjust,landMenu;
 View landBar,landTopH,landBotH,landLeftH,landRightH;
 SeekBar landSb;
 final Runnable hideLandMenu=()->{
  if(landMenu&&!landAdjust&&land()&&host!=null&&root.getChildCount()>0){landMenu=false;rebuildLandChrome();}
 };
 int screenWidth(){return host.getWidth()>0?host.getWidth():getResources().getDisplayMetrics().widthPixels;}
 int screenHeight(){return host.getHeight()>0?host.getHeight():getResources().getDisplayMetrics().heightPixels;}
 static int clamp(int n,int lo,int hi){return Math.max(lo,Math.min(n,hi));}
 void applyLand(){
  if(host==null||root==null)return;
  FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)root.getLayoutParams();
  int sw=getResources().getDisplayMetrics().widthPixels;
  int sh=getResources().getDisplayMetrics().heightPixels;
  if(land()){
   lp.gravity=Gravity.TOP;if(landWidth==0&&landX==-1){lastRootHeight=0;landX=Math.round(sw*.30f);landY=Math.round(sh*.10f);}
   lp.width=landWidth>0?landWidth:Math.round(sw*.40f);
   root.setAlpha(landAlpha);root.setPivotX(0);root.setPivotY(0);
   host.setMinimumHeight(sh);host.setBackgroundColor(0);
  }else{
   lp.gravity=Gravity.BOTTOM;lp.width=-1;root.setAlpha(1);root.setScaleY(1);root.setTranslationX(0);root.setTranslationY(0);
   landAdjust=landMenu=false;host.setMinimumHeight(0);host.setBackgroundColor(0);
  }
  root.setLayoutParams(lp);
 }
 TextView control(String label,boolean primary){
  TextView t=new TextView(this);t.setText(label);t.setGravity(Gravity.CENTER);
  t.setTextSize(primary?20:14);t.setTextColor(primary?0xff526475:0xff213449);
  GradientDrawable d=new GradientDrawable();d.setColor(0xffeef1f6);d.setCornerRadius(dp(12));t.setBackground(d);
  return t;
 }
 int topSpace(){return landAdjust?dp(56):0;}
 void landChromeUpdate(){
  if(!land()||root.getWidth()==0||root.getHeight()==0||landBar==null)return;
  int side=landAdjust?dp(24):0,sw=screenWidth(),sh=screenHeight();
  int w=root.getWidth(),h=root.getHeight();
  if(w>sw-side*2&&sw>dp(180)){
   landWidth=sw-side*2;root.getLayoutParams().width=landWidth;root.requestLayout();
  }
  // Reserve only the missing rows above the keys. Keep the lower edge anchored.
  View strip=panel.equals("ink")?null:candidateStrip;
  int reserve=0;
  if(strip!=null&&strip.getParent()==root){
   reserve=dp(height())*(panel.equals("ink")?1:2);
   if(strip.getVisibility()!=View.GONE)reserve=Math.max(0,reserve-strip.getHeight());
  }
  int available=sh-topSpace()-dp(34);
  float scale=Math.min(landH,(float)available/(h+reserve));
  int displayed=Math.max(1,Math.round(h*scale));
  if(lastRootHeight>0&&h!=lastRootHeight&&!landAdjust)landY+=landHeight-displayed;
  lastRootHeight=h;
  landHeight=displayed;
  root.setScaleY((float)landHeight/h);
  landX=clamp(landX,side,sw-w-side);
  int maxY=sh-landHeight-dp(34);
  landY=clamp(landY,Math.min(maxY,topSpace()+Math.round(reserve*scale)),maxY);
  root.setX(landX);root.setY(landY);
  int mid=landX+w/2,bottom=landY+landHeight;
  landBar.setX(mid-landBar.getWidth()/2);landBar.setY(bottom);
  if(landAdjust&&landSb!=null){
   landSb.setX(mid-landSb.getWidth()/2);landSb.setY(landY-dp(56));
   landTopH.setX(mid-dp(22));landTopH.setY(landY-dp(24));
   landLeftH.setX(landX-dp(24));landRightH.setX(landX+w);
   landLeftH.setY(landY+landHeight/2-dp(26));landRightH.setY(landLeftH.getY());
  }
  host.invalidate();
 }
 // Capture opposite edge once. Raw coordinates remain stable as views move.
 View handle(int dx,int dy){
  TextView t=control(dx==0?"↕":"↔",true);
  t.setTextColor(0xffffffff);t.setBackgroundColor(0xff2682ef);
  t.setOnTouchListener(new View.OnTouchListener(){
   float x,y;int left,top,w,h;
   public boolean onTouch(View v,MotionEvent e){
    switch(e.getActionMasked()){
     case MotionEvent.ACTION_DOWN:
      x=e.getRawX();y=e.getRawY();left=landX;top=landY;w=root.getWidth();h=landHeight;break;
     case MotionEvent.ACTION_MOVE:
      if(dx!=0){
       int limit=dx<0?left+w-dp(24):screenWidth()-left-dp(24);
       landWidth=clamp(w+dx*Math.round(e.getRawX()-x),Math.min(limit,dp(230)),limit);
       if(dx<0)landX=left+w-landWidth;
       root.getLayoutParams().width=landWidth;root.requestLayout();
      }else{
       int limit=dy<0?top+h-topSpace():screenHeight()-top-dp(34);
       int next=clamp(h+dy*Math.round(e.getRawY()-y),Math.min(limit,dp(126)),limit);
       landH=(float)next/Math.max(1,root.getHeight());
       if(dy<0)landY=top+h-next;
       landChromeUpdate();
      }
    }
    return true;
   }
  });return t;
 }
 void rebuildLandChrome(){
  if(host==null||root==null)return;
  host.removeCallbacks(hideLandMenu);
  while(host.getChildCount()>1)host.removeViewAt(host.getChildCount()-1);
  landTopH=landLeftH=landRightH=landBotH=landSb=null;
  LinearLayout bar=new LinearLayout(this);landBar=bar;bar.setGravity(Gravity.CENTER);
  if(landMenu||landAdjust){
   TextView reset=control("恢复",false);
   reset.setOnClickListener(v->{landX=-1;landWidth=0;landH=landAlpha=1;landAdjust=landMenu=false;applyLand();rebuildLandChrome();});
   bar.addView(reset,dp(56),dp(30));
  }
  TextView move=control("✥",true);move.setContentDescription("移动键盘");
  move.setOnTouchListener(new View.OnTouchListener(){
   float x,y;int left,top;boolean moved;
   public boolean onTouch(View v,MotionEvent e){
    switch(e.getActionMasked()){
     case MotionEvent.ACTION_DOWN:
      host.removeCallbacks(hideLandMenu);x=e.getRawX();y=e.getRawY();left=landX;top=landY;moved=false;break;
     case MotionEvent.ACTION_MOVE:
      int dx=Math.round(e.getRawX()-x),dy=Math.round(e.getRawY()-y);
      moved|=Math.abs(dx)+Math.abs(dy)>dp(3);
      if(moved){landX=left+dx;landY=top+dy;landChromeUpdate();}break;
     case MotionEvent.ACTION_CANCEL:return true;
     case MotionEvent.ACTION_UP:
      if(!landAdjust){
       final boolean show=moved||!landMenu;
       v.post(()->{
        if(v.isAttachedToWindow()&&v.getParent()==landBar&&land()&&!landAdjust){
         landMenu=show;rebuildLandChrome();
        }
       });
      }
      break;
    }
    return true;
   }
  });
  bar.addView(move,dp(54),dp(34));
  if(landAdjust){landBotH=handle(0,1);bar.addView(landBotH,dp(36),dp(28));}
  if(landMenu||landAdjust){
   TextView done=control(landAdjust?"完成":"调节",false);
   done.setOnClickListener(v->{landAdjust=!landAdjust;landMenu=false;rebuildLandChrome();});
   bar.addView(done,dp(56),dp(30));
  }
  host.addView(bar,-2,dp(34));
  if(landAdjust){
   landSb=new SeekBar(this);landSb.setMax(80);landSb.setProgress(Math.round((landAlpha-.2f)*100));
   landSb.setContentDescription("透明度");
   landSb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
    public void onProgressChanged(SeekBar s,int p,boolean user){landAlpha=.2f+p/100f;root.setAlpha(landAlpha);}
    public void onStartTrackingTouch(SeekBar s){}
    public void onStopTrackingTouch(SeekBar s){}
   });
   host.addView(landSb,Math.min(dp(220),screenWidth()/2),dp(32));
   host.addView(landTopH=handle(0,-1),dp(44),dp(24));
   host.addView(landLeftH=handle(-1,0),dp(24),dp(52));
   host.addView(landRightH=handle(1,0),dp(24),dp(52));
  }else if(landMenu)host.postDelayed(hideLandMenu,3000);
 }
 public void onComputeInsets(InputMethodService.Insets out){
  super.onComputeInsets(out);
  if(host==null||root==null)return;
  if(!land()){
   int[] position=new int[2];root.getLocationInWindow(position);
   out.contentTopInsets=out.visibleTopInsets=position[1];
   out.touchableInsets=InputMethodService.Insets.TOUCHABLE_INSETS_REGION;
   out.touchableRegion.set(position[0],position[1],position[0]+root.getWidth(),position[1]+root.getHeight());
   return;
  }
  int[] pos=new int[2];host.getLocationInWindow(pos);
  out.contentTopInsets=out.visibleTopInsets=host.getHeight()+pos[1];
  out.touchableInsets=InputMethodService.Insets.TOUCHABLE_INSETS_REGION;
  out.touchableRegion.setEmpty();
  for(int i=0;i<host.getChildCount();i++){
   View v=host.getChildAt(i);int x=pos[0]+Math.round(v.getX()),y=pos[1]+Math.round(v.getY());
   out.touchableRegion.union(new android.graphics.Rect(x,y,x+v.getWidth(),y+(v==root?landHeight:v.getHeight())));
  }
 }
 boolean rememberMode;
 void draw(){
  if(rememberMode&&!drafting&&(panel.equals("ink")||panel.equals("keys")||panel.equals("num")||panel.equals("sym")))
   getSharedPreferences("layout",0).edit().putString("panel",panel).putBoolean("en",en).putBoolean("ja",japanese).apply();
  stopRepeat();acceptInk();activePad=null;inkChoices=null;
  if(!land())lastRootHeight=0;
  applyLand();
  if(land())rebuildLandChrome();
  else while(host.getChildCount()>1)host.removeViewAt(host.getChildCount()-1);
  root.removeAllViews();heard=null;draftBox=null;candidateStrip=null;
  if(drafting&&voice==null)draftHeader();
  if(panel.equals("editor")){editor();return;}
  if(panel.equals("clips")){clipPanel();return;}
  if(voice==null&&panel.equals("ink")){handwriting();return;}
  if(voice==null&&panel.equals("num")){numPanel();return;}
  if(voice==null&&panel.equals("sym")){symPanel();return;}
  if(voice!=null){LinearLayout r=row();key(r,"正在听 · 完成",()->{if(voice!=null)voice.stop();});key(r,"取消",()->{session++;voice.close();voice=null;voicePartial="";draw();});heard=new TextView(this);heard.setText(voicePartial.isEmpty()?"正在听…":voicePartial);heard.setTextSize(20);heard.setTextColor(0xff163a5f);heard.setPadding(dp(16),dp(8),dp(16),dp(8));root.addView(heard,-1,dp(5*height()));return;}
  topBar();
  if(panel.equals("keys")){
   candidateStrip=new LinearLayout(this);candidateStrip.setOrientation(1);root.addView(candidateStrip,-1,-2);
   candidateStrip.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
    if(v==candidateStrip&&r-l!=or-ol&&!raw.isEmpty())v.post(()->{if(v==candidateStrip&&!raw.isEmpty())candidates();});
   });
   if(!raw.isEmpty())candidates();
   else if(!drafting&&suggests!=null&&!suggests.isEmpty())suggestRow();
   else candidateStrip.setVisibility(View.GONE);
  }
  if(panel.equals("faces")){
   ScrollView scroll=new ScrollView(this);LinearLayout rows=new LinearLayout(this);rows.setOrientation(1);
   scroll.addView(rows);root.addView(scroll,-1,dp(5*height()));
   for(String set:new String[]{"😀 😂 😅 😍 🥰 😭 🤣 😘","😊 😎 🤔 😑 🙃 😴 😤 🥺","👍 👏 🙏 🤝 ❤️ 🎉 🔥 🌹","😃 😁 😆 😇 😉 😋 🤩 🥳","😏 😒 😬 🫠 😳 😱 😡 🤯","🤗 🤭 🫡 🤫 🥹 😢 😓 😪","👌 ✌️ 🤞 🤟 👋 💪 🤦 🙌","💗 💔 💯 ✨ 🌙 ☀️ ⭐ 🍀","🍎 🍉 🍓 🍰 ☕ 🍻 🎁 🎂","(◕‿◕) (T_T) (≧▽≦) (^_^) (¬_¬)","(￣▽￣) (╥﹏╥) (>_<) (・ω・)","(•̀ᴗ•́)و (´▽｀) (￣︶￣) (°ロ°)","(づ｡◕‿‿◕｡)づ (≖‿≖) (´･ω･) (￣﹃￣)"}){
    LinearLayout r=new LinearLayout(this);rows.addView(r,-1,dp(height()));
    for(String face:set.split(" "))key(r,face,()->send(face));
   }return;
  }
  line("qwertyuiop");
  LinearLayout ar=row();
  View gapL=new View(this);ar.addView(gapL,new LinearLayout.LayoutParams(0,-1,0.5f));
  for(char ch:"asdfghjkl".toCharArray())letter(ar,String.valueOf(ch));
  View gapR=new View(this);ar.addView(gapR,new LinearLayout.LayoutParams(0,-1,0.5f));
  LinearLayout zr=row();
  keyw(zr,shift?"⬆":"⇧",()->{if(!raw.isEmpty())return;shift=!shift;en=true;japanese=false;draw();},1.5f);
  for(char ch:"zxcvbnm".toCharArray())letter(zr,String.valueOf(ch));
  TextView del=keyw(zr,"⌫",this::back,1.5f);repeat(del,this::back);
  LinearLayout foot=new LinearLayout(this){
   protected void onLayout(boolean changed,int l,int t,int r,int b){
    super.onLayout(changed,l,t,r,b);
    if(getChildCount()!=7||zr.getChildCount()!=9)return;
    for(int i=0;i<7;i++){
     View child=getChildAt(i);
     int x=zr.getChildAt(i<=3?i:i+2).getLeft();
     int end=zr.getChildAt(i<3?i:i+2).getRight();
     child.layout(x,child.getTop(),end,child.getBottom());
    }
   }
  };
  root.addView(foot,-1,dp(height()));
  keyw(foot,"123",()->{flush();panel="num";draw();},1f);
  keyw(foot,"符",()->{flush();panel="sym";draw();},1f);
  punct(foot,japanese?"、":en?",":"，",()->{flush();send(japanese?"、":en?",":"，");suggests=null;draw();},1f);
  spaceKey(foot,2.6f,()->{if(raw.isEmpty())send(" ");else{flush();draw();}});
  punct(foot,en?".":"。",()->{flush();send(japanese?"。":en?".":"。");suggests=null;draw();},1f);
  keyw(foot,japanese?"日":en?"英":"中",()->{
   flush();suggests=null;numeric=shift=false;
   if(japanese){japanese=false;en=false;}else if(en){en=false;japanese=true;}else en=true;draw();
  },1f);
  keyw(foot,"↵",()->{acceptInk();if(!raw.isEmpty())choose(raw,raw.length());else if(drafting)send("\n");else if(!sendDefaultEditorAction(true))sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);},1f).setTextSize(24);
 }
 void flush(){
  while(!raw.isEmpty()){
   Map<String,Integer> found=lookup();
   String chosen=null;
   for(String s:found.keySet())if(renderable(s)){chosen=s;break;}
   if(chosen==null){send(raw);raw="";break;}
   send(chosen);raw=raw.substring(found.get(chosen));
  }
  start=0;
 }
 int category;
 ScrollView clipScroll;
 Map<Long,Integer> ranks=new HashMap<>();
 void refresh(){
  int token=++request,skip=offset,kind=category;String filter=query;confirm=false;rows.clear();draw();
  clipTask(()->{Map<Long,Integer> numbers=new HashMap<>();Map<Long,String> result=clips.page(filter,skip,kind,numbers);new android.os.Handler(getMainLooper()).post(()->{if(token==request){rows=result;ranks=numbers;if(panel.equals("clips"))draw();}});});
 }
 void beginDraft(long id,String value){
  raw="";start=0;suggests=null;
  editing=id;panel="keys";numeric=shift=false;drafting=true;draftText=value;draftCursor=value.length();draw();
 }
 void finishDraft(boolean save){
  String value=draftText;long id=editing;
  if(save&&(!raw.isEmpty()||id!=0&&value.isEmpty())){Toast.makeText(this,"请先选字或输入内容",0).show();return;}
  if(save){if(id==0)query=value;else{if(selected.containsKey(id))selected.put(id,value);clipTask(()->clips.edit(id,value));}offset=0;}
  drafting=false;draftText="";draftBox=null;raw="";panel="clips";refresh();
 }
 void redrawClips(){
  int y=clipScroll.getScrollY();draw();ScrollView next=clipScroll;next.post(()->next.scrollTo(0,y));
 }
 TextView lineBody(LinearLayout r){return (TextView)r.getChildAt(1);}
 void clipPanel(){
  LinearLayout r=row();
  if(drafting){
   key(r,"返回",()->{panel="keys";draw();});
   if(editing>=0)key(r,"☺",()->switchPanel("faces")).setContentDescription("表情");
  }else{
  key(r,"返回",()->{reset();draw();});key(r,query.isEmpty()?"搜索":"改搜索",()->beginDraft(0,query));
  if(!query.isEmpty())key(r,"清空搜索",()->{query="";offset=0;refresh();});
  key(r,multi?"取消多选":"多选",()->{multi=!multi;selected.clear();confirm=false;draw();});
  }
  if(multi&&!drafting)key(r,"本页反选",()->{
   int n=0;for(Map.Entry<Long,String> e:rows.entrySet()){
    if(++n>20)break;
    if(selected.remove(e.getKey())==null)selected.put(e.getKey(),e.getValue());
   }
   confirm=false;redrawClips();
  });
  LinearLayout filters=row();
  String[] labels={"全部","路径","链接","邮箱","密码/密钥","其他"};
  for(int i=0;i<labels.length;i++){
   int index=i;
   TextView tab=keyw(filters,labels[i],()->{category=index;offset=0;refresh();},i==4?2:1);
   tab.setAutoSizeTextTypeUniformWithConfiguration(9,14,1,2);
   if(index==category)tab.setBackgroundColor(0xffb0d6ff);
  }
  ScrollView scroll=clipScroll=new ScrollView(this);LinearLayout box=new LinearLayout(this);box.setOrientation(1);scroll.addView(box);root.addView(scroll,-1,dp(4*height()));
  int count=0;for(Map.Entry<Long,String> item:rows.entrySet()){
   if(++count>20)break;long id=item.getKey();String text=item.getValue();LinearLayout line=new LinearLayout(this);box.addView(line,-1,-2);
   TextView number=new TextView(this);number.setGravity(17);number.setText(String.valueOf(ranks.get(id)));
   number.setTextSize(12);line.addView(number,dp(36),-1);line.setMinimumHeight(dp(46));
   TextView body=key(line,text,()->{if(drafting){send(text);panel="keys";draw();return;}if(!multi){tapClip(id,text,lineBody(line));return;}if(selected.containsKey(id))selected.remove(id);else selected.put(id,text);confirm=false;redrawClips();});
   body.setOnLongClickListener(v->{cancelPaste();
    PopupMenu menu=new PopupMenu(this,v);
    menu.getMenu().add("删除").setOnMenuItemClickListener(mi->{
     selected.remove(id);clipTask(()->clips.remove(Collections.singleton(id)));offset=0;refresh();return true;
    });
    menu.show();return true;
   });
   body.setGravity(19);body.setPadding(dp(8),dp(4),dp(5),dp(4));body.setTextSize(15);body.setSingleLine(false);((LinearLayout.LayoutParams)body.getLayoutParams()).weight=5;
   if(selected.containsKey(id))body.setBackgroundColor(0xffb0d6ff);
   if(!drafting&&!multi){
    TextView edit=key(line,"✎",()->beginDraft(id,text));fixed(edit,dp(46));edit.setContentDescription("编辑");
   }
  }
  if(rows.isEmpty()){TextView empty=new TextView(this);empty.setText("暂无记录");empty.setGravity(17);box.addView(empty,-1,dp(height()));}
  if(offset==0&&rows.size()<=20&&(!multi||drafting||selected.isEmpty()))return;
  LinearLayout b=row();if(offset>0)key(b,"上一页",()->{offset-=20;refresh();});if(rows.size()>20)key(b,"下一页",()->{offset+=20;refresh();});
  if(!drafting&&multi&&!selected.isEmpty()){
   key(b,"粘贴 "+selected.size(),()->{send(String.join("\n",selected.values()));selected.clear();multi=false;draw();});
   key(b,confirm?"确认删除":"删除 "+selected.size(),()->{if(!confirm){confirm=true;draw();return;}List<Long> ids=new ArrayList<>(selected.keySet());clipTask(()->clips.remove(ids));selected.clear();multi=false;offset=0;refresh();});
  }
 }
}
