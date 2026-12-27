# 能工智人积木与扩展

适用于 Minecraft 1.21.1。能工智人从服务端数据包读取积木、菜单类别和职业库。编辑器和解释器共用同一套定义，内置 [119 个积木定义](../src/main/resources/data/create_biotech/biocomputing/blocks)。

## 快速上手

在创造栏的「装置与装备」分区，爆破室核心前依次是空的能工智人仓、能工智人和创造能工智人。在创造栏或默认配置的 JEI 中搜索「能工智人」或「生物计算机」即可找到这三种物品。英文对应的搜索词为 `Intelligent Artificer` 和 `Biocomputer`。

在创造栏中搜索「能工智人」还可找到已装入各职业村民的成品，也可直接搜索「农民」「图书管理员」等职业名。这些变体仅在搜索页列出。分区里的普通能工智人默认装有无业村民。

放置空的能工智人仓（`create_biotech:empty_biocomputer`）。空仓没有操作界面，不保存脚本，也不参与网络或显示链接。手持装有村民的[小型或大型纸箱](../src/main/resources/data/create_biotech/recipe/item_application/computer_manual_only.json)或[捕捉网](../src/main/resources/data/create_biotech/recipe/item_application/computer_from_capture_net_manual_only.json)，右击空仓任一半即可装入村民，组成同朝向的能工智人（`create_biotech:biocomputer`）。生存模式下使用纸箱会返还对应的空纸箱。使用捕捉网会清空网兜，不额外消耗耐久。村民的职业决定可用的扩展库。

村民装入后无法单独取出或替换。拆除空仓掉落空仓，拆除成品掉落带有原村民的能工智人。重新放置成品会恢复村民，脚本和网络绑定不会随物品转移。

右击机身打开编辑器。保存脚本后，对准正面的拉杆基座按住右键，准星下方会出现一条无字的黄铜刻度条。空闲时向右拖到底，停稳后松手即可运行已保存的脚本。运行时向左拖到底，停稳后松手即可停止整组计算机，已保存的脚本保持不变。提前松手或按 Esc 会取消操作。

新程序默认带一个「当程序启动时」启动头。可以移动、复制或删除它，也可以从「流程」分类的第一项拖出更多启动头。第一个启动头不占步骤容量，之后每个占一块。删除全部启动头后仍可保存，定时和事件脚本照常运行。

每次启动程序时，每个接有步骤的启动头各执行一次。一个脚本等待或执行「停止当前脚本」时，其他脚本可以继续。

点击底栏帮助按钮右侧的「面板边框」，向右展开「木色内凹」「分区配色」（默认）和「黄铜包角」三个选项。绿色底色表示当前样式。点击选项立即切换并自动保存到本机，再点「面板边框」收起选项。

手持机械动力的剪贴板，右击机身任一半复制本机已保存的脚本，左击目标机身粘贴。**粘贴会覆盖目标机组内所有计算机的已保存脚本**，不会启动或中断程序。复制会保留积木位置和散放的积木，不会带走村民、合并设置或网络绑定。剪贴板上的笔记不受影响。粘贴和在编辑器中保存一样，需要满足容量、职业库和仓储链接要求。

也可以给机身的上半格或下半格接入红石。计算机空闲时，信号从 0 变为正值就会启动一次已保存的脚本。持续供电或改变非零信号强度都不会重复启动。断电不会中断脚本，运行或等待输出结束期间收到的脉冲也不会排队。红石启动时没有玩家身份，无法使用仅限所有者的库存网络。

拉杆和基座灯光跟随脚本启停。红石或编辑器启动脚本时，整组拉杆平滑移向右侧。脚本运行和等待输出结束期间，拉杆保持在右侧，基座中央的槽内呈绿色呼吸光。正常结束或手动停止时，绿灯立即熄灭，拉杆从当前位置平滑回弹，即使红石仍在供电。瞬间完成的脚本也能看到一次快速拉动和回弹。

脚本报错时，槽内呈红色呼吸光。打开编辑器会熄灭红灯并保留报错详情。重新运行时，灯光随本次脚本状态更新。

