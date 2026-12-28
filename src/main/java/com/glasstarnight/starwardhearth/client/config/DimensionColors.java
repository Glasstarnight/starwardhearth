package com.glasstarnight.starwardhearth.client.config;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.client.ClientDimensionCache;
import com.glasstarnight.starwardhearth.client.ClientStarCache;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 维度名字与“全部已知维度”的收集（配置界面维度配色组专用）。
 *
 * <p><b>为什么需要这个类</b>：维度配色要列“所有维度”，包括以后其它模组在
 * 自己的注册期加进来的维度。维度数量与名字都不是本模组能预先写死的，只能从三处合并：</p>
 * <ol>
 *     <li>**服务端下发的维度清单**（{@link ClientDimensionCache}）——这是唯一能完整覆盖
 *         “其它模组加入的维度”的来源。1.20.1 不会把维度注册表（{@code Registries.LEVEL_STEM}）
 *         同步给客户端，本地注册表里只有当前进过的世界，所以必须由服务端告知；</li>
 *     <li>**本地已知维度**：当前所在世界 + 星空缓存里出现过的维度（没收到清单时至少还有它们）；</li>
 *     <li>**配置文件里已经写着的维度** + 原版三维：换存档 / 单机没连过服务器时也要有可编辑的行。</li>
 * </ol>
 *
 * <p>名字优先走原版约定翻译键 {@code dimension.<命名空间>.<路径>}——**就是 lang JSON 里的
 * 一段键值对**，别的模组只要在自己的语言文件里写了这一条，这里就自动显示中文名；
 * 没有翻译时退回“路径美化后的 ID”，绝不会显示成一片空白。</p>
 *
 * <p>排序固定为“主世界 → 下界 → 末地 → 其它维度按 ID 字典序”，与多星维度下观星时切换星维度的顺序一致，
 * 玩家在界面里看到的顺序和自己按右键切出来的顺序是同一个。</p>
 */
public final class DimensionColors
{
    /** 固定排在最前面的原版三维（顺序即界面顺序）。 */
    private static final List<ResourceLocation> PREFERRED_DIMENSIONS = List.of(
            Level.OVERWORLD.location(), Level.NETHER.location(), Level.END.location());

    /** 工具类，禁止实例化。 */
    private DimensionColors()
    {
    }

    /**
     * 收集当前**全部已知维度**（服务端清单 ∪ 本地已知 ∪ 配置表 ∪ 原版三维）。
     *
     * @return 已按“主世界 → 下界 → 末地 → 其它按 ID 字典序”排好序的不可变列表
     */
    public static List<ResourceLocation> knownDimensions()
    {
        Set<ResourceLocation> dimensions = new LinkedHashSet<>();

        // ① 服务端下发的维度清单：这是“以后别的模组加进来的维度”能自动出现的根本原因
        dimensions.addAll(ClientDimensionCache.dimensions());

        // ② 本地已知维度：当前所在世界 + 星空缓存里出现过的世界（没收到清单时的兜底）
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null)
        {
            dimensions.add(minecraft.level.dimension().location());
        }
        dimensions.addAll(ClientStarCache.dimensions());

        // ③ 配置文件里已经写过颜色的维度：哪怕当前存档里不存在，也该留在界面上供玩家修正
        dimensions.addAll(Config.starColorEntries().keySet());

        // ④ 原版三维保底：配置刚生成、还没进过世界时也要有这三行
        dimensions.addAll(PREFERRED_DIMENSIONS);

        List<ResourceLocation> sorted = new ArrayList<>(dimensions);
        sorted.sort(dimensionOrder());
        return List.copyOf(sorted);
    }

    /**
     * 维度排序规则：原版三维按固定顺序在前，其它维度按 ID 字典序跟在后面。
     *
     * @return 比较器
     */
    public static Comparator<ResourceLocation> dimensionOrder()
    {
        return Comparator
                .comparingInt((ResourceLocation id) -> {
                    int preferred = PREFERRED_DIMENSIONS.indexOf(id);
                    return preferred < 0 ? PREFERRED_DIMENSIONS.size() : preferred;
                })
                .thenComparing(ResourceLocation::toString);
    }

    /**
     * 取维度的显示名。
     *
     * <p>走原版约定翻译键 {@code dimension.<命名空间>.<路径>}（lang JSON 里的键值对），
     * 没有翻译时退回“路径美化版”（下划线换成空格、首字母大写），因此任何模组的维度
     * 都能显示成一个可读名字，而不是空白或裸 ID。</p>
     *
     * @param dimension 维度 ID
     * @return 显示名组件（永不返回 {@code null}）
     */
    public static Component displayName(ResourceLocation dimension)
    {
        return Component.translatableWithFallback(translationKey(dimension), prettyPath(dimension));
    }

    /**
     * 取维度的翻译键（{@code dimension.<命名空间>.<路径>}）。
     *
     * @param dimension 维度 ID
     * @return 翻译键
     */
    public static String translationKey(ResourceLocation dimension)
    {
        return "dimension." + dimension.getNamespace() + "." + dimension.getPath();
    }

    /**
     * 没有翻译时的兜底名字：把路径里的下划线换成空格并首字母大写。
     *
     * @param dimension 维度 ID
     * @return 形如 {@code Twilight Forest} 的可读名字（多词时保持原样）
     */
    private static String prettyPath(ResourceLocation dimension)
    {
        String path = dimension.getPath().replace('_', ' ');
        if (path.isEmpty())
        {
            return dimension.toString();
        }
        return Character.toUpperCase(path.charAt(0)) + path.substring(1);
    }
}
