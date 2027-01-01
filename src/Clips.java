package local.jijian.ime;
import android.content.*;
import android.database.*;
import android.database.sqlite.*;
import java.util.*;
class Clips extends SQLiteOpenHelper {
 final Context context;final SharedPreferences prefs;
 Clips(Context c){super(c,"clips.db",null,2);context=c.getApplicationContext();prefs=c.getSharedPreferences("clip_stats",0);}
 public void onCreate(SQLiteDatabase db){db.execSQL("CREATE TABLE clips(id INTEGER PRIMARY KEY AUTOINCREMENT, body TEXT NOT NULL)");db.execSQL("CREATE TABLE state(last TEXT)");upgrade(db);}
 public void onUpgrade(SQLiteDatabase db,int a,int b){if(a<2)upgrade(db);}
 static void upgrade(SQLiteDatabase db){
  db.execSQL("ALTER TABLE clips ADD COLUMN manual INTEGER NOT NULL DEFAULT -1");
  db.execSQL("ALTER TABLE clips ADD COLUMN mask INTEGER NOT NULL DEFAULT 32");
  long last=0;
  while(true){
   try(Cursor c=db.rawQuery("SELECT id,body FROM clips WHERE id>? ORDER BY id LIMIT 128",new String[]{""+last})){
    if(!c.moveToFirst())break;
    do{last=c.getLong(0);db.execSQL("UPDATE clips SET mask=? WHERE id=?",new Object[]{ClipKind.mask(c.getString(1),-1),last});}while(c.moveToNext());
   }
  }
  db.execSQL("CREATE INDEX clip_body ON clips(body)");
  for(int bit=2;bit<=32;bit*=2)db.execSQL("CREATE INDEX clip_"+bit+" ON clips(id DESC) WHERE (mask & "+bit+")!=0");
 }
 static long count(SQLiteDatabase db){return DatabaseUtils.longForQuery(db,"SELECT count(*) FROM clips",null);}
 static long serial(SQLiteDatabase db){return DatabaseUtils.longForQuery(db,"SELECT coalesce((SELECT seq FROM sqlite_sequence WHERE name='clips'),0)",null);}
 static void insert(SQLiteDatabase db,String s,int manual){
  db.execSQL("INSERT INTO clips(body,manual,mask) VALUES(?,?,?)",new Object[]{s,manual,ClipKind.mask(s,manual)});
 }
 String warning(){
  SQLiteDatabase db=getReadableDatabase();long now=System.currentTimeMillis();
  if(context.getFilesDir().getUsableSpace()<1073741824L)return "可用空间不足 1 GB，请尽快备份";
  if(prefs.getLong("since",0)==0)prefs.edit().putLong("since",now).apply();
  if(count(db)>0&&(serial(db)-prefs.getLong("serial",0)>=1000||now-prefs.getLong("since",now)>=2592000000L))return "剪贴板需要备份，请在设置页导出 JSON 或加密备份";
  return "";
 }
 void remind(){
  long now=System.currentTimeMillis();
  if(now-prefs.getLong("check",0)<60000)return;
  String msg=warning();prefs.edit().putLong("check",now).apply();
  if(!msg.isEmpty()&&now-prefs.getLong("warn",0)>86400000L){
   prefs.edit().putLong("warn",now).apply();
   new android.os.Handler(context.getMainLooper()).post(()->android.widget.Toast.makeText(context,msg,1).show());
  }
 }
 static ClipData current(Context context){
  ClipboardManager m=context.getSystemService(ClipboardManager.class);
  ClipData data=m.getPrimaryClip(); if(data==null||data.getItemCount()==0)return null;
  android.os.PersistableBundle e=data.getDescription().getExtras();
  if(e!=null&&e.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE,false))return null;
  CharSequence t=data.getItemAt(0).getText(); return t==null||t.length()==0?null:data;
 }
 void capture(ClipData data){
  if(data==null)return;
  String text=data.getItemAt(0).getText().toString();
  SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
  try{
   String digest=data.getDescription().getTimestamp()+":"+text.length()+":"+text.hashCode();
   if(DatabaseUtils.longForQuery(db,"SELECT count(*) FROM state WHERE last=?",new String[]{digest})==0){
    db.execSQL("DELETE FROM state");db.execSQL("INSERT INTO state VALUES(?)",new Object[]{digest});
    int manual=(int)DatabaseUtils.longForQuery(db,"SELECT coalesce((SELECT manual FROM clips WHERE body=? ORDER BY id DESC LIMIT 1),-1)",new String[]{text});
    db.delete("clips","body=?",new String[]{text});insert(db,text,manual);
   }
   db.setTransactionSuccessful();
  }finally{db.endTransaction();}
  remind();
 }
 Map<Long,String> page(String q,int offset,int kind,Map<Long,Integer> ranks){
  SQLiteDatabase db=getReadableDatabase();Map<Long,String> result=new LinkedHashMap<>();
  String where=kind==0?"1":"(mask & "+(1<<kind)+")!=0";
  if(!q.isEmpty())where+=" AND instr(lower(body),lower(?))>0";
  String[] args=q.isEmpty()?new String[]{""+offset}:new String[]{q,""+offset};
  try(Cursor c=db.rawQuery("SELECT id,body FROM clips WHERE "+where+" ORDER BY id DESC LIMIT 21 OFFSET ?",args)){
   int rank=(int)count(db)-offset;
   while(c.moveToNext()){
    long id=c.getLong(0);result.put(id,c.getString(1));
    ranks.put(id,kind==0&&q.isEmpty()?rank--:(int)DatabaseUtils.longForQuery(db,"SELECT count(*) FROM clips WHERE id<=?",new String[]{""+id}));
   }
  }
  return result;
 }
 boolean marked(long id){return DatabaseUtils.longForQuery(getReadableDatabase(),"SELECT mask & 16 FROM clips WHERE id=?",new String[]{""+id})!=0;}
 void mark(long id,String text,int manual){
  getWritableDatabase().execSQL("UPDATE clips SET manual=?,mask=? WHERE id=? AND body=?",new Object[]{manual,ClipKind.mask(text,manual),id,text});
 }
 void edit(long id,String text){
  SQLiteDatabase db=getWritableDatabase();
  int manual=(int)DatabaseUtils.longForQuery(db,"SELECT manual FROM clips WHERE id=?",new String[]{""+id});
  db.execSQL("UPDATE clips SET body=?,mask=? WHERE id=?",new Object[]{text,ClipKind.mask(text,manual),id});
 }
 void remove(Collection<Long> ids){
  SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
  try{for(long id:ids)db.delete("clips","id=?",new String[]{""+id});db.setTransactionSuccessful();}finally{db.endTransaction();}
 }
}
