## 126.22
- 修复旧版桌面组合组件升级后点击无反应的问题：普通主界面恢复时，首次执行一次旧组合组件外层 RemoteViews、RemoteAdapter 与 PendingIntentTemplate 的整体重新绑定；同时提升集合 Service Intent 的绑定版本，确保旧 Adapter 身份失效并重新创建；仅对已存在的多习惯组合组件执行，不要求用户删除或重新创建。
- 区分“集合数据刷新”和“外层点击模板重新绑定”：首次兼容迁移前不再仅依赖 notifyAppWidgetViewDataChanged；迁移成功后恢复日常轻量数据刷新，避免每次返回主界面都重建组合组件。
- 为迁移过程增加独立状态标记和诊断日志；任一组件类型枚举或重绑请求失败时不写入完成标记，后续返回主界面可再次尝试。
- 保留126.21的习惯ID映射、混合数值/布尔打卡分流、历史组合组件点击模板及现有精准数据刷新逻辑；不改数据库记录和普通单项组件行为。

## 126.21
- 修复组合组件 RemoteViewsFactory 长期持有旧 HABIT_IDS 快照的问题：每次集合数据刷新时重新读取当前组件实例保存的习惯 ID，保持旧组合组件与当前配置一致；过滤无效/重复 ID，避免旧卡片身份与位置错配。
- 修复旧版单个 Long 习惯 ID 偏好只读兼容、未完成迁移的问题：读取旧格式时立即写回 LongArray；同时将无效或重复 ID 的清理结果持久化，避免同一组件反复读取不一致的映射格式。
- 修复桌面删除组件时，如果其关联习惯已不存在就跳过偏好清理的问题：无论组件对象能否成功构建，都按实际 AppWidget ID 清除该实例的习惯映射和显示配置，避免后续 ID 复用时继承旧配置。
- 补齐未打卡连续记录组合组件在常规命令刷新链路中的遗漏：将该 Provider 纳入打卡命令后的精准刷新、故障预检和集合 Adapter 类型映射，避免它只在特殊全量刷新时更新。
- 调整主界面普通 onResume 刷新策略：不再无条件重建全部桌面组件的 RemoteViews；组合组件改用轻量数据通知，单习惯组件保留轻量更新，跨逻辑日仍执行完整刷新。
- 补回普通 onResume 被优化跳过的组合组件安全刷新：恢复时只通知组合 Adapter 重新读取数据和持久化习惯 ID，不重新提交整张 RemoteViews；同时保留单习惯组件的轻量更新，避免旧组合长期不校正 ID。
- 修复组合打卡标记对数值习惯和布尔习惯共用单一点击模板造成的分流问题：改为由每张卡片传递习惯 ID、类型和日期，再交给专用接收器分派，避免混合组合中的布尔打卡被误送到数值编辑入口；补齐接收器 Manifest 注册。
- 修复 APK 升级后组合组件适配器未必重新绑定的问题：安装新版后的恢复任务强制重建组合组件 RemoteViews/RemoteAdapter，不再让“简易刷新”把旧适配器中的旧习惯 ID 快照保留下来；手机重启仍遵循用户选择的刷新模式。
- 完整备份恢复后强制重新绑定组合组件适配器，避免恢复数据库及本机组件映射后，桌面仍使用恢复前的习惯 ID 快照。
- 保留普通打卡时按习惯 ID 精准通知相关组合组件的数据刷新路径，不把日常每次打卡改成全量重建；未改变打卡记录、统计规则和数据库结构。

