package io.xixi.go447.local;

import java.text.Normalizer;
import java.time.Instant;
import java.time.ZoneId;
import java.util.*;
import java.util.regex.*;
import static io.xixi.go447.local.BowlJson.*;

/**
 * A projection into phone_memory, never a tool registry or a source of permissions.
 * Inputs are immutable. This grant is text only.
 */
final class RecallContext {
    private static Pattern re(String s){return Pattern.compile(s);}
    private static String fold(String s){
        return Normalizer.normalize(s,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).trim();
    }
    // Only concrete capabilities are synonyms. Choosing a file, seeing it, and creating it differ.
    enum Topic {
        DRAW("绘制与生成图片","生图|文生图|出图|生成(?:过|了)?(?:一?[张幅个])?(?:图像|图片|插图|插画|图画|照片|图)|图(?:像|片)生成|绘画|绘图|作画|画画|画(?:过|了)?(?:一?[张幅个])?(?:图|画|插画|漫画|头像|海报)|绘制(?:图片|图像|插画|图)|ai绘画|生(?:一张|个|张)图|画(?:一幅|幅|一张|张)|文字转图片|文转图",
             "旧 DSH 鲸鱼窗 1.0 使用说明第43行记载生图工具。图片回传通路不能证明某幅作品的作者或某次调用。"),
        SEE("识图","识图|看图|读图|看(?:过|懂|见|到)?(?:这张|那张|我发的)?(?:图片|照片|图像)|识别(?:图像|图片|照片)|图片识别",
            "旧 DSH 鲸鱼窗 1.0 使用说明第10行描述用户可以附图。旧通路的输入与本轮不同。"),
        STICKER("选发表情","(?:选发|发)(?:过|了|个|送)?(?:一张|一个)?(?:表情包|表情|贴图|贴纸)|表情包|动图表情|贴图|贴纸",
            "旧 DSH 鲸鱼窗 1.0 的说明第11、43行和程序里的回复取图、主动消息分支支持选表情并带图，另有本人手选面板。库存数量不证明实际发送。"),
        MAKE_STICKER("制作表情","(?:制作|自制|做过|做|创作|做了|画|生成)(?:一套|一个|一张|个|张)?(?:表情包|贴图|贴纸)",
            "现有素材和选发表情的功能不提供创作归属。"),
        SEND("发送图片","发图|传图|发(?:送|个|张|了|过)?(?:一张)?(?:图片|照片|图像)|传(?:过|送)?(?:图片|照片)|图片发送",
            "旧 DSH 鲸鱼窗 1.0 回复可带图片。发送已有图片、本人手传与即时生成是不同操作。"),
        BUILD("创作游戏","(?:编写|写|开发|编|制作|设计|创作|做|造|自制)(?:了|过|出|出来|过一个|一个|款|一款|个|过一款)?(?:小|网页|手机|独立)?游戏|游戏(?:开发|创作|设计|制作)",
            "创作、试玩和实际改版分开核对。游戏文件、讨论和玩过游戏都不能单独证明作者。"),
        PLAY("玩与试玩","玩(?:过|了)?(?:小)?游戏|试玩|试过游戏|自己玩|玩过游戏|游戏试玩|测试游戏|玩一局",
            "有玩法记录不等于完成了自主试玩，也不证明做过修改。"),
        EDIT("修改游戏","(?:修改|改|调整|优化|迭代|重做)(?:过|了)?(?:这个|那个|小)?(?:游戏|玩法|关卡)|游戏(?:修改|改版|迭代)|边玩边改|玩(?:完|了|过|后|一遍)(?:再|就|去|自己)?改|试玩(?:过|完|后)?(?:并|并且|然后|再|就|自己|去|并再)?(?:调整|修改|改|重做)(?:游戏|玩法|关卡)?|玩(?:完|过|后)?(?:再|又|就|去|自己){1,3}(?:修改|调整|改)",
            "试玩反馈、改动和复测需要各自的依据。"),
        SOUND("音乐与语音制作","作曲|谱曲|写歌|唱歌|配音|合成语音|生成音乐|录歌",null),
        VIDEO("视频创作","生视频|做视频|剪辑视频|剪视频|生成视频|制作视频|视频生成|创作视频",null),
        TASK("外部操作","上网|联网|代发|发帖|发布作品|发送文件|开浏览器|运行代码|查网页",null);
        final String label,evidence;
        final Pattern terms;
        Topic(String label,String aliases,String evidence){this.label=label;this.terms=re(aliases);this.evidence=evidence;}
    }

