# 架构与数据设计

## 1. 技术栈

- Kotlin 2.0.21 / AGP 8.7.3 / Gradle 8.9
- Jetpack Compose（BOM 2024.12.01）+ Material 3 + Navigation Compose 2.8.5
- Room 2.6.1（KSP 2.0.21-1.0.28）
- Coil 2.7.0（本地/远程图片）
- 单 Activity、单 `app` 模块；无 Hilt、无网络框架、无遥测

## 2. 目录

```text
app/src/main/java/com/quietnext/android/
  AppContainer.kt / QuietNextApp.kt   依赖容器与初始化（种子资料、通知渠道、自动同步循环）
  MainActivity.kt                      edge-to-edge 入口
  core/ Theme.kt, CommonUi.kt          设计系统、颜色/排版、通用组件
  data/
    Models.kt, AppDatabase.kt          Room 实体与 DAO
    QuietRepository.kt                 文档/文件夹/搜索/历史/评论/加密/备份/事件/导入
    Crypto.kt                          AES-256-GCM + PBKDF2
    SecureSecretStore.kt               Android Keystore 加密设置密钥
    SettingsStore.kt                   SharedPreferences + StateFlow
    AppPaths.kt                        files/QuietNext 路径与 SAF 资产复制
    MarkdownParser.kt                  Markdown 块/内联解析、HTML 导出、每日选择
    TableCodec.kt                      多维表格模型、JSON、筛选/排序/分组/统计、CSV
    BoardCodec.kt                      画板模型、JSON、Excalidraw 往返
    BackupCodec.kt                     .qnbackup ZIP、合并与冲突
    RemoteStorage.kt                   S3 目标、SyncManager（仅 Windows 兼容同步）
WindowsRemote.kt                   任意对象读写（WebDAV/S3），供 Windows 逐文件同步
WindowsFormat.kt                   Windows 文件名、DocxXML⇄Markdown、附件链接、Excalidraw 转换
WindowsSync.kt                     Windows 兼容逐文件同步引擎、索引/清单、增量状态
SyncCoordinator.kt                 应用级同步调度、防并发、后台自动同步循环
    AwsV4Signer.kt                     AWS Signature V4
    AiClient.kt                        OpenAI 兼容 Chat Completions、自动续写、技能提示
    ExportManager.kt / PdfExporter.kt / DocxExporter.kt  导出 MD/HTML/TXT/PDF/DOCX/CSV/Excalidraw、系统打印
    ImportUtils.kt / BookmarkFetcher.kt / BookmarksImport.kt 导入转换、网页书签抓取、浏览器书签 HTML/JSON 与视频站识别
    EpubParser.kt / EpubLayout.kt      EPUB ZIP/OPF/NCX/Nav/XHTML 解析与分页布局
    AiProviders.kt / AiDocsParser.kt   服务商预设/自定义配置/按接口密钥与多文档回复解析
    CalendarSearch.kt / Plugins.kt     日历搜索/正则与 B 站字幕插件（WBI 签名、Cookie、字幕生成）
    DuplicatePolicy.kt                重复文档剔除策略（保留最早/保留最新）
  reminder/Reminder.kt                 AlarmManager 调度、通知、开机恢复
  ui/                                  Compose 页面与 ViewModel
docs/                                  产品、UX、架构文档
```

## 3. 状态与数据流

- 主页：`HomeViewModel` 持有列表 Flow 与 UI 状态（当前文件夹、标签、视图、排序、展开、批量选择）；一次性导航/提示事件通过 `SharedFlow<HomeEvent>`。
- 编辑/表格/画板：各自 ViewModel 持有草稿/模型、保存状态与撤销栈，`StateFlow` 暴露文档/模型；保存统一经 `QuietRepository.saveDocument(..., snapshot=...)`。
- 页面级单次操作（移动、加密、导入、导出）由 Composable 协程调用 Repository / Manager 或 ViewModel 的挂起函数；跨页面跳转由 Navigation Compose 处理。
- 写操作在 `Dispatchers.IO` 的仓库挂起函数中执行；Room 多表变更加事务。

