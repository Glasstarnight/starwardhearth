package com.glasstarnight.starwardhearth.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** 公有 / 私有权限域的默认常量与配置项定义。
 *
 * <p>由 {@code Config} 用共享 Builder 按 {@link #define} 的顺序装配，
 * 默认常量随域一起放在这里；运行时读取仍走 {@code Config} 的静态字段与 setter。</p>
 */
public final class ConfigOwnership
{
    private ConfigOwnership() {}

    /*
     * ======================== 公有 / 私有权限 ========================
     * 星引激活时默认私有（只有所有者与“记录过”它的玩家可见可用），所有者可在改名界面里
     * 公有化。下面两个开关控制“谁能改名 / 谁能切换公有私有”，默认都只允许所有者——
     * 与 Waystones 路径点的 owner 权限一致；关闭后则退回“任何玩家都能操作”的宽松模式。
     * 均为服务端权威配置。
     */

    /** 默认仅所有者能给星引改名（关闭后任何玩家都能改别人星星的名字）。 */
    public static final boolean DEFAULT_RENAME_OWNER_ONLY = true;

    /** 默认仅所有者能切换星引的公有 / 私有（关闭后任何玩家都能把别人的星引公有化）。 */
    public static final boolean DEFAULT_SHARE_OWNER_ONLY = true;

    /**
     * 默认**不**限制破坏者（{@code false}）：开箱即用的行为与原版一致，谁来都能拆。
     *
     * <p>玩家 / 服主自己把这个开关打开。</p>
     */
    public static final boolean DEFAULT_BREAK_OWNER_ONLY = false;

    /** 是否仅所有者能给星引改名。 */
    public static ForgeConfigSpec.BooleanValue RENAME_OWNER_ONLY;

    /** 是否仅所有者能切换星引的公有 / 私有。 */
    public static ForgeConfigSpec.BooleanValue SHARE_OWNER_ONLY;

    /**
     * 是否仅拥有者能在生存模式下破坏星核。
     *
     * <p>与 Waystones 的“只有主人能拆石碑”同路数：星核是玩家资产（携带星星信息、可被精准采集
     * 搬走），开启后不让路人随手拆掉。**默认关闭**——开箱即用的行为与原版一致，谁来都能拆；
     * 这是可选的服规，由玩家 / 服主自己打开。</p>
     *
     * <p><b>创造模式永远无视此限制</b>：服主 / 建造者要能直接清掉摆错的星核，否则连调试都要
     * 先换回生存。</p>
     */
    public static ForgeConfigSpec.BooleanValue BREAK_OWNER_ONLY;

    /**
     * 用共享 Builder 定义公有 / 私有权限域的全部配置项；调用顺序即 toml 里的输出顺序。
     *
     * @param builder Config 的共享 Builder
     */
    public static void define(ForgeConfigSpec.Builder builder)
    {
        RENAME_OWNER_ONLY = builder
            .comment("是否仅星引的所有者能给它的星星改名（服务端读取）。关闭后任何玩家都能改别人星星的名字")
            .define("stargazing.renameOwnerOnly", DEFAULT_RENAME_OWNER_ONLY);

        SHARE_OWNER_ONLY = builder
            .comment("是否仅星引的所有者能切换它的公有 / 私有状态（服务端读取）。关闭后任何玩家都能把别人的星引公有化")
            .define("stargazing.shareOwnerOnly", DEFAULT_SHARE_OWNER_ONLY);

        BREAK_OWNER_ONLY = builder
            .comment("是否仅星核的拥有者能在生存模式下破坏它（服务端读取，默认关闭 = 谁都能拆）。",
                    "创造模式无视此限制，可直接破坏。星核的拥有者在放置时确定",
                    "（用精准采集搬走的星核，谁放下谁就是新拥有者）")
            .define("stargazing.breakOwnerOnly", DEFAULT_BREAK_OWNER_ONLY);
    }
}
