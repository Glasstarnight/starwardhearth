package com.glasstarnight.starwardhearth.chunk;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.common.world.ForgeChunkManager;

import java.util.ArrayList;

/**
 * 星锚的**强制加载 ticket 生命周期**。
 *
 * <p><b>为什么不用 {@code requestTicket} 自己管 ticket</b>：Forge 1.20.1 提供了以
 * 「方块坐标」为 owner 的 {@link ForgeChunkManager#forceChunk(ServerLevel, String, BlockPos,
 * int, int, boolean, boolean)}。它把 ticket 写进世界存档的强制加载表、服务器重启时自动
 * 重建，并负责去重——我们只需要在方块放下时申请、拆掉时撤销，不需要自己写
 * {@code forcedchunks.dat}，也不会因为漏存而丢 ticket。</p>
 *
 * <p><b>ticket 数量与性能</b>：{@code ticking = true} 的强制加载区块<b>即使没有玩家在附近
 * 也会完整 tick</b>（方块实体、实体、随机刻）。这是「常加载」的定义，也是它能卡服的原因：
 * 一个星锚默认只加载自身区块，配置里最多允许 3×3；服务器要按自己的玩家数量决定这个值。</p>
 *
 * <p><b>释放为什么按最大半径做</b>：配置项可以在游戏中途改小，如果只按「当前配置」撤销，
 * 改小之前申请的外圈区块会变成永久残留（重启后 Forge 仍会按存档把外圈加载起来）。
 * 因此 {@link #release} 始终清掉最大半径内的全部区块，多删的 ticket 调用会直接返回
 * {@code false}，没有副作用。</p>
 */
public final class StarAnchorTickets {

    /** 每台星锚的默认半径：只加载自身所在区块。 */
    public static final int DEFAULT_RADIUS_CHUNKS = 0;

    /**
     * 允许的最大半径（单位：区块）。
     *
     * <p>1 表示 3×3 共 9 个区块。这个上限不是随便定的：每个区块都要完整 tick，
     * 5×5 就是 25 倍开销，放在「低开销」定位的模组里不合适。想要更大范围的玩家
     * 可以多放几个星锚。</p>
     */
    public static final int MAX_RADIUS_CHUNKS = 1;

    /**
     * 申请时是否让区块完整 tick。
     *
     * <p>常加载的意义就是「没人也继续跑」，因此这里恒为 {@code true}；申请与释放必须用
     * 同一个值，否则撤销时会找错 ticket 集合（Forge 把 ticking / 非 ticking 分开存）。</p>
     */
    private static final boolean TICKING = true;

    /** 工具类，禁止实例化。 */
    private StarAnchorTickets() {
    }

    /**
     * 注册强制加载 ticket 的校验回调（服务器启动、重建存档里的 ticket 之前调用）。
     *
     * <p>时机有硬性要求：Forge 的文档要求在 {@code FMLCommonSetupEvent} 里用
     * {@code enqueueWork} 回到主线程调用，见 {@code StarwardHearth#commonSetup}。</p>
     */
    public static void register() {
        ForgeChunkManager.setForcedChunkLoadingCallback(StarwardHearth.MOD_ID, StarAnchorTickets::validateTickets);
    }

