package local.jijian.ime;
import java.util.regex.Pattern;
final class ClipKind {
 static final Pattern[] patterns={
  Pattern.compile("(?i)(?:\\b[a-z]:[\\\\/]|\\\\\\\\[^\\\\/\\s]+[\\\\/]|file:/+|(?<![\\w:/])(?:~|\\.{1,2})?/(?!/)(?=[^/\\s]+/|[^/\\s]+\\.[a-z0-9]{1,12}\\b|(?:sdcard|storage|data|mnt|home|users|tmp|var|etc|opt|usr|system|downloads?)\\b))"),
  Pattern.compile("(?i)(?:https?://|ftp://|www\\.)[^\\s]+|(?<![a-z0-9@._-])(?:[a-z0-9-]{1,63}\\.){1,6}(?:com|cn|org|net|io|dev|edu|gov|me|app)(?![a-z])"),
  Pattern.compile("(?i)[a-z0-9._%+-]{1,64}@[a-z0-9.-]{1,190}\\.[a-z]{2,24}"),
  Pattern.compile("(?i)密码|口令|密钥|秘钥|令牌|\\b(?:password|passwd|pwd|api[ _-]?key|secret|token|private key)\\b")
 };
 static final Pattern web=Pattern.compile("(?i)(?:\\b(?:https?|ftps?|rtsp|magnet|thunder|ed2k):(?:/{0,2})|(?<![\\w@/\\\\])(?:[a-z0-9-]+\\.)+[a-z]{2,24}(?:/|\\?|#))");
 static int mask(String s,int manual){
  boolean link=matches(s,2);
  int m=link?4:matches(s,1)?2:0;
  if(matches(s,3))m|=8;
  if(manual==1||manual<0&&matches(s,4))m|=16;
  return m==0?32:m;
 }
 static boolean matches(String text,int kind){
  if(kind==1||kind==2){
   boolean url=web.matcher(text).find()||patterns[1].matcher(text).find();
   if(kind==2)return url;
   if(url)return false;
  }
  if(kind==0)return true;
  if(kind<=patterns.length)return patterns[kind-1].matcher(text).find();
  for(Pattern p:patterns)if(p.matcher(text).find())return false;
  return true;
 }
}
