# 随标 · ELAN 联动标注助手

给 [ELAN 7.1](https://mpi.nl/tools/elan/) 用的桌面标注助手：贴着 ELAN 开一个小窗口，用快捷键和几颗按钮完成课堂视频的时间标签标注，结果直接写回 ELAN 项目文件。

![界面预览](docs/preview.png)

## 能做什么

- **边看边记**：教师开始讲解按 `Alt + 1`，讲完再按一次，标注区间自动落在播放头上。
- **标固定片段**：在 ELAN 时间轴拖出一段 → 点「标选区」→ 选标签写入。写完播放位置回到选区起点，同一段可以连着标好几层，也可以反复回看。
- **标签库全量可见**：标签库里每个标签都列在标注区，按标注层归类。绑了快捷键的带绿色键位方块，没绑的用浅色区分，两者都能直接点。
- **文字指令**：底部指令栏支持「跳到 01:39.000」「刚才3秒 微笑」「结束讲解」等固定句式。
- **错误看得见**：出错时窗口顶部弹出红色警示条说明原因，12 秒后自动收起。

## 目录结构

```
suibiao/
  src/                    源码
    SuiBiaoLive.java      随标辅助窗，挂在 ELAN 的 JVM 里运行
    LiveLauncher.cs       启动器：找到 ELAN，拉起带随标的 JVM
    ElanPaths.cs          ELAN 安装路径查找
    LayoutPreview.java    离线排版预览：不连 ELAN 也能渲染界面
    build-live.ps1        构建脚本
    defaults.xml          16 层 43 个标签的初始标签库
    types.xml/prefs.xml   语言学类型与 ELAN 偏好模板
  README.md               使用说明
  elan-7.1-windows/       可直接分发的版本
docs/preview.png          界面预览图
```

## 构建

构建需要 JDK 17 及以上；启动器用系统自带的 .NET Framework 编译器。

```powershell
cd suibiao/src
powershell -ExecutionPolicy Bypass -File ./build-live.ps1 -Jdk "D:\devEnvironment\JDK17"
```

产物是 `suibiao/SuiBiaoPanel.jar` 和 `suibiao/SuiBiaoLive.exe`，两者放在同一目录即可运行。
运行时不需要装 JDK——随标借用 ELAN 自带的 Java。

## 使用

完整用法见 [suibiao/README.md](suibiao/README.md)。

## 兼容性

- 已在 Windows 11 + ELAN 7.1 绿色版验证。联动依赖 ELAN 7.1 的 Java 接口，其他版本需要另行验证。
- 支持不同盘符、中文和带空格的路径。
- 只能写入独立可对齐的时间层，要求 ELAN 处于正常时间传播模式、使用非受控词表。ELAN 自身的标注与编辑功能不受影响。
