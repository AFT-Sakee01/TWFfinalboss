# 天启骑士与终钟遗兵 1.34.2 · Forge

请在 Minecraft Java 1.20.1、Forge 47.4.32 和 Java 17 下使用。以暮色森林 4.3.2508 为城堡目标版本。运行 `./gradlew -PweaponsOnly=false releaseKnight` 在 dist 目录生成整合版。

共享宝箱从六件武器和四件遗甲中等权抽取。终局会清场并改变城堡地形，胜利后需前往另一座城堡再战。[战利品与遗甲](../docs/LOOT.md) · [清场与检查点](boss-dev/RUINS.md)

关闭游戏后备份存档，移出旧版 twffinalboss，把 mods 下的 JAR 放入对应实例的 mods 目录。联机时两端使用同一版本。

默认自动选择 OpenGL 或已安装的 VulkanMod。1.20.1 不能加载 NVIDIA 1.21.1 渲染器。请将 NeoForge 版装到另一个实例，不要混用两版 JAR。