默认每个机组每游戏刻共享 40 毫秒的脚本执行时间，独立运行的单机也有同样的额度。同一刻内的程序启动、事件检测和全部脚本合计用时，增加成员不会提高上限。优先统计服务端线程的 CPU 时间，无法获取时按实际经过的时间计算。超限后整组程序立即停止，编辑器显示「机组单刻执行时间超限，程序已停止」，已保存的脚本保留。正在执行的外部调用会在返回后检查耗时。

面对计算机正面，左侧天线在向打包机发出请求时出现波纹，顶部绿灯在显示链接器收发数据时闪烁。右侧两支辉光管分别指示无线红石输入和输出。任一频道收到外部信号时前管亮，任一频道正在发送信号时后管亮。计算机读到自己发出的信号时，前管不会因此亮起。

### 输出保持与结束

终端「输出」页有文本时显示「正在输出」。脚本停止或清空文本后，标题变为「上次输出」，下方保留最后一次非空的内容和行号。重新打开编辑器或读档后仍可查看。显示链接器只读取当前输出。

默认每次写入非空文本或输出非零红石信号时，对应的行或频段从写入时刻起至少保持 20 游戏刻（20t）。计时互相独立，后续积木照常执行。满 20t 后，如果程序还在运行，输出会继续保持。

- 脚本可以随时覆盖同一行或频段，新值立即生效并重新计时。清空文本、写入空行或将红石强度设为 0 会立即取消对应的保持时间，其他输出不受影响。红石脉冲按积木指定的时长发送。
- 在编辑器中点击「停止」或把任意一台计算机的拉杆拉回左端，都会立即清空整组文本、关闭红石并让拉杆复位，即使仍在等待输出或发送定时脉冲。程序自然结束时，先等整组仍有效的输出满足保持时间，再执行相同的停止操作。
- 「停止当前脚本」只结束当前这次调用。如果还有其他脚本或事件监听，整组继续运行。若这是最后一个运行中的脚本，立即停止并清空输出。
- 按默认设置，输出文本后等待 10t，程序只需再等 10t 就能结束。如果第 10t 又开启红石，两项输出都会保留到第 30t。若在第 15t 主动关闭该频段，文本仍在第 20t 清空。

### 横向连接多台计算机

编辑器底栏的分隔线左侧有两个并排的按钮，左边是「独立运行」，右边是「合并相邻计算机」。绿色按钮表示当前模式，悬停可查看说明。每台机器分别保存这个设置，默认独立运行。

同一高度前后左右相邻、且都开启合并的计算机会连成一组。朝向不限，可以拐弯和分叉，斜角和上下相邻不连接。关闭合并的机器只用自己的脚本、库、端口和积木容量，也不会连接两侧的机器。例如三台排成一行，中间一台关闭合并后，左右两台就各自独立运行。

- **开启合并**时，能工智人和创造能工智人都能加入。整组共享成员解锁的库，接入创造机即可使用全部库。开启合并前会检查相邻组的交互及库存网络权限。切换开关不会替你保存草稿或覆盖脚本。若存在不同版本，打开哪台机器就能看到哪台的脚本。
- **保存或手动运行**时，用当前脚本覆盖整组，包括原样保存、关闭编辑器时自动保存修改，以及拉动某台机器的拉杆运行其已保存的脚本。每台都存一份完整副本。脚本在整组只执行一次，从任意成员都能停止。单独保存不会重启正在执行的脚本。两组都在运行时接通会停机，以免重复执行。
- **红石启动**时，整组执行最先通电的机器上保存的脚本，其他成员的脚本保持原样。所有成员都断电后，下一次通电才能再次触发。
- **关闭合并或拆开机器**后，每台机器都保留上次保存的副本，之后只在仍然相连的组内同步。原来执行脚本的机器仍在、容量和库都满足要求时才会继续运行。超出容量的脚本仍能打开、复制和删减。重新接入足够的机器或精简脚本后即可保存和运行。只计算已加载的机器，连接不会强制加载区块。

容量按实体机类型累加。下表列出默认值。只统计步骤积木，变量、表达式和字面量等数据块不占步骤容量。

| 机型 | 步骤积木 | 显示输入口 | 输出行 | 无线红石频段 | 物流网络槽 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 普通能工智人 | 128 | 4 | 4 | 4 | 4 |
| 创造能工智人 | 8192 | 256 | 256 | 256 | 256 |

