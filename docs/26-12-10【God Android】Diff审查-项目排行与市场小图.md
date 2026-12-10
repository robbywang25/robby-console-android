# 26-12-10【God Android】Diff审查-项目排行与市场小图

- 状态：已完成；5 项审查意见均成立，2 项 P2 与 3 项 P3 均已修复，没有判为误报或延期的项目。
- 范围：仅修改 `iter/gand4-20261210` 工作区；不提交、不推送、不改版本、不发版、不部署、不调用线上接口，不修改排除文件或 MainActivity。外部知识库和任务总览由 conductor 归档。
- P2 #1：先扫描全部项目，执行原有别名白名单与去重，再按总 Token 稳定降序排序，最后取前 12 项。第 13 项高用量和前 12 条包含 null、非法标签、重复别名时均能正确进入排行；保留同分顺序、未知值排后、真实零值与敏感字段隔离。
- P2 #2：兼容 `sourceStatus.projects = false`、`{available:false}`、`{state:"unavailable"}`，均隐藏旧排行；可用对象来源仍正常显示。不将本地兼容测试当作线上接口已使用这些形态的证据。
- P3 #3：对 series、watchlist 与状态名单共用去空白和字符串校验，状态名单只转换一次为集合；`" AAA "` 能匹配 `"AAA"`，不可用标的不绘图，陈旧标的保留曲线并标记过期。
- P3 #4：每个 series/watchlist 输入最多读取前 100 项，合并后最多创建 100 个标的视图；每个标的最多处理前 400 个点位。超过数量时明确提示。状态名单超过 100 项时停止历史绘图并提示「标的状态过多，暂不绘图」，避免截断后遗漏不可用/过期标记。拒绝超过 1200 字符或包含现有 renderer 不允许的控制字符的文本，不把异常 symbol 或 label 传入界面/读屏描述；label 异常时回退到经过校验的 symbol。点位仍按真实时间排序、保留缺口，不补零。
- P3 #5：不可用描述只出现一次「暂不可用」，可保留独立的「已过期」状态；新增独立 warning 标记并接入 `theme.warning`。来源失败但没有 stale 标记时，保留缓存点位和曲线、使用警告色，不捏造 stale 标记。
- 修复前证据：先新增测试、再修改实现。OpenAI 12 项中新增的 4 项失败，覆盖排序前截断、无效行占位、两种对象不可用标记；主 agent 随后独立使用 HEAD 实现再次确认同样 4 项失败。市场 19 项中新增的 5 项失败，覆盖空白匹配、重复文案、标的上限、点位上限和文本校验。已有测试断言未修改或放宽。
- 修复后回归：最终 OpenAI 12 项、市场 21 项，共 33 项离线合成 JVM 测试全部通过；另覆盖状态名单超长时不绘图，以及来源失败的 warning、stale、drawable 和缓存值分别保持正确。
- 完整验证：最终退出码 0，`BUILD SUCCESSFUL in 18s`；138 个任务，24 个执行、114 个 up-to-date。app 462 项 + billing-lab 23 项，共 485 项，失败、错误、跳过均为 0。app debug/release lint 各 14 Warning + 1 Hint；billing-lab 各 2 Warning；均无 Error/Fatal。Debug APK 已生成。第一轮完整验证也通过，后因收紧超长状态名单处理重新验证。
- 最终命令：`env -u ROBBY_ANDROID_SIGNING_DIR JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home ANDROID_HOME=/Users/robby/Library/Android/sdk ANDROID_USER_HOME=/private/tmp/gand4-review-u1ja8xoe/android-home GRADLE_USER_HOME=/private/tmp/gand4-review-u1ja8xoe/gradle-home ./gradlew --offline --no-daemon --no-watch-fs -Dorg.gradle.native=false --max-workers=2 --info -I /private/tmp/gand4-review-u1ja8xoe/debug-signing.gradle -p /private/tmp/gand4-review-u1ja8xoe/source testDebugUnitTest lintDebug lintRelease assembleDebug`。
- 沙箱与一致性：使用本 worktree 的临时源码副本、克隆的离线 Gradle 缓存和临时 Debug keystore，未使用正式签名材料。逐字节 SHA-256 核对 242 个源文件、资源和构建配置，差异为 0；`git diff --check` 通过。
- 进程：两次 wrapper 均正常退出；本轮 single-use Gradle daemon PID 23793、27923 经 PID 探测均已不存在。第一轮 AAPT2 Daemon #0 明确记录 shutdown；最终增量构建没有启动 AAPT2。沙箱禁止全局 ps，未按名称停止任何进程，未触碰其他会话进程。
- 证据目录：`/private/tmp/gand4-review-u1ja8xoe/`，包含 `openai-red.log`、`market-red.log`、`projection-green.log`、`verify-first.log`、`verify.log`、`source-consistency.txt`、`process-check.txt`。APK：`source/app/build/outputs/apk/debug/app-debug.apk`。
- 未实测：真机绘制、字体缩放、TalkBack、实际警告色视觉效果、真实接口与真实账号。warning 分支有 JVM 状态回归，颜色接线通过源码核对与 Android 编译；没有宣称设备验收。
- Conductor：`Fix project ranking truncation and bound market history rendering`；正文建议逐条说明对象来源不可用兼容、状态规范化、数量/文本边界、超长状态名单停止绘图、重复文案和警告色，以及修复前失败证据和 485 项测试。保留当前未提交状态，由 conductor 提交并归档外部任务总览。
