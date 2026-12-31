# 思索场景与自动导出

23 组场景使用 Ponderer 的标准 **Java + Lib** 导出结构。`ponder/generated/` 和 `.ponderer-export/manifest.json` 记录场景源码和导出清单。可以手改场景中的 `JavaScene` 数据调用，Java 实现放在独立扩展类中。

Java 输出使用直接参数调用，每个分段独立成方法，例如 `scene.idle(20)`、`scene.keyframe().showText(...)` 和 `scene.setBlock(...)`。步骤 ID 全部由 API 内部生成和保存，插入步骤无需编号；源码无需 `.at(...)`，也没有额外的 ID 对照资源。

| 内容 | 维护位置 |
| --- | --- |
| 可编辑场景源码 | `src/main/java/com/nobodiiiii/createbiotech/ponder/generated/scenes/*.java` |
| 场景多语言文本 | `src/main/resources/assets/create_biotech/ponderer/texts/<场景>/<语言>.json` |
| 生成的 Java 文档、索引和客户端入口 | `src/main/java/com/nobodiiiii/createbiotech/ponder/generated/` |
| 自定义步骤注册入口 | `src/main/java/com/nobodiiiii/createbiotech/ponderext/PonderExtensions.java` |
| 黄油猫引擎、悦灵配送、压机、药水、步行动画和潜影打包机 | `ponderext/*Effects.java` |
| 场景范围 | Lib 根据结构和普通步骤坐标维护，无需额外的 Java 边界回调 |
| 播放器增强请求 | `ponderext/PonderClientFeatures.java` |
| 苦力怕压缩和机械压机专属实现 | `ponder/PonderSupportExt.java` |

`PonderExtensions.java` 只在首次导出时创建，后续导出不会覆盖；其他扩展类也不属于导出器管理范围。自定义步骤通过 `engine.steps().registerJava` 注册，编辑器显示中文名称和 Java 标记，保留调用位置并跳过 Java 实现解析。普通动作仍可编辑。

经验泵和悦灵驿站的玩家展示使用 Lib 的 `scene.createEntity("minecraft:player", ...)` 数据调用，显示当前观看者的玩家模型，位置、朝向与实体链接可在编辑器中修改。退场通过相同 `linkId` 的 `scene.clearEntities(...)` 执行，保留 10 tick 向下退场和原有等待时序；无需自定义 Java 步骤或单独保存玩家元素链接。玩家参与普通实体清理，避免在退场前先用全场清理将其立即移除。

经验泵入口的经验球仍由普通 `createEntity` 步骤放置，链接为 `experience.input_orb`；`ExperiencePumpOrbEffects` 的 `orbit_input` 步骤在后续 60 tick 内以该位置为中心，按半径 0.2 格、60 tick 一圈的水平轨迹运动，持续到经验球被清除。出口用二十个可编辑的 `createEntity` 步骤，每隔 5 tick 喷出一球，覆盖对应文本的完整 100 tick；通过 NBT 的 `Motion` 设置向外且略向上的初速度、`NoGravity:0b` 恢复自然下落，总等待时序保持不变。场景中两次展示的双层储罐均装入 16000 mB 经验，单格储罐装入 8000 mB，使用 1.21.1 的流体 NBT 和场景内控制器坐标。动画依据本地 `ref/1.21.1/Ponder/common/src/main/java/net/createmod/ponder/foundation/instruction/TickingInstruction.java` 与 `foundation/PonderScene.java` 的非阻塞指令及逐 tick 调度，物理依据 `ref/1.21.1/Minecraft/net/minecraft/world/entity/ExperienceOrb.java`；储罐容量与读取方式参见 `ref/1.21.1/Create/src/main/java/com/simibubi/create/infrastructure/config/CFluids.java` 和 `content/fluids/tank/FluidTankBlockEntity.java`。

思索中普通经验球与储罐经验球的面向由 Ponderer Lib 的 `core` 统一适配：整段场景渲染期间使用思索场景相机的朝向，覆盖普通实体与方块实体，结束后恢复主游戏相机朝向。更新 Lib 后生效，修改经验球的 yaw/pitch 无法替代此修复。`FluidTankExperienceOrbRenderer` / `ExperienceOrbModelRenderer` 保留游戏内与思索共用的储罐经验球数量、游动和绘制逻辑，不再包含思索专用的相机计算分支。

