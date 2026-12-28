package com.glasstarnight.starwardhearth.gametest;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlock;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.damage.ModDamageTypes;
import com.glasstarnight.starwardhearth.effect.ModEffects;
import com.glasstarnight.starwardhearth.event.DissonanceAfterglowHandler;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarKey;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.glasstarnight.starwardhearth.teleport.StarTeleportHandler;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.gametest.GameTestHolder;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 失谐余温（{@code DissonanceAfterglowHandler} / {@code StarTeleportHandler#applyDissonance}）的 GameTest。
 *
 * <p><b>覆盖内容</b>：</p>
 * <ol>
 *     <li>余温等级读写：无余温 = 0 级，每次失谐升一级且不封顶，时长按配置刷新；</li>
 *     <li>{@code dissonanceAfterglowSeconds = 0} 时不挂余温、不累计等级；</li>
 *     <li>失谐传送整链（走公开的 {@code StarTeleportHandler#attempt}）：首次失谐（等级 0）不扣血、
 *         获得 I 级；再犯按「当前生命 × 基础比例 × 当前等级」扣血并升级；规范传送零代价、
 *         不改变余温等级；创造模式默认不扣血但等级照挂；</li>
 *     <li>拒绝链（总开关关闭 / 跨维度关闭 / 要求站桩但未站 / 目标是脚下星核 / 已忽略 /
 *         星核身份对不上 / 私有且未记录）：全部走公开 {@code attempt}，被拒绝后不移动玩家、
 *         不改变余温等级、不扣血；</li>
 *     <li>到期降级：I 级到期直接移除；II 级到期降为 I 级并刷新时长；III 级到期降为 II 级。</li>
 *     <li>余温期间流星伤害放大：无余温保持原值、I 级 ×1、II 级 ×2，非流星伤害不受影响。</li>
 * </ol>
 *
 * <p><b>到期为什么手动投递 {@code MobEffectEvent.Expired}</b>：1.20.1 的 GameTest 假玩家不保证
 * 被主世界的实体 tick 驱动（{@code placeNewPlayer} 只把它挂进玩家表），等真实 tick 可能永远
 * 等不到事件。这里直接构造该事件投递到 Forge 总线，等价地覆盖「到期 → 降级」这条处理链；
 * 原版自然到期触发该事件本身是 Forge 的契约，不在这里重复验证 → 所有玩家先 {@code removeEffect}
 * 再投递事件（模拟原版先移除实例、再在任务队列补降级）。之后用 {@code runAfterDelay} 给
 * {@code server.tell} 排降级任务留出服务器刻。</p>
 *
 * <p><b>为什么独占 batch</b>：本测试改全局 Config（比例 / 时长 / 旧惩罚开关）并清空当前维度
 * 活跃星引（{@code RegistryScope.suspend}），拆成多条并行会互相覆盖；一条 {@code @GameTest}
 * 顺序跑完并在 finally 里恢复配置、注册表与方块。</p>
 */
@GameTestHolder("starwardhearth")
public final class DissonanceAfterglowGameTest {

    /** 出发星核（9×5×9 空板内；玩家站在其上方，露天）。 */
    private static final BlockPos ORIGIN = new BlockPos(2, 1, 4);

    /** 目标星核（与出发星核相距 4 格，避免被当成自身传送）。 */
    private static final BlockPos TARGET = new BlockPos(6, 1, 4);

    /** 目标星核正上方的遮挡方块（石头：不露天、顶过站人空间）。 */
    private static final BlockPos TARGET_ROOF = new BlockPos(6, 2, 4);

    /** 目标周围地板范围（x 4..8、z 2..6，y=1），给被遮挡的星核提供安全落点。 */
    private static final int FLOOR_MIN_X = 4;
    private static final int FLOOR_MAX_X = 8;
    private static final int FLOOR_MIN_Z = 2;
    private static final int FLOOR_MAX_Z = 6;

    /** 余温持续时间与基础扣血比例（测试用固定值）。 */
    private static final int AFTERGLOW_SECONDS = 300;
    private static final double HEALTH_COST_PERCENT = 10.0D;

    /** 血量断言的浮点容差（避免 float 运算误差）。 */
    private static final float HEALTH_TOLERANCE = 0.01F;

    /** 工具类。 */
    private DissonanceAfterglowGameTest() {
    }

    /**
     * 顺序验证余温等级、扣血倍率、创造豁免、规范传送零代价与到期降级。
     *
     * @param helper GameTest 脚手架
     */
    @GameTest(template = "empty", batch = "dissonanceAfterglow")
    public static void afterglowLevelsPenaltyAndExpiry(GameTestHelper helper) {
        ServerLevel level = (ServerLevel) helper.getLevel();
        StarRegistryData registry = StarRegistryData.get(level);
        GameTestIsolation.ConfigSnapshot config = GameTestIsolation.ConfigSnapshot.capture();
        GameTestIsolation.RegistryScope registryScope = GameTestIsolation.RegistryScope.suspend(level);
        BlockPos originAbs = helper.absolutePos(ORIGIN);
        BlockPos targetAbs = helper.absolutePos(TARGET);
        List<ServerPlayer> players = new ArrayList<>();
        Map<BlockPos, BlockState> clearedColumns = new LinkedHashMap<>();

        try {
            // 固定测试前提：失谐开启、余温 300 秒、基础比例 10%、旧惩罚关掉、创造不豁免
            Config.setStargazingEnabled(true);
            Config.setTeleportDissonanceEnabled(true);
            Config.setTeleportDissonanceAfterglowSeconds(AFTERGLOW_SECONDS);
            Config.setTeleportHealthCostPercent(HEALTH_COST_PERCENT);
            Config.setTeleportGravityDisorderSeconds(0);
            Config.setTeleportWeaknessSeconds(0);
            Config.setTeleportCostInCreative(false);
            Config.setTeleportRequireStandingOnCore(true);

            // ---------- 1) 等级读写：每次 +1、不封顶、时长刷新到配置 ----------
            ServerPlayer levelPlayer = joinMockServerPlayer(level);
            players.add(levelPlayer);
            standOn(levelPlayer, originAbs);
            helper.assertTrue(DissonanceAfterglowHandler.levelOf(levelPlayer) == 0,
                    "没有余温时等级应为 0");
            for (int i = 0; i < 5; i++) {
                int before = DissonanceAfterglowHandler.levelOf(levelPlayer);
                DissonanceAfterglowHandler.raise(levelPlayer, before);
                helper.assertTrue(DissonanceAfterglowHandler.levelOf(levelPlayer) == before + 1,
                        "每次 raise 应让余温等级 +1（第 " + (i + 1) + " 次）");
            }
            helper.assertTrue(DissonanceAfterglowHandler.levelOf(levelPlayer) == 5,
                    "余温等级不封顶，连续五次 raise 应到 5 级");
            MobEffectInstance high = levelPlayer.getEffect(ModEffects.DISSONANCE_AFTERGLOW.get());
            helper.assertTrue(high != null && high.getDuration() > 5900,
                    "余温持续时间应刷新到配置的 300 秒（6000 刻）");

            // ---------- 2) 0 秒配置：不挂余温、不累计等级 ----------
            Config.setTeleportDissonanceAfterglowSeconds(0);
            ServerPlayer zeroPlayer = joinMockServerPlayer(level);
            players.add(zeroPlayer);
            standOn(zeroPlayer, originAbs);
            DissonanceAfterglowHandler.raise(zeroPlayer, 0);
            helper.assertTrue(!zeroPlayer.hasEffect(ModEffects.DISSONANCE_AFTERGLOW.get()),
                    "余温时长配置为 0 时不应获得余温");
            Config.setTeleportDissonanceAfterglowSeconds(AFTERGLOW_SECONDS);

            // ---------- 3) 场地：目标周围地板 + 两台已激活星核 + 目标头顶遮挡 ----------
            for (int x = FLOOR_MIN_X; x <= FLOOR_MAX_X; x++) {
                for (int z = FLOOR_MIN_Z; z <= FLOOR_MAX_Z; z++) {
                    helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
                }
            }
            helper.setBlock(ORIGIN, ModBlocks.STAR_CORE.get().defaultBlockState()
                    .setValue(StarCoreBlock.ACTIVATED, true));
            helper.setBlock(TARGET, ModBlocks.STAR_CORE.get().defaultBlockState()
                    .setValue(StarCoreBlock.ACTIVATED, true));
            helper.setBlock(TARGET_ROOF, Blocks.STONE);
            StarCoreBlockEntity originCore = (StarCoreBlockEntity) helper.getBlockEntity(ORIGIN);
            StarCoreBlockEntity targetCore = (StarCoreBlockEntity) helper.getBlockEntity(TARGET);
            helper.assertTrue(originCore != null && targetCore != null,
                    "两台星核都应当带方块实体");
            // GameTest 世界把测试模板放在地下，星核上方几十格处有深板岩地形；
            // 先清空出发星核上方整列，让出发端按「露天」参与判定（原状态留到清理时还原）
            clearColumn(level, originAbs, clearedColumns);
            originCore.setActivated(true);
            targetCore.setActivated(true);
            UUID originId = originCore.getOrCreateStarId();
            UUID targetId = targetCore.getOrCreateStarId();
            // 登记为公有：确保 attempt 的可见性校验通过；出发星核用于风味 toll 查询（为空）
            registry.add(level, new StarEntry(originId, originAbs, "gametest", "gametest", "", 1, true));
            registry.add(level, new StarEntry(targetId, targetAbs, "gametest", "gametest", "", 1, true));
            StarKey targetKey = new StarKey(targetId, level.dimension().location(), targetAbs);

            // ---------- 4) 失谐传送：首次不扣血、获得 I 级；再犯按等级扣血并升级 ----------
            ServerPlayer player = joinMockServerPlayer(level);
            players.add(player);
            helper.assertTrue(!player.isCreative() && !player.isSpectator(),
                    "前置：普通测试玩家应为生存模式");
            standOn(player, originAbs);
            StarTeleportHandler.attempt(player, targetKey);
            assertHealth(helper, player, 20.0F, "首次失谐（当前等级 0）不应扣血");
            helper.assertTrue(DissonanceAfterglowHandler.levelOf(player) == 1,
                    "首次失谐应获得 I 级余温");

            // 第二次：当前 I 级（等级 1）→ 20 × 10% × 1 = 2 点，升到 II 级
            standOn(player, originAbs);
            StarTeleportHandler.attempt(player, targetKey);
            assertHealth(helper, player, 18.0F, "I 级余温下再次失谐应扣 20×10%×1=2 点生命");
            helper.assertTrue(DissonanceAfterglowHandler.levelOf(player) == 2,
                    "第二次失谐应升到 II 级余温");

            // 第三次：当前 II 级（等级 2）→ 18 × 10% × 2 = 3.6 点，升到 III 级
            standOn(player, originAbs);
            StarTeleportHandler.attempt(player, targetKey);
            assertHealth(helper, player, 14.4F, "II 级余温下再次失谐应扣 18×10%×2=3.6 点生命");
            helper.assertTrue(DissonanceAfterglowHandler.levelOf(player) == 3,
                    "第三次失谐应升到 III 级余温");

            // ---------- 5) 规范传送：不扣血、不升级、不清余温 ----------
            helper.setBlock(TARGET_ROOF, Blocks.AIR);
            // 目标头顶的目标石块清掉后，再把目标上方整列地形清空，让目标也变成露天
            clearColumn(level, targetAbs, clearedColumns);
            standOn(player, originAbs);
            StarTeleportHandler.attempt(player, targetKey);
            assertHealth(helper, player, 14.4F, "规范传送不应扣血");
            helper.assertTrue(DissonanceAfterglowHandler.levelOf(player) == 3,
                    "规范传送不应改变余温等级");

            // ---------- 6) 创造豁免：不扣血，但等级照挂 ----------
            helper.setBlock(TARGET_ROOF, Blocks.STONE);
            ServerPlayer creative = joinMockServerPlayer(level);
            players.add(creative);
            standOn(creative, originAbs);
            creative.setGameMode(GameType.CREATIVE);
            DissonanceAfterglowHandler.raise(creative, 0);
            helper.assertTrue(DissonanceAfterglowHandler.levelOf(creative) == 1,
                    "前置：创造玩家应有 I 级余温");
            standOn(creative, originAbs);
            StarTeleportHandler.attempt(creative, targetKey);
            assertHealth(helper, creative, 20.0F, "创造模式默认豁免失谐扣血");
            helper.assertTrue(DissonanceAfterglowHandler.levelOf(creative) == 2,
                    "创造模式不扣血但余温等级仍应提升");

            // ---------- 7) 拒绝链：每一种拒绝都不移动玩家、不改余温等级与生命 ----------
            // 回到出发星核；此时 player 带着 III 级余温，生命值在上一段结束后是 14.4
            standOn(player, originAbs);
            float healthBefore = player.getHealth();
            int levelBefore = DissonanceAfterglowHandler.levelOf(player);
            BlockPos posBefore = player.blockPosition();
            UUID playerId = player.getGameProfile().getId();
            ResourceLocation originDim = level.dimension().location();

            // 7a) 总开关关闭：在目标校验之前就被拦下
            Config.setStargazingEnabled(false);
            StarTeleportHandler.attempt(player, targetKey);
            helper.assertTrue(player.blockPosition().equals(posBefore), "关闭观星传送后失败不应移动玩家");
            helper.assertTrue(DissonanceAfterglowHandler.levelOf(player) == levelBefore,
                    "拒绝的传送不应改变余温等级");
            assertHealth(helper, player, healthBefore, "拒绝的传送不应扣血");
            Config.setStargazingEnabled(true);

            // 7b) 跨维度关闭：目标在另一个维度时直接拒绝（不需要那边真的有一台星核）
            Config.setTeleportCrossDimensionEnabled(false);
            StarTeleportHandler.attempt(player, new StarKey(targetId, Level.NETHER.location(), targetAbs));
            helper.assertTrue(player.blockPosition().equals(posBefore), "跨维度被拒绝后不应移动玩家");
            helper.assertTrue(DissonanceAfterglowHandler.levelOf(player) == levelBefore,
                    "跨维度被拒绝不应改变余温等级");
            assertHealth(helper, player, healthBefore, "跨维度被拒绝不应扣血");
            Config.setTeleportCrossDimensionEnabled(true);

            // 7c) 要求站桩但玩家没站在星核上：放到地板格上再试
            BlockPos offCore = helper.absolutePos(new BlockPos(5, 2, 2));
            player.setPos(offCore.getX() + 0.5D, offCore.getY(), offCore.getZ() + 0.5D);
            BlockPos offCorePos = player.blockPosition();
            StarTeleportHandler.attempt(player, targetKey);
            helper.assertTrue(player.blockPosition().equals(offCorePos), "没站在星核上被拒绝后不应移动玩家");
            helper.assertTrue(DissonanceAfterglowHandler.levelOf(player) == levelBefore,
                    "站桩拒绝不应改变余温等级");
            assertHealth(helper, player, healthBefore, "站桩拒绝不应扣血");
            standOn(player, originAbs);
            posBefore = player.blockPosition();

            // 7d) 已忽略的星：客户端长按不动，伪造直连也要被服务端挡下
            helper.assertTrue(registry.setIgnored(playerId, targetId, true),
                    "前置：应能把目标星标成已忽略");
            StarTeleportHandler.attempt(player, targetKey);
            helper.assertTrue(player.blockPosition().equals(posBefore), "已忽略星被拒绝后不应移动玩家");
            helper.assertTrue(DissonanceAfterglowHandler.levelOf(player) == levelBefore,
                    "忽略拒绝不应改变余温等级");
            assertHealth(helper, player, healthBefore, "忽略拒绝不应扣血");
            registry.setIgnored(playerId, targetId, false);

            // 7e) 目标是脚下这台星核：不传送、不结算
            StarTeleportHandler.attempt(player, new StarKey(originId, originDim, originAbs));
            helper.assertTrue(player.blockPosition().equals(posBefore), "自身星核被拒绝后不应移动玩家");
            helper.assertTrue(DissonanceAfterglowHandler.levelOf(player) == levelBefore,
                    "自身星核拒绝不应改变余温等级");
            assertHealth(helper, player, healthBefore, "自身星核拒绝不应扣血");

            // 7f) 身份对不上（注册表里的星核已被拆掉重建的旧身份）：按失联处理
            StarTeleportHandler.attempt(player, new StarKey(UUID.randomUUID(), originDim, targetAbs));
            helper.assertTrue(player.blockPosition().equals(posBefore), "失联星引被拒绝后不应移动玩家");
            helper.assertTrue(DissonanceAfterglowHandler.levelOf(player) == levelBefore,
                    "失联星引拒绝不应改变余温等级");
            assertHealth(helper, player, healthBefore, "失联星引拒绝不应扣血");

            // 7g) 私有且未记录：请求被挡在实物校验之前
            registry.add(level, new StarEntry(targetId, targetAbs, "gametest", "gametest", "", 1, false));
            StarTeleportHandler.attempt(player, targetKey);
            helper.assertTrue(player.blockPosition().equals(posBefore), "未记录私有星被拒绝后不应移动玩家");
            helper.assertTrue(DissonanceAfterglowHandler.levelOf(player) == levelBefore,
                    "未记录私有星拒绝不应改变余温等级");
            assertHealth(helper, player, healthBefore, "未记录私有星拒绝不应扣血");
            registry.add(level, new StarEntry(targetId, targetAbs, "gametest", "gametest", "", 1, true));

            // ---------- 8) 余温期间流星伤害放大：类型不变、按当前等级乘 ----------
            ServerPlayer meteorPlayer = joinMockServerPlayer(level);
            players.add(meteorPlayer);
            standOn(meteorPlayer, originAbs);
            // 没有余温：4 点流星伤害保持原值
            meteorPlayer.setHealth(20.0F);
            meteorPlayer.invulnerableTime = 0;
            meteorPlayer.hurt(ModDamageTypes.meteorStrike(level, null), 4.0F);
            assertHealth(helper, meteorPlayer, 16.0F, "没有失谐余温时流星伤害不应被放大");

            // 流星伤害无视护甲与附魔保护：钻石胸甲 + 保护 IV 下 4 点仍是 4 点
            ItemStack protectedChest = new ItemStack(Items.DIAMOND_CHESTPLATE);
            protectedChest.enchant(Enchantments.ALL_DAMAGE_PROTECTION, 4);
            meteorPlayer.setItemSlot(EquipmentSlot.CHEST, protectedChest);
            meteorPlayer.setHealth(20.0F);
            meteorPlayer.invulnerableTime = 0;
            meteorPlayer.hurt(ModDamageTypes.meteorStrike(level, null), 4.0F);
            assertHealth(helper, meteorPlayer, 16.0F, "流星伤害应无视护甲与附魔保护");
            meteorPlayer.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);

            // bypasses_effects 同时跳过抗性提升等魔法减免：抗性 II 下 4 点仍是 4 点
            meteorPlayer.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 1));
            meteorPlayer.setHealth(20.0F);
            meteorPlayer.invulnerableTime = 0;
            meteorPlayer.hurt(ModDamageTypes.meteorStrike(level, null), 4.0F);
            assertHealth(helper, meteorPlayer, 16.0F, "流星伤害应无视抗性提升");
            meteorPlayer.removeEffect(MobEffects.DAMAGE_RESISTANCE);

            // I 级余温（等级 1）：4 × 1 = 4
            DissonanceAfterglowHandler.raise(meteorPlayer, 0);
            meteorPlayer.setHealth(20.0F);
            meteorPlayer.invulnerableTime = 0;
            meteorPlayer.hurt(ModDamageTypes.meteorStrike(level, null), 4.0F);
            assertHealth(helper, meteorPlayer, 16.0F, "I 级余温（等级 1）的流星伤害应保持原值");

            // II 级余温（等级 2）：4 × 2 = 8
            DissonanceAfterglowHandler.raise(meteorPlayer, 1);
            meteorPlayer.setHealth(20.0F);
            meteorPlayer.invulnerableTime = 0;
            meteorPlayer.hurt(ModDamageTypes.meteorStrike(level, null), 4.0F);
            assertHealth(helper, meteorPlayer, 12.0F, "II 级余温下 4 点流星伤害应放大为 8 点");

            // 其它伤害类型不受影响：同样在 II 级余温下，4 点魔法伤害仍为 4
            meteorPlayer.setHealth(20.0F);
            meteorPlayer.invulnerableTime = 0;
            meteorPlayer.hurt(level.damageSources().magic(), 4.0F);
            assertHealth(helper, meteorPlayer, 16.0F, "非流星伤害不应被失谐余温放大");

            // ---------- 9) 到期降级：手动投递 Expired（模拟原版移除实例后的事件） ----------
            MobEffect afterglow = ModEffects.DISSONANCE_AFTERGLOW.get();
            ServerPlayer expireI = joinMockServerPlayer(level);
            ServerPlayer expireII = joinMockServerPlayer(level);
            ServerPlayer expireIII = joinMockServerPlayer(level);
            players.add(expireI);
            players.add(expireII);
            players.add(expireIII);
            standOn(expireI, originAbs);
            standOn(expireII, originAbs);
            standOn(expireIII, originAbs);
            MobEffectInstance instanceI = new MobEffectInstance(afterglow, 2, 0, false, true, true);
            MobEffectInstance instanceII = new MobEffectInstance(afterglow, 2, 1, false, true, true);
            MobEffectInstance instanceIII = new MobEffectInstance(afterglow, 2, 2, false, true, true);
            expireI.addEffect(instanceI);
            expireII.addEffect(instanceII);
            expireIII.addEffect(instanceIII);
            // 模拟原版到期：先移除实例，再触发 Expired 事件（处理器的延迟任务会补低一级）
            expireI.removeEffect(afterglow);
            expireII.removeEffect(afterglow);
            expireIII.removeEffect(afterglow);
            MinecraftForge.EVENT_BUS.post(new MobEffectEvent.Expired(expireI, instanceI));
            MinecraftForge.EVENT_BUS.post(new MobEffectEvent.Expired(expireII, instanceII));
            MinecraftForge.EVENT_BUS.post(new MobEffectEvent.Expired(expireIII, instanceIII));

            helper.runAfterDelay(3, () -> {
                try {
                    helper.assertTrue(!expireI.hasEffect(afterglow),
                            "I 级余温到期后应直接移除");
                    helper.assertTrue(DissonanceAfterglowHandler.levelOf(expireII) == 1,
                            "II 级余温到期应降为 I 级");
                    helper.assertTrue(DissonanceAfterglowHandler.levelOf(expireIII) == 2,
                            "III 级余温到期应降为 II 级");
                    MobEffectInstance lowered = expireII.getEffect(afterglow);
                    helper.assertTrue(lowered != null && lowered.getDuration() > 5900,
                            "到期降级应重新刷新 300 秒时长");
                } finally {
                    cleanup(helper, level, registry, registryScope, config, players,
                            originAbs, targetAbs, clearedColumns);
                }
                helper.succeed();
            });
        } catch (RuntimeException exception) {
            cleanup(helper, level, registry, registryScope, config, players, originAbs, targetAbs,
                    clearedColumns);
            throw exception;
        }
    }

    /**
     * 让玩家站在星核上方（脚部高度 = 星核顶面），满足 {@code StarCoreBlock#isStandingOn}。
     *
     * @param player  服务端玩家
     * @param coreAbs 星核绝对坐标
     */
    private static void standOn(ServerPlayer player, BlockPos coreAbs) {
        player.setShiftKeyDown(false);
        player.setPos(coreAbs.getX() + 0.5D, coreAbs.getY() + 1.0D, coreAbs.getZ() + 0.5D);
    }

    /**
     * 断言玩家当前生命值。
     *
     * @param helper   脚手架
     * @param player   玩家
     * @param expected 期望生命值
     * @param message  失败说明
     */
    private static void assertHealth(GameTestHelper helper, ServerPlayer player, float expected,
                                     String message) {
        float actual = player.getHealth();
        helper.assertTrue(Math.abs(actual - expected) <= HEALTH_TOLERANCE,
                message + "（期望 " + expected + "，实际 " + actual + "）");
    }

    /**
     * 造一个真正登记进玩家表的假玩家（与 {@code StargazeEntryGameTest} 同一做法）。
     *
     * <p>1.20.1 的 {@code GameTestHelper#makeMockServerPlayerInLevel()} 传入的连接没有
     * Netty channel，Forge 登录补丁会 NPE；这里用 {@code EmbeddedChannel} 接上再走
     * {@code PlayerList#placeNewPlayer}。</p>
     *
     * @param level 目标服务端世界
     * @return 已登记的假玩家
     */
    private static ServerPlayer joinMockServerPlayer(ServerLevel level) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), "agent-afterglow-test");
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        @SuppressWarnings("unused")
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile);
        level.getServer().getPlayerList().placeNewPlayer(connection, player);
        // GameTestServer 的默认游戏模式可能是创造 / 旁观；那会让失谐扣血走 costInCreative
        // 的豁免分支，测试必须显式把普通假玩家设为生存模式（创造豁免另有一段专门测试）
        player.setGameMode(GameType.SURVIVAL);
        // 新登录的 ServerPlayer 带 60 刻出生无敌（spawnInvulnerableTime），测试在同一刻内
        // 连续发起多次传送、等不到它自然归零；不清掉的话失谐扣血会被无敌吞掉
        // 该字段在 1.20.1 是 private，只能反射置零（仅测试用）
        try {
            Field spawnInvulnerableTime = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            spawnInvulnerableTime.setAccessible(true);
            spawnInvulnerableTime.setInt(player, 0);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("无法清除假玩家的出生无敌时间", exception);
        }
        return player;
    }

    /**
     * 清空某台星核正上方直到世界顶部的所有方块，使 {@code TeleportRegularity} 判为露天；
     * 被清掉的方块原状态记进 {@code cleared}，由清理阶段还原。
     *
     * @param level   服务端世界
     * @param coreAbs 星核绝对坐标
     * @param cleared 被清方块 → 原方块状态
     */
    private static void clearColumn(ServerLevel level, BlockPos coreAbs,
                                    Map<BlockPos, BlockState> cleared) {
        for (int y = coreAbs.getY() + 1; y < level.getMaxBuildHeight(); y++) {
            BlockPos pos = new BlockPos(coreAbs.getX(), y, coreAbs.getZ());
            BlockState state = level.getBlockState(pos);
            if (!state.isAir()) {
                cleared.putIfAbsent(pos, state);
                // 只通知客户端、不触发方块更新：清地形时不想引发水 / 沙砾 / 邻居方块的连锁反应
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    /**
     * 清理测试现场：移除玩家、清空方块、注销测试星引、恢复配置与活跃星引索引。
     *
     * @param helper       脚手架
     * @param level        服务端世界
     * @param registry     当前维度星引注册表
     * @param registryScope 星引暂存作用域
     * @param config       配置快照
     * @param players      本次测试创建的全部假玩家
     * @param originAbs    出发星核绝对坐标
     * @param targetAbs    目标星核绝对坐标
     * @param clearedColumns 清空上方时记录的方块原状态（清理时还原）
     */
    private static void cleanup(GameTestHelper helper, ServerLevel level, StarRegistryData registry,
                                GameTestIsolation.RegistryScope registryScope,
                                GameTestIsolation.ConfigSnapshot config, List<ServerPlayer> players,
                                BlockPos originAbs, BlockPos targetAbs,
                                Map<BlockPos, BlockState> clearedColumns) {
        for (ServerPlayer player : players) {
            if (player != null) {
                level.getServer().getPlayerList().remove(player);
            }
        }
        players.clear();
        for (int x = FLOOR_MIN_X; x <= FLOOR_MAX_X; x++) {
            for (int z = FLOOR_MIN_Z; z <= FLOOR_MAX_Z; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.AIR);
            }
        }
        helper.setBlock(ORIGIN, Blocks.AIR);
        helper.setBlock(TARGET, Blocks.AIR);
        helper.setBlock(TARGET_ROOF, Blocks.AIR);
        // 恢复被清空的上方地形（在清测试方块之后，避免把测试方块又还原回去）
        for (Map.Entry<BlockPos, BlockState> entry : clearedColumns.entrySet()) {
            level.setBlock(entry.getKey(), entry.getValue(), Block.UPDATE_CLIENTS);
        }
        clearedColumns.clear();
        registry.remove(level, originAbs);
        registry.remove(level, targetAbs);
        registryScope.restore();
        config.restore();
    }
}
