package com.glasstarnight.starwardhearth.api;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 一颗已登记星核的只读视图（供附属模组查询）。
 *
 * <p>字段来自星引注册表的档案，加上“所在维度”和“领域当前是否开启”两项只在查询时
 * 才确定的信息。可见性由查询入口按调用者过滤，本视图本身不做权限判断。</p>
 *
 * @param dimension     所在维度
 * @param id            星核唯一身份（随方块实体走，破坏后重建即换新）
 * @param pos           星核当前坐标
 * @param owner         激活者名字
 * @param ownerUuid     激活者 UUID 字符串（旧存档可能为空串）
 * @param customName    玩家自定义名字；空串表示使用默认名字
 * @param level         星引等级（小于 1 时归一为 1）
 * @param publicFlag    是否公有
 * @param flavors       星核当前风味 ID → 等级（保持附加顺序）
 * @param domainEnabled 领域当前是否生效（false = 被所有者单独关闭，或因稳定度跌至下限而关闭）
 */
public record StarView(ResourceLocation dimension, UUID id, BlockPos pos, String owner, String ownerUuid,
                       String customName, int level, boolean publicFlag, Map<ResourceLocation, Integer> flavors,
                       boolean domainEnabled) {

    /**
     * 规范化构造：坐标转不可变副本，名称字段空值统一成空串，风味表保序不可变。
     */
    public StarView {
        dimension = Objects.requireNonNull(dimension, "dimension");
        id = Objects.requireNonNull(id, "id");
        pos = Objects.requireNonNull(pos, "pos").immutable();
        owner = owner == null ? "" : owner;
        ownerUuid = ownerUuid == null ? "" : ownerUuid;
        customName = customName == null ? "" : customName;
        level = Math.max(1, level);
        Map<ResourceLocation, Integer> copied = new LinkedHashMap<>();
        if (flavors != null) {
            flavors.forEach((flavorId, flavorLevel) -> {
                if (flavorId != null && flavorLevel != null && flavorLevel >= 1) {
                    copied.put(flavorId, flavorLevel);
                }
            });
        }
        flavors = Collections.unmodifiableMap(copied);
    }
}
