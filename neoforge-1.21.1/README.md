# 天启骑士与终钟遗兵 · NeoForge 1.21.1

在暮色森林最终城堡挑战 11 种守军，解开三重封印，迎战天启骑士。整合版包含六件遗兵、联机战斗、技能练习和演示模式。

## 安装

1. 使用 Minecraft Java 1.21.1、Java 21 和 [NeoForge 21.1.265](https://neoforged.net/) 或相同 21.1 系列的更新版本。新建独立实例，保留原存档备份。
2. 将 [twffinalboss-1.21.1-neoforge-1.32.0.jar](https://github.com/AFT-Sakee01/TWFfinalboss/releases/download/v1.32.0/twffinalboss-1.21.1-neoforge-1.32.0.jar) 放进 `mods`。进入自然城堡需要[暮色森林 4.8.3345](https://www.curseforge.com/minecraft/mc-mods/the-twilight-forest/files/7797302)。联机时客户端和服务端使用相同的玩法模组。
3. 创造模式下可在最终城堡主塔顶使用 `/twfboss demo`。用 **R** 打开招式面板，`/twfboss range leave` 退出练习。可用 `/twfboss finale` 单独体验终局。

## NVIDIA RTX Remix

不安装外部渲染器时默认使用 OpenGL。需要光追时，在满足 [NVIDIA 硬件和驱动要求](https://github.com/NVIDIAGameWorks/rtx-remix-minecraft#requirements) 的客户端安装 **Minecraft 1.21.1 NeoForge 完整渲染器**，保留 `config/twffinalboss-visuals.toml` 的 `renderer = "AUTO"`。勿把 Fabric 版或缺少原生运行库的 thin JAR 当作完整渲染器。无需同时安装 VulkanMod。服务器无需安装渲染器。

本次对接 [NVIDIA 官方源码 aca09af](https://github.com/NVIDIAGameWorks/rtx-remix-minecraft/tree/aca09afafe4e779d940c80fcac97d4b5daa51996) 的 NeoForge 组件。若[公开发行页](https://github.com/NVIDIAGameWorks/rtx-remix-minecraft/releases)仅有 Fabric 安装器，可按[官方构建指南](https://github.com/NVIDIAGameWorks/rtx-remix-minecraft/blob/aca09afafe4e779d940c80fcac97d4b5daa51996/docs/GETTING_STARTED.md)准备 JDK 21、Git、Visual Studio C++ 工具链及运行库，使用以下 Windows 命令生成完整的 x64 版。

```powershell
git clone https://github.com/NVIDIAGameWorks/rtx-remix-minecraft.git
Set-Location rtx-remix-minecraft
git checkout aca09afafe4e779d940c80fcac97d4b5daa51996
.\gradlew.bat package "-PmcVersion=1.21.1" "-Ploader=neoforge" -Parch=win64
```

成品位于 `versions/1.21.1/neoforge/build/distributions/`。ARM64 Java 需改用 `-Parch=arm64` 和相应工具链。

在 `logs/latest.log` 搜索 `TWF rendering: RTX_REMIX` 可确认本模组选择了兼容路径。光追是否启动请看 NVIDIA 自身日志和游戏内开关。若原生库缺失且渲染器初始化失败，模组会在本次会话恢复普通地形绘制。

骑士、封印、草人、守军和弹体使用标准实体图层。每个图层最多提交 4,096 个顶点。护甲和半透明特效分层，武器、战利品和实体带有 LabPBR 材质。光追开启时保留 NVIDIA 天空。技能预警在画面合成后、界面前绘制，可能透过方块显示，伤害仍由服务器计算。

## 验证和构建

使用 Java 21 在本目录执行以下命令。外部 JAR 路径需指向对应的 1.21.1 NeoForge 文件。

```powershell
.\gradlew.bat build
.\gradlew.bat runGameTestServer -PknightCastle "-PtwilightJar=C:\mods\twilightforest.jar"
.\gradlew.bat runClient -PknightSmoke -PremixProviderCheck "-PremixJar=C:\mods\rtx-remix-renderer-neoforge.jar"
.\gradlew.bat runClient -PknightBattle -PknightCastle -PknightRange -PknightRangeCheck "-PtwilightJar=C:\mods\twilightforest.jar" "-PremixJar=C:\mods\rtx-remix-renderer-neoforge.jar"
```

1.32.0 已通过 256 项服务端测试。实际加载官方 Java 捕获组件后，飞行骑士的 26,808 个顶点完整提交到 8 个图层。测试机使用 Adreno 显卡，未启用原生路径追踪。安装包预览均为普通渲染画面。未验证跨 Minecraft 大版本直接升级存档。
