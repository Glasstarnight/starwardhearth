package com.glasstarnight.starwardhearth.bridge;

import com.glasstarnight.starwardhearth.api.DomainContext;
import com.glasstarnight.starwardhearth.api.DomainRuleView;
import com.glasstarnight.starwardhearth.api.StarView;
import com.glasstarnight.starwardhearth.api.StarwardHearthApi;
import com.glasstarnight.starwardhearth.domain.DomainIndex;
import com.glasstarnight.starwardhearth.flavor.DomainRules;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 公开查询入口的实现：转调内部领域索引与星引注册表，并把结果包成公开视图。
 *
 * <p>星核查询全部走注册表已有的“玩家可见”过滤（公有 / 本人 / 已记录，排除个人隐藏），
 * 不提供绕过可见性的后门；所有方法都应在服务端主线程调用。</p>
 */
public final class ApiLookupImpl implements StarwardHearthApi.Lookup {

    /** @return 指定位置命中的全部领域 */
    @Override
    public List<DomainContext> domainsAt(ServerLevel level, BlockPos pos) {
        return DomainContexts.of(DomainIndex.domainsAt(level, pos));
    }

    /** @return 位置是否被任意领域覆盖 */
    @Override
    public boolean inDomain(ServerLevel level, BlockPos pos) {
        return DomainIndex.covers(level, pos);
    }

    /** @return 合并后的位置面规则视图；不在领域内时为 {@code null} */
    @Override
    @Nullable
    public DomainRuleView rulesAt(ServerLevel level, BlockPos pos) {
        DomainRules rules = DomainIndex.rulesAt(level, pos);
        return rules == null ? null : DomainContexts.ruleView(rules);
    }

    /** @return 玩家在某维度可见的星核（保持注册表顺序） */
    @Override
    public List<StarView> visibleStars(ServerPlayer player, ResourceLocation dimension) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(dimension, "dimension");
        StarRegistryData registry = StarRegistryData.get(player.serverLevel());
        UUID playerId = player.getGameProfile().getId();
        String playerName = player.getGameProfile().getName();
        List<StarView> stars = new ArrayList<>();
        for (StarEntry entry : registry.visibleStarsIn(playerId, playerName, dimension)) {
            stars.add(StarViews.of(dimension, entry, registry.isDomainActive(entry.id())));
        }
        return List.copyOf(stars);
    }

    /** @return 玩家在全部维度可见的星核（维度按 ID 排序） */
    @Override
    public List<StarView> visibleStars(ServerPlayer player) {
        Objects.requireNonNull(player, "player");
        StarRegistryData registry = StarRegistryData.get(player.serverLevel());
        Map<ResourceLocation, List<StarEntry>> snapshot = registry.snapshotVisible(
                player.getGameProfile().getId(), player.getGameProfile().getName());
        List<StarView> stars = new ArrayList<>();
        for (Map.Entry<ResourceLocation, List<StarEntry>> dimension : snapshot.entrySet()) {
            for (StarEntry entry : dimension.getValue()) {
                stars.add(StarViews.of(dimension.getKey(), entry,
                        registry.isDomainActive(entry.id())));
            }
        }
        return List.copyOf(stars);
    }

    /** @return 玩家可见的指定星核；不存在、私有未记录、个人隐藏时返回 {@code null} */
    @Override
    @Nullable
    public StarView star(ServerPlayer player, UUID id) {
        Objects.requireNonNull(player, "player");
        if (id == null) {
            return null;
        }
        StarRegistryData registry = StarRegistryData.get(player.serverLevel());
        Map<ResourceLocation, List<StarEntry>> snapshot = registry.snapshotVisible(
                player.getGameProfile().getId(), player.getGameProfile().getName());
        for (Map.Entry<ResourceLocation, List<StarEntry>> dimension : snapshot.entrySet()) {
            for (StarEntry entry : dimension.getValue()) {
                if (id.equals(entry.id())) {
                    return StarViews.of(dimension.getKey(), entry,
                            registry.isDomainActive(entry.id()));
                }
            }
        }
        return null;
    }
}
