package com.glasstarnight.starwardhearth.tag;

import com.glasstarnight.starwardhearth.StarwardHearth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

/**
 * 本模组的方块标签定义。
 *
 * <p>参考车万女仆祭坛的做法：结构允许的方块用标签描述，
 * 玩家替换成同类方块也能搭出来，而不是把方块 ID 写死在代码里。</p>
 */
public final class ModBlockTags {

    /**
     * “结构基座”标签：可以放在星核正下方充当基座的方块。
     *
     * <p>默认包含钻石块，数据文件见
     * {@code data/starwardhearth/tags/blocks/structure_base.json}。</p>
     */
    public static final TagKey<Block> STRUCTURE_BASE =
            BlockTags.create(new ResourceLocation(StarwardHearth.MOD_ID, "structure_base"));

    /**
     * “祭坛立柱”标签：可以放在祭坛顶部四角充当立柱的方块。
     *
     * <p>默认包含钻石块，数据文件见
     * {@code data/starwardhearth/tags/blocks/altar_pillar.json}。与
     * {@link #STRUCTURE_BASE} 分组，区分「底座」与「立柱」两种部件。</p>
     */
    public static final TagKey<Block> ALTAR_PILLAR =
            BlockTags.create(new ResourceLocation(StarwardHearth.MOD_ID, "altar_pillar"));

    /** 工具类，禁止实例化。 */
    private ModBlockTags() {
    }
}