## 4. 持久化

### Room 表（version 1）

| 表 | 关键字段 |
|---|---|
| `folders` | id, name, parentId, sortOrder, locked, lockVerifier |
| `documents` | id, title, folderId, parentId, kind, content, icon, cover, favorite, pinned, rating, createdAt, updatedAt, lastOpenedAt, deletedAt, encrypted, excerpt, wordCount, reminderAt |
| `comments` | id, documentId, quote, body, createdAt |
| `versions` | id, documentId, title, content, label, createdAt |
| `events` | id, title, note, startAt, endAt, allDay, reminderAt, documentId, color, completed |
| `templates` | id, name, content |
| `ai_messages` | id, documentId, role, content, createdAt |

- 文档 `kind`: `DOC` / `MARKDOWN`（Markdown 正文）、`TABLE`（多维表格 JSON）、`BOARD`（画板 JSON 或 Excalidraw 兼容 JSON）。
- 附件与导入资源保存于应用私有 `files/QuietNext/assets`；备份保存在 `files/QuietNext/backups`。
- 卸载应用会删除 Room 数据库和 `files/QuietNext` 私有目录；因此应用提供 `.qnbackup` 导出/恢复。
- 暂未提供 Room 迁移，因为 schema v1 为初始版本；未来变更必须新增 Migration，不要使用 destructive migration。

### 备份格式 `.qnbackup`

ZIP 文件：

- `manifest.json`：`format=quietnext-backup`, `version=1`, `exportedAt`，以及 folders、documents、comments、versions、events、templates、aiMessages 数组。
- `assets/<相对名>`：附件原文件。

导入校验：ZIP 条目上限（总 512MB/条目 128MB）、资产文件名禁止路径穿越、版本 ≤1；先自动写本地 pre-restore 备份；校验并清理失效引用；Room 事务清空并写入；资产先写 staging 再替换。错误不会静默覆盖当前资料库。

### 加密

- 文档内容与历史版本：AES-256-GCM，PBKDF2WithHmacSHA256（120k 迭代，随机 16B 盐，12B IV），格式 `QN1:<b64 salt>:<b64 iv>:<b64 cipher>`。
- 历史版本与正文同步加密/解密；失败密码抛出 AEAD 错误。
- 文件夹：对子树内所有未加密文档/版本加密，写 `lockVerifier = encrypt("quietnext-folder-check-v1", password)`；解锁校验后批量解密并清锁。若子树存在已加密文档则拒绝整夹加密，防止混合密码。
- 设置密钥（统一密码、AI 密钥、同步凭据）：Android Keystore AES/GCM 加密后存 SharedPreferences（`KS1:` 前缀），不写日志、不入源码。

## 5. 同步

