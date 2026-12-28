package com.glasstarnight.starwardhearth.star;

import com.glasstarnight.starwardhearth.search.AstrolabeSearchService;
import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.teleport.LandingMode;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;
import java.util.UUID;

/**
 * 一颗**引路星**：占星仪搜到的一条“已发现坐标”被玩家指定为“我要去那里”之后形成的观星目标。
 *
 * <p>引路星不是星核、也不是星引：它**没有方块实体**，只是一条服务端记录（{@link GuidingStarData}）。
 * 但它在观星里的表现与一颗星星一致（可以被准星选中、长按传送），因此这里给它一个
 * **稳定的 {@link #id}**——客户端选中它后照常发 {@code StarTeleportMessage}（一个 {@link StarKey}），
 * 服务端凭这个 id 把它与“真正的星核”区分开。</p>
 *
 * <p><b>每人同时只保留一颗</b>：选择新的引路星会直接顶替旧的（{@link GuidingStarData#set}
 * 返回是否发生了顶替）。id 由服务端随机生成，顶替后旧 id 立即失效，客户端缓存也会被整份覆盖，
 * 不会出现“旧引路星还能被选中传送”的窗口。</p>
 *
 * <p>{@code kind + targetId + pos} 是“它到底指向哪条发现记录”，用于显示名与日志；
 * {@code mode} 是这颗引路星自己的落点方式（生成时在占星仪界面选定）。</p>
 *
 * @param id         引路星唯一身份（随机 UUID；顶替即换新）
 * @param dimension  目标所在维度
 * @param pos        占星仪搜到的命中坐标
 * @param kind       搜索目标类型（结构 / 群系）
 * @param targetId   搜索目标 ID（结构集合 / 群系）
 * @param mode       落点方式（触地 / 高空）
 * @param playerName 生成它的玩家名（日志与提示用）
 * @param gameTime   生成时的游戏时间
 */
public record GuidingStarEntry(UUID id, ResourceLocation dimension, BlockPos pos,
                               SearchKind kind, ResourceLocation targetId, LandingMode mode,
                               String playerName, long gameTime) {

    /** 观星界面上显示的名字翻译键：参数为搜索目标的显示名。 */
    public static final String NAME_KEY = "hud.starwardhearth.guiding_star.name";

    /**
     * 规范化构造：坐标转不可变副本，类型 / 模式空值兜底。
     */
    public GuidingStarEntry {
        id = Objects.requireNonNull(id, "id");
        dimension = Objects.requireNonNull(dimension, "dimension");
        pos = Objects.requireNonNull(pos, "pos").immutable();
        kind = SearchKind.orDefault(kind);
        targetId = Objects.requireNonNull(targetId, "targetId");
        mode = LandingMode.orDefault(mode);
        playerName = playerName == null ? "" : playerName;
    }

    /**
     * 把引路星包装成观星 / 传送链路认识的 {@link StarKey}。
     *
     * <p>身份用引路星自己的 id（不是坐标），这样顶替后旧选择自然失效；维度 + 坐标负责
     * 渲染投影与落点搜索。</p>
     *
     * @return 星星标识
     */
    public StarKey starKey() {
        return new StarKey(id, dimension, pos);
    }

    /**
     * 目标本身的显示名（“村庄”“平原”）。
     *
     * <p>观星里显示“引路星：村庄”，抵达提示则只说“村庄”——两者共用同一个目标翻译键，
     * 但不要互相套娃（否则会变成“已抵达引路星：引路星：村庄”）。</p>
     *
     * @return 目标显示名组件
     */
    public Component targetName() {
        return Component.translatable(AstrolabeSearchService.displayNameKey(kind, targetId));
    }

    /**
     * 显示名（“引路星：村庄”）。
     *
     * <p>目标名走占星仪那套翻译键（结构与群系同源），客户端按自己的语言现场拼装。</p>
     *
     * @return 显示名组件
     */
    public Component displayName() {
        return Component.translatable(NAME_KEY, targetName());
    }
}
