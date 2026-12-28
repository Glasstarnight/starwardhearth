package com.glasstarnight.starwardhearth.config;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 星引激活维度限制的纯逻辑：名单解析与「这个维度能不能激活」的判定。
 *
 * <p>拆成独立类是为了让判定与解析能被纯逻辑自测覆盖，不需要启动游戏；
 * 配置读取与缓存放在 {@link ConfigQueries}，激活入口只调用判定结果。</p>
 *
 * <p>判定语义（作者确认）：黑名单优先；白名单为空 = 不限制；只拦新的激活，
 * 已经激活的星引不受影响。</p>
 */
public final class ActivationDimensionRule
{
    private static final Logger LOGGER = LogUtils.getLogger();

    private ActivationDimensionRule() {}

    /**
     * 把配置里的维度 ID 字符串解析成维度集合。
     *
     * <p>宽松解析：单行无法识别只跳过那一行并记一条日志，不让整份配置失效
     * （手抄维度 ID 错一个字符是常见情况）。重复的维度按集合去重。</p>
     *
     * @param entries  每行一个维度 ID（如 {@code minecraft:overworld}）
     * @param listName 名单名（日志里区分白名单 / 黑名单）
     * @return 不可变的维度集合（保持输入顺序）
     */
    public static Set<ResourceLocation> parse(List<? extends String> entries, String listName)
    {
        Set<ResourceLocation> result = new LinkedHashSet<>();
        for (String entry : entries)
        {
            ResourceLocation dimension = entry == null ? null : ResourceLocation.tryParse(entry.trim());
            if (dimension == null)
            {
                LOGGER.warn("[StarwardHearth] 激活维度名单「{}」里的维度 ID \"{}\" 无法识别，已跳过",
                        listName, entry);
                continue;
            }
            result.add(dimension);
        }
        return Collections.unmodifiableSet(result);
    }

    /**
     * 判断某个维度是否允许激活新的星引。
     *
     * <p>顺序：黑名单命中直接拒绝（黑名单优先）；白名单非空时只放行名单里的维度；
     * 否则放行。两个名单都为空时等价于不限制。</p>
     *
     * @param dimension 当前维度 ID
     * @param whitelist 白名单（空集 = 不限制）
     * @param blacklist 黑名单（命中即拒绝）
     * @return 允许激活返回 {@code true}
     */
    public static boolean allows(ResourceLocation dimension, Set<ResourceLocation> whitelist,
                                 Set<ResourceLocation> blacklist)
    {
        if (blacklist.contains(dimension))
        {
            return false;
        }
        return whitelist.isEmpty() || whitelist.contains(dimension);
    }
}
