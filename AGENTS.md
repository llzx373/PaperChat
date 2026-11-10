# PaperChat 开发约定

## 页面转场

- 所有页面级切换必须使用 `com.paperchat.ui.motion.InkPageTransition`，不要直接使用 `Crossfade`、`AnimatedVisibility`、`AnimatedContent`、`slideIn*` 或任何横滑/缩放转场。
- 新增页面：只增加页面枚举值（或 sealed class 分支）和对应的 `when` 分支，动画由模块统一处理。
- 当前阶段仅开放 `MotionScale.REDUCED` + `PageTransitionStyle.FADE`，运行层强制使用；`INK_BLUR` 代码暂时屏蔽，不得在未重新评审前恢复入口，实施与验证记录见 `docs/PageTransition-InkBlur-Plan.md`。
- 时长、旧页淡出比例、新页延迟、空间错相、模糊、位移与进出种子集中在 `InkTransitionDefaults`，不要在调用点硬编码。
- 单个元素（列表项、提示条、按钮）进出使用 `Modifier.inkDissolve`，不要套整页转场。
- `PaperSurface` 只画一次；页面内容不再自带纸张背景、阴影或圆角。
- 转场期间两层页面均拦截指针事件，新页在上层。

详细规范见 `docs/PRD-and-Design.md` 4.4「页面转场实现约定」与 `README.md`「开发约定」。
