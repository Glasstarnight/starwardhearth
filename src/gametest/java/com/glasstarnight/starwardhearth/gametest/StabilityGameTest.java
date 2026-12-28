package com.glasstarnight.starwardhearth.gametest;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlock;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.domain.Domain;
import com.glasstarnight.starwardhearth.domain.DomainIndex;
import com.glasstarnight.starwardhearth.item.ModItems;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.glasstarnight.starwardhearth.star.StabilityService;
import com.glasstarnight.starwardhearth.star.StabilitySettings;
import com.glasstarnight.starwardhearth.star.StabilityState;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.gametest.GameTestHolder;

import java.util.List;
import java.util.UUID;

/**
 * 星引稳定度的 GameTest：在真实 {@code ServerLevel} / SavedData / 方块实体 / Forge 事件上
 * 验证稳定度的生命周期、材料修复与伤害扣减接线。
 *
 * <p>取整、离线补齐、百分比演变、NBT 编解码与修复材料解析已经在 {@code StabilityCheck}
 * 覆盖；这里只测纯逻辑做不到的部分：方块实体携带状态、注册表镜像与旧存档补登记、
 * 服务端每秒扫描、真实 {@code LivingHurtEvent}，以及客户端预测所需的同步字段。</p>
 *
 * <p><b>为什么每条测试独占 batch</b>：本类会改全局 {@code Config} 并在注册表里增删星引；
 * 两条测试各用不同的 batch（{@code stability} / {@code stabilityServiceTick}），
 * 与其它共享配置 / 注册表的测试串行。每条自行在 finally 或异步收尾里恢复配置与注册表。</p>
 */
@GameTestHolder("starwardhearth")
public final class StabilityGameTest {

    /** 测试星核的相对坐标（模板内）；两层结构共用同一块 9×5×9 空板。 */
    private static final BlockPos CORE = new BlockPos(1, 1, 1);

    /** 模拟客户端方块实体的落点（与主星核分开，避免互相干扰）。 */
    private static final BlockPos CLIENT_CORE = new BlockPos(2, 1, 1);

    /** 与测试配置一致的稳定度常量；写死期望值，避免被作者本地配置影响。 */
    private static final int INITIAL = 10;
    private static final int MAX = 100;
    private static final int MIN = -200;
    private static final int STEP = 10;
    private static final int FIRST_SECONDS = 30;
    private static final int REPEAT_SECONDS = 10;
    private static final long FIRST_TICKS = (long) FIRST_SECONDS * StabilitySettings.TICKS_PER_SECOND;
    private static final long REPEAT_TICKS = (long) REPEAT_SECONDS * StabilitySettings.TICKS_PER_SECOND;
    private static final String REPAIR_MATERIAL = "starwardhearth:star_dust=10";

    /** 服务端稳定度扫描间隔（刻）；与 {@code StabilityService.SCAN_INTERVAL_TICKS} 一致。 */
    private static final long SCAN_TICKS = 20L;

    /** 工具类。 */
    private StabilityGameTest() {
    }

