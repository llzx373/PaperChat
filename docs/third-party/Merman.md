# Merman 0.10.0

- 项目：https://github.com/Latias94/merman
- Android 组件：`merman-android-v0.10.0.aar`（本地坐标 `io.merman:merman-android:0.10.0`），SHA-256 `34dd4d3d7f9935cd49501c2fab9b380a241f3a74ffd55e088b1fdf373344f5e4`。
- 许可证：MIT OR Apache-2.0。
- 随组件分发的第三方组件（包括 Eclipse ELK 的 EPL-2.0 实现、Mermaid 行为参考、KaTeX 字体等）保留各自许可证；完整清单与许可证原文随 APK 打包在 `META-INF/THIRD_PARTY_LICENSES/` 下。

## 引入范围

- 仅使用 Android AAR 中的 `io.merman.Merman.renderSvg` 与 `resvg-safe` 输出管线。
- 不启用 PNG / JPEG / PDF 导出，不启用 WebView，不加载任何 JavaScript 运行时。
- 支持 `arm64-v8a` 与 `x86_64` 两个 ABI；`app/build.gradle.kts` 的 `ndk.abiFilters` 已同步限制。
- AAR 体积约 24.7 MB；解包后 `arm64-v8a` 原生库约 25.4 MB、`x86_64` 约 29.6 MB。Play App Bundle 按 ABI 分发，单设备仅包含其中一个。

## 已验证的图族

在 Android 模拟器上通过 `MermaidRenderTest` 验证了 SVG 解析与栅格化：

- flowchart、sequence、class、state、ER
- pie、gantt、mindmap、timeline、journey
- gitGraph、quadrantChart、xychart、sankey、requirement

Merman 还声明支持 block、architecture、C4、packet、radar、treemap、kanban、venn、ishikawa、usecase、swimlane 等家族；这些尚未逐族验证，渲染失败时会回退为源码块。

## AndroidSVG 兼容处理

AndroidSVG 1.4 不认识 SVG 2 的 `orient="auto-start-reverse"`。渲染前会把该值替换为 `auto`，否则 sequence / state 等使用 marker 的图会解析失败。该替换只影响 start marker 的方向，不影响图形结构。

## MIT License

Copyright (c) 2026 Latias94

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## Apache License 2.0

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.

## Eclipse Layout Kernel (ELK)

Merman 的默认 Android 产物包含 Eclipse ELK 布局实现的 Rust 翻译版本，
按 EPL-2.0（或 GPL-3.0-or-later）分发，本项目选择 EPL-2.0。
许可证原文随 APK 打包在 `META-INF/THIRD_PARTY_LICENSES/eclipse-elk/LICENSE.md`。

## AndroidSVG 1.4

- 项目：https://github.com/BigBadaboom/androidsvg
- 许可证：Apache License 2.0
- 用途：将 Merman 生成的 SVG 栅格化为位图。
