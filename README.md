# 天启骑士与终钟遗兵

在暮色森林最终城堡迎战天启骑士。两条版本线均包含 11 种守军、三重封印、六件遗兵、四件终钟遗甲、联机战斗和可重复练习的演示模式。

主线 **1.34.2** 请按下方[构建说明](#开发)生成安装包。[战利品列表与防具技能](docs/LOOT.md) · [历史发布 1.32.0](https://github.com/AFT-Sakee01/TWFfinalboss/releases/tag/v1.32.0) · [历史测试记录](docs/verification.txt)

| Minecraft Java | 加载器 | Java | 暮色森林测试版 | 旧版 1.32.0 安装文件 |
| --- | --- | --- | --- | --- |
| 1.20.1 | Forge 47.4.32 | 17 | 4.3.2508 | [Forge JAR](https://github.com/AFT-Sakee01/TWFfinalboss/releases/download/v1.32.0/twffinalboss-1.20.1-1.32.0-knight.jar) |
| 1.21.1 | NeoForge 21.1.265 | 21 | 4.8.3345 | [NeoForge JAR](https://github.com/AFT-Sakee01/TWFfinalboss/releases/download/v1.32.0/twffinalboss-1.21.1-neoforge-1.32.0.jar) |

关闭游戏、备份存档，在对应实例的 `mods` 文件夹只保留一份骑士模组。自然城堡需要相应版本的暮色森林。请分开使用两个实例，联机双方应安装相同版本的玩法模组。

![NeoForge 城堡技能练习，普通渲染预览](docs/castle-practice.png)

## 1.34.2 · 天启骑士战利品

正式战斗撑过 30 秒终局后，在结算落点附近开箱。整队生成一个带原版战利品表的箱子，首次开启时结算，队伍人数不改变数量。若没有安全位置放箱，第一位符合条件的幸存者代收一份。演示与练习不发奖励。

- **天启骑士奖杯**固定 1 座。放置时面向玩家，发出 8 级光，打碎可回收。原有封印挑战和天启王冠另算。
- **终钟遗兵与遗甲**共十件。每次从六件武器和四件防具中等权抽取，允许重复。每箱获得 1、2、3 件装备的概率分别为 88%、10%、2%。合格幸存者首次通关时还会解锁四件防具的锻造配方。
- **暮色珍宝**额外抽 2～4 次。每种炽铁锭、骑士金属锭、砷铅铁矿石的权重为 6，雪怪首领毛皮、炽热的血液、炽热之泪、魔豆各为 4，生命符咒 II、保管符咒 III 各为 1。未加载暮色森林时这部分留空。

穿两件遗甲后可擦弹或精准格挡拾星。穿四件并蓄满三颗星后按 **G** 展翼护队，再按一次放出十二星矛。旧存档的 `/twfboss reward` 保留 1～6 号武器，7～10 号依次为战盔、胸铠、护腿和战靴。

用遗兵近战或技能打伤骑士，会从命中时的骑士位置反射五发扇形弹幕。蓝紫光球出现时立即横移，弹幕在 0.3 秒后射向原位置。同一轮仅伤害攻击者一次，基础伤害 8 点，每人独立冷却 0.8 秒。骑士休息时也会反击，换用普通武器即可安全输出。

**Forge 1.20.1 的城堡变动** · 第四或第五阶段团灭后，原力场变黄，重新集结可从第四阶段继续。终局清场并拆除部分城堡，成功后在废墟内庭领取共享宝箱，再战需找另一座城堡。更新前请备份存档。[废墟与存档说明](forge-1.20.1/boss-dev/RUINS.md)

终局 30 秒内，抬头可以看见正上方的星座彩蛋。一个星标，两行「GPT6.3-Astra 巨献」分别朝南、朝北阅读。星点由客户端绘制，没有伤害判定。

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
