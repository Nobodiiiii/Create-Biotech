# #2 蜘蛛装配台附属器械适配方案

以 Minecraft `1.21.1`、NeoForge `21.1.234`、Create `6.0.10-281` 为开发基线，发布前复核仓库声明的 Create `6.0.10` 和 `6.0.11`。器械槽只接受能参与顺序装配的机器方块。未做单独适配的机器也可以通过已加载的顺序装配配方取得资格，装入后由通用夹座显示。具备专用或通用执行规则时，机器可以在蜘蛛的加工点执行工序。机具尺寸为建模初稿。 [Issue #2](https://github.com/Nobodiiiii/Create-Biotech/issues/2) · [依赖版本](../../gradle.properties) · [前期调研](01-addon-processing-machines.zh-CN.md)

## 适配清单与交付顺序

| 阶段 | 附属与器械 | 加工范围 | 建模交付 |
| --- | --- | --- | --- |
| 基础 | 通用器械槽，接纳已声明为顺序装配工作头的机器方块 | 从服务端已加载的顺序装配步骤或已注册的适配器确认安装资格。具备通用执行规则即可加工。 | 一套通用夹座和缩放预览，直接使用已安装模组的模型资源 |
| 首批 | 冶金学动力砂带磨床 `createmetallurgy:mechanical_belt_grinder` | `createmetallurgy:grinding` 支持顺序装配和单次加工。砂纸抛光作为后续扩展，单独核对原机的自动化和产物规则。 [NeoForge 1.0.3](https://modrinth.com/mod/create-metallurgy/version/4RhIMmaJ) | 护罩、驱动轮和环形砂带 |
| 首批 | CCA 轧机 `createaddition:rolling_mill` | 1.7.2 的 `createaddition:rolling` 只提供普通加工。Biotech 提供可实际执行的 `create_biotech:rolling` 顺序装配步骤，轧机由该步骤取得安装资格。装入后可选开启 CCA 普通轧制。 [NeoForge 1.7.2](https://modrinth.com/mod/createaddition/version/hsjVajlP) · [配方类](https://github.com/mrh0/createaddition/blob/a1b6da68297b059352e328dbe75c141b4d5666b6/src/main/java/com/mrh0/createaddition/recipe/rolling/RollingRecipe.java) | 开口轭架、对转双辊和导入片 |
| 首批 | Vintage Improvements **SSW Edition** 振动台 `vintageimprovements:vibrating_table` | `vintageimprovements:vibrating` 支持顺序装配和单次加工。先接显式振动配方，树叶专用处理和自动解包另行评审。原版 Vintage Improvements 的 Modrinth 文件最高为 1.20.1，#2 实际链接的 SSW Edition 已发布 1.21.1 NeoForge 版。 [SSW 0.0.0.8](https://www.curseforge.com/minecraft/mc-mods/vintage-improvenents-ssw-edition/files/8941692) · [振动台源码](https://github.com/SSWTLZZ69/Create-Vintage-Improvements/blob/af3107025eefc90673de69f407ac8591b432e955/src/main/java/com/negodya1/vintageimprovements/content/kinetics/vibration/VibratingTableBlockEntity.java) · [Vintage 原版](https://modrinth.com/mod/create-vintage-improvements) | 有弹簧的振动夹板和偏心轮 |
| 第二批 | 电气时代普通、高级、强化激发器 | `create_new_age:energising` 支持顺序装配和单次加工。本地 `CNABlocks` 中三档物品路径为 `basic_energiser`、`advanced_energiser`、`reinforced_energiser`，接入前按发行版复核。先接普通档的 FE 供电与配方结算，再接两档原机功率。通用电容充电属于单独行为。 [NeoForge 1.2.0](https://www.curseforge.com/minecraft/mc-mods/create-new-age/files/8215216) · [本地激发器注册](../../ref/1.21.1/create-new-age/common/src/main/java/org/antarcticgardens/cna/CNABlocks.java) | 电极、线圈和三档识别环 |
| 第二批 | SSW Edition 卷簧机 `vintageimprovements:spring_coiling_machine`、砂带磨床 `vintageimprovements:belt_grinder` | `vintageimprovements:coiling` 保留弹簧颜色，`vintageimprovements:polishing` 验证转速限制、易碎规则和概率产物后接入。冲压模具、压缩、离心、车削与激光设备按各自的输入和输出逐项评估。 [SSW 0.0.0.8 分支快照](https://github.com/SSWTLZZ69/Create-Vintage-Improvements/tree/af3107025eefc90673de69f407ac8591b432e955) | 卷簧芯轴与导丝爪。VI 砂带磨床沿用砂带头结构，使用独立护罩与辨识色 |
| 新增候选 | Create: Enchantment Industry 机械砂轮 `create_enchantment_industry:mechanical_grindstone` | 先验证 `create_enchantment_industry:grinding` 中只涉及物品的配方。原机用机械砂轮和置物台式排液部件处理，带流体的配方另行设计供排接口及满载处理。 [NeoForge 2.5.0 Beta](https://modrinth.com/mod/create-enchantment-industry/version/FE6xtrC7) | 砂轮和半罩，侧面预留排液嘴 |
| 新增候选 | 另一独立移植 Create: Vintage | `1.21.1-1.6.5` 有 NeoForge 发布文件。先核对其机器物品、配方参数及与 SSW 是否共用命名空间，通过同一套用例后再列入支持名单。 [Create: Vintage 1.6.5](https://modrinth.com/mod/create-vintage-unofficial-port/version/8Xn8084G) | 复用已完成的工作头造型，按移植版的器械语义核对朝向和动作 |

新增专用适配优先挑选能在单个工位完成转换的器械。适配时记录物品 ID、配方类型、可执行模式、额外资源、产物和运行限制，并给出一条附属原有配方作为验收基准。带多方块状态、实体副作用、流体输出或专用电网的器械，需要先落实其对应接口及失败时的物品去向。

本地 Create 参考为 `ref/1.21.1/Create` 的官方 `mc1.21.1-6.0.10` 标签。冶金学本地是 `1.0.4` 开发快照，电气时代是 `1.2.1` 开发快照，CEI 是 `2.5.0` 分支快照。CCA 本地为 `1.7.0`，轧机另核对了上表的 `1.7.2` 源码。SSW 的线上分支快照声明 `1.21.1-0.0.0.8`，是否为发布 JAR 的构建提交待核对。表中版本用作拟验收的起点，实际可用性由发布 JAR 的专服与客户端用例确认。指向 `ref/` 的链接在有本地参考检出的工作区内可打开。 [本地参考来源](../../ref/SOURCES.md)

## 装配台如何执行加工

现有装配台以四种 `MachineKind` 识别动力臂、动力冲压机、动力锯和注液器。一个工件在传送带或置物台中心被占用，八槽轮询选下一条可执行腿。扩展时，槽位校验从硬编码枚举改成查询服务端的顺序装配器械索引。槽中保存实际物品，按物品分别解析加工方式和客户端外观。供料槽继续由现有库存和流体罐管理。 [方块实体](../../src/main/java/com/nobodiiiii/createbiotech/content/spiderassemblytable/SpiderAssemblyTableBlockEntity.java) · [菜单](../../src/main/java/com/nobodiiiii/createbiotech/content/spiderassemblytable/SpiderAssemblyTableMenu.java) · [规划器](../../src/main/java/com/nobodiiiii/createbiotech/content/spiderassemblytable/SpiderProcessPlanner.java) · [控制器](../../src/main/java/com/nobodiiiii/createbiotech/content/spiderassemblytable/SpiderProcessController.java)

1. **安装校验查询器械索引。** 器械槽每格接收一件具有顺序装配资格的 `BlockItem`。手动放入、Shift 快速移动和服务端库存校验共用判定。装入后按物品 ID 优先解析专用加工规则，其次查通用规则。客户端独立选模型，专用规则和通用规则都可使用通用夹座。公共入口只引用 Minecraft、NeoForge 和 Create 的类型。需要 `energy_needed` 等附属专有参数时，才加载对应版本的桥接类。附属 JAR 只加入对应的开发验证组合。
2. **先找顺序步骤，再找单次加工。** 工件带 `create:sequenced_assembly` 组件时，只查对应装配配方的下一步。新工件先在全部安装槽查找可开始的顺序步骤，其中能确定必须等待供料的步骤继续走等待逻辑。只有无顺序步骤或等待项、且玩家为该槽开启单次加工时，才按该机具的配方类型匹配普通配方。新装的双模式机具默认仅执行顺序装配，增加单次加工需在槽界面启用。已开始的装配工件缺匹配器械时携带原进度离开工位。
3. **按附属语义生成计划。** 使用当前 `RecipeManager` 和附属原配方匹配规则，明确输入数量、耗时、消耗和可用产物。可兼容的 Create `ProcessingRecipe` 使用其结果抽取及顺序装配进度逻辑。冶金学磨床和 CCA 轧机按各自的转速与耗时规则执行，机具的应力沿用其方块声明的 `BlockStressValues`。单次加工遵守自动化限制，有竞争时按现有轮询顺序选择槽位。配方重载后重新解析已选步骤，暂停失效计划并释放其资源。 [本地顺序装配实现](../../ref/1.21.1/Create/src/main/java/com/simibubi/create/content/processing/sequenced/SequencedAssemblyRecipe.java) · [本地结果执行入口](../../ref/1.21.1/Create/src/main/java/com/simibubi/create/foundation/recipe/RecipeApplier.java) · [本地冶金学磨床](../../ref/1.21.1/Create-Metallurgy/src/main/java/fr/lucreeper74/createmetallurgy/content/blocks/belt_grinder/BeltGrinderBlockEntity.java) · [本地 CCA 轧机](../../ref/1.21.1/createaddition/src/main/java/com/mrh0/createaddition/blocks/rolling_mill/RollingMillBlockEntity.java)
4. **只结算一次。** 传送工件、槽位配置、配方 ID 与步骤和资源在提交前一起复核。预检失败时保留输入，结算输出时沿用 `TransportedResult` 处理原堆余量与多产物。有效配方抽中零产物也要正常结算。拔下器械、破坏方块、断轴或移除附属时按工位的取消流程释放工件。区块重载时复核工件和计划，只恢复仍有效且尚未结算的工序。传送带与置物台的接收、占用、释放路径都要覆盖。
5. **按物品和规则 ID 持久化。** 旧存档的 `ActiveMachine` 是序号，读取时明确映射 `0` 动力臂、`1` 动力冲压机、`2` 动力锯、`3` 注液器。器械槽保留原物品及组件，活动计划另外记录机具规则 ID。规则被移除或配方失效时取消相应任务并清理占用，仍可加载的器械自动回到通用显示状态并可取出。已随附属删除的物品遵循 Minecraft 的缺失注册处理。旧槽位、缓存输入、进度、已结算标记及流体按原语义读取。

单次模式同一件工件的一次经过只结算一次。转换后产物按现有输出路径送走，防止普通配方链在同一停留周期反复触发。顺序装配继续依据中间件的进度驱动下一步。

### 顺序装配器械准入

服务端在配方加载和数据包重载后，从 `SequencedAssemblyRecipe#getSequence()` 读取各步骤。步骤须为支持顺序装配的 `IAssemblyRecipe`。用 `addRequiredMachines(...)` 取得器械，自动收录只引用一个设备且该设备是方块物品的步骤。多设备步骤可由适配器或数据包在原声明中选定实际工作头，避免把垫台、容器等辅助设备误当机器。现有四种 Create 器械和已注册、具备有效顺序步骤的适配器可以直接声明资格，因此当前数据包恰好没有引用它们时也能预先安装。服务器在客户端加入及数据包重载后同步物品 ID 索引，槽位查询按物品 ID 判断。 [本地 `IAssemblyRecipe`](../../ref/1.21.1/Create/src/main/java/com/simibubi/create/content/processing/sequenced/IAssemblyRecipe.java) · [本地顺序装配实现](../../ref/1.21.1/Create/src/main/java/com/simibubi/create/content/processing/sequenced/SequencedAssemblyRecipe.java)

这条规则允许尚无专用适配的机器装入。若它的配方需要蜘蛛当前无法提供的资源或行为，槽提示「已安装，当前工序不可执行」，该腿收起，工件继续通过。数据包移除最后一条准入配方后，已有槽位仍保留物品并允许取出，停用该腿，之后按新索引校验插入。普通方块和仅能处理单次配方的机器不能新装入。

### 通用加工与 CCA 轧制

附属作者或整合包可以在 `data/<命名空间>/spider_assembly_tools/` 为已取得安装资格的机器声明可用配方类型或 ID、可用模式、默认耗时和应力。通用执行器只处理标准 Create 加工参数下的一件物品输入和物品产出。顺序工序核对所需机器与当前步骤，规划阶段只读元数据，提交时由 Create 更新进度和抽取结果。获准开启单次加工的机器按绑定的普通配方执行，遵守自动化限制，保留耗时、产物数量与概率。FE、流体、加热、第二件原料和专用模式由对应适配器负责，数据包声明者也需确认原机的附加消耗符合通用规则。 [本地标准加工序列化器](../../ref/1.21.1/Create/src/main/java/com/simibubi/create/content/processing/recipe/StandardProcessingRecipe.java)

CCA 接入时，Biotech 的 `create_biotech:rolling` 步骤实现 `IAssemblyRecipe`，声明 `createaddition:rolling_mill` 为所需机器，复用 CCA 轧制的转速与耗时规则。安装 CCA 后，在蜘蛛装配台执行该步骤并推进原工件的顺序装配进度。示例配方与 JEI 步骤说明标明装配台的使用条件，CCA 原机继续处理自己的普通轧制配方。

### 激发器供电

在蜘蛛装配台方块上提供 NeoForge FE 输入和可持久化的能量缓冲，装有激发器时可从外部供电。实际工作仍需转速，速率及档位曲线按目标发布版核对，配方总成本严格取 `energy_needed`。每刻按档位和转速从已有电量中预留额度，提交时一次扣除总成本。取消、换件或配方重载时释放预留。界面显示现有电量、配方成本和等待原因。超过缓冲可支持的成本上限时直接报告并放行工件。可通过停机或撤下器械释放等待中的工件。上线前用 New Age 原生供电来源验证其 NeoForge 能力桥接。 [本地 `EnergiserBehaviour`](../../ref/1.21.1/create-new-age/common/src/main/java/org/antarcticgardens/cna/content/energising/EnergiserBehaviour.java) · [本地 NeoForge 能力注册](../../ref/1.21.1/create-new-age/neoforge/src/main/java/org/antarcticgardens/cna/CreateNewAgeNeoForge.java)

## 腿端模型设计

### 安装接口与坐标

沿用蜘蛛现有八个腿尖安装点和工件中心。工具在静止时沿腿向外收起，工作时由已有腿部摆动送向置物台中心。新头使用独立的局部偏移，使不同器械的**工作端**抵达同一位置。保留普通蜘蛛皮与装壳皮的整套腿部姿态。 [蜘蛛安装点](../../src/main/java/com/nobodiiiii/createbiotech/foundation/render/MachineCreatureModelData.java) · [腿部变换](../../src/main/java/com/nobodiiiii/createbiotech/content/spiderassemblytable/SpiderAssemblyTableRenderer.java)

建模使用 Java 方块模型坐标，`16` 单位为一整块。安装点为 `(8, 14, 8)`，统一安装座为 `(6, 12, 6)` 至 `(10, 14, 10)`，工作方向沿局部 `−Y`。外壳与运动件尽量收在 `X/Z = 2…14`、`Y = 2…14` 的包络内，先沿用当前腿端 `0.4` 的缩放，单侧最大宽度约 `0.30` 格。安装座固定在腿尖，按工作端坐标校准接触位姿。最终尺寸以八腿装满、左右镜像和全摆动轨迹均有间隙为准。

```text
腿尖锚点 (8,14,8)
       ┌─────┐
       │安装座│  4 × 2 × 4
       └──┬──┘
    ┌─────┴─────┐
    │ 固定壳与动件 │  X/Z 方向最多 12 单位
    └─────┬─────┘
          ▼ −Y
        工作端      伸出时对准工件中心
```

### 造型、拆件与动作

以下坐标按 `(X, Y, Z)` 给出。固定件使用安山灰与深色金属为底，铜、黄铜、木色和发光件用于辨认机具。表中枢轴为首版制作值，动画行程在接触前后保留余量。

| 工作头 | 固定件与剪影 | 可动件、枢轴与工作端 | 命中反馈 |
| --- | --- | --- | --- |
| 冶金学砂带磨床 | 安山灰倒 U 形护罩，两侧露出圆轮，底部保留一条深棕磨带 | 双轮沿 X 轴，轴心 `(8,5,5)`、`(8,5,11)`，直径 `4`。磨带下表面中心 `(8,3,8)` 为接触点。磨带用相邻纹理帧表现单向移动，双轮随之转动 | 接近才启轮，接触出现少量工件火花或粉尘 |
| CCA 轧机 | 黄铜侧板形成开口窄轭，露出钢色双滚筒与导入斜片 | 双辊沿 X 轴，轴心 `(8,8,6)`、`(8,8,10)`，直径 `3`，反向转动。辊缝中心 `(8,8,8)` 对准工件 | 工件短距离进入辊缝，完成后沿原输送方向出料 |
| SSW 振动台 | 方形夹板带软垫，固定架两侧露出两根短弹簧 | 夹板 `10×2×8`，静止下表面中心 `(8,4,8)`。工作时以 `(8,5,8)` 为夹板中心，沿局部 Y 小幅往复，最大振幅 `0.5` 单位 | 偏心轮转动，工件在工位内小幅振动 |
| 电气时代激发器 | 粗短铜线圈、绝缘套和两根相向电极。三档分别用一、二、三条可见铜环及档位标记辨认 | 电极尖指向 `(8,3,8)` 周围，固定座和线圈单独烘焙。电弧使用加法叠层，亮度跟随实际充能进度 | 等待时电极熄灭，实际充能时亮起，结算时短闪 |
| SSW 卷簧机 | 一侧开口导丝爪，另一侧可见芯轴与半成品弹簧 | 芯轴沿 X，中心 `(8,6,8)`，外径 `4`，中心下沿 `(8,4,8)` 贴近工件。芯轴转动，弹簧从短段增长，配色读取配方 | 工作结束时导丝爪张开，弹簧从芯轴释放 |
| CEI 砂轮 | 半圆罩露出薄轮和侧排液嘴预留位，外形能和砂带磨床区分 | 单轮沿 X，轴心 `(8,6,8)`，直径 `6`，下缘 `(8,3,8)` 为接触点 | 物品阶段使用磨屑反馈。液线等流体输出确定后加入 |

### 通用夹座与机器外观

制作一套安山灰背板与两侧黄铜夹爪，沿用 `(8,14,8)` 的腿尖安装点。背板为 `8×2×8`，占 `(4,10,4)` 到 `(12,12,12)`，两侧夹爪沿局部 `−Y` 延伸至机器上缘。把机器预览放在背板下方，将可见几何等比缩进 `8×8×8` 的空间，以预览上表面贴齐 `Y=10`。预览的识别面朝腿外侧，左右腿各转到可读方向，避免一侧贴图左右翻转。较细的机器保留长宽比，周围由夹爪填充轮廓。

| 原机器的资源 | 腿端显示 |
| --- | --- |
| 有可用的三维烘焙模型 | 优先使用装入物品的烘焙模型，其次使用方块默认状态的可见模型。保留原贴图、颜色和外轮廓，在通用夹座中等比缩小。 |
| 只有平面图标，或外观主要由方块实体渲染 | 在夹座内使用带厚度的机具外壳，把物品图标贴在外壳的识别面。有可用的原机粒子纹理时可用作外壳面板。 |
| 模型与纹理都无法使用 | 显示自带纹理的安山灰外壳和铜色夹爪，GUI 用已安装的真实物品及名称识别。 |

执行通用工序时，夹座用现有腿部摆动把底面送到工件，做一次短行程压合再收回。仅展示时夹座随腿保持静止姿态。预览只读取已烘焙资源，真实方块的交互与运转留在原机器上。模型包络、背板位置、放置朝向和工作姿态在世界与 GUI 共用。 [本地 `BakedModel`](../../ref/1.21.1/Minecraft/net/minecraft/client/resources/model/BakedModel.java) · [本地物品渲染器](../../ref/1.21.1/Minecraft/net/minecraft/client/renderer/entity/ItemRenderer.java)

### 模型文件与渲染

- 通用夹座和专用工作头保留可编辑的 Blockbench 源工程。固定罩、滚轮、夹板等按运动关系导出为 `assets/create_biotech/models/block/spider_assembly_table/tools/<器械>/<零件>.json` 下的标准 Java 模型，纹理落在对应的 Biotech 命名空间。通用夹座在运行时读取已安装模组提供的模型资源。自制的专用几何优先采用适合小比例的低分辨率 UV。附带第三方素材发布前核对授权并记录来源。 [生物机器模型结构](../machine-creature-models.zh-CN.md) · [授权与来源](../PERMISSIONS.zh-CN.md)
- Flywheel Visual、普通方块实体渲染和装配台 GUI 预览共用安装座、枢轴与动作计算。Flywheel 负责专用工作头的已烘焙零件和通用夹座，通用夹座中的机器预览由普通路径绘制，确保透明件和物品颜色正常。关闭 Flywheel 后整套机具由普通路径绘制。缺少专用模型时使用通用夹座，专用加工仍可执行。为归一化后的预览缓存边界与变换，换装时按物品及模型变化选择缓存，资源重载后重建相关烘焙模型和实例。 [Flywheel Visual](../../src/main/java/com/nobodiiiii/createbiotech/content/spiderassemblytable/SpiderAssemblyTableVisual.java) · [普通与 GUI 渲染](../../src/main/java/com/nobodiiiii/createbiotech/content/spiderassemblytable/SpiderAssemblyTableRenderer.java)
- 客户端用服务器同步的工序阶段、转速和进度驱动动作。伸出、接触、收腿复用现有腿部运动。工件变更与结算粒子由服务器事件确认，能量或转速不足时显示等待状态。GUI 用机器名称、处理模式及缺失资源文本说明当前腿的状态，模型负责显示工具种类和工作姿态。

## 落地顺序与验收

| 交付 | 验收条件 |
| --- | --- |
| 机具接入框架 | 原版四种机具和旧存档通过回归，八槽轮询、顺序装配、动力臂供料与注液器供液行为可复现。Biotech 单装、逐一加入兼容附属、同时装多个附属都能加载。专服可以启动，客户端模型资源只在客户端注册。 |
| 通用准入与模型 | 选取没有任何专用适配、但被已加载的顺序工序单独声明的附属机器，验证可手动放入和 Shift 移入，世界和 GUI 中可辨认，取出时保留物品组件。普通方块、仅有普通加工的机器以及仅作为多设备步骤辅件的方块均无法新装入。分别检查 CCA 轧机在只有原版轧制与启用 Biotech 顺序步骤时的准入结果。移除最后一条准入配方后，旧物品留在原槽可取出。覆盖三维模型、平面图标、方块实体渲染和资源缺失。 |
| 通用与首批加工 | 用数据包为通用器械声明一条标准工序，验证正确推进顺序装配。分别验证磨床将斑驳雕纹铜磨回原状、CCA 以竹子制吸管、SSW 振动台以雪块产出四个雪球。再以轧制、磨床或振动步骤与 Create 原有步骤混用，验证只有匹配的腿推进进度。比较附属原机与蜘蛛加工的数量、概率、耗时和应力。在传送带和置物台分别验收，包括堆叠、多产物、停机、换腿、重载和恢复。需要 FE、流体或加热的未知步骤不能跳过消耗。 |
| 模型表现 | 八腿装满同种器械以及多种器械混装时，检查静止、伸出、接触、收回四个姿态。四向放置时工作端朝向工件，近腿不穿蜘蛛身体和相邻工具，工件、传送带、置物台与机壳无明显穿插。切换 Flywheel 开关、GUI 预览和资源重载后，各零件都可见且每件只绘制一次。 |
| 激发器与第二批 | 电气时代原有 `50,000 FE` 玻璃瓶转换经验瓶用例核对足额、低于所需 `1 FE`、容量上限、半途断电、断轴、换件与存读档；每次成功只扣一次配方成本。验证不同档位耗时、卷簧颜色、VI 磨床转速与易碎规则。 |
| 玩家可发现性 | 游戏内槽提示列出当前机器及模式，单次加工的产物可沿现有附属 JEI 分类查询，顺序装配沿附属已提供的步骤分类展示。用一个思索场景说明换装、单次加工及供电。卸载附属后，基础工序与已存在的合法存档状态仍可用。 |

## Issue 评论中的充气与无线供能

河豚充气建议立为独立工作方块。先验证把 Create 背罐作为输入时能补充对应的空气组件并遵守容量。模型可采用有进排气口的短铜管、透明观察窗和河豚鼓囊三件，河豚充放气与真实储气量同步。无线气源需要单独确定配对、范围和物品栏、装备栏、饰品栏的目标规则。无线 FE 输送属于另一条供能链，待服务端绑定与转移规则确定后再做模型，雷电主题可作为造型参考。 [#2 讨论](https://github.com/Nobodiiiii/Create-Biotech/issues/2) · [本地 Create 背罐实现](../../ref/1.21.1/Create/src/main/java/com/simibubi/create/content/equipment/armor/BacktankUtil.java)