生成 Java 使用 `scene.showText(text("scene_1.text_1"), ...)` 引用文本，正文和标题分别维护在各场景的 `zh_cn.json` / `en_us.json` 中，不再合并进模组总语言文件。已有文本键在调整步骤顺序时保留；手写内容可使用语义键。Lib 负责语言选择、英文回退、资源包覆盖和重载。编辑器直接写回目标工程的 Java 与独立文本资源。

文本取值 Mixin 随 Lib 分发并由导出能力声明启用，无需给本模组添加 Mixin 配置。资源包可覆盖单个场景的单个语言文件；该文件整体替换，缺少的条目回退到英文。署名分类的中英文资源统一由 Lib 提供。

## 培养舱核心

`create_biotech:culture_chamber_core` 只绑定培养舱核心，前五章为介绍、搭建、运作、取换绿图和超大生物。场景见 `ponder/generated/scenes/GeneratedCultureChamberCore_b414eb9e.java`，中英文字幕在 `assets/create_biotech/ponderer/texts/culture_chamber_core/`。

第六章「为拟态生物缠魂」与培养皿的第二章共用。Ponderer Lib 按整个文档绑定物品，`GeneratedPetriDish_e1d501ea.register` 在培养舱五章之后调用 `PonderExtensions.petriDishScenes`，只把培养皿的 `s_e7373` 分段作为 `create_biotech:culture_chamber_core_haunting` 注册给培养舱。共用页的步骤、`basic_l` 底板和中英文字幕都在培养皿一侧维护。完整导出时保留这处注册调用。

每个有生长动画的章节都在 `(6, 0, 3)` 放置 `supply`。底板外的大齿轮以 16 RPM 带动小齿轮，传动轴和另一枚小齿轮驱动朝西的机械泵。2×2×2 储罐的控制器在 `(7, 1, 3)`，默认装有 64,000 mB 液态活体史莱姆，随供料降低液面。换舱时保留这套装置，通过 `(5, 1, 4)` 的进液口查找核心。齿轮速比和储罐窗口布局分别参见 `ref/1.21.1/Create/src/main/java/com/simibubi/create/content/kinetics/RotationPropagator.java` 和 `ref/1.21.1/Create/src/main/java/com/simibubi/create/content/fluids/tank/FluidTankBlockEntity.java`。

前五章使用 `generated/ponderer/basic_xl` 底板和默认视角。结构文件在 `assets/create_biotech/ponder/generated/create_biotech/culture_chamber_core/`。搭建章将朝北的核心固定在 `(4, 1, 2)`，先搭 3×3 底座，在 `(4, 1, 3)` 放生物打包机。`base` 展示拼合的底座，`walls` 展示三层玻璃板，在 `(4, 4, 3)` 补上生化机壳后形成 3×4×3 的 `standard`。

首次扩建时先向上移走顶盖和舱壁，露出原底座，再向西和向南各加一排。4×4 底座中央留出四格，在 `(4, 1, 4)` 放生物打包机，其余三格填入生化机壳。拼合后的 `expanded_base` 和成型后的 `expanded` 均记录 `CenterZ:1`。接下来每隔 22 刻依次显示 `square_5`、`square_6` 和 `large`，边长从 5 格增至 7 格。`smartDisplay` 只让新增部分播放入场动画，原有位置直接更新。各结构按 `ChamberDimensions.part` 和 `ChamberDimensions.write` 生成。

运作章和超大生物章在 `(2, 1, 4)` 放置朝东的物品舱口。手持空纸箱右击后，舱口打开 10 刻。舱口以无方向查询访问库存，底座只在外侧接有朝向该格的物品舱口时响应这种查询。长成后将舱口换为朝西的输出漏斗。交互和开合音效分别见 `ref/1.21.1/Create/src/main/java/com/simibubi/create/content/logistics/itemHatch/ItemHatchBlock.java` 和 `ref/1.21.1/Create/src/main/java/com/simibubi/create/AllSoundEvents.java`。

超大生物章先在标准舱中展示北极熊受压长成，装箱送走后撤下漏斗，再让嗅探兽撑破舱壁。重建标准舱后放入恶魂绿图，保留供液装置和静止的液面，展示尺寸超限。取图后换为 5×8×5 的 `tall`，在 `(4, 1, 2)` 重新放入恶魂绿图并开始培养。绿图操作提示带 `PonderGreenprint` 标记，仅用于显示已写入的图标。

