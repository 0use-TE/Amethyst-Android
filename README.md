# Amethyst Android

在 Android 手机和平板上运行 Minecraft Java 版。

[下载 ARM64 APK](https://github.com/0use-TE/Amethyst-Android/releases/download/v1.0.7/Amethyst-Android-1.0.7-arm64.apk) · [发行说明](https://github.com/0use-TE/Amethyst-Android/releases/tag/v1.0.7) · [项目主页](https://0use.net/Amethyst-Android/)

- **独立实例** · 原版、NeoForge、Forge、Fabric、Quilt
- **模组管理** · 批量导入 JAR、启停、Modrinth 下载和更新
- **触控** · 经典方向键、摇杆、TouchController 自动安装
- **多账号** · 微软、离线、自定义 Authlib-Injector 认证
- **USB 自动化** · 通过 CLI / MCP 导入模组、启动游戏、读日志和截图

ARM64 安装包内置 Java 8 和 Java 21。正式版在「工具 → 检查更新」管理 GitHub 自动更新。

## USB 自动化

在「工具箱 → USB 自动化」启用接口，连接已授权的 ADB 设备。

```bash
python tools/amethyst_usb.py pair
python tools/amethyst_usb.py --help
python tools/amethyst_usb.py mcp
```

## 构建

准备 JDK 21、Android SDK 37、NDK 27.3.13750724 和 Python 3。

```bash
git submodule update --init --recursive
python tools/prepare_arm64_runtime.py
./gradlew :app_pojavlauncher:assembleRelease
```

Windows 使用 `gradlew.bat`。正式签名使用 `AMETHYST_SIGNING_KEYSTORE` 和 `AMETHYST_SIGNING_PASSWORD`，密钥别名为 `amethyst-release`。

## 致谢与许可

本项目基于 [Angel Aura Amethyst](https://github.com/AngelAuraMC/Amethyst-Android)，采用 [LGPL-3.0](LICENSE)。运行时来自 [AngelAuraMC OpenJDK 构建](https://github.com/AngelAuraMC/angelauramc-openjdk-build)。[Authlib-Injector 1.2.8](https://github.com/yushijinhun/authlib-injector/tree/v1.2.8) 使用 AGPL-3.0。完整依赖致谢见[上游 README](https://github.com/AngelAuraMC/Amethyst-Android/blob/v3_openjdk/README.md#credits--dependencies)。
