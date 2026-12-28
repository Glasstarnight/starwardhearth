package com.glasstarnight.starwardhearth.api;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * 给附属模组的公开查询入口。
 *
 * <p>本类只做转发：真正的实现由主模组在启动时通过 {@link #install(Lookup)} 注入，
 * 从而本包的公开签名不引用任何内部类型。附属模组只应依赖本类声明的查询方法，
 * 不要直接依赖主模组的内部实现。所有方法都必须在服务端主线程调用
 * （与服务端事件/主模组处理同一线程）。</p>
 */
public final class StarwardHearthApi {

    /** API 主版本：接口有不兼容变化时递增，供附属在启动时自检。 */
    public static final int API_VERSION = 2;

    /**
     * 主模组注入的查询实现接口（仅主模组实现与安装）。
     */
    public interface Lookup {

        /**
         * 查询某个方块坐标命中的全部领域。
         *
         * @param level 服务端维度
         * @param pos   方块坐标
         * @return 领域上下文列表；不在任何领域里时为空列表
         */
        List<DomainContext> domainsAt(ServerLevel level, BlockPos pos);

        /**
         * 判断某个方块坐标是否被任意领域覆盖。
         *
         * @param level 服务端维度
         * @param pos   方块坐标
         * @return 在任意领域里返回 {@code true}
         */
        boolean inDomain(ServerLevel level, BlockPos pos);

        /**
         * 查询某个位置合并后的位置面规则视图。
         *
         * <p>这是该坐标周围<b>多个领域叠加后</b>的规则（包括外部资源合并值）；星核悬停框的
         * 净结果则是<b>单颗星核自己风味</b>的合并值，两者口径不同、数值可以不同。
         * 实际执行请以这里（或领域事件里的规则）为准。</p>
         *
         * @param level 服务端维度
         * @param pos   方块坐标
         * @return 合并规则视图；不在任何领域里时为 {@code null}
         */
        @Nullable
        DomainRuleView rulesAt(ServerLevel level, BlockPos pos);

        /**
         * 查询某个维度里对指定玩家可见的星核。
         *
         * @param viewer    查看者
         * @param dimension 目标维度
         * @return 可见星核视图列表；不可见或没有时为空列表
         */
        List<StarView> visibleStars(ServerPlayer viewer, ResourceLocation dimension);

        /**
         * 查询对指定玩家可见的全部星核（跨维度）。
         *
         * @param viewer 查看者
         * @return 可见星核视图列表；没有时为空列表
         */
        List<StarView> visibleStars(ServerPlayer viewer);

        /**
         * 按身份查询一颗对指定玩家可见的星核。
         *
         * @param viewer 查看者
         * @param id     星核身份
         * @return 可见时返回视图；不存在、不可见或被个人隐藏时返回 {@code null}
         */
        @Nullable
        StarView star(ServerPlayer viewer, UUID id);
    }

    /** 主模组注入的查询实现；未安装时（独立测试 / 主模组未启动）查询会抛异常。 */
    @Nullable
    private static volatile Lookup lookup;

    /** 工具类，禁止实例化。 */
    private StarwardHearthApi() {
    }

    /**
     * 安装主模组查询实现（仅主模组启动时调用）。
     *
     * <p>重复安装会被拒绝，防止第三者把查询入口指向别处；必须在主模组构造阶段、任何附属
     * 使用 API 之前调用。</p>
     *
     * @param implementation 查询实现
     * @throws IllegalArgumentException 实现为 {@code null}
     * @throws IllegalStateException    已经安装过
     */
    public static synchronized void install(Lookup implementation) {
        if (implementation == null) {
            throw new IllegalArgumentException("查询实现不能为 null");
        }
        if (lookup != null) {
            throw new IllegalStateException("StarwardHearth API 已经安装");
        }
        lookup = implementation;
    }

    /**
     * 取已安装的查询实现；未安装时给出明确错误而不是 NPE。
     *
     * @return 查询实现
     */
    private static Lookup lookup() {
        Lookup current = lookup;
        if (current == null) {
            throw new IllegalStateException("StarwardHearth API 尚未安装：主模组未启动或初始化顺序错误");
        }
        return current;
    }

    /**
     * 查询某个方块坐标命中的全部领域。
     *
     * @param level 服务端维度
     * @param pos   方块坐标
     * @return 领域上下文列表；不在任何领域里时为空列表
     */
    public static List<DomainContext> domainsAt(ServerLevel level, BlockPos pos) {
        return lookup().domainsAt(level, pos);
    }

    /**
     * 查询某个实体脚下的全部领域。
     *
     * @param entity 实体
     * @return 领域上下文列表；不在任何领域里时为空列表
     */
    public static List<DomainContext> domainsAt(Entity entity) {
        if (!(entity.level() instanceof ServerLevel level)) {
            return List.of();
        }
        return domainsAt(level, entity.blockPosition());
    }

    /**
     * 查询某名服务端玩家所在位置的全部领域。
     *
     * @param player 服务端玩家
     * @return 领域上下文列表；不在任何领域里时为空列表
     */
    public static List<DomainContext> domainsAt(ServerPlayer player) {
        return domainsAt(player.serverLevel(), player.blockPosition());
    }

    /**
     * 判断某个方块坐标是否被任意领域覆盖。
     *
     * @param level 服务端维度
     * @param pos   方块坐标
     * @return 在任意领域里返回 {@code true}
     */
    public static boolean inDomain(ServerLevel level, BlockPos pos) {
        return lookup().inDomain(level, pos);
    }

    /**
     * 查询某个位置合并后的位置面规则视图。
     *
     * <p>这是该坐标周围<b>多个领域叠加后</b>的规则（包括外部资源合并值）；星核悬停框的
     * 净结果则是<b>单颗星核自己风味</b>的合并值，两者口径不同、数值可以不同。
     * 实际执行请以这里（或领域事件里的规则）为准。</p>
     *
     * @param level 服务端维度
     * @param pos   方块坐标
     * @return 合并规则视图；不在任何领域里时为 {@code null}
     */
    @Nullable
    public static DomainRuleView rulesAt(ServerLevel level, BlockPos pos) {
        return lookup().rulesAt(level, pos);
    }

    /**
     * 查询某个维度里对指定玩家可见的星核。
     *
     * <p>可见性沿用主模组星空同步的规则：公有、自己是所有者、或已经记录过；个人隐藏的星核
     * 不返回。调用方只能用传入的玩家作为视角，没有“全服全量”重载。</p>
     *
     * @param viewer    查看者
     * @param dimension 目标维度
     * @return 可见星核视图列表；不可见或没有时为空列表
     */
    public static List<StarView> visibleStars(ServerPlayer viewer, ResourceLocation dimension) {
        return lookup().visibleStars(viewer, dimension);
    }

    /**
     * 查询对指定玩家可见的全部星核（跨维度）。
     *
     * @param viewer 查看者
     * @return 可见星核视图列表；没有时为空列表
     */
    public static List<StarView> visibleStars(ServerPlayer viewer) {
        return lookup().visibleStars(viewer);
    }

    /**
     * 按身份查询一颗对指定玩家可见的星核。
     *
     * @param viewer 查看者
     * @param id     星核身份
     * @return 可见时返回视图；不存在、不可见或被个人隐藏时返回 {@code null}
     */
    @Nullable
    public static StarView star(ServerPlayer viewer, UUID id) {
        return lookup().star(viewer, id);
    }
}