每个工作区最多 8192 块步骤积木。创造机默认提供普通机 64 倍的容量，机组成员数和单刻执行时间仍按实际机组计算。循环最短间隔为 1 游戏刻，物流下单和显示、红石输入输出遵循机械动力原版限制。

同组机器从北向南、同排从西向东编号。各台机器按自己的容量连续占用编号。例如在默认配置下，普通、创造、普通三台依次占用第 1～4、5～260、261～264 号输入口。显示链接器对准任意成员均可选择整组的任意输入口，也可读取整组的输出，并可在显示链接器界面按「从第 X 行」（默认第 1 行）与「到最后 1 行 / 到第 X 行」指定输出范围。拆除计算机或取消合并导致显示链接器配置的输入口或输出行范围越界时，越界部分会直接舍弃。编辑器的「信息」页显示合并成员、本机编号与配额。增减机器后编号会重新排列，已有的输入数据、频段和物流绑定仍留在各自的机器上。同名绑定优先使用编号靠前的机器。

### 服务端设置

在服务端或单人游戏实例的 `config/create_biotech-server.toml` 中修改 `[biocomputing]`。若存档的 `serverconfig/` 下有同名覆盖文件，以该存档的配置为准。

```toml
[biocomputing]
stepBlocks = 128
inputPorts = 4
outputLines = 4
wirelessChannels = 4
stockNetworkSlots = 4
creativeMultiplier = 64
executionBudgetMillis = 40
minimumOutputTicks = 20
```

- 前五项分别设置普通机的步骤积木数（1～8192）、显示输入口数、文本输出行数、无线红石频段数和物流网络槽数（后四项各 1～64）。
- 创造机只设一个容量倍率 `creativeMultiplier`（1～128）。例如把 `outputLines` 改为 6、倍率改为 8，普通机有 6 行，创造机有 48 行，两台合并后有 54 行。步骤积木数仍受工作区上限约束。
- 容量和倍率在重新进入世界或重启服务端后生效。调整前请备份存档。缩减容量后，超出本机范围的端口缓存和绑定在下次保存时会被舍弃。已保存的程序会保留，但超额时需要增加容量或删减积木才能运行。调整混合机组的容量后，检查排在后面的机器所用的端口和行号，脚本和显示链接器不会自动改号。
- `executionBudgetMillis`（1～1000 毫秒）设置机组单刻的总执行时间上限。过高可能拖慢服务器。`minimumOutputTicks`（0～1200 游戏刻）设置新写入的文本和持续红石信号的最短保持时间，0 取消额外保持，定时脉冲不受影响。两项时间设置在配置重新加载后生效，都不乘创造倍率。

### 创造机与蓝图

机械动力打印蓝图时会保留创造能工智人的已保存程序，前提是程序未包含已采样的仓储链接站。打印不会恢复运行状态、合并开关、已有频道绑定或输入输出缓存。放置后再启动程序。可直接试用[单机导航蓝图](../examples/biocomputing/flight-control/compass-mini.zh-CN.md)。

### 自定义函数

在「流程」中找到紫色的「定义函数」「函数参数」「返回值」「调用函数」。四块都属于核心库。要把一段计算嵌进其他积木的输入槽，用函数。要等待、循环、控制红石或显示内容，用过程。

以 `平面距离(x, z)` 为例，可以直接复制[两个函数的积木 JSON](../examples/biocomputing/math-functions.json)，在画布空白处按 Ctrl+V。示例只添加「平面距离」和「仰角」两个定义，需要数学库。也可以自己搭建。

1. 拖出「定义函数」，在第一个槽里填 `平面距离`。在括号里填 `x`，点右侧「＋」再填 `z`。「−」移除最后一个参数。每个函数可有 0～16 个参数，函数名在程序内唯一，参数名在本函数内唯一。
2. 在函数体里放入「返回」，把平方根积木放进返回槽。用加法和乘法拼出 `x * x + z * z`。把「参数」积木放进乘法输入槽后，从下拉菜单选 `x` 或 `z`。
3. 在「当程序启动时」下面放「追加显示」，把「调用函数」放进显示槽。选择 `平面距离`，填入 3 和 4，运行后显示 5。
4. 调用结果也能参与下一次计算。示例中的 `仰角(3, 5, -4)` 会调用 `平面距离(3, -4)`，最后返回 45°。

