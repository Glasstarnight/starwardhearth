package com.glasstarnight.starwardhearth.api;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;

import javax.annotation.Nullable;
import java.util.Objects;

/**
 * 一次搜索任务的只读上下文，由核心在入口校验通过目标解析与半径求解后构造。
 *
 * @param level         搜索所在的服务端维度
 * @param player        发起本次搜索的服务端玩家（任务存续期间玩家在线；下线会取消任务）
 * @param astrolabePos  占星仪坐标（观测原点）
 * @param kind          搜索目标类型（结构 / 群系）
 * @param targetId      搜索目标 ID（结构 / 群系）
 * @param structureSet  结构模式下目标结构所属的代表集合（仅用于成本估算：网格步长 / 每 tick 上限；
 *                      一个结构属于多个集合时取间距最小的那个）；群系模式或没有集合归属时为 {@code null}
 * @param structures    结构模式下只含目标结构的持有者集合；群系模式为 {@code null}
 * @param biome         群系模式下的目标群系；结构模式为 {@code null}
 * @param radiusBlocks  搜索半径（格，已含星引等级与风味倍率）
 * @param radiusChunks  搜索半径（区块，向上取整）
 * @param depth         群系采样高度档位（结构模式恒为 {@link SearchDepth#CURRENT}）
 * @param layers        本次任务的采样高度列表（从高到低）
 * @param discovered    已发现查询（绑定本次任务的玩家、维度与目标）
 * @param settings      任务开始时的搜索配置快照
 */
public record SearchContext(ServerLevel level, ServerPlayer player, BlockPos astrolabePos, SearchKind kind,
                            ResourceLocation targetId, @Nullable Holder<StructureSet> structureSet,
                            @Nullable HolderSet<Structure> structures, @Nullable Holder<Biome> biome,
                            int radiusBlocks, int radiusChunks, SearchDepth depth, int[] layers,
                            DiscoveryView discovered, SearchSettings settings) {

    /**
     * 规范化构造：非空字段检查、坐标与会变数组做防御性拷贝。
     */
    public SearchContext {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(player, "player");
        astrolabePos = Objects.requireNonNull(astrolabePos, "astrolabePos").immutable();
        kind = SearchKind.orDefault(kind);
        targetId = Objects.requireNonNull(targetId, "targetId");
        depth = SearchDepth.orDefault(depth);
        layers = Objects.requireNonNull(layers, "layers").clone();
        discovered = Objects.requireNonNull(discovered, "discovered");
        settings = Objects.requireNonNull(settings, "settings");
    }

    /**
     * 返回采样高度列表的副本，避免调用方修改内部数组。
     *
     * @return 高度列表副本
     */
    @Override
    public int[] layers() {
        return layers.clone();
    }
}
