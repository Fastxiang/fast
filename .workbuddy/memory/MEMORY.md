# fast 模组 · 长期约定

## 构建 / 部署
- 实例 `D:/Minecraft/异界随行诗/.minecraft/versions/otherworld_traveling_poems`（另有 `异界随行诗服务端`）；前置
  `fast_irons_spellbooks_addition-*`、`libs/ApricityUI-*`；软依赖走反射桥。构建 `bash tools/build.sh`（前台/清锁/日志
  `build/tmp/build.log`），成功 → `cp build/libs/fast-1.20.1-forge-0.0.1.jar <实例>/mods/` + md5 双端核对；换 jar 必须退游戏。
- `mixin.env.remapRefMap=false`：@Inject/@Redirect 的 target 写 SRG，或整个 @Mixin `remap=false`；mixin 模组类前先 `javap`。

## 副本 / 竞技场 / 难度
`dungeon`（Manager/Instance/Keys/Spawner/Rewards/Hooks/Command/api.FastDungeon）、`difficulty`、`arena`。
- 注册：`startup_scripts/Instance/config.js` 双写 `global.dungeonData` + `$FastDungeon.registerJson`；竞技场 `arena.js`。
- 副本禁物品 `FastDungeon.isInDungeon(player)`；返回点绝不默认主世界（`ArenaLastEntry`/`run.origin*`）。
- KubeJS `entity.persistentData` ≠ Java `getPersistentData()`，副本数据只走 `api/DungeonMobData`。
- 3 条命 + `FAILING` + 1200 tick；空手潜行右键跳过等待；`PENDING_RETURN` 走 PlayerRespawnEvent。
- 竞技场 `fast:boss_arena`：虚空超平坦、`fixed_time 6000`、槽距 512、`FLOOR_Y=64`；`hasLiveArenaMobs` 判存活。
- 场地：`ArenaMaps` 按章节挑图（fast16/19 → 日轮庭/潮痕晶窟；fast37~46 → 潮线公园/花见溪/烬环裂谷；fast47 → 折誓之庭专属）。
  `ArenaMap.seed` 取各图 level.dat 种子，用于挑图 + 朝向；`ArenaStructures` 居中放置、铺石头底、外围 75 格屏障墙 + 封顶；
  战斗中心/出生点实地扫描；`ArenaRun` 存 spawn/radius；`DungeonSpawner` 在竞技场按地面刷怪。
- 难度写 ForgeData `MobLevel`，追踪不能用 `instanceof Monster`（Boss 是 PathfinderMob）；属性
  `fast:defense|magic_attack|str|agi|int|vit`，hp=20+6*(lv-1)、atk=35+(lv-1)。
- 金币 `DungeonEconomy` + `fast:dungeon_loot_bonus`（0~100）：基础 40/2/200/8/600 吃加成，首通 200/50、1000/150、3000 不吃；
  `rolls=p×M` 整数必掉、小数按概率补 1；钥匙售价 5/100、25/500、1500。

## 灾变 boss
破坏方块全走 `Level#destroyBlock(pos,false,this)`（m_46953_）并先判 mob griefing；Ignis/Netherite/Harbinger/Remnant 的注入点；
真飞行只有 Harbinger；灾变 mixin 在 `fast.cataclysm.mixins.json`（required=false）。

## 渲染 / 刷怪
- Jade 全在 Java `compat/jade/`。`HumanoidModel.renderToBuffer` 只画 head+body parts，玩家第二层网格改挂 body/arm/leg（`PhantomHeroLayers`）。
- 刷怪顺序：`DifficultyHooks`(HIGHEST) 上等级 → `DungeonSpawner` 写数据 → JS `entity/spawn.js`(HIGH) → `Rpg` → 回满血。

## KubeJS / 商店 / 晴雪UI
- 顶层 const/let 重名 = redeclaration，整文件不加载；Java 类引用加 `$` 或统一 var；写前 Grep 查重。
- 商店：`ShopManager` → `ServerShopService.syncShopToClient` → `ClientShopCache` → AUI `FastShopUI`；交易 `FastShop.buyItem/sellItem`，
  钱是 `IMoney`（`MoneyData` + `PacketSyncMoney`）。分类顺序 `setCategoryOrder`；拖拽按 UUID 存 `config/fast/shop_order/<uuid>.txt`。
