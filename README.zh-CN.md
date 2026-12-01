# Create: Biotech

[English](README.md) · [中文](README.zh-CN.md) · [玩家介绍](INTRODUCTION.zh-CN.md) · [Player Intro](INTRODUCTION.md) · [文档索引](docs/README.md)

一个基于 [Create](https://www.curseforge.com/minecraft/mc-mods/create) 的 Minecraft 1.21.1 NeoForge 附属模组，核心方向是把生物和生物材料直接接进 Create 现有的动能、物流、加工和动态结构系统。仓库涵盖生物捕捉与打包、数据驱动的手术台与仿生特性、吞噬者、特殊传送带、生物动力与热源、跨维度潜影/悦灵物流、经验与附魔流水线、恶魂热气球，以及将活体生物接入工作盆、动态结构、漏斗、仓储网络、JEI、Jade 与 KubeJS 的整套实现。

本项目目前主开发 1.21.1 NeoForge，1.20.1 已进入维护阶段，不再移植新功能。

本 README 主要面向贡献者和 AI 编码代理。想先了解玩法的话，请看 [INTRODUCTION.zh-CN.md](INTRODUCTION.zh-CN.md)。

---

## 构建环境

| 项目 | 值 |
| --- | --- |
| Minecraft | 1.21.1 |
| 加载器 | NeoForge 21.1.234（范围 `[21.1.219,)`，通过 `net.neoforged.moddev`） |
| Java | 21 |
| 模组 id / 版本 | `create_biotech` / 见 [gradle.properties](gradle.properties) |
| 硬依赖 | Create 6.0.10（`[6.0.10,6.0.12)`）、Ponderer Lib 0.1.1（CurseForge 外置，Modrinth 内嵌）；Registrate、Flywheel、Ponder 由 Create 提供；`sable-companion` 通过 JarJar 内嵌 |
| 软依赖 | JEI、Jade、KubeJS、Sable（另含可选 Alternate Current 红石兼容） |
| Mixin 配置 | [create_biotech.mixins.json](src/main/resources/create_biotech.mixins.json)、[create_biotech_sable.mixins.json](src/main/resources/create_biotech_sable.mixins.json)、[create_biotech_alternate_current.mixins.json](src/main/resources/create_biotech_alternate_current.mixins.json) |
| 映射表 | Parchment 2024.11.17 |

```bash
./gradlew build                     # 构建开发 jar，并整理 CurseForge / Modrinth 双平台发布产物
./gradlew syncQuickPlayMods         # 从 Maven 解析并暂存开发运行模组
./gradlew runClient                 # 启动开发客户端
./gradlew runServer                 # 启动开发服务端
./gradlew runData                   # 重新生成数据生成产物
./gradlew quickPlayClient -Pinstance=<name>   # 构建 + 拷贝 + 通过 test.py 启动外部实例
./gradlew quickPlaySmoke -Pinstance=<name>    # 进入世界、确认日志标记后自动结束客户端
```

Ponderer Lib 与开发用编辑器通过 Modrinth Maven 的固定 NeoForge 版本 ID 拉取，无需本地 `libs/` 或相邻仓库。`build` 将 CurseForge 产物放在 `build/release/curseforge/`，Modrinth 产物放在 `build/release/modrinth/`；普通 `build/libs/` JAR 用于开发，要求外置 Lib。[依赖与发布说明](docs/releasing.zh-CN.md)包含本地预演命令、`publish.py` 以及三个手动 GitHub Actions 工作流的用法。

## 仓库结构

```
src/main/java/com/nobodiiiii/createbiotech/
  CreateBiotech.java        # @Mod 入口，负责注册表、重载监听器与事件总线接线
  api/                      # 面向附属模组的仿生特性、玩法行为与基础数值公式公开 Java API
  registry/                 # CBBlocks、CBItems、CBFluids、CBEntityTypes、CBConfigs、CBCreativeModeTabs 等（NeoForge DeferredRegister）
  content/                  # 按特性分包（surgery、capturenet、slimemimic、allay、buttercat、slimebelt、ghasthotairballoon…）
  entity/                   # DevourerEntity、SlimeBionicEntity、PlayerMimicEntity 及仿生 AI / 特性求值系统
  client/                   # 仅客户端的渲染器、粒子、GUI 钩子
  network/                  # CBPackets 与各类 NeoForge 数据包定义
  mixin/                    # Create、原版、Sable 与 Alternate Current mixin（完整列表见各 mixins.json）
  compat/                   # JEI、Jade、KubeJS 集成
  data/                     # NeoForge 数据生成器
  ponder/, ponderext/       # Ponder 场景注册、分类与运行时扩展
  foundation/, infrastructure/   # 共享工具、多方块生命周期、GUI 与动态结构辅助

src/main/resources/
  assets/create_biotech/    # 模型、贴图、着色器、lang（en_us.json、zh_cn.json）、ponder
  data/                     # 配方、tag、进度、仿生特性与头部规则数据（手写 + 数据生成混合）
  create_biotech*.mixins.json

src/main/templates/META-INF/neoforge.mods.toml   # 模组元数据，按 gradle.properties 模板化
docs/                       # 现行说明与审计
ref/                        # 按版本整理的本地参考源码（ref/1.21.1/Create、JustEnoughItems 等，索引见 ref/SOURCES.md）
run/                        # 开发期运行时（存档、配置、日志）
tools/, test.py, publish.py # 资源与维护脚本、quickPlay 启动脚本、双站发布校验上传脚本
```

## 工作约定

默认按下面的习惯工作（详见 [AGENTS.md](AGENTS.md)）：

1. **`ref/1.21.1/Create/` 与 `ref/1.21.1/JustEnoughItems/` 是 Create 和 JEI 的本地权威源码。** 修改集成代码前先对照 [ref/SOURCES.md](ref/SOURCES.md) 确认版本并用 `rg` 搜索；
2. **注册一律通过 `registry/CB*.java` 下的 NeoForge `DeferredRegister` 完成。** 新增方块、物品、流体、实体、菜单、数据组件、显示源/目标或配置段时加到对应的 `CB*.java` 里，不要另起炉灶。
3. **特性代码集中在 `content/` 下的单一包内。** 每个特性尽量自带 block、block entity、渲染器、item 和相关 handler；仿生实体与特性求值位于 `entity/`，公开扩展契约位于 `api/`，跨特性公用逻辑放 `foundation/` 或 `infrastructure/`。
4. **修改 Create、原版或可选联动模组行为通过 mixin 完成。** 新 mixin 需登记到对应的 `create_biotech*.mixins.json`，客户端代码放进 `client` 列表，并遵循 [AGENTS.md](AGENTS.md) 中的映射与验证约定。
5. **lang 键双语对齐。** 每新增一个 key，`en_us.json` 与 `zh_cn.json` 都要补。
6. **维护手术台存档兼容。** 修改手术台或仿生生物持久化结构前，需同步更新 [docs/surgical-save-compatibility.zh-CN.md](docs/surgical-save-compatibility.zh-CN.md) 并在 `SurgicalReleaseMigration` 中保留对所有已发布版本的一次性迁移。

## 主要系统速览

- **生物捕捉、打包与活体加工**（`cardboardbox/`、`capturenet/`、`biopackager/`、`processing/basin/`、`slimearmor/`、`bouncing/`）—— 大小纸箱、六品质捕捉网（带挣脱倒计时与致死自动装箱）、由动力臂改装的动力捕捉网、接入 Create 物流网络与库存链接的生物打包机、工作盆小型史莱姆加工、活体构件、史莱姆套装与 Q弹效果。
- **拟态生物、手术台、仿生特性与吞噬者**（`petridish/`、`surgery/`、`slimemimic/`、`possession/`、`entity/`、`api/bionic/`）—— 史莱姆培养皿与玩家拟态、可拼接手术台与可放置手术盒、五类关节（颈/肩/肘/髋/膝）、基于体积与装配姿态的基础数值及近战扇区、66+ 项数据驱动供体特性与 JEI 反查、回响碎片附身、自然生成的吞噬者与可继承吞噬特性，以及数据包 / KubeJS / Java 扩展接口。
- **生物动力、热源与传动**（`powerbelt/`、`fixedcarrotfishingrod/`、`buttercat/`、`magmacubeburner/`、`automaticfishreleasemachine/`、`universaljoint/`、`slimeclutch/`、`boneratchet/`、`schrodingerscat/`）—— 动力传送带、带奶油/黄油/超级黄油与旋转效果的黄油猫引擎、液态熔岩驱动的岩浆怪燃烧室、功德无量全自动放生机（鲑鱼水车）、可断裂修复的史莱姆万向节与半截传动杆、史莱姆离合器、骨制棘轮、薛定谔的猫。
- **特殊传送带与跨维度物流**（`slimebelt/`、`magmabelt/`、`beltsurface/`、`shulkerpackager/`、`shulkerteleporter/`、`allay/`、`wirelessterminal/`）—— 支持翻面爬墙的史莱姆传送带、附带烧炼的岩浆怪传送带、支持多目标轮询的潜影打包机、消耗传送液按地址传送实体与物品的潜影传送站、支持站点/`@玩家`/通配地址跨维度派送的悦灵驿站与悦灵快递员、跨维度无距访问仓储的末影无线终端。
- **加工、附魔、动态结构与趣味装置**（`spiderassemblytable/`、`creeperblastchamber/`、`explosionproofitemvault/`、`experience/`、`squidprinter/`、`evokerenchantingchamber/`、`ghasthotairballoon/`、`bufferpad/`、`smartglue/`、`sonicdogcannon/`、`dingdongchicken/`、`decoration/`、`tablecloth/`）—— 八足蜘蛛装配台、苦力怕爆破室与防爆基础设施、接入标准流体的经验泵与四阶段经验母岩/经验簇、可定制配方的鱿鱼打印机、唤魔者附魔室、恶魂热气球与驾驶台/缓冲垫（支持可选 Sable 子空间）、可锻造改装的大狗音波炮、叮咚鸡，以及皓蓝与生化系列材料/装饰。
- **流体**（`fluid/`、`buttercat/fluid/`、`registry/CBFluids.java`）—— 液态活体史莱姆（含瓶装）、虚拟经验流体、从下界传送门抽取的传送液、奶油。
- **开发中 / 实验性模块**（`slimemimic/` 绿图、`giantfrog/`、`frogportal/`、`slimeculturechamber/`、`biocomputing/`、`endermanstockkeeper/`、`honeycombgauge/`）—— 绿图与绿图桌（`.nbt` 拟态快照导入导出）、巨型青蛙与独立胃袋空间，以及尚未进入生存流程的在研方块（史莱姆培养仓、生物计算机、末影人仓库管理员、蜂巢仪表集群）。

打开 [src/main/java/com/nobodiiiii/createbiotech/content/](src/main/java/com/nobodiiiii/createbiotech/content/)，对照子文件夹名称就能快速找到对应特性。

## 许可证

本仓库不是单一许可证结构。

原创代码采用 MIT，Create: Biotech 原创资源通常为保留所有权利，另外仓库中还包含改编自 `SylviaX-390/createbuttercat` 的 MIT 许可内容。详见 [LICENSE.md](LICENSE.md) 与 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
