# Amarok-Hider 二次开发笔记

> 基线：`main` @ `1d5128a`（v1.1.0-alpha2，versionCode 301），2026-12-16 整理。
> 原仓库自带的开发文档（`AGENTS.md`、`docs/overview.md`、`docs/xhide.md`、`docs/quick-hide.md`）已在 2026-12-13 的 `8957e77` / `1b54599` 中被作者移走，本文按当前代码重新梳理，可从 git 历史里对照旧文档。

---

## 1. 项目定位与边界

- 轻量隐私工具：**只做隐藏，不做加密**。文件靠改名/改写文件头/`.nomedia`/chmod，应用靠 `pm disable/hide`、Shizuku、Dhizuku 或 XHide（Xposed 过滤 PackageManager 查询）。
- 三个 Gradle 模块：`:app`（主应用）、`:xhide`（独立 APK 的 libxposed 模块），以及 `shared/xhide`（两端共用的 AIDL 和常量）。
- 规模：Kotlin 代码约 1.3 万行；`ui/DashboardScreen.kt`（695 行）最大，其次是 `settings/sections/ShellCommandsDialog.kt`、`WorkmodeSection.kt`、`AppPickerScreen.kt`。

## 2. 技术栈与构建

| 项 | 值 |
|---|---|
| 语言 / 构建 | Kotlin 2.2.10、AGP 9.1.1、Gradle 9.5.1（wrapper）、KSP 2.2.10-2.0.2、**JDK 21+**（`sourceCompatibility`/`jvmTarget` 均为 21；实测 JDK 25 可用） |
| SDK | compileSdk 37、targetSdk 36、minSdk 26 |
| UI | Jetpack Compose（BOM 2026.06.00）、Material3、navigation-compose、material-icons-extended；少量 View/Fragment（BottomSheet 登录框、EasyWindow 悬浮球、RemoteViews 小部件） |
| 架构 | 手写 DI（Hilt 2.59.2，`@Singleton` Repository + `EntryPointAccessors`）、DataStore Preferences、StateFlow + ViewModel、WorkManager、OkHttp、Coroutines |
| 关键三方库 | libsu 6.0（Root）、Shizuku 13.1.5、Dhizuku-API 2.5.4、XXPermissions 20.0、EasyWindow 10.62（悬浮球）、konfetti-compose（彩带）、kizitonwose Calendar Compose 2.10.1（日历）、Apache `maven-artifact`（版本比较）、libxposed api/service 102（仅 :xhide）、AppCenter（仅 appcenter 与 playstore 渠道） |
| 格式化 | Spotless + ktfmt 0.58（Google 风格）；`lefthook.yml` 在 pre-commit 执行 `./gradlew spotlessApply -PspotlessRatchetFrom=HEAD` |
| 语言/多语言 | `dev.rikka.tools.autoresconfig` 根据 `values-*` 生成 `deltazero.amarok.utils.LangList`；共 38 个 `strings.xml`（约 352 条字符串） |
| 代码风格 | 2 空格缩进；`if`/`when` 分支多用 `return@xxx` 单行体；无注释横幅（见 `.claude/skills/handoff`） |

### 2.1 版本号与包名（二开必改点）

`app/build.gradle`：

```groovy
def amarokVersionName = "1.1.0-alpha2"
def amarokVersionCode = 301
```

- **包名随版本名自动切换**：`versionName` 含 `-alpha` 时为 `deltazero.amarok.alpha`，否则为 `deltazero.amarok`。再叠加渠道后缀：`appcenter` 无后缀、`playstore` 加 `.app`、`foss` 加 `.foss`。即 alpha + foss = `deltazero.amarok.alpha.foss`。
- 二开如果要和原版**并存安装**，必须改 `applicationId`（或至少改 `namespace` 之外的 applicationId 派生逻辑），否则签名不同会覆盖安装失败；同时要改 `LauncherIconController` 里写死的 `deltazero.amarok.launcher.*` 组件名、`AppInfoUtil` 里过滤自身应用的 `deltazero.amarok` 前缀、`XHideContract.MODULE_PACKAGE` 等。
- `debug` 版本的 `versionName` 会追加 `+<git 短 hash>`（依赖 `git rev-parse`，没有 git 的源码包会构建失败）。
- `GITHUB_CHECK_UPDATE_URL` 指向上游仓库 releases；二开应改掉或关掉更新检查（`UpdateUtil`、`MainActivity` 启动时的 `checkAndNotify`）。
- 签名：只有 gradle 属性里存在 `RELEASE_STORE_FILE`（及密码、alias）时才配置 release 签名；CI 通过 `-Pandroid.injected.signing.*` 注入。
- 输出 APK：调试包 `app/build/outputs/apk/foss/debug/Amarok-v<version>+<hash>-foss.apk`；release 为 `Amarok-v<version>-<flavor>.apk`（appcenter 无后缀）。
- 两个 buildType 都开了 `minifyEnabled true` + `shrinkResources true`（R8），`proguard-rules.pro` 基本为空；调反射/Shizuku 时注意查看 `app/build/outputs/mapping/*/mapping.txt`。
- `:xhide` 是独立应用（`deltazero.amarok.xhide`，minSdk 26，compileSdk 37），release 不开混淆。

### 2.2 渠道差异

| 渠道 | applicationId 后缀 | 差异源码 |
|---|---|---|
| `foss` | `.foss` | `utils/AppCenterUtil.kt` 全部空实现（推荐调试/二开用这个） |
| `playstore` | `.app` | 仅接入 AppCenter Crashes |
| `appcenter` | 无 | Analytics + Crashes + Distribute（应用内更新），`build.gradle` 里只给 appcenter/playstore 引入 AppCenter 依赖 |

### 2.3 常用命令