```js
function 平面距离(x, z) {
    return sqrt(x * x + z * z)
}

function 仰角(dx, dy, dz) {
    return atan2(dy, 平面距离(dx, dz))
}
```

函数名和参数名改动时，对应的引用会跟着改名。调用按位置传参，实参从左到右各求值一次。切换到参数较少的函数时，已填的多余输入会保留，点调用积木的「−」可逐个移除。参数数量不符时，终端会提示并定位到调用处。

函数在当前刻内同步求值。函数体支持「如果」「如果／否则」、定义变量、赋值、增加、切换真假和「返回」。遇到第一个「返回」就结束本次调用，可返回数字、文本、布尔值、物品、列表或映射。每条实际执行路径都要返回值。函数里读取参数要用「参数」积木。变量写入仅在本次调用内有效，读取时优先取本地值，否则取全局值。

函数可以嵌套或递归调用，最多同时进入 16 层函数，连续嵌套的返回值积木最多求值 64 层。所有调用共用本刻的求值和执行时间配额。函数内执行等待、循环、调用过程或输出等指令时会报错。

### 数学与角度

「运算」中的数学库可由盔甲匠、武器匠、工具匠或制图师解锁。点击积木上的下拉菜单切换函数。下表用函数名表示运算，括号内为输入槽顺序。

| 积木 | 用法 |
| --- | --- |
| 常数 | 在 π 和 e 之间切换 |
| `asin(x)`、`acos(x)`、`atan(x)` | 与正三角函数一样使用度数。`asin` 和 `acos` 的输入要在 [−1, 1] 内 |
| `atan2(y, x)` | 先 Y 后 X，从正 X 轴向正 Y 轴为正，范围为 (−180°, 180°]。`atan2(0, 0)` 约定返回 0° |
| `to_radians(x)`、`to_degrees(x)` | 度转弧度、弧度转度。180° 对应 π 弧度 |
| `ln(x)`、`log10(x)`、`log2(x)`、`exp(x)` | 分别求自然对数、常用对数、以 2 为底的对数和 e 的 x 次方 |
| `log(base, value)` | 先填底数，再填真数。真数和底数都必须大于 0，底数不能为 1。`log(0.5, 4)` 得 −2 |
| `lerp(from, to, t)`、`lerp_angle(from, to, t)` | 线性插值和最短方向角度插值。比例可超出 0～1。正好相差半圈时向负方向转。角度插值保留连续值，`lerp_angle(350, 10, 0.5)` 得 360°，对 360 取余后得 0° |

### 扩展包

可直接安装 [工程库数据包](../examples/biocomputing/datapack) 或 [KubeJS 校准库](../examples/biocomputing/kubejs/server_scripts/biocomputing.js)。安装方法和预期输出见 [示例说明](../examples/biocomputing/README.zh-CN.md)。两者都支持 `/reload`，也可以单独使用。Java 附属模组可以直接内置同样的 `data/` 资源。

| 文件路径 | 资源 ID | 用途 |
| --- | --- | --- |
| `data/example/biocomputing/categories/engineering.json` | `example:engineering` | 工程类别 |
| `data/example/biocomputing/libraries/engineering.json` | `example:engineering` | 工程库 |
| `data/example/biocomputing/blocks/invert_signal.json` | `example:invert_signal` | 反转信号积木 |
| `data/create_biotech/biocomputing/blocks/flow/wait.json` | `create_biotech:flow/wait` | 等待积木 |

三类 ID 各自独立。积木 ID 保留文件的子目录。引用 ID 时写全命名空间，最长 160 个字符。发布后请保持文件路径和模式 ID 稳定。要移动菜单位置，只改 `category`、`section` 或 `order`。

高优先级数据包可以用相同的命名空间和文件路径完整覆盖定义。用 `{"enabled": false}` 屏蔽条目。移除类别或库之前，请一并迁移或屏蔽引用它的积木。所有定义会一起校验，任一错误都会拒绝这批定义，日志会给出对应资源 ID。

