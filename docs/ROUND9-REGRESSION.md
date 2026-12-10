# 26-12-10【Android】第九轮状态与 UU 回归

- [已完成] 仅核实并修复报告第 1、2 项；两项均先验证回归测试失败，再修复并通过完整验证。
- 当前 worktree：`robby-console-android-gand9-20261210`；分支：`iter/gand9-20261210`。
- 根目录已读取 README；未发现仓库内 AGENTS.md / CLAUDE.md，遵守会话提供的约定。
- 不改版本号、ReleaseNotes 或排除文件，不提交、不推送、不调用线上接口，不改其他 worktree。
- 第 1 项已核实：`GodWidgets` 的 STATUS 绘制直接使用 `optInt`，非空但缺字段的本地快照会显示 0 与「全部正常」。上游 `WidgetSnapshot.status` 已严格校验新响应，但绘制层未校验已保存快照；本次只补绘制层保护。
- 第 2 项已核实：`parseDevices` 吞掉异常且丢弃无效行；绑定回调基于空列表合并保存，重命名和解绑也可能覆盖损坏数据。
- 状态组件的 `issues` 包含上游异常，可能大于站点 `total`，不可用 `issues <= total` 校验。

## 修复与回归证据

1. 状态组件：抽出实际绘制使用的纯 JVM 投影 `StatusWidgetState`。先保留原有 `optInt` 行为运行 6 个测试，缺失字段、无效字段和矛盾比例 3 个用例失败（`BUILD FAILED in 4s`）；修复后 6 个测试全部通过（`BUILD SUCCESSFUL in 5s`）。缺失、null、非数值、负数、小数和溢出值显示未知；在线数大于总数时两者未知、不显示比例条。其余有效计数和真实 0 保留；缺少统计时不显示绿色健康状态，已知异常仍显示。无本地快照时保留原打开提示。
2. UU 远程：无偏好与合法 `[]` 表示空列表，损坏数据返回明确的不可读结果；页面提示原记录保留并禁用绑定。绑定启动、回调重新读取、旧页面的重命名/解绑与远控结果更新都拒绝覆盖损坏列表。提取原回调保存路径用于 JVM 测试，修复前 14 个测试中 3 个失败（`BUILD FAILED in 14s`）；修复后 14 个测试通过（`BUILD SUCCESSFUL in 7s`）。内存偏好测试确认原文逐字节保留、设备字段写入次数为 0、回调 nonce 仍消费一次，合法空列表仍能正常绑定保存。

运行定向测试：`JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home ANDROID_HOME=$HOME/Library/Android/sdk GRADLE_USER_HOME=/private/tmp/gand9-20261210-gradle ./gradlew --offline --no-daemon :app:testDebugUnitTest --tests wang.robby.console.android.StatusWidgetStateTest`（UU 用 `wang.robby.console.android.UURemoteTest`）。

## 完整验证

```sh
JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
ANDROID_HOME=$HOME/Library/Android/sdk \
ANDROID_USER_HOME=/private/tmp/gand9-20261210-android \
GRADLE_USER_HOME=/private/tmp/gand9-20261210-gradle \
./gradlew --no-daemon testDebugUnitTest lintDebug lintRelease assembleDebug
```

- 最终结果：退出码 0，`BUILD SUCCESSFUL in 19s`，`138 actionable tasks: 56 executed, 82 up-to-date`。
- `app`：71 个测试类，531 个测试，失败/错误/跳过均为 0；包括本次状态组件 6 个和 UU 远程 14 个测试。
- `billing-lab`：2 个测试类，23 个测试，失败/错误/跳过均为 0（根级命令包含该模块，未修改其源码）。
- app 的 Debug/Release lint 均为 0 个错误、15 个警告；本次修改的生产文件没有 lint 警告。
- 已生成 `app/build/outputs/apk/debug/app-debug.apk`（1,317,581 字节）；未安装或发布。
- `git diff --check` 通过；仅修改本记录及两项相关源码和测试，未修改版本号、ReleaseNotes 或排除文件。
- 进程检查：所有执行会话已结束；隔离 Gradle 目录中 6 个 daemon 日志对应的 PID（33898、36389、37926、39857、41436、42779）经 `kill(pid, 0)` 均返回 ESRCH，确认已退出；`jps -lv` 仅显示检查命令自身。未执行按名称终止进程。

环境限制与恢复：默认 `~/.gradle` 锁文件写入受沙箱限制；从现有缓存复制到独立 `/private/tmp/gand9-20261210-gradle` 后可正常运行。首次完整验证在 Debug 签名创建阶段失败，原因是 `~/.android` 不可写；增加隔离 `ANDROID_USER_HOME` 后，原任务集合全部通过，没有修改全局缓存或源码签名配置。日志仍有 Android metrics、SDK XML 版本和 FSEvents 的环境警告，不影响最终成功结果。最终完整日志位于 `/private/tmp/gand9-full-verify-isolated.log`，状态组件修复前后日志位于 `/private/tmp/gand9-widget-red.log`、`/private/tmp/gand9-widget-green.log`。

## 验收边界与建议提交信息

- 使用合成 JSON 和内存偏好，不需要登录、UU 设备或线上接口；未实测 Android 桌面组件和 UU 页面的真机布局。
- Conductor 建议提交信息（每项一条）：
  - `Show unknown status widget counts without hiding real zeros`
  - `Preserve unreadable UU device records and block binding until recovery`
- 不改版本号和 ReleaseNotes；不提交、不推送，交由 conductor 集成。