- 仅提供 Windows 兼容逐文件目录同步（应用级 `SyncCoordinator` + 应用 `applicationScope`）：
  - 同步任务在应用级作用域执行，不随设置页销毁/返回主页/切到后台而取消；同一时间只允许一个同步任务；成功/失败/超时后都会清除忙碌状态并更新结果。
  - 自动同步循环随 `QuietNextApp` 进程启动，每 10 秒检查；开启自动同步且距上次同步 ≥5 分钟时执行双向同步，勾选自动同步时立即执行一次，失败后 5 分钟内不重复尝试。
  - 设置页同步状态来自 `SyncCoordinator.state`，支持跨页面继续执行、分步进度（读取清单/附件/下载文档/合并/上传/更新索引）与“最近结果”显示。
  - 增量同步：`windows-sync-state.json` 记录每个文档的远端元数据签名（路径+索引元信息+manifest 大小/修改时间/哈希）、附件 manifest 签名、Windows 文件哈希与本地文件 stamp；清单与状态一致时跳过文档/附件下载，本地附件与 manifest 大小/哈希一致时也跳过下载，stamp 未变的附件不读取文件内容；上传仅限本地有变化或云端缺失的对象。
  - EPUB 与移动同步：`.epub` 作为根目录文档参与逐文件同步；`WinMeta` 增加 `epub_chapter`/`epub_start`，非 EPUB 文档保持原 canonical/fingerprint 以兼容旧同步状态。远端 EPUB 仅在本地文件不存在或 manifest 哈希不匹配时下载；阅读进度变化时仅更新 `.quiet/index.json`，EPUB 字节未变时跳过文件 PUT。manifest `moves` 记录旧路径→新路径：本地改名/移动删除旧云文件并写入 `moves`，另一端同步时按 `state.docs[oldPath]` 找到文档并把标题/文件夹更新为新路径，再以新路径写入状态；旧路径重新出现或目标不存在时清理 move 记录。下载/上传进度包含当前文件名。
  - 日历/复习同步：`.quiet/calendar.json`、`.quiet/review.json`、`.quiet/exams.json` 纳入同步；`QuietSync.kt` 定义与桌面版逐字段兼容的 JSON 模型与转换（日历颜色 0–5、reminder_before、all_day、content/notes；复习 kind/state/options/correct/source/explain/调度字段与日志/试卷记录）。`windows-sync-state.json` 的 `quietFiles` 保存本地哈希、远端 manifest 签名与按条目 ID 的基线指纹；双向同步按条目比较本地/远端/基线变化，支持冲突策略（保留双方产生冲突副本）、删除传播、日志与试卷记录并集，manifest 记录同步后用 WindowsHash 更新；首次同步与 Windows 合并而不是覆盖。日历变更应用到 Room（迁移 v1→v2 增加 details 列）并重排提醒；复习/试卷写入 `files/QuietNext/.quiet/*.json`。
  - WebDAV 目录创建：Android `HttpURLConnection` 不支持 `MKCOL`，WebDAV 上传前通过原始 Socket/SSLSocket 发送带 Basic Auth 的 `MKCOL` 请求（20s 连接、30s 读取），然后正常 PUT。
  - 大附件处理：不再通过 `buildArchive()` 把全部本地附件读入内存；下载使用 `WindowsObjectStore.getToFile` 直接流式写入 `files/QuietNext/assets` 临时文件并原子替换，支持 HTTP Range 断点续传；上传按需逐个读取；同步后调用 `importSyncedLibrary` 仅更新数据库，不重写全部附件、不生成整库自动备份；本机独有文档/附件保留。
  - 首轮体验：先下载文档并写入资料库（界面可立即浏览），再流式下载缺失附件；进度显示附件数量、MB、实时速度与剩余时间；上传本地/覆盖云端动作不会下载仅远端存在的附件；`.assets/thumbs/` 是 Windows 端预览缩略图缓存，Android 保留其 manifest 条目但不下载。
  - 哈希兼容：`WindowsHash` 实现 Rust `DefaultHasher`（SipHash-1-3 零密钥），按 64 KiB 分块先写入 8 字节小端长度再写入块数据；manifest 原始 JSON 在解析前把超大 `hash` 数字转成字符串避免 Android `JSONObject` 的 double 精度丢失，写回时用 `BigInteger` 输出未加引号的无符号 64 位数字，并保留所有原有条目（含 `.quiet` 与 moves）。
  - 网络性能与可靠性：对象连接超时 20 秒、读取超时 180 秒，整体同步 60 分钟超时；HTTP 请求成功后不主动 `disconnect`，复用长连接；云端清单并行读取，附件/文档下载与上传使用 worker 池（6 路）；瞬时连接中断/重置/超时自动重试最多 2 次（大附件用 Range 续传）；非 404 的网络/权限异常直接中止并反馈。