## 类别和职业库

终端可在「输出」「变量」「链接」和「信息」之间切换：「输出」预览显示内容并在出错时提供定位按钮；「变量」按类型展示并支持展开列表与映射；「链接」集中展示显示链接器输入内容、无线红石信号终端频率与收发强度、物流网络锁定状态与上次下单结果；「信息」展示运行摘要、合并布局、配额与积木库。

编辑器默认居中，左右留白相等，右侧给 JEI 预留五列物品。左键拖动右下角手柄时，面板围绕屏幕中心对称调整。本次游戏中打开任意计算机都会沿用调整后的大小。右键单击手柄或重启游戏即可恢复默认大小。

默认打开时若空间足够，界面按原始像素显示。面板宽度不足 422 或高度不足 320 个界面像素时，编辑器会等比缩小，保持至少 422×320 的布局空间。要复制或粘贴积木，在画布上使用右键菜单或 Ctrl+C、Ctrl+V。

左侧积木列表一直延伸到底栏上方。终端和物品栏并排显示在右侧程序区下方。物品栏默认展开，点击箭头指向的工具箱按钮即可收起或展开。收起后，终端会占用空出的宽度。可以把物品拖到积木上，也可以在编辑物品输入框时点击物品栏里的物品填入。

[类别示例](../examples/biocomputing/datapack/data/example/biocomputing/categories/engineering.json) 控制菜单展示，和职业库相互独立。宽面板每行排列 4 个类别，窄面板每行排列 2 个。面板高度不足时，可在类别栏用滚轮上下滚动，当前选择保持不变。

| 字段 | 说明 |
| --- | --- |
| `name`、`short_name` | 类别名和窄按钮上的短名。短名默认沿用类别名 |
| `icon` | 物品 ID，客户端找不到图标时显示纸 |
| `color` | `#RRGGBB`，作为积木默认颜色 |
| `order` | 整数，由小到大排列，默认 0。同序时按资源 ID 排列 |
| `literals` | 顶部可拖出的字面量，支持 `number`、`text`、`boolean`、`item`、`item_tag` |
| `sections` | 分组列表。每组有局部 `id`，可选 `name`、`order` 和 `literals`。未分组的积木排在最前面 |

界面文字最长 512 个字符，可写成字符串、`{"text":"工程"}` 或 `{"translate":"example.computer.engineering"}`。翻译键请在客户端资源包的 `assets/<namespace>/lang/` 中提供。只发服务端数据包时可以直接用文字。

[职业库](../examples/biocomputing/datapack/data/example/biocomputing/libraries/engineering.json) 包含 `name`、`order` 和 `providers`。后者是职业 ID 数组，比如 `["minecraft:toolsmith", "example:engineer"]`。同一职业可解锁多个库。未安装村民的普通计算机拥有核心库 `create_biotech:core`，创造计算机拥有全部库。访问库存网络还需 `create_biotech:logistics`，绑定新网络需要玩家持有对应的库存链接，实际下单继续核对网络权限。

## 定义积木

下面的积木用 `15 - 输入` 反转红石强度。它可以在工程和红石两个类别中找到。工程类别决定默认颜色。

```json
{
  "category": "example:engineering",
  "section": "signals",
  "order": 10,
  "also_in": [
    {
      "category": "create_biotech:redstone",
      "order": 1000
    }
  ],
  "library": "example:engineering",
  "name": "反转信号",
  "label": "反转信号 {1}",
  "shape": "reporter",
  "result": "number",
  "operation": "create_biotech:expression",
  "inputs": [
    {
      "id": "strength",
      "type": "number",
      "default": 1
    }
  ],
  "expression": {
    "op": "create_biotech:subtract",
    "args": [
      15,
      {
        "input": "strength"
      }
    ]
  }
}
```

