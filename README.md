# fqsave · 番茄本地下载

番茄免费小说（`com.dragon.read`）的 **LSPosed 模块**：不实现任何解密算法，只复用宿主自己的解密例程，把整本小说（含插图）落盘为本地 TXT / 图文 HTML。

## 功能

- **在阅读页顶栏加一个「保存」按钮**：它会通过 Compose 语义树按特征找到宿主原生的「下载」按钮，叠出一个同样尺寸、同样间距的按钮，并跟随顶栏显隐和深浅色；找不到时会退回可拖动的悬浮按钮，并记录失败原因。
- **整本导出到 `Download/番茄本地/<书名>/`**
  - `<书名>.txt`：纯文本，插图处留`［插图］`占位
  - `<书名>.html`：图文混排，插图走相对路径，可直接用手机浏览器看
  - `插图/i0001.jpg`：插图本体（编号接续旧文件，不会覆盖旧图）
  - `_导出报告.txt`：逐章字数、插图数与校对结论
  - `_运行日志.txt`：抓取、排序、保存过程
- **增量合并**：追更时先读旧的 txt / html，按章合并（同章取更全的那份），旧内容不丢；插入新章也能按序号落到正确位置。
- **自动保存**：抓到章节后静默若干秒判定下载完成，自动合并落盘（可在保存页开关与调整秒数）。
- **章节顺序**：按「宿主自带序号 → 章节名第N章 → chapterId 数值 → 抓取顺序」四级策略挑一个最可信的键整本排序。
- **HyperOS 4 / miuix 风格界面**：保存页与导出 HTML 共用同一套设计令牌（圆角卡片、磨砂吸顶栏、深浅色、过渡动画）；HTML 版支持离线搜索，支持分章虚拟列表与防抖/时间切片，长书也流畅。

## 目标版本

- 宿主：番茄免费小说 `7.4.5.32`（`com.dragon.read`）
- 最低 Android 8.0（API 26），需安装 LSPosed，作用域勾选番茄免费小说

## 构建

仓库用手动链路构建（`build.sh`）：`aapt2 → javac → d8 → 打包 classes.dex → zipalign → apksigner`，不需要 Gradle。

- 本机：`bash build.sh`（需 Android SDK 的 build-tools 与 `lib/api-82.jar`）
- CI：推送到 `main` 即由 GitHub Actions 构建，产物 `out/fq-local-save.apk` 作为 artifact `fq-local-save-apk` 上传
- 测试：`bash test/run.sh`（纯 JVM 跑，无需真机）

## 安装使用

1. 安装构建产出的 APK，在 LSPosed 中启用并勾选番茄免费小说，重启宿主。
2. 打开番茄进入阅读页，点顶栏「保存」按钮（或回退后的悬浮按钮）。
3. 在保存页选择格式、章节范围，点「开始保存」；结果会显示保存路径与章节/插图表。
4. 导出文件在 `Download/番茄本地/<书名>/`。

## 目录结构

```
app/                    模块源码
  AndroidManifest.xml   LSPosed 模块声明与作用域
  assets/xposed_init    入口类
  src/com/fq/localsave/ 抓取(Hooks)、状态(Store)、导出(Exporter/Library/HtmlLib)、
                        界面(Ui/TopBar/SavePanel/Miuix/HtmlTemplate)
lib/api-82.jar          Xposed API
test/                   纯 JVM 单元与端到端测试
tools/zipalign.py       纯 Python 对齐工具
build.sh                手动构建脚本
.github/workflows/      CI（构建 + 测试 + 上传 artifact）
```

## 说明

模块只做「拿密文 → 调宿主解密 → 落盘」，不绕过任何付费或权限校验；导出内容完全来自宿主自己解密的结果。
