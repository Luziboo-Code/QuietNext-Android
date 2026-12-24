# QuietNext Android

本地优先、离线可用的 Android 多维笔记与知识库，参照 QuietNext Windows 版的功能与视觉设计实现。

- **应用 ID**：`com.quietnext.android`
- **版本**：1.2.0
- **最低系统**：Android 8.0（API 26）；`compileSdk/targetSdk = 35`
- **技术栈**：Kotlin、Jetpack Compose、Material 3、Room、Navigation Compose、Coil

## 功能概览

- **文档**：打开文档默认进入阅读模式，可切换编辑；Markdown 块编辑 + 实时阅读渲染；标题、粗体/斜体/下划线/删除线/高亮/行内代码、文字颜色、引用/提示块、列表/待办、代码块、表格、公式、图片/附件/网页书签、文档引用、子文档；查找替换、目录、模板、批注、版本历史、回收站、评分/收藏/置顶、图标封面、复制、移动、加密、导出（MD/HTML/TXT/PDF）、打印、分屏编辑。
- **多维表格**：表格 / 看板 / 画廊 / 时间轴四视图；文本、数字、单选、多选、日期、复选框、人员、链接、评分字段；筛选、排序、分组、行颜色、统计；CSV 导入/导出。
- **画板**：矩形、菱形、椭圆、箭头、直线、自由绘制、文字、便签、分区、图片、橡皮擦；选择/移动/缩放手柄；双指缩放平移；样式（线条色/填充色/线宽/字号）；撤销重做；Excalidraw 导入导出。
- **复习**：与桌面版共用的 `.quiet/review.json` / `.quiet/exams.json` 双向同步；问答/填空/单选/多选/判断五种题型、卡片增删改、全部/待复习/新卡片筛选、顺序/随机队列、FSRS 风格四档评分调度、今日统计与记忆率、试卷模式与历史成绩、AI 生成卡片（从所选文档生成，生成后预览再加入）、复习设置（每日新卡片/上限/目标记忆率/试卷题量）。
- **日历与每日**：与桌面版共用的 `.quiet/calendar.json` 双向同步（按事件合并）；月/周/日视图、全部/未完成/已完成筛选、活动内容/备注/全天/结束时间/颜色/提醒、活动创建/编辑/完成/删除、批量删除、日期时间选择、提醒偏移、到期系统通知、CSV/日期文本/JSON 导入与 CSV 导出；每日一句/每日一篇；随机打开。
- **组织**：多级真实文件夹、拖动式排序入口（上移/下移/移动）、收藏/评分/最近阅读、全文搜索、重复文档检查、回收站。
- **安全与同步**：AES-256-GCM 文档/文件夹加密；Android Keystore 保护设置密钥；`.qnbackup` 本地备份恢复；WebDAV / S3（SigV4，path-style 与 AWS 虚拟主机风格）**Windows 兼容逐文件同步**，直接读写桌面版云端目录（`.xml` DocxXML / `.md` / `.excalidraw`、`.assets`、`.quiet/index.json`、`.quiet/calendar.json`、`.quiet/review.json`、`.quiet/exams.json`、`.quietnext-sync/manifest.json`）；支持自建 `http://` / `https://` 端点（公网建议 HTTPS）；支持返回主页/切到后台继续同步与应用级自动同步；同步显示分步进度；使用与桌面版一致的 SipHash-1-3（Rust `DefaultHasher`）文件哈希并保留无符号 64 位 manifest hash；云端清单/附件/文档读取与上传 6 路并发、复用 HTTP 长连接，按 manifest 与本地状态增量同步（未变化文档/附件不重复传输，本地附件与 manifest 哈希一致时跳过下载且不读入内存，附件直接流式写入磁盘并支持 HTTP Range 断点续传，跳过 Windows 端 `.assets/thumbs/` 预览缩略图缓存；文档先同步写入本地（可立即阅读），附件随后下载并显示实时速度与剩余时间）；OpenAI 兼容 AI 助手与 SKILL.md 技能。
- **适配**：竖屏/横屏、手机/平板宽度自适应；48dp 触控目标；浅色/深色/跟随系统；4 套文档主题、侧栏颜色、图标色开关与字号调节。
- **图标与品牌**：启动图标与欢迎页/侧栏品牌标识使用原版 `app-icon.png`；界面导航、编辑器工具栏与画板工具栏均使用 Windows 原版 SVG 图标转换的 VectorDrawable（`scripts/convert_windows_icons.py`），不再使用 Material 图标。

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
- 已复制发布包：`dist/QuietNext-Android-1.2.0-release.apk`

Release 签名使用本地生成的 `keystore/quietnext-release.jks`（别名 `quietnext`），凭据保存在 `keystore.properties`；两者均不会提交到 Git，请妥善保存，后续更新必须使用同一密钥签名。

## 安装与测试

