# 拟态生物装配诊断

拟态生物调试棒是隐藏工具，不加入创造物品栏、创造搜索、JEI 列表或任何配方。通过指令获取：

```mcfunction
/give @s create_biotech:mimic_debug_stick
```

外观为带附魔光效的原版木棒。主手或副手持棒，右键拟态生物即可生成报告；点击装配体的任意可交互部位均可。调试点击会优先于实体的装备、骑乘等交互处理，不消耗调试棒。每名玩家最多每秒导出一次。

报告写入**服务器世界存档**中的以下目录，单人游戏则是本地世界存档：

```text
<世界存档>/create_biotech/diagnostics/mimics/<UTC时间>_<实体UUID>_<唯一后缀>.json
```

每次导出保留独立文件。成功后聊天栏显示完整路径，点击路径可复制；多人服务器的路径指向服务器文件系统。写入失败会显示提示，异常详情记录到服务器日志。

## 交给 AI 的数据

优先读取对应故障的首份导出报告。用 `captured_at_utc` 与故障发生时间对照，先将两者换算到同一时区。时间明显不符时，定位对应时间段的报告再分析。报告使用 UTF-8，格式为 `create_biotech:mimic_diagnostic`，`schema_version` 为 `1`。

| 字段 | 内容及用途 |
| --- | --- |
| `entity` | 实体类型、UUID、名称、位置、生命值、拟态状态、运行时主碰撞箱 `bounding_box`、真实眼部坐标 `eye_position` 和视线方向 `view_vector`。 |
| `block_attachment` | 装配体当前是否吸附、支撑方向、吸附格坐标、选中的底座、整体旋转四元数和窒息检测结果。与静态 `assembly.HitboxGeometry` 区分，用于核对实际旋转状态。 |
| `assembly_status` | `assembled` 为有效装配体；`invalid_or_missing` 表示装配数据无法加载；`unassembled_mimic` 为尚无手术装配信息的完整拟态生物。 |
| `assembly` | 服务端保存的完整 `SurgicalAssembly`，以 JSON 展开，包含供体档案、解剖标记、模型立方体、切缝、偏移、旋转、胶水连接、组合、关节及身体/攻击/碰撞几何。 |
| `assembly_summary` | 供体与部件数量、连通部件数量、有效肢体，以及每个供体的 UUID、类型、保留立方体 ID 和头部 ID，便于快速定位。 |
| `traits` | 每项能力的存在/生效状态、未生效原因、覆盖率、强度、数值、来源部件、子能力与攻击效果。`display_entries` 单独记录目标、效果、子项的展示证据及各自生效状态、唯一失效原因和缺件方案，用于核对同一特性拆分显示的多条提示，不参与运行时能力判定。保留无效能力的证据，供诊断缺头、槽位、覆盖率或翅膀配对等问题。 |
| `entity_snbt` | 完整实体存档的原始 SNBT 字符串，保留 NBT 数值类型、位集数组、UUID 数组及第三方数据，供检查装备、属性与运行状态。实体类型由 `entity.type` 提供。 |
| `mimic_profile` | 未装配拟态生物的生物档案；这类生物的 `assembly` 为 `null`，不伪造装配信息。 |
| `mod_versions` / `enabled_data_packs` | 模组版本与启用的数据包，用于复核能力规则来源。 |
| `captured_at_utc` / `game_time` / `trait_registry_generation` | 采集时间、世界 tick 与能力规则版本计数，用于区分多次采样。 |

建议先检查 `assembly_status` 和 `assembly_summary`，再结合 `traits` 中的 `inactive_reason`、`bindings`、`members` 与原始 `assembly` 分析。`missing_part_alternatives` 列出缺失部件的可选补齐方案，每个方案包含必须一起补齐的 `entity_type` 与 `role`。`bindings` 是实际保留、绑定该特性的体块，`members` 是装配判定后的贡献体块；未生效时保留判定证据。组合体提示取绑定特性的并集，命中其中任意体块均读取整个组合体的判定。`source` 是 `assembly.Sources` 的零基索引，`cube` 是该供体模型中的立方体 ID；摘要中的 ID 数组已将原始位集解码。JSON 中 NBT 布尔值按字节数值保存；如需还原精确 NBT 类型，应使用 `entity_snbt`。

报告仅采集服务端已有数据，不包含客户端渲染截图或运行时渲染模型。诊断报告会持续保留，可在排查结束后手动清理。

## 装配与存档字段

`SurgicalAssembly.Version=4` 将相同的供体模型数据集中到
`SharedSurgicalData.DonorTemplates`。`Sources[i].DonorTemplate` 是该列表的零基索引，
对应的模板保存 `MimicProfile`、`CubeCount`、`Seams` 和 `Anatomy`。
`Anatomy` 内的名称、模型节点及父关系使用字典，体块通过索引引用。头部与其他部位按数据规则识别。
供体 UUID、保留部件、切割、偏移和旋转仍由每个 source 独立保存；不同供体可以共用模板，
特性覆盖率仍按原有供体身份计算。字典只在当前装配体内部共享，因此实体、纸箱和刷怪蛋可独立携带完整数据。

`AttackGeometry.CarrierOrigins[].CornerBits` 按顺序保存八个角点的
`X/Y/Z`，共 24 个 long。每个 long 是 `Double.doubleToRawLongBits` 的结果，读取时用
`Double.longBitsToDouble` 还原，不能将其直接解释为整数坐标；坐标精度、顺序和负零均保留。

手术台 `SurgicalFormatVersion=3` 使用同样的模板字典，并将胶合连接、组合和肢体关节分别集中到
`SharedSurgicalData.GlueJoints/Combinations/LimbJoints`，每个对象通过
`GlueRefs/CombinationRefs/LimbRefs` 的 int 数组引用。每个定义只解码一次，共用不可变运行时对象。
客户端同步在结构去重之后，仍对 NBT 内存计量达到 256 KiB 的整个快照自动使用 GZIP，
字典与对象列表一起压缩；小快照直接发送。

发布格式、兼容范围与迁移入口见[存档兼容说明](surgical-save-compatibility.zh-CN.md)。
