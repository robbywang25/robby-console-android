# 26-12-10【God Android】0.52.1代码审查

- [已完成]【跨模型审查】四项问题均成立，已修复并补回归；完成日期：2026-12-10；前期阅读开始时刻未记录，总耗时待补录。
- 范围：只修改 iter/gand-20261210 工作区；不提交、推送、改版本、发版、部署或调用线上接口。遵照本次限制，不写 worktree 外的知识库或任务总览。
- 已确认：转写在检查日文件前请求服务且 StorageError 会停止队列；整理保存 StorageError 会停止历史日期重试；Codex 两处状态判定不一致；记录日期入口限制 14 个且全局存储错误没有日期。
- 实施：MindBall 请求前严格读写预检，按日期隔离存储失败；旧日错误标明日期并允许选择全部保留日期。Codex 状态统一使用来源采集时间判断。
- P2 #1：转写前严格读取目标日文件，再用真实 `.json.tmp` 路径写入、sync 和同目录重命名预检，不改写原日文件。按日期记录本轮存储失败，同日剩余录音跳过，其他日继续；后续成功不会清掉坏日错误。覆盖坏日两段录音与正常日混排、连续两轮不重复上传、可读但临时路径不可写、修复存储后恢复、请求中途损坏与原字节保留。
- P2 #2：整理前增加同样的读写预检；`saveSummary` 的 StorageError 只阻止该日期，历史正常日继续。覆盖请求前不可写、请求等待时临时路径变成目录或 JSON 损坏、下一轮不重复请求坏日、历史日完成和修复后恢复。保留网络/账号/余额等共同故障停止请求的原策略；另补 HTTP 401/402 回归。
- P3 #3：将 Codex `sourceCollectedAt` 新鲜度检查移到 `effectiveStatus`，看板与详情共用。覆盖来源缺失、null、空值、非法类型/格式、过期/过远未来、两分钟/未来一分钟边界、历史 Points/重置卡/pace、认证错误及非 Codex 兼容性。补齐 NoticesTest、TokenForecastTest 的“当前读数”fixture 来源时间，不降低原断言。
- P3 #4：全局本机错误列出失败日期；记录页取消最近 14 个日期限制，包含全部保留日和今天，选中坏日也显示日期。用近 30 天合成日文件、其中第 20 天前损坏的场景验证日期错误、正常日整理及可选择旧日。
- 预检副本：正常路径及时删除；中断后留下的日期命名 `.probe` 副本在下一轮 purge 中清理，不将副本当成记录，也不改变原有留存期限。补清理回归。
- 反证验证：使用 HEAD 的 MindBall.java 与新增处理循环测试编译运行，13 项中出现 7 处预期失败；当前源码 14 项全部通过。Codex 测试同样换回 HEAD 实现，20 项中仅新增的一项失败；修复后 20 项通过。不是仅检查实现文本的测试。
- 首轮完整验证：app 402 项中 2 项失败，均为上述 Codex 新鲜 fixture 缺少来源时间；已补字段。第二轮原目录 Gradle 停在编译前，切换为独立临时源码副本、缓存，关闭文件监听与 native services 后执行完整任务；未联网或修改仓库构建配置。挂住的原 Gradle 客户端及 stop 客户端已通过工具中断，退出码均为 130；未能在沙箱内确认原 daemon PID 2762 已退出，若该临时缓存仍有锁，由 conductor 检查并按 PID 清理。
- 最终完整验证：退出码 0，`BUILD SUCCESSFUL in 25s`，138 项任务全部执行。app 403 项 + billing-lab 23 项，共 426 项，失败/错误/跳过均为 0。两模块 debug/release lint 均无 Error/Fatal；app 每种 variant 14 Warning + 1 Hint，billing-lab 每种 variant 2 Warning。Debug APK 已生成；未使用正式签名材料。
- 源码一致性：逐字节哈希核对临时副本与本 worktree 的 230 个源文件、资源及构建配置，差异为 0；`git diff --check` 通过。临时构建产物与日志保留在 `/private/tmp/gand-crossmodel-verify` 和 `/private/tmp/gand-crossmodel-verify.log`。
- 最终命令：`env -u ROBBY_ANDROID_SIGNING_DIR JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home ANDROID_HOME=/Users/robby/Library/Android/sdk ANDROID_USER_HOME=/private/tmp/gand-android-home GRADLE_USER_HOME=/private/tmp/gand-crossmodel-gradle ./gradlew --offline --no-daemon --no-watch-fs -Dorg.gradle.native=false --max-workers=2 -p /private/tmp/gand-crossmodel-verify testDebugUnitTest lintDebug lintRelease assembleDebug`。
- 剩余边界：预检之后存储仍可能改变，不能保证请求与提交之间绝不发生新故障；提交失败保留原文件及待转写录音，下一轮再次预检。坏日不自动修复；原有失败音频约 48 小时及日文件 30 天留存策略未改。
- 未实测：真机录音、实际页面布局、ColorOS 后台、断电、真实账号或模型请求。
- Conductor 建议提交：`Isolate MindBall storage failures by date and unify Codex freshness`；正文说明请求前预检与中断副本清理、正常日期继续处理、全部保留日期可定位、Codex 统一来源时间、426 项离线测试与无错误 lint。按当前要求未提交、推送、改版本或发布。
