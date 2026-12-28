package com.glasstarnight.starwardhearth.gametest;

import com.mojang.authlib.GameProfile;
import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.item.ModItems;
import com.glasstarnight.starwardhearth.meteor.MeteorEntity;
import com.glasstarnight.starwardhearth.meteor.MeteorShower;
import com.glasstarnight.starwardhearth.meteor.MeteorSpawner;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.gametest.GameTestHolder;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * 流星雨落到真实世界的 GameTest：雨的方向生成 → 飞行 → 命中方块 → 结出落星簇，
 * 以及「真实 ServerPlayer 在 level.players() 里时，一批雨按玩家簇分簇」。
 *
 * <p><b>为什么只在 GameTest 验这一段</b>：天象层的掷骰与雨窗裁剪已是纯逻辑（{@code MeteorShower}
 * 由 {@code MeteorShowerCheck} 覆盖）；「{@code spawnMeteorAt} 的雨滴重载有没有把起点 / 速度
 * 算对、落地是否照常产出、玩家簇怎么并」依赖真实 {@code ServerLevel}、{@code MeteorEntity}
 * 与 {@code level.players()}，裸 JVM 跑不了。</p>
 *
 * <p><b>玩家怎么放进 GameTest</b>：要的是真正登记进 {@code level.players()} 的 {@code ServerPlayer}
 * （普通 {@code FakePlayer} 不在这个表里，簇判定看不到它），但不能直接用
 * {@code GameTestHelper#makeMockServerPlayerInLevel()}——1.20.1 的原版实现传给
 * {@code placeNewPlayer} 的 {@code Connection} 没有挂过 Netty channel，Forge 在登录日志后调
 * {@code NetworkHooks.sendMCRegistryPackets} → {@code NetworkFilters.injectIfNecessary} →
 * {@code manager.channel().pipeline()} 时会 NPE（{@code Connection.channel()} 为 null）。
 * 这里照 Forge 新版 {@code makeMockServerPlayer} 的做法，用 {@code EmbeddedChannel} 把连接接上再
 * 走 {@code PlayerList#placeNewPlayer}；清理走 {@code PlayerList#remove}（与真实玩家登出同一条路，
 * 才会同时离开全局玩家表与 {@code level.players()}）。玩家 / 流星 / 配置在 finally 里恢复，
 * 避免污染同批次其它测试。</p>
 *
 * <p><b>为什么不测「24 格生成高度直接落地」</b>：模板是 9×5×9 空板（只有 5 格高），
 * 测试区外是实心岩层；把 {@code fallHeight=24} 的流星放上去，它一出生就埋在结构外的岩层里，
 * 第一刻就撞岩消失，根本到不了 24 格外的石台（2026-12-18 首跑失败即此）。所以这一段拆成两半：
 * 用 {@code spawnMeteorAt} 验证雨滴重载的起点 / 速度 / 匀速（生成后立即 {@code discard()}，
 * 不让它飞），再用一颗「石台上方 1.5 格、垂直下落」的流星走同一条 {@code MeteorEntity#tick}
 * 路径验证命中 → 结簇。落点与产物规则是同一条代码，不受起点高度影响。</p>
 */
@GameTestHolder("starwardhearth")
public final class MeteorShowerGameTest {

    /** 石台在模板里的相对坐标；落点取它上方一格（落星簇会长在这里）。 */
    private static final BlockPos PLATFORM = new BlockPos(2, 1, 2);

    /** 玩家簇测试用的中心（9×5×9 空板的正中），免得贴边采样出界。 */
    private static final BlockPos CENTER = new BlockPos(4, 2, 4);

    /** 入水段测试用的石台（与主石台错开，避免上段留下的落星簇干扰）。 */
    private static final BlockPos WATER_PLATFORM = new BlockPos(6, 1, 6);

    /** 入水段的落点：石台上方一格的水（单层水体）。 */
    private static final BlockPos WATER_LANDING = WATER_PLATFORM.above();

    /** 测试用下落角度（相对竖直的度）：1°——水平偏移只有约 0.4 格，起点 / 速度容易精确断言。 */
    private static final int TEST_APPROACH_ANGLE_DEG = 1;

    /** 测试用生成高度（格）：取配置下限，只用于断言雨滴重载的起点。 */
    private static final int TEST_FALL_HEIGHT = 24;

    private MeteorShowerGameTest() {
    }

    /**
     * 雨滴重载的起点 / 方向 / 匀速 + 流星落地必结落星簇。
     *
     * @param helper GameTest 脚手架
     */
    @GameTest(template = "empty", batch = "meteorShowerSpawn")
    public static void showerMeteorSpawnsAlongRadiantAndLands(GameTestHelper helper) {
        ServerLevel level = (ServerLevel) helper.getLevel();
        GameTestIsolation.ConfigSnapshot config = GameTestIsolation.ConfigSnapshot.capture();
        try {
            Config.setMeteorFallHeight(TEST_FALL_HEIGHT);
            Config.setMeteorApproachAngleDeg(TEST_APPROACH_ANGLE_DEG);
            Config.setMeteorShowerRadiantSpreadDeg(0);
            Config.setMeteorClusterChance(100.0D);
            helper.setBlock(PLATFORM, Blocks.STONE);
            helper.assertTrue(helper.getBlockState(PLATFORM).is(Blocks.STONE), "测试前置：石台应放置成功");

            BlockPos landingRelative = PLATFORM.above();
            // 瞄准石台顶面中心：命中就是「顶面 → 上方一格」，落星簇应长在 landingRelative
            BlockPos platformAbsolute = helper.absolutePos(PLATFORM);
            Vec3 landing = new Vec3(platformAbsolute.getX() + 0.5D, platformAbsolute.getY() + 1.0D,
                    platformAbsolute.getZ() + 0.5D);

            // 1) 雨滴重载：起点在落点上方 fallHeight、水平偏 fallHeight×tan(角度)，速度指向落点、匀速 0.9
            MeteorShower.Shower shower = new MeteorShower.Shower(0, 1, 0.0D);
            MeteorSpawner.spawnMeteorAt(level, landing, null, shower);
            double horizontal = TEST_FALL_HEIGHT * Math.tan(Math.toRadians(TEST_APPROACH_ANGLE_DEG));
            Vec3 expectedStart = landing.add(horizontal, TEST_FALL_HEIGHT, 0.0D);
            MeteorEntity spawned = findMeteor(level, expectedStart);
            helper.assertTrue(spawned != null, "按雨的方向应生成一颗流星实体");
            helper.assertTrue(spawned.position().distanceTo(expectedStart) < 0.05D,
                    "雨滴起点应在落点上方 fallHeight 格、水平偏移 fallHeight×tan(角度) 处");
            Vec3 directionToLanding = landing.subtract(expectedStart).normalize();
            helper.assertTrue(spawned.getDeltaMovement().normalize().dot(directionToLanding) > 0.999D,
                    "雨滴速度应指向落点");
            helper.assertTrue(Math.abs(spawned.getDeltaMovement().length() - 0.9D) < 0.01D,
                    "雨滴仍应是 0.9 格/刻 的匀速");
            // 24 格起点在模板外（实心岩层里），这里验完几何就清掉，不参与后续落地
            spawned.discard();

            // 2) 落地：模板只有 5 格高，直接从石台上方 1.5 格垂直下落（仍在模板内），走同一条 Tick 路径
            MeteorEntity falling = new MeteorEntity(level, landing.add(0.0D, 1.5D, 0.0D),
                    new Vec3(0.0D, -0.9D, 0.0D));
            level.addFreshEntity(falling);
            for (int i = 0; i < 200 && falling.isAlive(); i++) {
                falling.tick();
            }
            helper.assertTrue(!falling.isAlive(), "流星落地后应当碎裂消失");
            BlockState landed = helper.getBlockState(landingRelative);
            helper.assertTrue(landed.is(ModBlocks.FALLEN_STAR_CLUSTER.get()),
                    "落地必定结出落星簇（簇概率已设 100），实际：" + landed);

            // 3) 入水：石台上方一格水（单层水体）——流星直接消失，不结簇、不覆盖水、不掉星尘。
            //    簇概率仍是 100：若没有「流体落点直接消失」这条规则，这里必然种出落星簇。
            Config.setMeteorDropDustInFluid(false);
            helper.setBlock(WATER_PLATFORM, Blocks.STONE);
            helper.setBlock(WATER_LANDING, Blocks.WATER);
            BlockPos waterAbsolute = helper.absolutePos(WATER_LANDING);
            Vec3 waterSurface = Vec3.atCenterOf(waterAbsolute).add(0.0D, 1.5D, 0.0D);
            AABB waterBox = new AABB(waterAbsolute.getX() - 2.5D, waterAbsolute.getY() - 2.5D,
                    waterAbsolute.getZ() - 2.5D, waterAbsolute.getX() + 2.5D, waterAbsolute.getY() + 2.5D,
                    waterAbsolute.getZ() + 2.5D);
            for (ItemEntity leftover : level.getEntitiesOfClass(ItemEntity.class, waterBox, e -> true)) {
                leftover.discard();
            }
            MeteorEntity intoWater = new MeteorEntity(level, waterSurface, new Vec3(0.0D, -0.9D, 0.0D));
            level.addFreshEntity(intoWater);
            for (int i = 0; i < 200 && intoWater.isAlive(); i++) {
                intoWater.tick();
            }
            helper.assertTrue(!intoWater.isAlive(), "坠入流体的流星应当直接消失");
            helper.assertTrue(!helper.getBlockState(WATER_LANDING).is(ModBlocks.FALLEN_STAR_CLUSTER.get()),
                    "流体落点不应结出落星簇");
            helper.assertTrue(!helper.getBlockState(WATER_LANDING).getFluidState().isEmpty(),
                    "流体落点原有的水不应被流星产物覆盖");
            helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, waterBox,
                            e -> e.getItem().is(ModItems.STAR_DUST.get())).isEmpty(),
                    "坠入流体的流星不应掉出星尘");

            // 4) 开关打开（meteor.dropDustInFluid）：仍不结簇、不覆盖水，但改掉一枚星尘
            Config.setMeteorDropDustInFluid(true);
            for (ItemEntity leftover : level.getEntitiesOfClass(ItemEntity.class, waterBox, e -> true)) {
                leftover.discard();
            }
            MeteorEntity intoWaterWithDust = new MeteorEntity(level, waterSurface, new Vec3(0.0D, -0.9D, 0.0D));
            level.addFreshEntity(intoWaterWithDust);
            for (int i = 0; i < 200 && intoWaterWithDust.isAlive(); i++) {
                intoWaterWithDust.tick();
            }
            helper.assertTrue(!intoWaterWithDust.isAlive(), "开启掉落星尘后，坠入流体的流星仍应消失");
            helper.assertTrue(!helper.getBlockState(WATER_LANDING).is(ModBlocks.FALLEN_STAR_CLUSTER.get()),
                    "开启掉落星尘后，流体落点也不应结出落星簇");
            helper.assertTrue(!helper.getBlockState(WATER_LANDING).getFluidState().isEmpty(),
                    "开启掉落星尘后，流体落点原有的水不应被覆盖");
            helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, waterBox,
                            e -> e.getItem().is(ModItems.STAR_DUST.get())).size() == 1,
                    "开启掉落星尘后，坠入流体的流星应掉出 1 枚星尘");
        } finally {
            config.restore();
        }
        helper.succeed();
    }

    /**
     * 两个登记在 {@code level.players()} 里的假玩家：近时并成一簇、只生成 3 颗；拉开到超过簇半径时
     * 分成两簇、生成 6 颗。走的是强制雨窗 + 一次真实节拍上的 {@code MeteorSpawner#onLevelTick}。
     *
     * @param helper GameTest 脚手架
     */
    @GameTest(template = "empty", batch = "meteorShowerWave")
    public static void showerWaveUsesLevelPlayersAndMergesNearbyClusters(GameTestHelper helper) {
        ServerLevel level = (ServerLevel) helper.getLevel();
        GameTestIsolation.ConfigSnapshot config = GameTestIsolation.ConfigSnapshot.capture();
        long previousGameTime = level.getGameTime();
        Vec3 base = Vec3.atCenterOf(helper.absolutePos(CENTER));
        ServerPlayer near = null;
        ServerPlayer far = null;
        try {
            Config.setMeteorEnabled(true);
            Config.setMeteorRollsPerMinute(10);       // 掷骰间隔 120 刻
            Config.setMeteorTargetRadius(8);          // 落点半径 8 格
            Config.setMeteorFallHeight(TEST_FALL_HEIGHT);
            Config.setMeteorApproachAngleDeg(TEST_APPROACH_ANGLE_DEG);
            Config.setMeteorShowerRadiantSpreadDeg(0);
            Config.setMeteorShowerIntensity(3);
            Config.setMeteorShowerClusterRadius(4);   // 相距 2 格 → 同簇；6 格 → 两簇
            Config.setMeteorClusterChance(0.0D);      // 不结簇、只掉星尘；这里只数生成的流星实体
            Config.setMeteorKeyFromImpactChance(0.0D);
            Config.setMeteorShowerReplaceNormal(true);
            Config.setMeteorVenues(List.of("minecraft:overworld=*"));

            near = joinMockServerPlayer(level);
            far = joinMockServerPlayer(level);
            near.setPos(base.x, base.y, base.z);
            far.setPos(base.x + 2.0D, base.y, base.z);
            helper.assertTrue(level.players().contains(near) && level.players().contains(far),
                    "mock 玩家应当在 level.players() 里，否则玩家簇判定看不到他们");

            // 先把游戏刻拨到 120 的整数倍（节拍对齐），再强制开雨（强制结束刻按当前刻计算）
            ((ServerLevelData) level.getLevelData()).setGameTime(12000L);
            MeteorSpawner.forceShower(level, 60);
            int beforeClose = countMeteors(level, base);
            MeteorSpawner.onLevelTick(new TickEvent.LevelTickEvent(LogicalSide.SERVER, TickEvent.Phase.END,
                    level, () -> true));
            int afterClose = countMeteors(level, base);
            helper.assertTrue(afterClose - beforeClose == 3,
                    "两玩家相距 2 格（簇半径 4）应并成一簇、一波 3 颗；实际增量 " + (afterClose - beforeClose));

            far.setPos(base.x + 6.0D, base.y, base.z);
            ((ServerLevelData) level.getLevelData()).setGameTime(12120L);
            int beforeFar = countMeteors(level, base);
            MeteorSpawner.onLevelTick(new TickEvent.LevelTickEvent(LogicalSide.SERVER, TickEvent.Phase.END,
                    level, () -> true));
            int afterFar = countMeteors(level, base);
            helper.assertTrue(afterFar - beforeFar == 6,
                    "两玩家相距 6 格（> 簇半径 4）应分成两簇、一波 6 颗；实际增量 " + (afterFar - beforeFar));
        } finally {
            if (near != null) {
                level.getServer().getPlayerList().remove(near);
            }
            if (far != null) {
                level.getServer().getPlayerList().remove(far);
            }
            discardMeteors(level, base);
            MeteorSpawner.stopForcedShower(level);
            config.restore();
            ((ServerLevelData) level.getLevelData()).setGameTime(previousGameTime);
        }
        helper.succeed();
    }

    /**
     * 造一个真正登记进 {@code level.players()} 的假玩家。
     *
     * <p>1.20.1 的 {@code GameTestHelper#makeMockServerPlayerInLevel()} 用没有 channel 的
     * {@code Connection} 调 {@code placeNewPlayer}，Forge 的登录补丁会在
     * {@code NetworkFilters.injectIfNecessary} 里对 {@code connection.channel().pipeline()}
     * 解引用而 NPE（见运行日志的 {@code Cannot invoke "io.netty.channel.Channel.pipeline()" ...}）。
     * 这里先 {@code new EmbeddedChannel(connection)} 触发 {@code channelActive}，让
     * {@code Connection.channel()} 不再是 null，再走同一条 {@code placeNewPlayer} 登录路径。</p>
     *
     * @param level 目标服务端世界
     * @return 已登录的假玩家
     */
    private static ServerPlayer joinMockServerPlayer(ServerLevel level) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), "test-mock-player");
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        // EmbeddedChannel 触发 channelActive，Connection 的 channel 字段由此被填上
        @SuppressWarnings("unused")
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile);
        level.getServer().getPlayerList().placeNewPlayer(connection, player);
        return player;
    }

    /**
     * 在期望起点附近找这颗流星；找不到返回 {@code null}（由断言给出失败消息）。
     *
     * @param level 服务端世界
     * @param near  期望起点
     * @return 找到的流星，或 {@code null}
     */
    @Nullable
    private static MeteorEntity findMeteor(ServerLevel level, Vec3 near) {
        AABB box = new AABB(near.x - 1.0D, near.y - 1.0D, near.z - 1.0D,
                near.x + 1.0D, near.y + 1.0D, near.z + 1.0D);
        List<MeteorEntity> meteors = level.getEntitiesOfClass(MeteorEntity.class, box, e -> true);
        return meteors.isEmpty() ? null : meteors.get(0);
    }

    /**
     * 统计某个水平范围（全高度）内的流星数量。
     *
     * @param level  服务端世界
     * @param center 中心点（只看 x / z；高度取整个世界）
     * @return 流星实体数
     */
    private static int countMeteors(ServerLevel level, Vec3 center) {
        return level.getEntitiesOfClass(MeteorEntity.class, meteorBox(level, center), e -> true).size();
    }

    /**
     * 清掉测试范围内遗留的流星，避免它们在下几个 tick 里落地影响到其它测试。
     *
     * @param level  服务端世界
     * @param center 中心点
     */
    private static void discardMeteors(ServerLevel level, Vec3 center) {
        for (MeteorEntity meteor : level.getEntitiesOfClass(MeteorEntity.class, meteorBox(level, center), e -> true)) {
            meteor.discard();
        }
    }

    /**
     * 以中心点为圆心、水平 24 格、全高度的搜索盒（雨滴落点最多偏离玩家 8 格，再横向加雨滴起点偏移）。
     *
     * @param level  服务端世界（取世界高度）
     * @param center 中心点
     * @return 搜索盒
     */
    private static AABB meteorBox(ServerLevel level, Vec3 center) {
        return new AABB(center.x - 24.0D, level.getMinBuildHeight(), center.z - 24.0D,
                center.x + 24.0D, level.getMaxBuildHeight(), center.z + 24.0D);
    }
}