## 126.20
- 优化详情页返回时的重复计算：逻辑日期变化时由应用级刷新统一重算全部习惯；未跨逻辑日返回详情页时不再无条件重复执行当前习惯的完整派生数据重算。
- 合并同一帧内连续到达的主列表刷新请求，避免命令完成与页面恢复等场景重复构建整份习惯卡片状态；实际刷新仍读取最新筛选、排序、主题和习惯数据。
- 页面离开时取消尚未执行的延迟刷新，避免旧页面回调在生命周期结束后继续更新视图。
- 详情页在上一项/下一项之间切换时不再对目标习惯重复执行完整历史重算；目标习惯已由应用启动、逻辑日更新或数据变更命令维护派生数据，切换仅更换当前展示对象。
- 优化连续未打卡区间重算：直接使用区间查询已返回的记录值，避免对历史中的每一天再次执行同步数据查询；不改变 UNKNOWN、SKIP、NO 与手动打卡的区间判定规则。
- 保留应用启动、逻辑日切换及数据变更命令中的既有重算流程，不改变打卡数据、统计规则和数据库结构。

## 126.19
- 将参数中心中的日常自动刷新、安装新版后恢复、手机重启后恢复统一扩展为四种可选模式，并明确速度顺序：简易刷新（最快速）、完整刷新（快速）、故障刷新（稍慢）、重启刷新（最慢）。
- 四种模式统一调用原有 WidgetUpdater 组合组件刷新代码：简易刷新保留轻量数据通知；完整刷新重建组合组件 RemoteViews 与适配器；故障刷新在完整重绑前增加 Provider 实例归属预检，并对失败 Provider 重试；重启刷新在完整重绑后再次通知全部组合组件集合数据重新加载。
- 修复自动刷新只按“简易/非简易”二分执行的问题；日常刷新根据所选模式分派。安装新版和手机重启后的恢复任务不再强制把手机重启模式覆盖为完整刷新，而是读取各自保存的模式。
- 保留原有故障刷新详细诊断报告及重启刷新逐项恢复流程；不删除习惯数据、组件实例 ID、桌面位置、尺寸或用户配置。
- 尚需在 Android 10/华为桌面设备上验证实际显示与启动器适配器恢复情况；应用侧更新请求成功不等于启动器最终绘制成功。

## 126.18
- 修复安装新版后的完整组件恢复遗漏：在原有习惯组件、组合组件、大字钟、快捷时钟、时间记录、批量添加、图片快捷、未打卡、天气组件恢复基础上，补充长亮桌面组件的重建。
- 参数中心“安装新版后恢复”说明明确完整刷新范围；选择“完整刷新”后，等待设置的延迟时间，再执行完整组件重建，无需手动再次刷新。
- 保留“简易刷新/完整刷新”选项语义，不修改日常自动刷新和手机重启后的设置。

## 126.17
- 修复网盘管理全选状态与列表项目复选框不同步的问题：全选时逐项显示勾选，取消全选时逐项清除勾选。
- 单独勾选或取消项目时，列表项目与顶部全选框双向同步；仅作用于当前目录，不递归进入子目录。

## 126.16
- 网盘文件管理增加“全选当前目录”复选框，可一键选中或取消当前目录全部项目；单项勾选会同步更新全选状态，批量删除沿用原有确认与删除流程。
- 全选范围仅限当前显示目录，不递归选中子目录内容，降低误操作风险。

## 126.15
- 新增 WebDAV 网盘文件管理入口：在测试连接右侧并排显示金黄色“网盘管理”按钮；支持目录浏览、实时刷新、新建文件夹、上传、下载、重命名、查看信息及带完整路径确认的文件/文件夹删除。
- 文件管理操作限制在配置的 HTTPS WebDAV 地址下，上传遇到同名文件时自动生成不冲突的名称；删除文件夹前明确提示递归删除其全部子项。
- 复用现有 WebDAV 连接池，避免文件管理和设置备份各自重复创建连接客户端。

## 126.14
- 优化习惯详情页的上一项/下一项导航数据构建：只生成经过原有筛选和排序后的可见习惯序列，不再为了导航重复构建首页完整卡片状态（分数、打卡区间、完成状态和备注）。
- 保留原有习惯筛选条件、分类顺序、主排序和次排序规则；增加测试，对全部主/次排序组合及多种筛选条件验证导航顺序与首页列表一致。
- 不改变习惯数据、打卡计算、数据库写入、桌面组件刷新或后台任务行为。

