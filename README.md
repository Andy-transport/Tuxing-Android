# Tuxing-Android（途行 TrackGo · Android 原生版）

把「途行 TrackGo」（iOS 版 `Andy-transport/Tuxing` `1.0.0 (16)`）复刻成 **纯原生 Android App**：Kotlin + Jetpack Compose，零 WebView；全 App 悬浮控制层（悬浮导航栏、顶部/侧边悬浮玻璃按钮、悬浮操作胶囊、筛选浮层胶囊）统一使用 [`io.github.kyant0:backdrop:2.0.2`](https://github.com/Kyant0/AndroidLiquidGlass)（AndroidLiquidGlass）。

## 功能

- **车次查询（完全离线）**：预置全量列车时刻数据包（12,127 趟、3,293 站，覆盖 2026-12-01 至 2027-03-06）。站到站查询、按车次号查询、同城替代站提示、类型筛选（全部 / G / D / C / S / Z / N / V / Y）、列车时刻详情页（停靠站 / 到达 / 发车 / 次日与第三日标注 / 历时）。全部离线可用，不连 12306。
- **调图对比（离线）**：选择调图前 / 调图后两个日期，对比车次变化——新增、取消、时刻变更、疑似改号（始发终到相同、本站发到时刻相近、按时刻差贪心配对）；也可填单个车次号只对比这一趟（两日期是否开行 + 未开行时给出「疑似改号」候选）。
- **交路查询（联网，全 App 唯一联网处）**：按车次号或车组号（可只输车型查系列）查 `api.rail.re`；结果落本地缓存，断网时显示上次缓存并标注更新时间；原生 Compose `Canvas` 重绘**时空交路图**（横轴时间、纵轴车站、斜线车次、当前车次高亮）与顺序链图；支持收藏（长按取消）。
- **规划图**：Android 系统相册选图（`PickVisualMedia` Photo Picker，**零存储权限**），多图列表与本机私有目录管理（`filesDir/planmap`），点开全屏双指缩放 / 拖动查看，不上传、不进安装包。
- **地图**：原生 Compose `Canvas` 矢量站网图——3,293 站打点（单次 `drawPoints`）+ 9,884 段全国站间连线（单条静态 `Path`）+ 双指缩放 / 单指拖动 / 点按选站 + 搜索站名定位 + 单趟车次橙色高亮；零第三方地图 SDK、零 API Key；标明 `© OpenStreetMap contributors`；点选车站可「设为出发站 / 到达站」，详情页「在地图查看」自动取景。
- **主题**：默认跟随系统自动浅色 / 深色切换；「关于」页可切换 `跟随系统 / 深色 / 浅色`（持久化），并查看数据来源与 CC BY 4.0 许可说明。
- **权限最小化**：仅 `INTERNET`（用于 `api.rail.re` 交路查询）；网络安全配置默认禁止明文 HTTP（`api.rail.re` 走 HTTPS）。

## 液态玻璃（Backdrop 2.0.2）与防卡防闪架构

> 吸取 `StationScreen-Android` v1.0.0 冷启动闪退（RenderThread SIGSEGV）与 v1.0.2 卡顿的教训。

### 1. 严禁自采样循环

- `Modifier.layerBackdrop(backdrop)` **只**包裹内容层（滚动列表、卡片、地图 Canvas）。
- 所有采样 `backdrop` 的 `drawBackdrop(...)` 控件（`LiquidGlassSurface` / `LiquidGlassButton` / `LiquidGlassCircleButton`）**全部位于 `layerBackdrop` 之外的兄弟层**（`Root.kt` 的 `AppOverlays`）：
  - 底部悬浮导航栏 `BottomGlassNav`（5 Tab：车次 / 交路 / 规划图 / 地图 / 关于）；
  - 顶部悬浮玻璃标题胶囊 + 操作胶囊（如车次页「调图对比」、规划图「添加图片」、交路页收藏圆钮）；
  - 车次结果页顶部悬浮筛选胶囊条 `ResultFilterStrip`（单个采样表面内含 9 个筛选胶囊，内部横向滚动）；
  - 子页悬浮返回圆钮、详情页底部「在地图查看」操作胶囊；
  - 地图页顶部搜索胶囊、右侧纵向缩放胶囊（+ / − 单表面）+ 重置圆钮。
- 内容层内部的所有普通按钮 / 胶囊 / 卡片一律使用**不采样**的 `GlassSurface`（磨砂材质）或实色卡片，**内容层子树内没有任何 `drawBackdrop`**，不会形成记录层自采样循环。
- 浮层（选站、选日期、规划图全屏看图、删除确认）都在记录层之外的 Root 层渲染，使用实色背景。

### 2. 60/120fps 性能约定

- **单层固定参数**：`vibrancy()` + `blur(6dp)` + `lens(h, a, chromaticAberration = false)` + `Highlight` + `Shadow`；不叠加双层 `drawBackdrop`，**不**每帧修改 `blurRadius` / `lens` 参数，**不**开色散（`chromaticAberration = false`）；所有 lambda `remember` 下来，effects 不读取动画状态，RenderEffect 只建一次。
- **指示器滑块零采样**：底部导航的选中指示器是纯 GPU `graphicsLayer` 的 `translationX` + `scaleX` / `scaleY` 弹簧动画（带速度驱动的果冻拉伸），绝不叠加第二层折射着色器；支持在底栏上水平拖动跟手、松手按位置 + 速度投影吸附。
- **地图零逐帧分配**：全国线网为单条静态 `Path`，站点为单次 `drawPoints`；缩放 / 平移只改矩阵参数。
- **Android 13+（API 33）** 启用真实 AGSL 折射；**API 26–32** 自动优雅降级为半透明磨砂 + 细描边，且不挂载 `layerBackdrop`。

### 3. CrashGuard 崩溃安全网

- `TuxingApplication` 安装 `Thread.setDefaultUncaughtExceptionHandler`，把未捕获异常完整堆栈（时间、线程、机型 / Android 版本、堆栈）同步写入 `SharedPreferences`（`tuxing_crash`）。
- Android 11+ 启动时额外读取 `ActivityManager.getHistoricalProcessExitReasons()`，可获取 RenderThread 原生崩溃（SIGSEGV）、ANR 等系统保存的退出原因与堆栈。
- 下次冷启动若发现上次崩溃：在 `MainActivity.onCreate()`、`setContent` **之前**用系统原生 `AlertDialog` 显示「上次崩溃日志（可复制）」（可选中文本 + `ScrollView` + 「复制日志」），即使本次首屏 Compose 仍崩也能看到堆栈；同时本次启动进入**安全模式**（`CrashGuard.safeMode` → `canSampleBackdrop() == false`，全部退回磨砂材质，并在「关于」页提示），下次启动自动恢复。
- 正常启动（无崩溃记录）不显示任何提示、不影响体验。

## 离线数据包与许可（CC BY 4.0）

- `app/src/main/assets/trains.json.gz`：750,118 B（SHA-256 `56ee93aab92effec82344a04dbe96204f2e5fb4c5680173608ef1dbd34fa45b5`，由 iOS 源仓库 `app/trains.json.gz.b64` 原样解码）。解压后 JSON 2,935,441 B。
  - 来源：[wensimehrp/chinese-railway-gtfs](https://github.com/wensimehrp/chinese-railway-gtfs)（中国铁路时刻表 GTFS，release `gtfs-20261216-154649`），以 **CC BY 4.0** 发布；本包为格式转换后的改编版本（剔除 shapes、字段重排）。
  - 署名与许可原文见 `offline-pack/README.md` 与 `offline-pack/LICENSE.upstream.txt`；App「关于」页也保留署名行与链接。
  - 注：Android 打包（aapt）会把 `.gz` 资源自动解压并去掉后缀（APK 内为 `assets/trains.json`），`OfflineData.readPackJson()` 同时兼容 gzip 与明文两种形态。
- `app/src/main/assets/station_coords.txt`：3,293 站 WGS-84 坐标（`CODE lat lon`），来自上游 GTFS `stops.txt`，**© OpenStreetMap contributors**；由 iOS 源仓库 `StationCoords.swift` 坐标表原样导出，与离线包站表按电报码逐字核对全部对齐。
- **数据口径**：图定时刻，非实时；临客、停运、晚点以 12306 为准；数据包不含余票与票价；724 趟仅首末站记录（界面会标注「仅首末站时刻」，不补造中间站）。
- **交路数据**：联网查询的 `api.rail.re` 数据权利归原站所有，本仓库不授权；请勿滥用调用。
- **图标与名称**：`artwork/` 中的图标来自 iOS 源仓库 `icon/`，与「途行 TrackGo」名称均不在 MIT 授权范围内，fork 请更换。

## 源码结构

```
app/src/main/java/com/andytransport/tuxing/
  MainActivity.kt          入口：崩溃日志原生对话框（setContent 之前）+ setContent
  TuxingApplication.kt     Application：CrashGuard 安装 / 启动收集
  CrashGuard.kt            崩溃安全网（Java 未捕获异常 + ApplicationExitInfo）
  Root.kt                  主题、冷启动开屏、内容记录层 / 悬浮控制层拆分、BottomGlassNav、TopFloatingBar、筛选条、地图搜索/缩放浮层
  Theme.kt                 Palette（途行 iOS 系统配色，浅 / 深）与 AppearanceMode
  Glass.kt                 GlassSurface（磨砂，不采样）/ LiquidGlassSurface（drawBackdrop 采样）/ LiquidGlassButton / LiquidGlassCircleButton
  Components.kt            文本样式、手绘 GlyphIcon、卡片、TrainRowCard、EmptyCard 等
  Models.kt                Station / OfflineTrain / TrainResult / Sighting / TrainRoute / 时间格式
  OfflineData.kt           离线数据包加载（org.json）、开行日历、站到站 / 车次号 / 同城替代 / 疑似改号
  OfflineCache.kt          交路本地缓存与收藏、外观设置（SharedPreferences）
  StationCoords.kt         OSM 坐标表
  RailNetwork.kt           全国线网去重线段、世界坐标投影、静态 Path、站点坐标数组
  RailService.kt           api.rail.re 请求（User-Agent、20 秒超时）与 RoutingChain（G692/3 展开、选日、取时刻）
  EmuIcon.kt               自画动车组车头图标（按车型家族鼻型 / 风挡 / 色带）
  TrainQueryScreen.kt      车次首页、结果页、详情页、调图对比表单 / 结果、选站弹层、日期选择弹层
  RoutingScreen.kt         交路 Tab、RoutingSectionContent（车次详情内嵌）、车组运用、时空交路图 Canvas、顺序链图
  PlanMapScreen.kt         规划图列表（Photo Picker）、私有目录存储、缩略图、全屏看图浮层（双指缩放）
  StationMapScreen.kt      地图 Tab：Canvas 站网图、手势缩放 / 拖动 / 点选、搜索、站点卡 / 高亮卡
  AboutScreen.kt           关于：外观切换、数据来源与 CC BY 4.0 署名、声明、版本
```

## 构建

环境：JDK 21、Android SDK Platform 37.2、Build-Tools 37.0.0（与 `StationScreen-Android` 相同的已验证工具链：AGP 9.5.3 / Gradle 9.9.3 / Kotlin 2.4.21 / JetBrains Compose 1.13.0 / Backdrop 2.0.2）。

```bash
./gradlew :app:assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

CI：`.github/workflows/build-apk.yml` 在 `ubuntu-latest` 上校验零 WebView、离线包 SHA-256 / 3,293 站 / 仅 INTERNET 权限 / 禁止明文 HTTP，然后 `./gradlew :app:assembleDebug` 编译 debug 签名 APK，用 aapt2 / apksigner / zipfile 校验后上传 `Tuxing-Android-apk` 产物（含 `Tuxing-Android.apk` 与 `apk-sha256.txt`）。

## 开源许可

代码以 [MIT 许可](LICENSE) 开源，Copyright (c) 2026 Andy-transport。离线时刻数据（CC BY 4.0）、车站坐标（© OpenStreetMap contributors）、交路数据（api.rail.re，权利归原站所有）、图标与名称不在 MIT 授权范围内（详见上文与 `offline-pack/`）。

## 已知限制

- 未在 Android 真机 / 模拟器上实机验证交互与渲染（仅本地与 CI 编译、APK 静态校验、离线数据引擎 JVM 校验）；真实 AGSL 折射需 Android 13+ 真机确认。
- API 26–32 为磨砂降级外观；无定位、无地图底图瓦片（站间连线为示意，非真实轨道几何）。
- 仅限个人侧载，debug 签名，未上架应用商店。