```bash
./gradlew :app:assembleFossDebug :xhide:assembleDebug     # 与 CI 一致
./gradlew :app:testFossDebugUnitTest                       # 单测（JUnit4 + Robolectric 4.16，sdk=35）
./gradlew spotlessApply                                   # 格式化
./gradlew :app:assembleFossRelease                        # 需要 RELEASE_STORE_FILE 等属性才签名
```

- 不要跑 `./gradlew build`：会执行 lint，大量“缺少翻译”告警（原 AGENTS.md 的建议）。
- 本机环境状态（2026-12-16 实测）：PATH 上的 `java` 是 **JDK 17**，不满足要求（Kotlin jvmTarget=21 需要 **JDK 21+**）。临时把 `JAVA_HOME` 指到 `D:/Dev/vscode-ext/oracle.sql-developer-26.3.1-win32-x64/dbtools/jdk`（Oracle JDK 25，带 javac）可正常构建：`:app:assembleFossDebug :xhide:assembleDebug` 与 `:app:testFossDebugUnitTest`（12 个测试类、51 个用例）全部通过；Gradle 9.5.1 已下载到 `D:/Dev/gradle`，依赖也已缓存。Android SDK 在 `D:/Dev/Android/Sdk`（已安装 android-37.0 与 build-tools 37.0.0）。建议 `mise`/scoop 装一个 Temurin 21 并设为全局 `JAVA_HOME`，避免每次都临时指定。
- 首次跑单测耗时较长（约 15 分钟）：Robolectric 会从 Maven 下载 `android-all-instrumented`（API 35，约 180MB），下载完成后缓存，第二次全量重跑约 1 分钟。
- 全局 `GRADLE_USER_HOME=D:/Dev/gradle`，其中 `gradle.properties` 配置了本地代理 `127.0.0.1:7897`。
- 模拟器：AVD `Pixel_9_Pro`（API 36 x86_64，WHPX 可用）、`ijm_arm64`（API 33 arm64）。真机：小米 15（`houji` / 23127PN0CC，Android 16，HyperOS 3，arm64），通过 `E:\Programs\scrcpy-win64-v5.1\scrcpy.exe` 投屏（自带 adb 37）。该机已装官方稳定版 `deltazero.amarok` 0.10.1；foss debug 包为 `deltazero.amarok.alpha.foss`，可并存安装。Windows 下用 Git Bash 调 adb 时注意路径转换：`MSYS_NO_PATHCONV=1 adb pull /sdcard/x.png ...` 或 `adb shell "cmd"` 里用设备端路径。
- 小米「应用双开」是 system 级分身：在 HyperOS 里对应 `UserInfo{999:XSpace}`，`dumpsys user` 显示 `Type: android.os.usertype.profile.CLONE, parentId=0`（Android 多用户机制的 clone profile）。分身应用装在 user 999（如微信 `com.tencent.mm uid:99910291`，与 user 0 的 `uid:10291` 对应），`pm list packages` 默认只列当前用户 0 的包，所以 Amarok 的应用选择器看不到分身图标，`pm disable/hide <pkg>` 也只作用于当前用户 0。隐藏分身需按用户操作：`pm disable-user --user 999 <pkg>` / `pm hide --user 999 <pkg>`（恢复用 `pm enable --user 999 <pkg>` / `pm unhide --user 999 <pkg>`），或 `pm uninstall --user 999 <pkg>` 移除分身（保留 user 0 主应用）。
  - 方案（想做的）：**不单独做分身隐藏，而是让 Amarok 把 clone profile 里的应用当成普通应用一起列举/隐藏**。真机实测（2026-12-16）：`pm disable-user --user 999 <pkg>` / `pm enable --user 999 <pkg>` 在 shell（uid 2000，无 root）下可用；`pm hide` 需要 MANAGE_USERS 类权限（shell 也不行，需 root/Shizuku）。`enabled` 码：0=default、1=enabled、3=disabled-user；隐藏后 `stopped=true`，数据保留。
  - 用户枚举：`UserManager.getUserProfiles()` 在主用户下即可拿到 `profile.CLONE` 类型的 clone profile；clone 的 `parentId` 是主用户（999 的 parentId=0，不是 10）。
  - 枚举包：`getInstalledApplications`/`getInstalledPackages` 在 clone 用户下返回该用户可见的包（实测 user 999 共 20 个，其中带 LAUNCHER 的只有被双开的应用，如 com.tencent.mm、com.huohua.android）；主用户侧看 clone 的包 `launchable` 为 false，选择器只列 `launchable=true` 的即可天然只显示真正开了双开的应用。system 级包（android、com.miui.securitycore 等）也在 clone 用户里，要排除。
  - 隐藏模型：`managedApps`/`hiddenApps` 的 key 从 `pkgName` 扩成 `"uid:pkgName"`（如 `999:com.tencent.mm`），旧数据无前缀视为 user 0；`AppHider.process` 从 key 解析 userId。
  - 策略改动：`RootAppHider` 用 `pm disable-user --user <uid>` / `pm enable --user <uid>`；`ShizukuAppHider` 的反射 `setApplicationEnabledSetting` 已有 userId 参数，把写死的 `Os.getuid()/100000` 换成 key 里的 userId 即可（`setApplicationHiddenSettingAsUser` 同理）；`Dhizuku` 的 `setApplicationHidden` 是否支持跨 profile 需实测，不可用则 clone 项降级为仅 disable。
  - 取消双开会把 clone 用户里的包卸载掉，key 失效后 `resolveManagedApps` 返回 null 会从列表消失；重新开双开需重新勾选。
  - `AppPicker`/`AppsScreen`/`MainViewModel` 用 `AppInfo.packageName()` 做 Lazy list key、图标加载与 label fallback；在 `AppInfoUtil.AppInfo` 加 `userId` 字段（默认 0），在 `PackageAppIcon`/`loadAppPreview` 里按 userId 取图标和标签即可。