`ponderext/CultureChamberCoreEffects.java` 注册动作，`content/largeculturechamber/ChamberPonder.java` 复用培养舱的绿图快照、生长、装箱和解体逻辑。取换绿图章在牛生长途中直接换上羊的绿图。`Exchange` 先按牛当前的体块生成碎块，再在同一刻换图。收集史莱姆时保留羊的绿图和供液参数，舱门关闭 10 刻后开始培养羊，长成后才空手取图。等待、操作提示、漏斗换向和舱壁破裂均在可编辑的场景中。嗅探兽的受压姿态比实际游戏多展示 40 刻。`burst` 与移除舱壁和顶盖同步，模型舒展 12 刻后放出活体。

## 动力捕捉网

`create_biotech:powered_capture_net` 只绑定动力捕捉网。场景见 `ponder/generated/scenes/GeneratedPoweredCaptureNet_d23852a2.java`，复用 `generated/ponderer/basic_l` 底板。改装、换网、传动、实体移动和移除、回箱、红石及拆网均使用可编辑的 `JavaScene` 步骤。

开场先在底板上放动力臂。改装时将动力捕捉网放在最终坐标 `(3, 2, 3)`，用 `moveSection` 将显示位置下移一格。说明用途后将 `capture.arm` 抬回原位。打包机、南侧的箱子和东侧的传动在同一刻入场，所有相关 `setBlock` 的入场间隔均为 0。只高亮打包机和箱子。

场外动力输入沿用经验泵 `generated/ponderer/ex_bumper.nbt` 和万向节 `generated/ponderer/universal_joint_base.nbt` 的布局。底板外侧的大齿轮以 16 RPM 带动小齿轮，传动轴经竖直齿轮箱转向，再由侧面齿轮驱动捕捉网。转向和速比依据 `ref/1.21.1/Create/src/main/java/com/simibubi/create/content/kinetics/RotationPropagator.java`。

`ponderext/PoweredCaptureNetEffects.java` 只注册 `swing`。每次调用绑定当时最新的 `capture.target`，按目标碰撞箱复用 `ArmCapturePose` 的轨迹。先用铁网捕捉普通牛，再停机换回木网，捕捉生命值同为 10 点的拟态牛。拟态牛和对应纸箱中的生物数据均带有 `CreateBiotechSlimeMimic:1b`。当前站位无需提前转向，32 RPM 下第 16 刻网口到位，第 17 刻执行移除、收网声和入箱。调整站位或转速时要同步检查两处 `idle(17)`。

行走指令在开始的当刻就移动第一步。20 刻行走后用 `idle(19)` 将原生 `modifyEntitiesNbt` 安排在最后一步所在刻，写入零速度。实体重读 NBT 会同步上一刻的位置，避免静止时反复用最后一步的位置差计算步幅。参见 `ref/1.21.1/Minecraft/net/minecraft/world/entity/Entity.java` 的 `load` 和同目录 `LivingEntity.java` 的 `calculateEntityAnimation`。

## 手术台基础思索

`create_biotech:surgical_table` 已实现“放置供体”“切分与重组”“安装关节”“特性介绍”四章，分别使用稳定分段 ID `placing`、`recombining`、`joints`、`traits`。它们仅绑定手术台；各章独立建立起始状态，第二章从供体已放置开始，第三章从手臂已替换开始，第四章使用苦力怕和幻翼组成的示例。

- 场景源码：`src/main/java/com/nobodiiiii/createbiotech/ponder/generated/scenes/GeneratedSurgicalTable_7431e38e.java`。
- 中英文字幕：`src/main/resources/assets/create_biotech/ponderer/texts/surgical_table/`。
- 编译扩展：`ponderext/SurgicalTableEffects.java`；模型、台面摆放与成品骨架由 `content/surgery/client/SurgicalPonderActors.java` 管理。
- 共用结构：`assets/create_biotech/ponder/generated/create_biotech/surgical_table/basic_xl.nbt`；可用 `python tools/generate_surgical_ponder_structure.py` 确定性重建。

