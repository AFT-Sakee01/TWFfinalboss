# 天启骑士与终钟遗兵 1.32.0 · 渲染兼容

适用 Minecraft Java 1.20.1、Forge 47.4.32、Java 17。最终城堡使用暮色森林 4.3.2508。本版包含 1.30.0 的渲染改动，保留 1000 点生命、六件遗兵、11 种守军、封印和原有网络协议。

## 安装

1. 关闭游戏，备份存档。移出旧的 `twffinalboss`，将 `twffinalboss-1.20.1-1.32.0-knight.jar` 放入 `mods`，同一实例只保留一份。联机建议两端使用同版本。
2. 使用普通 OpenGL 的玩家可以直接启动。要用 Vulkan，另在客户端安装 [VulkanMod Forge 0.8](https://www.curseforge.com/minecraft/mc-mods/vulkanmod-unofficial-forge-port/files/9289384)。发行包不含第三方渲染器或原生库，服务端不需要安装渲染器。
3. 保持默认设置。进入游戏后在 `logs/latest.log` 搜索 `TWF rendering`。本次 Vulkan 实测日志包含 `VULKAN (requested AUTO, API Vulkan 1.3.301, Qualcomm)`。确认实际后端时看 `API` 字段，手选模式仅改变模组的绘制方式。

直接安装对应版本的 JAR 即可。

## 客户端设置

关闭游戏后编辑 `config/twffinalboss-visuals.toml` 中的 `renderer`，再启动游戏。已有配置会补入默认值。

| 设置 | 适用情况 |
| --- | --- |
| `renderer = "AUTO"` | 默认。识别 VulkanMod、Vulkan、Zink 和已知 Remix 标识。普通 OpenGL 3.3+ 继续使用显卡实例化。 |
| `renderer = "VULKAN"` | 外部 Vulkan 渲染器未被识别时手动选择。使用原版网格绘制天空、光束、晶弹和预警。 |
| `renderer = "RTX_REMIX"` | 为与 1.20.1 匹配的外部桥接器准备实体材质。可单独测试模型和预警。 |
| `renderer = "MESH"` | 其他渲染器出现黑屏或着色器冲突时，跳过本模组全部自定义 GLSL 和 OpenGL 实例化。 |

兼容模式保留火花、尾迹、隔墙来弹提示和两波风暴预警，天空改为网格星空。大批弹幕按四边形分批提交，可能增加 CPU 开销。六件武器的特效与骑士统一使用粒子阶段。对 VulkanMod Forge 0.8 与暮色森林的组合，启动时提前为大型城堡区块分配索引缓冲，避免绘制期间扩容影响星空。

`astralSky = false` 可关闭额外天空。普通 OpenGL 下单独关闭实例化可设 `gpuEffects = false`。两项都不改变服务端判定。

## RTX Remix 的适用范围

[NVIDIA 官方 Minecraft 渲染器](https://github.com/NVIDIAGameWorks/rtx-remix-minecraft)面向 1.21.1，[Forge 组件](https://github.com/NVIDIAGameWorks/rtx-remix-minecraft/blob/main/versions/1.21.1/forge/src/main/resources/META-INF/mods.toml)要求 52 系列或更新。请勿将它装入本版 Forge 47 实例。开启兼容模式不会启用光线追踪、DLSS 或替换游戏后端。

骑士、封印、草人、守军弹体和预警通过标准实体图层提交带 UV、法线、颜色和光照的顶点。资源包可覆盖 `assets/twffinalboss/textures/entity/remix/` 下的 `knight`、`sigil`、`target`、`bolt`、`ward` 贴图和对应的 `_s.png`。守军的 `garrison_s.png` 按模型中的发光材质编号生成，遵循 [Remix 的 LabPBR 贴图说明](https://github.com/NVIDIAGameWorks/rtx-remix-minecraft/blob/main/docs/RESOURCE_PACKS.md)。

在本机实测了 Forge 客户端的实体顶点格式、材质加载和战斗流程。未实测 NVIDIA 路径追踪、外部桥接器捕获或两个渲染器同时运行。

## 复测

在创造模式的最终城堡主塔顶输入 `/twfboss demo`，按 **R** 切换练习，或用 `/twfboss finale` 直接测试终局。输入 `/twfboss range leave` 退出。

源码附带的 `Play-Knight-Vulkan.cmd` 使用独立开发目录。开发环境需备好 ForgeGradle 缓存、映射后的暮色森林和 VulkanMod Forge 依赖。可通过 `TWILIGHT_DEV_JAR`、`VULKAN_DEV_JAR` 指定开发包。测试用的 Windows ARM64 Java 另加载了 LWJGL 3.3.1 同架构的 shaderc 与 VMA，`VULKAN_NATIVES` 可指定这两个 DLL 的目录。普通玩家直接使用前面的 JAR 安装步骤。