- 农家菜收购 = 原料+工序 ×2（生畜肉 10、熟 13、鱼/奶/蜜 2、作物 1；锅 +2/100t，切板/熔炉/烟熏 +2）；渔业 ×4。
- 晴雪UI：实例 `apricity/fast/shop.*` 盖掉 jar 同名资源，两处都改；`autoReload` 全 false；`mode=gui`（640x331）；
  `aui-mouse-events` 必须 none；改前读 `UI-CONVENTIONS.md`。
- z 分层：物品 z=402.25 > tooltip 400 时深度判负；正解是画完页面 → `graphics.flush()` → `depthMask(true)` →
  `clear(GL_DEPTH_BUFFER_BIT)` 再画 tooltip。未绑定快捷键 = -1，`handleFrameworkShortcut` 会误开开发者工具，
  `AuiDevToolsGuard` 在 KeyPressed.Pre HIGHEST 取消 keyCode<0。

## 女仆
`com.main.fast.maid`：api.FastMaid / MaidSkillRegistry / MaidCombatPlanner / brain.MaidCombatBehavior / task.* / event.*。
- 战斗 UID `fast:physical|magic|bow|shield|support`（`physical2` 兼容壳）；Java 读不到 KubeJS global，数据由 JS 单向推。
- 基础攻击 `magic_common.js#getBasicAttackSpell`；连段读 `getRecastCount()`，结束必须 `removeRecast`。`ENTITY_REACH=2`，
  统一 `FastAttributeUtil.getAttackRange()`；吟唱推进在 `PathfinderMobMixin#customServerAiStep`，`pumpCast` 看门狗 4/120 tick。

### 厨师（fast:cook）
`maid/cook`：CookTask / CookBehavior / CookRecipe / CookeryBridge / CookTaskMenu + CookTaskScreen。
- 菜谱格读 `EntityMaid#getTaskInv` **第 0 格**；槽位下标运行时取 `slots.size()`（写死 27 会读到玩家快捷栏）。
- 菜谱读 NBT `RecipeRecord/{input,output,type}`，只认 `kaleidoscope_cookery:pot`；载具/时间/翻炒回查 `PotRecipe`/`FlexPotRecipe`
  的 `carrier()/time()/stirFryCount()`（反射），查不到按 空手+200t+3 兜底。
- 流程：6 格内烧着火的炒锅 → 2.6 格内 → 倒油 → 投料 → 翻炒 → COOKING 每 10 tick 翻一次 → FINISHED/BURNT 出锅。
- 用油优先 `#kaleidoscope_cookery:oil`，其次 `fast:oil_jar`（`KaleidoscopeOilJarMixin` 换真油脂、扣耐久）；碗要自带；
  锅铲不强制，没有就走 `CookeryBridge#virtualShovel()`（IPot 层只认标签）。
- **主手必须先腾空**：`withFreeHand` 暂存 → 执行 → 产出收进 `getAvailableBackpackInv` → 还手持物；投料/倒油先 `extractItem` 1 份。
  缺料走气泡 160 tick 节流，key `chat_bubble.fast.cook.*`。打架时让位；`enableLookAndRandomWalk=false`；行为只在 WORK 生效。

## 梦世界
`cc.sighs.dreamworld` 同维度第二层（DreamPatches），进出 `DreamManager#enterDream/#wakeUp`。封印 = `api.FastDreamWorld` + `mixin/dreamworld/`
三个 mixin + `DreamWorldGuard`；客户端取消 `RightClickItem` 的 mixin 必须放 `fast.mixins.json` client 段；唯一通道 KubeJS
`fast:dream_world_item`；死亡重生走 `onRespawn`/`setDreaming(false)`，不经过 wakeUp。

