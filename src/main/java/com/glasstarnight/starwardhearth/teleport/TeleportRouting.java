package com.glasstarnight.starwardhearth.teleport;

import com.glasstarnight.starwardhearth.star.GuidingStarEntry;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 观星传送请求的**分流判定**：这次请求指向的到底是不是「发送者本人的引路星」。
 *
 * <p><b>为什么必须分流</b>：客户端发来的只有一个 {@code StarKey}（身份 + 维度 + 坐标），
 * 而引路星不是星核、不在星引注册表里。若直接走普通星核校验，引路星一定会被注册表检查
 * 判成「星引已失联」——所以要在校验链之前先认出它。</p>
 *
 * <p><b>为什么单独抽成一个类</b>：这段判定原先内联在 {@link StarTeleportHandler#attempt} 里，
 * 依赖 {@code ServerPlayer} / {@code ServerLevel}，纯逻辑自测碰不到，只能靠实机清单。
 * 判定本身只用到「本人记录」与「请求身份」两个值，抽成无 {@code Level} / {@code Player}
 * 依赖的纯函数后，命中 / 没有引路星 / 身份不匹配三条分支都能进 {@code Selftest}。</p>
 *
 * <p><b>为什么只比对发送者自己的记录</b>：{@code own} 由调用方用请求者的 UUID 查表得到，
 * 而不是拿请求里的身份去全表搜。这样即使客户端伪造了别人的引路星 id，比对也不成立，
 * 只会掉回普通星核分支被校验链拒绝——伪造不会获得任何额外路径。</p>
 */
public final class TeleportRouting {

    /** 工具类，禁止实例化。 */
    private TeleportRouting() {
    }

    /**
     * 从「发送者本人的引路星记录」中选出这次请求要用的那一条。
     *
     * <p>返回记录本身而不是布尔值：命中时调用方紧接着就要把它交给引路星传送，
     * 返回 {@code own} 可以省掉一次查表，也避免两处各自判断「身份是否一致」。</p>
     *
     * @param own            发送者自己的引路星记录（没有则为 {@code null}，由调用方查表得到）
     * @param requestedStarId 传送请求里的星星身份
     * @return 身份吻合时返回 {@code own}；没有记录或身份不匹配时返回 {@code null}
     */
    @Nullable
    public static GuidingStarEntry selectGuidingStar(@Nullable GuidingStarEntry own, UUID requestedStarId) {
        return own != null && own.id().equals(requestedStarId) ? own : null;
    }
}