- 仓库自带的 `.claude/`（skills：`pplan`/`iimpl`/`handoff`/`release`，agent `mobile-e2e-tester`）和 `.mcp.json`（mobile-mcp）是作者工作流，可按需保留或删除。

## 3. 架构总览

```
UI (Compose + ViewModel, MainActivity → NavHost 4 个 Tab + AppPicker)
   │  collect StateFlow / 调用 suspend 方法
   ▼
Hider（object 门面，JVM 静态方法给 Java/Receiver/Widget 用）
   └─ HiderController（@Singleton，持有策略实例、编排 process/状态）
        ├─ HiderOperations ×2（apps / folders 各一个：批处理队列、撤销、去重）
        ├─ CommandAutomation（壳命令触发）
        ├─ AppHider 策略：None / Root / Shizuku / Dhizuku
        └─ FileHider 策略：None / Obfuscate / NoMedia / Chmod
   ▼
DataStore：settings（SettingsRepository）、hider_state（HiderStateRepository）、activity（ActivityRepository）
           独立文件 calendar.json（CalendarRepository）
其它入口：QSTileService、QuickHideService(+QuickHideController)、ToggleWidget、ActionReceiver、DialerReceiver、
         ScreenStatusReceiver(+AutoHideUtil)、CalendarReminderReceiver、XHideModuleBridge → :xhide
```

设计要点（改代码前务必理解）：

1. **持久化事实归 Repository**：`managedApps/Folders`（用户配置）与 `hiddenApps/Folders`（成功隐藏的结果）分开存。`hidden` 总是与 `managed` 求交，监听 flow 永远拿到一致数据（所以 `stateIn` 不能给占位初值，`AmarokApplication` 启动时先 `runBlocking` 等 `load()` 完成）。
2. **只允许 Hider 写 hidden 集合**，且必须在副作用成功后再写（见 `HiderStateRepository.updateHidden` 注释）。
3. **模式变更走 flow 驱动**：`Hider.switchAppHider()` 只写 settings；`HiderController` 里两个 `startConfigObservers` 监听 `AppHiderConfig`/`FileHiderConfig` 变化后重建策略并 `activate()`。新增影响策略构造的配置项要同时加进这两个 Config data class。
4. **Hider 是全局单例门面**：`AmarokApplication.onCreate` 里 `Hider.install(controller)` → `Hider.init()`；之后 `QSTileService.init`、`ToggleWidget.init` 依赖 `Hider.initialized`。
5. `AmarokApplication` 还负责：设置主题/动态色、注册 `ScreenStatusReceiver`、`ProcessLifecycleOwner` 监听（`LockTrigger.APP_BACKGROUND`）、`XHideModuleBridge` 初始化与同步、AppCenter、`Dhizuku.init`、`Once.initialise`。

## 4. 核心流程（core/）

### 4.1 一次 hide/unhide 的完整路径

1. 入口调用 `Hider.processAll(context, action, scope, external)`（全量，scope 为 ALL/APPS/FILES）或 `processApps/processFolders(context, keys, action)`（单点）或 `forceUnhide`。
2. `HiderController.process()` 在 Main 派发器 `launch`，`commandVersion` 自增；`automation.processingStarted()`。
3. `HiderOperations.start()` 计算目标集合（`targetsForAction`）：
   - 跳过正在移除的 key；正在处理中的 key 只在批量且方向相反时纳入；
   - `force` 时全部纳入；HIDE 取 `!hidden`，UNHIDE 取 `hidden`；
   - 新建一个 LAZY `async` Job：先等与它 key 重叠的旧批处理 `joinAll()`，再 `process(targets)`，然后等待 DataStore 快照确认已提交（`hidden.first { … }`）才结束，保证紧接着的反向操作能读到已提交状态。
   - 之前重叠的批次被 `cancel()`，但被取消的 Job 会继续 drain；`isDraining`/`folderActions` 用于隐藏“还在排空”的进度。
4. `runApps`/`runFolders`：先 `activate()`（失败则 Toast 并返回空集合），再 `withContext(Dispatchers.IO)` 调策略的 `process()`。
   - `AppHider.process` 返回 Unit（假定全部成功）；`FileHider.process` 返回**真正成功的路径集合**（如 `ChmodFileHider` 只返回 chmod 成功的目录）。
5. `hiderStateRepo.updateHidden(kind, completed, action)` 在一个 DataStore 事务中更新 hidden 集合，返回实际变化数量 → `automation.itemsChanged(...)`、`activityRepo.recordHide/recordReveal`。
6. 全部 Job 成功后若发生变化则 `automation.actionFinished(action)`；全量操作且仍是最后一次命令时弹 Toast（`disableToasts` 可关）。`finally` 中 `automation.processingFinished()`。

### 4.2 状态派生

- 单项状态：`HiderOperations.states = combine(managed, hidden, actions)` → PROCESSING（在 actions 里）/ HIDDEN（在 hidden 里）/ VISIBLE。通过 `Hider.appStates`、`Hider.folderStates` 暴露。
- 全局状态：`HiderController.computeState(folderStates, appStates)`：有 PROCESSING 则 PROCESSING；两者都空或任一含 VISIBLE 则 VISIBLE；否则 HIDDEN。
- 进度：`Hider.folderProgress` 由 `FileProgress(action, completed, total)` 组成，仅当前活跃且非排空的方向展示；`FileProgress.aggregate` 汇总给 Dashboard。
- `Hider` 同时暴露 `stateLiveData`/`appStatesLiveData` 给 Java 侧（QSTileService、ToggleWidget、旧代码）。

### 4.3 新增一种隐藏策略

