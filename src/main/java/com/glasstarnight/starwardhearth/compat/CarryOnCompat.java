package com.glasstarnight.starwardhearth.compat;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.InterModComms;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

/**
 * Carry On（搬运）软依赖桥接。
 *
 * <p>本模组不硬依赖 Carry On（mods.toml 里是可选依赖），这里只做“如果装了 Carry On，
 * 就把「锁定成员方块」加入它的搬运黑名单”的软兼容。未装 Carry On 时直接跳过，
 * 不抛异常、不影响其余功能。</p>
 *
 * <p><b>为什么用 IMC 而不是标签：</b>Carry On 1.20.1 的搬运黑名单判定最终落在
 * {@code tschipp.carryon.common.config.ListHandler#doCheck}——它先用“精确方块 ID 集合”
 * （{@code Set<String> FORBIDDEN_TILES}）做字符串比较，再查标签。而标签那条路依赖
 * {@code ListHandler#initConfigLists} 在启动早期用 {@code BuiltInRegistries.BLOCK#getTagNames()}
 * 快照“当前已注册的标签”，此时数据包标签（data 命名空间下的 tags/blocks 目录）尚未合并，
 * 所以 {@code #forge:immovable}、{@code #carryon:block_blacklist} 这类标签条目会被
 * {@code tagMap.get(...) == null} 静默丢弃——加标签对 Carry On 1.20.1 不可靠。</p>
 *
 * <p>精确 ID 则直接进 {@code FORBIDDEN_TILES} 集合，判定走 {@code Set#contains} 的纯字符串
 * 比较，完全绕开标签与快照时机问题。Carry On 官方为此提供了 IMC 通道：在
 * {@code InterModProcessEvent}（其 {@code ModBusEvents#serverLoad}）里按 method 名分发——</p>
 * <pre>{@code
 * "blacklistBlock"   -> ListHandler.addForbiddenTiles(id)
 * "blacklistEntity"  -> ListHandler.addForbiddenEntities(id)
 * "whitelistBlock"   -> ListHandler.addAllowedTiles(id)
 * "whitelistEntity"  -> ListHandler.addAllowedEntities(id)
 * "blacklistStacking"-> ListHandler.addForbiddenStacking(id)
 * "whitelistStacking"-> ListHandler.addAllowedStacking(id)
 * }</pre>
 *
 * <p>因此本类在 {@code InterModEnqueueEvent} 阶段用
 * {@code InterModComms.sendTo("carryon", "blacklistBlock", () -> id)} 把「锁定成员方块」
 * 送进黑名单，与 Carry On 自身的处理时序天然对齐。星核不在本类处理（需按状态区分，
 * 见 {@code event.CarryOnBlockHandler}）。</p>
 */
public final class CarryOnCompat {

    /** Carry On 的模组 ID。 */
    private static final String CARRYON_MOD_ID = "carryon";

    /** Carry On IMC 通道里“方块进黑名单”的方法名（见其 ModBusEvents 分发表）。 */
    private static final String IMC_BLACKLIST_BLOCK = "blacklistBlock";

    private static final Logger LOGGER = LogUtils.getLogger();

    /** 工具类，禁止实例化。 */
    private CarryOnCompat() {
    }

    /**
     * 若检测到 Carry On，则把本模组的「锁定成员方块」加入它的搬运黑名单。
     *
     * <p>调用时机必须是 {@code InterModEnqueueEvent}（IMC 的发送阶段），由主类在该事件里调用。
     * 未装 Carry On 时是空操作。</p>
     *
     * <p><b>注意：星核（star_core）不在此列。</b>星核需要“未激活可搬、已激活不可搬”的
     * 按状态区分，而 Carry On 的黑名单只按方块种类判定、区分不了 {@code activated} 状态，
     * 因此星核改由 {@code event.CarryOnBlockHandler} 在 {@code RightClickBlock} 事件里按状态
     * 拦截（见该类注释）。这里只把「锁定成员方块」整体加黑——它只在结构激活后才出现，
     * 本身即“已激活”的产物，理应始终不可搬。</p>
     */
    public static void registerBlacklist() {
        if (!ModList.get().isLoaded(CARRYON_MOD_ID)) {
            // 未安装 Carry On：什么都不做，保持纯软依赖
            return;
        }

        // 锁定成员方块（被星引化的底座 / 立柱）：按坐标记账、只在激活后存在，不可搬动
        InterModComms.sendTo(CARRYON_MOD_ID, IMC_BLACKLIST_BLOCK,
                () -> StarwardHearth.MOD_ID + ":locked_member");

        // 占星仪：空手右键要打开搜索界面，如果被 Carry On 先搬走就永远打不开界面；
        // 它本身没有状态，但作为“设备”被蹲下右键搬走不符合直觉，故整体加黑
        InterModComms.sendTo(CARRYON_MOD_ID, IMC_BLACKLIST_BLOCK,
                () -> StarwardHearth.MOD_ID + ":astrolabe");

        // 星锚：ticket 按方块坐标记账。搬运会先移除方块再放回，虽然 onRemove 会撤销旧 ticket、
        // 新位置会重新申请，但搬走期间常加载会中断；它本身就是「固定设备」，加黑更符合直觉
        InterModComms.sendTo(CARRYON_MOD_ID, IMC_BLACKLIST_BLOCK,
                () -> StarwardHearth.MOD_ID + ":star_anchor");

        LOGGER.info("[StarwardHearth] 已通过 IMC 将锁定成员方块、占星仪与星锚加入 Carry On 搬运黑名单");
    }
}
