package local.jijian.ime;
import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
class Words {
 private final Map<String,String> common=new HashMap<>();
 private final Map<String,List<String>> preferred=new HashMap<>();
 private volatile Index zh,ja,nexts,t9s,jp;
 Words(){
  for(String entry:("ni你呢泥拟逆妮尼 wo我握窝卧 ha哈蛤 o哦噢 hao好号浩豪毫耗郝 ma吗妈嘛马麻码骂 de的得地德 di地第低底弟帝敌 shi是时事十使市式试识实师世室食石视势士始诗史适失示拾 shen什身深神申甚沈 shui水谁睡税 shei谁 zai在再载灾仔宰 yi一以已意依易义亿衣医亦益议移艺疑异壹忆 le了乐勒 liao了聊料疗辽 bu不部布步补簿捕怖卜不 yao要药摇咬腰邀遥钥 you有又由右友优游邮油幽忧幼佑 zhe这着者折哲遮着 ze则责择泽 zen怎 me么没麽 mei没每美妹梅眉枚媒煤 hen很恨痕狠 he和合何河喝盒核呵贺赫鹤 ge个各歌哥格隔葛革 bie别憋 ta他她它塔踏 zhong中种重众钟终忠仲肿 guo国过果锅郭裹 ren人任认仁忍刃壬韧 men们门闷焖 na那哪拿纳娜呐南 nei内那馁哪 neng能 ke可克科课客刻颗壳渴柯 kan看砍刊堪侃坎 xi西系喜洗希习细戏息吸席析夕兮惜嘻熙 xia下夏吓霞虾侠狭峡 shang上商伤尚赏裳晌 tian天田添填甜恬 dian点电店典垫殿颠淀碘 jin今进近金仅尽紧禁斤锦劲津晋谨巾 chu出初处除楚触储厨础畜 gei给 dui对队堆兑怼 hui会回灰汇辉惠慧毁挥绘悔恢晖会 wei为位未味微围伟委维卫威尾喂谓危唯魏伪伪 xing行性型形星兴姓醒幸刑杏形 hang行航杭巷夯 chang长常场厂唱昌尝偿肠畅偿 zhang张章长账掌涨丈障仗帐 chong重冲充虫宠崇 yue月越约乐阅跃岳悦钥 dei得 zhao找照招赵着兆朝罩昭召朝 chao超朝潮炒吵抄巢差 cha查差茶插察叉岔 hai还海孩害嗨亥咳骇 huan还换欢环缓幻患唤 dou都斗豆抖逗兜陡 du读度都独毒堵杜渡督肚赌 da大打达答搭哒塔大 xiao小笑消校晓肖效销 xie写些谢鞋协斜携解血泄邪 xin新心信辛欣鑫薪芯馨 jian见件间建简键健减检坚剪剑尖兼肩渐舰监荐贱捡箭奸 tie贴铁帖 pan盘判盼潘攀畔 pin拼品频贫聘瓶 yin因音引银印饮阴隐姻殷 shu输书数树术属熟叔述舒鼠殊束署暑输 ru入如乳儒辱 fa法发罚乏伐阀 nv女 lv绿旅率律吕虑铝驴 lve略掠 nve虐疟 en嗯恩诶 ei诶欸").split(" +")){
   int i=0;while(i<entry.length()&&entry.charAt(i)<128)i++;
   if(i>0 && i<entry.length())common.put(entry.substring(0,i),entry.substring(i));
  }
  common.put("an","安按案暗岸俺鞍");
  common.put("ai","爱哎唉矮艾挨碍哀");
  common.put("xian","先现线县仙显闲鲜险限嫌献陷");
  common.put("qu","去取区曲趣趋渠娶");
  common.put("ji","几机记及即计级集急极寄鸡基季纪");
  common.put("qi","起其气期七器奇骑旗齐企汽弃");
  common.put("xue","学雪血穴");
  common.put("sheng","生声省升胜剩圣盛");
  common.put("ne","呢");
  for(String item:phrases){
   int i=0;while(item.charAt(i)<128)i++;
   preferred.computeIfAbsent(item.substring(0,i),k->new ArrayList<>()).add(item.substring(i));
  }
 }
 void load(Context context){
  zh=read(context,"zh.bin");
  ja=read(context,"ja.bin");
  nexts=read(context,"next.bin");
  t9s=read(context,"t9.bin");
  jp=read(context,"jp.bin");
 }
 List<String> next(String text){
  List<String> out=new ArrayList<>();Index idx=nexts;if(idx==null||text==null||text.isEmpty())return out;
  if(text.codePointCount(0,text.length())>=2){
   String key=text.substring(text.offsetByCodePoints(text.length(),-2));
   byte[] b=key.getBytes(StandardCharsets.UTF_8);
   String found=idx.find(b,0,b.length,false);
   if(found!=null&&!found.isEmpty()){for(String s:found.split("\n"))if(!s.isEmpty())out.add(s);}
  }
  return out.size()>20?new ArrayList<>(out.subList(0,20)):out;
 }
 Map<String,Integer> t9(String digits){
  Map<String,Integer> out=new LinkedHashMap<>();Index idx=t9s;if(idx==null||digits==null||digits.isEmpty())return out;
  byte[] b=digits.getBytes(StandardCharsets.UTF_8);
  String found=idx.find(b,0,b.length,false);
  if(found!=null)for(String w:found.split("\n"))if(!w.isEmpty())out.put(w,digits.length());
  return out;
 }
 // Higher scores favor common chunks and fewer word boundaries.
 private static final Map<String,String> frequent=new HashMap<>();
 static {
  for(String pair:("w我 n你 t他 d的 l了 m吗 y有 b不 h好 z在 s是 q去 x想 a啊 "+
    "wm我们 nm你们 tm他们 jt今天 mt明天 zt昨天 ht后天 tq天气 zm怎么 zmy怎么样 "+
    "wsm为什么 sm什么 sh时候 sj时间 xz现在 jd几点 jm见面 "+
    "ky可以 bky不可以 my没有 zd知道 bzd不知道 wj我家 wx我想 wy我要 wjd我觉得 "+
    "nh你好 nhm你好吗 zj再见 xx谢谢 dbq对不起 mgx没关系 bkq别客气 "+
    "zsm做什么 zgs这个是 zg这个 ng那个 yx一下 yj已经 hy还有 ws晚上 zs早上 "+
    "xw下午 zw中午 cf吃饭 hj回家 gz工作 sb上班 xb下班 yq一起 sjh手机号 "+
    "srf输入法 py拼音 sx手写 jj极简 jp键盘 fy翻译 jtb剪贴板 cs测试 "+
    "zgr中国人 zhrmghg中华人民共和国 bj北京 kl快乐 sr生日 xn新年 "+
    "pyq朋友圈 xh喜欢 wa晚安 yk一块 kx开心 ykz一块走 "+
    "zjz在家做 kym可以吗 xq星期 gl过来 hw回我 dh电话 xxn谢谢你 "+
    "kyb可以不 hhl好好聊 fxx发消息 dsh到时候 jh计划 qn去哪 "+
    "yz一直 xy需要 sjk数据库 dn电脑 dkh打开后 jx继续").split(" ")){
   int i=0;while(pair.charAt(i)<128)i++;
   frequent.put(pair.substring(0,i),pair.substring(i));
  }
 }
 private static class Match {
  final String word;final int score;
  Match(String word,int score){this.word=word;this.score=score;}
 }
 private List<Match> abbreviations(String raw,byte[] bytes,Index idx){
  int n=raw.length();
  List<List<Match>> paths=new ArrayList<>();
  for(int i=0;i<=n;i++)paths.add(new ArrayList<>());
  paths.get(n).add(new Match("",0));
  for(int i=n-1;i>=0;i--){
   List<Match> list=paths.get(i);
   for(int j=Math.min(n,i+16);j>i;j--){
    if(paths.get(j).isEmpty())continue;
    String key=raw.substring(i,j),usual=frequent.get(key);
    int len=j-i;
    String hit=len<2||idx==null?null:idx.find(bytes,i,j,true);
    for(Match tail:paths.get(j)){
     if(usual!=null){
      int bonus=len==1?-4:5*len-5;
      if(i==0&&len==1&&"我你他".contains(usual))bonus+=2;
      if(i>0&&len==1&&"我你他".contains(usual))bonus-=2;
      list.add(new Match(usual+tail.word,tail.score+bonus));
     }
     if(hit!=null&&!hit.equals(usual))list.add(new Match(hit+tail.word,tail.score+3*len-9));
    }
   }
   list.sort((a,b)->Integer.compare(b.score,a.score));
   Set<String> seen=new HashSet<>();
   list.removeIf(m->seen.size()>=6||!seen.add(m.word));
  }
  return paths.get(0);
 }
 private static Index read(Context context,String name){
  try(DataInputStream in=new DataInputStream(context.getAssets().open(name))){
   byte[] data=new byte[in.available()];
   in.readFully(data);
   return new Index(data);
  }catch(IOException e){return null;}
 }
 private static class Index {
  final byte[] data;
  final int count;
  Index(byte[] data){this.data=data;count=number(0);}
  int number(int p){
   return (data[p]<<24)|((data[p+1]&255)<<16)|((data[p+2]&255)<<8)|(data[p+3]&255);
  }
  // Each offset points at a NUL-terminated UTF-8 key followed by newline-separated words.
  List<String> startsWith(byte[] pre,int limit){
   List<String> out=new ArrayList<>();
   int lo=0,hi=count;
   while(lo<hi){int mid=(lo+hi)>>>1;int p=number(4*(mid+1));int i=0;
    while(i<pre.length&&pre[i]==data[p]){i++;p++;}
    boolean less=i<pre.length&&(pre[i]&255)>data[p];
    if(less)lo=mid+1;else hi=mid;
   }
   String ps=new String(pre,StandardCharsets.UTF_8);
   for(int i=lo;i<count&&out.size()<limit;i++){
    int p=number(4*(i+1)),q=number(4*(i+2));
    int k=p;while(k<q&&data[k]!=0)k++;
    String key=new String(data,p,k-p,StandardCharsets.UTF_8);
    if(!key.startsWith(ps))break;
    for(String w:new String(data,k+1,q-k-1,StandardCharsets.UTF_8).split("\n")){
     if(!w.isEmpty()){out.add(w);if(out.size()>=limit)return out;}
    }
   }
   return out;
  }
  String find(byte[] key,int start,int end,boolean first){
   int lo=0,hi=count;
   while(lo<hi){
    int mid=(lo+hi)>>>1,slot=4*(mid+1),p=number(slot),i=start;
    while(i<end && key[i]==data[p]){i++;p++;}
    int cmp=(i==end?0:key[i]&255)-(data[p]&255);
    if(cmp<0)hi=mid;
    else if(cmp>0)lo=mid+1;
    else {
     int limit=number(slot+4),q=++p;
     if(first)while(q<limit && data[q]!='\n')q++;
     return new String(data,p,(first?q:limit)-p,StandardCharsets.UTF_8);
    }
   }
   return null;
  }
 }
 private final String[] phrases={"shijie世界","tianqi天气","jisuanji计算机","xuesheng学生","laoshi老师","xuexi学习","daxue大学","xuexiao学校","riwen日文","yingyu英语","yingwen英文","hanzi汉字","zhonghuarenmingongheguo中华人民共和国","zhonghua中华","renmin人民","gongheguo共和国","shoujihao手机号","beijingshi北京市","chifan吃饭","zaoshang早上","xiawu下午","zhongwu中午","kuaile快乐","shengri生日","xinnian新年","henhao很好","piaoliang漂亮","kaixin开心","quna去哪","qunar去哪儿","zheli这里","nali哪里","nihao你好","nihaoma你好吗","nimen你们","women我们","tamen他们","tamen她们","zaijian再见","xiexie谢谢","zaoshanghao早上好","wanan晚安","zaima在吗","duibuqi对不起","meiguanxi没关系","bukeqi不客气","keyi可以","bukeyi不可以","meiyou没有","zhidao知道","buzhidao不知道","shenme什么","zenme怎么","weishenme为什么","zenmeyang怎么样","zenmeban怎么办","zhege这个","nage那个","yige一个","yixia一下","yijing已经","haiyou还有","xianzai现在","jintian今天","mingtian明天","zuotian昨天","shijian时间","shihou时候","wanshang晚上","zhongguo中国","zhongwen中文","shuru输入","shurufa输入法","jijian极简","jianpan键盘","jiantieban剪贴板","pinyin拼音","shouji手机","diannao电脑","yuyin语音","shouxie手写","riyu日语","fanyi翻译","ceshi测试","kaifa开发","gongneng功能","wenti问题","xiugai修改","dakai打开","shezhi设置","shanchu删除","fuzhi复制","zhantie粘贴","xihuan喜欢","woaini我爱你","haode好的","haoba好吧","xing行","chongqing重庆","yinhang银行","changsha长沙","beijing北京","shanghai上海","gongzuo工作","pengyou朋友","huijia回家","dengyixia等一下","bushi不是","jiushi就是","yinwei因为","suoyi所以","danshi但是","ruguo如果","xuyao需要","bangwo帮我","woxiang我想","woyao我要","wojuede我觉得","zhende真的","haha哈哈"};
 private String segment(String raw,byte[] bytes,Index dict){
  int n=raw.length();
  if(n<2 || n>96)return null;
  int[] cost=new int[n+1];
  String[] best=new String[n+1];best[n]="";
  for(int i=n-1;i>=0;i--){
   cost[i]=Integer.MAX_VALUE;
   for(int j=Math.min(n,i+34);j>i;j--){
    if(best[j]==null)continue;
    String key=raw.substring(i,j);
    List<String> known=preferred.get(key);
    String word=known==null?null:known.get(0);
    int penalty=2;
    if(word==null){
     String letters=common.get(key);
     if(letters!=null){word=letters.substring(0,1);penalty=5;}
     else if(dict!=null){
      word=dict.find(bytes,i,j,true);
      if(word!=null)penalty=word.codePointCount(0,word.length())>1?4:8;
     }
    }
    if(word!=null && penalty+cost[j]<cost[i]){
     cost[i]=penalty+cost[j];best[i]=word+best[j];
    }
   }
  }
  return best[0];
 }
 Map<String,Integer> choices(String raw){
  Map<String,Integer> out=new LinkedHashMap<>();
  raw=raw.toLowerCase(Locale.ROOT).replace('ü','v');
  if(!raw.matches("[a-z]+"))return out;
  Index dict=zh;
  byte[] bytes=raw.getBytes(StandardCharsets.UTF_8);
  if(raw.length()>96)return out;
  String combined=segment(raw,bytes,dict);
  List<Match> shortForms=abbreviations(raw,bytes,jp);
  if(preferred.containsKey(raw))for(String word:preferred.get(raw))out.put(word,raw.length());
  if(combined!=null && (common.containsKey(raw)||combined.length()*2<=raw.length()))out.put(combined,raw.length());
  if(raw.length()>=2&&!common.containsKey(raw)&&!shortForms.isEmpty()){
   int best=shortForms.get(0).score;
   for(Match m:shortForms){
    if(m.score<best-6 || (m.score<-6 && raw.length()<=4))break;
    out.putIfAbsent(m.word,raw.length());
   }
  }
  if(combined!=null)out.putIfAbsent(combined,raw.length());
  // A complete syllable followed by an initial and an accidental trailing key.
  if(combined==null&&raw.length()>=4&&raw.length()<=8){
   String base=common.get(raw.substring(0,raw.length()-2));
   String tail=frequent.get(raw.substring(raw.length()-2,raw.length()-1));
   if(base!=null&&tail!=null)out.putIfAbsent(base.substring(0,1)+tail,raw.length());
  }
  if(jp!=null){String f=jp.find(bytes,0,bytes.length,false);if(f!=null)for(String w:f.split("\n"))if(!w.isEmpty())out.putIfAbsent(w,raw.length());}
  // Let users commit a reliable prefix and keep editing the uncertain suffix.
  if(combined==null)for(int end=Math.min(raw.length()-1,16);end>=1;end--){
   String known=frequent.get(raw.substring(0,end));
   if(known!=null&&end>=2)out.putIfAbsent(known,end);
   if(end>=2&&jp!=null){
    String prefix=jp.find(bytes,0,end,true);
    if(prefix!=null)out.putIfAbsent(prefix,end);
   }
  }
  Map<String,Integer> singles=new LinkedHashMap<>();
  for(int n=Math.min(34,raw.length());n>0;n--){
   String key=raw.substring(0,n);
   List<String> known=preferred.get(key);
   if(known!=null)for(String word:known)out.putIfAbsent(word,n);
   String letters=common.get(key);
   boolean take=singles.isEmpty();
   if(take && letters!=null)for(int i=0;i<letters.length();i++)singles.putIfAbsent(letters.substring(i,i+1),n);
   String found=dict==null?null:dict.find(bytes,0,n,false);
   if(found!=null)for(String word:found.split("\n")){
    if(word.codePointCount(0,word.length())>1)out.putIfAbsent(word,n);
    else if(take)singles.putIfAbsent(word,n);
   }
  }
  singles.forEach(out::putIfAbsent);
  String lead=frequent.get(raw.substring(0,1));
  if(lead!=null)out.putIfAbsent(lead,1);
  if(out.isEmpty()&&dict!=null)for(String w:dict.startsWith(bytes,60))out.putIfAbsent(w,raw.length());
  if(combined==null && raw.length()>=2 && raw.length()<=6 && shortForms.isEmpty()){
   for(int i=raw.length()-1;i>=0&&out.size()<24;i--)for(char c='a';c<='z';c++){
    if(raw.charAt(i)==c)continue;
    String trial=raw.substring(0,i)+c+raw.substring(i+1);
    String seg=segment(trial,trial.getBytes(StandardCharsets.UTF_8),dict);
    if(seg!=null&&seg.length()>1)out.putIfAbsent(seg,raw.length());
   }
  }
  return out;
 }
 Map<String,Integer> japanese(String raw){
  Map<String,Integer> out=new LinkedHashMap<>();
  if(raw.isEmpty())return out;
  raw=raw.toLowerCase(Locale.ROOT);
  String hira=Kana.hira(raw);
  out.put(hira,raw.length());out.put(Kana.kata(raw),raw.length());
  Index dict=ja;
  if(dict==null)return out;
  for(int n=Math.min(raw.length(),128);n>0;n--){
   String key=Kana.hira(raw.substring(0,n));
   if(!hira.startsWith(key) || key.length()>32)continue;
   if(n<raw.length() && !hira.substring(key.length()).equals(Kana.hira(raw.substring(n))))continue;
   byte[] bytes=key.getBytes(StandardCharsets.UTF_8);
   String found=dict.find(bytes,0,bytes.length,false);
   if(found!=null)for(String word:found.split("\n"))out.putIfAbsent(word,n);
  }
  return out;
 }
}
