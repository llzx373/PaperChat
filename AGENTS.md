# PaperChat 开发约定

## ADB 安装

- 本机为小米 / HyperOS，`adb install` 会弹出安全中心的「USB安装提示」并倒计时，超时按用户取消处理。
- 一律使用 `scripts/install-apk.ps1` 安装 APK；脚本会自动点击「继续安装」，不要直接调用 `adb install`。

## 页面转场

- 所有页面级切换必须使用 `com.paperchat.ui.motion.InkPageTransition`，不要直接使用 `Crossfade`、`AnimatedVisibility`、`AnimatedContent`、`slideIn*` 或任何横滑/缩放转场。
- 新增页面：只增加页面枚举值（或 sealed class 分支）和对应的 `when` 分支，动画由模块统一处理。
- 当前阶段仅开放 `MotionScale.REDUCED` + `PageTransitionStyle.PAGE_COVER`，运行层强制使用；`INK_BLUR` 代码暂时屏蔽，不得在未重新评审前恢复入口，实施与验证记录见 `docs/archive/PageTransition-InkBlur-Plan.md`。
- 翻页覆盖由 `PageCoverPageTransition.kt` 统一实现，导航事件必须显式指定 `PageTransitionMotion`：左/右覆盖进入、左/右退出显露或淡化；不得再按页面层级自动推断方向。
- 会话列表从左侧覆盖并向左退出；选择其他会话或新建会话从右侧进入。设置与详情页从右侧覆盖并向右退出。
- 时长、旧页淡出比例、新页延迟、空间错相、模糊、位移、覆盖接缝阴影与进出种子集中在 `InkTransitionDefaults`，不要在调用点硬编码。
- 单个元素（列表项、提示条、按钮）进出使用 `Modifier.inkDissolve`，不要套整页转场。
- `PaperSurface` 只画一次；页面内容不再自带纸张背景、阴影或圆角。
- 转场期间两层页面均拦截指针事件；覆盖进入时新页在上层，退出显露时旧页在上层。

详细规范见 `docs/PRD-and-Design.md` 4.4「页面转场实现约定」与 `README.md`「开发约定」。