- **AppHider**：在 `AppHiderMode` 加枚举（带 `key` 字符串，存入 DataStore），实现 `AppHider`（`mode`、`name`、`suspend activate(): ActivationResult`、`suspend process(pkgNames, action)`），在 `AppHider.build()` 的 `when` 分支注册，最后在 `ui/settings/sections/WorkmodeSection.kt` 的 `appHiderModes` 列表加选项（名称/说明字符串由 `@StringRes` 提供）。策略需尊重 `AppHiderOptions.disableOnly`（XHide 开启且勾选“仅禁用”时只 disable 不 hide）。
- **FileHider**：在 `FileHiderMode` 加枚举，实现 `FileHider`（`process` 需要返回成功路径以写入 hidden），在 `FileHider.build()` 注册，`WorkmodeSection.kt` 的 `fileHiderModes` 加选项。若需要新配置项，按 4.5 的流程，并加入 `HiderController.FileHiderConfig`。
- 注意 `cancel` 语义：`process` 中遍历时用 `coroutineContext.ensureActive()` 以便被反向操作取消；Root/Chmod 用 `Shell.Job.await()`（提交后不随协程取消，等结果返回后再反转）。

### 4.4 AppHider 各实现细节

| 实现 | 激活条件 | 隐藏 / 恢复 |
|---|---|---|
| `RootAppHider` | libsu `Shell.isRoot` | `pm disable p; pm hide p`（disableOnly 时仅 `pm disable`）；恢复 `pm unhide p; pm enable p` |
| `ShizukuAppHider` | Shizuku v11+、binder 可用、权限授予（`SHIZUKU_REQ_CODE=600`） | 反射 `IPackageManager.setApplicationEnabledSetting`（COMPONENT_ENABLED_STATE_DISABLED_USER / DEFAULT）与 `setApplicationHiddenSettingAsUser`，经 `ShizukuBinderWrapper`；userId = `Os.getuid()/100000` |
| `DhizukuAppHider` | `Dhizuku.init`、版本 ≥ 5、权限授予；首次授权后设置 `DELEGATION_PACKAGE_ACCESS` | `DevicePolicyManager.setApplicationHidden(null, pkg, hidden)` |
| `NoneAppHider` | 永远成功 | 只打日志（但控制器仍会把 key 记为 hidden，`fileHider=NONE` 同理返回全部路径） |

### 4.5 FileHider 各实现细节

- **`ObfuscateFileHider`**（核心，改后缀标记决定恢复方式）：
  - 隐藏文件名：`.` + Base64(URL_SAFE | NO_WRAP | NO_PADDING) + 标记；标记：`!amk`（仅改名）、`!amk2`（文件头前 8 字节按位取反）、`!amk1`（整个文件按字节取反）。恢复时按标记决定是否取反。
  - 混淆级别（`SettingsSnapshot.obfuscateLevel`）：0 仅文件名；1 文件头；2 文本文件全文（扩展名 `.txt/.md/.lrc` 且 ≤30MB）；3 增强文本（`Files.probeContentType` 或探测失败且 ≤5MB，且 ≤10MB）。全文处理不改 mtime。
  - `walkFiles` 跳过已处理/方向一致的文件（`checkIsMarkInFilename(name) != hide`），目录后序遍历改名；`.nomedia` 不动。最后 `MediaStoreHelper.scan` 刷新媒体库。
  - 同文件中文名依赖 `Base64` 解码，失败仅打日志（归档后导致无法恢复）。
- **`NoMediaFileHider`**：目录内创建/删除 `.nomedia`。
- **`ChmodFileHider`**：仅支持 `/storage/emulated/` 路径，root 执行 `chmod -R 0|2770 /data/media/<path>`。
- **`NoneFileHider`**：直接返回入参（会被记录为 hidden）。
- 文件名工具在 `utils/FileHiderUtil.kt`（有单测 `FileHiderUtilTest`）。

### 4.6 数据存储键

- **settings** DataStore（`SettingsRepository`，键名沿用旧 SharedPreferences，便于迁移）：`appHiderMode`、`fileHiderMode`、`enableObfuscateFileHeader/TextFile/TextFileEnhanced`、`enableXHide`、`disableOnlyWithXHide`、`amarokPassword`（MD5 十六进制，见 `HashUtil`）、`enableAmarokBiometricAuth`、`lockTrigger`、`enableDisguise`、`hideAmarokIcon`、`doShowQuitDisguiseInstuct`（历史拼写错误，别改）、`showWelcome`、`hideFromRecents`、`blockScreenshots`、`disableSecurityWhenUnhidden`、`disableToasts`、`enableQuickHideService`、`enablePanicButton`、`panicButtonColor`、`panicButtonY`、`panicButtonLeftEdge`、`enableAutoHide`、`autoHideDelay`、`intentApiEnabled`、`intentApiKey`、`shellCommands`（JSON 字符串）、`enableDynamicColor`、`darkTheme`、`invertTileColor`、`updateChannel`、`isEnableAutoUpdate`。
- **hider_state** DataStore（`HiderStateRepository`）：`hidePkgNames`、`hideFilePath`、`hiddenApps`、`hiddenFolders`（均为 stringSet）。应用 key 统一为 `"<userId>:<pkg>"`（`core/AppKey.kt`），旧的无前缀包名读入时按 user 0 规范化，写回时带 `0:` 前缀。
- **activity** DataStore（`ActivityRepository`）：`lastHiddenAt`、`lastRevealedAt`、`revealDays`（保留 371 天）。
- **calendar.json**（`noBackupFilesDir`，`CalendarRepository`）：`CalendarEvent`（id、title、date、start、end、repeat、reminder）+ `reminderDate`。
- **LauncherIconController** 的拨号验证标记：`noBackupFilesDir/dialer-verified`。

