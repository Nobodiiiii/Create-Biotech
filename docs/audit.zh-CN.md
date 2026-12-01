# 1.21.1 仓库静态审计

核对日期为 2026-11-27，基线为 `1.21.1` 分支提交 `28905656b09c`。数据来自仓库配置、源码和资源的静态核对。

| 项目 | 核对结果 | 依据 |
| --- | --- | --- |
| 构建版本 | 模组 2.0.1、Minecraft 1.21.1、NeoForge 21.1.234、Java 21、Create 6.0.10-281 | [版本配置](../gradle.properties)、[Gradle 构建](../build.gradle) |
| 联机与存档 | 联机协议为 `62`，手术台格式为 `3`，仿生组装格式为 `4` | [网络注册](../src/main/java/com/nobodiiiii/createbiotech/network/CBPackets.java)、[存档格式清单](surgical-save-compatibility.zh-CN.md) |
| Mixin | 主配置列出 67 个通用项和 36 个客户端项。Alternate Current 配置列出 2 项，Sable 配置列出 3 项 | [主配置](../src/main/resources/create_biotech.mixins.json)、[Alternate Current](../src/main/resources/create_biotech_alternate_current.mixins.json)、[Sable](../src/main/resources/create_biotech_sable.mixins.json) |
| 仿生特性数据 | 67 个内置 ID 与 67 份 JSON 一一对应。其中 2 份声明了完整 schema，28 份启用自动检测，内置定义中 `behaviors` 和 `gameplay` 字段各有 0 份 | [内置定义](../src/main/java/com/nobodiiiii/createbiotech/entity/trait/BionicTrait.java)、[特性数据](../src/main/resources/data/create_biotech/bionic_traits/) |
| 思索导出 | 清单与已生成场景源码各有 21 个场景，导出模式为 `JAVA_LIB` | [导出清单](../.ponderer-export/manifest.json)、[场景源码](../src/main/java/com/nobodiiiii/createbiotech/ponder/generated/scenes/) |
| 自动化入口 | Gradle 配置了 JUnit 测试与 Quick Play 冒烟任务，发布工作流通过手动触发构建和上传 | [测试源码](../src/test/)、[Gradle 任务](../build.gradle)、[发布工作流](../.github/workflows/) |

核对范围为静态配置、注册项与资源数量。兼容加载、世界交互与性能以运行时数据为准。
