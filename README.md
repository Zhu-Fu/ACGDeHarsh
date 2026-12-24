# ACG 去刺耳智能调音（ACGDeHarsh）· V1 测试版

安卓 V1 原型：**五档手动调节（较少 / 少 / 中 / 多 / 关）→ DynamicsProcessing 常驻 EQ**，本地记住「歌曲 → 档位」并在下次播放自动恢复；附带实时频谱（高亮 3.8–7.2 kHz 齿音/刺耳高发区）、调音前后频响对比图、诊断状态与日志报告导出。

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
- 实时频谱，高亮 3.8–7.2 kHz

**明确不做**：社区抓取、自动推荐、云同步、ML、Windows 端、波形批扫。

## 0.2.0 测试版改动

- **修 bug**：0.1.0 里读不到歌曲（没开通知使用权 / 没在播放）时，每秒一次刷新会把档位重置成「关」，所以点了档位 1 秒后就被 bypass、听不出变化。现在读不到歌曲时保持用户当前档位不动。
- 记歌曲档位只在识别到歌曲时发生；没识别到歌曲时点档位只临时生效并在界面提示。
- 档位衰减幅度整体调大，方便听出区别（见下表）。
- 新增「调音前 vs 调音后」频响对比图（灰色虚线 = 调音前 0 dB，橙色 = 调音后当前档位曲线，橙色区域 = 3.8–7.2 kHz）。
- 新增诊断状态行与**日志报告**：`导出日志报告（保存 + 分享）` 会把设备信息、权限状态、Visualizer 初始化/回调统计、DynamicsProcessing 挂载与读回校验、切歌/档位事件写入 `Android/data/com.zhufu.deharsh/files/ACGDeHarsh-report-*.txt` 并弹出分享；另有「复制诊断摘要到剪贴板」。
- Visualizer 初始化失败自动重试（每秒一次，仅在已授权时），并把 `setDataCaptureListener` / `setEnabled` 的返回码写进日志。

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

档位映射在 `app/src/main/java/com/zhufu/deharsh/TuningProfile.kt`（0.2.0 的初始值，可自行改）：

| 档位 | 2–3.2 kHz | 3.2–4.4 kHz | 4.4–5.8 kHz | 5.8–7.6 kHz | 7.6–12 kHz |
| --- | --- | --- | --- | --- | --- |
| 关 | 全部 0 dB，并关闭整个效果器（完全 bypass） | | | | |
| 较少 | 0 | -1.5 | -2.0 | -2.0 | -1.0 |
| 少 | 0 | -2.5 | -3.5 | -3.5 | -1.5 |
| 中 | -1.0 | -4.0 | -5.0 | -5.0 | -2.0 |
| 多 | -1.5 | -5.0 | -7.0 | -7.0 | -2.5 |

原理：`DynamicsProcessing` 的 PreEq 是分段 EQ，每一段处理「上一刀频率 ~ 本刀频率」（段边界见 `TuningProfile.CUTOFFS`）；切档只是改一组常驻 EQ 参数，不切流、不模拟点击。

## 权限

| 权限 | 用途 |
| --- | --- |
| `RECORD_AUDIO` | 仅用于 `Visualizer` 取 FFT 画实时频谱；不录音、不上传 |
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
  SpectrumView.kt            实时频谱（高亮 3.8–7.2 kHz）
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