## 当铺街（fast:pawnshop）
`pawnshop`：Layout/Structure/Manager/SavedData/Generator/Protection/Travel/PlayerState/MaidState/Command/network/client。
- 维度 `data/fast/dimension/pawnshop.json`（flat/the_void/y=2）；街区 X 长 71、街心 z=25、每街区 6 槽位；5 种店 nbt 在
  `data/fast/structures/pawnshop/`；`globalSlot = 街区*6 + 槽位`，首进店 `assignSlot`。
- 进当铺隔离物品栏 + 末影箱（`PawnshopPlayerState`），魂符跨维度共享；女仆四容器+背包单独快照。
- 保护只拦改世界：BreakSpeed=0 + BreakEvent、桶/点火/骨粉、流体、爆炸只清槽外、mob griefing DENY；OP 绕过。
- 结构自带 4 barrel + 3 chest + 1 lectern；现代店朝向相反，`placeShop` 按槽位转 180°。讲台旁自动摆展示柜（`placeRack`），
  **只在贴图时摆，没有老存档补丁，别再自作主张加回来**。
- 选店界面左边是 LDLib 预览（`TrackedDummyWorld` + `FBOWorldSceneRenderer`）：必须 `addRenderedBlocks(...)` 和
  `setParticleManager(new ParticleManager())`；`setCameraLookAt` 的 fov 是度，朝 +z yaw=+42°、朝 -z -42°。
  1.20.1 `NbtIo` 无 InputStream 版 readCompressed，自己 GZIP + `read(DataInput)`。

## 当铺交易 / NPC
- **总览文档**：项目根 `当铺系统_核心设计与逻辑.md`（给外部 AI 看的纯文字全量说明，改当铺前先对一遍）。
- **价格清单**：`当铺价格_代码与硬编码值.md`（价格代码表 + 全部硬编码值 + data.json 462 条全量）。
  武器价实际 `攻击力 × 4.0`（`WeaponPricing`，`PawnshopPrices` 注释写 ×1 是错的）；`snapshot()` 不含 8 条
  `fixedPrices`，客户端渔具类 tooltip 为 0；`/pawnshop reloadprices` 未注册，改价只能重启。
- 客流唯一口径 `customersLeft = max(0, dailyLimit - customersToday) + max(0, extras.length - extraBuyersToday)`，
  `dailyLimit = base × 队伍倍率`，`base = max(0, min(6, 4+(营业日-1)/14) + saisenCustomerBonus - customerPenalty)`。
- 名单 `PawnshopRoster` 存 `Account.roster`(int[]) + `rosterDay`，当天首读生成、`endDay` 清空；顺序 = 厨师牌卖家在前。
- 厨师牌：展示柜每块每天 75% **占 1 个普通名额**换成「畜牧业老板/农夫」，不是额外名额；中途改柜次日生效。
- 买家预算按展厅累计价值分档 T1 1~144→150~225、T2 145~349→300~375、T3 350+→525~675（×1.5），**不乘队伍倍率**。
- 品类 `PawnshopCategories`：`食物` = `ItemStack#isEdible`；`食物原料` = 做菜原料；`材料` = 生物/建材等非食物；`矿物` 是材料细分，
  材料商人只卖「材料 − 矿物」；原矿走 `isRawOre`（`forge:raw_materials`）强制补「材料+矿物」；树叶/冰/碗不算材料。
  细分 肉/水产/蛋奶/蔬菜/谷物/水果/菌类/调料/昆虫；`isIngredient` 只认食物原料白名单。
- 炒锅食谱界面（`CookingRecipeMenu`）目录打开时按背包算一次；换菜谱后 `broadcastChanges` 比快照触发服务端重扫 +
  `PacketCookingRefresh` 整表推客户端（**不能客户端自己算**）。
- 特殊 NPC：`pawnshop/npc`（SpecialNpc/Option/Registry/Session），复用 `PawnshopGuest` 白板壳（`specialId`），`openTrade()` 可复用交易界面；
  新 NPC = 写实现 + `registry.bootstrap()` 注册。`waiting()` 必须排除 `isSpecialNpc()`。