| 字段 | 说明 |
| --- | --- |
| `category`、`section`、`order` | 主类别、可选分组和组内排序 |
| `also_in` | 额外展示位置数组，每项包含 `category` 和可选的 `section`、`order`。同一类别不能重复 |
| `library` | 解锁所需的库，默认核心库 |
| `name`、`label` | 短名称和积木正文。用 `{1}`、`{2}` 等按编号插入槽位，`{mode}` 插入模式选择器。翻译可以重排槽位。模板不完整时以短名称和按编号排列的槽位显示 |
| `color`、`compact` | 覆盖颜色和紧凑排版。未指定颜色时继承主类别 |
| `operation` | 执行操作 ID。内置操作用 `create_biotech:<操作名>`，如 `create_biotech:wait`。程序保存积木 ID，定义将它绑定到操作 ID |
| `shape` | `command` 指令、`reporter` 返回值或 `boolean` 条件。原生操作的分支数、声明位置和可变行由 Java 签名约束 |
| `result` | 返回值外观提示。可选 `any`、`number`、`text`、`boolean`、`item`、`item_tag`、`list`、`map` |
| `inputs` | 有序输入槽。输入编号从 1 开始。保存的参数按顺序对应，发布后避免对调同类型槽位 |
| `parameters` | 固定的操作参数。计时操作使用 `unit`，取 `ticks` 或 `seconds`。Java 扩展接收字符串形式的参数 |
| `modes` | 可选的模式数组。第一项是新积木的初始模式 |
| `expression` | `create_biotech:expression` 使用的表达式树 |

### 输入槽与模式

输入示例为 `{"id":"duration","type":"number","default":20}`。省略 `default` 会留空，频道引用、集合等有专用的编辑器行为。默认值只作用于新积木。局部 ID 使用 1 至 48 位小写字母、数字、点、下划线或连字符。未提供输入 ID 时自动使用 `arg1`、`arg2` 等。

- `type` 控制字面量类型，支持 `number`、`text`、`boolean`、`item`、`item_tag`。频道专用 `channel_name`，库存链接专用 `stock_link`。
- `socket` 控制引用选择、固定名称、集合和链接采样等行为。省略时采用操作签名。普通 `value` 槽可用 `hint` 设置期望外形，解释器仍沿用原有类型转换。
- 红石频道使用 `redstone_channel`，库存网络使用 `stock_network`。二者不会随菜单分类变化。禁止以 JSON 默认值预填采样链接。
- 模式用局部 `id` 标识，用 `caption` 显示名称。每个模式可覆盖 `operation`、`expression` 和部分 `parameters`。切换时保留输入和分支，各模式必须具备兼容的签名。

可以对照 [等待](../src/main/resources/data/create_biotech/biocomputing/blocks/flow/wait.json)、[比较](../src/main/resources/data/create_biotech/biocomputing/blocks/operators/equals.json)、[红石脉冲](../examples/biocomputing/datapack/data/example/biocomputing/blocks/one_second_pulse.json) 和 [批量下单](../src/main/resources/data/create_biotech/biocomputing/blocks/logistics/order_batch.json) 查看实际写法。

### 组合表达式

节点可以是数字、字符串、布尔值、`{"input":"strength"}` 或 `{"op":"create_biotech:subtract","args":[15,{"input":"strength"}]}`。输入按 ID 引用。同一输入在一次表达式计算中最多求值一次，因此多次引用随机数输入也会使用同一个值。`and`、`or` 支持短路。布尔形状会按解释器规则把最终值转成条件。

表达式在重载时编译，每棵树最多 64 个节点、10 层。每次调用操作都计入运行时的求值预算。表达式只能调用下表中的原生操作，ID 前缀均为 `create_biotech:`。禁止调用指令、其他积木 ID、表达式自身和 Java 回调。需要读取库存或频道时，可以把相应的返回值积木插入表达式的输入槽。

| 类型 | 操作 |
| --- | --- |
| 算术 | `add`、`subtract`、`multiply`、`divide`、`mod`、`round`、`floor`、`ceil`、`abs`、`min`、`max`、`clamp`、`map_range`、`lerp` |
| 常数、幂与对数 | `pi`、`e`（两者都用 `"args": []`）、`power`、`sqrt`、`exp`、`ln`、`log10`、`log2`、`log` |
| 三角函数与角度 | `sin`、`cos`、`tan`、`asin`、`acos`、`atan`、`atan2`、`to_radians`、`to_degrees`、`lerp_angle` |
| 逻辑 | `equals`、`not_equals`、`less`、`less_equal`、`greater`、`greater_equal`、`and`、`or`、`not`、`xor` |
| 文本与转换 | `join`、`format_number`、`progress_bar`、`length`、`text_equals`、`contains`、`substring`、`replace_text`、`parse_number`、`to_number`、`to_text`、`to_boolean` |