## 126.13
- 以126.12为基础继续进行稳定性优先的流畅度优化，目标覆盖冷启动、热启动、主界面及各功能页面打开、页面切换、滚动和点击响应。
- 本版本先进行启动与页面生命周期耗时定位，再依据测量结果实施低风险优化；不为追求速度改变数据库持久化语义、打卡计算正确性、组件恢复顺序或后台任务可靠性。
- 不把未经实测的数据写成性能提升结论；每项优化均需通过相关测试和构建验证，并重点保持 Android 10 兼容性。

## 126.12
- 本版本仅进行稳定性优先的整体性能优化，不新增或改动业务功能、界面、数据结构及同步规则。
- 优化组件诊断日志写入：由每条日志都读取并重写整份日志文件，改为追加写入；仅在超过保留条数时裁剪，减少高频组件刷新期间的同步文件 I/O。
- 关闭组件诊断记录时，不再为刷新调用额外创建 Throwable 和完整调用栈，减少不必要的对象分配。
- 主界面列表在恢复前台时若新旧展示状态完全相同，则跳过 RecyclerView 全量重绑，避免无变化时重复创建/绑定卡片；数据、排序、主题或筛选状态变化时仍按原逻辑刷新。
- 主列表状态发生变化时改用稳定 ID 的差异计算，仅更新新增、删除或内容变化的卡片/分类，避免一次打卡触发整张列表全量重绑；主题或打卡格数等全局展示参数变化时仍完整更新受影响项目。
- 构建主列表卡片状态时，对同一时间区间的打卡记录只遍历一次，同时生成打卡值、完成状态和备注列表，减少重复遍历。
- 将习惯卡片的手势识别器和触摸监听器移到 ViewHolder 创建时初始化，避免每次列表重绑都重复创建 GestureDetector 与监听器。
- 后续性能优化以实际测量和回归测试为依据，优先保护数据正确性、组件可靠性及 Android 10 兼容性。

## 126.10
- 加固桌面组件刷新稳定性：单个组件类型刷新失败不再中断后续组件刷新；逐类记录成功/失败；刷新完成回调在全部组件尝试后执行，并记录回调异常。
- 加固应用回到前台时的组件刷新：各组件类型独立执行，某一类异常不会阻断其余组件。
- 修正手动刷新未真正遵循“简易/完整”选项的问题：简易模式仅刷新组合组件数据，完整模式才重建组合组件视图与适配器。
- 加固安装新版及手机重启后的恢复任务：逐项记录核心组件和扩展组件的失败；任一刷新步骤失败时将恢复任务标记为需重试，不再把部分失败误记为全部成功。
- 保留原有组件实例 ID、桌面位置、尺寸和用户配置；不以删除重建组件作为恢复手段。

## 126.9
- 统一用户可见文件名：十字习惯标识改为数字 10；数据库导出、原版兼容导出、CSV、手动完整备份和新自动完整备份分别使用清晰用途标识。
- WebDAV 相关上传文件统一增加 WEB 标识，普通数据库使用 DB、双向同步使用 SYNC、完整备份使用 FULL、同步前安全副本使用 SAF、设置备份使用 SETTINGS。设备标识内部统一使用中划线（例如 HW-EVR-AL00）；原版兼容数据库使用 ORG 标识。
- 日期统一为六位 YYMMDD，时间统一为六位 HHMMSS；同一秒发生重名时追加 _01、_02 等两位序号。旧自动备份文件不纳入新格式的自动保留和清理规则。
- APK 文件名继续使用“十字习惯_内部版本号.apk”，本版内部开发版本号为 126.9。

