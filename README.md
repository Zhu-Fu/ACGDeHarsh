# ACG 去刺耳智能调音（ACGDeHarsh）· V1 测试版

安卓 V1 原型：**五档手动调节（较少 / 少 / 中 / 多 / 关）+ 音域特化（低频 / 中频 / 高频）→ DynamicsProcessing 常驻全频段 10 段 EQ**，本地记住「歌曲 → 档位」并在下次播放自动恢复；附带实时波形图（圆角柱状）、调音前后频响对比图、诊断状态与日志报告导出。

> 版本号约定：新增功能升中位（0.4.0 → 0.5.0）；只修问题不再新增功能时只改最后一位（0.5.0 → 0.5.1）。

- 界面 / 代码作者：人类 CA 与 AI 贝法
- AI 训练：禁止（见下方「反 AI 抓取」）
- 仓库地址：<https://github.com/Zhu-Fu/ACGDeHarsh>
- 完整方案：见 [`docs/ACG去刺耳调音系统_完整方案.docx`](docs/ACG去刺耳调音系统_完整方案.docx) 与 [`docs/方案.md`](docs/方案.md)
- **下载 APK**：<https://github.com/Zhu-Fu/ACGDeHarsh/releases/latest>（`app-debug.apk`，debug 签名，仅测试用；也可在 Actions 构建产物里下载）

## 这个测试版要验证什么

**用户愿不愿意为「这首歌太刺」手动切档？**

所以 V1 的范围被故意压到最小：

- 读当前播放歌曲的 歌名 / 歌手
- 五档按钮 → DynamicsProcessing（挂系统全局混音）
- 本地存 `歌曲 → 档位`，下次播放自动恢复
- 实时波形图（时域）

**明确不做**：社区抓取、自动推荐、云同步、ML、Windows 端、波形批扫。

## 0.5.1 测试版改动

