# 手术台与仿生生物

Create: Biotech 2.0.1 · Minecraft 1.21.1 · NeoForge · [English player guide](surgery-and-bionic-creatures.md)

[手术台](#手术台操作) · [义体关节](#义体关节) · [绿图](#绿图) · [特性](#仿生特性) · [数值与近战](#数值与近战) · [数据包](#数据包) · [扩展接口](#扩展接口) · [故障提示](#故障提示)

## 手术台操作

1. 在**史莱姆培养皿**中放入活体构件，让它扫描附近的生物。接通红石后，培养皿改为扫描附近玩家。泵入液态活体史莱姆，待拟态生物长成后用纸箱或捕捉网捕获。
   - 培养皿也能扫描装配完整的仿生生物。默认设置下，请让被扫描的那一只留在附近，直到培养完成。新生物会保留身体结构和关节，生命值回满，装备、背包物品和驯服关系不会复制。
2. 把手术台铺在同一高度。水平相邻的台面连为一个工作区。手持装有拟态的纸箱或捕捉网右击台面，将供体放成可编辑部件。捕捉网放置成功后归空。
3. 切分、摆放、粘合并安装关节。成品也可以放回台面继续编辑。
4. 用空纸箱装起连通身体。按住 `Alt` 查看面板，潜行右击释放。工作面中的任一台面接入红石时，会显示供体部件的原生外观。

手持手术盒或机械关节时，按住手术盒快捷键（默认 `Alt`）打开轮盘。已放置的手术盒也可在附近按快捷键或右击打开。选中工具或关节类型后松键。对准部件、接缝、关节或台面时，屏幕提示可用操作及按键。

| 工具 | 用途 |
| --- | --- |
| 剪刀 | 剪开原生接缝和粘合连接，解除或整体取下蜂蜜组合 |
| 铲子 | 丢弃连通部件并回收黏液球，也可清理与所选台面相交的部件 |
| 强力胶、智能强力胶 | 对齐并粘合选中的接触点。智能强力胶支持确认前微调位移和倾角 |
| 蜂蜜瓶 | 将连通部分固化为一个刚性组合，作为一个部件参与剪切和关节判定 |
| 黏液球 | 在两个实际接触的体块之间补胶缝 |
| 对称之杖 | 按参考方块、对称面和已有连接摆放并粘合另一部件 |
| 扳手 | 调整部件姿态，或对准关节拆卸并回收关节 |
| 临时纸箱 | 暂存连通部分，用于换位或搬到另一块台面 |
| 空纸箱 | 装入选中的连通身体，其余部件留在台面 |

剪切、粘合和固化的耗材由服务端 `consumeInteractionItems` 控制，默认为关闭。安装消耗一个关节，拆下返还。

| 关节 | 作用与装配要求 |
| --- | --- |
| 颈 | 驱动头部转向，每具身体 1 个 |
| 肩 | 建立挥击手臂，每具身体最多 8 个 |
| 肘 | 驱动前臂弯曲，匹配一条肩关节链后生效 |
| 髋 | 建立步态腿，每具身体最多 8 个 |
| 膝 | 驱动小腿屈伸，匹配一条髋关节链后生效 |

上表为原生关节的规则。关节连接两个直接相连且分属不同刚性部件的组织。颈、肩、髋属于一级关节，直接挂接于身体。每个可动部件归一个关节驱动。义体插座使用独立的[物理肢体](#选择物理肢体)设置，不占用原生关节的名额。

## 义体关节

**义体关节**把一整个 Sable 物理体接到身体上。用 1 个关节、2 个电子管、1 个活体构件和 1 块黄铜板合成。底座贴在机器上，绿色接触面朝向生物。可在普通方块上先写程序，实际挂载需要 Sable 2.0.6 至 2.x 和已组装的物理体。只有配对的机器已加载且连接有效时，生物才使用物理骨架。没有有效机械连接时，沿用原有的生物移动方式。

### 装一条锤臂

1. 用短杆和锤头制作独立物理体。把义体关节装在杆的近端，绿色面朝外。第一次建议用短而轻的结构，给锤头留出挥动空间。
2. 在地面的手术台放好生物组织。双手留空，潜行右击物理体上的义体关节，60 秒内站在距连接端 12 格以内，松开潜行，右击手术台空处。重复选择同一个关节可以取消。
3. 台上会出现一个边长 6 像素的义体插座。用扳手把绿色面转向要接出的机器，再用强力胶把插座粘到躯干侧面。胶合后，插座在躯干上的位置和朝向保持固定，机器关节方块绕两者的接触点转动。**不要在插座接缝上安装原生关节。**
4. 松开潜行，空手右击机器上的义体关节方块。在下方「物理肢体」页选 **肩关节**。可在「预设」页追加 **重锤挥击**。点对勾或按 Ctrl+S 一起保存关节类型和程序。
5. 用纸箱装起连通身体，在原物理体旁的空地释放。机器仍有重力与惯性，给它留出靠近插座并对齐的空间。单个物理体只能接一个插座，多条机械臂要分别制作。

生物选中这条手臂攻击时，锤头或其他机器方块的碰撞形状必须在接触阶段实际扫到目标，同一击最多结算一次。每台机器从接触面算起最多提供 8 格触及范围。独立物理臂使用标准空手攻击的基础伤害与节奏，不能拿武器或其他物品。

### 选择物理肢体

空手右击关节方块打开设置，手持方块右击可直接沿命中的面放置。主手为空时也能使用副手的方块。准星对准已安装的关节时，宿主的命中框会让开。手持方块或扳手时，这条规则也适用于同一物理体的其他方块。其他生物和地形仍会阻挡操作。

默认的 **仅附着** 让机器跟随安装部位，不新增肢体或自动关节动作。仍可用程序控制电机和红石。选颈关节可让机器随头部转动，选肩关节可新增攻击臂，选髋关节可新增行走腿。

| 插座粘到的位置 | 可选类型 |
| --- | --- |
| 躯干，或尚未安装的方块 | 仅附着、颈、肩、髋、肘、膝 |
| 原生或物理上臂（肩关节下） | 仅附着、肘 |
| 原生或物理大腿（髋关节下） | 仅附着、膝 |
| 头部、前臂或小腿 | 仅附着 |

肘、膝直接装在躯干上时是独立的单轴关节，可以编程弯折，不会新增攻击臂或行走腿。把第二个插座粘到第一个插座上，可以把第二台机器接到第一台机器的远端。例如，第一台选肩，第二台选肘，就组成一条有前臂的机械臂。选「仅附着」的中间部件会把上级限制传给下一级。

安装前可以预选类型。安装位置改变后，不适用的选项会变灰，已保存的预选暂按「仅附着」运行。恢复合适的安装位置，或改选可用类型并保存即可。

### 用物理体做腿

在躯干下方左右各粘一个插座，每边连接一个独立物理体。把机器上关节的绿色面朝向身体，脚底朝地面。分别右击两个义体关节方块，在「物理肢体」中选 **髋关节** 并保存。要做分段腿，可以再往每个髋插座上粘一个插座，给小腿机器选 **膝关节**。同一条腿上的髋和膝共用步态。

先留空程序，在平地上给生物一个移动目标。多足生物会按腿的安装位置自动安排迈步顺序，转弯和失去平衡时会缩短步幅。生物靠脚底摩擦蹬地，组织本身可以悬空。它会向支撑脚转移重心，倒地时借助地面起身。撞墙的反作用力也会传给身体。如果只摆腿却走不动，先确认两边都选了髋，再看脚底能否踩实、两脚之间是否有摆动空间。

### 编写动作

**选好物理肢体，保存空程序就能用。** 电机会根据机器的质量、转动惯量、支撑情况和动作自动调整，遇阻时限制出力。只有想改变动作或联动红石时才需要编程。

右击关节方块，打开与能工智人共用的积木画布。「关节事件」和「驱动」各有 8 种积木。拖出事件头，把驱动积木接在下面。用积木上的下拉菜单切换事件、动作轴或模式。「感知」积木也可下拉选择读数，能和计算积木一起放进参数槽。

要让工具等到手臂抬起来再启动，拖出「尝试原生驱动时」，下拉选择「尝试驱动肩关节时」。接上「如果」，把条件设为「实际俯仰角 < −20°」，在分支里放「输出红石信号 15」。手臂被挡住、还没抬到位时，工具就不会启动。

| 想做什么 | 怎样设置 |
| --- | --- |
| 调整原生动作 | 原生动作是生物为这个关节生成的动作。占比 100% 全部保留，0% 由程序决定朝向，连接点仍固定。可叠加俯仰、偏航、滚转，按红石强度偏转，或设置周期为 4–400 刻的摆动。 |
| 指定角度或转速 | 目标角相对上级，每轴 ±180°。目标转速每轴最高 ±720°/秒。肘、膝只能绕屈伸轴转动。 |
| 暂停或恢复 | 「锁定当前关节角度」保持锁定时的姿势。「放松关节」允许自由摆动。「恢复原生动作」清除角度偏移，恢复 100% 原生动作。 |
| 联动红石 | 四个侧面读取最高输入，底座向支撑方块输出 0–15 级信号。本刻没有输出指令时归零。「这条手臂攻击时」只响应本臂。 |

「预设」页会向现有画布追加脚本。

| 预设 | 效果 |
| --- | --- |
| 重锤挥击 | 蓄力时俯仰叠加 −30°，挥击时叠加 15° 并输出 15 级信号，随后自动收招。 |
| 警戒扫描 | 静止时左右摆动 35°，周期 120 刻。有目标时输出 15 级信号。 |
| 红石舵机 | 输入 0–15 对应俯仰 0–90°。 |
| 红石离合 | 通电时放松，断电后恢复原生动作。 |
| 随攻击启停工具 | 本臂攻击时输出 15 级信号。 |
| 旋转台 | 通电时以 90°/秒偏航，断电时锁定。请选择能绕该轴转动的关节。 |

「驱动预览」可以模拟事件和红石输入，不会移动机器。「实测」显示服务器上已保存程序的运行结果。可查看关节的三个实际角度、负载、支撑和红石输入输出。「感知」还能判断滑移、身体倾斜和倒地。着地指整个身体获得支撑，支撑则只看这个部件。

- 空白处左键拖动框选，中键拖动画布，滚轮缩放，右击打开菜单。Ctrl+C/V 复制粘贴，Ctrl+Z/Y 撤销重做，Ctrl+S 保存。
- 每刻从原生动作开始，从上到下执行满足条件的脚本。角度叠加，模式、原生占比和红石输出以最后一次设置为准。变量只在本刻共享。散放的积木会保存但不运行。
- 每个关节有 128 步，首个事件头免费。含空槽及散放积木最多 512 个节点，保存上限为 30 KiB。

### 拆装与故障排查

- 手术台拒绝将原生关节直接装到义体插座上，也不会消耗该关节。请用强力胶连接插座，再右击机器上的义体关节方块选择类型。给带插座的生物组织装原生关节时，选择组织之间的接缝。
- **从旧版升级**时，已有配对和方块上已保存的物理肢体类型会保留。旧版电机程序不再加载，需要重新编写。旧存档里直接连到插座的原生关节只能用扳手回收。原先靠这种连接驱动的机器，请在「物理肢体」页手动选类型并保存。
- 用扳手右击关节解除配对，再潜行使用扳手可收回带程序的方块。断开的连接端仍可在手术台上剪下、铲掉并换新。铲掉连接端、破坏关节或宿主死亡都会释放相应机器。
- 纸箱与临时纸箱保留配对。机器和库存留在世界中。绿图、培养和部件复制只保留连接端的形状。机器和程序由原物理体持有。默认由放置者和管理员编辑关节。
- 拆掉机器的一部分后，带原关节方块的那一块继续连接原来的肢体。拆回普通方块时配对保留，重新组装后恢复驱动。若把两个已配对的关节合并到同一物理体上，两个驱动都暂停。重新分成独立物理体即可恢复。
- 若连接暂停，请先确认生物与机器在同一维度、双方均已加载，并让生物靠近机器。首次连接或恢复连接时需要靠近到 16 格内。分段肢体还要检查上级机器的连接。宿主与自己已连接的物理体之间跳过碰撞和站立跟随，机器仍可撞到地形和其他生物。宿主实际乘坐自己机器上的座位时暂停驱动。

## 绿图

- 用纸和绿色染料合成**空白绿图**，再加羽毛合成**绿图与笔**。用绿色染料和蓝图桌合成**绿图桌**。
- 主手持绿图与笔右击生物或其他玩家，打开命名界面。普通目标会预填名称，「史莱姆？」的名称留空。可输入中文，最多 35 个字符。留空时使用默认名，重名会依次追加 `_1`、`_2`。
- 按回车或点击对勾，在客户端的 `greenprints/` 下保存 `.nbt` 文件，保留绿图与笔。点击右侧绿图图标可同时把手中的绿图与笔转为**绿图**。点击垃圾桶或按 Esc 放弃。
- 在绿图桌左槽放入空白绿图、绿图与笔或已有绿图，在文件栏上滚动鼠标滚轮选择文件。左上方预览选中的本地文件，左下方预览槽内绿图。手动添加或替换文件后点刷新。
- 按右侧**供体清单**准备生物，每种至少一只，装在纸箱或捕捉网里放入背包。缺少的生物名称会标红。长清单会自动上移、分列，仍放不下时可滚动查看。创造模式无需供体。
- 仿生绿图按各部位的来源种类计算，同种生物只需一只。纸箱或捕捉网里的拟态生物可以提供它的全部供体。例如，一只由苦力怕和幻翼组成的拟态生物就能同时满足这两项要求。
- 备齐供体后点击对勾上传，从右槽取回成品。上传中可关闭界面。服务器在写入前会再次检查背包，供体不足时保留左槽物品。写入不会消耗供体。
- 主手持成品绿图右击即可查看生物原貌。在绿框内滚动鼠标滚轮可缩放模型，按住左键拖动可旋转模型。旋转时缩放比例保持不变。只有记录了拟态生物的绿图会在右侧显示**供体清单**。查看时不检查背包，供体名称均为白色。
- **创造模式**下，主手持成品绿图按住 Shift 右击，可直接放出绿图记录的生物，保留其原有的拟态状态。右击方块时优先放在所点的面旁，右击空气或实体时优先放在玩家前方。绿图不会消耗。
- 把绿图和空纸箱装入**史莱姆培养仓**，泵入液态活体史莱姆，生长完成后用漏斗提取装箱的拟态生物。绿图可重复使用。
- 大型培养仓按生物原本的体型培养。生物挤到仓壁或顶盖时，内外各部位都会受压，越靠近受压的仓壁或顶盖就越扁。护目镜会提前提示爆仓风险。超大型生物长成时，仓壁和顶盖先破裂，不掉落物品。生物随后舒展开，在底座上以活体出现，无法用漏斗提取。绿图和空纸箱留在底座里，补齐仓壁和顶盖即可再次培养。
- 保存绿图时会测量培养仓中完整拟态模型的宽、高、深。任一尺寸超过内腔对应尺寸的 125% 就会爆仓。呼吸、膨胀和挤压动画不影响判定。绿图桌会保留原始测量值。换用改变模型尺寸的资源包后，重新制图即可更新尺寸。
- 普通生物会保留支持的年龄、毛色等特征，玩家会形成玩家拟态。绿图使用 GZIP 压缩 NBT，根节点的 `MimicEntity` 保存生物，`ModelSize` 保存以格为单位的 `Width`、`Height` 和 `Depth`。仿生生物的装配记录位于实体的 `SurgicalAssembly`。缺少尺寸的旧绿图需要重新制作。
- 绿图桌每包最多发送 30 KiB。单人游戏连续发送全部数据，联机时每名玩家每刻发送一包。
- 成品只记录所有者和文件名。服务器将文件保存在 `greenprints/uploaded/<玩家名>/`，同名上传替换旧文件。每位玩家的文件数量上限、单个文件大小上限和上传超时时间沿用 Create 的蓝图配置。超出数量上限时，最早上传的文件会被移除。可用本地文件重新上传。

## 仿生特性

供体组织是特性的载体，安装位置由关节决定。手术台、纸箱、JEI 和实体读取同一套规则。覆盖率按对应范围内的匹配载体体积除以保留体块总体积，体块各边至少按 1 像素计。

| 范围 | 参与判定的体块 |
| --- | --- |
| 全身 | 所有保留体块 |
| 躯干 | 归入躯干的体块 |
| 头 | 颈关节链。缺少头部关节时，以躯干作为头部特性的判定范围 |
| 臂 | 每条肩、肘链分别计算 |
| 腿 | 每条髋、膝链分别计算 |

存在型要求保留对应载体并满足器官配套。门槛型默认要求 50% 覆盖率。比例型按覆盖或供体份额计算。性情和智力按捕获供体的原生头部保留率判定，同源碎片合并，默认门槛为 50%。多头智力取最高级，性情冲突取中立。缺少符合条件的头部时，性情为中立，智力为简单。

腿部特性默认需要一条达标腿链。扑翼飞行和缓降需要两条达标翼臂，飞行还要求满足承重。可挤奶的乳房可在牛与哞菇之间搭配，产物由身体决定。剪毛和鳞甲的配套身体各可支持同种供体的多个产出器官。

生效的覆盖关系如下。

| 特性 | 替代 |
| --- | --- |
| 火焰免疫 | 火焰抗性、阳光灼烧 |
| 冻结免疫 | 冻结抗性 |
| 无需呼吸 | 水下呼吸、离水窒息 |
| 扑翼飞行、悬浮飞行 | 扑翼缓降 |
| 宠物驯服 | 家畜驯服 |

### 查询与使用

- JEI 对供体图标、刷怪蛋或装有生物的纸箱提供配方键和用途键反查。结果按物种显示。供体索引在登录后分批加载，随 `/reload` 刷新。客户端 `showBionicTraitDonorsInJei` 控制供体列表、反查和同步。
- 纸箱的 `Alt` 面板显示生命、DPS、速度、护甲、击退和有效关节数量。灰色特性列出待满足条件。体质列在全身组首位，力量列在手臂组首位。
- 可驯服生物使用黏液球，概率取有效驯服组织在头部的覆盖率。用瓶装或桶装液态活体史莱姆治疗已驯服的生物。对有效背部装鞍后可骑乘，骆驼背部每鞍提供前后双座。潜行右击或骑乘时按 `E` 打开装备界面。

### 特性总表

| 范围 | 特性 ID | 名称 | 供体与载体 | 生效规则 | 效果 |
| --- | --- | --- | --- | --- | --- |
| 全身 | `health_offset` | 体质 | 见[默认供体修正](#默认供体修正)，全部组织 | 比例型 | 修正生命上限 |
| 全身 | `devour` | 吞噬 | 吞噬者的内外层 | 存在型，内外层齐全且外层接地 | 提高撞击伤害。压杀猎物后长出拟态并继承特性 |
| 全身 | `fire_immune` | 火焰免疫 | 火焰免疫生物，全部组织 | 门槛型 | 免疫点燃及火焰、熔岩伤害 |
| 全身 | `fire_resistance` | 火焰抗性 | 火焰免疫生物，全部组织 | 比例型 | 减少受到的火焰伤害 |
| 全身 | `water_sensitive` | 遇水受伤 | 烈焰人、末影人、炽足兽、雪傀儡，全部组织 | 门槛型 | 遇水或雨受伤，主动避开水域 |
| 全身 | `freeze_immune` | 冻结免疫 | 流浪者、北极熊、雪傀儡、凋灵，全部组织 | 门槛型 | 免疫细雪冻结与冰冻伤害 |
| 全身 | `freeze_resistance` | 冻结抗性 | 流浪者、北极熊、雪傀儡、凋灵，全部组织 | 比例型 | 减少受到的冰冻伤害 |
| 全身 | `freeze_vulnerable` | 冻结易伤 | 炽足兽、烈焰人、岩浆怪，全部组织 | 比例型 | 增加受到的冰冻伤害 |
| 全身 | `sun_sensitive` | 阳光灼烧 | 僵尸、僵尸村民、溺尸、骷髅、流浪者、沼骸、幻翼，全部组织 | 门槛型 | 阳光照射时着火，会主动寻找阴影，头盔可消耗耐久遮阳 |
| 全身 | `inverted_healing` | 治疗反转 | 亡灵生物，全部组织 | 门槛型 | 瞬间治疗会造成伤害，瞬间伤害会恢复生命 |
| 全身 | `water_sinking` | 水中下沉 | 亡灵生物，全部组织 | 门槛型 | 在水中自然下沉 |
| 全身 | `moisture_dependent` | 保湿依赖 | 美西螈、海豚，全部组织 | 门槛型 | 需要定期接触水或雨，干燥过久会受伤 |
| 全身 | `heat_sensitive` | 高温灼伤 | 雪傀儡，全部组织 | 门槛型 | 在炎热的生物群系中持续受伤 |
| 全身 | `shoulder_riding` | 肩头伴行 | 鹦鹉，全部组织 | 门槛型 | 驯服后，站立时靠近主人即可停在肩上。主人入水或飞行时会落肩 |
| 全身 | `web_adapted` | 无视蛛网 | 蜘蛛、洞穴蜘蛛，全部组织 | 门槛型 | 穿过蛛网时保持移动速度 |
| 全身 | `projectile_deflection` | 弹射物偏转 | 旋风人，全部组织 | 门槛型 | 偏转风弹以外的来袭弹射物 |
| 全身 | `contact_retaliation` | 接触反伤 | 守卫者、远古守卫者的全部组织，河豚的刺 | 门槛型 | 静止时受到直接攻击，会以荆棘伤害反击 |
| 全身 | `immune_effects` | 效果免疫 | 具有状态效果免疫的生物，全部组织 | 门槛型，每种效果分别计算覆盖率 | 免疫特定的状态效果 |
| 全身 | `natural_armor` | 天然护甲 | 具有基础护甲的生物，全部组织 | 比例型 | 提高护甲 |
| 全身 | `passive_regeneration` | 自然恢复 | 悦灵、凋灵、马系，全部组织 | 比例型 | 自动恢复生命 |
| 全身 | `enchant_vulnerability` | 附魔易伤 | 对应附魔易伤标签中的生物，全部组织 | 门槛型，每种易伤分别计算覆盖率 | 受到对应附魔的额外伤害 |
| 全身 | `ender_teleport` | 末影瞬移 | 末影人、潜影贝，全部组织 | 门槛型，两种供体共同贡献覆盖率 | 通过瞬移躲避弹射物、逃离危险或追近敌人 |
| 全身 | `block_attachment` | 方块吸附 | 潜影贝，底座 | 存在型 | 可依附在方块表面，包括墙壁和天花板。依附时保持不动 |
| 全身 | `magic_resistance` | 魔法抗性 | 女巫，全部组织 | 比例型 | 减少药水、音波和荆棘等魔法伤害 |
| 全身 | `wither_shield` | 凋灵护甲 | 凋灵，全部组织 | 门槛型 | 生命降至一半及以下时，免疫箭、三叉戟和风弹的直接伤害 |
| 全身 | `wool_shearing` | 可剪毛 | 成年绵羊，身子与身体羊毛 | 存在型，身子支持多个羊毛部件 | 使用剪刀收集羊毛，吃草后重新长出 |
| 全身 | `milkable` | 可挤奶 | 成年牛、哞菇的乳房与身体，成年山羊的身体 | 存在型，乳房通用，产物由身体类型决定 | 使用对应容器收集牛奶或蘑菇煲 |
| 躯干 | `wingless_flight` | 悬浮飞行 | 恶魂、凋灵、烈焰人，全部组织 | 门槛型 | 飞行，免疫摔落伤害 |
| 躯干 | `swim_specialist` | 游泳专长 | 具有专门游泳能力的生物，全部组织 | 门槛型 | 可在水中自由游动，游泳速度更快 |
| 躯干 | `shell_defense` | 缩壳防御 | 潜影贝上壳，犰狳外壳与身子 | 比例型，有效部件占全身体积的比例决定减伤 | 受伤时缩壳减伤并原地停留 |
| 躯干 | `knockback_resistance` | 击退抗性 | 铁傀儡、监守者、劫掠兽、疣猪兽、僵尸疣猪兽，全部组织 | 比例型 | 提高抗击退 |
| 躯干 | `rideable` | 可骑乘 | 马系、骆驼、羊驼、行商羊驼、猪、炽足兽，背部 | 存在型 | 装鞍后可骑乘。存在“可驯服”特性时，驯服后骑乘可操控方向 |
| 躯干 | `cargo_chest` | 驮运箱 | 驴、骡、羊驼、行商羊驼，身子 | 门槛型 | 右键可以安装箱子，潜行空手右键打开。潜行持斧右键可拆下 |
| 躯干 | `sonic_boom` | 音波冲击 | 监守者，身子与左右胸腔 | 存在型，三部分配套 | 蓄力释放音波，伤害并击退远处的敌人 |
| 躯干 | `self_destruct` | 自爆 | 苦力怕，全部组织 | 门槛型 | 接近敌人时膨胀自爆。有主人时只会被主人点燃引爆 |
| 躯干 | `egg_laying` | 产蛋 | 成年鸡、叮咚鸡，身子 | 存在型 | 定期产蛋，多个产蛋部件可增加产量 |
| 躯干 | `scute_shedding` | 脱落鳞甲 | 成年犰狳，身子与外壳 | 存在型，身子支持多个外壳 | 定期脱落鳞甲，也可用刷子采集 |
| 躯干 | `pollination` | 授粉催熟 | 蜜蜂，身子 | 存在型 | 采集花粉，帮助附近作物生长 |
| 头 | `disposition` | 性情 | 所有生物，原始头部 | 特殊型，同类性情合并，冲突取中立 | 友好者和平相处，中立者受击后反击，敌对者主动攻击玩家 |
| 头 | `intelligence` | 智力 | 所有生物，原始头部 | 特殊型，取最高有效智力 | 决定近战选臂与追击策略 |
| 头 | `no_breathing` | 无需呼吸 | 亡灵生物，头部 | 门槛型 | 无需呼吸 |
| 头 | `water_breathing` | 水下呼吸 | 水生或长氧气供体，鳃或头部 | 存在型 | 水中呼吸 |
| 头 | `dry_suffocation` | 离水窒息 | 鳕鱼、鲑鱼、热带鱼、河豚、鱿鱼、发光鱿鱼、蝌蚪，鳃 | 门槛型 | 离水过久会窒息，需要回到水中或气泡柱中呼吸 |
| 头 | `tameable` | 可驯服（宠物） | 狼、猫、鹦鹉、狐狸、豹猫、悦灵，头部 | 存在型 | 黏液球驯服，液态活体史莱姆治疗。跟随并协助主人，主人右击可切换坐下 |
| 头 | `livestock_tameable` | 可驯服（家畜） | 马、驴、骡、骆驼、羊驼、行商羊驼，头部 | 存在型 | 黏液球驯服，液态活体史莱姆治疗。驯服后自由游荡 |
| 头 | `vibration_sense` | 振动感知 | 监守者，触须 | 存在型 | 可凭振动追踪附近看不见的目标 |
| 头 | `deterrence` | 生物威慑 | 具有威慑关系的生物，头部 | 存在型 | 让附近惧怕它的生物主动逃离 |
| 头 | `hunting_instinct` | 捕猎本能 | 具有捕猎关系的生物，头部 | 存在型 | 捕猎关系表中的非友方目标 |
| 头 | `pack_alert` | 呼唤同伴 | 狼、蜜蜂、海豚、烈焰人、末影螨、蠹虫、僵尸类、僵尸猪灵、潜影贝、唤魔者、幻术师、掠夺者、劫掠兽、恼鬼、卫道士、猪灵、疣猪兽，头部 | 存在型 | 受到攻击时，会呼唤附近的同伴一起反击 |
| 头 | `head_projectile` | 头部投射 | 羊驼、行商羊驼、雪傀儡、烈焰人、恶魂、潜影贝、凋灵、末影龙、旋风人，头部 | 存在型 | 从头部发射对应弹射物攻击远处目标 |
| 头 | `guardian_beam` | 守卫者光束 | 守卫者、远古守卫者，眼 | 存在型 | 以光束锁定并伤害敌人，失去视线时中断 |
| 臂 | `damage_offset` | 力量 | 见[默认供体修正](#默认供体修正)，原生手臂 | 比例型，单臂结算 | 修正挥臂伤害 |
| 臂 | `wing_flight` | 扑翼飞行 | 蜜蜂、鹦鹉、蝙蝠、幻翼、悦灵、恼鬼、末影龙，翅膀 | 门槛型，有效翼 ≥2，身体体积 ≤ 有效翼载体体积 ×16 | 通过振翅在空中飞行 |
| 臂 | `effect_attack` | 附效攻击 | 洞穴蜘蛛、蜜蜂、河豚、凋灵骷髅、尸壳，全部组织 | 存在型，按实际出手臂触发 | 近战附加状态效果 |
| 臂 | `attack_knockback` | 近战击退 | 供体具备基础近战击退，默认头与手臂。监守者仅手臂，劫掠兽为完整头部与口器 | 比例型，单臂结算 | 增大近战击退 |
| 臂 | `door_handling` | 破门 | 僵尸、尸壳、僵尸村民、僵尸猪灵，全部组织 | 存在型，采用地面寻路 | 可破坏挡路的木门（困难难度且允许生物破坏） |
| 臂 | `wing_slow_fall` | 扑翼缓降 | 鸡、叮咚鸡、鹦鹉，翅膀 | 门槛型，有效翼 ≥2 | 振翅减缓下落，免疫摔落伤害 |
| 臂 | `launch_strike` | 近战击飞 | 铁傀儡攻击手，末影龙、山羊、成年疣猪兽、成年僵尸疣猪兽的头部 | 存在型，由含对应载体的手臂命中触发 | 近战命中时将敌人向上击飞 |
| 臂 | `loot_pickup` | 使用武器 | 僵尸、尸壳、僵尸村民、溺尸、僵尸猪灵、骷髅、流浪者、沼骸、凋灵骷髅、猪灵，攻击手 | 存在型，普通手臂持用武器 | 可持用近战武器，自动拾取更好的武器。主人也可潜行右键交接 |
| 臂 | `spellcasting` | 施法 | 唤魔者、女巫，攻击手 | 存在型 | 释放对应法术攻击敌人 |
| 腿 | `fall_damage_immune` | 摔落免疫 | 猫、豹猫，腿。岩浆怪、铁傀儡、雪傀儡、潜影贝、旋风人，全部组织 | 门槛型 | 免疫摔落伤害 |
| 腿 | `fall_reduction` | 摔落抵抗 | 马、驴、骡、羊驼、行商羊驼、山羊，腿 | 门槛型 | 减轻摔落伤害 |
| 腿 | `powder_snow_walk` | 细雪行者 | 兔、狐狸、蠹虫、末影螨，足部载体 | 门槛型 | 在细雪上行走 |
| 腿 | `lava_walk` | 熔岩行者 | 炽足兽，足部载体 | 门槛型 | 站在熔岩表面 |
| 腿 | `wall_climb` | 攀墙 | 蜘蛛、洞穴蜘蛛，腿 | 门槛型 | 贴墙攀爬，追击敌人或跟随主人 |
| 腿 | `strong_jump` | 强健跳跃 | 马、骷髅马、僵尸马、兔、山羊、青蛙的腿，旋风人的全部组织 | 门槛型 | 跳得更高，可跃上两格高的平台。骑乘时可蓄力跳跃 |
| 腿 | `snow_trail` | 积雪足迹 | 雪傀儡，下半身 | 门槛型 | 行走时在脚下留下雪片 |

叮咚鸡的产蛋器官各自抽取一件产物，概率为鸡蛋 95.4%、金粒 3%、金锭 1%、金块 0.1%、呼唤铃 0.5%。普通鸡产鸡蛋。混装的产蛋条目列出实际供体。

特性、载体和效果由资源定义。性情与智力用独立的头部分类数据。[特性数据](../src/main/resources/data/create_biotech/bionic_traits/) · [头部分类](../src/main/resources/data/create_biotech/bionic_head/)

## 数值与近战

### 体积与移动

生命上限按成品几何的非重叠体积计算。默认 0.40625 方块³对应 20 点生命，5.184234619140625 方块³对应 100 点，曲线渐近上限为 400，最低为 1。碰撞核心的水平位置和宽度按身体非重叠体积分布计算，高度取非手臂体块的完整跨度。

原生移动以非重叠体积 `V` 换算史莱姆等效尺寸 `S = 2 × ∛V`。接地腿为 0–1 条时，默认跳动移速为 `0.2 + 0.1 × S`。接地腿达到两条时，速度取决于接地腿的长度、数量、膝关节和腿部体积占比。有效飞行组织的占比越高，飞行速度越快，边际收益递减。自主飞行与骑乘使用同一速度曲线，跟随倍率可提高自主飞行速度。物理腿单独参与[物理行走](#用物理体做腿)，实际速度还受落脚、负载与摩擦影响。

### 数值继承

数值特性按保留体块分配供体贡献。通常以供体捕获时的完整体积为分母，力量（`damage_offset`）以对应原生手臂的完整体积为分母。单块贡献为「完整供体或原生手臂的数值 × 体块捕获体积 ÷ 对应完整体积」。切分保留各体块的份额。仅汇总生效范围内的体块，臂、腿按关节链计算。

普通数值特性先合计，再将绝对值小于 0.1 的结果归零，其余保留一位小数。体质与力量可为正或负，结算保留完整精度。生命使用全身的体质，近战使用出手臂的力量与击退。固有抗击退默认为 0，叠加特性后的范围为 0–1。

体质与力量的面板显示供体修正点数。实际结算先把每个供体或每条原生手臂的修正 `y` 换成等效体积差 `F⁻¹(F(v) + y) − v`，再按保留份额加入成品或出手臂的实测体积。`F` 为相应曲线，`v` 为供体或原生臂体积，目标超界时取曲线边界。力量折算使用原生臂的长度和空手节奏，结算使用出手臂的实际节奏。例如，末影人完整供体提供 +20 体质，保留其 30% 体积时贡献 +6。每条完整末影人原生手臂各提供 +3 力量。

### 默认供体修正

体质列按完整供体计，力量列按每条完整原生臂计。数据包可用 `values` 修改两项特性的数值。[体质数据](../src/main/resources/data/create_biotech/bionic_traits/health_offset.json) · [力量数据](../src/main/resources/data/create_biotech/bionic_traits/damage_offset.json)

| 供体 | 体质 | 每臂力量 |
| --- | ---: | ---: |
| 悦灵 `allay` | +10 | 0 |
| 骆驼 `camel` | -10 | 0 |
| 牛 `cow` | -10 | 0 |
| 远古守卫者 `elder_guardian` | -50 | 0 |
| 末影人 `enderman` | +20 | +3 |
| 恶魂 `ghast` | -200 | 0 |
| 巨人 `giant` | -200 | +30 |
| 发光鱿鱼 `glow_squid` | -10 | 0 |
| 山羊 `goat` | -10 | 0 |
| 疣猪兽 `hoglin` | -10 | 0 |
| 马 `horse` | -10 | 0 |
| 铁傀儡 `iron_golem` | +50 | +10 |
| 羊驼 `llama` | -10 | 0 |
| 岩浆怪 `magma_cube` | 小／中／大 −10／−35／−110 | 0 |
| 哞菇 `mooshroom` | -10 | 0 |
| 熊猫 `panda` | -10 | 0 |
| 猪 `pig` | -10 | 0 |
| 猪灵 `piglin` | 0 | +2 |
| 猪灵蛮兵 `piglin_brute` | +30 | +3 |
| 掠夺者 `pillager` | 0 | +2 |
| 北极熊 `polar_bear` | -10 | 0 |
| 羊 `sheep` | -10 | 0 |
| 骷髅马 `skeleton_horse` | -10 | 0 |
| 史莱姆 `slime` | 小／中／大 −10／−35／−110 | 0 |
| 嗅探兽 `sniffer` | -100 | 0 |
| 雪傀儡 `snow_golem` | -10 | 0 |
| 鱿鱼 `squid` | -10 | 0 |
| 炽足兽 `strider` | -10 | 0 |
| 行商羊驼 `trader_llama` | -10 | 0 |
| 恼鬼 `vex` | 0 | +3 |
| 卫道士 `vindicator` | 0 | +2 |
| 监守者 `warden` | +100 | +15 |
| 凋灵 `wither` | +100 | 0 |
| 凋灵骷髅 `wither_skeleton` | 0 | +1 |
| 僵尸疣猪兽 `zoglin` | -10 | 0 |
| 僵尸马 `zombie_horse` | -10 | 0 |
| 僵尸猪灵 `zombified_piglin` | 0 | +2 |

史莱姆、岩浆怪和吞噬者的默认体质按实际尺寸计算。设尺寸为 `s`（1–127），参考体积为 `s³ / 8`，体质取「原生血量减去默认几何血量」后四舍五入到最接近的 5。史莱姆和岩浆怪的原生血量为 `s²`，吞噬者为 `2s²`，上限均为 1024。吞噬者的自然三档体质为 −5、−30、−95。野生吞噬者以自身原生血量为基础，新增组织按体积与供体修正结算。装配使上限提高时，同时回复等量生命。

### 近战

原生手臂从静态肩部测量 `reach`，其中含手端半径。发起攻击需朝向目标左右 55° 内，并在 `reach` 内通过扇区判定。接触阶段以 `1.2 × reach` 判定，目标碰撞箱与扇区相交即可命中。发起和接触都检查从肩部到目标碰撞箱最近点的方块遮挡。[独立物理臂](#装一条锤臂)需要实际扫到目标才能命中。[近战判定](../src/main/java/com/nobodiiiii/createbiotech/entity/SlimeBionicCombat.java)

扇区随大臂安装方向确定，以肩至肘为优先基准，单段臂用肩至手端。横向 70°，位于身体前方 180° 内。纵向按姿态连续插值。

| 大臂姿态 | 纵向扫掠范围 |
| --- | --- |
| 水平 | 肩部水平线上下各 45° |
| 垂直下垂 | 肩部水平线至正下方 |
| 垂直上举 | 正上方至肩部水平线 |

侧伸手臂的扇区中心最多偏向本侧 55°，偏置随大臂水平分量变化。转身上限为 10°/tick，准备期瞄准修正上限为 12°/tick。进入接触阶段后锁定方向，身体移动可平移扇区。

| 智力 | 出手策略 |
| --- | --- |
| 简单 | 固定使用单臂 DPS 最高的手臂，按实际持武器的单次伤害和单臂恢复时间比较。同分按右侧槽位、左侧槽位的顺序取第一只。只计这只手臂参与协调 |
| 普通 | 按姿态、武器、可用性和手臂轮换选择，出手时停步 |
| 高级 | 与普通智力使用同一选臂规则，出手时继续追击 |

在 `bionic_head/intelligence/` 配置供体智力。村民、猪灵及袭击生物家族默认为高级，其他有识别结果的供体默认为普通。数据包可覆写分类，劫掠兽和悦灵为普通。成品分类取生效头部特性。

手臂的体积决定几何 DPS 倍率，粗细决定解剖间隔。默认解剖间隔为 10–40 tick，恢复至少 12 tick。全局间隔按 1、2、3–8 只可协调手臂分别乘以 1、0.9、0.8，至少 12 tick。协调检查采用通用方向、距离和视线，出手臂需通过自身的姿态判定。标准僵尸单臂间隔为 20 tick。

每次挥击在开始时登记全局与该臂冷却。动作时长为出手间隔与 20 tick 中的较小值，接触窗口 5 tick，首次接触尝试一次伤害。无肘臂的接触起点为 `clamp(round(间隔 × 0.2), 3, 6) + 2`，有肘臂按空手或持械动画的命中帧换算后提前 4 tick。更换目标时结束当次动作，冷却按已登记时间推进。[动作时序](../src/main/java/com/nobodiiiii/createbiotech/entity/animation/SlimeBionicAttackTiming.java)

缺少攻击臂时，身体通过接触攻击。有效目标通过原版近战距离和视线检查后立即结算，重复受伤由目标的无敌帧控制。默认碰撞基础伤害为 `S`，在 `S > 1` 时生效，进攻起跳等待为平时的三分之一。纸箱 DPS 按空手和全部攻击臂参与协调估算，接触攻击按每 10 tick 一次估算。

`loot_pickup` 生效的普通手臂可持用武器。主手优先分配给惯用侧的合格手臂，其次另一侧。持械附着点随该臂末端体块运动。

在 `config/create_biotech-client.toml` 中开启 `showBionicAttackRange` 可查看挥臂范围。准备阶段显示青蓝色，接触阶段显示橙色。预览和命中使用同一扇区与接触半径。

## 数据包

资源 ID 由命名空间和文件路径确定。同 ID 按数据包优先级取定义。加载顺序为定义、绑定、修改器。绑定按完整 ID 排序，修改器先按 `priority` 升序再按完整 ID 排序。

| 资源路径 | 用途 |
| --- | --- |
| `data/<namespace>/bionic_traits/<path>.json` | 定义 `<namespace>:<path>` |
| `data/<namespace>/bionic_trait_bindings/<path>.json` | 为目标特性补充供体和载体 |
| `data/<namespace>/bionic_trait_modifiers/<path>.json` | 修改或禁用目标特性 |
| `data/<namespace>/bionic_parts/<path>.json` | 声明公共部位 |
| `data/<namespace>/bionic_anatomy/<entity_namespace>/<entity_path>.json` | 为实体声明精确体块模板或模型别名 |
| `data/<namespace>/bionic_head/{disposition,intelligence}/<path>.json` | 配置头部性情和智力 |
| `data/create_biotech/bionic_stats/<id>.json` | 定义基础数值公式 |

`/reload` 验证并替换特性目录。客户端收齐快照后刷新规则、JEI 和供体缓存。有效快照保留到下一次成功加载。目录上限为 4096 项、总计 8 MiB，每项 JSON 最多 128 KiB，同步块最多 256 KiB。[解析入口](../src/main/java/com/nobodiiiii/createbiotech/entity/trait/BionicTraitDataLoader.java) · [目录同步](../src/main/java/com/nobodiiiii/createbiotech/entity/trait/BionicTraitRulesPacket.java)

### 特性定义

| 字段 | 用法 |
| --- | --- |
| `schema_version` | 完整定义填 `1`。内置 ID 也可只写参数覆盖 |
| `scopes` | 非空数组。`whole_body` 单独使用，`head`、`torso`、`arm`、`leg` 可组合 |
| `value_kind` | `ability`、`number`、`effect_set`、`attack_effect_set`、`subtrait_set`。覆盖内置定义时使用其值类型 |
| `inheritance` | `type` 取 `presence`、`coverage_threshold`、`coverage_scaled`。门槛型用 `min_coverage`，默认 0.5。完整数值定义使用 `coverage_scaled`，按供体份额结算 |
| `display` | `name` 与 `description` 接受文本组件 |
| `values` | 实体 ID 或 `#实体标签` 到供体值的映射，精确实体值优先于标签 |
| `automatic_detection` | 启用内置探测或配置的 `gameplay.detector` |
| `carrier` | `roles`、`fallback`、`excluded` 指定载体部位。空 `roles` 默认选用全身组织，可再用绑定限制 |
| `carriers` | 按实体指定各部位的模型标签或体块编号。空数组表示排除，`replace_with_bindings: true` 让有绑定的物种采用绑定的部位集合 |
| `parts`、`effects`、`variants` | 定义私有部位、效果与子特性 |
| `parameters`、`overrides` | 指定数值参数和生效时覆盖的特性 ID |

绑定文件指定 `trait`，可合并 `values`、`carriers`、`parts`、`effects`、`variants`。修改器指定 `trait` 和 `patch`，可选 `priority`（默认 0，范围 ±100000）。对象递归合并，数组与标量替换，`null` 删除字段。`{"patch":{"disabled":true}}` 禁用特性，`optional: true` 允许跳过缺少目标的绑定或修改器。

```json
{
  "trait": "example:frost_arm",
  "values": {"minecraft:zombie": true},
  "carriers": {"minecraft:zombie": {"#frost_hand": ["right_arm", "left_arm"]}}
}
```

示例中的 `#frost_hand` 由同一特性声明，覆盖门槛可用 `patch.inheritance.min_coverage` 修改。[特性定义、绑定和修改器示例](../examples/bionic-traits/README.zh-CN.md)

### 部位与解剖

- 公共部位在 `bionic_parts` 定义，`name` 必填，`order` 默认为 0。`match.exact`、`contains`、`regex` 任一命中即可。`target` 可取 `canonical`（默认，小写字母数字）、`raw`（原名）、`leaf`（名称末段）。正则使用 Java `find()`，可用 `^` 和 `$` 锚定完整名称。
- `entity_namespaces` 和 `excluded_entity_namespaces` 筛选实体命名空间，`any_of` 组合匹配分支。`include_children: true` 选中节点子树，`fallback_to_all` 可让完整供体缺少目标部位时匹配全部体块。
- 私有部位在特性的 `parts` 声明，键使用小写字母、数字和下划线。本特性用 `#部位键` 引用。载体优先级为 `carriers` 精确绑定、私有部位 `bindings`、部位识别规则。
- 标签或零基体块编号数组用于精确选择。需要名称子树时使用 `{"names":["head"],"include_children":true}`。编号始终指向单个体块。
- `bionic_anatomy` 的 `model_aliases` 按 `part` 和节点内 `cubes` 序号补充 `names`。省略 `cubes` 选择节点内全部体块，也可用 `entity_type` 指定实体。别名规则适用于主模型和图层。`baby`、`cube_count`、`seams` 用于同文件的服务端模板。
- 原始模型标签、父子关系、材质和体积在捕获时记录。材质来源标签用 `material/<命名空间>/<纹理路径>/<模型名>`，可由精确绑定或 `target: "raw"` 匹配。

部位目录最多 1024 项，每项特性最多引用 256 个部位。内置公共部位、物种模板和模型别名可直接用资源 ID 引用。[部位定义](../src/main/resources/data/create_biotech/bionic_parts/) · [解剖模板](../src/main/resources/data/create_biotech/bionic_anatomy/)

### 条件与行为

`conditions` 在装配判定中追加要求，特性覆盖后会重新核对依赖。内置 `create_biotech:body_volume` 使用 `min/max`，`create_biotech:requires_trait` 使用 `trait`，`create_biotech:source_count` 使用 `min`。`carrier.selectors` 取多个选择器的并集，再与载体相交。内置 `create_biotech:parts` 用 `names` 匹配模型标签。天气、目标与时间等动态条件写入行为或事件。

`behaviors` 数组最多 64 项，每项使用完整 `type` ID。服务端在重载时编译，并执行生效特性的组件。

| 类型（`create_biotech:`） | 参数 |
| --- | --- |
| `attribute` | `attribute`、`amount`、`operation`（默认 `add_value`，另有 `add_multiplied_base` 和 `add_multiplied_total`）、`scale`（`strength/value/none`）。对现有属性施加临时修正 |
| `status_effect` | `effect`、`duration_ticks`、`amplifier`、`interval_ticks`、`chance`。周期对自身施加效果 |
| `on_hit_effect` | `effect`、`duration_ticks`、`amplifier`、`chance`。在提供该特性的手臂成功命中时施加 |
| `damage_multiplier` | `multiplier`（默认 1，范围 0–100）、`damage_type`、`damage_tag`。按强度插值，在防御前调整传入伤害 |
| `regeneration` | `interval_ticks`（默认 100）、`amount`（默认 1），按强度回复生命 |
| `item_production` | `item`、`count`（默认 1）、`interval_ticks`（默认 6000），在存活且启用 AI 时周期掉落 |
| `effect_immunity` | 读取当前生效的 `effect_set` |
| `inherited_attack_effects` | 读取 `attack_effect_set`，按实际出手臂触发 |

临时属性在装配、目录或生效状态变化时清理。已经施加的效果按时结束，已产出的物品保留。组件异常会停用当前实体的该组件，装配或目录更新后重新绑定。

### 玩法扩展

在特性根对象写 `gameplay`，也可用修改器的 `patch.gameplay`。可直接安装数据包和服务端脚本查看规则组合。[仿生玩法扩展示例](../examples/bionic-gameplay/README.zh-CN.md)

| 字段 | 用法 |
| --- | --- |
| `relations` | 为 `hunting_instinct`、`deterrence`、`pack_alert` 指定 `rules`。`donors` 省略时匹配全部有效供体，`targets` 必填。两者接受实体 ID 或标签。`range` 默认 16 格（0–128），威慑 `speed` 默认 1.2，捕猎 `cooldown_ticks` 默认 0 |
| `outputs` | 替换 `egg`、`scute`、`brush`、`shear`、`milk`、`stew` 的产物，按器官抽取的通道各自结算 |
| `production` | 以完整 `id` 声明周期产出，`min_interval_ticks` 默认 6000，`max_interval_ticks` 默认等于最短间隔，范围 20–24000 tick。可用 `per_organ` 按有效部位分别抽取 |
| `interactions` | 以完整 `id` 声明 `ingredient` 和产物。`consume` 默认 1，`tool_damage`、`cooldown_ticks` 默认 0，`owner_only` 默认 `true`。非空数组接管该特性的挤奶或刷取交互 |
| `equipment` | 按 `donors` 匹配，较后规则优先。驯服用 `tame_item/taming_chance`，货箱用 `chest_item/capacity`，骑乘用 `saddle_item/seats/seat_offsets` |
| `anatomy` | `any_of` 的外层选择一组，组内全部部位须齐全。`group_by` 可取 `species`（默认）、`source`、`limb`、`body`。完整分支的体块计入载体 |
| `detector` | 为开启 `automatic_detection` 的 `ability` 或 `number` 特性提供探测。内置 `create_biotech:attribute` 读取 `attribute`，再应用 `scale` 与 `offset` |
| `attacks` | 按 `variants` 中的完整变体 ID 注册执行器，配合 `values` 绑定供体。`range`、`min_range`、`warmup_ticks`、`action_ticks`、`cooldown_ticks` 配置时序。内置 `projectile` 使用 `entity/speed/inaccuracy/count`，`direct_damage` 使用 `damage` |

- 关系和器官组合的 `replace_native` 默认为 `false`（追加），设为 `true` 时采用自定义规则。关系的 `condition` 可用 `create_biotech:environment`，字段为 `line_of_sight`、`target_in_water`、`target_baby`、`tamed`、`maximum_light`。安装范围和覆盖率参与载体判定。
- 产物用 `item` 或 `loot_table` 二选一，`min/max` 默认 1，范围 0–64。战利品表使用 `minecraft:gift`，提供 `this_entity` 与 `origin`，数量为抽表次数。周期与交互的 ID 在同一阵列中唯一。周期在存活且启用 AI 时推进，首轮等待一个周期，计时随实体存档。玩家交互在产出确认后扣材料与耐久。
- 货箱容量为 0–54 格。座位为 1–16 席，超过两席时为每席填写相对首座的 `[x,y,z]` 偏移，各轴 ±16 格。省略 `seats` 时按偏移数量计。容量缩小时溢出物品掉落，座位缩减时超出乘客下车。
- 自定义攻击使用实际载体的发射点、目标判定、动作同步和冷却。新特性用 `subtrait_set` 描述变体。弹速范围 0.01–20，散布 0–180，数量 1–64，直接伤害 0–2048（默认 6）。复杂执行器可通过 Java 注册。

### 数值公式

在世界的 `serverconfig/create_biotech-server.toml` 的 `[bionicStats]` 中设置数值锚点和上限。新世界的默认值可填入 `defaultconfigs/create_biotech-server.toml`。配置加载后重算曲线并同步客户端。长度用方块，体积用方块³，速度用 Minecraft 属性值，间隔用 tick。[参数定义](../src/main/java/com/nobodiiiii/createbiotech/content/surgery/stats/BionicStatParameters.java)

| 参数 | 默认值 | 作用 |
| --- | ---: | --- |
| `health_maximum` | 400 | 生命曲线上限，Minecraft 属性允许最高 1024 |
| `health_anchor_volume` / `health_anchor_value` | 0.40625 / 20 | 第一个生命锚点 |
| `health_second_anchor_volume` / `health_second_anchor_value` | 5.184234619140625 / 100 | 第二个生命锚点 |
| `movement_maximum` | 0.6 | 双腿及以上步行时的速度上限 |
| `leg_anchor_length` / `leg_anchor_speed` | 0.75 / 0.23 | 腿长曲线第一个锚点，未计腿数、体积和膝盖乘数 |
| `leg_second_anchor_length` / `leg_second_anchor_speed` | 1.875 / 0.36 | 腿长曲线第二个锚点 |
| `hopping_speed` | 0.23 | 缺少体积测量时的跳动速度 |
| `flight_maximum` | 0.6 | 有效飞行组织占比 100% 时的速度 |
| `flight_anchor_ratio` / `flight_anchor_speed` | 0.25 / 0.3 | 飞行曲线锚点 |
| `swimming_speed` | 1 | 专精游泳启用时的移动属性值 |
| `base_attack_damage` | 3 | 使用攻击臂时，装备与手臂几何乘数之前的基础伤害 |
| `base_knockback_resistance` | 0 | 固有抗击退，叠加供体贡献后取 0–1 |
| `base_follow_range` | 35 | 基础感知距离 |
| `arm_dps_maximum` | 4 | 单臂体积 DPS 倍率曲线的渐近上限 |
| `arm_anchor_volume` / `arm_anchor_dps_scale` | 0.046875 / 1 | 单臂体积与 DPS 倍率锚点 |
| `arm_anchor_thickness` / `arm_reference_interval` | 0.25 / 20 | 等效粗细与攻击间隔锚点 |
| `arm_minimum_interval` / `arm_maximum_interval` | 10 / 40 | 解剖攻击间隔范围，单位 tick |
| `global_minimum_interval` / `global_maximum_interval` | 12 / 40 | 实际攻击间隔范围，最小值也用于默认的单臂恢复 |

生命和腿长锚点的输入与输出均递增。生命输出低于上限。腿长锚点满足 `S2/S1 < L2/L1` 且 `S2 ≤ movement_maximum`。飞行锚点占比在 0 与 1 之间，锚点速度低于飞行上限。单臂 DPS 锚点低于倍率上限，粗细锚点间隔处在解剖上下限内。参数校验按整个配置完成。

`data/create_biotech/bionic_stats/<id>.json` 中的 `expression` 定义该项公式。例如，`max_health.json` 使用体积和服务端配置的生命上限。

```json
{"expression": "clamp(20 + volume * 15, 1, health_maximum)"}
```

| 数值 ID | 几何输入 | 输出范围 |
| --- | --- | --- |
| `max_health` | `volume` | 1–1024 |
| `movement_speed` | `leg_length`、`leg_count`、`knee_count`、`leg_volume_ratio`、`slime_size` | 0–1024 |
| `flying_speed` | `flight_volume_ratio` | 0–1024 |
| `swimming_speed` | 无 | 0–1024 |
| `attack_damage` | `volume`、`slime_size` | 0–2048 |
| `knockback_resistance` | `volume` | 0–1 |
| `follow_range` | `volume` | 0–2048 |
| `arm_dps_scale`、`arm_attack_interval` | `arm_volume`、`arm_length`、`arm_thickness` | 倍率 0–1024，间隔 1–1200 |
| `arm_damage_multiplier` | `arm_volume`、`arm_length`、`arm_thickness`、`arm_dps_scale`、`arm_interval` | 0–1024 |
| `arm_recovery` | `arm_interval` | 1–1200 |
| `attack_interval` | `arm_recovery`、`arm_count` | 1–1200 |

`volume` 是非重叠体积。腿长取接地腿平均值，腿数与膝数也按接地腿统计。肩至手端的 `arm_length` 至少取 1/64 格，`arm_thickness = sqrt(arm_volume / arm_length)`。`arm_interval` 是取整后的解剖间隔。`arm_count` 统计参与当前协调的攻击臂。挥臂伤害公式的 `slime_size` 取 `-1`。

表达式可引用上表输入、全部配置参数和校准变量 `health_offset`、`health_exponent`、`length_asymptote`、`length_half_saturation`、`flight_exponent`、`arm_dps_offset`。语法支持算术、比较、逻辑运算、三元表达式、常量 `pi/e`，以及 `min/max/pow/clamp/lerp/abs/sqrt/cbrt/log/ln/log1p/exp/floor/ceil/round/sin/cos`。每条上限为 4096 字符、256 个节点和 64 层，快照最多 65536 字符。[默认表达式与输入](../src/main/java/com/nobodiiiii/createbiotech/api/bionic/BionicStat.java)

重载时编译公式，运行计算异常时回退至按当前配置校准的默认公式。下一服务端 tick 刷新基础属性。已有动作使用开始时的快照，现有生命值至多保留到新上限。自定义生命或伤害曲线用于供体折算时，应在可测体积内单调递增。

## 扩展接口

### KubeJS

在 `kubejs/server_scripts/` 使用 KubeJS `2101.7.2-build.381` 和 Rhino `2101.2.7-build.81`。定义事件生成数据包资源，按常规数据包优先级加载。

| 入口 | 用法 |
| --- | --- |
| `BionicTraitEvents.definitions` | `register`、`bind`、`modify`、`anatomy` 接收 `(id, json)` 写入对应目录。`gameplay(trait, json)` 写入玩法修改器。同一资源 ID 每次事件只写一次 |
| `BionicTraitEvents.tick` | 生效特性每服务端 tick 触发，在组件之后 |
| `BionicTraitEvents.melee` | 提供该特性的手臂成功命中后触发，附 `target` 和 `arm` |
| `BionicTraitEvents.hurt` | 组件倍率之后、防御之前，可读取 `source`、改写非负有限的 `amount` 或调用 `cancel()` |
| `BionicGameplayEvents` | 监听下表的玩法事件 |
| `BionicStatEvents.formulas` | `set(stat, expression)` 设置表达式，`define(stat, json)` 使用指定公式类型。`stat` 接受短名或完整 ID |
| `BionicTraits`、`BionicStats` | 查询特性结果、数值配置和规则版本 |

`tick/melee/hurt` 提供 `entity`、特性 `id` 与 `result`，可按特性 ID 过滤。客户端从服务端接收生成的数据。自定义 Java 公式、解剖条件与载体选择器的精确客户端预览使用相同附属模组。

```js
BionicTraitEvents.definitions(event => {
  event.gameplay('create_biotech:egg_laying', {
    outputs: {egg: {item: 'minecraft:gold_nugget', min: 1, max: 2}}
  })
})

BionicStatEvents.formulas(event => {
  event.set('attack_interval', 'max(global_minimum_interval, 15)')
})
```

### Java

公开类型位于 `com.nobodiiiii.createbiotech.api.bionic`，以下 API 版本为 `1`。在 common setup 的 `enqueueWork` 中、首次数据加载前注册。重载时编译工厂，返回实例由实体共享。装配条件、选择器、检测器与数值公式使用纯计算，临时属性在组件的 `removed` 回调中清理。

| API | 方法 |
| --- | --- |
| `BionicTraitApi` | `definitions(level)`、`find(level, id)`、`result(entity, id)`、`evaluate(assembly, level)` 查询。`registerBehavior`、`registerCondition`、`registerCarrierSelector` 注册工厂。`registerDefault` 和 `registerAnatomyDefault` 注册默认数据 |
| `BionicGameplayApi` | `registerAttack` 提供 `canUse/fire`，`registerDonorDetector` 读取供体，`registerRelationCondition` 检查关系，`registerAnatomy` 在候选范围内选取组织 |
| `BionicStatApi` | `registerFormulaType` 注册编译工厂，`registerDefault` 提供默认公式。`variables`、`parameters`、`revision` 和 `evaluate` 查询或求值 |

行为 `BionicBehavior` 提供 `tick`、`melee`、`incomingDamage`、`allowsEffect`、`removed`。`Context.modifierId()` 可为组件生成属性修正 ID。载体选择器返回原始体块索引的独立 `BitSet`。数值公式通过 `context.get(name)` 读取配置及几何参数，数值查询按 `Level` 选择快照。详见[仿生公开 API](../src/main/java/com/nobodiiiii/createbiotech/api/bionic/)。

### 玩法事件

Java 在 `NeoForge.EVENT_BUS` 监听 `BionicTraitEvent.Tick/Melee/Hurt` 和 `BionicGameplayEvent`。后者以 `kind/phase` 区分操作，与 KubeJS 的 `BionicGameplayEvents` 对应。

| 事件 | ID 或时机 |
| --- | --- |
| `interact` | `create_biotech:interact`，实体右击前后 |
| `produce` | `<特性ID>/<通道>` 或自定义产物 ID，确认产物前与成功后 |
| `specialAttack` | 攻击变体 ID，发射前后 |
| `equipment` | `create_biotech:equipment`、`create_biotech:remove_chest`，安装或拆除前后 |
| `tame` | `create_biotech:tame`，`before.amount` 是概率，`after.amount` 是成功 1 或失败 0 |
| `pack` | `create_biotech:pack`，写入捕获箱前后 |
| `release` | `create_biotech:release`，生成前与成功释放后 |
| `assembly` | `create_biotech:assembly`，安装装配后 |
| `traitChanged` | 特性 ID，结果变化后，`amount` 为生效 1 或失效 0 |

事件提供 `phase/id/entity/assembly/player/target/hand/item/outputs/amount/result`，当前操作用到的上下文字段按需提供。`before` 可取消或修改产物和数值。右击事件也可设置 `result` 接管处理。`after` 用于观察。周期产出取消后按下一周期继续。

## 故障提示

部件或预览发生变化时先重新选择。粘合需要同一工作面和实际接触，面、棱、角接触均有效。调整超限或第三阶段空间校验失败时可继续编辑预览。手术台的来源记录上限为每个连通工作面 16,384 条。

下表列出 `message.create_biotech.surgical_table.` 的语言键后缀。

| 语言键后缀 | 游戏提示 | 判定 |
| --- | --- | --- |
| `operation_failed` | 操作失败 | 通用校验或操作失败 |
| `no_space` | 手术台没有足够位置放置 | 越出台面、占位冲突或排布搜索确认空间不足 |
| `preview_changed` | 手术台上的部件已变化，请重新选择后再操作 | 预览对应的部件状态发生变化 |
| `different_table` | 只能连接同一手术台工作面上的部件 | 所选部件分属不同工作面 |
| `edit_limit` | 调整超出范围，请继续调整或左键放弃 | 调整导致断连、失去接触或超出该操作的位移范围 |
| `invalid_capture` | 纸箱内容已失效 | 捕获数据无效或实体还原失败 |
| `unsupported_subject` | 手术台只能放置拟态生物 | 放置要求捕获内容为拟态生物 |
| `invalid_assembly` | 纸箱中的拟态生物没有有效的组装数据 | 装配数据或来源布局无效 |
| `model_unavailable` | 无法获取该生物的可切分模型 | 当前操作缺少可切分模型或所需几何数据 |
| `model_changed` | 该躯体的模型与保存时不一致，只能铲除或破坏手术台取回 | 客户端模型拓扑与台面记录不同 |
| `invalid_table` | 手术台工作区域无效 | 缺少有效的台面控制器或工作区域 |
| `table_full` | 手术台容纳的生物数量已达上限 | 放入供体会超过来源记录上限 |
| `glue_contact_required` | 两个部件必须接触才能粘结，请重新选择粘合位置 | 所选体块需要实际接触 |
| `symmetry_target_required` | 未选中有效的镜像参考方块 | 镜像操作需要有效参考方块 |
| `symmetry_plane_required` | 未选中有效的对称面 | 镜像操作需要有效对称面 |
| `limb_not_connected` | 关节只能连接两个直接相连的部件 | 所选两部分需要直接连接 |
| `limb_prosthetic` | 原生关节不能直接连接义体插座。请右击义体关节方块选择关节类型 | 胶合插座后在方块的「物理肢体」页设置类型 |
| `limb_same_combination` | 这两个部件已被蜂蜜固化为一体，无法转动 | 所选两部分属于同一蜂蜜组合 |
| `limb_already_driven` | 该部件已由另一个关节驱动 | 所选活动部件已归另一个关节 |
| `limb_limit` | 这具身体无法再安装该种关节 | 同类一级关节达到数量上限 |
| `limb_secondary_limit_elbow` | 该关节无法容纳更多的肘关节 | 对应肩关节的肘关节容量已满 |
| `limb_secondary_limit_knee` | 该关节无法容纳更多的膝关节 | 对应髋关节的膝关节容量已满 |
| `limb_primary_conflict` | 一级关节不能安装在另一个一级关节上，且活动部件必须由该关节唯一依附 | 一级关节发生嵌套或活动部件存在多重依附 |

装配、特性与实体状态可用调试棒导出，存档结构见发布格式清单。[拟态诊断](mimic-debugging.zh-CN.md) · [存档格式](surgical-save-compatibility.zh-CN.md)
