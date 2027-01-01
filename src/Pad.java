package local.jijian.ime;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import com.google.mlkit.vision.digitalink.recognition.*;
import java.util.*;
import java.util.function.Consumer;
final class Pad extends View {
 private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
 private final List<Path> paths=new ArrayList<>();
 private final List<Ink.Stroke> strokes=new ArrayList<>();
 private static DigitalInkRecognizer SHARED;
 static synchronized DigitalInkRecognizer reader(){
  if(SHARED==null)SHARED=DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(Setup.chinese()).build());
  return SHARED;
 }
 private final Consumer<List<String>> update;
 private Ink.Stroke.Builder stroke;
 private Path path;
 private int sequence;
 Pad(Context c,Consumer<List<String>> update){
  super(c);this.update=update;setBackgroundColor(0xfffcfdff);pen.setColor(0xff425de5);pen.setStrokeWidth(3*getResources().getDisplayMetrics().density);pen.setStyle(Paint.Style.STROKE);pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeJoin(Paint.Join.ROUND);
 }
 private final List<Long> times=new ArrayList<>();
 private final List<Path> tails=new ArrayList<>();
 private final List<Long> ends=new ArrayList<>();
 private final Runnable fade=()->{
  tails.addAll(paths);ends.addAll(times);((Keyboard)getContext()).acceptInk();
 };
 protected void onDraw(Canvas canvas){
  long now=android.os.SystemClock.uptimeMillis();
  boolean anim=false;
  for(int i=tails.size()-1;i>=0;i--){
   long age=now-ends.get(i);
   if(age>=1000){tails.remove(i);ends.remove(i);continue;}
   pen.setAlpha((int)Math.min(255,(1000-age)*255/400));canvas.drawPath(tails.get(i),pen);anim=true;
  }
  for(int i=0;i<paths.size();i++){
   long age=now-times.get(i);
   if(age>=1000)continue;
   pen.setAlpha((int)Math.min(255,(1000-age)*255/400));canvas.drawPath(paths.get(i),pen);anim=true;
  }
  pen.setAlpha(255);
  if(path!=null)canvas.drawPath(path,pen);
  if(anim)postInvalidateOnAnimation();
 }
 private final List<Integer> starts=new ArrayList<>();
 private final RectF bounds=new RectF();
 private long lastUp;
 private boolean busy,pending;
 boolean hasInk(){return !strokes.isEmpty();}
 void clearInk(){
  sequence++;pending=false;removeCallbacks(read);removeCallbacks(fade);pen.setAlpha(255);
  paths.clear();strokes.clear();starts.clear();bounds.setEmpty();times.clear();
  stroke=null;path=null;invalidate();
 }
 private void measureInk(){
  bounds.setEmpty();
  for(int i=starts.isEmpty()?0:starts.get(starts.size()-1);i<paths.size();i++){
   RectF r=new RectF();paths.get(i).computeBounds(r,true);r.inset(-1,-1);bounds.union(r);
  }
 }
 private final Runnable read=this::recognize;
 private void recognize(){
  if(stroke!=null||!hasInk()||!isAttachedToWindow())return;
  if(busy){pending=true;return;}
  busy=true;recognizeGroup(sequence,0,Collections.singletonList(""));
 }
 private void finish(){
  busy=false;if(pending){pending=false;removeCallbacks(read);post(read);}
 }
 private void recognizeGroup(int token,int group,List<String> prefixes){
  int from=group==0?0:starts.get(group-1);
  int to=group==starts.size()?strokes.size():starts.get(group);
  Ink.Builder ink=Ink.builder();
  for(int i=from;i<to;i++)ink.addStroke(strokes.get(i));
  reader().recognize(ink.build()).addOnCompleteListener(task->{
   if(token!=sequence){finish();return;}
   if(!task.isSuccessful()){
    android.widget.Toast.makeText(getContext(),"请检查中文手写模型",0).show();finish();return;
   }
   List<String> texts=new ArrayList<>();
   for(com.google.mlkit.vision.digitalink.common.RecognitionCandidate c:task.getResult().getCandidates()){
    if(!c.getText().isEmpty())texts.add(c.getText());
    if(texts.size()==6)break;
   }
   if(texts.isEmpty()){finish();return;}
   LinkedHashSet<String> next=new LinkedHashSet<>();
   for(int i=0;i<6;i++){
    if(i<texts.size())next.add(prefixes.get(0)+texts.get(i));
    if(i<prefixes.size())next.add(prefixes.get(i)+texts.get(0));
   }
   List<String> result=new ArrayList<>(next);
   if(group<starts.size())recognizeGroup(token,group+1,result);
   else{update.accept(result);postDelayed(fade,Math.max(80,lastUp+800-android.os.SystemClock.uptimeMillis()));finish();}
  });
 }
 protected void onDetachedFromWindow(){sequence++;removeCallbacks(read);removeCallbacks(fade);pen.setAlpha(255);super.onDetachedFromWindow();}
 static boolean split(long gap,boolean separate,float distance,int width){
  return gap>800 || separate || (gap>550 && distance>width*.04f);
 }
 public boolean onTouchEvent(MotionEvent e){
  int action=e.getActionMasked();if(e.getPointerCount()>1)return true;float x=e.getX(),y=e.getY();
  if(action==MotionEvent.ACTION_DOWN){if((e.getEventTime()-lastUp>800||strokes.size()>=128)&&hasInk()&&!busy&&!((Keyboard)getContext()).inkText.isEmpty())((Keyboard)getContext()).acceptInk();if(strokes.size()>=128||!isEnabled())return true;
   if(!hasInk())((Keyboard)getContext()).markInkPosition();
   pending=false;removeCallbacks(fade);pen.setAlpha(255);removeCallbacks(read);sequence++;((Keyboard)getContext()).inkText="";stroke=Ink.Stroke.builder();path=new Path();path.moveTo(x,y);path.lineTo(x+.1f,y);}
  if(stroke==null)return true;
  if(action==MotionEvent.ACTION_CANCEL){stroke=null;path=null;invalidate();post(read);return true;}
  for(int i=0;i<e.getHistorySize();i++){float a=e.getHistoricalX(i),b=e.getHistoricalY(i);path.lineTo(a,b);stroke.addPoint(Ink.Point.create(a,b,e.getHistoricalEventTime(i)));}
  path.lineTo(x,y);stroke.addPoint(Ink.Point.create(x,y,e.getEventTime()));invalidate();
  if(action==MotionEvent.ACTION_UP){RectF r=new RectF();path.computeBounds(r,true);
   long gap=e.getDownTime()-lastUp;
   boolean separate=r.left>bounds.right+getWidth()*.11f && bounds.width()>getWidth()*.12f;
   if(hasInk()&&starts.size()<7&&split(gap,separate,r.left-bounds.right,getWidth())){
    starts.add(paths.size());
    
   }
   lastUp=e.getEventTime();paths.add(path);times.add(lastUp);measureInk();strokes.add(stroke.build());stroke=null;path=null;postDelayed(read,85);}return true;
 }
}
