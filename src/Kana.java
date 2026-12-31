package local.jijian.ime;
import java.util.*;
class Kana {
 private static final Map<String,String> table=new HashMap<>();
 private static final String vowels="aiueo";
 private static int longest;
 private static void add(String key,String value){
  table.put(key,value);
  longest=Math.max(longest,key.length());
 }
 private static void row(String prefix,String base,String suffixes){
  for(int i=0;i<5;i++)if(suffixes.charAt(i)!='_')
   add(prefix+vowels.charAt(i),base+suffixes.charAt(i));
 }
 static {
  row("","","あいうえお");
  for(String s:"kかきくけこ gがぎぐげご sさしすせそ zざじずぜぞ tたちつてと dだぢづでど nなにぬねの hはひふへほ bばびぶべぼ pぱぴぷぺぽ mまみむめも yやいゆ_よ rらりるれろ wわ_う_を cかしくせこ".split(" "))
   row(s.substring(0,1),"",s.substring(1));
  for(String s:"kyき gyぎ syし shし zyじ jyじ jじ tyち cyち chち dyぢ nyに hyひ byび pyぴ myみ ryり fyふ vyゔ qyく".split(" ")){
   int last=s.length()-1;
   row(s.substring(0,last),s.substring(last),"ゃぃゅぇょ");
  }
  for(String s:"kwく gwぐ qく qwく swす zwず twと dwど tsつ fふ fwふ vゔ whう".split(" ")){
   int last=s.length()-1;
   row(s.substring(0,last),s.substring(last),"ぁぃぅぇぉ");
  }
  row("th","て","ゃぃゅぇょ");
  row("dh","で","ゃぃゅぇょ");
  for(String p:new String[]{"x","l"}){
   row(p,"","ぁぃぅぇぉ");
   row(p+"y","","ゃぃゅぇょ");
   add(p+"tu","っ");add(p+"tsu","っ");add(p+"wa","ゎ");
   add(p+"ka","ゕ");add(p+"ke","ゖ");
  }
  add("shi","し");add("ji","じ");add("chi","ち");add("tsu","つ");
  add("fu","ふ");add("vu","ゔ");add("wi","うぃ");add("we","うぇ");
  add("ye","いぇ");add("whu","う");add("xn","ん");add("-","ー");
 }
 static String hira(String raw){
  StringBuilder out=new StringBuilder(raw.length());
  int len=raw.length();
  for(int i=0;i<len;){
   char c=raw.charAt(i),next=i+1<len?raw.charAt(i+1):0;
   if(c=='n' && vowels.indexOf(next)<0 && next!='y'){
    out.append('ん');
    char after=i+2<len?raw.charAt(i+2):0;
    // nna、nnya 的第二个 n 属于下一个音节。
    i+=next=='\'' || (next=='n' && vowels.indexOf(after)<0 && after!='y')?2:1;
    continue;
   }
   if((c==next && "bcdfghjklmpqrstvwxyz".indexOf(c)>=0) || raw.startsWith("tch",i)){
    out.append('っ');i++;continue;
   }
   int end=Math.min(len,i+longest);
   String kana=null;
   while(end>i && (kana=table.get(raw.substring(i,end)))==null)end--;
   if(kana==null){out.append(c);i++;}
   else {out.append(kana);i=end;}
  }
  return out.toString();
 }
 static String kata(String raw){
  char[] chars=hira(raw).toCharArray();
  for(int i=0;i<chars.length;i++)if(chars[i]>='ぁ' && chars[i]<='ゖ')chars[i]+=0x60;
  return new String(chars);
 }
}
