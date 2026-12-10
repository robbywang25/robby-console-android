# 26-12-10【God Android】项目排行与市场小图

- 状态：已完成；仅修改 iter/gand4-20261210 工作区，不提交、不推送、不联网读取业务接口、不改版本号。
- 目标：补齐 OpenAI 项目用量排行与市场近 7 日小图，配合成数据 JVM 回归。
- 决策：项目只接受服务端「项目 N」别名，按输入与输出 Token 合计降序排列；缺失值显示「暂无」，保留真实零值。
- 决策：市场各标的按首个有效价格归一化，缺失点不补零，陈旧、不可用单独提示；用原生 Canvas 并提供无障碍描述。
- 分工：主 agent 维护接线、绘制、OpenAI 投影和总交接；子 agent 仅维护 MarketHistoryProjection 及其测试，不再派生。
- 验证计划：离线运行 testDebugUnitTest、lintDebug、lintRelease、assembleDebug；为缓存与调试签名使用临时目录，检查本轮启动的构建进程退出。
- 边界：不修改任务排除文件；iOS 和 Web worktree 只读参考；不触碰其他 worktree 与库外笔记。ReleaseNotes 已有六条，优先保持原有条数和长度限制。
- 待验收：源码与 JVM、lint、APK 构建；实际设备绘制、TalkBack 和真实服务数据不在本轮实测范围。

- 实现：新增纯 Java OpenAIUsageProjection，保留服务端别名并按输入 + 输出 Token 降序排列，缺任一 Token 字段时合计为「暂无」并排到已知值之后；相同值保持服务端顺序。只允许「项目 N」标签，不读取或保留原始项目 ID、API Key 或请求标识；非法标签与重复别名不进入排行。缺失值不补零，真实零值保留。
- 实现：新增 MarketHistoryProjection，按时间排序后以各标的首个正且有限的价格为基准，输出百分比变化；坏值为 NaN 缺点，已关注但无历史的标的仍显示「暂无」。陈旧、不可用、数据不足和部分缺失均有独立文字；不可用标的不绘图，来源失败但有有效缓存时保留曲线并标明来源不可用。
- 绘制：新增原生 Canvas MiniSparkline，允许下跌和真实持平，缺点处断线；视图读屏描述含标的、近七日涨跌和数据状态。FeatureRenderer 只接入两个投影；MainActivity 和所有排除文件均未修改。
- 更新说明：保持 0.52.1 / 81，合并补充到既有第四条；仍为六条，新说明 46 字，通过 ReleaseNotesTest。
- 回归：OpenAI 新增 7 项、市场新增 14 项合成数据 JVM 测试；覆盖别名防泄露、空组、缺字段、真实零值、排序与同值、多个标的、缺基准、时间乱序、缺点、陈旧、不可用、非有限值与归一化溢出。
- 最终验证：退出码 0，BUILD SUCCESSFUL in 30s，138 个任务全部执行；app 450 + billing-lab 23 = 473 项测试，失败 / 错误 / 跳过均为 0。app debug / release lint 各 14 Warning + 1 Hint；billing-lab 各 2 Warning；均无 Error / Fatal。git diff --check 通过。
- 命令：`env -u ROBBY_ANDROID_SIGNING_DIR JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home ANDROID_HOME=/Users/robby/Library/Android/sdk ANDROID_USER_HOME=/private/tmp/gand4-verify-51xrg9am/android-home GRADLE_USER_HOME=/private/tmp/gand4-verify-51xrg9am/gradle-home ./gradlew --offline --no-daemon --no-watch-fs -Dorg.gradle.native=false --max-workers=2 --info -I /private/tmp/gand4-verify-51xrg9am/debug-signing.gradle -p /private/tmp/gand4-verify-51xrg9am/source testDebugUnitTest lintDebug lintRelease assembleDebug`。
- 沙箱处理：临时源码副本、克隆的离线缓存和临时 Debug keystore；未使用正式签名材料，未访问线上接口。242 个源码、资源和构建配置文件 SHA-256 与当前 worktree 全部一致。日志 `/private/tmp/gand4-verify-51xrg9am/verify.log`；APK `/private/tmp/gand4-verify-51xrg9am/source/app/build/outputs/apk/debug/app-debug.apk`。
- 进程：wrapper 正常退出；本轮 single-use daemon PID 98602 经 PID 探测确认不存在，日志记录 JVM 退出；AAPT2 Daemon #0 记录 shutdown。沙箱禁止全局 ps，本轮未按名称停止进程，也未触碰其他会话进程。
- 未实测：真机绘制、字体缩放、TalkBack、真实服务与真实账号；本轮只有离线合成 JVM、lint 与 APK 构建证据。
- Conductor 建议提交信息：`Add sanitized OpenAI project rankings and seven-day market sparklines`；正文说明缺失值不补零、按首个有效价格归一化、状态与读屏描述，以及 473 项测试和完整 lint / Debug 构建结果；请归档外部任务总览，提交与后续验收由 conductor 负责。
