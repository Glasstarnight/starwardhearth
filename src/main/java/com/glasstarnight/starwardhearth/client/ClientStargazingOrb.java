package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.stargazing.StargazeEntryRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * 客户端「星影球」索引：附近哪些已激活星核上方现在该有球。
 *
 * <p><b>为什么需要索引</b>：星影球是纯客户端渲染，世界里没有方块也没有实体，客户端必须自己
 * 知道「附近哪些星核已经激活」。星空快照（{@link ClientStarCache}）按**可见性**过滤，
 * 私有且未记录的星核根本不下发，不能当数据源；所以这里直接扫玩家附近已加载区块的方块实体，
 * 星核的激活状态读客户端同步下来的方块状态 {@code StarCoreBlock.ACTIVATED}。</p>
 *
 * <p><b>开销</b>：每 {@link #REFRESH_TICKS} tick 扫一次，半径 {@link #SCAN_RADIUS_CHUNKS}
 * 个区块（7×7 = 49 个区块）的方块实体表，再对每个星核判三次方块状态。星核数量天然很少，
 * 这一步在客户端主线程上可以忽略；区块没加载的位置直接跳过，不会触发任何加载。</p>
 *
 * <p><b>与渲染的分工</b>：本类只管「有没有、在哪」，画不画由 {@link StargazingOrbRenderer}
 * 负责；「被挡住就消失」的判据在 {@link StargazeEntryRules#isOrbSite}。</p>
 *
 * <p><b>当前渲染已关闭</b>：星影球暂不对外开放（{@link #RENDERING_ENABLED} = {@code false}），
 * 本类不再扫描、{@link #orbs()} 一律为空，渲染器与粒子因此自动空转。抬头右键进观星的入口
 * 不受影响——它已经不再依赖星影球可见（见 {@link StargazeEntryRules#canEnter}）。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientStargazingOrb {

    /**
     * 星影球渲染总开关：**当前关闭，星影球暂不对外开放**。
     *
     * <p>关掉后不收集索引、不画晶体、不撒星尘粒子；抬头右键进观星照常可用
     * （入口判据已不再依赖星影球可见）。将来要恢复这套视觉，只把这个常量改回
     * {@code true} 即可，其余代码无需改动。</p>
     */
    public static final boolean RENDERING_ENABLED = false;

    /** 每隔多少 tick 重建一次索引（1 秒）：玩家拆掉头顶方块 / 激活星核后最迟 1 秒内跟上。 */
    private static final int REFRESH_TICKS = 20;

    /** 扫描半径（区块数）：3 个区块 = 48 格，与渲染距离裁剪保持一致。 */
    private static final int SCAN_RADIUS_CHUNKS = 3;

    /** tick 计数器，按 {@link #REFRESH_TICKS} 取模触发重建。 */
    private static int tickCounter;

    /** 当前维度里应该画星影球的星核（不可变列表，每次重建整体替换）。 */
    private static List<Orb> orbs = List.of();

    /** 工具类，禁止实例化。 */
    private ClientStargazingOrb() {
    }

    /**
     * 一颗星影球：星核坐标 + 球心世界坐标。
     *
     * <p>球心固定在星核正上方第三格的中心，渲染器直接用它，不必每帧再换算。</p>
     *
     * @param corePos 星核坐标（用于与「自己正在观星的星核」比对，隐藏自己那颗）
     * @param centerX 球心世界 X
     * @param centerY 球心世界 Y
     * @param centerZ 球心世界 Z
     */
    public record Orb(BlockPos corePos, double centerX, double centerY, double centerZ) {
    }

    /**
     * 当前该画的星影球列表（每帧由渲染器读取）。
     *
     * @return 不可变列表；没有时为空列表
     */
    public static List<Orb> orbs() {
        // 渲染关闭时一律当作没有球（关掉后索引本就不会写入，这里只做兜底）
        return RENDERING_ENABLED ? orbs : List.of();
    }

    /**
     * 客户端 tick：每 {@link #REFRESH_TICKS} tick 重建一次索引。
     *
     * @param event 客户端 tick 事件
     */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        // 星影球暂不对外开放：连索引都不建，渲染器与粒子自然空转
        if (!RENDERING_ENABLED) {
            orbs = List.of();
            return;
        }
        // 取模后再归零，避免 int 溢出后取模变负数、刷新永远不再触发
        tickCounter = (tickCounter + 1) % REFRESH_TICKS;
        if (tickCounter != 0) {
            return;
        }
        rebuild();
    }

    /**
     * 重建索引：扫玩家附近已加载区块的方块实体，筛出「已激活 + 星影球可见」的星核。
     *
     * <p>整份替换而不是增量更新：星核数量少，整份替换不会残留脏坐标（星核被拆、区块卸载、
     * 头顶被盖住等情况都能自然消失）。</p>
     */
    private static void rebuild() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            orbs = List.of();
            return;
        }
        Level level = player.level();
        ChunkPos center = new ChunkPos(player.blockPosition());
        List<Orb> found = new ArrayList<>();
        for (int dx = -SCAN_RADIUS_CHUNKS; dx <= SCAN_RADIUS_CHUNKS; dx++) {
            for (int dz = -SCAN_RADIUS_CHUNKS; dz <= SCAN_RADIUS_CHUNKS; dz++) {
                // 只取已加载区块（requireChunk = false 不会触发加载 / 网络请求），
                // 未加载的位置返回空区块或 null，下面用 instanceof 过滤
                ChunkAccess chunk = level.getChunkSource()
                        .getChunk(center.x + dx, center.z + dz, ChunkStatus.FULL, false);
                if (!(chunk instanceof LevelChunk levelChunk)) {
                    continue;
                }
                for (BlockEntity blockEntity : levelChunk.getBlockEntities().values()) {
                    if (!(blockEntity instanceof StarCoreBlockEntity)) {
                        continue;
                    }
                    BlockPos corePos = blockEntity.getBlockPos();
                    // 已激活 + 星影球该在的位置可见（被遮挡 / 被占格就不画）
                    if (!StargazeEntryRules.isActivatedCore(level, corePos)
                            || !StargazeEntryRules.isOrbSite(level, corePos)) {
                        continue;
                    }
                    found.add(new Orb(corePos.immutable(),
                            corePos.getX() + 0.5D,
                            corePos.getY() + StargazeEntryRules.ORB_HEIGHT + 0.5D,
                            corePos.getZ() + 0.5D));
                }
            }
        }
        orbs = List.copyOf(found);
    }
}
