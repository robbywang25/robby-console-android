# 26-12-10【God Android】0.52.1审查与交接

- 范围：只修改 iter/gand-20261210 工作区；不提交、不推送、不签名、不装机、不发版、不请求线上接口。
- 目标：核对 Codex 许可与余额；保证新增 MindBall 迟到片段、重试与清空安全；使用合成文件及本地替身回归。
- 开始：2026-12-10（具体时刻未记录）。
- 初步发现：写入遇到损坏日文件已拒绝覆盖，但页面将读取失败当作空记录；补明确状态。
- 版本：本地 git tag 无 v0.52.1；git log --all 中 2ac4246 与原 d9ac6b3 为同一准备改动；docs/releases 只有 v0.52.0 等已记录版本。app/build.gradle 的 81 / 0.52.1 仅这两条准备提交引入。未修改版本号；未联网刷新 refs，conductor 发布前仍须确认远端占用。
- Codex 结论：a04506c 的生产逻辑在当前基线完整，无需修改。新增 2 项回归覆盖允许、拒绝、未知、过期、真零，以及缺失/非数字余额、未来/损坏/缺失来源时间、两分钟边界与已过重置时间；明确 Points 余额不授予付费许可。
- MindBall 修复：不可读日文件返回只读错误标记，「记录」页、今日卡片、状态行和近期旧日提示保留原文件；旧轮次失败后也受 epoch 保护，不能在清空后覆盖当前状态。通过一个小的请求接口让测试替换外部请求，生产入口仍使用原同步、Key 和 HTTP 实现。
- 新增 6 项处理循环回归：较早和相同结束时间的迟到片段进入整理输入；重复音频只留首次原文；旧日 503 故障恢复后重试；损坏文件保留原字节及音频；转写/整理响应等待期间清空后不复活；清空后迟到错误不改写状态；旧格式已遗漏内容不承诺自动恢复（合并在对应测试中）。既有存储测试继续覆盖未知字段、完成标记、临时写入失败及旧格式兼容。
- 更新记录：在 0.52.1 追加一条心力球白话说明，不修改 versionName/versionCode。保留原准备提交的 2026-12-01 日期，实际发版日期由 conductor 定稿。
- 首轮验证：默认 Gradle 用户缓存锁不可写；复制缓存到临时目录后又遇到默认 Debug keystore 目录不可写；改用独立临时 ANDROID_USER_HOME 后，CI 同组任务完整通过。新增最后一条状态回归后再次运行完整 CI 同组任务：退出码 0，`BUILD SUCCESSFUL in 1m 8s`，186 项任务（10 executed、176 up-to-date）；app 394 项 + billing-lab 23 项，共 417 项测试，失败/错误/跳过均为 0。
- 验证命令：`env -u ROBBY_ANDROID_SIGNING_DIR JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home ANDROID_HOME=/Users/robby/Library/Android/sdk ANDROID_USER_HOME=/private/tmp/gand-android-home GRADLE_USER_HOME=/private/tmp/gand-gradle-home ./gradlew --offline --no-daemon testDebugUnitTest lintDebug lintRelease assembleDebug assembleRelease`。
- 构建边界：全离线依赖和合成数据；已有协议测试仅用 127.0.0.1 回环替身。Release 为 `app-release-unsigned.apk`；Debug 使用临时测试 keystore，没有读取正式签名材料。
- 未实测：设备录音、ColorOS 后台、Android 实际页面排版、断电/系统回收、真实服务/真实账号、长录音与旧数据恢复。未安装、签名正式包、提交、推送、发版或部署。
- Conductor 建议：提交标题用 `Preserve MindBall read failures and cover Android retry safety`；正文分别列出 Codex 五态、损坏文件提示、清空后隔离、本地替身和 CI 结果。发布前刷新远端版本占用并确定说明日期；本地未发现独立撞号，若外部占用了 0.52.1 / 81，候选建议为 0.52.2 / 82，但必须先由 conductor 查全并决定。

- 最终 lint：app debug: {'Error': 0, 'Fatal': 0, 'Warning': 14, 'Hint': 1}；app release: {'Error': 0, 'Fatal': 0, 'Warning': 14, 'Hint': 1}；billing-lab debug: {'Error': 0, 'Fatal': 0, 'Warning': 2, 'Hint': 0}；billing-lab release: {'Error': 0, 'Fatal': 0, 'Warning': 2, 'Hint': 0}。仍有 SDK XML/metrics 目录不可写/Gradle 弃用提示，不影响结果。`git diff --check` 通过。
- 状态：已完成本次工作区审查与修复；提交、版本定稿和发布由 conductor 负责。