- Windows 兼容远端：
  - 前缀（S3 与桌面版 `prefix` 一致，留空为根；WebDAV 直接使用目录 URL 为根）。
  - 文档：`<title>.xml`（DocxXML）↔ Android Markdown（`WindowsFormat` 转换）；`.md`/`.markdown`/`.mdown` 直接同步；`.excalidraw` 经 `BoardCodec` 转换。
  - 目录：真实文件夹路径；空文件夹通过 `.quiet/index.json` 中带 `/` 的条目保留。
  - 附件：`.assets/**` 与 Android 扁平资产目录按哈希安全名映射，文档中的 `.assets/...` 相对路径与 `asset://` 链接双向改写。
  - 元数据：`.quiet/index.json`（id/created/modified/pinned/starred/rating/order/root_order）；保留未知字段与未知文件。
  - 同步清单：`.quietnext-sync/manifest.json`（version/updated/files: size/modified/hash，hash 为无符号 64 位整数）；保留未知文件条目与 `moves`；只改写发生变化的条目。
  - 本地增量状态：`files/QuietNext/windows-sync-state.json`（每篇文档本地/远端指纹与远端元数据签名、文件夹路径、资产映射、附件 manifest 签名、Windows 哈希与本地 stamp）。
  - 双向合并：按文档 ID + 本地上次指纹/远端指纹判定变更；冲突策略沿用保留双方/本机/云端/较新；支持覆盖本地/云端、下载合并、上传。
  - 不兼容项：Windows `.sqlite` 数据表文件原样保留但不导入；Android `TABLE` 与加密文档跳过；XML 内嵌白板/数据表以占位显示。
- WebDAV：Basic Auth（用户名/密码），MKCOL 确保前缀目录，PUT/GET/DELETE 任意相对路径对象。
- S3：HTTP PUT/GET/DELETE 对象，AWS Signature V4（host、x-amz-content-sha256、x-amz-date、Authorization）；自建 endpoint / MinIO 使用 path-style，AWS 主机使用 virtual-hosted-style；支持自定义 endpoint / region / bucket；404 区分 NoSuchBucket 与对象不存在。
- 下载/覆盖本地缺少 Windows 同步目录时抛出专用提示（包含远端路径），设置页提供“上传本地”一键动作；首次同步引导使用上传或双向同步。
- 冲突策略（保留双方/本机/云端/较新）在文档指纹双方均变化时生效；保留双方时保留本地并生成「（冲突副本）」。
- 覆盖云端/本地与下载操作前确认；同步不再自动生成整库备份（避免每次重写大附件），本机独有文档/附件保留；手动导出 `.qnbackup` 与恢复备份功能仍保留。
- 自动同步：SyncCoordinator 在应用进程存活期间每 10 秒检查一次，距上次成功同步 ≥5 分钟时执行双向同步；失败后 5 分钟内不重复尝试。

## 6. AI、阅读、插件与提醒

- AI：`AiProviders` 提供 12 个服务商预设、用户自定义配置与按接口归一化保存的密钥；`SettingsStore` 将旧版单一 `aiKey` 迁移到 `aiKeys[base]`，密钥仍由 Android Keystore 加密。AI 面板支持文档/文件夹树搜索与多选，整体模式注入按篇 40,000 / 总计 120,000 字符截断的材料，分别模式逐篇请求并写回；回复通过 `AiDocsParser`（`docs` JSON 或 `## 标题` 分节）支持「整体替换当前文档」与「分别替换所选」。请求读取超时 300 秒。
- EPUB：Room `documents` v3 增加 `epubChapter` / `epubStart`；EPUB 文件按文档 ID 原样保存在 `files/QuietNext/epubs/<id>.epub`，同时进入 `.qnbackup` 的 `epubs/`。`EpubParser` 支持 stored/deflated ZIP、container/OPF/manifest/spine、nav/NCX/标题回退目录、锚点定位与标题/段落/引用/列表/代码/分隔/图片占位块；`EpubLayout` 按字号/行距/段距/页面尺寸分页，`ReadingScreen` 提供搜索/排序/全部与最近阅读/封面网格，`EpubReaderScreen` 提供目录、单双页、主题、字体设置、进度恢复、分屏笔记与 AI 总结/提炼。
- 插件：`Plugins` 实现内置 B 站字幕插件，包含短链/BV/av 解析、WBI mixin key 与 `w_rid` MD5 签名、分P 字幕选择（优先人工中文）、Cookie 归一化与 Markdown 生成；`biliCookie` 在 SharedPreferences 中经 Keystore 加密，仅存本机；设置 › 插件与主页插件弹窗共享 `PluginsPanel`，生成的新文档进入本地库并参与同步。
- 提醒：仍由 `ReminderScheduler` 调度；日历导入与同步后重排提醒。