### 4.7 新增设置项的标准步骤（来自原维护文档，仍适用）

1. `SettingsRepository.kt`：加 Key、`SettingsSnapshot` 字段+默认值、`toSnapshot()` 映射、setter。
2. `ui/settings/SettingsState.kt` 对应 SectionState 加字段；`SettingsViewModel` 加方法；`SettingsActions` 如需动作回调。注意：`QuickHideSection` 里 `panic_button` 现在直接可用（不再 `enabled = state.quickHideService`），`auto_hide`/`auto_hide_delay` 仅由 `autoHide` 控制；`quickHideService` 只影响控制器是否启动悬浮球服务。
3. `ui/settings/SettingsRoute.kt` 绑定；`sections/<Xxx>Section.kt` 加 UI（占位图标可用 `R.drawable.ic_null`）；`SettingsPreviews.kt` 补预览状态。
4. 需要影响策略时同步改 `HiderController` 的 Config 观察者。

## 5. 入口点、安全与快捷功能

| 入口 | 文件 | 行为 |
|---|---|---|
| 主 Activity | `ui/MainActivity.kt`（继承 `AmarokActivity`） | 单 Activity + NavHost：Dashboard / Apps / Files / Settings + AppPicker；FAB 为 `MainHideRevealBar`；启动处理欢迎弹窗、存储权限、GitHub 更新检查 |
| 安全守卫 | `AmarokActivity.kt` + `utils/SecurityUtil.kt` | `onStart` 应用截图保护/最近任务隐藏；`onResume` 依次判断伪装（跳 `CalendarActivity`）、解锁（跳 `SecurityAuthActivity`）、否则 `onUnlockedResume()`。`SecurityUtil` 用进程内 `locked`/`disguised` 标志（冷启动默认 true），`LockTrigger` 决定何时重新上锁：`APP_BACKGROUND`（离开前台）、`SCREEN_OFF`（默认）、`ON_REOPEN` |
| 解锁 | `ui/SecurityAuthActivity.kt`、`PasswordAuthFragment`、`SetPasswordFragment`、`PasswordSheet` | 密码长度 3–15，`HashUtil` MD5 后存；可选指纹（BiometricPrompt）；失败 `finishAffinity()` |
| 伪装/抽屉 | `ui/CalendarActivity.kt`、`ui/calendar/*`、`ui/Calendar*`、`calendar/*` | 伪装成日历应用；事件存本地并支持提醒（AlarmManager + `CalendarReminderReceiver`），打开方式提示 `showYearHint`；从日历“退出伪装”调 `SecurityUtil.dismissDisguise()` |
| 拨号器秘密码 | `receivers/DialerReceiver.kt` | `*#*#262765#*#*`（AMAROK 的 T9）启动 MainActivity；用于隐藏桌面图标后的入口，首次需在隐藏图标前完成 `DialerTestDialog` 验证 |
| 桌面图标切换 | `utils/LauncherIconController.kt` + Manifest 两个 `activity-alias` | `.launcher.default` / `.launcher.calendar`，状态 VISIBLE/DISGUISED/HIDDEN |
| 快捷设置磁贴 | `QSTileService.kt` | 状态 VISIBLE/HIDDEN/PROCESSING；点击切换，取消隐藏需解锁时跳 `SecurityAuthForQSActivity`；`invertTileColor` 反转显示 |
| 快捷隐藏悬浮球 | `core/QuickHideController.kt` + `QuickHideService.kt` | 控制器是唯一启停者：`quickHideService && 有受管项 && state != HIDDEN`，150ms debounce，普通（非前台）Service + EasyWindow 悬浮按钮，点击 `Hider.processAll(HIDE)`，拖动位置持久化；处理中按钮变红禁用；缺悬浮窗权限自动关闭开关。不再要求通知权限，也不显示常驻通知（`enableQuickHideService` 开启时即时生效，无需先开通知；悬浮球开关不再依赖它，但服务启停仍看它） |
| 锁屏后自动隐藏 | `receivers/ScreenStatusReceiver.kt` + `utils/AutoHideUtil.kt` | `ACTION_SCREEN_OFF`（锁屏/息屏）：按 `LockTrigger.SCREEN_OFF` 上锁；若 `enableAutoHide` 且非 HIDDEN，`autoHideDelay == 0` 时立即 `Hider.processAll(HIDE)`，否则用 WorkManager 唯一任务延迟 `autoHideDelay` 分钟执行 HIDE。`ACTION_USER_PRESENT`（解锁）：取消未执行的延迟任务（`UNHIDE` 不会自动执行，隐藏需用户手动取消）。单开关“锁屏后自动隐藏”（`enableAutoHide`）+ 延迟滑条（0–30 分钟），不依赖快速隐藏服务，也不依赖通知权限 |
| Intent API | `receivers/ActionReceiver.kt`（导出广播）、`LocalActionReceiver`（本地 PendingIntent） | action：`deltazero.amarok.HIDE / UNHIDE / TOGGLE`；外部广播需通过 `IntentApiSettings.accepts(api_key)`（默认开启、不要求 key）；处理中忽略；取消隐藏遵循解锁要求，需要时走 `SecurityAuthForQSActivity` 并在成功后执行 UNHIDE。文档：`docs/user/zh-CN/api.md` |
| 小部件 | `widget/ToggleWidget.kt` + `res/layout/widget_toggle.xml` | 点击走本地 Toggle；随 `Hider.stateLiveData` 刷新 |
| Shell 命令自动化 | `core/ShellCommand.kt` + `core/CommandAutomation.kt` + `sections/ShellCommandsDialog.kt` | 触发器 `APP_HIDDEN/APP_REVEALED/FOLDER_HIDDEN/FOLDER_REVEALED/HIDE_FINISHED/REVEAL_FINISHED/HIDDEN/PARTIAL/VISIBLE`；每项一次、每完成一次动作一次、状态结算变化一次；外部触发的操作需 `allowExternal`；`/system/bin/sh -c`，并发 4，60 秒超时，输出丢弃 |
| 更新检查 | `utils/UpdateUtil.kt` | GitHub Releases API（RELEASE/BETA 渠道），OkHttp + XML 版本比较；`MainActivity` 启动静默检查 |
| 发送/发送广播注意 | `res/values/arrays.xml` | `root_app_packages` 列出常见 Root 管理器、Shizuku、Dhizuku、Xposed 管理器，用于应用选择器的“Root 应用”过滤 |

