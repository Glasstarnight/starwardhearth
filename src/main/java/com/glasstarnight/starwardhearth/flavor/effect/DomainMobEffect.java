package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorText;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * 领域内**不生成指定的生物**（按实体类型或生物类别）。
 *
 * <p><b>语义是“额外拦”</b>：它在配置的刷怪抑制规则之上追加，不替换。所以
 * 「领域内不刷动物」只需写 {@code "categories": ["creature"]}，不必先把
 * {@code domain_spawn} 关掉再重新打开。</p>
 *
 * <p>只拦自然生成 / 区块生成 / 刷怪笼（与 {@code DomainHandler} 现有的生成原因
 * 过滤一致）；刷怪蛋、繁殖、命令召唤不受影响。</p>
 *
 * <p>属于<b>位置面</b>：与领域绑定。多个风味之间取并集。</p>
 *
 * <p><b>{@code only = true} 是反向用法</b>：「领域内**只**允许生成点名的生物」。
 * 它是刷怪塔 / 竞技场的直接需求，也天然是一条负面风味（把领域变成只产怪的地方）。
 * 白名单与黑名单同时存在时两条都生效（白名单只放行点名的，黑名单再从那几个里剔掉点名的）。</p>
 *
 * @param text       展示文本
 * @param positive   是否正面
 * @param mobs       实体类型 ID（如 {@code minecraft:zombie}）
 * @param categories 生物类别名（如 {@code monster} / {@code creature}）
 * @param only       {@code true} = 白名单（只允许），{@code false} = 黑名单（额外拦）
 */
public record DomainMobEffect(FlavorText text, boolean positive,
                              List<ResourceLocation> mobs, List<String> categories, boolean only)
        implements FlavorEffect {

    /**
     * 规范化构造：列表不可变。
     *
     * @param text       展示文本
     * @param positive   是否正面
     * @param mobs       实体类型 ID
     * @param categories 生物类别名
     * @param only       是否白名单
     */
    public DomainMobEffect {
        mobs = List.copyOf(mobs);
        categories = List.copyOf(categories);
    }

    /**
     * 兼容旧调用点：不写 {@code only} 时按黑名单处理。
     *
     * @param text       展示文本
     * @param positive   是否正面
     * @param mobs       实体类型 ID
     * @param categories 生物类别名
     */
    public DomainMobEffect(FlavorText text, boolean positive,
                           List<ResourceLocation> mobs, List<String> categories) {
        this(text, positive, mobs, categories, false);
    }

    /** @return 数据包里的原语名 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.DOMAIN_MOB;
    }

    /** @return 列表型效果，不追加等级符号 */
    @Override
    public boolean scalesWithLevel() {
        return false;
    }

    /** 把实体类型与类别分别写进位置面累加器（黑名单或白名单）。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        for (ResourceLocation mob : mobs) {
            if (only) {
                merger.onlyMob(mob);
            } else {
                merger.blockMob(mob);
            }
        }
        for (String category : categories) {
            if (only) {
                merger.onlyCategory(category);
            } else {
                merger.blockCategory(category);
            }
        }
    }
}
