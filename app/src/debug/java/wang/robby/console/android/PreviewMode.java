package wang.robby.console.android;
import android.content.Intent;
import org.json.JSONObject;
/** Debug-only isolated visual fixture. No requests and no real credentials. */
final class PreviewMode {
 private static boolean signedOut, realUpdate, realUU, realLight;
 static boolean isBuild(){return true;}
 static boolean loggedIn(){return !signedOut;}
 private static volatile java.time.Instant clipboardStart = java.time.Instant.now();
 private static volatile boolean shortClipboard, delayedClipboard, changedClipboard;
 static void configure(android.app.Activity activity,Intent intent){
  clipboardStart = java.time.Instant.now();
  shortClipboard = intent.getBooleanExtra("preview_clipboard_short", false);
  delayedClipboard = intent.getBooleanExtra("preview_clipboard_slow", false);
  changedClipboard = intent.getBooleanExtra("preview_clipboard_changed", false);
  signedOut=intent.getBooleanExtra("preview_signed_out",false);realUpdate=intent.getBooleanExtra("preview_real_update",false);realUU=realUU||intent.getBooleanExtra("preview_real_uu",false);realLight=realLight||intent.getBooleanExtra("preview_real_light",false);}
 /**
  * Opt-in device check of the real GitHub path: the preview pretends to be 0.3.0, so it finds and downloads the
  * newest release and verifies its SHA-256; the package check then stops it, because the preview is another package.
  */
 static String realUpdateAs(){return realUpdate?"0.3.0":null;}
 /** Opt-in device check of the UU 远程 protocol: the UU 远程 page then uses this preview's own store and really opens UU 远程. */
 static boolean realUU(){return realUU;}
 /** Opt-in device check of 米家灯光: the page then uses this preview's own settings and really talks to the lamp on this Wi-Fi. */
 static boolean realLight(){return realLight;}
 /** A synthetic lamp for 米家灯光; nothing is sent. */
 static MiioLight.Reading light(){return new MiioLight.Reading("yeelink.light.lamp22","2.0.8_0013",new MiioLight.State(true,80,4000),MiioLight.layout("yeelink.light.lamp22"));}
 /** Synthetic bound computers for the UU 远程 page; their ids are not UU 远程's and nothing is opened. */
 static java.util.List<UURemote.Device> uuDevices(){long day=86_400_000L,now=System.currentTimeMillis();
  return java.util.List.of(new UURemote.Device("preview1","preview","书房 Mac mini",now-3*day,"success",now-day),new UURemote.Device("preview2","preview","公司 Windows",now-9*day,"device_offline",now-2*day));}
 /** Synthetic newer release so the update card can be checked without contacting GitHub. */
 static AppUpdate.Release update(){return new AppUpdate.Release("9.9.9","界面预览更新","合成的新版本，只用于检查更新卡片和系统安装流程。","2026-10-16","robby-console-android-9.9.9.apk","",245760,"");}
 /** Synthetic 心力球 day: a morning of transcript and its timeline; no audio, no request. */
 static JSONObject mindBall(){
  try{java.time.ZonedDateTime d=java.time.LocalDate.now().atTime(9,0).atZone(java.time.ZoneId.systemDefault());java.util.function.LongUnaryOperator at=m->d.plusMinutes(m).toInstant().toEpochMilli();
   org.json.JSONArray segs=new org.json.JSONArray();String[] text={"早上和产品组过了一遍 0.31 的范围，定了周五前把录音功能提测。","小李说报价单他下午三点前发给王总，我答应明天上午把合同条款再看一遍。","中午和妈妈打电话，周六晚上回家吃饭，记得带上体检报告。"};
   for(int i=0;i<text.length;i++)segs.put(new JSONObject().put("start",at.applyAsLong(i*90)).put("end",at.applyAsLong(i*90+10)).put("text",text[i]));
   String tomorrow=java.time.LocalDate.now().plusDays(1).toString();
   return new JSONObject().put("segments",segs).put("summarizedAt",at.applyAsLong(200)).put("summarizedThrough",at.applyAsLong(190)).put("done",new JSONObject())
    .put("timeline",MindBall.parseTimeline(new JSONObject().put("summary","上午确定了 0.31 的范围和提测时间，下午有两件合同相关的事要跟进。").put("items",new org.json.JSONArray()
     .put(new JSONObject().put("time","09:00").put("kind","event").put("title","确定 0.31 范围，周五前录音功能提测").put("detail","产品组晨会"))
     .put(new JSONObject().put("time","10:30").put("kind","todo").put("title","审阅合同条款").put("due",tomorrow+" 12:00"))
     .put(new JSONObject().put("time","10:30").put("kind","event").put("title","小李下午三点前把报价单发给王总"))
     .put(new JSONObject().put("time","12:00").put("kind","todo").put("title","周六回家吃饭，带上体检报告").put("detail","和妈妈通话时约定"))).toString()).put("model","deepseek-flash"));
  }catch(Exception e){throw new IllegalStateException(e);}
 }
 /** Synthetic 心力球 week for 看板: today as above, plus earlier days with recording time and one 待办 left open. */
 static java.util.Map<String,JSONObject> mindBallWeek(){
  try{java.util.Map<String,JSONObject> out=new java.util.HashMap<>();java.time.LocalDate today=java.time.LocalDate.now();out.put(today.toString(),mindBall());
   int[][] week={{1,95},{2,40},{4,130},{5,25}};String[] todo={"给物业回电话确认维修时间","把周报发给团队","","预约下周的体检"};
   for(int k=0;k<week.length;k++){java.time.LocalDate day=today.minusDays(week[k][0]);long start=day.atTime(10,0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
    org.json.JSONArray items=new org.json.JSONArray().put(new JSONObject().put("time","10:00").put("kind","event").put("title","整理当天的会议记录"));
    if(!todo[k].isEmpty())items.put(new JSONObject().put("time","15:30").put("kind","todo").put("title",todo[k]));
    JSONObject done=new JSONObject();if(k==1)done.put(MindBall.todoKey(items.getJSONObject(1)),start);
    out.put(day.toString(),new JSONObject().put("segments",new org.json.JSONArray().put(new JSONObject().put("start",start).put("end",start+week[k][1]*60_000L).put("text","合成的录音原文。")))
     .put("timeline",new JSONObject().put("summary","合成的一天。").put("items",items)).put("done",done));}
   return out;
  }catch(Exception e){throw new IllegalStateException(e);}
 }
 /** Synthetic 运行状态 round covering every label the page can show; example.com hosts only. */
 private static JSONObject status(String time)throws Exception{return new JSONObject("""
  {"schemaVersion":2,"generatedAt":"NOW","cacheSeconds":60,"cacheHit":true,"partial":false,
   "sourceStatus":{"sites":{"available":true,"stale":false,"legacyContract":false,"staleAgeSeconds":0,"fetchedAt":"NOW"},"upstreams":[]},
   "summary":{"publicOnline":3,"publicKnown":4,"publicTotal":4,"privateOnline":3,"privateKnown":4,"privateTotal":5,"upstreamOperational":1,"upstreamTotal":2},
   "sites":[
    {"hostname":"home.example.com","label":"演示主页","surface":"public_page","expectation":"public_reachable","tracker":"active","online":true,"reachable":true,"status":200,"latencyMs":182,"dns":{"resolved":true,"recordType":"address"}},
    {"hostname":"blog.example.com","label":"演示博客","surface":"public_page","expectation":"public_reachable","tracker":"active","online":true,"reachable":true,"status":200,"latencyMs":246,"dns":{"resolved":true,"recordType":"cname"}},
    {"hostname":"lab.example.com","label":"演示实验站","surface":"public_page","expectation":"public_reachable","tracker":"active","online":false,"reachable":false,"status":null,"latencyMs":null,"dns":{"resolved":false,"recordType":null}},
    {"hostname":"share.example.com","label":"演示分享页","surface":"public_page","expectation":"public_reachable","tracker":"excluded","online":true,"reachable":true,"status":301,"latencyMs":97,"dns":{"resolved":true,"recordType":"address"}},
    {"hostname":"admin.example.com","label":"演示管理端","surface":"private_entry","expectation":"auth_gateway","tracker":"excluded","online":true,"reachable":true,"status":302,"latencyMs":88,"dns":{"resolved":true,"recordType":"address"}},
    {"hostname":"code.example.com","label":"演示源码","surface":"private_entry","expectation":"auth_gateway","tracker":"excluded","online":false,"reachable":true,"status":200,"latencyMs":131,"dns":{"resolved":true,"recordType":"address"}},
    {"hostname":"stats.example.com","label":"演示统计","surface":"private_entry","expectation":"service_reachable","tracker":"excluded","online":true,"reachable":true,"status":200,"latencyMs":154,"dns":{"resolved":true,"recordType":"cname"}},
    {"hostname":"img.example.com","label":"演示图床","surface":"service","expectation":"service_reachable","tracker":"excluded","online":true,"reachable":true,"status":404,"latencyMs":61,"dns":{"resolved":true,"recordType":"address"}},
    {"hostname":"id.example.com","label":"演示身份门户","surface":"service","expectation":"service_reachable","tracker":"excluded","online":null,"reachable":null,"status":null,"latencyMs":null,"dns":{"resolved":null,"recordType":null}}
   ],
   "upstreams":[
    {"id":"openai-status","name":"OpenAI","available":true,"stale":false,"state":"operational","indicator":"none","updatedAt":"NOW","components":[{"name":"Codex in ChatGPT Desktop","status":"operational"},{"name":"Responses","status":"operational"}]},
    {"id":"github-status","name":"GitHub","available":true,"stale":false,"state":"degraded","indicator":"minor","updatedAt":"NOW","components":[{"name":"Git Operations","status":"operational"},{"name":"API Requests","status":"degraded_performance"},{"name":"Actions","status":"partial_outage"}]}
   ]}
  """.replace("NOW",time));}
 /** Synthetic Token 额度 snapshot in the server's fixed account order; example addresses only. */
 private static JSONObject tokens()throws Exception{
  java.time.Instant now=java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
  java.util.function.LongFunction<String> at=h->now.plusSeconds(h*3600).toString();
  String json="""
  {"schemaVersion":1,"generatedAt":"NOW","staleAfterSeconds":120,"refreshAfterSeconds":30,"accounts":[
   {"id":"codex-1","provider":"OpenAI","product":"codex","label":"ChatGPT Codex","profile":{"name":null,"email":"demo-one@example.com"},"subscription":{"planName":"ChatGPT Pro 500","planMultiplier":25},"monthlyCost":{"basis":"official-price","amountMinor":50000,"currency":"USD","observedAt":null},"status":"connected","reason":"connected","checkedAt":"NOW","lastSuccessAt":"NOW","sourceCollectedAt":"NOW","source":"演示采集器",
    "windows":[{"id":"primary","label":"5 小时窗口","model":null,"quotaGroup":"default","remainingPercent":72,"remaining":null,"limit":null,"unit":"percent","resetsAt":"R3","startsAt":"S2","unlimited":false},
               {"id":"weekly","label":"每周额度","model":null,"quotaGroup":"default","remainingPercent":64,"remaining":null,"limit":null,"unit":"percent","resetsAt":"R12","startsAt":"S144","unlimited":false}],
    "usageRoute":null,"credits":{"remaining":120,"unlimited":false},"resetCredits":{"available":2,"applicable":1,"detailsAt":null,"cards":[{"id":"card-preview-1","status":"available","expiresAt":"R48","grantedAt":"S144"}]},"usageTrend":null},
   {"id":"codex-2","provider":"OpenAI","product":"codex","label":"ChatGPT Codex","profile":{"name":null,"email":"demo-two@example.com"},"subscription":{"planName":"Plus","planMultiplier":null},"monthlyCost":null,"status":"stale","reason":"stale","checkedAt":"NOW","lastSuccessAt":"S3","sourceCollectedAt":"S3","source":"演示采集器",
    "windows":[{"id":"weekly","label":"每周额度","model":null,"quotaGroup":"default","remainingPercent":18,"remaining":null,"limit":null,"unit":"percent","resetsAt":"R48","startsAt":"S120","unlimited":false}],"usageRoute":null,"credits":null,"resetCredits":null,"usageTrend":null},
   {"id":"claude-1","provider":"Anthropic","product":"claude","label":"Claude","profile":{"name":"演示账号","email":null},"subscription":{"planName":"Claude Max","planMultiplier":5},"monthlyCost":{"basis":"receipt","amountMinor":2165,"currency":"USD","observedAt":null},"status":"connected","reason":"connected","checkedAt":"NOW","lastSuccessAt":"NOW","sourceCollectedAt":"NOW","source":"演示采集器",
    "windows":[{"id":"five_hour","label":"5 小时","model":null,"quotaGroup":"default","remainingPercent":72,"remaining":null,"limit":null,"unit":"percent","resetsAt":"R3","startsAt":"S2","unlimited":false},
               {"id":"seven_day","label":"每周","model":null,"quotaGroup":null,"remainingPercent":30,"remaining":null,"limit":null,"unit":"percent","resetsAt":"R48","startsAt":"S120","unlimited":false}],"usageRoute":null,"credits":null,"resetCredits":null,
    "reportedResetCredits":{"available":1,"applicable":1,"detailsAt":"S4","provenance":"official-web","cards":[{"id":"card-preview-claude","status":"available","expiresAt":"R12","grantedAt":null,"resetType":"full","startsAt":"S144"}]},"usageTrend":null},
   {"id":"claude-2","provider":"Anthropic","product":"claude","label":"Claude","profile":null,"subscription":null,"monthlyCost":null,"status":"not_configured","reason":"not_configured","checkedAt":null,"lastSuccessAt":null,"sourceCollectedAt":null,"source":"未配置","windows":[],"usageRoute":null,"credits":null,"resetCredits":null,"usageTrend":null},
   {"id":"grok","provider":"xAI","product":"grok","label":"Grok Build","profile":null,"subscription":null,"monthlyCost":null,"status":"needs_auth","reason":"needs_auth","checkedAt":"NOW","lastSuccessAt":null,"sourceCollectedAt":null,"source":"演示采集器","windows":[],"usageRoute":null,"credits":null,"resetCredits":null,"usageTrend":null}
  ],"additionalAccounts":[
   {"id":"today-cn","provider":"TodayAI","product":"today-cn","label":"TodayAI 中国版","profile":{"name":"手机尾号 0000","email":null},"subscription":{"planName":"TodayAI Pro"},"monthlyCost":null,"status":"connected","reason":"connected","checkedAt":"NOW","lastSuccessAt":"NOW","sourceCollectedAt":"NOW","source":"演示采集器",
    "windows":[{"id":"usage","label":"额度","model":null,"quotaGroup":"default","remainingPercent":36,"remaining":null,"limit":null,"unit":"percent","resetsAt":"R48","startsAt":"S120","unlimited":false}],"usageRoute":null,"credits":null,"resetCredits":{"available":0,"applicable":null,"detailsAt":"NOW","cards":[]},"usageTrend":null},
   {"id":"today-global","provider":"TodayAI","product":"today-global","label":"TodayAI 全球版","profile":{"name":null,"email":"demo-today@example.com"},"subscription":{"planName":"TodayAI Pro"},"monthlyCost":null,"status":"connected","reason":"connected","checkedAt":"NOW","lastSuccessAt":"NOW","sourceCollectedAt":"NOW","source":"演示采集器",
    "windows":[{"id":"usage","label":"额度","model":null,"quotaGroup":"default","remainingPercent":76,"remaining":null,"limit":null,"unit":"percent","resetsAt":"R48","startsAt":"S144","unlimited":false}],"usageRoute":null,"credits":null,"resetCredits":{"available":0,"applicable":null,"detailsAt":"NOW","cards":[]},"usageTrend":null}
  ]}""";
  JSONObject out=new JSONObject(json.replace("NOW",now.toString()).replace("R12",at.apply(12)).replace("R48",at.apply(48)).replace("R3",at.apply(3)).replace("R1",at.apply(1))
   .replace("S144",at.apply(-144)).replace("S120",at.apply(-120)).replace("S2",at.apply(-2)).replace("S3",at.apply(-3)).replace("S4",at.apply(-4)));
  // The first Codex account's last hour: a gentle decline, five-minute samples, as the collector reports it.
  org.json.JSONArray points=new org.json.JSONArray();for(int i=0;i<=12;i++)points.put(new JSONObject().put("at",now.minusSeconds((12-i)*300L).toString()).put("remaining",76-i*0.35-(i>8?1.2:0)));
  out.getJSONArray("accounts").getJSONObject(0).put("usageTrend",new JSONObject().put("status","ready").put("metric","quota").put("from",now.minusSeconds(3600).toString()).put("to",now.toString()).put("observedAt",now.toString()).put("balancePoints",points));
  // Elapsed Claude resets for the 重置日历, and an announced Tibo reset counting down on the Codex tiles.
  org.json.JSONArray history=new org.json.JSONArray();for(int i=1;i<=6;i++)history.put(new JSONObject().put("id","five_hour").put("label","5 小时").put("quotaGroup",JSONObject.NULL).put("model",JSONObject.NULL).put("resetsAt",now.minusSeconds(i*5*3600L).toString()));
  out.getJSONArray("accounts").getJSONObject(2).put("resetHistory",history);
  out.put("tiboReset",tiboPost("2111600000000000013",13,"reset-scheduled","官方预计太平洋时间今晚重置",now.minusSeconds(1800),now.plusSeconds(2*3600+1234)).put("state","scheduled"));
  // Four more accounts in the server's slots, so the 看板 and the widgets are checked with as many accounts as the owner has.
  org.json.JSONArray list=out.getJSONArray("accounts"),order=new org.json.JSONArray();
  for(int i=0;i<list.length();i++){JSONObject a=list.getJSONObject(i);order.put(a);switch(a.getString("id")){
   case "codex-2"->order.put(extraAccount("codex-3","OpenAI","codex","ChatGPT Codex","demo-three@example.com",45,5,now));
   case "claude-2"->order.put(extraAccount("claude-3","Anthropic","claude","Claude","demo-claude@example.com",12,2,now));
   case "grok"->{order.put(extraAccount("grok-bot","xAI","grok-bot","Grok Bot","demo-grok@example.com",88,20,now));order.put(extraAccount("cursor","Cursor","cursor","Cursor","demo-cursor@example.com",52,200,now));}
   default->{}}}
  order.put(extraAccount("gemini-web","Google","gemini-web","Gemini 1","demo-gem1@example.com",75,18,now).put("accountNumber",1).put("category","chat").put("renewal",new JSONObject().put("status","active").put("amountMinor",2000).put("currency","USD").put("interval","month").put("nextDate","2026-12-10").put("autoRenew",true)));
  order.put(extraAccount("gemini-web-3","Google","gemini-web","Gemini 2","demo-gem2@example.com",50,24,now).put("accountNumber",2).put("category","chat").put("renewal",new JSONObject().put("status","trial").put("amountMinor",0).put("postTrialAmountMinor",2000).put("currency","USD").put("interval","month").put("nextDate","2026-12-03").put("autoRenew",true)));
  order.put(extraAccount("gemini-web-2","Google","gemini-web","Gemini 3","demo-gem3@example.com",90,30,now).put("accountNumber",3).put("category","chat").put("widgetPriority","hidden").put("unsubscribed",true).put("renewal",new JSONObject().put("status","free").put("amountMinor",0).put("currency","USD").put("autoRenew",false)));
  order.put(extraAccount("antigravity","Antigravity","antigravity","Antigravity 2","demo-agy@example.com",62,14,now).put("accountNumber",2).put("category","coding").put("widgetPriority","pinned").put("renewal",new JSONObject().put("status","active").put("amountMinor",9999).put("currency","USD").put("interval","month").put("nextDate","2026-12-15").put("autoRenew",true).put("channel","App Store")));
  out.put("accounts",order);
  out.getJSONArray("accounts").getJSONObject(0).put("insights",new JSONObject().put("burnPerHour",4.2).put("unit","percentage-points").put("minutesLeft",140).put("runsOutAt",now.plusSeconds(140*60L).toString()).put("beforeReset",true).put("resetsAt",now.plusSeconds(12*3600L).toString()).put("cyclePace",new JSONObject().put("status","ahead")));
  out.getJSONArray("accounts").getJSONObject(0).put("renewal",new JSONObject().put("status","active").put("amountMinor",20000).put("currency","USD").put("interval","month").put("nextDate","2026-12-01").put("autoRenew",true).put("channel","Stripe"));
  return out;
 }
 private static JSONObject extraAccount(String id,String provider,String product,String label,String email,double left,long resetHours,java.time.Instant now)throws Exception{
  return new JSONObject().put("id",id).put("provider",provider).put("product",product).put("label",label).put("profile",new JSONObject().put("email",email)).put("status","connected").put("reason","connected")
   .put("checkedAt",now.toString()).put("lastSuccessAt",now.toString()).put("sourceCollectedAt",now.toString()).put("source","演示采集器")
   .put("windows",new org.json.JSONArray().put(new JSONObject().put("id","weekly").put("label","每周额度").put("quotaGroup","default").put("remainingPercent",left).put("unit","percent").put("resetsAt",now.plusSeconds(resetHours*3600).toString()).put("unlimited",false)));
 }
 private static JSONObject tiboPost(String id,int day,String kind,String title,java.time.Instant at,java.time.Instant deadline)throws Exception{
  return new JSONObject().put("id",id).put("day",day).put("kind",kind).put("title",title).put("publishedAt",at.toString()).put("deadline",deadline==null?JSONObject.NULL:deadline.toString())
   .put("conditional",false).put("excerpt","合成的帖子摘录，只用于界面预览。").put("sourceUrl","https://x.com/thsottiaux/status/"+id);
 }
 /** Synthetic 28 天挑战 on its thirteenth day; post ids are made up and link nowhere real. */
 private static JSONObject tibo()throws Exception{
  java.time.Instant now=java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
  java.time.LocalDate start=java.time.LocalDate.now(java.time.ZoneId.of("America/Los_Angeles")).minusDays(12);
  java.util.function.IntFunction<java.time.Instant> day=d->start.plusDays(d-1).atTime(10,0).atZone(java.time.ZoneId.of("America/Los_Angeles")).toInstant();
  org.json.JSONArray events=new org.json.JSONArray();
  events.put(tiboPost("2111600000000000013",13,"reset-scheduled","官方预计太平洋时间今晚重置",now.minusSeconds(1800),now.plusSeconds(2*3600+1234)));
  events.put(tiboPost("2111600000000000012",13,"update","Tibo 新动态",now.minusSeconds(5400),null));
  events.put(tiboPost("2111600000000000031",3,"cards-completed","官方确认重置卡已发放",day.apply(3).plusSeconds(7200),null));
  events.put(tiboPost("2111600000000000030",3,"cards-announced","宣布发放一张重置卡",day.apply(3),null));
  events.put(tiboPost("2111600000000000021",2,"reset-completed","官方表示额度重置已完成",day.apply(2).plusSeconds(3600),null));
  events.put(tiboPost("2111600000000000020",2,"improvement","Day 2 产品更新",day.apply(2),null));
  org.json.JSONArray summaries=new org.json.JSONArray();
  for(int d=1;d<=12;d++)summaries.put(new JSONObject().put("day",d).put("preview",d==2?"免费审查 · 已重置":d==3?"云端重新发布 · 发卡":"演示进展 "+d).put("updatedAt",day.apply(d).plusSeconds(3600).toString())
   .put("items",new org.json.JSONArray().put(new JSONObject().put("id","21116000000000001"+String.format(java.util.Locale.ROOT,"%02d",d)).put("title",d==2?"Day 2 重置完成":"Day "+d+" 演示更新").put("summary",d==2?"官方原帖确认这次额度重置已完成。":"合成的每日摘要，只用于界面预览。")
    .put("kind",d==2?"reset-completed":"update").put("publishedAt",day.apply(d).toString()).put("sourceUrl","https://x.com/thsottiaux/status/21116000000000001"+String.format(java.util.Locale.ROOT,"%02d",d)))));
  return new JSONObject().put("schemaVersion",1).put("status","connected").put("checkedAt",now.toString()).put("lastSuccessAt",now.toString()).put("intervalSeconds",300)
   .put("sourceNote","每日摘要自动同步 Codex Radar，并核对 Tibo 原帖作者；重置倒计时仅采用官方明确时间。").put("summaryStatus","connected").put("summaryLastSuccessAt",now.toString())
   .put("challenge",new JSONObject().put("startDate",start.toString()).put("days",28).put("timeZone","America/Los_Angeles").put("currentDay",13).put("promiseUrl",JSONObject.NULL))
   .put("upcoming",tiboPost("2111600000000000013",13,"reset-scheduled","官方预计太平洋时间今晚重置",now.minusSeconds(1800),now.plusSeconds(2*3600+1234)).put("state","scheduled"))
   .put("events",events).put("dailySummaries",summaries);
 }
 /**
  * DeepSeek 模型 in the gateway's shape: the two public models as DeepSeek's own documentation example describes them, the
  * site's published prices, one synthetic model the site has not priced and one priced model the official list dropped.
  */
 private static JSONObject deepseek(String time)throws Exception{
  JSONObject body=new JSONObject("""
   {"object":"list","data":[
    {"id":"deepseek-flash","object":"model","owned_by":"deepseek","name":"DeepSeek-V4.1-Flash","context_window":1048576,"max_output_tokens":393216,"input_modalities":["text","image"],"output_modalities":["text"],"effort":{"supported_levels":["low","high","max"],"default_level":"high"},"api_capabilities":{"anthropic_messages":{"system_prompt_update":"in-history"}}},
    {"id":"deepseek-v4-pro","object":"model","owned_by":"deepseek","name":"DeepSeek-V4-Pro","context_window":1048576,"max_output_tokens":393216,"input_modalities":["text"],"output_modalities":["text"],"effort":{"supported_levels":["low","high","max"],"default_level":"high"},"api_capabilities":{"anthropic_messages":{"system_prompt_update":"leading-only"}}},
    {"id":"preview-new-model","object":"model","owned_by":"deepseek","context_window":131072,"preview_field":"合成预览字段"}]}
   """);
  String policy="{\"name\":\"NAME\",\"currency\":\"USD\",\"unit\":\"1M tokens\",\"input\":IN,\"cachedInput\":HIT,\"output\":OUT,\"context\":1000000,\"maxOutput\":393216,\"vision\":VISION,\"thinking\":true,\"efforts\":[\"low\",\"high\",\"max\"],\"enabled\":true,\"verifiedAt\":\"2026-10-15T06:15:00.000Z\",\"expiresAt\":\"2026-10-22T06:15:00.000Z\",\"source\":\"https://api-docs.deepseek.com/quick_start/pricing/\"}";
  org.json.JSONArray models=new org.json.JSONArray()
   .put(new JSONObject().put("id","deepseek-flash").put("listed",true).put("official",body.getJSONArray("data").get(0)).put("site",new JSONObject().put("available",true).put("reason","可用"))
    .put("policy",new JSONObject(policy.replace("NAME","DeepSeek V4.1 Flash").replace("IN","0.3").replace("HIT","0.006").replace("OUT","1.2").replace("VISION","true"))))
   .put(new JSONObject().put("id","deepseek-v4-pro").put("listed",true).put("official",body.getJSONArray("data").get(1)).put("site",new JSONObject().put("available",true).put("reason","可用"))
    .put("policy",new JSONObject(policy.replace("NAME","DeepSeek V4 Pro").replace("IN","1.32").replace("HIT","0.044").replace("OUT","3.96").replace("VISION","false"))))
   .put(new JSONObject().put("id","preview-new-model").put("listed",true).put("official",body.getJSONArray("data").get(2)).put("site",new JSONObject().put("available",false).put("reason","能力与价格待配置")).put("policy",JSONObject.NULL))
   .put(new JSONObject().put("id","preview-retired-model").put("listed",false).put("official",JSONObject.NULL).put("site",new JSONObject().put("available",false).put("reason","官方列表中不存在"))
    .put("policy",new JSONObject(policy.replace("NAME","合成已下线模型").replace("IN","0.5").replace("HIT","0.01").replace("OUT","2").replace("VISION","false"))));
  return new JSONObject().put("schemaVersion",1).put("site","deepseek.robby.wang").put("checkedAt",time).put("models",models)
   .put("response",new JSONObject().put("endpoint","https://api.deepseek.com/models").put("method","GET").put("status",200).put("fetchedAt",time).put("stale",false).put("refreshFailed",false).put("body",body));
 }
 private static final String PRIVATE_ID = "0123456789abcdef0123456789abcdef";
 private static final String PUBLIC_ID = "fedcba9876543210fedcba9876543210";
 private static String clipboardText(String id) {
  return PRIVATE_ID.equals(id) ? "合成的剪贴内容，只用于界面预览。\nhttps://example.com/preview" : "第二条合成的公开演示内容";
 }

 private static JSONObject clipboardRow(String id) throws Exception {
  boolean visible = PUBLIC_ID.equals(id);
  long lifetime = visible ? 3600 : shortClipboard ? 20 : 86400;
  return new JSONObject().put("id", id).put("isPublic", visible)
    .put("createdAt", clipboardStart.minusSeconds(600).toString())
    .put("expiresAt", clipboardStart.plusSeconds(lifetime).toString());
 }

 static JSONObject data(String path)throws Exception{
 String time=java.time.Instant.now().toString();
 if(path.equals("overview"))return new JSONObject("{\"apiVersion\":\"2026-08-01\",\"summary\":{\"servicesOnline\":18,\"servicesKnown\":20,\"servicesTotal\":22,\"infrastructureInstances\":4,\"domainAssets\":12},\"status\":{\"schemaVersion\":2,\"summary\":{},\"sites\":[],\"upstreams\":[]},\"notices\":[{\"title\":\"演示域名即将到期\",\"severity\":\"warning\",\"detail\":\"合成提醒 · 请查看域名资产\"}]} ").put("generatedAt",time).put("status",status(time));
 if(path.equals("travel-ledger/current/projects"))return new JSONObject("{\"schemaVersion\":1,\"projects\":[{\"id\":\"00000000000000000000000000000001\",\"name\":\"界面演示账本\"}]}").put("generatedAt",time);
 if(path.startsWith("travel-ledger/current/snapshot"))return new JSONObject("{\"schemaVersion\":1,\"project\":{\"id\":\"00000000000000000000000000000001\",\"name\":\"界面演示账本\"},\"summary\":{},\"entries\":[],\"people\":[],\"page\":{\"hasMore\":false}}").put("generatedAt",time);
 if(path.equals(AccountCenter.DISPLAY_ZONE))return new JSONObject().put("schemaVersion",1).put("timeZone","browser");
 if(path.equals("account/status"))return new JSONObject("""
  {"schemaVersion":1,"canWrite":true,"displayName":"演示用户","unavailable":[],
   "security":{"totpBound":true,"passkeyBound":true,"twoFactorRequired":true,"settingsUrl":"https://auth.god.robby.wang/settings/two-factor-authentication","passkeys":[
    {"id":"0123456789abcdef","description":"演示手机","createdAt":"2026-10-09T06:59:12Z","lastUsedAt":"2026-10-19T08:00:00Z","aaguid":null,"attachment":"platform","discoverable":true,"backupEligible":true,"backupState":true,"verified":true,"cloneWarning":false},
    {"id":"fedcba9876543210","description":"演示安全密钥","createdAt":"2026-09-01T02:00:00Z","lastUsedAt":null,"aaguid":null,"attachment":"cross-platform","discoverable":true,"backupEligible":false,"backupState":false,"verified":true,"cloneWarning":false}]},
   "social":{"apple":{"available":true,"bound":true,"boundAt":"2026-10-09T07:00:00Z"},"wechat":{"available":true,"bound":false,"boundAt":null}},
   "email":{"bound":true,"masked":"d***@example.com","verifiedAt":"2026-10-10T03:00:00Z","canSend":true,"purpose":"contact","changesRecoveryEmail":false},
   "phone":{"available":false,"bound":false}}
  """).put("checkedAt",time);
 if(path.equals("account/devices")){
  java.time.Instant now=java.time.Instant.now();org.json.JSONArray list=new org.json.JSONArray();
  String[][] rows={{"android","0","5","true"},{"ios","40","120","false"},{"android","300","2000","false"},{"android","4000","9000","false"},{"ios","9000","20000","false"},{"android","20000","40000","false"},{"android","40000","60000","false"},{"ios","60000","90000","false"}};
  for(int i=0;i<rows.length;i++)list.put(new JSONObject().put("id",String.format("%016x",0xa0+i)).put("client",rows[i][0]).put("lastActiveAt",now.minusSeconds(Long.parseLong(rows[i][1])*60).truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString()).put("signedInAt",now.minusSeconds(Long.parseLong(rows[i][2])*60).truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString()).put("current",Boolean.parseBoolean(rows[i][3])));
  return new JSONObject().put("schemaVersion",1).put("checkedAt",time).put("currentFound",true).put("devices",list);
 }
 if(path.equals("tokens/quotas"))return tokens();
 if(path.equals("tokens/tibo"))return tibo();
 if(path.equals("tokens/catalog"))return new JSONObject().put("schemaVersion",1).put("catalogVersion",1).put("generatedAt",time).put("entries",new org.json.JSONArray().put(new JSONObject().put("id","codex-1").put("category","coding")).put(new JSONObject().put("id","antigravity").put("accountNumber",2).put("category","coding").put("widgetPriority","pinned")));
 if(path.startsWith("tokens/devices"))return new JSONObject("""
  {"schemaVersion":1,"generatedAt":"NOW","summary":{"accounts":7,"readyAccounts":4,"onlineDevices":2,"workingAgents":3,"workingSessions":4},
   "byAccount":{
    "codex-1":{"status":"ready","updatedAt":"NOW","summary":{"onlineDevices":1,"workingAgents":2,"workingSessions":3},"truncated":false,"devices":[{"id":"dev-mac","name":"Robby Mac mini (Preview)","platform":"macos","loginStatus":"logged_in","status":"online","observedAt":"NOW","agents":[{"id":"a1","name":"Codex CLI","product":"codex","status":"working","observedAt":"NOW","statusBasis":"活跃终端进程","sessions":2},{"id":"a2","name":"Codex App","product":"codex","status":"idle","observedAt":"NOW","statusBasis":"桌面窗口在线","sessions":1}]}]},
    "antigravity":{"status":"ready","updatedAt":"NOW","summary":{"onlineDevices":1,"workingAgents":1,"workingSessions":1},"truncated":false,"devices":[{"id":"dev-mbp","name":"MacBook Pro","platform":"macos","loginStatus":"logged_in","status":"online","observedAt":"NOW","agents":[{"id":"a3","name":"Antigravity","product":"antigravity","status":"working","observedAt":"NOW","statusBasis":"会话心跳","sessions":1}]}]}
   }}
  """.replace("NOW",time));
 if(path.equals("bootstrap"))return new JSONObject().put("schemaVersion",1).put("generatedAt",time).put("urls",new JSONObject().put("godWeb","https://god.robby.wang/").put("accountWeb","https://account.robby.wang/").put("tokensWeb","https://token.robby.wang/").put("floboWeb","https://flobo.robby.wang/")).put("capabilities",new JSONObject());
 if(path.equals("engineering/v2")||path.equals("engineering"))return new JSONObject("""
  {"schemaVersion":2,"apiVersion":"2026-11-26","generatedAt":"NOW","coverage":{"truncated":false,"returnedItems":2},
   "repositoryIndex":[{"repository":"robbywang25/god","name":"god","description":"God 控制台主仓","state":"active","url":"https://github.com/robbywang25/god"},{"repository":"robbywang25/robby-console-android","name":"robby-console-android","description":"God Android 客户端","state":"active","url":"https://github.com/robbywang25/robby-console-android"}],
   "items":[{"id":"e1","repository":"robbywang25/robby-console-android","sha":"1234567abcdef","timestamp":"NOW","type":"feature","summary":"升级 0.52.0 全量移动端契约","description":"接入 bootstrap、Token 三视图预测、云剪贴板写入与四大新功能。","commitUrl":"https://github.com/robbywang25/robby-console-android/commit/1234567"},
            {"id":"e2","repository":"robbywang25/god","sha":"abcdef1234567","timestamp":"NOW","type":"api","summary":"上线 dispatch 与 sentinel 移动接口","description":"支持调度器暂停恢复与基础设施哨兵告警汇总。","commitUrl":"https://github.com/robbywang25/god/commit/abcdef1"}]}
  """.replace("NOW",time));
 if(path.equals("dispatch/overview"))return new JSONObject("""
  {"schemaVersion":1,"generatedAt":"NOW","status":"ready","partial":false,"webUrl":"https://flobo.robby.wang/",
   "dispatcher":{"online":true,"running":true,"paused":false,"host":"mac-mini-01","version":"1.4.2","mode":"auto","queue":1,"seenAt":"NOW"},
   "summary":{"totalAgents":4,"onlineAgents":3,"workingAgents":2,"activeClaims":1,"blockedClaims":1,"reviewClaims":0,"pendingCommands":0},
   "machines":[{"name":"mac-mini-01","online":true,"seenAt":"NOW"},{"name":"linux-vps","online":true,"seenAt":"NOW"}],
   "agents":[{"id":"ag1","name":"codex-worker","machine":"mac-mini-01","status":"working","model":"gpt-5-codex","effort":"high"}],
   "cards":{"inProgress":[{"memoId":"memo-101","title":"演示：完成 0.52.0 发布验收","state":"running","stale":false,"agentId":"ag1","agentName":"codex-worker","machine":"mac-mini-01","model":"gpt-5-codex","attempt":1,"note":"正在跑 Gradle 校验","ticket":"t-101","canRetryRelease":false,"memoUrl":"https://flobo.robby.wang/memos/101"}],
            "blocked":[{"memoId":"memo-102","title":"演示：阻塞测试卡","state":"blocked","stale":true,"agentId":"ag2","agentName":"claude-worker","machine":"linux-vps","model":"claude-4","attempt":2,"note":"租约超时等待人工释放重试","ticket":"t-102","canRetryRelease":true,"memoUrl":"https://flobo.robby.wang/memos/102"}],
            "recentCompleted":[]}}
  """.replace("NOW",time));
 if(path.equals("infra/sentinel"))return new JSONObject("""
  {"schemaVersion":1,"generatedAt":"NOW","partial":false,
   "alerts":[{"severity":"warning","area":"wechat","id":"wechat-stale","title":"微信归档超过 2 小时未同步","detail":"预览告警样例"}],
   "servers":{"status":"healthy","nearestExpiryDays":28,"monthlyQuote":[{"currency":"CNY","amount":128}],
    "instances":[{"id":"vps-1","name":"Tokyo-Edge","regionLabel":"东京","purpose":"网关反代","state":"running","daysRemaining":28}]},
   "storage":{"status":"healthy","collectorStale":false,"summary":{"totalStores":4,"up":4,"degraded":0,"down":0,"backupUnverified":0},"highlights":[{"label":"OSS 备份","status":"ok"}]},
   "domainsAndCerts":{"status":"healthy","certificates":[{"domain":"god.robby.wang","daysRemaining":62,"status":"ok"}]},
   "modelApis":{"status":"ready","balances":{"kimi":{"currency":"CNY","balance":186.5},"deepseek":{"currency":"CNY","balance":94.2}}},
   "releaseEvidence":{"status":"healthy"},"wechatDigest":{"status":"stale","ageMinutes":145,"stale":true}}
  """.replace("NOW",time));
 if(path.equals("prompts"))return new JSONObject("""
  {"schemaVersion":1,"generatedAt":"NOW","status":"ready","webUrl":"https://prompts.robby.wang/",
   "prompts":[{"id":"srv-1","slug":"android-lint-check","title":"Android Lint 严格检查","body":"请检查 {{module}} 在 Java 17 + minSdk 30 下的 Lint 风险。","tags":["工程","Android"],"agents":["codex"],"pinned":true}]}
  """.replace("NOW",time));
 if(path.equals("umami/overview"))return new JSONObject("{\"apiVersion\":\"2026-07-01\",\"generatedAt\":\"NOW\",\"sourceStatus\":{\"sites\":{\"available\":true,\"stale\":false}},\"totals\":{\"pageviews\":1280,\"visitors\":430,\"visits\":510},\"sites\":[{\"name\":\"robby.wang\",\"pageviews\":920,\"visitors\":310}]}".replace("NOW",time));
 if(path.equals("deepseek/models"))return deepseek(time);
 if(path.equals("market"))return new JSONObject("""
  {"apiVersion":"2026-07-01","sourceStatus":{},"disclaimer":{"text":"完全合成的界面预览数据"},"aiUpstream":[],
   "watchlist":[{"symbol":"BTC","label":"合成币 A","price":82874.36,"currency":"USD","changePct":1.23,"ytdPct":-5.28,"updatedAt":"NOW"},
                {"symbol":"0700.HK","label":"合成港股 B","price":410.4,"currency":"HKD","changePct":-1.77,"ytdPct":12.4,"updatedAt":"NOW"},
                {"symbol":"XAU","label":"合成金价 C","price":640.1,"currency":"CNY/g","ytdPct":-9.11,"updatedAt":"NOW"},
                {"symbol":"USD/CNY","label":"合成汇率 D","price":6.6774,"currency":"CNY","updatedAt":"NOW"}],
   "sectors":[{"symbol":"SH512800","label":"合成板块 银行","price":0.866,"change":-0.011,"changePct":-1.25,"ytdPct":5.22,"updatedAt":"NOW"},
              {"symbol":"SZ159928","label":"合成板块 消费","price":0.664,"change":0,"changePct":0,"ytdPct":-16.27,"updatedAt":"NOW"}],
   "benchmarks":[{"market":"A 股","label":"合成指数 甲","price":3735.37,"change":4.45,"changePct":0.12,"ytdPct":-6.31},
                 {"market":"美股","label":"合成指数 乙","price":7712.57,"change":21.8,"changePct":0.28}]}
  """.replace("NOW",time)).put("generatedAt",time);
 if(path.equals("clipboard"))return new JSONObject().put("apiVersion","2026-07-01").put("generatedAt",time).put("partial",false).put("stale",false).put("sourceStatus",new JSONObject().put("available",true).put("stale",false))
   .put("items",new org.json.JSONArray().put(clipboardRow(PRIVATE_ID)).put(clipboardRow(PUBLIC_ID)));
 if(path.matches("clipboard/[a-f0-9]{32}/reveal")){
  String id=path.split("/")[1];
  if(delayedClipboard && PRIVATE_ID.equals(id))Thread.sleep(5000);
  return new JSONObject().put("apiVersion","2026-07-01").put("item",clipboardRow(id).put("content",clipboardText(id)));
 }
 if(path.equals(AccountCenter.CLIPBOARD_MUTATION_STATE)){
  JSONObject item=clipboardRow(PRIVATE_ID).put("revision",1)
    .put("contentHash",ClipboardActions.sha256Hex(changedClipboard ? "已替换的合成内容" : clipboardText(PRIVATE_ID)));
  return new JSONObject().put("schemaVersion",1).put("generatedAt",time).put("items",new org.json.JSONArray().put(item));
 }
 if(path.equals("wechat/digest"))return WechatDigest.exampleResponse(java.time.Instant.now());
 throw new IllegalStateException("此预览不连接真实服务");
 }
}