    /**
     * 同步链路：激活 → 同步字段 / 客户端预测表 → 解除冻结 → 伤害事件 → 旧存档补登记修复
     * → 修复 0 边界 / 满值 / 机制关闭。
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty", batch = "stability")
    public static void lifecycleRepairAndEventFlow(GameTestHelper helper) {
        ServerLevel level = (ServerLevel) helper.getLevel();
        BlockPos coreAbs = helper.absolutePos(CORE);
        StarRegistryData registry = StarRegistryData.get(level);
        GameTestIsolation.ConfigSnapshot config = GameTestIsolation.ConfigSnapshot.capture();
        GameTestIsolation.RegistryScope registryScope = GameTestIsolation.RegistryScope.suspend(level);
        try {
            configureStability();
            configureDomain();

            // 1) 激活：初始值、首次排程与方块实体镜像
            StarCoreBlockEntity core = activateCore(helper, CORE, 2);
            long now = gameTime(level);
            UUID id = StarCoreBlock.registerStar(level, coreAbs, core, null);
            core.refreshDisplay();
            helper.assertTrue(registry.contains(level.dimension().location(), coreAbs),
                    "激活后活跃索引应包含该星核");
            StabilityState initial = registry.stability(id);
            helper.assertTrue(initial != null, "激活后注册表应有稳定度镜像");
            helper.assertTrue(initial.value() == INITIAL,
                    "初始稳定值应为 " + INITIAL + "，实际 " + initial.value());
            helper.assertTrue(initial.nextChangeTick() == now + FIRST_TICKS,
                    "首次自然变化应排在 now + " + FIRST_TICKS + "，实际 " + initial.nextChangeTick());
            helper.assertTrue(!initial.closed(), "初始值在上下限之间时不应关闭领域");
            helper.assertTrue(initial.equals(core.stabilityState()),
                    "方块实体应携带与注册表一致的稳定度状态");

            // 2) 同步字段：修复材料表随机下发给客户端预测
            CompoundTag tag = core.getUpdateTag();
            helper.assertTrue(tag.getBoolean("stabilityShown"), "启用机制且已激活时应同步稳定度显示");
            helper.assertTrue(tag.getDouble("stabilityBound") == MAX, "正值时显示分母应为上限");
            ListTag repairRules = tag.getList("stabilityRepairRules", Tag.TAG_STRING);
            helper.assertTrue(repairRules.size() == 1 && REPAIR_MATERIAL.equals(repairRules.getString(0)),
                    "同步包应携带服务端修复材料表，实际 " + repairRules);

            // 用第二台方块实体模拟客户端 load：本地 Config 改成另一张表后，仍必须按同步表判断。
            helper.setBlock(CLIENT_CORE, ModBlocks.STAR_CORE.get());
            StarCoreBlockEntity clientCopy = core(helper, CLIENT_CORE);
            clientCopy.load(tag);
            ItemStack dust = new ItemStack(ModItems.STAR_DUST.get());
            ItemStack stick = new ItemStack(Items.STICK);
            helper.assertTrue(clientCopy.matchesRepairMaterial(dust), "同步表应命中落星尘");
            helper.assertTrue(!clientCopy.matchesRepairMaterial(stick), "同步表不应命中木棍");
            Config.setStabilityRepairMaterials(List.of("minecraft:stick=1"));
            helper.assertTrue(clientCopy.matchesRepairMaterial(dust),
                    "客户端预测应使用同步表，不能改用本地 COMMON 配置");
            helper.assertTrue(!clientCopy.matchesRepairMaterial(stick),
                    "本地表改了木棍也不能影响已同步的修复材料表");
            Config.setStabilityRepairMaterials(List.of(REPAIR_MATERIAL));

            // 3) 解除 / 重新激活：值/关闭锁存保留，停用期间不计时、不补算
            StabilityState stale = new StabilityState(-30.0D, 0L, true);
            setState(registry, id, core, stale);
            helper.assertTrue(registry.remove(level, coreAbs), "解除应移除活跃索引条目");
            helper.assertTrue(!registry.contains(level.dimension().location(), coreAbs),
                    "解除后活跃索引不应残留该星核");
            helper.assertTrue(stale.equals(core.stabilityState()),
                    "解除后方块实体应保留稳定度快照（值/关闭位/旧计时）");
            long reactivateNow = gameTime(level);
            UUID reactivated = StarCoreBlock.registerStar(level, coreAbs, core, null);
            StabilityState resumed = registry.stability(reactivated);
            helper.assertTrue(reactivated.equals(id), "重新激活应沿用同一星星身份");
            helper.assertTrue(resumed != null, "重新激活后注册表应有稳定度状态");
            helper.assertTrue(resumed.value() == -30.0D && resumed.closed(),
                    "解除期间数值与关闭锁存应原样保留");
            helper.assertTrue(resumed.nextChangeTick() == reactivateNow + FIRST_TICKS,
                    "重新激活应从当前时刻重排计时，不能补算停用期间；实际 " + resumed.nextChangeTick());
            helper.assertTrue(core.stabilityState().equals(resumed),
                    "重新激活后方块实体镜像应与注册表一致");

            // 4) 伤害事件：领域内玩家受伤 / 攻击敌对生物各扣一次；领域外不扣
            setState(registry, id, core, new StabilityState(50.0D, gameTime(level) + FIRST_TICKS, false));
            FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "stability-gametest"));
            player.getAbilities().instabuild = false;
            player.setShiftKeyDown(false);
            player.setPos(coreAbs.getX() + 0.5D, coreAbs.getY(), coreAbs.getZ() + 0.5D);
            List<Domain> covering = DomainIndex.domainsAt(level, player.blockPosition());
            helper.assertTrue(covering.stream().anyMatch(domain -> domain.starId().equals(id)),
                    "测试前置：假玩家应站在测试星核的领域内");
            Zombie zombie = EntityType.ZOMBIE.create(level);
            helper.assertTrue(zombie != null, "测试前置：应能创建僵尸实体");

            long hurtNow = gameTime(level);
            LivingHurtEvent playerHurt = new LivingHurtEvent(player,
                    level.damageSources().mobAttack(zombie), 4.0F);
            StabilityService.onLivingHurt(playerHurt);
            StabilityState afterHurt = registry.stability(id);
            helper.assertTrue(!playerHurt.isCanceled(), "稳定度扣减不应取消伤害");
            helper.assertTrue(afterHurt.value() == 46.0D,
                    "受敌对生物伤害 4 点应扣 4 稳定值，实际 " + afterHurt.value());
            helper.assertTrue(afterHurt.nextChangeTick() == hurtNow + FIRST_TICKS,
                    "受伤应重置无损失计时");

            setState(registry, id, core, new StabilityState(50.0D, gameTime(level) + FIRST_TICKS, false));
            LivingHurtEvent playerAttack = new LivingHurtEvent(zombie,
                    level.damageSources().playerAttack(player), 3.0F);
            StabilityService.onLivingHurt(playerAttack);
            helper.assertTrue(registry.stability(id).value() == 47.0D,
                    "玩家攻击敌对生物 3 点应扣 3 稳定值，实际 " + registry.stability(id).value());

            setState(registry, id, core, new StabilityState(50.0D, gameTime(level) + FIRST_TICKS, false));
            player.setPos(coreAbs.getX() + 100.5D, coreAbs.getY(), coreAbs.getZ() + 0.5D);
            helper.assertTrue(DomainIndex.domainsAt(level, player.blockPosition()).isEmpty(),
                    "测试前置：领域外不应命中任何领域");
            LivingHurtEvent outsideHurt = new LivingHurtEvent(player,
                    level.damageSources().mobAttack(zombie), 5.0F);
            StabilityService.onLivingHurt(outsideHurt);
            helper.assertTrue(registry.stability(id).value() == 50.0D,
                    "领域外受伤不应扣该星引稳定值，实际 " + registry.stability(id).value());

            // 5) 旧存档补登记：活跃方块实体但注册表无条目时，持材料右键修复必须先补登记
            helper.assertTrue(registry.remove(level, coreAbs), "测试前置：先移除活跃索引模拟旧存档");
            StabilityState legacy = new StabilityState(-50.0D, StabilityState.NO_SCHEDULE, true);
            core.setStabilityState(legacy);
            UUID legacyId = core.getStarId();
            helper.assertTrue(legacyId != null, "测试前置：星核应有身份");
            helper.assertTrue(!registry.contains(level.dimension().location(), coreAbs),
                    "测试前置：活跃索引里不应有该星核");
            player.setShiftKeyDown(false);
            player.setPos(coreAbs.getX() + 0.5D, coreAbs.getY(), coreAbs.getZ() + 0.5D);
            ItemStack hand = new ItemStack(ModItems.STAR_DUST.get(), 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, hand);
            long useNow = gameTime(level);
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(coreAbs), Direction.UP, coreAbs, false);
            InteractionResult used = ModBlocks.STAR_CORE.get().use(level.getBlockState(coreAbs), level, coreAbs,
                    player, InteractionHand.MAIN_HAND, hit);
            helper.assertTrue(used == InteractionResult.SUCCESS, "持修复材料右键应按修复交互处理");
            helper.assertTrue(registry.contains(level.dimension().location(), coreAbs),
                    "修复前应先补登记进活跃索引");
            StabilityState repairedLegacy = registry.stability(legacyId);
            helper.assertTrue(repairedLegacy != null, "补登记后注册表应有稳定度状态");
            helper.assertTrue(repairedLegacy.value() == -40.0D,
                    "落星尘 +10 应把 -50 修到 -40，实际 " + repairedLegacy.value());
            helper.assertTrue(repairedLegacy.closed(), "仍小于等于 0 时应保持关闭锁存");
            helper.assertTrue(repairedLegacy.nextChangeTick() == useNow + FIRST_TICKS,
                    "修复应重置无损失计时");
            helper.assertTrue(player.getMainHandItem().getCount() == 1,
                    "非创造模式修复应消耗 1 个材料，实际剩余 " + player.getMainHandItem().getCount());

            // 6) 修复边界：修到 0 仍关闭且停表，再修一次越过 0 才解除；满值不消耗；机制关闭返回 false
            setState(registry, legacyId, core, new StabilityState(-10.0D, StabilityState.NO_SCHEDULE, true));
            ItemStack boundaryStack = new ItemStack(ModItems.STAR_DUST.get(), 3);
            helper.assertTrue(StabilityService.repair(player, core, boundaryStack),
                    "修到 0 应算已处理一次修复交互");
            StabilityState atZero = registry.stability(legacyId);
            helper.assertTrue(atZero.value() == 0.0D && atZero.closed()
                            && atZero.nextChangeTick() == StabilityState.NO_SCHEDULE,
                    "修到 0 仍应关闭并取消自然变化");
            long secondRepairNow = gameTime(level);
            helper.assertTrue(StabilityService.repair(player, core, boundaryStack),
                    "从 0 再修一次应越过 0 解除关闭");
            StabilityState reopened = registry.stability(legacyId);
            helper.assertTrue(reopened.value() == 10.0D && !reopened.closed(),
                    "从 0 加 10 应到 10 并解除关闭锁存");
            helper.assertTrue(reopened.nextChangeTick() == secondRepairNow + FIRST_TICKS,
                    "越过 0 后的修复应重新开始无损失计时");
            helper.assertTrue(boundaryStack.getCount() == 1, "两次修复应消耗 2 个材料");

            setState(registry, legacyId, core, new StabilityState(MAX, StabilityState.NO_SCHEDULE, false));
            ItemStack fullStack = new ItemStack(ModItems.STAR_DUST.get(), 2);
            helper.assertTrue(StabilityService.repair(player, core, fullStack),
                    "满值修复提示也应算已处理");
            helper.assertTrue(fullStack.getCount() == 2, "满值时不应消耗材料");
            helper.assertTrue(registry.stability(legacyId).value() == MAX, "满值修复不应改变数值");

            setState(registry, legacyId, core, new StabilityState(50.0D, StabilityState.NO_SCHEDULE, false));
            Config.setStabilityEnabled(false);
            helper.assertTrue(!StabilityService.repair(player, core, fullStack),
                    "机制关闭时 repair 应返回 false");
            helper.assertTrue(registry.stability(legacyId).value() == 50.0D && fullStack.getCount() == 2,
                    "机制关闭时修复不应扣材料或改数值");
            helper.succeed();
        } finally {
            cleanup(helper, level, registry, config, registryScope);
        }
    }

    /**
     * 真实服务端扫描下的自然演变与下限关闭：先等一次扫描消化配置变更，再按精确的
     * 扫描刻设置状态，确认 +10 演变、下一次顺延与负值跌到下限关闭/停表。
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty", batch = "stabilityServiceTick", timeoutTicks = 400)
    public static void naturalEvolutionAndCloseLatchThroughServiceTick(GameTestHelper helper) {
        ServerLevel level = (ServerLevel) helper.getLevel();
        BlockPos coreAbs = helper.absolutePos(CORE);
        StarRegistryData registry = StarRegistryData.get(level);
        GameTestIsolation.ConfigSnapshot config = GameTestIsolation.ConfigSnapshot.capture();
        GameTestIsolation.RegistryScope registryScope = GameTestIsolation.RegistryScope.suspend(level);
        try {
            configureStability();
            StarCoreBlockEntity core = activateCore(helper, CORE, 1);
            long now = gameTime(level);
            UUID id = StarCoreBlock.registerStar(level, coreAbs, core, null);
            // 等下一次稳定度扫描先消化“本测试刚改过配置”可能触发的全局 reschedule。
            long settleDelay = nextScanDelay(now);
            scheduleEvolutionStart(helper, level, registry, id, core, config, registryScope, settleDelay);
        } catch (RuntimeException exception) {
            cleanup(helper, level, registry, config, registryScope);
            throw exception;
        }
    }

    /**
     * 设置本测试使用的稳定度配置。
     */
    private static void configureStability() {
        Config.setStabilityEnabled(true);
        Config.setStabilityInitial(INITIAL);
        Config.setStabilityMax(MAX);
        Config.setStabilityMin(MIN);
        Config.setStabilityDamageMultiplier(1.0D);
        Config.setStabilityUsePercentRecovery(false);
        Config.setStabilityFixedRecovery(STEP);
        Config.setStabilityPercentRecovery(10);
        Config.setStabilityFirstRecoverySeconds(FIRST_SECONDS);
        Config.setStabilityRepeatRecoverySeconds(REPEAT_SECONDS);
        Config.setStabilityRepairMaterials(List.of(REPAIR_MATERIAL));
    }