```powershell
adb devices -l
adb install -r 'dist\QuietNext-Android-1.2.0-release.apk'
adb shell am start -n com.quietnext.android/com.quietnext.android.MainActivity
```

已在 MuMu Android 15 模拟器（Android 15、900×1600、320dpi）完成竖屏/横屏与核心页面回归。

## 数据与隐私

- 资料库位于应用私有目录 `files/QuietNext`（数据库、附件、备份、技能文件）；卸载应用会删除这些数据。
- 请定期在 **设置 › 文档库 › 导出资料库备份** 保存 `.qnbackup`。
- 网络仅在用户主动使用 AI、同步或网页书签抓取时发起；没有账号、广告、分析或遥测 SDK。
- 权限：`INTERNET`、`POST_NOTIFICATIONS`（日历提醒）、`RECEIVE_BOOT_COMPLETED`（重启恢复提醒）。不申请存储权限，导入导出通过系统文件选择器。

## 已知限制

- 界面仅简体中文（设置与欢迎页已标注；多语言为后续计划）。
- 富文本为 Markdown 块编辑 + 渲染阅读模式，非逐段内联样式编辑。
- LaTeX 公式以可读文本呈现，未集成完整排版引擎。
- Office 预览依赖外部应用；PDF 仅预览第一页。
- 同步仅提供 Windows 兼容逐文件模式，读写与桌面版共用的 `.xml`/`.md`/`.excalidraw`、文件夹、`.assets`、`.quiet/index.json`、`.quiet/calendar.json`、`.quiet/review.json`、`.quiet/exams.json` 与 `.quietnext-sync/manifest.json`；日历事件、复习卡片/日志与试卷成绩按条目合并并写入 Windows 兼容 JSON；WebDAV 目录创建改为原生 `MKCOL` 请求（Android HttpURLConnection 不支持 MKCOL）；其他云端文件（包括 Windows `.sqlite` 数据表）原样保留。Android 数据表与加密文档不参与同步；XML 中的内嵌画板/数据表在 Android 以占位提示显示，Android 编辑后的 XML 会按标准 DocxXML 重新序列化（常用块与样式保留，复杂桌面特效可能简化）。同步与自动同步在应用级后台作用域执行，返回主页或切到后台（应用进程存活期间）仍会继续；自动同步每 5 分钟执行，启用时立即执行一次。同步显示分步进度；文件哈希与 Windows 桌面版一致（Rust `DefaultHasher` / SipHash-1-3，64 KiB 分块 + 8 字节小端长度前缀），正确解析、比较并写回无符号 64 位 manifest `hash`（避免 `Long` 溢出与精度丢失）；云端清单/附件/文档按 manifest 元数据与本地同步状态增量读取（未变化不下载，本地附件与 manifest 哈希一致直接跳过），附件直接流式下载到磁盘且不把全部附件读入内存，支持 HTTP Range 断点续传；`.assets/thumbs/` 仅为 Windows 端文件预览缩略图缓存（真实库中约 45 MB / 43 个文件），Android 不使用，同步时保留 manifest 条目但不下载；文档先下载并写入本地资料库，可立即阅读，附件随后下载并在进度中显示实时速度与剩余时间；上传与下载 6 路并发、复用 HTTP 长连接；连接中断/重置/瞬时超时自动重试最多 2 次；连接超时 20 秒、读取超时 180 秒、整体 60 分钟超时；同步时只更新变化的本地数据库与附件，不整库重写附件、不再自动生成整库备份，网络或权限错误会立即停止并提示。已用本地 HTTP S3/WebDAV 兼容模拟服务与真实 MinIO 桶（约 223 MB / 1705 对象，使用隔离测试前缀）验证签名、中文路径、双向同步、未变化同步 0 文件传输、单项远端/本地变更单文件传输、上传 manifest 无符号哈希写回、日历/复习文件拉取与回写、断线自动重试；该真实服务器总带宽约 120 KB/s，首轮全量附件（约 188 MB）仍受链路速度限制，后续增量同步只传变化文件。未在正式资料库上执行写入测试。
- AI 需用户填入自己的 OpenAI 兼容接口、模型与密钥；未做真实凭据验证。
- 画板为 Excalidraw 兼容子集，复杂分组、绑定箭头等高级特性不保证无损往返。
- 自定义 CSS 主题文件导入、完整桌面快捷键映射与 Windows 日历的农历/节假日显示未实现。

## 文档

- [产品规格](docs/PRODUCT_SPEC.md)
- [UX / 响应式规范](docs/UX_SPEC.md)
- [架构与数据设计](docs/ARCHITECTURE.md)

## 参考与许可

功能与界面参考 `C:\Users\96302\Documents\QuietNext-src`（MIT）。部分图标、字体与品牌资源可能受其原始许可约束；本工程用于本地功能实现与验证，再分发前请确认相关资产许可。
