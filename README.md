# 天启骑士与终钟遗兵

在暮色森林最终城堡迎战天启骑士。两条版本线均包含 11 种守军、三重封印、六件遗兵、联机战斗和可重复练习的演示模式。

[下载 1.32.0](https://github.com/AFT-Sakee01/TWFfinalboss/releases/tag/v1.32.0) · [测试记录](docs/verification.txt)

| Minecraft Java | 加载器 | Java | 暮色森林测试版 | 安装文件 |
| --- | --- | --- | --- | --- |
| 1.20.1 | Forge 47.4.32 | 17 | 4.3.2508 | [Forge JAR](https://github.com/AFT-Sakee01/TWFfinalboss/releases/download/v1.32.0/twffinalboss-1.20.1-1.32.0-knight.jar) |
| 1.21.1 | NeoForge 21.1.265 | 21 | 4.8.3345 | [NeoForge JAR](https://github.com/AFT-Sakee01/TWFfinalboss/releases/download/v1.32.0/twffinalboss-1.21.1-neoforge-1.32.0.jar) |

关闭游戏、备份存档，在对应实例的 `mods` 文件夹只保留一份骑士模组。自然城堡需要相应版本的暮色森林。请分开使用两个实例，联机双方应安装相同版本的玩法模组。

![NeoForge 城堡技能练习，普通渲染预览](docs/castle-practice.png)

## 渲染兼容

- [Forge 1.20.1](forge-1.20.1/README.md) 支持普通 OpenGL 和 VulkanMod Forge。客户端按已安装的渲染器自动选择绘制方式。
- [NeoForge 1.21.1](neoforge-1.21.1/README.md) 直接识别 NVIDIA 官方 NeoForge RTX Remix 组件。已验证官方 Java 捕获器、材质、真实城堡战斗和原生库缺失时的回退。尚未实测 NVIDIA 路径追踪。上图是没有启用光追的游戏画面。
- 可选的 [Remix Chunk Fix](https://github.com/AFT-Sakee01/rtx-remix-chunk-fix) 独立发布，处理区块遍历和跨区块双箱。

## 开发

两个子目录是独立的 Gradle 工程。进入所需目录，并使用表中对应的 JDK。

| 目录 | Windows 构建命令 | 输出 |
| --- | --- | --- |
| forge-1.20.1 | `.\gradlew.bat -PweaponsOnly=false releaseKnight` | dist |
| neoforge-1.21.1 | `.\gradlew.bat build` | build/libs |

Linux 和 macOS 使用 `./gradlew`。开发目录位于 Windows OneDrive 时，Gradle 临时输出会转到本机的 LocalAppData 目录。独立发行包见 Releases。

Apocalypse Knight and Relics of the Final Toll includes a boss encounter, eleven castle defenders, six weapons and a practice mode for Minecraft Java. Install one build matching your game and loader. External mods and native renderers are distributed separately.