    /**
     * 让 2 级测试星核产生领域，供伤害事件覆盖“领域内扣减”。
     */
    private static void configureDomain() {
        Config.setDomainEnabled(true);
        Config.setDomainMinLevel(2);
        Config.setDomainRadiusLevel2(48);
        Config.setDomainVerticalRadius(75);
    }

    /**
     * 放置一台已激活的星核并设置等级。
     *
     * @param helper GameTest 脚手架
     * @param pos    相对坐标
     * @param level  星引等级
     * @return 星核方块实体
     */
    private static StarCoreBlockEntity activateCore(GameTestHelper helper, BlockPos pos, int level) {
        helper.setBlock(pos, ModBlocks.STAR_CORE.get().defaultBlockState()
                .setValue(StarCoreBlock.ACTIVATED, true));
        StarCoreBlockEntity core = core(helper, pos);
        core.setActivated(true);
        core.setStarLevel(level);
        return core;
    }

    /**
     * 取星核方块实体；类型不对立即判失败，避免带着 null 继续跑出 NPE。
     */
    private static StarCoreBlockEntity core(GameTestHelper helper, BlockPos pos) {
        helper.assertTrue(helper.getBlockEntity(pos) instanceof StarCoreBlockEntity,
                "星核应当有方块实体：" + pos);
        return (StarCoreBlockEntity) helper.getBlockEntity(pos);
    }

