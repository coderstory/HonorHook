# Splash 动效设计 · 粉色插画整图版

> 状态：**已落地（2026-12-07）**。`HonorSplash.kt` 已重写，`bash tools/dev.sh build` 通过（debug APK 28M）；
> 真机冷启动、点按跳过、深色系统下的表现按 §7 验收。
>
> 设计依据是用户 m01193 的插画（1184×1584，纯粉底）和原话：
> “这张图片当做背景。图片比例不对，人物太大，图片也是纯色底色。”
> 所以这一版**不抠图、不做卡片**：直接把整张插画缩小后放进页面，页面底色取插画底色，边缘不可见。

## 1. 交付物

| 文件 | 说明 |
|---|---|
| `preview.html` | 可交互预览：点画面跳过、0.4× 慢放、循环、重播 |
| `miku-pink.webp` | 当前 splash 用的插画（1184×1584，139 KB，粉底） |
| `still-pink.png` | 780×1688 静态构图稿 |
| `miku-cut.png` | 上一版抠像稿的透明人物；仍作为 Miku 主题背景 `MikuBackdrop` 的水印素材来源 |
| `archive/` | 上一版（抠像/深青底）的 still 与橘底原图，仅存档 |

## 2. 构图

```
┌─────────────────────────┐  ← 纯粉底 #F8BEC6（与插画底色一致）
│        HONORHOOK         │  字标 2.8% W，top 4.5% H
│                          │
│      ╭──────────╮        │
│      │ 粉色插画  │        │  插画 68% W，top 13.5% H，原比例 1184:1584
│      │ 人物≈35%H │        │  人物高度约 35% 屏高（上一版 43%）
│      ╰──────────╯        │
│                          │
│         Re:荣耀          │  标题 10.4% W
│      荣耀功能增强模块 · v1.4.1 │  副标题 2.95% W
│          ─◇─             │  线—菱形—线
│          ···             │  三点 loading
│                          │  标题块 bottom 10.5% H
└─────────────────────────┘  内框 inset 3.5% W + 四角 L
```

- 人物宽度只改一个值：`HonorSplash.kt` 的 `fillMaxWidth(0.68f)`。
- 页面没有渐变、光晕、圆环、旋转弧、卡片：纯粉底上任何半透明叠色都会在插画矩形边缘露边，所以只能做“同色消失”。
- 人物、粉底、标题字号都固定，不跟随主题关键色；主界面换主题时 splash 不变。

## 3. 配色

| 用途 | 值 | 说明 |
|---|---|---|
| 页面/插画底色 | `#F8BEC6` | 插画四角/边框众数；`splash_bg` 同值 |
| 标题「荣耀」 | `#5A2233` | 深玫瑰，压住粉底 |
| 标题「Re:」 | `#1E6F66` | 青绿，呼应头发/眼睛 |
| 副标题 | `#7A4450` | 深玫瑰降饱和 |
| 菱形/星点 | `#2F8F86` | 青绿 |
| 白色星点 | `#FFF8F5` | 奶油白 |
| 系统栏图标 | 深色（浅色底） | splash 固定浅色画面；退出还原调用方原设置 |

## 4. 时间轴

| 时间 | 动作 |
|---|---|
| 0 | 整页/插画入场，1.25s `cubic-bezier(.16,1,.3,1)`，上浮 2.2% H + 缩放 .97→1 |
| 0–1.9s | 插画内部 1.03→1 缓慢落位 |
| 0.48 / 0.58 / 0.68s | 「Re:」「荣」「耀」逐字上浮 + blur(5px)→0 |
| 0.86s | 线—菱形—线分隔 |
| 0.95s | 副标题 |
| 1.12s | 三点 loading |
| 2.6s | 退场开始，500ms：插画上移淡出、文字上移模糊、字标/内框/点阵/星点淡出 |
| 3.1s | 结束，回调 `onFinish` |
| 全程 | 点画面提前退场；`onLeaving` 在退场起点回调一次 |

