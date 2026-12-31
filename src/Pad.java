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
 private int visibleFrom;
 private final Runnable fade=()->{visibleFrom=paths.size();invalidate();};
 protected void onDraw(Canvas canvas){
  for(int i=visibleFrom;i<paths.size();i++)canvas.drawPath(paths.get(i),pen);
  if(path!=null)canvas.drawPath(path,pen);
 }
 private final List<Integer> starts=new ArrayList<>();
 private final RectF bounds=new RectF();
 private long lastUp;
 private boolean busy,pending;
 boolean hasInk(){return !strokes.isEmpty();}
 void clearInk(){
  sequence++;pending=false;removeCallbacks(read);removeCallbacks(fade);
  paths.clear();strokes.clear();starts.clear();bounds.setEmpty();visibleFrom=0;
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
   else{update.accept(result);postDelayed(fade,650);finish();}
  });
 }
 protected void onDetachedFromWindow(){sequence++;removeCallbacks(read);removeCallbacks(fade);super.onDetachedFromWindow();}
 static boolean split(long gap,boolean separate,float distance,int width){
  return gap>680 || separate || (gap>340 && distance>width*.04f);
 }
 public boolean onTouchEvent(MotionEvent e){
  int action=e.getActionMasked();if(e.getPointerCount()>1)return true;float x=e.getX(),y=e.getY();
  if(action==MotionEvent.ACTION_DOWN){if((e.getEventTime()-lastUp>680||strokes.size()>=128)&&hasInk()&&!busy&&!((Keyboard)getContext()).inkText.isEmpty())((Keyboard)getContext()).finishInk();if(strokes.size()>=128||!isEnabled())return true;
   if(!hasInk())((Keyboard)getContext()).markInkPosition();
   pending=false;removeCallbacks(fade);removeCallbacks(read);sequence++;update.accept(Collections.emptyList());stroke=Ink.Stroke.builder();path=new Path();path.moveTo(x,y);path.lineTo(x+.1f,y);}
  if(stroke==null)return true;
  if(action==MotionEvent.ACTION_CANCEL){stroke=null;path=null;invalidate();post(read);return true;}
  for(int i=0;i<e.getHistorySize();i++){float a=e.getHistoricalX(i),b=e.getHistoricalY(i);path.lineTo(a,b);stroke.addPoint(Ink.Point.create(a,b,e.getHistoricalEventTime(i)));}
  path.lineTo(x,y);stroke.addPoint(Ink.Point.create(x,y,e.getEventTime()));invalidate();
  if(action==MotionEvent.ACTION_UP){RectF r=new RectF();path.computeBounds(r,true);
   long gap=e.getDownTime()-lastUp;
   boolean separate=r.left>bounds.right+getWidth()*.11f && bounds.width()>getWidth()*.12f;
   if(hasInk()&&starts.size()<7&&split(gap,separate,r.left-bounds.right,getWidth())){
    starts.add(paths.size());
    if(!separate)visibleFrom=paths.size();
   }
   lastUp=e.getEventTime();paths.add(path);measureInk();strokes.add(stroke.build());stroke=null;path=null;postDelayed(read,85);}return true;
 }
}
