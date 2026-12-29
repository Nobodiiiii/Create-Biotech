# 固定模型采集可行性验证

2026-12-30（UTC+8） · [1.21.1 分支](../../gradle.properties) · NeoForge 21.1.234 · Biotech 2.2.1.1 · Java 21.0.13 · [兼容性调研](03-animation-and-model-compatibility.zh-CN.md)

**手术台思索可采用专用固定模型。任意模组生物无法靠一套固定模型替代完整渲染。** 适合共用的是录制、结构校验和不可变结果缓存。模型的选择、姿态、图层与缩放仍需服从供体本身。优先把思索路径与普通玩家存档分开。

## 八种思索供体可以重建到什么程度

从项目所用的 Minecraft 原版模型定义重新烘焙成年主模型，独立绘制，不读共享实体渲染器。读取本地原版纹理，按各体块的四边形 UV 范围调用 [AlphaMask.hasVisiblePixels](../../src/main/java/com/nobodiiiii/createbiotech/content/surgery/client/SurgicalTextureMasks.java#L60-L79)。通过 `ModelPart.visit` 逐立方体输出顶点并与实际绘制顺序匹配。下表以仓库内置绿图为对照，接缝逐对比较两个端点和排列顺序。

| 绿图 | 供体 | 体块 / 接缝 | 成立条件和对照 |
| --- | --- | --- | --- |
| [手术台组装](../../src/main/resources/assets/create_biotech/ponder/greenprints/surgical_table_zombie_golem.nbt) | 掠夺者 | 8 / 17 | 静止时隐藏交叉抱臂子树。左腿 2、右腿 4，与存档一致。未处理可见性和贴图时为 11 / 31。[原版动作分支](../../ref/1.21.1/Minecraft/net/minecraft/client/model/IllagerModel.java#L161-L164) |
| 同上 | 僵尸 | 6 / 8 | 原版贴图过滤透明帽层后仍有 10 条接缝。再应用[非攻击状态的僵尸手臂姿势](../../ref/1.21.1/Minecraft/net/minecraft/client/model/AnimationUtils.java#L68-L81)，接缝才吻合。 |
| 同上及开场 | 铁傀儡 | 8 / 7 | 右臂 2，开场还使用同种供体的头、身体和腿。 |
| [开场成品](../../src/main/resources/assets/create_biotech/ponder/greenprints/surgical_table_intro.nbt) | 村民 | 9 / 19 | 仅主贴图为 8 / 12。合并[村民类型图层](../../ref/1.21.1/Minecraft/net/minecraft/client/renderer/entity/layers/VillagerProfessionLayer.java#L64-L80)的平原服装透明度才恢复外衣。存档是无职业平原村民。 |
| 同上 | 守卫者 | 22 / 101 | 默认烘焙姿态只有 41 条接缝。按[原版动画](../../ref/1.21.1/Minecraft/net/minecraft/client/model/GuardianModel.java#L107-L146)应用 `setupSpikes(0, 0.55f)`，尾部相位取 0，眼球保留固定位置。即使接缝相同，[构造时随机相位](../../ref/1.21.1/Minecraft/net/minecraft/world/entity/monster/Guardian.java#L62-L69)和相机仍可能改变坐标。 |
| 同上 | 监守者 | 10 / 14 | 首帧主模型能对上已存手臂和触须。未验证发光层。 |
| [仿生特性](../../src/main/resources/assets/create_biotech/ponder/greenprints/surgical_table_creeper_phantom.nbt) | 幻翼 | 8 / 9 | 使用烘焙静姿，右翼 2、3，左翼 6、7。 |
| 同上 | 苦力怕 | 6 / 7 | 头 0、身体 4。 |

两个独立 JVM 的结果一致。三份绿图共有 12 条供体模板记录，包含重复物种。**12 条的体块数和完整接缝列表全部匹配。49 条带名称的体块记录，所采集的对应节点名全部命中已存名称之一**，比较时忽略大小写和下划线。开场绿图有部分来源只存保留部件的名称。不能由此推断未记录部件、每个角点或整段动画都一致。

这为 [#43](https://github.com/Nobodiiiii/Create-Biotech/issues/43) 提供了一个能重建目标编号的独立来源。还未在 EMF、ETF 和 Fresh Animations 实际加载时验证旁路，也未复现或修复该崩溃。

## 真实模组样本

在两个独立 Java 21 进程中，分别为每个样本新建三个模型，另将第一个实例连续绘制两次。每次直接调用模型的 `renderToBuffer`，固定成年标志、单位矩阵、光照、覆盖值和颜色。进程内比较完整顶点记录、候选角点、每块的共有名称及接缝。跨进程比较首帧位置、UV、法线、名称与接缝的有序摘要。全部绕过 [SurgicalSourcePlanCache](../../src/main/java/com/nobodiiiii/createbiotech/content/surgery/client/SurgicalSourcePlanCache.java#L36-L65)。

| 本地发行包 | 样本 | 新实例首帧可重复 | 原实例第二次与第一次一致 | 首帧全部候选带名称 |
| --- | ---: | ---: | ---: | ---: |
| Alex’s Mobs 2.3.0 | 90 | 90 | 90 | 90 |
| 灾变 3.33 + Lionfish API 3.1 | 21 | 21 | 20 | 21 |
| 车万女仆 1.5.3 的两种妖精模型 | 2 | 2 | 2 | 1 |
| 合计 | 113 | 113 | 112 | 112 |

**上表统计的是模型类。** 前两组限定为各自 `client.model` 和 `client.model.entity` 包内、声明六参数 `setupAnim` 且首参为 `Mob` 子类的非抽象 `EntityModel`，取有公开无参构造的类。分别另有 6 和 18 个类因构造器需要参数而排除。妖精额外通过发行包内 `maid_fairy.json` 和 `new_maid_fairy.json` 构造。样本包含同种生物的不同模型，不能推算整合包兼容率。

采样调用现有 [RecordingConsumer](../../src/main/java/com/nobodiiiii/createbiotech/content/surgery/client/SurgicalRenderCapture.java#L347-L418)、[SurgicalModelPartNames](../../src/main/java/com/nobodiiiii/createbiotech/content/surgery/client/SurgicalModelPartNames.java#L77-L102)、[recoverCandidate](../../src/main/java/com/nobodiiiii/createbiotech/content/surgery/client/SurgicalMeshRecovery.java#L194-L210) 和 [buildContactTopology](../../src/main/java/com/nobodiiiii/createbiotech/content/surgery/client/SurgicalContactGeometry.java#L21-L67)。按体块取所有顶点来源名称的交集，使用占位实体 ID，未引入物种别名。113 个样本首帧共恢复 **2,065 个候选体块**，均无剩余未识别四边形。这里尚未执行真实实体的 `setupAnim`、完整渲染器、装备及图层合并、模组纹理过滤和 Mixin。候选体块可能包含透明面、装饰或运行时会隐藏的部件，名称也可能重复。

### 能排除通用固定模型方案的反例

- **同实例会改变自身。** 灾变 `Wadjet_Model` 第一次 840 顶点、35 块、64 条接缝，第二次 720 顶点、30 块、59 条接缝。关闭名称采集仍有相同差异。其[绘制方法](../../ref/1.21.1/Cataclysm/src/main/java/com/github/L_Ender/cataclysm/client/model/entity/Wadjet_Model.java#L272-L308)在绘制后隐藏原尾段，正常实体动画另有动态尾链。可确定裸模型复用不稳定，不能据此认定游戏内必然掉尾。应缓存冻结结果，避免复用未重置的可变实例。
- **同一模型类的年龄会影响结构。** 在同样 113 个样本中只把 `young` 从 false 切到 true，48 个首帧摘要变化，20 个接缝数变化，3 个体块数变化。Alex’s Mobs 的 Froststalker 从 20 块变 19 块，Rhinoceros 从 12 变 10，Tusklin 从 16 变 12。这里只翻转模型标志，未模拟幼体专属渲染器。
- **名称可能丢失。** `EntityFairyModel` 的 64 块全部有名称，`NewEntityFairyModel` 的 72 块只有 23 块有名称。即使每次都恢复 72 块，也没有足够信息按名字辨认其余 49 块。
- **装备和变体决定可见性。** 从灾变发行包直接烘焙远古遗魂的模型层，单独切换 [`desert_necklace.visible`](../../ref/1.21.1/Cataclysm/src/main/java/com/github/L_Ender/cataclysm/client/model/entity/Ancient_Remnant_Rework_Model.java#L421-L433)，实测从 110 块 / 267 条接缝变为 101 块 / 246 条接缝。此项绕过了需要 NeoForge 访问转换的模型构造器。原版[河豚](../../ref/1.21.1/Minecraft/net/minecraft/client/renderer/entity/PufferfishRenderer.java#L23-L47)也会在绘制时更换模型，三套烘焙层分别为 6、11、13 块。

### GeckoLib 需要补齐渲染变换

用 [GeckoLib 4.9.3](https://dl.cloudsmith.io/public/geckolib3/geckolib/maven/software/bernie/geckolib/geckolib-neoforge-1.21.1/4.9.3/geckolib-neoforge-1.21.1-4.9.3-sources.jar) 读取 Oh The Biomes We’ve Gone 2.6.3 自带的三份模型，调用 `GeometryTree.fromModel` 和 `BakedModelFactory`，遍历烘焙骨骼树并执行 `prepMatrixForBone` 与 `renderCubesOfBone`。三个样本另计，不包含在 113 个模型类内。

| 资源 | 顶点 | 候选体块 | 接缝 |
| --- | ---: | ---: | ---: |
| `man_o_war.geo.json` | 456 | 19 | 60 |
| `oddion.geo.json` | 144 | 6 | 6 |
| `pumpkinwarden.geo.json` | 216 | 9 | 11 |

三个样本各重建三次，输出一致。南瓜守卫的[实际渲染器](https://github.com/Potion-Studios/Oh-The-Biomes-Weve-Gone/blob/edc08afa834dfddf16770e7728d96b0e147c762d/Common/src/main/java/net/potionstudios/biomeswevegone/client/renderer/entity/pumpkinwarden/PumpkinWardenRenderer.java#L29-L50)另有 0.5 倍缩放及手持物绘制。将该缩放应用于同一烘焙模型后，体块数和接缝数不变，实测横向跨度却从 1.375 格变为 0.6875 格。直接拿静态骨架计算尺寸会放大一倍。适配器可从烘焙树补充骨骼路径和骨骼内序号，仍需校验渲染变换、材质可见性和附加物归属。

## 实施决策

1. **思索可先做。** 只为这八种演员独立构建主模型，显式施加上表所需姿态与可见性。以绿图为校验基准，保留已验证的编号，缺失时仅降级相应演示。不把演示编号套到玩家供体。
2. **普通供体继续录制实际渲染结果。** 沿用[完整外观档案](../../src/main/java/com/nobodiiiii/createbiotech/content/slimemimic/MimicProfile.java#L302-L346)，按资源代次、朝向和捕获策略区分缓存。先处理姿态和可见性，再录制不可变计划。检查[纸箱已有计时作用域](../../src/main/java/com/nobodiiiii/createbiotech/content/cardboardbox/CapturedEntityRenderTime.java#L19-L45)能否支持手术采样的小数年龄，不能直接套用其固定的 1.0。
3. **在首次建立计划或资源重载时验证。** 新建两份独立预览，比较有序体块、节点、接缝和量化角点。将已保存的名称与当前编号对照，另查主体缺失、异常尺寸及[体块和接缝上限](../../src/main/java/com/nobodiiiii/createbiotech/content/surgery/SurgicalAssembly.java#L32-L34)。仅在建立或失效时做额外采样，不放进逐帧和 tick。无足够标签时保留现有几何校验，不自动猜测编号。明确冲突时阻止编辑，保留现有存档与占位。
4. **仍需联机和客户端验证。** 实际启用模型替换包后，验证思索冷启动及资源重载、带装备和变体的完整实体、多人不同资源包操作同一台面。离线结果无法证明这些场景已通过。

第三方运行样本来自工作区 `.minecraft/versions/1.21.1-NeoForge/mods/`，使用项目既有编译产物和 `build/moddev/artifacts/` 离线计算。未启动游戏，未创建测试文件。灾变本地[参考源码](../../ref/SOURCES.md)为 3.33 分支快照，Lionfish 使用实际 3.1 运行库。未将 1.20.1 的 Lionfish 源码用作实现依据。
