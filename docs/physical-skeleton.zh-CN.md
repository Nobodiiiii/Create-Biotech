# 仿生生物的物理骨架

适用环境为 Minecraft 1.21.1、NeoForge 和 Sable 2.0.6。配方、手术步骤、编程和维修见[义体关节使用指南](surgery-and-bionic-creatures.zh-CN.md)。

## 何时启用

服务器核对宿主、供体、关节方块和物理体的配对。至少一个配对实际加载、位于同一维度、在连接距离内，并且物理引擎能接管必要刚体时，才会启动骨架。普通仿生生物、仅有插座的生物和预览模型沿用原有运动逻辑。作为其他实体的乘客或固定在方块上的生物暂时交回移动控制权。玩家骑在物理化生物身上时仍能操纵它。

生物保留 UUID、生命、行为、装备和手术数据。装箱、死亡、卸载或解绑时释放物理对象。重载时按手术几何与原配对重建。电量和磨损随关节方块保存。临时约束和逐帧姿态不写入手术存档。联机双方应使用相同的本模组版本，网络协议为 90。

## 力怎样传播

1. [ProstheticRig](../src/main/java/com/nobodiiiii/createbiotech/entity/animation/ProstheticRig.java) 按原生关节层级划分组织，用立方体包围盒和非重叠体积测量各组形状和质量。未分配的组织构成躯干。末端只有一个连接器时，机器直接充当该段肢体。
2. [SableSkeleton](../src/main/java/com/nobodiiiii/createbiotech/content/prosthetic/SableSkeleton.java) 为每组组织建立动态箱体，机械部件使用原方块物理体。组织组和义体插座合计上限为 48。组织碰撞形状采用每组一个长方体近似，中空结构的空隙可能发生碰撞。
3. [SkeletonJoint](../src/main/java/com/nobodiiiii/createbiotech/content/prosthetic/SkeletonJoint.java) 分别在组织质心坐标和机器地块坐标中设置支点。装配时限制接近速度和力，靠拢后锁定三个平移轴。肘和膝仅保留屈伸轴，髋和颈部有限位。空程序的固定挂载对正后锁定全部轴。机器与宿主组织之间禁用碰撞，外部冲击通过约束传递。
4. 原生步态、攻击与积木程序生成相对父部件的角目标。定角电机受刚度、阻尼和扭矩上限约束。转速控制使用方向相反的成对角冲量，允许连续转动。
5. [SkeletonBalance](../src/main/java/com/nobodiiiii/createbiotech/content/prosthetic/SkeletonBalance.java) 综合各组质量、重心、支撑点和倾斜角调节姿态。机械腿通过摩擦行走。地面支撑、游泳和飞行能提供平衡力矩。无腿躯干保留弹跳蹬地能力。倒地后等待 8 刻再尝试起身，过重、卡住或缺少支撑都可能导致起身失败。
6. [SkeletonPose](../src/main/java/com/nobodiiiii/createbiotech/content/prosthetic/SkeletonPose.java) 在最后一个物理子步发布姿态。客户端按 Sable 时间轴插值，用实际骨骼计算显示、骑乘、拾取和命中位置。机械末端直接读取已跟踪的 Sable 显示姿态。

## 使用与排查

- 双足原型建议左右各放一个髋，脚底留出互不接触的间距。用空程序在平地测试，再装重型工具。宽脚需要更大的扭矩。
- 关节界面的「实测」页读取服务器数据。负载结合约束冲量、力臂和电机误差估算。支撑力取接触记录中的峰值，滑移按相对支撑面的切向速度计算。一个接触面上的重复报告不会反复施力。
- Sable 2.0.6 每次最多返回 100 条碰撞记录。在接触很多的场景，足底传感可能漏报。原生碰撞和约束传力依旧由物理引擎处理。
- 最后一个有效连接消失后，移动恢复常规实体逻辑。机器保留在原世界中。重新连接时会从当前姿态接近，请给接头留出路径。

## 版本依据

本分支以 Modrinth 版本 `fg9dTRz9` 的 NeoForge 构件编译。核对的本地源码是 `ref/1.21.1/Sable-2.0.6/`，对应 `mc1.21.1-2.0.6-neoforge` 和 `ad8b4d377741fbd923f4d863b2cf9e462daff9a6`。Java 接口位于 `common/src/main/java/dev/ryanhcode/sable/` 下的 `api/physics/object/box/BoxPhysicsObject.java`、`api/physics/constraint/GenericConstraintHandle.java`、`sublevel/system/SubLevelPhysicsSystem.java`。关节局部坐标、碰撞记录格式及上限见 `sable_rapier/src/main/rust/rapier/src/joints.rs`、`event_handler.rs`、`lib.rs`。
