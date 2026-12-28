package com.glasstarnight.starwardhearth.gametest;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.domain.Domain;
import com.glasstarnight.starwardhearth.domain.DomainHandler;
import com.glasstarnight.starwardhearth.domain.DomainIndex;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Explosion;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.gametest.GameTestHolder;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 星引领域的 GameTest：活跃索引 → 领域索引 → 三条世界规则（免摔 / 刷怪抑制 / 爆炸保护）的服务端链路。
 *
 * <p><b>为什么只能在这里验</b>：{@code DomainGeometry} 的纯公式已有自测，但「档案进注册表后
 * 领域索引能按等级门槛 / 半径 / 垂直半高生成」「单独关掉某颗星的领域或关掉总开关后索引立即失效」
 * 「免摔事件按落点位置和配置 / 风味规则决定取不取消」依赖真实 {@code ServerLevel}、真实
 * {@code StarRegistryData} SavedData 与 Forge 事件对象，裸 JVM 一个都没有。</p>
 *
 * <p><b>为什么单独一个 batch</b>：{@code AstrolabeSearchGameTest} 会临时清空当前维度的活跃星引
 * 并在 finally 恢复；同批并行时会把本测试刚登记的星引一起清掉。把本测试放进独立 batch，
 * 批次由 GameTestServer 顺序调度，注册表的增删不会互相踩。类内只留一条方法，配置改动
 * 在 finally 中恢复。</p>
 *
 * <p><b>不覆盖什么</b>：客户端边界提示的渲染与粒子、真实星核方块激活到注册表的完整流程
 * （{@code StarBreakGameTest} 已覆盖激活链的一段）、点名单个生物 / 白名单的风味规则。</p>
 */
@GameTestHolder("starwardhearth")
public final class DomainGameTest {

    /** 测试领域中心（模板内坐标；9×5×9 空板正中）。 */
    private static final BlockPos CENTER = new BlockPos(4, 2, 4);

    /** 1 级星引的摆放点（离中心 400 格，确保不受 2 级领域覆盖，也不会命中模板）。 */
    private static final int LOW_LEVEL_OFFSET = 400;

    /** 2 级星引的测试半径与垂直半高：写死期望值，避免被作者本地配置影响。 */
    private static final int LEVEL2_RADIUS = 48;
    private static final int VERTICAL_RADIUS = 75;

    /** 工具类。 */
    private DomainGameTest() {
    }

