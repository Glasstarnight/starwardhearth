package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.star.GuidingStarEntry;
import com.glasstarnight.starwardhearth.star.StarKey;
import com.glasstarnight.starwardhearth.teleport.LandingMode;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 客户端引路星缓存：保存服务端最近一次下发的**自己那颗**引路星。
 *
 * <p><b>为什么不塞进 {@link ClientStarCache}</b>：那份缓存是“服务端星引注册表的镜像”，
 * 条目类型是 {@code StarEntry}（带拥有者、公有私有、星引等级），后台还有一整套可见性过滤；
 * 引路星既不是方块也不是星核，硬塞进去会让渲染、名字、选星三处都要开始判类型。独立一份缓存
 * 反而更干净：渲染器把引路星当成“额外的一颗星”追加，选中时照常发 {@code StarTeleportMessage}
 * ——服务端凭它自己的 UUID 就能认出这是引路星。</p>
 *
 * <p>缓存被 {@code SyncGuidingStarMessage} 整份替换：生成 / 顶替引路星、登录、换维度时都会收到，
 * 因此客户端永远只有服务端此刻承认的那一颗。</p>
 */
public final class ClientGuidingStar {

    /** 当前引路星；没有时为 {@code null}。 */
    @Nullable
    private static GuidingStarEntry entry;

    /** 缓存版本号：每次 accept / clear 自增，供客户端派生缓存判断失效。 */
    private static int revision;

    /** 工具类，禁止实例化。 */
    private ClientGuidingStar() {
    }

    /**
     * 接收服务端下发的引路星（由 {@code SyncGuidingStarMessage} 在客户端主线程调用）。
     *
     * <p>网络包里不含玩家名与生成时间，这里填占位值——它们只用于服务端日志，客户端不需要。</p>
     *
     * @param id        引路星身份
     * @param dimension 目标维度
     * @param pos       目标坐标
     * @param kind      搜索目标类型
     * @param targetId  搜索目标 ID
     * @param mode      落点方式
     */
    public static void accept(UUID id, ResourceLocation dimension, BlockPos pos,
                              SearchKind kind, ResourceLocation targetId, LandingMode mode) {
        entry = new GuidingStarEntry(id, dimension, pos, kind, targetId, mode, "", 0L);
        revision++;
    }

    /**
     * 清空缓存（服务端说“现在没有引路星”，或退出世界时调用）。
     */
    public static void clear() {
        entry = null;
        revision++;
    }

    /**
     * 当前引路星缓存的版本号。
     *
     * @return 每次 accept / clear 自增的版本号
     */
    public static int revision() {
        return revision;
    }

    /**
     * 当前引路星的星星标识（身份 + 维度 + 坐标）。
     *
     * @return 标识；没有引路星时为 {@code null}
     */
    @Nullable
    public static StarKey key() {
        return entry == null ? null : entry.starKey();
    }

    /**
     * 当前引路星的落点方式（仅用于提示 / 调试，传送判定在服务端）。
     *
     * @return 落点方式；没有引路星时为 {@code null}
     */
    @Nullable
    public static LandingMode mode() {
        return entry == null ? null : entry.mode();
    }

    /**
     * 当前引路星的目标坐标（占星仪界面用它判断“这条坐标已经设过了”）。
     *
     * @return 目标坐标；没有引路星时为 {@code null}
     */
    @Nullable
    public static BlockPos pos() {
        return entry == null ? null : entry.pos();
    }

    /**
     * 判断某条“已发现记录”是否**就是**当前这颗引路星。
     *
     * <p>只比坐标不够：同一坐标可能来自不同维度 / 不同目标。四个字段全对上才算同一颗，
     * 这样占星仪右栏换选一条别的记录时，“已设为引路星”的按钮会自动恢复可点。</p>
     *
     * @param dimension 记录所在维度
     * @param pos       记录坐标
     * @param kind      记录类型（结构 / 群系）
     * @param targetId  记录对应的搜索目标 ID
     * @return 是当前引路星返回 {@code true}
     */
    public static boolean matches(ResourceLocation dimension, BlockPos pos,
                                  SearchKind kind, ResourceLocation targetId) {
        return entry != null
                && entry.dimension().equals(dimension)
                && entry.pos().equals(pos)
                && entry.kind() == SearchKind.orDefault(kind)
                && entry.targetId().equals(targetId);
    }

    /**
     * 判断某个星星标识是不是引路星。
     *
     * <p>名字标签与渲染都靠它区分“普通星星 / 引路星”，避免主世界同坐标的两颗星串名。</p>
     *
     * @param star 星星标识
     * @return 是引路星返回 {@code true}
     */
    public static boolean isGuiding(StarKey star) {
        return entry != null && entry.starKey().equals(star);
    }

    /**
     * 引路星的显示名（“引路星：村庄”）。
     *
     * @return 显示名；没有引路星时为 {@code null}
     */
    @Nullable
    public static Component displayName() {
        return entry == null ? null : entry.displayName();
    }

    /**
     * 按星星标识取显示名：是引路星就返回引路星名字，否则返回 {@code null}。
     *
     * <p>给名字标签渲染器用：它先查普通星空缓存，查不到时再问这里。</p>
     *
     * @param star 星星标识
     * @return 显示名；不是引路星时为 {@code null}
     */
    @Nullable
    public static Component displayNameOf(StarKey star) {
        return isGuiding(star) ? entry.displayName() : null;
    }
}