第一章开场使用随场景打包的 `surgical_table_intro.nbt`。第三章的僵尸成品使用 `surgical_table_zombie_golem.nbt`，跳跃演示沿用绿图里的部件、摆放和粘接，并省去可动关节。第四章的台面模型和演示指令位于 `SurgicalTraitPonderActors.java` 和 `SurgicalTraitPonderEffects.java`。第四章成品使用苦力怕幻翼绿图，特性说明由 Ponder 原生字幕和操作提示呈现。

扩展使用场景独占的供体模型、当前解剖快照和真实装配骨架演示，不操作玩家世界中的手术台或共享预览。装箱后仅隐藏已连接的成品，旧手臂和剩余供体留在台面。第四章的体块从供体原位向外分开并落到台面，保留大致的左右和前后关系。未参与组装的散件在成品起飞和爆炸时留在台面；爆炸演示后通过独立的 `traits_return_to_table` 步骤，让成品从上方淡入台面，同时让散件向上淡出，两段动画均为 20 tick。后续装箱与关节演示不再显示这些散件，重播时恢复。工具轮盘复用 `SurgicalKitRadialScreen`，成品属性来自当前装配的实际计算结果。模型与覆盖层通过播放指令加入元素列表，不能在编译故事板时直接加入，否则会被 `PonderScene.begin()` 清除。重播时重新注册元素，并重置部件状态、动画计时和覆盖层。

## 编辑与再次导出

1. 同时安装当前版本的完整 Ponderer、Ponderer Lib 和本模组，执行 `/ponderer java bind <仓库绝对路径>` 绑定源码工程。之后可在思索列表或物品的思索界面中编辑 `create_biotech:*` 场景；未绑定工程时只读，不需要重新导入旧文档。
2. 编辑器保存直接更新目标 Java、文本资源和清单，并刷新本次会话。手改 `JavaScene` 调用增删步骤后，在 V 界面点击“重载”；不通过 tick 监听。修改 `*Effects.java`、`PonderSupportExt.java` 等 Java 实现后，需要重新编译并启动客户端。
3. 使用 **Java + Lib** 导出到本项目根目录，选择 `create_biotech:*` 场景。场景 ID 与 `runtimeSource` 保持一致，分段 ID 保持稳定；步骤 ID 由 API 管理，无需手写。
4. 临时场景覆盖在退出游戏时释放，Java 源码保留。重新编译并加载新 JAR 后，场景修改随模组生效。

场景 ID 统一为 `create_biotech:*`，故事板路径、物品绑定、已有结构资源、中英文本和 Create 分类保持对应。生成类名末尾的标识随场景命名空间变化，由导出器生成；请通过 `GeneratedPonderIndex` 注册，不要直接引用某个生成类。

完整再次导出仍会检查手改冲突。手改数据调用后，可先通过编辑器确认保存，由保存流程更新清单；任意 Java 实现应放在 `ponderext`，不要手动修改 manifest 快照绕过保护。其他导出模式有不同的运行方式；本项目中的 Java 扩展以 Java + Lib 为维护入口。

## 音效维护

只为演示中实际发生、且能从玩法实现或对应版本原版源码确认有声音的动作补音效。优先使用可编辑的 `scene.playSound(...)` 数据调用；自定义 Java 步骤内部发生的动作使用 `PonderActions.playSound(...)`，与动作同一时间执行，不增加等待时间。