    /**
     * 顺序验证：2 级星引产生领域（范围内覆盖 / 范围外不覆盖 / 半径与垂直半高一致 /
     * 无风味时规则为空对象）、1 级星引不产生领域、免摔 / 自然刷怪抑制 / 爆炸保护三条规则
     * 在领域内外与开关关闭时的行为、关掉单星领域 / 关掉总开关后规则立即失效、重新打开后恢复。
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty", batch = "domain")
    public static void domainRulesFlowCoversIndexFallSpawnAndExplosion(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos center = helper.absolutePos(CENTER);
        BlockPos outside = center.offset(100, 0, 0);
        BlockPos lowLevel = center.offset(LOW_LEVEL_OFFSET, 0, 0);
        StarRegistryData registry = StarRegistryData.get(level);

        GameTestIsolation.ConfigSnapshot config = GameTestIsolation.ConfigSnapshot.capture();
        UUID starId = UUID.randomUUID();
        UUID lowLevelId = UUID.randomUUID();
        GameTestIsolation.RegistryScope registryScope = GameTestIsolation.RegistryScope.suspend(level);

        try {
            Config.setDomainEnabled(true);
            Config.setDomainFallDamageProtection(true);
            Config.setDomainMinLevel(2);
            Config.setDomainRadiusLevel1(0);
            Config.setDomainRadiusLevel2(LEVEL2_RADIUS);
            Config.setDomainVerticalRadius(VERTICAL_RADIUS);
            Config.setDomainSpawnProtection(true);
            Config.setDomainSpawnMonstersOnly(true);
            Config.setDomainSpawnBlockChunkGeneration(true);
            Config.setDomainSpawnBlockSpawners(false);
            Config.setDomainExplosionProtection(true);

            registry.add(level, new StarEntry(starId, center, "gametest", starId.toString(),
                    "", 2, true));

            helper.assertTrue(DomainIndex.covers(level, center), "2 级星引的中心应当被领域覆盖");
            helper.assertTrue(DomainIndex.rulesAt(level, outside) == null,
                    "测试前置：领域外坐标不应被任何领域覆盖（当前残留领域未清干净）");
            helper.assertTrue(!DomainIndex.covers(level, outside), "离中心 100 格应当不在 48 格半径的领域内");
            helper.assertTrue(DomainIndex.rulesAt(level, center) != null,
                    "领域内没有风味时 rulesAt 应返回 EMPTY 而不是 null");
            helper.assertTrue(DomainIndex.rulesAt(level, outside) == null,
                    "领域外 rulesAt 应当返回 null");

            List<Domain> domains = DomainIndex.allDomains(level);
            Domain ours = null;
            for (Domain domain : domains) {
                if (domain.starId().equals(starId)) {
                    ours = domain;
                }
            }
            helper.assertTrue(ours != null, "领域索引里应当能找到刚登记的星引");
            helper.assertTrue(ours.radius() == LEVEL2_RADIUS,
                    "2 级且无风味时领域半径应为 " + LEVEL2_RADIUS + "，实际 " + ours.radius());
            helper.assertTrue(ours.verticalRadius() == VERTICAL_RADIUS,
                    "无风味时垂直半高应为 " + VERTICAL_RADIUS + "，实际 " + ours.verticalRadius());
            helper.assertTrue(DomainIndex.domainsAt(level, center).stream()
                            .anyMatch(domain -> domain.starId().equals(starId)),
                    "domainsAt 应当返回覆盖中心的所有领域（含本测试这颗）");

            registry.add(level, new StarEntry(lowLevelId, lowLevel, "gametest", lowLevelId.toString(),
                    "", 1, true));
            helper.assertTrue(!DomainIndex.covers(level, lowLevel),
                    "1 级星引默认半径 0，不应产生领域（等级门槛）");
            helper.assertTrue(DomainIndex.rulesAt(level, lowLevel) == null,
                    "1 级星引的坐标上 rulesAt 应为 null");
            registry.remove(level, lowLevel);

            FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "domain-gametest"));

            // 领域内：免摔事件必须取消，并把累计坠落距离清零
            player.setPos(center.getX() + 0.5D, center.getY(), center.getZ() + 0.5D);
            player.fallDistance = 5.0F;
            LivingFallEvent insideEvent = new LivingFallEvent(player, 5.0F, 1.0F);
            DomainHandler.onLivingFall(insideEvent);
            helper.assertTrue(insideEvent.isCanceled(), "领域内坠落事件应当被取消");
            helper.assertTrue(player.fallDistance == 0.0F,
                    "免摔后坠落距离应清零，实际 " + player.fallDistance);

            // 领域外：不取消、也不动坠落距离
            player.setPos(outside.getX() + 0.5D, outside.getY(), outside.getZ() + 0.5D);
            player.fallDistance = 5.0F;
            LivingFallEvent outsideEvent = new LivingFallEvent(player, 5.0F, 1.0F);
            DomainHandler.onLivingFall(outsideEvent);
            helper.assertTrue(!outsideEvent.isCanceled(), "领域外坠落事件不应被取消");
            helper.assertTrue(player.fallDistance == 5.0F,
                    "领域外坠落距离不应被清零，实际 " + player.fallDistance);

            // 关掉免摔配置：领域还在，但事件不取消
            Config.setDomainFallDamageProtection(false);
            player.setPos(center.getX() + 0.5D, center.getY(), center.getZ() + 0.5D);
            player.fallDistance = 5.0F;
            LivingFallEvent noProtectEvent = new LivingFallEvent(player, 5.0F, 1.0F);
            DomainHandler.onLivingFall(noProtectEvent);
            helper.assertTrue(!noProtectEvent.isCanceled(), "关闭免摔配置后领域内也不应取消坠落");
            Config.setDomainFallDamageProtection(true);

            // 自然刷怪：领域内取消，领域外放行；关掉刷怪抑制配置后放行；刷怪笼默认不拦
            Zombie insideZombie = EntityType.ZOMBIE.create(level);
            helper.assertTrue(insideZombie != null, "测试前置：应当能创建僵尸实体");
            MobSpawnEvent.FinalizeSpawn insideSpawn =
                    spawnEvent(level, insideZombie, center, MobSpawnType.NATURAL);
            DomainHandler.onFinalizeSpawn(insideSpawn);
            helper.assertTrue(insideSpawn.isSpawnCancelled(), "领域内自然刷怪应当被取消");

            Zombie outsideZombie = EntityType.ZOMBIE.create(level);
            helper.assertTrue(outsideZombie != null, "测试前置：应当能创建僵尸实体");
            MobSpawnEvent.FinalizeSpawn outsideSpawn =
                    spawnEvent(level, outsideZombie, outside, MobSpawnType.NATURAL);
            DomainHandler.onFinalizeSpawn(outsideSpawn);
            helper.assertTrue(!outsideSpawn.isSpawnCancelled(), "领域外自然刷怪不应被取消");

            Config.setDomainSpawnProtection(false);
            Zombie noProtectZombie = EntityType.ZOMBIE.create(level);
            helper.assertTrue(noProtectZombie != null, "测试前置：应当能创建僵尸实体");
            MobSpawnEvent.FinalizeSpawn noProtectSpawn =
                    spawnEvent(level, noProtectZombie, center, MobSpawnType.NATURAL);
            DomainHandler.onFinalizeSpawn(noProtectSpawn);
            helper.assertTrue(!noProtectSpawn.isSpawnCancelled(),
                    "关闭刷怪抑制配置后领域内自然刷怪不应被取消");
            Config.setDomainSpawnProtection(true);

            Zombie spawnerZombie = EntityType.ZOMBIE.create(level);
            helper.assertTrue(spawnerZombie != null, "测试前置：应当能创建僵尸实体");
            MobSpawnEvent.FinalizeSpawn spawnerSpawn =
                    spawnEvent(level, spawnerZombie, center, MobSpawnType.SPAWNER);
            DomainHandler.onFinalizeSpawn(spawnerSpawn);
            helper.assertTrue(!spawnerSpawn.isSpawnCancelled(), "刷怪笼生成默认不应当在领域内被拦");

            // 爆炸：只把领域内方块从受影响列表剔除，领域外保留；关掉防爆配置后不剔除
            ExplosionEvent.Detonate detonate = detonateEvent(level, center, center, outside);
            helper.assertTrue(detonate.getAffectedBlocks().contains(center)
                            && detonate.getAffectedBlocks().contains(outside),
                    "测试前置：受影响方块列表应来自 explosion.getToBlow()");
            DomainHandler.onExplosionDetonate(detonate);
            helper.assertTrue(!detonate.getAffectedBlocks().contains(center),
                    "领域内方块应当从爆炸受影响列表剔除");
            helper.assertTrue(detonate.getAffectedBlocks().contains(outside),
                    "领域外方块不应被剔除");

            Config.setDomainExplosionProtection(false);
            ExplosionEvent.Detonate noProtectDetonate = detonateEvent(level, center, center, outside);
            DomainHandler.onExplosionDetonate(noProtectDetonate);
            helper.assertTrue(noProtectDetonate.getAffectedBlocks().contains(center),
                    "关闭防爆配置后领域内方块不应被剔除");
            Config.setDomainExplosionProtection(true);

            // 单独关掉这颗星的领域：索引里的领域消失，事件不再取消
            registry.setDomainEnabled(starId, false);
            helper.assertTrue(!DomainIndex.covers(level, center), "单独关闭领域后不应再覆盖中心");
            helper.assertTrue(DomainIndex.rulesAt(level, center) == null,
                    "单独关闭领域后 rulesAt 应为 null");
            player.setPos(center.getX() + 0.5D, center.getY(), center.getZ() + 0.5D);
            player.fallDistance = 5.0F;
            LivingFallEvent starOffEvent = new LivingFallEvent(player, 5.0F, 1.0F);
            DomainHandler.onLivingFall(starOffEvent);
            helper.assertTrue(!starOffEvent.isCanceled(), "单星领域关闭后坠落事件不应被取消");
            registry.setDomainEnabled(starId, true);

            // 关掉总开关：领域索引整体失效（即使星引本身仍开着）
            Config.setDomainEnabled(false);
            helper.assertTrue(!DomainIndex.covers(level, center), "总开关关闭后不应覆盖中心");
            helper.assertTrue(DomainIndex.rulesAt(level, center) == null, "总开关关闭后 rulesAt 应为 null");
            player.setPos(center.getX() + 0.5D, center.getY(), center.getZ() + 0.5D);
            player.fallDistance = 5.0F;
            LivingFallEvent globalOffEvent = new LivingFallEvent(player, 5.0F, 1.0F);
            DomainHandler.onLivingFall(globalOffEvent);
            helper.assertTrue(!globalOffEvent.isCanceled(), "总开关关闭后坠落事件不应被取消");

            // 重新打开：索引重建后应当恢复
            Config.setDomainEnabled(true);
            helper.assertTrue(DomainIndex.covers(level, center), "重新打开总开关后领域应当恢复覆盖");
            helper.succeed();
        } finally {
            registry.setDomainEnabled(starId, true);
            registry.setDomainEnabled(lowLevelId, true);
            registry.remove(level, center);
            registry.remove(level, lowLevel);
            registryScope.restore();
            config.restore();
        }
    }

    /**
     * 构造一个生物生成事件（1.20.1 Forge 的 FinalizeSpawn 需要实体与生成时的位置 / 难度快照）。
     *
     * @param level  服务端维度
     * @param zombie 待判定的生物
     * @param pos    生成位置（事件坐标取该方块中心 X/Z 与方块 Y，与 handler 查询一致）
     * @param type   生成原因
     * @return 事件
     */
    private static MobSpawnEvent.FinalizeSpawn spawnEvent(ServerLevel level, Zombie zombie,
                                                          BlockPos pos, MobSpawnType type) {
        double x = pos.getX() + 0.5D;
        double y = pos.getY();
        double z = pos.getZ() + 0.5D;
        zombie.setPos(x, y, z);
        return new MobSpawnEvent.FinalizeSpawn(zombie, level, x, y, z,
                level.getCurrentDifficultyAt(pos), type, null, null, null);
    }

    /**
     * 构造一个爆炸引爆事件：受影响方块列表取自 {@code explosion.getToBlow()}（不调用 explode，
     * 不真的破坏方块、不伤实体）。
     *
     * @param level      服务端维度
     * @param center     任意的爆炸中心（仅作事件载体）
     * @param affected   要放进受影响列表的方块坐标
     * @return 事件
     */
    private static ExplosionEvent.Detonate detonateEvent(ServerLevel level, BlockPos center,
                                                         BlockPos... affected) {
        Explosion explosion = new Explosion(level, null, center.getX() + 0.5D, center.getY() + 0.5D,
                center.getZ() + 0.5D, 4.0F, false, Explosion.BlockInteraction.KEEP);
        for (BlockPos pos : affected) {
            explosion.getToBlow().add(pos);
        }
        return new ExplosionEvent.Detonate(level, explosion, new ArrayList<>());
    }
}
