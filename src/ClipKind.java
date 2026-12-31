package local.jijian.ime;
import java.util.regex.Pattern;
final class ClipKind {
 static final Pattern[] patterns={
  Pattern.compile("(?:[\\p{IsHan}]{2,12}(?:省|市|区|县|镇|乡|街道|村|路|街|巷|大道)){2}|[\\p{IsHan}]{1,12}(?:路|街|巷|大道|小区)\\s*\\d+号|(?i)\\d+\\s+[a-z ]{1,40}\\s(?:street|road|avenue|st|rd|ave)\\b"),
  Pattern.compile("(?i)(?:https?://|ftp://|www\\.)[^\\s]+|(?<![a-z0-9@._-])(?:[a-z0-9-]{1,63}\\.){1,6}(?:com|cn|org|net|io|dev|edu|gov|me|app)(?![a-z])"),
  Pattern.compile("(?i)[a-z0-9._%+-]{1,64}@[a-z0-9.-]{1,190}\\.[a-z]{2,24}"),
  Pattern.compile("(?i)密码|口令|密钥|秘钥|令牌|\\b(?:password|passwd|pwd|api[ _-]?key|secret|token|private key)\\b")
 };
 static boolean matches(String text,int kind){
  if(kind==0)return true;
  if(kind<=patterns.length)return patterns[kind-1].matcher(text).find();
  for(Pattern p:patterns)if(p.matcher(text).find())return false;
  return true;
 }
}