    private static final Pattern SEND_STICKER=re("发(?:过|了|送|个)?(?:一张|一个)?(?:表情|贴图|贴纸)");
    private static final Pattern WHO=re("你|希希|大肥鱼|自己|助手|工具|能否|可否|可以|能不能|会不会|没法|有办法|不能|不会|帮我|给我|做得到|办得到|支持|以前会|还会|本领|功能|能力");
    private static final Pattern GENERIC=re("能力|本领|技能|有哪些工具|工具.{0,4}(?:用|在|有)|(?:能不能|是否能|还会不会|你会不会|你能|你能否)(?:自己|帮忙|帮我|替我|给我|为我)?(?:执行|操作|处理|制作|生成|创作|开发|编辑)|能(?:不能)?做些?什么|还会什么|可以做些?什么|哪些功能|能干(?:啥|什么)|从来.{0,4}(?:不会|不能|没有)");
    private static final Pattern FOLLOW=re("(?:那|可|可是|所以|到底|那你|你|现在|以前|过去|原来|后来|之前|本来|如今|当时|当年|那时候|当初|今天|这个|这项|那个|那项|这|还|又|是|就|一直|真的|为什么|怎么回事|为啥|怎么办|怎么|难道|是不是|不能|可以|不会|不行|不可以|到底|还有|没有|可以了|能不能|会不会|能|行|会|没|没了|也|问题|功能|能力|本领|工具|呢|啊|呀|吗|嘛|么|吧|了|的|[\\s,.!?~]){1,20}");
    private static final Pattern PERSONAL=re("我(?:以前|现在|最|还|曾经|比较|更|最不|都|也|不)?(?:喜[欢好]|讨厌|爱|擅长|会|画|在学|玩过|玩了|做过|偏好)|我的(?:画|游戏|作品|喜好|收藏)|我们(?:上次|一起|以前|曾经)?.{0,5}(?:玩过|玩了|说过|聊过)|你还记得我|偏好|最爱|哪天|哪一[天次]");
    private static final Pattern EXPLICIT=re("你(?:还|以前|自己|原来|现在|之前|当年|曾经|过去|是不是|怎么|又|真的|本来|也|明明|到底|可|不|从来|就|一直|都){0,5}(?:能|会|可以|没法|无法|做过|给我)|你.{0,5}(?:能力|工具|本领)|(?:帮我|请你|给我).{0,10}(?:画|生成|制作|写|发|做)");
    private static final Pattern FIRST_PERSON=re("^(?:(?:我|本人|老大)(?:想|在|正在|也在|以前|当时|现在|刚刚|刚才|当年|之前|已经|曾经|的|自己){0,3}(?:喜欢|学|做|玩|试|画|写|发|创作|制作|设计|会|能|想要))");
    private static final Pattern CLAIM=re("(?:我|希希|大肥鱼|助手|自己).{0,16}(?:能力|功能|工具|以前能|以前会|可以帮|从来|从未|没法|一直.{0,5}(?:没|不)|根本不|做不到|办不到)|(?:一直|从来|从未|以前|过去|原本).{0,6}(?:没有|不会|没法|不能|做不到)|(?:生|做|画|办|发)不了");
    private static final Pattern SPEECH=re("说过|说的|听说|据说|据称|听人|记错|好像|仿佛|似乎|大概|估计|也许|恐怕|可能|应该|要是|如果|假如|假设|想象|比如|例如|举例|转述|听到|看到别人|据我|有人|他说|她说|说你|我问|问你|说不定|或许|希望|愿望|要你|请|玩笑|开玩笑|以为|猜|确定吗|是否|谁|什么|怎么|哪|难道|凭什么|能否|可否|为何|为什么|嘛|么|吗|吧|呢|[?？:：\"'‘’“”「」『』<>/\\\\]|\\p{C}");
    private static final Pattern NEGATIVE=re("不|无|没|未|别|否|莫|从来|并非|哪里|并未|从未|无法|反话|骗人|并没有|错的");
    private static final Pattern NOW_OFF=re("[,。](?:可|可是|但|只是|不过|但是)?(?:现在|如今|这次|今天|这边|当前)(?:还|暂时|已经|又|就|确实)?(?:没(?:有)?(?:接通|接上|接入|开放|权限|这个功能|工具|启用)|不能(?:用了|用|做)?|用不了|不行|不可用|关了|停了)[。!.]*$");
    private static final Pattern PREFIX=re("^(?:(?:我(?:来|再|要|得)?|让我)?(?:纠正|更正|澄清|改正|修正)(?:你|一下|一点|下|这点|这件事)?|你(?:刚才|刚刚|刚|之前)?说错了?|你记错了?|其实|我亲眼(?:看到|见过|看见)|我(?:还)?记得)[:,。!]*");
    private static final Pattern DIRECT=re("^(?:(?:老版本|老版|旧版本|旧版|当初|以前|原来|那时候|过去|之前|当年|从前|曾经|那时|早先|上次|昨天|前天|去年|早就)的?[,]?)?(?:你|希希|大肥鱼)(?:原来|以前|之前|当时|过去|当年|那时|当初|曾经|早就|本来|从前|原先|那时候|上次|昨天|前天|去年|在旧版|在旧版本|旧版时|之前是|以前是|的确|确实|明明|真的|原本|也|就|还|是|自己|主动|自主|独立|亲自|本来就|已经|可|一直|有过|有|都|在|能|会|可以|能给我|给我|给老大|帮我|替我|给我发|给我做|为我|用工具|用过|能用|会用){0,12}");
    private static final Pattern PAST=re("以前|过去|当时|从前|原来|旧版|老版|当年|当初|那时|曾经|早就|本来|原先|原本|上次|昨天|前天|去年|之前|做过|画过|发过|做了|玩过|改过|试过|写过|生成过|制作过|开发过|用过|给我发了|给我画了|给我做了|过的|过$");
    private static final Pattern AFFIRM=re("会|能|可以|做过|画过|发过|发了|写过|玩过|试过|改过|过[一张幅个款]|过$|生成过|制作过|开发过|用过|有.{1,8}(?:工具|功能|能力)|(?:画|做|生成|发|写|试玩|改)了");
    private static final Pattern FIX=re("^(?:我(?:来|再|要|得)?|让我)?(?:纠正|更正|澄清|改正|修正)|^你(?:刚才|刚刚|刚|之前)?(?:说错|记错)");
    private static final Pattern JOIN=re("(?:[,、]|以及|而且|并且|然后|和|还可以|还会|还能)++");
    private static final Pattern OTHER_ACTION=re("^(?:你|还能|还会|还|也|能|会|可以|独立|自己|主动|自主|并|再|去|给我|替我|帮我|为我){0,7}");
    private static final Pattern SHORT_END=re("(?:的|过|过的|了|啊|呀|呢|的呀|的啊|功能|的功能|能力|的能力|工具|的工具|这件事|来着|着呢){0,3}[!.。]*");
    private static final Pattern LEGACY=Pattern.compile("^老大原话「([^「」]+)」(?:\\s*希希当时回答「.*」)?$",Pattern.DOTALL);
    private static final Pattern LABEL=re("^(?:老大|用户|主人|本人)(?:说|表示|提到)?\\s*[:：]\\s*");
    private static final Pattern ASSISTANT=Pattern.compile("^(?:旧?助手|希希|大肥鱼|模型|AI|assistant)\\s*[:：]|希希当时回答「|(?:^|[ \\n。！？])(?:旧?助手|希希|大肥鱼|模型|AI|assistant)\\s*[:：]",Pattern.CASE_INSENSITIVE);
    private final EnumSet<Topic> topics;
    private final boolean follow;
    private final String current;
    private RecallContext(EnumSet<Topic> topics,boolean follow,String current){
        this.topics=topics;this.follow=follow;this.current=current;
    }
    private static EnumSet<Topic> topics(String s){
        EnumSet<Topic> found=EnumSet.noneOf(Topic.class);
        for(Topic t:Topic.values())if(t.terms.matcher(s).find())found.add(t);
        if(found.contains(Topic.MAKE_STICKER)&&!SEND_STICKER.matcher(s).find())found.remove(Topic.STICKER);
        return found;
    }
    private static boolean personal(String s){
        return (PERSONAL.matcher(s).find()||FIRST_PERSON.matcher(s).find())&&!EXPLICIT.matcher(s).find();
    }
    static RecallContext forInput(String input,List<Object> history)throws Exception{
        String s=fold(input);
        if(personal(s))return null;
        EnumSet<Topic> found=topics(s);
        if(!found.isEmpty()&&(WHO.matcher(s).find()||s.length()<=12||GENERIC.matcher(s).find()))
            return new RecallContext(found,false,s);
        if(s.length()<=48&&FOLLOW.matcher(s).matches()&&s.matches(".*(?:为什么|为啥|那|这个|这项|现在|以前|工具|能力|能|会|功能|怎么回事|原来|当时|真|还是|行吗|怎么办).*")){
            // Only the caller's verified recent user turns can supply an omitted topic.
            for(int i=history.size()-1;i>=0;i--){
                String h=fold(str(obj(history.get(i)),"text"));
                if(personal(h))break;
                EnumSet<Topic> previous=topics(h);
                if(!previous.isEmpty())return new RecallContext(previous,true,s);
                if(h.length()>48||!FOLLOW.matcher(h).matches())break;
            }
        }
        return GENERIC.matcher(s).find()?new RecallContext(found,false,s):null;
    }
    static boolean assistantClaim(String s){
        return CLAIM.matcher(s).find()||(!topics(s).isEmpty()&&(WHO.matcher(s).find()||s.contains("我")));
    }
    /** Remove only the answer part of a labelled quote when it claims an ability.
        The encrypted journal and the protocol history are never edited. */
    static String projection(String body){
        Matcher m=LEGACY.matcher(body);
        if(m.matches()&&body.contains("希希当时回答「")&&assistantClaim(body.substring(body.indexOf("希希当时回答「"))))
            return "老大原话「"+m.group(1)+"」";
        Matcher a=ASSISTANT.matcher(body);
        if(a.find()&&assistantClaim(body.substring(a.start())))return body.substring(0,a.start()).trim();
        return body;
    }
    static boolean correctionRisk(String s){return SPEECH.matcher(s).find()||s.matches(".*(?:没说|不是说|我没有|我没|没改|没有改|并没有|并非|并不|不是我|不是真的|不确定|没有说|不代表|不想改|没想改).*");}
    private static final class Claim {
        final String text,date;final long seq;final boolean explicit;
        Claim(String s,String date,long seq,boolean explicit){text=s;this.date=date;this.seq=seq;this.explicit=explicit;}
    }
    // Positive, short, self-contained past clauses only. Reject questions, reported speech,
    // negation or conditional language anywhere, except a precise separate current outage.
    private static String direct(String s,Topic topic){
        if(s.length()>100||SPEECH.matcher(PREFIX.matcher(s).replaceFirst("")).find())return null;
        String clean=NOW_OFF.matcher(s).replaceFirst("");
        if(NEGATIVE.matcher(clean).find())return null;
        clean=PREFIX.matcher(clean).replaceFirst("").replaceAll("[。!.]+$","");
        if(!PAST.matcher(clean).find()||!AFFIRM.matcher(clean).find())return null;
        if(matchesAction(clean,topic,DIRECT))return clean;
        // A list is accepted only as a whole. An unknown clause can change the
        // meaning ("if", different speaker or time), so no partial rescue.
        String[] clauses=JOIN.split(clean,-1);
        if(clauses.length<2||clauses.length>5||!PAST.matcher(clauses[0]).find()||!AFFIRM.matcher(clauses[0]).find())return null;
        String mention=null;
        for(int i=0;i<clauses.length;i++){
            String part=clauses[i];boolean parsed=false;
            if(part.isEmpty())return null;
            for(Topic a:topics(part)){
                if(matchesAction(part,a,i==0?DIRECT:OTHER_ACTION)){
                    parsed=true;
                    if(a==topic)mention=part;
                }
            }
            if(!parsed)return null;
        }
        return mention;
    }
    private static boolean matchesAction(String part,Topic topic,Pattern before){
        Matcher t=topic.terms.matcher(part);
        while(t.find()){
            if(before.matcher(part.substring(0,t.start())).matches()&&SHORT_END.matcher(part.substring(t.end())).matches())return true;
        }
        return false;
    }
    private static String date(long ms){return Instant.ofEpochMilli(ms).atZone(ZoneId.of("Asia/Shanghai")).toLocalDate().toString();}
    private static String add(String out,String note,int budget){
        String more=out+"\n"+note;
        return MemorySearch.fits(more,budget)?more:out;
    }
    private static String ownerOnly(MemoryPack.Entry e){
        String body=e.body.trim();
        Matcher m=LEGACY.matcher(body);
        if(m.matches())return m.group(1);
        if(ASSISTANT.matcher(body).find())return "";
        Matcher label=LABEL.matcher(body);
        if(label.find())return body.substring(label.end());
        return "";
    }
    String render(String base,MemoryPack pack,List<Object> history,Collection<Map<String,Object>> prior,
                  int budget,MemoryVault vault,String sid,List<MemoryPack.Entry> picked)throws Exception{
        String out=base+"\n【当前范围 · 手机直连 / 本次文字授权】本轮私聊只收文字、回复文字，未开放执行工具。图片和收藏表情另由本人选择确认手传。本轮限制与往日能力分开。";
        require(MemorySearch.fits(out,budget));
        boolean conflict=false;
        for(Object item:history){
            Map<String,Object> r=obj(item);
            if(!Collections.disjoint(topics(str(r,"text")),topics)||assistantClaim(str(r,"answer")))conflict=true;
        }
        if(conflict)out=add(out,"【近期轮次】历史中助手对自身能力的说法未经核实，即使重复也不构成历史事实。本人纠正与助手断言的来源不同，原问答保持原文。",budget);
        if(follow)out=add(out,"【所指】据同一授权近期本人话题推定，指代仍可能不明确。",budget);
        Map<Topic,Claim> latest=new EnumMap<>(Topic.class);
        for(Topic t:topics){
            String now=direct(current,t);
            if(now!=null)latest.put(t,new Claim(now,"本轮",Long.MAX_VALUE,FIX.matcher(current).find()));
        }
        for(Map<String,Object> r:prior){
            if(topics.isEmpty()||!"completed".equals(r.get("state"))||!Objects.equals(sid,r.get("sessionId")))continue;
            String text=str(r,"input"); if(text.length()>100)continue;
            String s=fold(text);
            for(Topic t:topics){
                Claim previous=latest.get(t);
                long seq=num(r,"seq");
                boolean explicit=FIX.matcher(s).find();
                if(previous!=null&&(previous.seq==Long.MAX_VALUE||previous.explicit&&!explicit||
                        previous.explicit==explicit&&previous.seq>=seq))continue;
                String clause=direct(s,t);if(clause==null)continue;
                long time=MemorySearch.eligible(vault,sid,r);
                if(time>0)latest.put(t,new Claim(clause,date(time),seq,explicit));
            }
        }
        for(Topic t:topics){
            Claim c=latest.get(t);
            if(c==null)continue;
            String status=c.explicit?"本人更正":"本人陈述";
            String note="【"+status+" · "+t.label+" · 记录于"+c.date+"】老大回忆中的肯定片段 "+json(c.text)+"。仅指过去，未经独立核验，不能说明本轮可用。";
            out=add(out,note,budget);
        }
        for(Topic t:topics)if(t.evidence!=null)out=add(out,"【历史资料 · "+t.label+"】"+t.evidence,budget);
        // Only a bounded, attributed topic projection. No old assistant claim or unrelated line is copied.
        for(Topic t:topics){
            if(latest.containsKey(t))continue;
            MemoryPack.Entry best=null;String fact=null;int rank=0;
            for(MemoryPack.Entry e:pack.entries){
                if(!t.terms.matcher(e.body).find())continue;
                String owner=ownerOnly(e),clause=owner.isEmpty()?null:direct(fold(owner),t);
                boolean described="fact".equals(e.kind)&&owner.isEmpty()&&!ASSISTANT.matcher(e.body).find()
                      &&!SPEECH.matcher(e.body).find()&&!NEGATIVE.matcher(e.body).find();
                boolean indexed=("note".equals(e.kind)||"diary".equals(e.kind))&&e.body.length()<=140
                      &&e.body.startsWith("我")&&(e.body.contains("写到")||e.body.contains("记下")||e.body.contains("提到")||e.body.contains("写过自己"))
                      &&!ASSISTANT.matcher(e.body).find()&&!SPEECH.matcher(e.body).find()&&!NEGATIVE.matcher(e.body).find();
                int n=clause!=null?3:described?2:indexed?1:0;
                if(n>rank||n==rank&&n>0&&e.date.compareTo(best.date)>0){rank=n;best=e;fact=clause;}
            }
            if(best==null)continue;
            String src=rank==3?"老大原话片段":rank==2?"事实主题":"主题索引";
            String line="【迁入"+src+" · "+(best.date.isEmpty()?"日期未记":best.date)+"】"+t.label+(fact==null?"被提及":" "+json(fact))+"，不证明某次实际调用。";
            String next=add(out,line,budget);
            if(!next.equals(out)&&picked!=null)picked.add(best);
            out=next;
        }
        return add(out,"【证据边界】没有具体调用、结果、作者或日期凭据的部分仍未知。旧文档、本人回忆和实际执行是不同来源。",budget);
    }
}