    /**
     * 稳定度统一使用主世界 gameTime，与 {@code StabilityService} 口径一致。
     */
    private static long gameTime(ServerLevel level) {
        return level.getServer().overworld().getGameTime();
    }

    /**
     * 同时写入注册表镜像与方块实体副本，保持两处一致。
     */
    private static void setState(StarRegistryData registry, UUID id, StarCoreBlockEntity core,
                                 StabilityState state) {
        registry.setStability(id, state);
        core.setStabilityState(state);
    }

    /**
     * 计算“下一次扫描 + 2 刻”的等待，确保服务端已处理当前配置变更。
     */
    private static long nextScanDelay(long now) {
        long nextScan = (now / SCAN_TICKS + 1L) * SCAN_TICKS;
        return nextScan - now + 2L;
    }

    /**
     * 清理测试状态：注销星核、移除方块、恢复注册表与配置。
     */
    private static void cleanup(GameTestHelper helper, ServerLevel level, StarRegistryData registry,
                                GameTestIsolation.ConfigSnapshot config,
                                GameTestIsolation.RegistryScope registryScope) {
        registry.remove(level, helper.absolutePos(CORE));
        helper.setBlock(CORE, Blocks.AIR);
        helper.setBlock(CLIENT_CORE, Blocks.AIR);
        registryScope.restore();
        config.restore();
    }

