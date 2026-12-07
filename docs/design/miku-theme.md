# 初音主题（Miku）视觉语言

> 2026-12-06 加第五套背景主题；2026-12-07 用户反馈「细节还是不够，变化太小了」后重做。
> 这里记录**为什么这么画**与改哪里，不重复组件源码。

## 一、目标

第一版只换了背景 + `colorScheme.primary` + 12 个入口图标，卡片、顶栏、底栏、开关、徽章
仍是 Miuix 默认，整体读成「同一套界面换了个蓝绿色」。这一版把初音主题补成一套完整语言：
**青绿 + 品红 + 奶油 + 深青**，让背景、卡片、强调件、图标、状态卡同时说话。

## 二、色板（唯一事实源 `Theme.kt`）

| token | 浅色 | 深色 | 用途 |
|---|---|---|---|
| `MikuTeal` | `#4FC3B8` | `#9FE6DE`（背景里提亮） | 主色、包边起点、音符、点阵 |
| `MikuPink` | `#E85A9A` | `#F08AB8`（背景里提亮） | 第二色、包边中点、`secondary` |
| `MikuWarm` | `#E98A2B` | `#F4A64A` | 少量暖点（像素块 / 星光），不进入主界面大面积 |
| `MikuCream` | `#FFF7EA` | — | 卡片磨砂底 |
| `MikuDeep` | — | `#0E1F1D` | 深色卡片底 / 投影 |

- `MikuPrimary = MikuTeal`；`lightColors/darkColors` 只覆盖 `primary`，其余仍 Miuix 默认。
- 在 `frostedScheme` 里追加：`secondary = MikuPink`；`secondaryContainer` 浅 `#FBE0EA` /
  深 `#3A1F2B`；`surfaceContainer` 初音浅 `#FFF7EA` α.86 / 深 `#0E1F1D` α.80。
- `themeAccent(base)`：科技蓝 → `techAccent`；初音 → `mikuAccent`（亮暗三档青绿/品红）；
  其余原样。`IconBadge`、工具箱磁贴、首页信息行因此一起换色，不再是原神紫/草绿。

## 三、背景（`MikuBackdrop.kt`）

静态绘制，不建动画时钟（沿用 2026-11-28「科技蓝删粒子」的静态口径）：

1. 奶油 → 淡粉 → 薄荷（深色：墨绿 → 深青 → 近黑）竖向渐变。
2. 左上青绿、右上品红双色柔光。
3. 中部粉色缎带曲线（α≈0.07），给静态背景方向感。
4. 上半屏五线谱 + 三个八分音符（青绿/品红），与卡片内层同一语言。
5. 右上超大「01」：`sans-serif-black`，`textSize = 46% W`，α≈0.06，压在顶栏/标题后。
6. 双圆环（青绿/品红）、底部 46% 点阵、四角 L 角标 + 内框、8 颗四角星、左侧像素块。
7. 右下角色水印 `splash_miku_bg`（α 0.075/0.10）。

所有装饰 α ≤ 0.18；卡片仍不透明，文字对比度不依赖背景。

## 四、卡片（`Card.kt`）

- 包边：初音走 **青绿 → 品红 → 青绿** 对角渐变（`drawPath(brush=…)`），浅色 α.48 / 深色 α.62。
- 投影：浅色用青绿、深色用 `MikuDeep`，仍是三圈几何膨胀（无离屏模糊）。
- 内层几何（裁剪在 squircle 路径内，画在内容之下）：
  - 顶部 2dp 青绿→品红细带；
  - 10–19dp 高的四条五线谱 + 右上两个八分音符；
  - 右上角三颗 2×2 像素点（「01」数字感）。
  透明度 0.04–0.16，只做材质，不抢文字。
- 圆角：`ThemeShape.cardRadius` 在初音下 `base + 2dp`，比默认更圆一点。
- 高光：初音用 `#D8FFF8` 的冷白，不用纯白。

## 五、其他组件

- **首页状态卡**：初音浅 `#D9F6F0` / 深 `#12302C`；图标 tint `MikuTeal`（不再落回花园绿）。
- **图标徽章**：`IconBadge` 走 `themeAccent`，所以首页信息行、设置行、功能页统一青绿/品红。
- **12 个初音入口图标**：`MikuIconBadge` 奶油圆 `#FFFDF8` + 淡粉描边，56dp 圆 / 48dp 人物；
  科技蓝 flat 分支不变。
- **首页萤火虫**：初音主题下关闭（随机彩点与海报语言冲突），动感交给 splash 与背景音符。
- **主题选择器**：第五档「初音」，accent `#39C5BB`，徽标 `AppIcons.Flare`。
- **splash**：粉色插画整图版（见 `design/splash-anime/README.md`），冷启动 `splash_bg=#F8BEC6`。

## 六、边界

- 所有分支只在 `AppSettings.mikuSkin == true` 时生效；插画 / 花园 / 科技蓝 / 纯色完全不受影响。
- 没有新增依赖、没有新增动画时钟；卡片内层只画几何，滚动时不额外分配位图。
- 真机截图通道（`android_screenshot`）仍不可用，视觉验收需要用户装 debug APK 目测；
  `bash tools/dev.sh build` 已通过，`tools/dev.sh test` 已通过。

## 七、验收

- [x] `bash tools/dev.sh build` 通过（增量 7s）。
- [x] `bash tools/dev.sh test` 通过（12s）。
- [ ] 真机安装后检查：浅/深两套、四页切换、开关/选中态、卡片包边与音符不抢字。
- [ ] 切回插画/花园/科技蓝确认无回归。