## KubeJS

在 `kubejs/server_scripts/` 注册 `BiocomputerEvents.definitions(event => { … })`。用 `event.category(id, json)`、`event.library(id, json)` 和 `event.block(id, json)` 写入上述三类资源。每个 ID 包含命名空间，省略目录前缀和 `.json`。同一次生成不能重复写入相同资源。脚本生成的定义与数据包共用校验、排序和同步机制。完整示例见 [校准库脚本](../examples/biocomputing/kubejs/server_scripts/biocomputing.js)。

## Java 附属模组

在首次加载服务端数据之前调用 [ComputerOperations](../src/main/java/com/nobodiiiii/createbiotech/api/biocomputing/ComputerOperations.java)，推荐在附属模组的 common setup 中注册。操作 ID 使用自己的命名空间。以下示例返回当前计算机所在高度。

```java
import java.util.List;
import com.nobodiiiii.createbiotech.api.biocomputing.ComputerOperations;
import net.minecraft.resources.ResourceLocation;

// 放入附属模组的初始化方法
ComputerOperations.registerReporter(
    ResourceLocation.fromNamespaceAndPath("my_addon", "height"),
    List.of(),
    ComputerOperations.Type.NUMBER,
    context -> ComputerOperations.Value.number(context.position().getY())
);
```

然后在 `data/my_addon/biocomputing/blocks/height.json` 提供对应积木。

```json
{
  "category": "create_biotech:data",
  "name": "计算机高度",
  "label": "计算机高度",
  "shape": "reporter",
  "operation": "my_addon:height"
}
```

- `registerReporter(id, inputs, result, handler)` 注册返回值操作，布尔结果使用 `boolean` 形状。`registerCommand(id, inputs, handler)` 注册无返回值指令，形状为 `command`。
- `inputs` 是 `List<ComputerOperations.Type>`，支持 `NUMBER`、`TEXT`、`BOOLEAN`、`ITEM` 和 `ITEM_TAG`。JSON 中的输入数量、顺序和类型需要与签名一致。回调返回的 `Value` 也需要匹配声明的结果类型。
- 回调在服务端线程执行。上下文包含 `level()`、`position()`、可能为空的 `operator()`、`inputs()` 和 `parameters()`。附属模组负责检查自身世界操作的权限，并控制单次调用的耗时。客户端只接收展示所需的定义，无须注册同一个 Java 回调。
- 重新加载数据可以替换绑定、参数和显示信息。增删 Java 回调需要重新启动游戏或服务端。

## 重载与存档

- 登录和 `/reload` 时，服务端向客户端同步完整定义。编辑器会保留草稿和撤销记录，重新解析积木并刷新菜单。提交时同时检查程序版本和定义版本。
- 仅颜色、类别、排序、预填值或标题变化时，运行中的程序继续执行。若执行操作、参数、表达式或所需权限不再兼容，计算机会停机，避免自动重放有副作用的指令。检查后手动运行即可。
- 存档、蓝图、机械动力剪贴板和 JSON 导入只支持**格式 7**。可执行脚本的顶层只能放声明积木，启动步骤要接在启动头下。版本不符或把普通步骤直接放在顶层的程序，读档时按空程序处理，导入或粘贴时会被拒绝。
- 程序按积木 ID、模式 ID、形状、声明标志、输入和分支保存。缺失或结构不兼容的定义显示为红色占位块，原参数、子块、位置和散放积木保留。允许保存占位块，含占位块的可执行脚本不能运行。相同 ID 和兼容模式重新加载后会重新解析。
- 新旧联网协议不兼容，服务端和客户端应一起更新。当前上限为 128 个类别、256 个库、2048 个积木定义，每个定义最多 32 个模式、16 个基础输入槽。同步定义序列化后最多 262144 个字符。默认普通机提供 128 块步骤积木，创造机提供 8192 块。工作区安全上限为 8192 块步骤积木、65537 个总节点与 32 层嵌套。启动头不占嵌套层数。