    /**
     * 等待配置被服务端扫描消化后，设置一个精确落在扫描刻上的首次演变目标并安排检查。
     */
    private static void scheduleEvolutionStart(GameTestHelper helper, ServerLevel level,
                                               StarRegistryData registry, UUID id,
                                               StarCoreBlockEntity core,
                                               GameTestIsolation.ConfigSnapshot config,
                                               GameTestIsolation.RegistryScope registryScope,
                                               long delay) {
        helper.runAfterDelay((int) delay, () -> {
            try {
                long now = gameTime(level);
                long target = (now / SCAN_TICKS + 2L) * SCAN_TICKS;
                setState(registry, id, core, new StabilityState(50.0D, target, false));
                scheduleEvolutionCheck(helper, level, registry, id, core, config, registryScope,
                        target, target - now + 5L);
            } catch (RuntimeException exception) {
                cleanup(helper, level, registry, config, registryScope);
                throw exception;
            }
        });
    }

    /**
     * 检查首次扫描演变（50 → 60 且下一次顺延），再设置一个将跌到下限的负值并安排关闭检查。
     */
    private static void scheduleEvolutionCheck(GameTestHelper helper, ServerLevel level,
                                               StarRegistryData registry, UUID id,
                                               StarCoreBlockEntity core,
                                               GameTestIsolation.ConfigSnapshot config,
                                               GameTestIsolation.RegistryScope registryScope,
                                               long target, long delay) {
        helper.runAfterDelay((int) delay, () -> {
            try {
                StabilityState evolved = registry.stability(id);
                helper.assertTrue(evolved != null, "自然演变后注册表状态不应丢失");
                helper.assertTrue(evolved.value() == 60.0D,
                        "到达首次演变刻应 +10，实际 " + (evolved == null ? "null" : evolved.value()));
                helper.assertTrue(!evolved.closed(), "正值自然演变不应关闭领域");
                helper.assertTrue(evolved.nextChangeTick() == target + REPEAT_TICKS,
                        "下一次演变应顺延一个间隔，实际 " + evolved.nextChangeTick());
                long now = gameTime(level);
                long target2 = (now / SCAN_TICKS + 2L) * SCAN_TICKS;
                setState(registry, id, core, new StabilityState(MIN + 1.0D, target2, false));
                scheduleCloseCheck(helper, level, registry, id, config, registryScope,
                        target2 - now + 5L);
            } catch (RuntimeException exception) {
                cleanup(helper, level, registry, config, registryScope);
                throw exception;
            }
        });
    }

    /**
     * 检查负值跌到下限时的关闭锁存与停表。
     */
    private static void scheduleCloseCheck(GameTestHelper helper, ServerLevel level,
                                           StarRegistryData registry, UUID id,
                                           GameTestIsolation.ConfigSnapshot config,
                                           GameTestIsolation.RegistryScope registryScope,
                                           long delay) {
        helper.runAfterDelay((int) delay, () -> {
            try {
                StabilityState closed = registry.stability(id);
                helper.assertTrue(closed != null, "跌到下限后注册表状态不应丢失");
                helper.assertTrue(closed.value() == MIN,
                        "负区间演变到下限应夹到 " + MIN + "，实际 "
                                + (closed == null ? "null" : closed.value()));
                helper.assertTrue(closed.closed(), "跌至下限应关闭领域锁存");
                helper.assertTrue(closed.nextChangeTick() == StabilityState.NO_SCHEDULE,
                        "关闭后应停止排程，实际 " + closed.nextChangeTick());
            } finally {
                cleanup(helper, level, registry, config, registryScope);
            }
            helper.succeed();
        });
    }
}