| 演示动作 | 已确认的音效与依据 |
| --- | --- |
| 生物打包机、恶魂装配站和驾驶台场景中拉下拉杆 | `minecraft:block.lever.click`，音量 `0.3`、音高 `0.6`；`ref/1.21.1/Minecraft/net/minecraft/world/level/block/LeverBlock.java` 的开启音效。 |
| 培养皿放入仿生构件 | `minecraft:entity.item_frame.add_item`，音量 `0.5`、音高 `1.0`；`content/petridish/PetriDishBlockEntity.java` 的 `use`。 |
| 培养皿场景搅拌活体史莱姆 | 沿用 Create 的 `MIXING` 双层音效：`minecraft:block.gilded_blackstone.break` 和 `minecraft:block.netherrack.break`，每层音量 `0.75 × 0.125`、音高 `0.5`。搅拌头下降 20 tick 后，每隔 2 tick 播放一次，共 23 次，保留原有 70 tick 等待；依据 `ref/1.21.1/Create/src/main/java/com/simibubi/create/content/kinetics/mixer/MechanicalMixerBlockEntity.java` 的 `tickAudio` 与 `AllSoundEvents.java` 的 `MIXING`。 |
| 培养皿开始出芽、完成生成 | `minecraft:entity.slime.jump`（`0.8 / 0.9`）、`minecraft:block.slime_block.place`（`0.7 / 0.9`）；`content/petridish/PetriDishCultivation.java` 的 `beginEmergence` / `finishEmergence`。 |
| 固定钓竿放入小麦诱饵 | `minecraft:entity.item_frame.add_item`，音量 `1.0`、音高 `1.0`；`content/fixedcarrotfishingrod/FixedCarrotFishingRodBlock.java` 的 `interact`。 |
| 鱿鱼打印机和附魔室流水线开始附魔 | `minecraft:entity.evoker.prepare_summon`，音量 `0.7`、音高 `1.0`；沿用 `content/evokerenchantingchamber/EvokerEnchantingChamberBlockEntity.java` 的 `tryInsertFromPlayer` 中已有的准备声，在思索切换到施法状态时播放。 |
| 鱿鱼打印机和附魔室流水线完成附魔 | `minecraft:block.enchantment_table.use`，音量 `0.85`、音高 `1.0`；`content/evokerenchantingchamber/EvokerEnchantingChamberBlockEntity.java` 的 `completeCasting`。 |
| 蜘蛛装配站的六次机械手装配 | 与 `content/spiderassemblytable/SpiderAssemblyTableBlockEntity.java` 的 `playMachineSound` 一致，播放 `minecraft:entity.item.pickup`（音量 `0.25`、音高 `0.75`）；依据 `ref/1.21.1/Create/src/main/java/com/simibubi/create/content/kinetics/deployer/BeltDeployerCallbacks.java` 的装配完成音效，不叠加机械合成器的 `CRAFTER_CLICK`。玩法中材料耗尽或工具损坏时额外播放 `minecraft:entity.item.break`（`0.25 / 1.0`），思索中每个材料槽有 64 个物品，无需该音效。每轮 32 tick 的加工在第 16 tick 接触工件时播放，将原等待拆为 `16 + 4`，总时序保持不变。 |

表中的 `content/` 路径均相对于 `src/main/java/com/nobodiiiii/createbiotech/`。保留已有的传送、苦力怕爆炸、鱿鱼脱水音效。生物打包机动画已有客户端声音调用，不再手工叠加；只有操作提示、场景入场、相机运动、结构展示或没有明确音效依据的动作保持静音。蜘蛛装配场景依据现有仿生构件配方和槽位内容，六步均按机械手处理；思索数据的 `ActiveMachine` 使用机械手枚举值 `0`。

培养皿的再生药水演示按设计保持静音。药水消失后保留一次喷溅粒子，并在村民周围每 tick 继续生成一个再生效果粒子，持续剩余的 278 tick，覆盖鼓风机缠魂、转化和最后的文字展示。粒子使用非阻塞的 `emitParticles`，不改变场景等待时序；对应实现为 `ponderext/PetriDishEffects.java`。

## 运行库与构建

构建与开发运行使用 Modrinth Maven 解析的 Ponderer Lib 0.1.3 和编辑器 1.12.0。`syncQuickPlayMods` 将这两项依赖暂存到 `build/quickplay/mods/`。两站共用的发行 JAR 要求独立安装 Ponderer Lib。依赖坐标、兼容范围和各站依赖声明见[依赖与发布说明](releasing.zh-CN.md)。

宿主声明可用的扩展能力，含界面沙盒和播放器增强。能力声明见 [pondererlib.features.properties](../src/main/resources/META-INF/pondererlib.features.properties)。

## 场景实现入口

黄油猫引擎使用生成的 Java 场景和 `ButterCatEngineEffects`。普通实体、物品提示和方块变化是场景数据调用，基座设置、黄油计数和动力更新由 Java 扩展提供。黄油计数保存在单次场景构建的 `StepBuildContext.state` 中。

手术台的工具轮盘、关节轮盘和纸箱属性使用 Lib 的 `interface_panel`，通过独立的界面 ID 打开。第三章使用 `surgical_table_zombie_golem.nbt`，第四章使用 `surgical_table_creeper_phantom.nbt`；属性与特性提示读取各自的成品数据。第四章的火焰抗性页面由 JEI 分类提供，界面工厂随 JEI 加载。
