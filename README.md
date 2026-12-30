# QuietNext Android

本地优先、离线可用的 Android 多维笔记与知识库，参照 QuietNext Windows 版的功能与视觉设计实现。

- **应用 ID**：`com.quietnext.android`
- **版本**：1.3.1
- **最低系统**：Android 8.0（API 26）；`compileSdk/targetSdk = 35`
- **技术栈**：Kotlin、Jetpack Compose、Material 3、Room、Navigation Compose、Coil

## 功能概览

- **文档**：打开文档默认进入阅读模式，可切换编辑；Markdown 块编辑 + 实时阅读渲染；标题、粗体/斜体/下划线/删除线/高亮/行内代码、文字颜色、引用/提示块、列表/待办、代码块、表格、公式、图片/附件/网页书签、文档引用、子文档；查找替换、目录、模板、批注、版本历史、回收站、评分/收藏/置顶、图标封面、复制、移动、加密、导出（MD/HTML/TXT/PDF/**DOCX**）、打印、分屏编辑。
- **阅读（EPUB）**：内置 EPUB 阅读器与书库；`阅读` 导航与主页「我的图书」标签；支持添加/重命名/删除图书、搜索、加入时间/最近阅读/书名排序；解析 OPF/NCX/Nav 目录与 XHTML 章节；单页/双页、字体（默认/衬线/无衬线/楷体/等宽）、字号、行距、段距、配色（白/米色/护眼/浅灰/深色）；目录跳转、阅读进度按章节/段落恢复、上次阅读时间显示、分屏记笔记、AI 总结与提炼；EPUB 文件原样保存到资料库并随同步与 `.qnbackup` 备份。
- **AI 助手**：OpenAI 兼容接口，内置 12 个服务商预设（Command Code、OpenAI、DeepSeek、Kimi、智谱、千问、硅基流动、火山方舟、OpenRouter、Groq、Ollama、LM Studio）并支持新建/保存/删除自定义配置；密钥按接口经 Android Keystore 加密保存（自动迁移旧版单一密钥）；可引用当前文档、选中文字、搜索并勾选多篇文档/文件夹（文件夹包含子文档）；支持「整体替换」与「分别替换」两种发送方式，回复可插入光标、整体替换当前文档或按 `docs` JSON / `## 标题` 分节分别替换所选文档；长上下文按篇 40,000 / 总计 120,000 字符截断，请求读取超时 300 秒；支持 SKILL.md 技能与 EPUB 内容引用。
- **复习**：与桌面版共用的 `.quiet/review.json` / `.quiet/exams.json` 双向同步；问答/填空/单选/多选/判断五种题型、卡片增删改、全部/待复习/新卡片筛选、顺序/随机队列、FSRS 风格四档评分调度、今日统计与记忆率、试卷模式与历史成绩、AI 生成卡片（从所选文档生成，生成后预览再加入）、复习设置（每日新卡片/上限/目标记忆率/试卷题量）。
- **日历与每日**：与桌面版共用的 `.quiet/calendar.json` 双向同步（按事件合并）；月/周/日视图、全部/未完成/已完成筛选、搜索与正则搜索、活动内容/备注/全天/结束时间/颜色/提醒、活动创建/编辑/完成/删除、批量删除、日期时间选择、提醒偏移、到期系统通知、CSV/日期文本/JSON 导入与 CSV 导出；每日一句/每日一篇；随机打开。
- **插件**：设置 › 插件与主页「插件」弹窗；内置「B 站视频字幕」插件（可开关、粘贴视频链接/短链/BV/av、保存 SESSDATA Cookie 到本机加密存储、WBI 签名读取视频与分P 字幕并生成 Markdown 文档）。
- **导入/导出**：文档导入、EPUB 导入、CSV 表格、Excalidraw、TXT/HTML/Markdown、`.qnbackup` 备份恢复；浏览器书签 HTML（Netscape，Chrome/Edge/Firefox/Safari 等）与 JSON 导出导入为书签笔记，识别哔哩哔哩/YouTube/抖音/TikTok/Vimeo/优酷/爱奇艺/腾讯视频/西瓜/快手/芒果TV/AcFun/Twitch/Netflix/斗鱼/虎牙/微博/小红书/好看/搜狐等视频站并清理标题后缀；文档导出新增 Word（`.docx`）。
- **组织**：多级真实文件夹、文档/文件夹移动与排序（单篇移动对话框显示最近目标）；批量管理支持批量收藏、批量移动、批量上移/下移、批量移入回收站；侧栏「我的文档」只展示普通文档与文件夹，EPUB 图书仅在「阅读」/主页「我的图书」中显示；收藏/评分/最近阅读、全文搜索、重复文档检查（可选择剔除新文件保留最早或剔除旧文件保留最新）、回收站。
- **安全与同步**：AES-256-GCM 文档/文件夹加密；Android Keystore 保护设置密钥；`.qnbackup` 本地备份恢复（含 EPUB）；WebDAV / S3（SigV4，path-style 与 AWS 虚拟主机风格）**Windows 兼容逐文件同步**，直接读写桌面版云端目录（`.xml` DocxXML / `.md` / `.excalidraw` / `.epub`、`.assets`、`.quiet/index.json`、`.quiet/calendar.json`、`.quiet/review.json`、`.quiet/exams.json`、`.quietnext-sync/manifest.json`）；支持自建 `http://` / `https://` 端点（公网建议 HTTPS）；支持返回主页/切到后台继续同步与应用级自动同步；同步显示分步进度与当前文件名；使用与桌面版一致的 SipHash-1-3（Rust `DefaultHasher`）文件哈希并保留无符号 64 位 manifest hash；云端清单/附件/文档读取与上传 6 路并发、复用 HTTP 长连接，按 manifest 与本地状态增量同步（未变化文档/附件不重复传输，本地附件与 manifest 哈希一致时跳过下载且不读入内存，附件直接流式写入磁盘并支持 HTTP Range 断点续传，跳过 Windows 端 `.assets/thumbs/` 预览缩略图缓存；文档先同步写入本地（可立即阅读），附件随后下载并显示实时速度与剩余时间）；同步传播文件移动/重命名（manifest `moves` 记录旧路径→新路径，Android 本地改名会写入 `moves` 并删除旧云文件，另一端的移动会把本机对应文件/书改名到新路径）；EPUB 阅读进度只更新 `.quiet/index.json` 的 `epub_chapter` / `epub_start`，文件内容未变时不重传整本书；主页顶栏「每日」按钮位于插件（扩展）按钮旁；重复文档检查提供剔除新文件（保留最早）/剔除旧文件（保留最新）选项；OpenAI 兼容 AI 助手与 SKILL.md 技能。
- **适配**：竖屏/横屏、手机/平板宽度自适应；48dp 触控目标；浅色/深色/跟随系统；4 套文档主题、侧栏颜色、图标色开关与字号调节；主导航图标统一主色。
- **图标与品牌**：启动图标与欢迎页/侧栏品牌标识使用 Windows 当前版 `app-icon.png`；界面导航、编辑器工具栏与画板工具栏均使用 Windows 当前版图标资产转换的 VectorDrawable（`scripts/convert_windows_icons.py`，300 个图标），不再使用 Material 图标或旧版图标。

## GitHub 发布

- 仓库：<https://github.com/Luziboo-Code/QuietNext-Android>
- 下载：<https://github.com/Luziboo-Code/QuietNext-Android/releases/latest>

## 构建

构建需要 JDK 17、Android SDK（Platform 35、Build-Tools 35.0.0）与 Gradle 8.9；`local.properties` 中的 `sdk.dir` 指向本机 SDK。

```powershell
$env:JAVA_HOME = '<JDK 17 路径>'
$env:ANDROID_HOME = '<Android SDK 路径>'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME

# 单元测试
.\gradlew.bat :app:testDebugUnitTest --console=plain

# Debug APK
.\gradlew.bat :app:assembleDebug --console=plain

# 签名 Release APK（使用被忽略的 keystore.properties）
.\gradlew.bat :app:assembleRelease --console=plain
```

输出：

- Debug：`app/build/outputs/apk/debug/app-debug.apk`
- Release：`app/build/outputs/apk/release/app-release.apk`
- 已复制发布包：`dist/QuietNext-Android-1.3.1-release.apk`

Release 签名使用本地生成的 `keystore/quietnext-release.jks`（别名 `quietnext`），凭据保存在 `keystore.properties`；两者均不会提交到 Git，请妥善保存，后续更新必须使用同一密钥签名。

## 安装与测试

```powershell
adb devices -l
adb install -r 'dist\QuietNext-Android-1.3.1-release.apk'
adb shell am start -n com.quietnext.android/com.quietnext.android.MainActivity
```

已在 MuMu Android 15 模拟器（Android 15、900×1600、320dpi）完成竖屏/横屏与核心页面回归；1.3.0 验证了 EPUB 云端拉取、阅读器目录跳转与进度同步、EPUB 重命名/移动同步（manifest `moves`）、主页「我的图书」与插件面板；1.3.1 验证了侧栏「我的文档」不显示 EPUB、主页顶栏「每日」位于扩展按钮旁、重复文档对话框的剔除新/旧文件选择及数据库结果。

## 数据与隐私

- 资料库位于应用私有目录 `files/QuietNext`（数据库、附件、EPUB、备份、技能文件）；卸载应用会删除这些数据。
- 请定期在 **设置 › 文档库 › 导出资料库备份** 保存 `.qnbackup`。
- 网络仅在用户主动使用 AI、同步、网页书签抓取或 B 站字幕插件时发起；没有账号、广告、分析或遥测 SDK。
- 权限：`INTERNET`、`POST_NOTIFICATIONS`（日历提醒）、`RECEIVE_BOOT_COMPLETED`（重启恢复提醒）。不申请存储权限，导入导出通过系统文件选择器。

## 已知限制

- 界面仅简体中文（设置与欢迎页已标注；多语言为后续计划）。
- 富文本为 Markdown 块编辑 + 渲染阅读模式，非逐段内联样式编辑。
- LaTeX 公式以可读文本呈现，未集成完整排版引擎。
- Office 预览依赖外部应用；PDF 仅预览第一页；Word 导出支持标题/段落/列表/引用/代码/表格/链接与图片占位文字，不嵌入 EPUB/复杂排版对象。
- 同步仅提供 Windows 兼容逐文件模式，读写与桌面版共用的 `.xml`/`.md`/`.excalidraw`/`.epub`、文件夹、`.assets`、`.quiet/index.json`、`.quiet/calendar.json`、`.quiet/review.json`、`.quiet/exams.json` 与 `.quietnext-sync/manifest.json`；日历事件、复习卡片/日志与试卷成绩按条目合并并写入 Windows 兼容 JSON；文件移动/重命名通过 manifest `moves` 传播；WebDAV 目录创建使用原生 `MKCOL` 请求；其他云端文件（包括 Windows `.sqlite` 数据表）原样保留。Android 数据表与加密文档不参与同步；XML 中的内嵌画板/数据表在 Android 以占位提示显示，Android 编辑后的 XML 会按标准 DocxXML 重新序列化（常用块与样式保留，复杂桌面特效可能简化）。同步与自动同步在应用级后台作用域执行，返回主页或切到后台（应用进程存活期间）仍会继续；自动同步每 5 分钟执行，启用时立即执行一次。同步显示分步进度与当前文件；文件哈希与 Windows 桌面版一致（Rust `DefaultHasher` / SipHash-1-3，64 KiB 分块 + 8 字节小端长度前缀），正确解析、比较并写回无符号 64 位 manifest `hash`；云端清单/附件/文档按 manifest 元数据与本地同步状态增量读取；附件直接流式下载到磁盘，支持 HTTP Range 断点续传；`.assets/thumbs/` 为 Windows 端预览缩略图缓存，Android 保留 manifest 条目但不下载；文档先下载并写入本地资料库，附件随后下载并在进度中显示实时速度与剩余时间；上传与下载 6 路并发、复用 HTTP 长连接；连接超时 20 秒、读取超时 180 秒、整体 60 分钟超时。已用本地 HTTP S3/WebDAV 模拟服务与真实 MinIO 桶（约 223 MB / 1705 对象，使用隔离测试前缀）验证签名、中文路径、双向同步、未变化同步 0 文件传输、单项远端/本地变更单文件传输、上传 manifest 无符号哈希写回、日历/复习文件拉取与回写、EPUB 拉取/进度只回写索引/移动重命名、断线自动重试；未在正式资料库上执行写入测试。
- AI 需用户填入自己的 OpenAI 兼容接口、模型与密钥；服务商预设和自定义配置已实现，但未用真实付费密钥验证长文本生成；B 站字幕插件需登录 Cookie，未用真实账号端到端验证。
- 画板为 Excalidraw 兼容子集，复杂分组、绑定箭头等高级特性不保证无损往返。
- EPUB 阅读器支持常见 EPUB2/EPUB3 文本/目录/阅读设置，不渲染 EPUB 内嵌图片资源（以 `[图片：说明]` 文本占位），不支持固定版式/DRM EPUB；桌面快捷键与悬停展开类交互在 Android 上以触控按钮/面板等价实现。
- 自定义 CSS 主题文件导入、完整桌面快捷键映射、Windows 日历的农历/节假日显示未实现。

## 文档

- [产品规格](docs/PRODUCT_SPEC.md)
- [UX / 响应式规范](docs/UX_SPEC.md)
- [架构与数据设计](docs/ARCHITECTURE.md)

## 参考与许可

功能与界面参考 `C:\Users\96302\Documents\QuietNext-src`（MIT）。部分图标、字体与品牌资源可能受其原始许可约束；本工程用于本地功能实现与验证，再分发前请确认相关资产许可。