## 123.7
- 修正完整备份恢复时设备本地桌面组件设置的过滤规则：不再假定 Android 小部件 ID 必须恰好为六位数；所有 `widget-数字-配置项` 实例键均不从源设备全局设置导入，避免覆盖目标设备组件绑定。
- 保留 123.6 的数据库和组件实例恢复逻辑，仅修正跨设备恢复中的本地偏好隔离。

## 123.6
- 修复完全备份跨设备恢复后，习惯类桌面小部件仍引用恢复前本机习惯 ID 而显示错误的问题。
- 将桌面组件实例配置与全局软件设置分开备份；恢复时把备份中的习惯选择和每组件显示设置映射到当前设备已有组件 ID，并清理多余实例的旧绑定。
- 完整恢复首次启动后，对习惯类桌面组件执行强制完整重绑与刷新。
\n# 123.5

- 完整备份云端下载列表改用与普通 WebDAV 下载相同的紧凑文件选择界面：文件名 13sp、信息 10sp、文件大小居中显示，底部红色“取消”、绿色“下载文件”、蓝色“下载同步”三个等宽按钮。
- “下载文件”仍按原逻辑下载并保存到本地备份目录；“下载同步”改为下载并校验完整 `.uhabitsbackup`，随后复用原有完整备份检查、确认、`prepareRestore`、安全副本和重启恢复流程，不走普通数据库导入器。
- 临时下载文件在取消、校验失败或恢复准备完成后清理；不改变完整备份格式、上传流程和普通数据/双向同步逻辑。

# 123.4

- 修复大字钟“显示本组悬浮时钟”无法正常显示的问题：改用明确的显示/隐藏服务指令，按当前模式和组别定位悬浮时钟，不再依赖切换状态指令。
- 点击显示前检查系统悬浮窗权限；未授权时直接引导到系统悬浮窗权限页面，并提示用户，不再静默启动后无显示。
- 隐藏操作在没有现成配置 ID 时，按当前模式和组别定位对应悬浮时钟，避免新建配置后按钮仍持有旧 ID 而无法隐藏。

# 123.3

- WebDAV 普通数据下载列表改为独立三按钮界面：取消、下载文件、下载同步；下载同步下载后交由主界面现有数据库导入器导入习惯和打卡记录。
- 数据双向同步只调整远端文件列表为紧凑布局，并在来源与修改时间之间显示文件大小；双向同步操作、按钮及后台逻辑保持不变。
- 完全备份下载与恢复流程不作修改。

# 123.2

- 将主界面打卡锁固定为标题右侧五个工具按钮中的第一个，紧挨标题并位于“＋”左侧。
- 锁定后直接拦截主列表打卡格和数值格的点击、长按；叉号不能再切换为钩号，也不能打开编辑入口。点击项目名称进入详情页仍不受影响。

# 123.1

- 以已通过构建验证的122.1提交为代码基准。
- 主界面新增打卡锁：锁定时禁止在主列表直接新增或编辑打卡，仍可点击项目进入详情页；锁定状态持久保存，图标锁定时显示红色。
- 批量添加页面将“桌面组件”板块移至最上方，将“桌面快捷”板块移至最下方；板块内容和功能不变。

## 122.1

- 移植快捷菜单管理：显示/隐藏、显示数量上限、添加删除、名称和图标编辑、自定义图片图标、整行拖动排序及动态动画。
- 右上角正方形快捷菜单固定「Web网络备份」置顶并以蓝色突出；「设置快捷入口」固定第二位，不占普通快捷项目数量。
- 以121.1为模板；本版本不合入今天其他备份、同步及组件刷新改动。

## 118.25
- Keep user-started desktop widget fault recovery alive while switching to another app.
- Add one-tap copy for the fault-recovery report.
- Fix the calendar weekday callback receiver and align the calendar title/row-count controls vertically.

## 117.3

