package com.glasstarnight.starwardhearth.bridge;

import com.glasstarnight.starwardhearth.api.StarView;
import com.glasstarnight.starwardhearth.star.StarEntry;
import net.minecraft.resources.ResourceLocation;

/**
 * 把内部的星星档案 {@link StarEntry} 转成公开只读视图 {@link StarView}。
 *
 * <p>放在内部桥里：公开 API 包不能引用 {@code star.StarEntry}；内部字段怎么存、
 * 旧存档怎么兜底都不影响查询结果。</p>
 */
public final class StarViews {

    /** 工具类，禁止实例化。 */
    private StarViews() {
    }

    /**
     * @param dimension     星星所在维度
     * @param entry         内部档案
     * @param domainEnabled 领域当前是否开启
     * @return 公开视图
     */
    public static StarView of(ResourceLocation dimension, StarEntry entry, boolean domainEnabled) {
        return new StarView(dimension, entry.id(), entry.pos(), entry.owner(), entry.ownerUuid(),
                entry.customName(), entry.level(), entry.publicFlag(), entry.flavors(), domainEnabled);
    }
}