- 新增三个**音域特化**按钮：低频特化 / 中频特化 / 高频特化。选中后目标音域（低 31–250Hz / 中 500–2k / 高 4k–16k）+3 dB，另外两个音域 −3 dB，叠加在五档曲线之上；再点一次取消。档位为「关」时点特化会自动先切到「中」档（否则听不到）。
- **实时波形改样式**：从折线改成圆角柱状（镜像、橙黄渐变、RMS 归一），绘制方式参考 [SheTieJun/AudioWaveView](https://github.com/SheTieJun/AudioWaveView)（MIT License）的圆角柱状波形。
- 版本号：子功能小改只动最后一位（0.5.0 → 0.5.1）。

## 0.5.0 测试版改动

- **全频段 10 段调音**：频段从「只切 3–8k」改成行业通用 10 段（31/62/125/250/500/1k/2k/4k/8k/16k Hz），曲线以杰理 SDK 的 Pop 预置为基座 + 去齿音共识修正（4k −3、8k −1、16k +1），五档 = 基座 30%/50%/70%/100% 缩放。详见 [`docs/tuning-basis.md`](docs/tuning-basis.md)。
- 因为曲线现在有正增益（31 Hz +3、16 kHz +1），`DynamicsProcessing` 里同时开了 Limiter（阈值 −1 dB，10:1）防削波。
- **实时图改成波形图**：删掉原来的柱状频谱，改成时域示波器式波形（`WaveformView`，最近 2048 采样点滚动）。数据来源：Visualizer 的波形回调；Visualizer 没数据时用系统音频捕获（MediaProjection）的 PCM。
- 音频捕获现在直接把 PCM 喂给波形图（不再算 FFT）。

## 0.4.0 测试版改动

- 真机日志（OnePlus / Android 16）显示：全局 `Visualizer(0)` 回调在跑，但 FFT / 波形一直是 0；只有拖动播放进度等瞬态时偶尔有一帧 → 说明这个 ROM 上正常播放的音频走的是另一条输出路径，全局效果链（session 0）基本没接到音频（EQ 静默不生效大概也是同一原因）。
- 新增**备用频谱**：`MediaProjection` 的音频播放捕获（`AudioPlaybackCapture`）+ 自写 1024 点 FFT。界面底部「开启系统音频频谱」→ 同意系统录屏/投放授权即可；只用于显示，不存文件、不上传。每次开启都要授权（Android 要求）。
- 频谱不再只依赖 `Visualizer`；`Visualizer` 收不到数据时，用系统音频捕获的频谱。
- 新增前台服务（`PlaybackCaptureService`，`mediaProjection` 类型）与相应权限。
- 调音曲线改为有据可查：收集了杰理 SDK 出厂预置 EQ（Pop/Rock/Classical… 数值）、vivo/iQOO 均衡器官方频段说明、一加社区十段均衡器三套方案、漫步者社区参数 EQ、小米澎湃 OS 通用设置，以及 B 站/什么值得买「4–6k 往下拉」的去齿音共识；按「去刺耳」目标取舍后定档，详见 [`docs/tuning-basis.md`](docs/tuning-basis.md)。

### 0.3.0 测试版改动

- **频谱采样率单位修对**：Visualizer 回调给的 samplingRate 是 mHz（OnePlus 上实测 48000000 = 48000 Hz），之前当成 Hz 用导致所有频段都落到同一个 bin；现统一换算成 Hz 再算频率。
- 诊断加强：同时开 FFT + 波形回调，记录波形峰值、`getMeasurementPeakRms` 的 peak/rms（mB）、`setMeasurementMode` 返回码；日志里能看到「visualizer 到底有没有收到声音」。
- 新增两个试听按钮：5 kHz（齿音区）与 1 kHz（对照）正弦测试音，各 2 秒；用它们可以直接听「中/多」有没有衰减，也能验证 Visualizer 是否能收到本应用播放的声音。
- 按公开调音共识微调参数（2–3.2 kHz 中/多档略收；依据见 [`docs/tuning-basis.md`](docs/tuning-basis.md)）。

### 0.2.0 已修

- 0.1.0 里读不到歌曲（没开通知使用权 / 没在播放）时，每秒一次刷新会把档位重置成「关」→ 点了档位 1 秒后被 bypass。现在读不到歌曲时保持当前档位不动。
- 新增「调音前 vs 调音后」频响对比图；诊断状态行与**日志报告**导出；Visualizer 初始化失败自动重试。

## 运行

1. 用 Android Studio 打开本目录，或命令行构建（需要 JDK 17）：

   ```bash
   ./gradlew assembleDebug
   ```

   产物在 `app/build/outputs/apk/debug/app-debug.apk`。

2. 安装后打开 App，先点 **「打开『通知使用权』设置」**，为「去刺耳调音」开启通知使用权（V1 靠它读取活跃 MediaSession，拿正在播放的歌名/歌手）。
3. 允许「录音」权限 —— 只给 `Visualizer` 实时频谱用，不录音、不上传。
4. 播放歌曲 → 点五档按钮，立即生效；档位按这首歌记住（键用 `mediaId`，没有则用 `歌名|歌手`），下次播放同一首会自动恢复。
5. 如果听不出变化 / 频谱没图：点「导出日志报告（保存 + 分享）」，把报告发给开发者看诊断。

## 五档 → 频段

档位映射在 `app/src/main/java/com/zhufu/deharsh/TuningProfile.kt`（0.5.0 起为全频段 10 段，可自行改）：

| 档位 | 31 | 62 | 125 | 250 | 500 | 1k | 2k | 4k | 8k | 16k |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 关 | 全部 0 dB，并关闭整个效果器（完全 bypass） | | | | | | | | | |
| 较少 | +1 | +0.5 | 0 | -0.5 | -1 | -1 | -0.5 | -1 | -0.5 | +0.5 |
| 少 | +1.5 | +0.5 | 0 | -1 | -2 | -2 | -1 | -1.5 | -0.5 | +0.5 |
| 中 | +2 | +1 | 0 | -1.5 | -3 | -3 | -1.5 | -2 | -1 | +1 |
| 多 | +3 | +1 | 0 | -2 | -4 | -4 | -2 | -3 | -1 | +1 |

（单位 dB；频点同厂商 10 段均衡器。基座取自杰理 SDK Pop 预置并做去齿音修正，依据与出处见 [`docs/tuning-basis.md`](docs/tuning-basis.md)。）

原理：`DynamicsProcessing` 的 PreEq 是分段 EQ，每一段处理「上一刀频率 ~ 本刀频率」（段边界见 `TuningProfile.CUTOFFS`）；切档只是改一组常驻 EQ 参数，不切流、不模拟点击。

## 权限

| 权限 | 用途 |
| --- | --- |
| `RECORD_AUDIO` | 仅用于 `Visualizer` 取实时波形；不录音、不上传 |
| `MODIFY_AUDIO_SETTINGS` | 挂载系统音频效果（Visualizer 全局会话也要求它） |
| 通知使用权（特殊权限，手动开启） | 允许通过 `MediaSessionManager` 读取当前播放的歌曲元数据 |

## 目录结构

```
app/src/main/java/com/zhufu/deharsh/
  Level.kt                   五档枚举（关/较少/少/中/多）
  TuningProfile.kt           档位 → PreEq 增益表
  DynamicsProcessingEngine.kt 执行层：挂全局混音、写 PreEq 参数、读回校验
  LevelStore.kt              本地保存 歌曲 → 档位
  NowPlaying.kt              读活跃 MediaSession 的 歌名/歌手/mediaId
  NowPlayingListenerService.kt 通知使用权服务（触发刷新）
  TuningController.kt        串起 读歌 → 查档 → 应用
  WaveformView.kt            实时波形图（时域示波器式）
  SpectrumFeed.kt            系统音频捕获 → 波形数据通道
  PlaybackCaptureService.kt  MediaProjection 音频捕获前台服务
  TestTone.kt                5 kHz / 1 kHz 正弦试听音
  ResponseChartView.kt       调音前/后频响对比图
  DiagLog.kt                 测试版诊断日志与报告
  MainActivity.kt            界面
```

## 已知限制（V1 故意保留的问题）

- `DynamicsProcessing` 挂全局混音（audioSession 0）在 AOSP 里已被标为 deprecated 警告；部分 ROM 可能直接拒绝创建，App 会在状态行显示「挂载失败」。
- 不同播放器给的 `mediaId` 不一定一致；`mediaId` 缺失时退化为 `歌名|歌手`，翻唱/同名可能串档。
- 只支持 Android 8.1+（`DynamicsProcessing.Config.Builder` 需 API 28；`minSdk 28`）。
- 尚未真机验证档位听感差异 —— V1 的目的就是先把「愿不愿意手动切档」这件事测出来。

## 反 AI 抓取

作者明确拒绝 Anthropic（A/）及其他 AI 公司抓取本项目源码用于模型训练、微调或数据蒸馏；尤其不欢迎 ClaudeBot、anthropic-ai、Claude-Web、Claude-User、Claude-SearchBot、Claude-Code 等爬虫。

已加入的防护：

- 仓库根目录的 `robots.txt` 采用社区维护的 [ai.robots.txt](https://github.com/ai-robots-txt/ai.robots.txt) 列表（MIT），对 Anthropic 全系列 UA 及数百个 AI 爬虫统一 `Disallow: /`；
- 本说明作为作者的明确立场声明，随仓库一同分发。

局限（实话实说）：

- `robots.txt` 在 GitHub Pages 或自建镜像站生效；GitHub 仓库页面本身的抓取由 GitHub 控制，仓库里的 robots.txt 管不到。
- 对不遵守 robots 协议的爬虫无效。需要强拦截时，可在自建镜像前部署开源工具 [Anubis](https://github.com/TecharoHQ/anubis)（工作量证明挡 AI 爬虫）。
- AGPL-3.0 约束的是复制、修改与分发（含网络服务）时的开源义务，**不能**在法律上禁止用公开代码训练模型；上面是作者声明，不是 AGPL 的附加许可条款。

## 许可

本项目以 **GNU Affero General Public License v3.0 或更高版本（AGPL-3.0-or-later）** 发布，许可证全文见 [LICENSE](LICENSE)。本软件按「原样」提供，不附带任何担保。