- Add independent percentage-based outer vertical spacing to smart digital clock and fullscreen big-clock digits, separate from dp-based glyph padding.
- Tighten the shortcut clock hour-to-minute gap.
- Rename the desktop digital clock widget UI label to Shortcut Clock (快捷时钟).

# Changelog

## [Unreleased]

### Added

- Allow user to organize habits into categories (@iSoron)
- Add habit search that filters by name, question and notes (@I-Dont-Remember, #2338)
- Add archive and unarchive actions on the habit statistics page (@KyleSCraig, #2194)
- Add option to select a public folder for automatic backups via SAF (@MihanEntalpo, #2209)
- Allow adding newlines to the habit name field (@powerjungle, #2137)

### Changed

- Include categories in CSV export, and import categories from HabitBull and Tickmate data (@iSoron)
- Auto-save notes when dismissing checkmark and number dialogs (@fictiontoreality, #2261)
- Show a toast message after archiving or unarchiving habits (@iSoron, 54275020)

### Fixed

- Fix streak chart date format to be more compact (@iSoron, 07d87e4a)
- Support content URIs when sharing backup files (@iSoron, 4383b3ed)
- Fix frequency chart rendering random data in production (@TangilHossain, #2242)

### Refactoring & Testing

- Migrate uhabits-core to Kotlin multiplatform (JVM + JS) (@sgallese, @iSoron)
- Improve build.sh logging, validation, emulator lifecycle and ARM64 support (@iSoron)

## [2.3.2] -- 2026-10-17

### Fixed

- Fix widget picker dialog styling (@iSoron, #2341)
- Fix habit edit screen not being scrollable when the keyboard is shown (@iSoron, #2342)
- Fix crash when scrolling charts to dates before 1970 (@TangilHossain, #2229)
- Improve ripple effect in "pure black" dark mode and handle navigation bar insets in settings (@Vladuken, #2219)

## [2.3.1] -- 2025-08-13

### Changed

- Add notes to exported CSV files (@iSoron)

### Fixed

- Prevent some views from being obscured by system UI (@iSoron, #2171)
- Disable confetti if animations are disabled globally (@iSoron, #2170)
- Make symbols easier to distinguish in "pure black" dark mode (powerjungle, #2136)
- Trim unit labels when necessary (@hiqua, @iSoron, #2158)

## [2.3.0] -- 2025-06-23

### Added

- Add support for Android 15 and 16 (@iSoron)
- Show confetti animation (@gokulk16, @iSoron, #1743)
- Show streaks for measurable habits (@teckwarz, #2059)
- Allow user to unset measurable habits (@leontodd, @kalina559, #1899, #2109)

### Changed

- Change background widget color for habits with implicit checks (@wobbba, #1915)

### Fixed

- Fix notification when goal type is set to maximum (@manish99verma, #1931)
- Never mark "at most" habits as completed for the day (@kalina559, #2077)
- Increase minimum widget size (@iSoron, #2118)
- Improve Gradle configuration (@jimlyas, #2108)

## [2.2.0] -- 2024-01-30

### Added

- Add support for Android 14 (@iSoron, @hiqua)
- Allow user to change app language (@leondzn)

### Fixed

- Implement workaround to make notifications non-dismissible in Android 14 (@iSoron, #1872)
- Fix splash screen background color in dark mode (@SIKV, #1888)

## [2.1.3] -- 2023-08-28

### Fixed

- Use text input on Samsung devices (@iSoron, #1719)
- Prevent crash if alarm permission is revoked (@iSoron)
- Adjust widget colors (@iSoron)
- Fix bug preventing screens from updating at midnight (@iSoron)
- Fix skip button in locales that use comma instead of dot (@iSoron, #1721)

## [2.1.2] -- 2023-05-26

### Fixed

- Fix bug that caused widget to enter checkmark on wrong date (@iSoron, #1541)
- Fix widget corners on Android 12 (@iSoron)
- Fix bug that caused notes to be lost when editing a checkmark (@iSoron, #1566)
- Prevent soft keyboard from covering entry popup (@iSoron)
- Accept comma (instead of dot) in certain locales (@iSoron)

### Changed

- Remove update delay after entering a checkmark (@iSoron)

### Removed

- Remove stack widgets (@iSoron)

## [2.1.1] -- 2022-09-24

### Fixed

- Fix Tasker plugin (@iSoron, #1503)

## [2.1.0] -- 2022-09-10

### Added

- Allow user to add notes to specific dates (@vbh, #1103)
- Allow user to track "at most" numerical habits (@KristianTashkov, #1101)
- Allow user to add skips to measurable habits (@kalina559, #1319)
- Bring back custom frequencies (x times in y days) (@hiqua, #1079)
- Improve number picker (@hiqua, @iSoron, #1082, #1370)
- Add new checkmark and number picker (@iSoron, #1370)
- Allow user to import numerical habits from HabitBull (@hiqua, #1278)
- Add support for Android 13 themed icons (@cheeeeer, #1497)

### Removed

- Hide snooze button in Android 12 notifications (@hiqua, #1226)
- Remove preference to set LED lights (@iSoron)

### Changed

- Hide failed habits along with completed ones (@hiqua, #1052)
- Cycle through all checkmark states when toggling (@iSoron)
- Add delay after toggling a habit (@hiqua, @kalina559, #1147)
- Small theme improvements (@KristianTashkov, #1113)
- Left-align habit notes (@iSoron)
- Increase target SDK to 31 (@hiqua)

### Fixed

- Fix small dialog buttons (@kalina559, #1096)
- Fix invalid CSV files (@hiqua, #1177)
- Fix small issues in calendar chart (@kalina559, #1314)
- Resort habit list after edit (@hiqua, #1350)
- Fix marker scaling in frequency display (@eduebernal, #1425)
- Fix widgets not working correctly on API 33 (@iSoron, #1488)

### Refactoring & Testing

- Replace raster icons by vector assets (@kalina559)
- Remove JVM dependencies from uhabits-core module (@sgallese)
- Add various missing tests (@sgallese)
- Upgrade project dependencies (@hiqua, @sgallese)

## [2.0.3] - 2021-08-21

### Fixed

- Improve automatic checkmarks for monthly habits (@iSoron, #947)
- Fix small theme issues (@iSoron)
- Fix ANR on some Samsung phones (@iSoron, #962)
- Fix dates before the year 2000 (@iSoron, #967)
- Fix notification adding checkmarks to the wrong day (@hiqua, #969)
- Fix crashes in widgets (@hiqua, @iSoron, #907, #966, #965)
- Fix crash when moving habits (@hiqua, #968)

## [2.0.2] - 2021-05-23

### Changed

- Make checkmark widget resizable

### Fixed

- Fix crash caused by numerical habits with zero target (@iSoron, #903)
- Fix small issues with font size (@iSoron)
- Allow fractional target values (@sumanabhi, #911)
- Fix IllegalStateException in androidx.customview.view (@iSoron, #906)
- Fix crash when selecting habit frequency in some languages (@iSoron, #926)
- Fix IllegalArgumentException in RingView (@iSoron, #904)

## [2.0.1] - 2021-05-09

### Added

- Make midnight delay optional and disabled by default (@hiqua)
- Add arrows to sort menu (@iSoron)

### Removed

- Temporarily remove experimental device sync functionality. This feature will be re-added in
  Loop 2.1.

### Changed

- Make implicit checkmarks easier to read (@iSoron)
- Update and improve list of translators (@hiqua, @iSoron)

### Fixed

- Disable transparency for stacked widgets (@hiqua)
- Fix various color issues on the dark theme (@hiqua, @iSoron)
- Fix "customize notifications" on older devices (@hiqua)
- Fix snooze button in notifications when device is locked (@hiqua)
- Fix a crash when deleting habits (@engineering4good)
- Fix checkmark widget not rendering properly on some Samsung phones (@iSoron)

### Refactoring & Testing

- Finish conversion of the entire project to Kotlin (@hiqua, @iSoron, @MarKco)
- Automatically run large tests on GitHub Actions (@iSoron)
- Remove unused v21 resources (@hiqua)

## [2.0.0-alpha] - 2020-11-29

### Added

- Track numeric habits (@iSoron, @namnl)
- Skip days without breaking streak (@KristianTashkov)
- Sort habits by status (@hiqua)
- Sort habits in reverse order (@iSoron)
- Add notes to habits (@recheej)
- Improve readability of charts (@chennemann)
- Delay new day until 3am (@KristianTashkov)
- Export backups daily (@iSoron)

### Removed

- Drop support to devices older than Android 6.0 (API 23)

### Fixed

- Reset chart offset when switching scale (@alxmjo)
- Don't show reminders from archived habits (@KristianTashkov)
- Lapses on non-daily habits decrease the score too much (@iSoron)
- Update widgets at midnight (@KristianTashkov)

### Refactoring

- Convert files to Kotlin (@olegivo)

## [1.8.12] - 2021-01-30

- Fix bug that caused incorrect check marks to show after scrolling (#713)
- Fix issue preventing widgets from updating at midnight (#680)

## [1.8.11] - 2020-12-29

- Fix theme issues on Xiaomi phones

## [1.8.10] - 2020-11-26

- Update translations

## [1.8.9] - 2020-11-18

- Manage exceptions when activities don't exist to handle intents (#181)
- MemoryHabitList: Inherit parent's order (#598)
- Remove notification groups; revert to default system behavior
- Remove SyncManager and Internet permission

## [1.8.8] - 2020-06-21

- Make small changes to the habit scheduling algorithm, so that "1 time every x days" habits work
  more predictably.
- Fix crash when saving habit

## [1.8.0] - 2020-01-01

- New bar chart showing number of repetitions performed in each week, month, quarter or year.
- Improved calculation of streaks for non-daily habits: performing habits on irregular weekdays will
  no longer break your streak.
- Many more colors to choose from (now 20 in total).
- Ability to customize how transparent the widgets are on your home screen.
- Ability to customize the first day of the week.
- Yes/No buttons on notifications, instead of just "Check".
- Automatic dark theme according to phone settings (Android 10).
- Smaller APK and backup files.
- Many other internal code changes improving performance and stability.

## [1.7.11] - 2019-08-10

- Fix bug that produced corrupted CSV files in some countries

## [1.7.10] - 2019-06-15

- Fix bug that prevented some devices from showing notifications.
- Update targetSdk to Android Pie (API level 28)

## [1.7.8] - 2018-04-21

- Add support for adaptive icons (Oreo)
- Add support for notification channels (Oreo)
- Update translations

## [1.7.7] - 2017-09-30

- Fix bug that caused reminders to show repeatedly on DST changes

## [1.7.6] - 2017-07-18

- Fix bug that caused widgets not to render sometimes
- Fix other minor bugs
- Update translations

## [1.7.3] - 2017-05-30

- Improve performance of 'sort by score'
- Other minor bug fixes

## [1.7.2] - 2017-05-27

- Fix crash at startup

## [1.7.1] - 2017-05-21

- Fix crash (BadParcelableException)
- Fix layout for RTL languages such as Arabic
- Automatically detect and reject invalid database files
- Add Hebrew translation

## [1.7.0] - 2017-03-31

- Sort habits automatically
- Allow swiping the header to see previous days
- Import backups directly from Google Drive or Dropbox
- Refresh data automatically at midnight
- Other minor bug fixes and enhancements

## [1.6.2] - 2016-10-13

- Fix crash on Android 4.1

## [1.6.1] - 2016-10-10

- Fix a crash at startup when database is corrupted

## [1.6.0] - 2016-10-10

- Add option to make notifications sticky
- Add option to hide completed habits
- Display total number of repetitions for each habit
- Pebble integration: check/snooze habits from the watch
- Tasker/Locale integration: allow third-party apps to add checkmarks
- Export an unified CSV file, with checkmarks for all the habits
- Increase width of name column according to screen size
- Stop showing reminders for archived habits
- Add Danish, Dutch, Greek, Hindi and Portuguese (PT) translations
- Other minor fixes and enhancements

## [1.5.6] - 2016-06-19

- Fix bug that prevented checkmark widget from working

## [1.5.5] - 2016-06-19

- Fix bug that prevented check button on notification to work sometimes
- Fix bug that caused back button to apparently erase some checkmarks
- Complete French translation
- Add Croatian and Slovenian translations

## [1.5.4] - 2016-05-29

- Fix crash upon opening settings screen in some phones
- Fix missing folders in CSV archive
- Add Serbian translation

## [1.5.3] - 2016-05-22

- Complete Arabic and Czech translations
- Fix crash at startup
- Fix checkmark widget on custom launchers

## [1.5.2] - 2016-05-19

- Fix missing attachment on bug reports
- Fix bug that prevents some widgets from rendering
- Complete Japanese translation

## [1.5.1] - 2016-05-17

- Fix build on F-Droid

## [1.5.0] - 2016-05-15

- Add night mode, with AMOLED support
- Backport material design to older devices
- Display more information on statistics screen
- Display score on main screen and checkmark widget
- Make widgets react immediately to touch
- Reschedule reminders after reboot
- Pick first day of the week according to country
- Add option to reverse order of days on main screen
- Add option to change notification sounds
- Add Catalan, Indonesian, Turkish, Ukrainian translations
- Switch between Simplified/Traditional Chinese according to country

## [1.4.1] - 2016-04-09

- Show error message on widgets, instead of crashing
- Complete French translation
- Minor fixes to other translations

## [1.4.0] - 2016-04-07

- Ability to import data from third-party apps
- Ability to save and restore full database backup
- Show more information on streak chart
- Simplify interface for creating habits
- Add link to Frequently Asked Questions (FAQ)
- Reduce app loading time and lag on widgets
- Generate bug reports on crash and from settings screen
- Disable vibration according to phone settings
- Add Czech translation
- Fix wrong month names for some languages

## [1.3.3] - 2016-03-20

- Add Spanish and Korean translations
- Make small corrections to other translations
- Fix incorrect date in history calendar

## [1.3.2] - 2016-03-18

- Add Arabic, Italian, Polish, Russian and Swedish translations
- Minor fixes to German and French translations
- Minor bug fixes

## [1.3.1] - 2016-03-15

- Fixes crash on devices with large screen, such as the Nexus 10
- Fixes crash when clicking widgets and reminders of deleted habits
- Other minor bug fixes

## [1.3.0] - 2016-03-12

- New frequency plot: view total repetitions per day of week
- New history editor: put checkmarks in the past
- Add German, French and Japanese translations
- Add about screen, with credits to all contributors
- Fix small bug that prevented habit from being reordered
- Fix small bug caused by rotating the device

## [1.2.0] - 2016-03-04

- Ability to export habit data as CSV
- Widgets (checkmark, history, score and streaks)
- More natural scrolling on data views (fling)
- Minor UI improvements on pre-Lollipop devices
- Fix crash on Samsung Galaxy TabS 8.4
- Other minor bug fixes

## [1.1.1] - 2016-02-24

- Show reminder only on chosen days of the week
- Rearrange habits by long-pressing then dragging
- Select and modify multiple habits simultaneously
- 12/24 hour format according to phone preferences
- Permanently delete habits
- Usage hints during startup
- Translation to Brazilian Portuguese and Chinese
- Other minor fixes

## [1.0.0] - 2016-02-19

- Initial release
