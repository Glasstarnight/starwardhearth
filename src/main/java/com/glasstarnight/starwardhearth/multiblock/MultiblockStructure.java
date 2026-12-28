package com.glasstarnight.starwardhearth.multiblock;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.block.LockedMemberBlockEntity;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlock;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.flavor.AppliedFlavors;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.glasstarnight.starwardhearth.stat.ModStats;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 已激活多方块结构的运行时辅助：定位结构核心、解除已激活的结构。
 *
 * <p>结构包含哪些方块由数据包加载的 {@link StructureRecipe} 配方决定；激活那一刻把
 * 匹配到的配方 + 朝向展开成「成员方块绝对坐标清单」锁定进星核方块实体，此后
 * {@link #findActivatedCore} 直接查这张清单定位星核，不再做「配方 × 朝向变换」反推。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID)
public final class MultiblockStructure {

    /** 待补发的显示刷新（解除星引后按 tick 计数，等客户端重建好方块实体再发）。 */
    private static final List<PendingRefresh> PENDING_REFRESH = new ArrayList<>();

    /** 工具类，禁止实例化。 */
    private MultiblockStructure() {
    }

    /**
     * 每 tick 检查待补发任务：到点就重发方块实体数据。
     *
     * @param event 服务端 tick 事件
     */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING_REFRESH.isEmpty()) {
            return;
        }
        int now = event.getServer().getTickCount();
        Iterator<PendingRefresh> iterator = PENDING_REFRESH.iterator();
        while (iterator.hasNext()) {
            PendingRefresh pending = iterator.next();
            if (now >= pending.dueTick()) {
                iterator.remove();
                pending.run();
            }
        }
    }

    /**
     * 服务器停止时清空待补发队列，避免残留的旧维度引用带进下一个存档。
     *
     * @param event 服务器停止事件
     */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        PENDING_REFRESH.clear();
    }

    /**
     * 判断某个方块是否属于已激活的结构，并返回结构核心（星核）的坐标。
     *
     * @param level 所在世界
     * @param pos   被挖掘的方块坐标
     * @return 结构核心坐标；不属于已激活结构时返回 {@code null}
     */
    public static BlockPos findActivatedCore(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        // 情况一：点到的就是已激活的星核本身
        if (state.is(ModBlocks.STAR_CORE.get()) && state.getValue(StarCoreBlock.ACTIVATED)) {
            return pos;
        }

        // 情况二：锁定成员方块——它的方块实体直接记录了归属星核，O(1) 反查，无需遍历注册表
        if (level.getBlockEntity(pos) instanceof LockedMemberBlockEntity locked
                && locked.getCorePos() != null) {
            BlockPos corePos = locked.getCorePos();
            if (isActivatedCore(level, corePos)) {
                return corePos;
            }
            return null;
        }

        // 情况三：兜底查表。**先按方块类型过滤，只对锁定成员方块执行**——普通方块（石头 /
        // 泥土 / 树叶）不可能出现在成员清单里；不过滤的话玩家每挖一块普通方块都要遍历全维度
        // 注册表，还会按需加载远处星核的区块（这是真实的性能问题，不是理论风险）。
        // 旧存档里没物化成 LOCKED_MEMBER 的成员不再兜底：那种存档的成员清单通常也是空的。
        if (!state.is(ModBlocks.LOCKED_MEMBER.get())) {
            return null;
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            return null;
        }
        for (StarEntry entry : StarRegistryData.get(serverLevel).starsIn(serverLevel.dimension().location())) {
            BlockPos corePos = entry.pos();
            if (!isActivatedCore(level, corePos)) {
                // 防御：注册表坐标可能与方块状态短暂不一致（例如星核刚被外力替换），跳过
                continue;
            }
            if (level.getBlockEntity(corePos) instanceof StarCoreBlockEntity core && core.isMember(pos)) {
                return corePos;
            }
        }
        return null;
    }

    /**
     * 判断指定坐标是否为已激活的星核。
     *
     * @param level 所在世界
     * @param pos   方块坐标
     * @return 已激活返回 true
     */
    public static boolean isActivatedCore(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.is(ModBlocks.STAR_CORE.get()) && state.getValue(StarCoreBlock.ACTIVATED);
    }

    /**
     * 把一个已匹配为结构成员的方块锁成「星引化」成员方块。
     *
     * <p>激活时锁定成员的流程统一收在这里：换块之前先算碰撞快照，换完之后写原方块 + 归属星核，
     * 并显式补发一次方块实体数据，否则结构形成瞬间成员会闪一下空白。</p>
     *
     * @param level     服务端世界
     * @param corePos   星核坐标
     * @param memberPos 成员坐标
     * @param actor     触发玩家（可空；只影响碰撞形状的上下文）
     */
    public static void lockMember(ServerLevel level, BlockPos corePos, BlockPos memberPos, @Nullable Player actor) {
        if (memberPos.equals(corePos)) {
            return;
        }
        BlockState memberState = level.getBlockState(memberPos);
        if (memberState.isAir() || memberState.is(ModBlocks.LOCKED_MEMBER.get())) {
            return;
        }
        // 关键：在换成锁定方块**之前**让原方块算一次碰撞形状。部分模组方块的碰撞形状依赖
        // 它们自己的方块实体，一旦被换掉就再也算不出来了（表现为玩家直接穿过）。这里把
        // 形状快照一并交给方块实体保存，碰撞时算不出来就用快照兜底。
        VoxelShape memberCollision = memberState.getCollisionShape(level, memberPos,
                actor == null ? CollisionContext.empty() : CollisionContext.of(actor));
        level.setBlock(memberPos, ModBlocks.LOCKED_MEMBER.get().defaultBlockState(), Block.UPDATE_ALL);
        // 原版 Level#setBlock 在「新方块 hasBlockEntity()」时会自动 newBlockEntity 并注册
        // 到区块（见 LevelChunk#setBlockState 末尾的 addAndRegisterBlockEntity），因此这里
        // 直接 getBlockEntity 拿到那个实体写入原方块 + 归属星核即可，无需手动 new / setBlockEntity。
        if (level.getBlockEntity(memberPos) instanceof LockedMemberBlockEntity locked) {
            locked.setLocked(memberState, corePos, memberCollision);
            // 显式补发一次方块更新：setBlock(UPDATE_ALL) 触发的更新包发生在 setLocked 写入
            // 数据之前，那时实体数据还是空的；这里再发一次让客户端当帧就拿到原方块状态，
            // 避免结构形成瞬间成员方块闪一下空白。
            level.sendBlockUpdated(memberPos, memberState,
                    ModBlocks.LOCKED_MEMBER.get().defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    /**
     * 解除已激活的结构：把星核恢复为未激活状态，结构内的方块本身保持不动。
     *
     * <p>由首次挖掘完成时，或玩家手持星引之钥右键已激活星核时触发（见
     * {@link #deactivateByKey}），因此只解除结构、不破坏方块。</p>
     *
     * @param level   所在世界
     * @param corePos 结构核心（星核）坐标
     * @param player  触发解除的玩家（保留参数：解除本身只发声，不再发动作栏提示）
     */
    public static void deactivate(Level level, BlockPos corePos, Player player) {
        BlockState state = level.getBlockState(corePos);
        // 只处理仍然处于激活状态的星核，避免重复解除
        if (!(state.getBlock() instanceof StarCoreBlock) || !state.getValue(StarCoreBlock.ACTIVATED)) {
            return;
        }

        // 解除前先记下风味：方块实体现在就是唯一的数据源，万一解除过程中它被重建过，
        // 补发时发现是空的就用这份快照还回去（详见下方延迟补发）。
        AppliedFlavors flavorsBefore = level.getBlockEntity(corePos) instanceof StarCoreBlockEntity core
                ? core.getFlavors() : AppliedFlavors.EMPTY;

        // 先把物化的成员方块（锁定方块）换回原方块，再恢复星核状态。
        // 换回原方块必须在星核的成员清单被清空之前完成，因为清单记录了哪些坐标要还原。
        if (level.getBlockEntity(corePos) instanceof StarCoreBlockEntity core) {
            for (BlockPos memberPos : core.getMembers()) {
                if (memberPos.equals(corePos)) {
                    continue; // 跳过星核自身
                }
                // 还原与「支撑自检」统一交给方块实体：锁定期间成员方块不参与支撑判定，
                // 只 setBlock 回去会把锁定期间被挖空支撑的方块（树苗 / 花 / 火把）留成浮空
                if (level.getBlockEntity(memberPos) instanceof LockedMemberBlockEntity locked) {
                    locked.restore(level);
                }
            }
        }

        // 方块状态负责外观，方块实体负责持久化，两者都要恢复；
        // 成员清单一并清空，保持「未激活 = 无成员」的干净状态（下次激活会重新锁定）
        level.setBlock(corePos, state.setValue(StarCoreBlock.ACTIVATED, false), Block.UPDATE_ALL);
        if (level.getBlockEntity(corePos) instanceof StarCoreBlockEntity core) {
            core.setActivated(false);
            core.setMembers(List.of());
        }

        // 星引解除 = 星核**停止工作**：从活跃索引注销，星空里看不到、也不能再被传送。
        // 注意星星信息（身份 / 名字 / 公有私有 / 等级 / 风味）仍然留在星核方块实体里，
        // 重新激活时会原样恢复——这与「解除只让星核停摆、不销毁信息」的设计一致。
        if (level instanceof ServerLevel serverLevel) {
            if (StarRegistryData.get(serverLevel).remove(serverLevel, corePos)) {
                ModNetwork.sync(serverLevel);
            }
            // 解除是靠“取消这次破坏”实现的。客户端在那一瞬间会把星核方块实体按“正在被挖掉”
            // 预测移除，服务端恢复方块后客户端重建出来的是一个**空**方块实体，而方块实体数据包
            // 到达时如果客户端 BE 还没重建好，会被直接丢弃（ClientPacketListener 里判空后 return）。
            // 注意 1.20.1 的 server.tell 队列每 tick 全跑（TickTask 的 delay 不生效，实测 delay=2
            // 与 delay=4 同 tick 执行），所以这里改用 ServerTickEvent 计数，真正隔几个 tick 再补发。
            ServerPlayer target = player instanceof ServerPlayer serverPlayer ? serverPlayer : null;
            for (int delay : new int[]{5, 10, 20}) {
                PENDING_REFRESH.add(new PendingRefresh(serverLevel, corePos, target, flavorsBefore,
                        serverLevel.getServer().getTickCount() + delay));
            }
        }

        // 结构解除音效（暂时借用原版信标失效音效，等专属音效就绪后替换）
        level.playSound(null, corePos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1.0F, 1.0F);
        // 统计走统一解除入口：钥匙解除与首次挖掘取消都会到这里；LockedMemberBlock 自愈传的 player 为 null，不算玩家解除
        if (player instanceof ServerPlayer serverPlayer) {
            ModStats.award(serverPlayer, ModStats.STAR_CORE_DEACTIVATED);
        }
    }

    /**
     * 玩家手持星引之钥右键已激活星核：解除结构并给出动作栏提示。
     *
     * <p>两个入口共用：不蹲下走 {@code StarCoreBlock#use}，蹲下走 {@code StarKeyItem#use}。
     * 解除只让星核停止工作（活跃索引注销、成员还原），星核方块与星星信息（身份 / 名字 /
     * 公有私有 / 风味）都留在方块实体里，改造好结构后再用钥匙右键即可重新激活。</p>
     *
     * @param player  触发玩家
     * @param level   星核所在的服务端维度
     * @param corePos 星核坐标
     */
    public static void deactivateByKey(ServerPlayer player, ServerLevel level, BlockPos corePos) {
        if (!isActivatedCore(level, corePos)) {
            return;
        }
        deactivate(level, corePos, player);
        player.displayClientMessage(
                Component.translatable("message.starwardhearth.deactivate.done"), true);
    }

    /**
     * 一条待补发的显示刷新。
     *
     * @param level    星核所在维度
     * @param pos      星核坐标
     * @param player   触发解除的玩家（可空；非空时直接单发方块实体包）
     * @param snapshot 解除前的风味快照（方块实体被重建空时用它兜底）
     * @param dueTick  到点的服务端 tick
     */
    private record PendingRefresh(ServerLevel level, BlockPos pos, @Nullable ServerPlayer player,
                                  AppliedFlavors snapshot, int dueTick) {

        /**
         * 到点执行：方块实体还在就补发数据。
         */
        private void run() {
            if (!(level.getBlockEntity(pos) instanceof StarCoreBlockEntity core)) {
                return;
            }
            if (core.getFlavors().isEmpty() && !snapshot.isEmpty()) {
                core.setFlavors(snapshot);
            }
            if (player != null && !player.hasDisconnected()) {
                player.connection.send(ClientboundBlockEntityDataPacket.create(core));
            }
            core.refreshDisplay();
        }
    }
}
