# 26-12-10【God Android】第十轮行情通知与设备明细

- [已完成]【第十轮】仅核实并修复侦察报告第 3、4 项，回归测试先失败后通过，完整验证通过；开始时刻：2026-12-10 17:51:37 CST；完成时刻：2026-12-10 17:55:57 CST；总耗时：0小时4分20秒。
- 约束：仅当前 worktree，分支 `iter/gand10-20261210`；不提交、推送、联网访问线上接口、修改版本或 ReleaseNotes；排除文件不动。根目录 README 已读，未找到 AGENTS.md / CLAUDE.md。
- 第 3 项核实属实：`Notices.market` 缺少 `history.series` 时返回空列表，`NoticeCenter.check` 随即保存 `marketReadAt` 且清除错误。现有 `MarketNoticeTest` 甚至把缺失对象视为静默结果；合法 `series: []` 则用于清理旧状态。计划分别覆盖非法形状、合法空数组和实际检查循环中的错误/节流保存行为。
- 第 4 项核实属实：UI 回调调用 `render` 后在主线程 `parse`，每账号最多 100 设备、每设备 50 Agent，但没有整页预算。子 agent 仅负责设备投影、Activity 和对应测试，不再派生；主 agent 负责通知与总记录。
- 合同边界：不调用服务端确认无关注标的时是否省略 history；依照现有本地合同要求 `history.series` 为数组，允许空数组。设备概览保留接口完整 summary，明细被省略时必须明确数量。
- 验证计划：先补测试并确认修复前失败，再运行目标测试及用户指定完整 Gradle 命令；检查自身启动进程是否退出。外部笔记、Git 提交及设备验收由 conductor 后续处理。

## 交接结果

- 第 3 项：启用行情通知后，缺失、null 或类型错误的 `history` / `series` 抛出专用格式异常；检查循环保存「行情数据读取失败」，不更新 `marketReadAt`，下一轮继续尝试。合法空数组仍成功读取并启动 10 分钟节流、清理旧状态。首次失败不置 `primed`。新增 package-private `Reader` 接口及重载，让测试通过合成读取与内存偏好直接运行生产检查循环；原 MobileApi 入口仅转发方法引用。
- 第 3 项修复前：只加行为不变的 Reader 接缝及测试，运行 `MarketNoticeTest` 得到 10 项测试、2 项失败；非法形状未抛异常，且在 overview 成功时 `lastError` 仍为 null。记录：`/private/tmp/gand10-market-red.log`、`/private/tmp/gand10-market-red.xml`。
- 第 4 项：新增纯 JVM `TokenDeviceProjection`，在 worker 解析并投影；整页最多 100 台设备、300 条 Agent 明细。预算先按所选账号过滤再分配；保留完整总览及每账号 summary，按本次响应有效对象精确统计省略数（含被省略设备中的 Agent），显示「本页省略…，概览计数仍包含全部数据」。服务端原 `truncated` 提示另行保留，不推算服务端未返回数量。Activity 只渲染投影模型，丢弃所选账号已变化的回调。
- 第 4 项修复前：新回归调用原 Activity.parse，编译成功后出现运行期 AssertionError；2 个账号、200 台设备、10,000 个 Agent 仍保留全部 Agent，期望仅 300。记录：`/private/tmp/gand10-token-red.log`。新增 8 项投影测试；现有 NewFeaturesContractTest 仅迁移一行模型类型及调用。
- 最终验证：主 App 542 项测试、billing-lab 23 项测试，失败/错误/跳过均为 0；MarketNoticeTest 10 项、TokenDeviceProjectionTest 8 项均通过。Debug / Release lint 均无错误，主 App 各有 15 条 warning、1 条 hint，billing-lab 各有 3 条 warning；本次修改的生产文件没有 lint issue。Debug APK 已生成。
- 环境恢复：默认 Gradle 缓存锁不可写，使用复制到临时目录的缓存；完整验证第一轮因 `~/.android` 不可写而在 `validateSigningDebug` 失败，追加临时 `ANDROID_USER_HOME` 后同组任务成功。未改构建配置或正式签名设置。初轮及最终日志分别为 `/private/tmp/gand10-verify-first.log` 和 `/private/tmp/gand10-verify.log`。

```sh
JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home ANDROID_HOME=$HOME/Library/Android/sdk ANDROID_USER_HOME=/private/tmp/robby-console-gand10-android GRADLE_USER_HOME=/private/tmp/robby-console-gand10-gradle ./gradlew --no-daemon testDebugUnitTest lintDebug lintRelease assembleDebug
```

- 最终命令退出码 0：`BUILD SUCCESSFUL in 15s`，`138 actionable tasks: 38 executed, 100 up-to-date`。`git diff --check` 通过；版本、ReleaseNotes、排除文件均未变更。
- 进程检查：沙箱禁止 `ps`，改用 JDK `jps -l`；最终仅显示检查命令自身 `jdk.jcmd/sun.tools.jps.Jps`，无 Gradle daemon / wrapper / test worker 遗留。所有启动的命令会话均已退出，未杀进程。
- 未实测：无真实 API、登录、服务端无关注标的合同确认、模拟器或真机交互、帧率或内存性能验收。只证明合成数据下投影数量边界及完整自动化验证通过。
- Conductor 建议提交信息：`Reject malformed market notice reads without advancing throttling`；`Bound Token device details and project responses off the main thread`。保留未提交工作区，按需要拆为两项提交并归档外部任务总览。
