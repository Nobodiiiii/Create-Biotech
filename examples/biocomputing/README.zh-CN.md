# 能工智人扩展示例

[航空学单主桨定高飞控](flight-control/README.zh-CN.md)提供创造整机和生存升力模块两份机械动力蓝图、硬件图及可粘贴的积木程序。只需内置积木，无需安装下方扩展。

两组示例可独立使用，也能一起加载。每次添加或移除后执行 `/reload`。

- 将 `datapack/` 整个目录放入世界的 `datapacks/` 目录，可将文件夹改名为 `biocomputing_engineering`。工具匠和武器匠解锁工程库。把“反转信号”插进“追加显示”，输入 1 时显示 14。脉冲积木默认输出强度 15，持续 20 游戏刻，运行前先选择红石频道。
- 安装 KubeJS 后，将 [biocomputing.js](kubejs/server_scripts/biocomputing.js) 放入实例的 `kubejs/server_scripts/`。制图师解锁校准库。输入 50% 时，“四舍五入”模式返回 8，“向下取整”模式返回 7。
- 创造能工智人（`create_biotech:creative_biocomputer`）解锁全部库。每行显示 4 个类别，内置类别与这两组示例合计 10 个，共排 3 行。高度不足时可在类别栏上下滚动。
- 移除示例后，已放置的自定义积木会显示原 ID 和缺失提示。重新装回相同定义即可恢复。

[数据包、Java 与 KubeJS 接口](../../docs/biocomputing.zh-CN.md)
