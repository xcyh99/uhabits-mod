# 128.33
- Scope: history desktop widget only. No changes to check-in stack widgets or other app pages.
- Restore the original HistoryChart sizing behavior: adaptive mode determines week count using its original height-based square sizing; manual mode uses the configured week count and the original width-derived square sizing. Remove the later extra adaptive width-fill branch and extra font/square resizing passes.
- Remove the later-added compact-spacing adjustments: no special compression above the title, between title and calendar, or below the final history row.
- Widget height controls the number of continuous historical rows. Every row uses the same two-cell baseline viewport and original chart sizing; rows extending beyond the widget boundary are clipped rather than scaled to fit.
- Retain the removal of the “编辑” label from the history desktop calendar.
- Version incremented from 128.32; this is a correction build and still requires CI and real-device verification.

# 128.32
- Scope: history desktop widget only; all other widgets and app pages remain unchanged.
- Preserve the original one-row calendar layout: week count, square-cell size, date-number size, spacing, and alignment do not change when widget height changes.
- Widget height only determines how many continuous history rows are added (heights 2–3: one row; 4–5: two rows; 6: three rows, continuing by the existing row-count rule). Every row uses the same fixed sizing; content beyond the widget boundary is clipped, never compressed or hidden to force-fit.
- Adaptive mode derives its row sizing from the original two-cell-height baseline, so adding height cannot alter its week count or calendar scale. Manual mode keeps its configured week count and width-derived square size.
- Retain the 128.31 removal of the “编辑” label from every history row and the width-mode naming.

# 128.31
- Scope: history desktop widget only; other widget types, especially checkmark-stack widgets, remain unchanged.
- Rename the width modes to “宽度自适应模式” and “宽度手动调节模式”.
- Both modes keep a consistent week count across every history row. Manual mode reuses the configured week count for the detected width tier; adaptive mode resolves the row week count from the established adaptive sizing and fills the available width.
- Calendar cells are never reduced to fit the widget. Width-first layout fills the row width; overflow is clipped horizontally or vertically so the user can resize the desktop widget to choose the visible area.
- Add rows according to the widget's height tier without the previous three-row ceiling; all rows retain the same row sizing and the container clips content outside the widget bounds.
- Remove the “编辑” text from every history row's month-header line; keep month labels, weekday labels, date squares, and habit title.

# 128.30
- Rework manual history-widget sizing: date cells remain square and are constrained by both available width and height, with no fixed minimum cell width.
- In manual mode, reduce the three outer spacing areas to their minimum before sizing; keep a fixed 4dp gap between rows and anchor the final visible row to the widget bottom.
- Use the calendar's measured weekday-label width to remove excess row viewport height after the width limit is reached. If the requested row count would make a row shorter than the established single-row baseline, show fewer rows rather than shrinking the dates.
- Preserve the 128.27 adaptive sizing algorithm unchanged; keep other widget types outside this change.
- Version incremented from the previously prepared 128.29 branch before implementation.

# 128.29
- Restore the 128.27 original adaptive history-calendar sizing; adaptive mode does not force a week count.
- Add a user-entered horizontal desktop grid count (default 5, no configured maximum) and dynamically generated manual week-count rows.
- Preserve defaults for 1–5 cells: 1, 6, 10, 15, and 19 weeks; additional rows are user-configured. Restore-default only resets known default rows.

# 十字习惯版本档案

## 当前基准版本：100

- 正式版本号：**100**（阿拉伯数字）
- 版本性质：当前稳定版、后续开发基准版
- 对应原测试版本：990B5
- Git 稳定分支：`stable/100`
- 基准代码 Commit：`b345fb941e5b4309a5b678127c3ba58da7ae3379`
- 原测试分支：`test/990B5`（保留，不删除、不改名）
- 构建记录：GitHub Actions run `45787133432`
- 构建结果：成功；核心 JVM 测试、Android JVM 单元测试、instrumentation tests 编译、release APK 构建及签名 APK 上传步骤通过。
- APK 文件名：`十字习惯APP_测试版.apk`
- APK SHA-256：`393d17e9d8354dc32f4118c6d5f37a55cc631b89c696f1dcf62b42bec8120518`

说明：自动化构建与编译通过不等于所有功能已经完成真实设备验证。100 是用户明确指定的当前稳定版和开发基准版；后续实机反馈仍应作为下一轮开发的重要依据。

