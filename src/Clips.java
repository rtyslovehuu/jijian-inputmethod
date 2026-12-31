package local.jijian.ime;
import android.content.*;
import android.database.*;
import android.database.sqlite.*;
import java.util.*;
class Clips extends SQLiteOpenHelper {
 Clips(Context c){super(c,"clips.db",null,1);}
 public void onCreate(SQLiteDatabase db){db.execSQL("CREATE TABLE clips(id INTEGER PRIMARY KEY AUTOINCREMENT, body TEXT NOT NULL)");db.execSQL("CREATE TABLE state(last TEXT)");}
 public void onUpgrade(SQLiteDatabase db,int a,int b){}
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
    invalidate();if(masks.size()>10000)masks.clear();
    db.delete("clips","body=?",new String[]{text});db.execSQL("INSERT INTO clips(body) VALUES(?)",new Object[]{text});
   }
   db.setTransactionSuccessful();
  }finally{db.endTransaction();}
 }
 private final android.util.LongSparseArray<Integer> masks=new android.util.LongSparseArray<>();
 private final Map<Integer,List<Long>> pages=new HashMap<>();
 private final android.util.LongSparseArray<Integer> rank=new android.util.LongSparseArray<>();
 private void invalidate(){pages.clear();rank.clear();}
 private void index(SQLiteDatabase db){
  if(!pages.isEmpty())return;
  for(int i=0;i<=5;i++)pages.put(i,new ArrayList<>());
  try(Cursor c=db.rawQuery("SELECT id,body FROM clips ORDER BY id DESC",null)){
   int number=c.getCount();
   while(c.moveToNext()){
    long id=c.getLong(0);rank.put(id,number--);
    Integer mask=masks.get(id);
    if(mask==null){
     String body=c.getString(1);int bits=0;
     for(int i=1;i<=4;i++)if(ClipKind.matches(body,i))bits|=1<<i;
     mask=bits==0?32:bits;masks.put(id,mask);
    }
    pages.get(0).add(id);
    for(int i=1;i<=5;i++)if((mask&(1<<i))!=0)pages.get(i).add(id);
   }
  }
 }
 Map<Long,String> page(String q,int offset,int kind,Map<Long,Integer> ranks){
  Map<Long,String> rows=new LinkedHashMap<>();
  SQLiteDatabase db=getReadableDatabase();
  if(kind==0&&q.isEmpty()){
   int number=(int)DatabaseUtils.longForQuery(db,"SELECT count(*) FROM clips",null)-offset;
   try(Cursor c=db.rawQuery("SELECT id,body FROM clips ORDER BY id DESC LIMIT 21 OFFSET ?",new String[]{""+offset})){
    while(c.moveToNext()){long id=c.getLong(0);rows.put(id,c.getString(1));ranks.put(id,number--);}
   }
   return rows;
  }
  index(db);
  if(q.isEmpty()){
   List<Long> ids=pages.get(kind);
   if(offset>=ids.size())return rows;
   String[] args=new String[Math.min(21,ids.size()-offset)];
   for(int i=0;i<args.length;i++)args[i]=ids.get(offset+i).toString();
   String sql="SELECT id,body FROM clips WHERE id IN ("+String.join(",",Collections.nCopies(args.length,"?"))+") ORDER BY id DESC";
   try(Cursor c=db.rawQuery(sql,args)){
    while(c.moveToNext()){long id=c.getLong(0);rows.put(id,c.getString(1));ranks.put(id,rank.get(id));}
   }
  }else try(Cursor c=db.rawQuery("SELECT id,body FROM clips WHERE instr(lower(body),lower(?))>0 ORDER BY id DESC",new String[]{q})){
   while(rows.size()<21&&c.moveToNext()){
    long id=c.getLong(0);
    if(kind!=0&&(masks.get(id)&(1<<kind))==0)continue;
    if(offset-->0)continue;
    rows.put(id,c.getString(1));ranks.put(id,rank.get(id));
   }
  }
  return rows;
 }
 void edit(long id,String text){invalidate();masks.remove(id);getWritableDatabase().execSQL("UPDATE clips SET body=? WHERE id=?",new Object[]{text,id});}
 void remove(Collection<Long> ids){invalidate();for(long id:ids)masks.remove(id);
  SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
  try{for(long id:ids)db.delete("clips","id=?",new String[]{""+id});db.setTransactionSuccessful();}finally{db.endTransaction();}
 }
}
