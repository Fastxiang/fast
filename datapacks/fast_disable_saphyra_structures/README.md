# fast_disable_saphyra_structures

针对 **Saphyra Reborn 1.20.1-forge-1.4.4-beta** 的数据包：把该模组注册的全部四个结构集
（`church_of_the_oath_pus`、`fractured_clock_tower`、`observatory`、`the_three_hallowed_towers`）
的 `structures` 列表覆盖为空数组。

- 数据包格式：`pack_format: 15`（Minecraft 1.20.1 服务端数据包）。
- 生效方式：放到世界存档的 `datapacks/` 下，`/reload` 或重进世界后生效（世界数据包优先于模组内置数据）。
- 效果：这四个结构不再参与自然生成；它们的结构定义、模板池、NBT 文件并没有被改动，
  所以 `/place structure saphyra_reborn:...` 仍可手动放置，已经生成的区块也不会被回滚。
- 想恢复自然生成：删除/禁用这个数据包即可。