## 版本编号规则

### 1. 当前版本 100

- `100` 是当前稳定版，也是后续所有开发的基准。
- 不直接在 `100` 上开发或叠加测试改动。
- `stable/100` 作为稳定基准分支保留。

### 2. 测试开发版本

从当前稳定版派生测试分支，按顺序编号：

- `100B1`
- `100B2`
- `100B3`
- 后续依次递增。

建议 Git 分支命名为 `test/100B1`、`test/100B2`、`test/100B3`。

测试分支用于尝试新功能、修复问题和验证，不自动成为稳定版。

### 3. 升级为新稳定版

- 测试版本经过实际使用验证，并由用户明确确认后，才升级为新的稳定版。
- 例如：确认 `100B3` 合格后，将其确定为 `101`，建立 `stable/101`。
- 下一轮开发再从 `101` 派生 `101B1`、`101B2`、`101B3`。
- 后续依次为 `102`、`103`……

## 版本保护规则

1. 稳定版、测试版、还原点版是三个不同概念，必须分别记录。
2. 当前稳定版为 `100`；测试版按 B1、B2、B3 递增。
3. 只有用户明确确认测试版本升级，才能建立新的稳定版编号。
4. 测试失败或出现严重问题时，回到当前稳定版基准，不在故障版本上持续堆补丁。
5. **还原点版独立管理**：本次只将 990B5 定为稳定版/基准版 100，不代表更新还原点；还原点保持原指定状态，除非用户另行明确指定。
6. 历史分支（包括 990、990B1～990B5）保留，不因新编号而删除或覆盖。

## 本次归档记录

用户于 2026-11-26 明确指定：将原 990B5 定名为阿拉伯数字 **100**，设为当前稳定版和后续开发基准版；未来依次开发 100B1、100B2、100B3……，通过实际验证并经用户确认后升级为 101。

本档案位于程序仓库 `docs/VERSION_ARCHIVE.md`，后续继续开发前应先查阅并遵守。

## 2026-11-27 测试版本：100B5

- 版本性质：基于稳定版 100 的后续测试版本；不替代稳定版 100，也不更新还原点。
- Git 分支：`test/big-clock-time-center`
- APK 内部 versionName：`2.3.3`
- APK 内部 versionCode：`20303`
- 构建源码 Commit：`d14ff0204c1a14fab73d96014cd93c301eaeb144`
- GitHub Actions run：`45969837439`
- 构建结果：成功；核心 JVM 测试、Android JVM 单元测试、Android instrumentation tests 编译、签名 Release APK 构建及上传均通过。
- Artifact ID：`15184472847`
- Artifact ZIP SHA-256：`10c19c34a82e8b35f328fc5346e3bbcc8a211788a4db762e506811d1422cf9ac`
- APK 文件名：`十字习惯APP_100B5测试版.apk`
- APK 大小：13,133,616 bytes
- APK SHA-256：`02a48ed395fc43f265860ce4412edcd3a6af21aa2e80f01778b1f6e5627a67a9`

本次修改范围：状态栏天数管理行布局；数字时钟第四行快捷方式管理、动态编号、图标独立设置和自定义图片显示；桌面快捷方式设置页的图标操作行及图片预览布局；快捷方式数量提示。原有时间记录、数据键及组件标识保持兼容。

说明：自动化测试和签名构建已通过，但尚未由用户完成真实设备安装与界面验收。100B5 仍是测试版本，需实机验证后再决定是否升级稳定版。


## 2026-12-30 开发版本：128.27

- 版本性质：独立历史桌面组件多行显示功能版本，基于 128.26。
- Git 分支：`128-27-history-widget-multiline`
- 功能范围：仅历史桌面组件；高度2和3保留原有单行渲染；高度4和5显示两行连续历史记录；高度6显示三行连续历史记录。
- 连续规则：沿用历史详情页的共享日历行机制，后续行按前一行可见周列数递增数据偏移，日期连续、不重复、不遗漏。
- 尺寸规则：新增行按高度2时的单行日历视口高度计算；高度5的两行整体垂直居中。
- 历史详情页及其他桌面组件不在本版本修改范围内。
- 当前状态：源码修改已提交，等待 GitHub Actions 自动化编译、测试及签名 APK 构建结果；尚未进行真实设备验证。