    /**
     * 按这台星锚自己的设置（以及服主总开关）申请强制加载。
     *
     * <p>可重复调用：Forge 对同一个 owner + 区块的申请会去重，重复调用只返回
     * {@code false}（状态没变），不会叠加 ticket。放置方块、区块读档、服务器启动重建、
     * GUI 改设置四条路径都会走到这里，靠的就是这个幂等性。</p>
     *
     * @param level         星锚所在的服务端世界
     * @param pos           星锚方块坐标（也是 ticket 的 owner）
     * @param anchorEnabled 这台星锚自己是否启用（右键 GUI 的开关，存在方块实体 NBT）
     * @param radiusChunks  这台星锚的加载半径（0 = 仅自身区块，1 = 3×3）
     */
    public static void apply(ServerLevel level, BlockPos pos, boolean anchorEnabled, int radiusChunks) {
        if (!Config.anchorEnabled || !anchorEnabled) {
            // 服主总开关关闭、或这台星锚被玩家停用时，把旧 ticket 撤掉；否则「关掉」只对
            // 以后新放的方块生效，和玩家的预期不符
            release(level, pos);
            return;
        }

        int radius = Math.min(Math.max(radiusChunks, DEFAULT_RADIUS_CHUNKS), MAX_RADIUS_CHUNKS);
        ChunkPos center = new ChunkPos(pos);
        // 按最大半径逐格收敛：圈内申请、圈外撤销。不能只对圈内申请——半径从 1 调回 0 时，
        // 外圈旧的 ticket 会残留（2026-12-18 的 GameTest：半径改回 0 后邻区块应当撤销 ticket）；
        // 放这里而不是 applyConfig，是因为读档/旧存档也走 apply，同样要把历史残留收干净。
        // 对本来就没有的票调 forceChunk(false)，Forge 直接返回 false，没有副作用。
        forEachChunk(pos, MAX_RADIUS_CHUNKS, (chunkX, chunkZ) -> {
            boolean inside = Math.abs(chunkX - center.x) <= radius
                    && Math.abs(chunkZ - center.z) <= radius;
            ForgeChunkManager.forceChunk(level, StarwardHearth.MOD_ID, pos, chunkX, chunkZ, inside, TICKING);
        });
    }

    /**
     * 撤销这个星锚的全部强制加载 ticket。
     *
     * <p>按 {@link #MAX_RADIUS_CHUNKS} 而不是当前配置的半径清，理由见类注释——配置改小
     * 后外圈不会残留。不存在的 ticket 会被 Forge 静默忽略。</p>
     *
     * @param level 星锚所在的服务端世界
     * @param pos   星锚方块坐标
     */
    public static void release(ServerLevel level, BlockPos pos) {
        forEachChunk(pos, MAX_RADIUS_CHUNKS, (chunkX, chunkZ) ->
                ForgeChunkManager.forceChunk(level, StarwardHearth.MOD_ID, pos, chunkX, chunkZ, false, TICKING));
    }

    /**
     * 遍历以方块所在区块为中心、半径为 {@code radius} 的全部区块坐标。
     *
     * <p>方块坐标先折成区块坐标再扩展，避免把「方块在区块边缘」误当成「中心」。</p>
     *
     * @param pos    方块坐标
     * @param radius 半径（区块）
     * @param action 对每个区块执行的动作
     */
    private static void forEachChunk(BlockPos pos, int radius, ChunkAction action) {
        ChunkPos center = new ChunkPos(pos);
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                action.accept(center.x + dx, center.z + dz);
            }
        }
    }

    /**
     * 校验存档里本模组的 ticket 是否还有对应方块，清掉已经失效的那些。
     *
     * <p>正常拆除会走 {@code StarAnchorBlock#onRemove} 撤销 ticket；这个回调处理的是
     * 「方块被其它手段直接抹掉、来不及撤销」留下的孤儿 ticket。Forge 在重建 ticket
     * 之前调用它，此时 owner 区块未必已经加载，因此 {@code getBlockState} 会按需加载该区块
     * ——这是 Forge 认可的做法，代价只是开服时多读几个区块。</p>
     *
     * <p>先拷贝 key 集合再遍历：读方块会触发星锚方块实体的 {@code onLoad}，它会重新申请
     * ticket 并改写存档里的 ticket 表；Forge 传给回调的这张表是拷贝出来的快照，但拷贝
     * 一份 key 集合仍然更稳妥，避免边遍历边改。</p>
     *
     * @param level  正在加载的服务端世界
     * @param helper Forge 提供的 ticket 删除入口
     */
    private static void validateTickets(ServerLevel level, ForgeChunkManager.TicketHelper helper) {
        for (BlockPos owner : new ArrayList<>(helper.getBlockTickets().keySet())) {
            if (!level.getBlockState(owner).is(ModBlocks.STAR_ANCHOR.get())) {
                helper.removeAllTickets(owner);
            }
        }
    }

    /** 对单个区块坐标执行的动作（避免为两行循环单独引入 {@code java.util.function} 类型）。 */
    @FunctionalInterface
    private interface ChunkAction {
        /**
         * @param chunkX 区块 X
         * @param chunkZ 区块 Z
         */
        void accept(int chunkX, int chunkZ);
    }
}