- 时序常量在 `HonorSplash.kt`：`HOLD_MS = 2600L`、`FADE_MS = 500`。
- `preview.html` 的 `T_EXIT = 2600 / FADE = 500 / GAP = 720` 与 Compose 一致；0.4× 时 CSS 用
  `document.getAnimations().playbackRate`、JS 计时器按同倍率换算，两边不会错位。
- 系统「动画时长缩放 = 0」或 `prefers-reduced-motion`：取消位移/缩放/闪烁，保留静态构图与退场。

## 5. 与 Compose 的对应

`app/app/src/main/kotlin/top/honorhook/ui/splash/HonorSplash.kt`：

| 设计 | 实现 |
|---|---|
| 纯粉底 | `Modifier.background(PinkBg)`，不画渐变 |
| 插画 68% W / top 13.5% H | `Image(painterResource(R.drawable.splash_miku_bg), ContentScale.Fit, Modifier.fillMaxWidth(.68f).aspectRatio(1184f/1584f).offset(y = h*.135f))` |
| 字标/内框/四角/点阵 | `Canvas` 一次画完；点阵只算一次（`remember(wPx,hPx)`） |
| 小星闪烁 | `rememberInfiniteTransition` 读相位，绘制期算 alpha |
| 标题三段 | 三个 `Text` 叠 `Modifier.titleIn(Animatable)`，在 `graphicsLayer` 读值，不触发重组 |
| 点按跳过 | 整页 `pointerInput { detectTapGestures { leave() } }`，`leaving` 幂等 |
| 系统栏 | `DisposableEffect` 固定深色图标，退出还原 |
| 状态栏/导航栏颜色 | 透明，露出粉底 |

素材：`app/app/src/main/res/drawable-nodpi/splash_miku_bg.webp`（139 KB，来自 `miku-pink.webp`）。
`drawable-nodpi` 不随密度缩放，`ContentScale.Fit` 保持原比例。

## 6. 变更清单（本次）

- 重写 `app/app/src/main/kotlin/top/honorhook/ui/splash/HonorSplash.kt`（抠像版 → 粉底整图版）。
- 新增 `app/app/src/main/res/drawable-nodpi/splash_miku_bg.webp`。
- `app/app/src/main/res/values/colors.xml`、`values-night/colors.xml` 的 `splash_bg` 改 `#F8BEC6`。
- `docs/design/splash-anime/`：`preview.html`、`README.md`、`miku-pink.webp`、`still-pink.png`；
  旧的浅/深 still 与橘底原图移入 `archive/`。
- 未改 `MainActivity.kt` 的 splash 闸门与 `HonorSplash` 签名；未改 Miku 主题背景。

## 7. 验收

- [ ] 冷启动：系统启动画面 → 自绘 splash 无闪白/闪灰（`splash_bg` 与粉底同值）。
- [ ] 浅色/深色系统下 splash 都是同一个粉色画面；退出后系统栏图标还原。
- [ ] 点画面立即退场，且只回调一次 `onLeaving`；4s 兜底不冲突。
- [ ] 开启「减少动画」：无位移/缩放/闪烁，2.6s 后正常退场。
- [ ] 小屏（如 360×640）与平板/折叠屏：插画不裁切、标题不换行、点阵不溢出。
- [ ] 与 Miku 主题切换互不干扰（splash 固定，不读主题色）。

## 8. 风险与待确认

- 插画为用户提供/网络素材，发布前需确认授权；角色是「初音未来」二创，界面文案不写官方名义。
- 若真机上插画边缘出现极淡矩形（广色域/色彩管理差异），把页面底色调成插画边缘实际色值即可；
  概率低，因为当前采样四角与边框众数都是 `#F8BEC6`。
- 真机尚未实测（浏览器/截图通道不可用）；当前校验为 resvg 静态渲染 + JS 语法 + 结构检查。
