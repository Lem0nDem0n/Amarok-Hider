![poster](https://raw.githubusercontent.com/deltazefiro/ImageHost/master/amarok-169-poster.png)

# Amarok-Hider

[![](https://img.shields.io/github/v/release/deltazefiro/Amarok-Hider?label=GithubRelease)](https://github.com/deltazefiro/Amarok-Hider/releases)
[![](https://img.shields.io/f-droid/v/deltazero.amarok.foss?color=blue)](https://f-droid.org/zh_Hans/packages/deltazero.amarok.foss/)
[![](https://img.shields.io/endpoint?url=https://apt.izzysoft.de/fdroid/api/v1/shield/deltazero.amarok.foss&color=orange)](https://apt.izzysoft.de/fdroid/index/apk/deltazero.amarok.foss)

🌐 [ENGLISH](https://github.com/deltazefiro/Amarok-Hider) | **简体中文**

> [!WARNING]
> **AI 生成代码声明。** 以下改动均由 **deepseek-1214** 模型编写，仅在一台设备（小米 15，HyperOS 3，Android 16）上验证过。请在使用前务必自行审查，风险自负。

## 个人分支改动说明

本仓库是 [deltazefiro/Amarok-Hider](https://github.com/deltazefiro/Amarok-Hider) 的个人 fork，改动集中在 `feat/clone-profiles` 分支。上游原有功能均保留，构建仍使用 `:app:assembleFossDebug`。以下改动均在一台运行 HyperOS 3（Android 16，Root 模式）的小米 15 上验证过。

1. **隐藏应用分身（小米应用双开 / 工作资料分身）**
   - 原因：原来的应用 key 只是包名，只能看到并操作主用户的应用；分身应用在另一个 Android 用户（如 user 999 / `XSpace`）下，选择器里看不到。
   - 改动：应用 key 改为 `"<userId>:<packageName>"`（旧的无前缀 key 按 user 0 处理）。通过特权 shell 通道（已授权 Shizuku 时用 Shizuku 的 shell 身份，否则用 root shell）枚举分身用户的启动器应用；Root 和 Shizuku 按用户操作，应用页可以直接启动分身应用。Dhizuku 无法操作其他用户，会跳过分身项。

2. **应用方案（命名的受管应用集合）**
   - 原因：不同场景（家里、公司等）需要隐藏不同应用，原来每次都要重新勾选。
   - 改动：方案保存在 `hider_state` 中。新装默认有一个空的 "Default" 方案，删除最后一个方案后会自动重建。隐藏状态下切换方案会自动取消隐藏旧方案独有的应用、隐藏新方案独有的应用，失败时回滚。概览页卡片里有无限循环的滚轮（透视、磁吸、震动），应用页有方案标签、编辑铅笔和 Kebab 菜单（重命名/克隆/删除）。自动化：广播 `deltazero.amarok.SWITCH_PROFILE`（extra `profile` 为方案名或 id），以及新的 Shell 命令触发器 `PROFILE_SWITCHED`。

3. **锁屏后自动隐藏（合并自动隐藏）**
   - 原因：原本存在“自动隐藏”和“锁屏后自动隐藏”两个重叠选项，且旧的自动隐藏依赖快速隐藏服务。
   - 改动：合并为一个开关。锁屏时立即隐藏（延迟为 0）或延迟指定分钟后隐藏；在延迟期间解锁会取消未执行的隐藏，已经隐藏的项目不会自动恢复，需要手动取消隐藏。锁屏触发的隐藏不再弹出“已隐藏”提示（`silent = true`），手动操作仍保留状态提示。

4. **快速隐藏服务不再依赖通知**
   - 原因：悬浮球服务原来是前台服务，没有通知权限就无法启动，还会常驻一条通知。
   - 改动：`QuickHideService` 改为普通服务；移除了 `QuickHideController` 和设置页里的通知权限门槛，以及 Manifest 里的 `FOREGROUND_SERVICE*` 声明。悬浮球只需要悬浮窗权限。

5. **Root 模式在 HyperOS 上的隐藏顺序**
   - 原因：原来的 `pm disable; pm hide` 在 HyperOS 3 桌面上会先处理 hide，导致桌面删除应用记录（包括所在文件夹位置），取消隐藏时以新快捷方式出现在空位。
   - 改动：主用户应用改为整批 `pm disable`，统一等待 1.5 秒（`LAUNCHER_SETTLE_DELAY_MS`）等桌面处理完，再整批 `pm hide`；取消隐藏则先 `pm unhide`、等待、再 `pm enable`。这样既保留了文件夹位置，又能让应用从系统设置中消失。抽屉模式下只存在于抽屉中的应用，取消隐藏后仍会被桌面重新放到主屏，这是桌面的行为，未做处理。

6. **恢复在 HyperOS 上隐藏自身图标**
   - 原因：上游在隐藏自身图标前要求先拨号测试（`*#*#262765#*#*` 跳回 Amarok），而 HyperOS 会拦截后台的 `SECRET_CODE` 广播（Greezer Denial），导致开关永远无法完成。
   - 改动：去掉拨号验证门槛，和 Amarok 0.10.1 一样，倒计时确认后直接隐藏（同时关闭日历伪装）。保留一个 Activity 内动态注册的拨号广播接收器，应用在前台时仍可用拨号码打开。

7. **界面与测试**
   - 各页改用紧凑的单行顶栏，修复应用页网格布局，补充方案相关的中英文文案。
   - 新增单元测试 `AppKeyTest`、`AppProfileTest`、`HiderStateRepositoryProfileTest`、`ProfileWheelTest`。
   - 开发笔记见 `docs/dev-notes.zh-CN.md`。

## Amarok 是什么？

Amarok 是一款轻量级隐私保护工具，一键隐藏你的隐私文件和应用。

> 在我们设备中可能会存在一些私密文件与应用程序。尽管这些内容并非机密资料，但在工作环境中可能并不适宜出现。使用加密工具对其进行加密显得有些杀鸡焉用牛刀，且加密大文件和应用程序所需的时间往往是无法接受的。

Amarok 的设计理念为不对文件与应用进行复杂加密，而是进行“隐藏”：

- 文件混淆模式默认只更改名称，不修改文件内容。也可以选择混淆文件头或文本内容。
- Amarok 通过停用应用等方式，使它们在启动器与系统菜单中不可见，从而隐藏应用。

**<u>请注意：Amarok 并非加密程序，而只是隐藏程序！请勿使用 Amarok 保护重要文件！</u>**

## 功能 & 特点

- **简单易用**: 文件应用，一键隐藏。
- **高速大文件隐藏**: 仅混淆名称时，无需重写文件内容。
- **应用隐藏**: 支持 Root、Shizuku 和 Dhizuku 模式，后两者无需 Root。
- **老板键**: 在紧急情况下使用浮动按钮隐藏应用和文件。
- **快捷开关**: 控制中心开关，无需打开应用即可隐藏。
- **赏心悦目的界面**: 简洁干净的 Material3 设计。

## 使用文档

从[快速上手](docs/user/zh-CN/intro.md)开始，了解如何[隐藏文件](docs/user/zh-CN/hidefile.md)或[隐藏应用](docs/user/zh-CN/hideapp.md)。如果无法取消隐藏，请先查看[恢复步骤](docs/user/zh-CN/faq.md#如何恢复隐藏的文件和应用)，不要急着重装。

[![](https://img.shields.io/badge/Amarok%E4%BD%BF%E7%94%A8%E6%96%87%E6%A1%A3-%E7%82%B9%E5%87%BB%E6%9F%A5%E7%9C%8B-brightgreen)](https://deltazefiro.github.io/Amarok-Hider/zh-CN/)

## 下载

[![](https://img.shields.io/github/v/release/deltazefiro/Amarok-Hider?label=GithubRelease)](https://github.com/deltazefiro/Amarok-Hider/releases)\
[![](https://img.shields.io/f-droid/v/deltazero.amarok.foss?color=blue)](https://f-droid.org/zh_Hans/packages/deltazero.amarok.foss/) (FOSS)\
[![](https://img.shields.io/endpoint?url=https://apt.izzysoft.de/fdroid/api/v1/shield/deltazero.amarok.foss&color=orange)](https://apt.izzysoft.de/fdroid/index/apk/deltazero.amarok.foss) (FOSS) (测试通道)

## 截图

![Screenshot](https://raw.githubusercontent.com/deltazefiro/ImageHost/master/amarok-169-1.png)
![Screenshot](https://raw.githubusercontent.com/deltazefiro/ImageHost/master/amarok-169-2.png)
![Screenshot](https://raw.githubusercontent.com/deltazefiro/ImageHost/master/amarok-169-3.png)
![Screenshot](https://raw.githubusercontent.com/deltazefiro/ImageHost/master/amarok-169-4.png)

## 参与开发

欢迎反馈问题、提出功能建议、参与[翻译](https://hosted.weblate.org/engage/amarok-hider/)或提交代码。

<a href="https://hosted.weblate.org/engage/amarok-hider/">
  <img src="https://hosted.weblate.org/widgets/amarok-hider/-/multi-auto.svg" alt="Translation status" />
</a>

## 感谢

- [aistra0528/Hail](https://github.com/aistra0528/Hail), for providing code reference for the app hider.
- [Icongeek26](https://www.flaticon.com/authors/icongeek26) & [Freepik](https://www.flaticon.com/authors/freepik), for the icons
- [Jetbrains](https://www.jetbrains.com/community/opensource/#support), provides IDE support for open source projects
- [RikkaApps/Shizuku](https://github.com/RikkaApps/Shizuku)
- [iamr0s/Dhizuku](https://github.com/iamr0s/Dhizuku)
- [kizitonwose/Calendar](https://github.com/kizitonwose/Calendar)

... 以及所有的[贡献者](https://github.com/deltazefiro/Amarok-Hider/graphs/contributors)！

## 免责声明

<u>**请您切勿将 Amaork 用于重要文件或应用的隐藏。**</u>\
<u>**您使用 Amaork 导致的一切损失和后果均由您自行承担。**</u>