## 6. XHide 模块（Xposed）

- `:xhide` 是独立 APK（`deltazero.amarok.xhide`），使用 **libxposed API 102**（`java_init.list` 指定入口 `XHideModule`，`module.prop`：minApi 101 / targetApi 102，scope=system，保护模式）。
- 通道：
  - 主应用 `XHideModuleBridge` 监听 `hiddenApps` 与 `xHideEnabled`，构建 `Bundle` 快照，通过绑定 `XHideSyncService`（AIDL `pushSnapshot/getStatus`）推给模块；失败按 `RETRY_DELAYS_MS = [1s, 2s, 5s, 15s, 30s]` 重试。
  - 模块 `XHideSyncService`/`XHideStateStore` 把快照写入 libxposed 远程偏好 `xhide`；`XHideModule.onModuleLoaded` 也在 system_server 内 attach 同一组远程偏好。
  - `FilterHooks` 按 SDK 版本 hook `IPackageManagerBase`（33+：`getInstalledApplications/getInstalledPackages`）或 `PackageManagerService`（旧版本）并用 `FilterUtils` 过滤调用方返回列表（跳过主应用自身 UID）。
  - Hooks 存活证明采用“哨兵包”：模块应用查询已安装包时额外注入 `deltazero.amarok.xhide.status` 的 `PackageInfo`（versionCode=hookCount，versionName=hookError），`getStatus()` 读取它回传给主应用。
  - 状态判定顺序（`deriveXHideStatus`）：未安装 → 未激活 → 协议不兼容 → 待重启（无哨兵）→ 错误（有错误或 hook 数为 0）→ 活跃。当前 `PROTOCOL_VERSION = 1`。
- 限制：只过滤 PackageManager 查询，不隐藏桌面图标；需与其它应用隐藏方式配合。
- 修改快照字段时两端共享 `shared/xhide/.../XHideContract.kt`，并考虑提升 `PROTOCOL_VERSION`。xhide 无需签名匹配（官方应用可配合自建/重签模块），故**二开修改 `XHideContract` 常量时要同步重编两个 APK**。

## 7. UI 组织

- `ui/theme/`：`AmarokTheme(dynamicColor)`，动态色（Android 12+）默认开启，否则用 `Color.kt` 里的紫色系；`Typography` 暂用 M3 默认。
- `ui/DashboardScreen.kt`：`MainViewModel` 提供 `DashboardUiState`（可见性计数、策略名/错误、应用与文件夹预览前后 3 个、最近动作相对时间、近 30 天揭示频率、热力图数据）；`DashboardStatus` 有单测 `DashboardStatusTest`。
- `ui/AppsScreen.kt`（网格 + 带 `hide/unhide` 状态的 `AppsViewModel`）→ 右上角编辑进入 `ui/AppPickerScreen.kt`（`AppPickerViewModel`，支持搜索、系统应用/Root 应用需二次确认开关）。应用图标由 `PackageAppIcon` 异步加载，`refreshKey` 触发刷新。
- `ui/FilesScreen.kt`：用 `OpenDocumentTree` 选目录并转为路径（`SDCardUtil` + `getPathFromUri`），校验路径不重叠；显示每个文件夹状态与 `FileProgress`，移除前 `CountdownConfirmDialog`。
- `ui/settings/`：`SettingsRoute`（收集 ViewModel、绑定回调）→ `SettingsScreenContent`（MediumTopAppBar + 垂直滚动）→ `sections/*`：Workmode、XHide、Privacy、QuickHide、Automation、Appearance、Update、About。每个 Section 都有 `@Preview`（`SettingsPreviews.kt` 提供假状态/动作）。弹窗：`IntentApiDialog`、`ShellCommandsDialog`、`DialerTestDialog`、`PanicButtonColorDialog`。
- 公共组件：`GroupedListItem.kt`（`clipGroupedItem` 圆角分组）、`HideRevealBar.kt`（悬浮的隐藏/显示胶囊，处理中显示 spinner，主打动作随状态滑动）、`MainHideRevealBar.kt`（按当前路由决定 Scope）、`CountdownConfirmDialog`、`PasswordSheet`。
- 外部 `AppInfo` 模型在 `utils/AppInfoUtil.kt`（含 `isSystemApp`、`isRootApp`，自身应用被过滤）。

### 7.1 应用分身（clone profile）支持（二次开发新增）