- 收租日队列末尾固定「收购商 → 房东」：`acquirer=8`（品类任意、价格 0.85）、`landlord=9`；`landlordDay < businessDay` 不许打烊。
  `any="任意"` 只进 `synced()` 不进 `tradeable()`。
- 动态价格 `pawnshop/pricing`：`PriceContext + PriceSide + PriceRule(乘算) + PawnshopPricing`；交易菜单、批发价、上架合计全走它，
  基础价仍只来自 `PawnshopPrices`。API `FastPawnshop.registerPriceRule(id, 倍率, 品类, "buy"/"sell")`。
- 房租不直接扣：`endDay` 跨周 `rentDue += rentAmount`、`rentAmount×1.05`，`LandlordNpc.summon` 站门口；选项 付租/宽限（1 次）/拒付
  （`debt`+声望 -2）。原版房契、房貸、驱逐没做。
- 唯一数据文件 `data/fast/pawnshop/data.json`。`isDish` 覆盖森罗 10 种 + farmersdelight cooking/cutting + fruitsdelight jelly +
  create filling/mixing/compacting + 原版炉灶。
- 价表 **474 条**（2026-12-14 重定价，旧表是 ×2 版）：成品 = round(原料净价 ÷ 产量 × **1.25**)，不低于最贵单原料、
  普通食品封顶 100；**12（食物原料 8）只是建议下限**，只在 ≤2.5× 净成本时生效，否则按 2.5× 并标 LOW。
  `anchorItems` 字段（236 条）标出人工锚点，脚本据此跳过重算，Java 不读；`tools/pawnshop_pricechart.py`
  幂等可重跑（`--write`）；切片 = floor(整盘÷份数)、**必须无条件覆盖**；碗/瓶算成本、桶按返还扣净值；
  切割子件 ≤ 父价÷产量、1:1 双向同价、块↔锭按比例（线2/羊毛8、稻米3/稻穗9、腐肉5/皮革5）。
- API `api.FastPawnshop`：categoriesOf/isMeat/isPlantIngredient/isIngredient/ingredients/goods/registerIngredient/registerTag/reload。
- 交易货架：买家 45 格/5 页，卖家 9 格/1 页（面板 212 vs 198）；**1.20.1 `Slot#x/y` 是 final**，换页只能按同一容器同一格号
  重建 Slot 塞回 `menu.slots`（`slot.index` 自己补）；格数靠开界面包 `writeVarInt(kind)` 带给客户端。

## 营生 / 界面
`trade.PawnshopProfessions` + `client.PawnshopProfessionScreen`（480×250 深色面板 + 薄荷标题条 + 右下斜切角）。
- `Profession(id,name,tag,tagColor,icon,story,startingWallet,perks)`：`perks` 是开局携带清单，和 `grant()` **必须一致**。
- **营生只能选一次**：`choose()` 看 `account.profession`/`professionGift`，不扣牌；客户端先查再提示 `already`。
- `Account.wallet` 开账户是 0，选定时才写 `startingWallet`。底部 hint 是「请支持《深空当铺》」，别再改。
- `Font#split` 返回 `FormattedCharSequence`；`GuiGraphics` 没有 `FormattedText` 的 drawString 重载。
- 厨师礼包：5 食材包 + 炒锅食谱 + 炒锅 + 营火 + 打火石 + 油脂罐（40 次）+ 锅铲 + 64 碗 + 厨师牌；汤锅不发。

## 模型
MC 1.20.1 模型 UV 固定 16 = 贴图宽，**无 `texture_size`**；bbmodel 的 UV 是 resolution 空间，必须 ×16/resolution。
工具 `tools/bbmodel_to_block.py`（X/Z +8、UV 换算、只取 cabinet 组）、`bbmodel_to_bedrock.py`。验证只认「反编译确认解析规则 +
导出 UV 取样表 + 进游戏看」，不写光栅化渲染器冒充预览。

## 已删除
深蓝试炼（肉鸽）整包已删（`com.main.fast.rogue`），别再找。