## 6.1 历史与兼容

- AI：`AiClient` 使用 `HttpURLConnection` 调用 `${endpoint}/chat/completions`，非流式；`finish_reason=length` 时最多自动续写 2 次。可注入资料库 `skills/*.md` 内容到系统提示。失败信息显示在面板，不记录密钥。
- 提醒：`AlarmManager`（能精确调度时使用 `setExactAndAllowWhileIdle`，否则 `setAndAllowWhileIdle`）+ `PendingIntent`；`ReminderReceiver` 发通知并点击打开日历；`BootReceiver` 在重启/应用更新后重排；Android 13+ 通知权限在用户操作时请求。

## 7. 测试

- JVM 单元测试：`CryptoTest`、`MarkdownParserTest`、`TableCodecTest`、`BoardCodecTest`、`MarkdownEditingTest`、`ImportUtilsTest`、`BackupCodecTest`、`InitialSeedPolicyTest`、`RemoteStorageTest`、`WindowsFormatTest`、`WindowsHashTest`、`QuietSyncTest`、`ReviewRulesTest`、`ReviewAiTest`、`CalendarTransferTest`、`EpubParserTest`、`EpubLayoutTest`、`EpubBackupTest`、`AiProvidersTest`、`AiDocsParserTest`、`BookmarksImportTest`、`CalendarSearchTest`、`DocxExporterTest`、`PluginsTest`（共 74 项）。
- 运行：`:app:testDebugUnitTest`。
- 手工验证：MuMu（Android 15，900×1600@320dpi）竖屏与横屏，覆盖欢迎页、主页/侧栏、编辑器读写与键盘输入、表格四视图、画板绘制/拖动/撤销、日历、设置与主题切换、Release 版核心页面。S3 使用本地 HTTP S3 兼容模拟服务验证 SigV4 上传/下载/双向同步与空云端提示-一键上传；Windows 兼容同步使用原版示例库（14 篇文档、2 个文件夹、7 个附件）验证云端拉取、Android 编辑回写 DocxXML、Android 新文档写成 `.md`、Windows 修改回传、`.assets` 链接映射，以及点击同步后返回主页仍继续完成、主页自动同步触发、分步进度显示、云端不可达快速失败并恢复按钮、未变化同步 0 文件传输、单个远端文档/附件变更仅传输单文件、本地附件变更仅上传单文件、模拟连接中断后自动重试成功；真实 MinIO 桶（约 223 MB / 1705 对象）以隔离测试前缀 `__qn_android_test__/` 验证非 ASCII 路径 SigV4 下载、真实 manifest 无符号哈希解析与本地附件哈希匹配、双边增量 0/0、单文档远端变更仅下载 1 篇、Android 上传后 manifest 全为无引号整数且逐文件 Windows `DefaultHasher` 验算一致；测试对象均已清理，正式资料库未写入；本地 WebDAV 模拟进一步验证文档先写入主页（附件延迟期间即可看到文档）、`.assets/thumbs/` 不被请求、附件下载进度显示；WebDAV 模拟验证 `.quiet/calendar.json` / `.quiet/review.json` 拉取到日历与复习页面、复习答题/试卷评分写回、本地新建日历活动与 `exams.json` 合并上传并更新 manifest 哈希、稳态同步无写入、WebDAV MKCOL 目录创建；真机验证打开文档默认阅读模式；1.3.1 模拟器验证侧栏「我的文档」排除 EPUB、主页顶栏「每日」位于插件/扩展按钮旁、重复项对话框选择剔除旧文件后保留最新副本并移入旧副本到回收站；1.3.0 本地 WebDAV 模拟验证 EPUB 拉取到阅读库并打开、目录跳转与进度还原、翻页仅 PUT `.quiet/index.json`（`epub_chapter` 更新、EPUB 不重传）、本地改名生成 manifest `moves`/删除旧文件/上传新路径，以及远端 `moves` 将本机书名更新为新路径；真机验证主页「我的图书」标签、插件面板与 AI 面板；真实 AI/B 站账号凭据未配置。