- key 模型：`AppKey(userId, packageName)` 序列化为 `"<userId>:<pkg>"`；`AppInfoUtil.AppInfo.key` 据此生成。
- 枚举：普通 app 进程（uid 10433）**没有** MANAGE_USERS / INTERACT_ACROSS_USERS 权限，`cmd package list users`、`cmd package query-activities --user 999`、`pm list packages --user 999` 在 app 内直接执行都会 `SecurityException`（实测，只有 shell/root 身份可以）。所以 clone 用户与有启动器入口的 clone 包通过 `utils/ShellChannel.kt` 的**特权 shell 通道**发现：Shizuku 已运行且本应用已获授权时，用反射调用 `Shizuku.newProcess(["sh","-c", cmd])`（Shizuku 服务器以 shell uid 2000 执行，持 MANAGE_USERS）；否则回退到 libsu root shell（`Shell.cmd(cmd)`）。命令均为单条字符串（libsu 的 `Shell.cmd(String...)` 每个参数会被当成独立 shell 行，传多个参数会 exit 127）：`/system/bin/cmd package list users`、`/system/bin/cmd package query-activities --user <id> --components -a android.intent.action.MAIN -c android.intent.category.LAUNCHER`。
- Root 与 Shizuku 两种应用隐藏方式都已接入 clone 枚举与启动；Dhizuku 未接入。`resolveManagedApps()` 对 `userId != 0` 的 key 不依赖 `getApplicationInfo`（只解析当前用户），标签用隐藏 API `getPackageInfoAsUser(pkg, 0, userId)`（hiddenapi 日志显示 allowed），失败回退包名末段。
- 隐藏策略：`RootAppHider` 对 clone key 执行 `pm disable --user <id> <pkg>`（`disableOnly` 时 `pm disable-user --user <id>`）/ `pm enable --user <id>`，主用户保持原命令；`ShizukuAppHider` 把反射 `setApplicationEnabledSetting`/`setApplicationHiddenSettingAsUser` 的 userId 参数换成 key 里的 id，且对 clone 项只做 enable/disable；`DhizukuAppHider` 跳过 clone 项（DevicePolicyManager 只作用于调用方 profile）。
- 启动：`AppsScreen.launchCloneApp()` 解析主用户里的 LAUNCHER 组件，然后通过 root shell 执行 `am start --user <id> -n <component>`（在后台线程；应用进程不能直接 startActivity 到其他用户）。真机实测点击「微信（分身）」进入的是 `u999` 的微信。
- UI：选择器给 clone 项标题加 `(分身)` / `(clone)`（`clone_badge`），Lazy key 用 `AppInfo.key`；`AppsScreen` 的 `appStates` 按 `app.key` 查找；Dashboard `PreviewItem.App` 带 `userId`，`PackageAppIcon` 增加 `userId` 参数（同一包名图标共用）。
- 真机验证（2026-12-16，小米 15，Root 模式）：选择器同时列出「微信」与「微信（分身）」；勾选分身写入 `999:com.tencent.mm`；长按隐藏 → `User 999 enabled=2`（disabled），桌面只显示主空间微信，`query-activities --user 999` 不再返回 com.tencent.mm；点按恢复 → `enabled=1`，桌面两个微信复现；点分身 tile → 前台 `u999 com.tencent.mm/.ui.LauncherUI`；FAB 全部隐藏/显示：YouTube 走 `pm hide/disable`（`hidden=true enabled=2`），分身微信 `enabled=2`，恢复后各自回到原状态。
- 真机验证（Shizuku 模式，2026-12-16）：切成 Shizuku 方式（`ShizukuHider: checkAvailability: Shizuku available`）后选择器同样列出「微信（分身）」；勾选后 `999:com.tencent.mm` 写入；长按隐藏 → `User 999 enabled=3`（`ShizukuHider: Set app disabled=true: 999:com.tencent.mm`，日志 `Processed 0 primary and 1 clone apps`）；点按恢复 → `enabled=0`；点分身 tile → `ShellChannel` 经 Shizuku 启动 `u999 com.tencent.mm/.ui.LauncherUI`；FAB 全部隐藏 → YouTube `hidden=true enabled=3` + 分身 `enabled=3`，恢复后两者回到 `enabled=0/hidden=false`。注意 Shizuku 的 disable 状态码是 3（disabled-user），与 Root 下 `pm disable` 的 2 不同。
- 限制：选择器不区分 clone 应用的开关，默认全部枚举（只含真正有 Launcher 入口的）；取消双开后 clone 用户中的包被卸载，该项从受管列表消失；重新开启双开后需重新勾选；Dhizuku 不支持 clone。

### 7.2 方案（App Profiles，二次开发新增）

- 模型：`core/AppProfile.kt`（id、name、apps: Set<String>，应用 key 同 `AppKey`）；存在 `hider_state` DataStore 的 `appProfiles`（JSON 数组）和 `activeProfileId`。当前「受管应用清单」就是当前方案的内容；不涉及文件夹。首次安装/旧数据无方案时由 `HiderStateRepository.ensureDefaultProfile()`（在 `load()` 里调用，已有 Default 时不写入）自动创建一个名为 `Default` 的空方案并设为当前；新建方案经 `createEmptyProfile()` 一律为空、不继承当前列表；删除最后一个方案时 `deleteProfile()` 自动再建一个 `Default` 空方案；删除当前方案时当前角色交给剩余的第一个方案。应用页方案栏有重命名和删除（带确认）按钮。
- 仓库：`HiderStateRepository.saveProfile / deleteProfile / activateProfile`。用选择器增删应用时 `addManagedApp / removeVisible` 会自动把当前受管列表同步进 active 方案（`syncActiveProfileApps`），非 active 方案不受影响。
- 切换：`Hider.switchProfile(context, profile, external)` → `HiderController.switchProfile`：
  - 状态为 HIDDEN 时：先对旧方案独有且已隐藏的应用执行 UNHIDE（`persistApps`），再 `activateProfile(profile)`（写 activeProfileId 并把受管清单换成方案 apps、hidden 与新受管求交），再对新方案里未隐藏的应用执行 HIDE；任一步失败回滚（`abortProfileSwitch`，重新显示刚隐藏的项、恢复旧方案）。注意顺序：updateHidden 只记录受管中的 key，所以必须先切 managed 再 HIDE。
  - 状态为 VISIBLE/PARTIAL 时：只替换受管清单，不做隐藏/恢复。
  - 结束后触发 `CommandTrigger.PROFILE_SWITCHED`（`CommandAutomation.profileSwitched`）。
- 入口：概览页不再单独放方案卡片；方案切换嵌入隐藏状态卡片（`HeroStatusCard` 作为 `ProfileWheel`）：无限循环滚轮（`LazyRow` 虚拟索引窗口，靠近边界时静默重居中，首尾相连），itemWidth 68dp，锚点用不对称 `contentPadding` 对齐「未隐藏」标题中线（anchorOffset=36dp）；居中项 scale 1.0/alpha 1.0/加粗、两侧按距离缩放 0.78、淡出至 0.35、rotationY ±22°；静止时两侧项通过 `Animatable` 平滑淡出，滚动时淡入；底部锚点圆点；拖动/点击侧项都会走 `animateScrollBy` 居中；跨项 `TextHandleMove` 震动；`onItemSelected(index, profile)` 在吸附稳定后触发切换；没有新建入口。应用页顶部 `AppsProfileBar`（chips + 当前方案重命名 + 删除）；应用页右上角铅笔仍是编辑当前方案的应用。
- 自动化：`ActionReceiver` 新增 `ACTION_SWITCH_PROFILE = "deltazero.amarok.SWITCH_PROFILE"`（Manifest 已注册），extra `profile`（方案名或 id，名称匹配不区分大小写），走同一 `IntentApiSettings.accepts(api_key)` 校验；找不到时 Toast `profile_not_found`。Shell 命令触发器新增 `PROFILE_SWITCHED`（显示「切换方案时 / A profile is switched」），可在设置 → 自动化 → Shell 命令里选择，作为切换后的钩子。
- 真机验证（小米 15，Root 模式，2026-12-16）：概览新建 Work → 应用页 chips 出现并高亮；选择器勾选 YouTube / 微信（分身）自动写入 Work/Home 两个方案；全部隐藏后 Home→Work 切换：分身微信恢复 enabled=1、YouTube 保持 hidden（enabled=2）；Work→Home 切换：分身微信再隐藏并正确记入 hiddenApps；`am broadcast -a deltazero.amarok.SWITCH_PROFILE -n <pkg>/deltazero.amarok.receivers.ActionReceiver --es profile Work`（或传 id）按名称/id 切换成功；未知方案弹 Toast 未找到方案；Shell 命令编辑器中可选「切换方案时」。

## 8. 现有测试

`app/src/test`（Robolectric，`@Config(sdk=[35])`，大多是不启动 Hilt 的契约测试）：
- `EntrypointContractTest`：ActionReceiver 常量与 Manifest、DialerReceiver 启动 MainActivity、AutoHideUtil、ToggleWidget 等入口契约。
- `AuthUiContractTest`：MainActivity 继承 AmarokActivity、安全验证 Activity 的 Manifest 属性、密码 Fragment 回调。
- `core/HiderControllerTest`、`core/AppKeyTest`（分身 key 解析/旧数据兼容）、`core/AppProfileTest`（方案 JSON 往返、dirty 标记）、`ui/DashboardStatusTest`、`calendar/CalendarEventTest`、`utils/FileHiderUtilTest`、`utils/HashUtilTest`、`utils/XHideStatusTest`、`utils/UtilityContractTest`（BetterActivityLauncher、语言切换等）、`utils/TargetUtilityContractTest`、`TestInfrastructureTest`、`testFoss/.../AppCenterUtilTest`。
- 无 instrumentation 测试目录；修改这些被测试锁定的签名/Manifest 属性时需同步更新测试。

## 9. 二次开发注意事项与易踩点

1. **构建环境**：本机 PATH 的 Java 17 不满足要求，先装 JDK 21 并设置 `JAVA_HOME`（详见 2.3）。
2. **换包名/品牌**：除了 `applicationId`，还要看 Manifest 里 `activity-alias` 的 `deltazero.amarok.launcher.*`、`LauncherIconController` 的硬编码组件名、`AppInfoUtil` 的 `deltazero.amarok` 过滤、`ActionReceiver` 的 action 字符串（与文档/自动化脚本兼容，最好保留）、拨号码 `262765`、XHide 的包名常量、欢迎弹窗和 About 里的 GitHub 链接、`UpdateUtil` 的更新地址。
3. **隐私/安全相关**：`blockScreenshots`、`hideFromRecents` 通过 `applyWindowPrivacy` 应用于 `AmarokActivity` 和 `CalendarActivity`；新增 Activity 若展示敏感内容需要继承 `AmarokActivity` 或手动调用。
4. **电源/后台限制**：`QuickHideService` 为非前台 Service，从后台调用 `startService()` 在 Android 8+ 可能抛 `IllegalStateException`（已捕获并记录）；不依赖通知权限；锁屏自动隐藏（WorkManager 延迟任务 + 即时 `Hider.processAll(HIDE)`）也不依赖快速隐藏服务。
5. **Concurrency**：`HiderOperations`、`CommandAutomation` 和 `QuickHideController` 的状态只在主线程触碰，别在 IO 线程直接改。DataStore 写入失败或列表并发变化通过 `visibility()` 同一版本快照比较来结算。
6. **默认隐藏策略为 NONE**：首次使用需在设置里选模式；`NoneAppHider/NoneFileHider` 会把项标记为 hidden 但不做任何事，Dashboard 用 `appHiderEnabled/fileHiderEnabled` 提示。
7. **`.claude`/`.mcp.json` 与 `.github/workflows`**：CI（`build_on_push.yml`、`release.yml`）用 JDK 21 跑 `:app:assembleFossDebug :xhide:assembleDebug`；release 从 secrets 注入 keystore。二开建立自己的 CI 时注意 `getGitHash` 需要 git 历史。
8. **翻译**：字符串改动需保持格式符（`%1$d`、`%s`）一致，其它语言文件缺条目会回退到 `values/strings.xml`（英文）。
