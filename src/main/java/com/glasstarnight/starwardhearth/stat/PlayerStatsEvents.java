package com.glasstarnight.starwardhearth.stat;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.api.StarwardHearthEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 用现成的模组事件给原版统计计数：星核激活、引路星传送、风味变化。
 *
 * <p>这三个动作已经有“成功之后才发出”的只读事件（{@code StarCoreActivated} 覆盖旧存档
 * 补登记路径的排除；{@code StarTeleportCompleted} 只在结算完成后发；{@code FlavorChanged}
 * 只列真正变化的等级），监听事件比在每个成功分支里各写一次更不容易漏掉入口。
 * 其余动作（打开 / 搜索 / 解除 / 观星 / 记录 / 设引路星 / 普通、失谐与观星镜传送 / 被流星击中）
 * 没有对应事件或事件里缺必要信息，直接在成功分支里调用 {@link ModStats}。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PlayerStatsEvents {

    /** 工具类，禁止实例化。 */
    private PlayerStatsEvents() {
    }

    /**
     * 星核成功激活：只算有具体触发玩家的一次，旧存档补登记不发本事件。
     *
     * @param event 激活事件
     */
    @SubscribeEvent
    public static void onStarCoreActivated(StarwardHearthEvents.StarCoreActivated event) {
        if (event.actor() instanceof ServerPlayer player) {
            ModStats.award(player, ModStats.STAR_CORE_ACTIVATED);
        }
    }

    /**
     * 引路星传送成功：普通 / 失谐 / 观星镜传送由 {@code StarTeleportHandler#travel} 直接计数，
     * 这里只接引路星这一种（它不走 {@code travel}，也没有失谐判定）。
     *
     * @param event 传送完成事件
     */
    @SubscribeEvent
    public static void onTeleportCompleted(StarwardHearthEvents.StarTeleportCompleted event) {
        if (event.kind() == StarwardHearthEvents.StarTeleportCompleted.Kind.GUIDING_STAR) {
            ModStats.award(event.player(), ModStats.TELEPORT_GUIDING);
        }
    }

    /**
     * 风味变化：按「附加 / 升级 / 剥离」拆开计数。
     *
     * <p>口径：同一风味在一次操作中从 0 升到 N 级，第一级算附加，后面 N-1 级算升级；
     * 已有风味继续升高，差值全算升级；降级按降低的级数算剥离。命令改写（
     * {@code Source.COMMAND}）与命令入口拿不到玩家（{@code actor} 为空）的不计入玩家统计。</p>
     *
     * @param event 风味变化事件
     */
    @SubscribeEvent
    public static void onFlavorChanged(StarwardHearthEvents.FlavorChanged event) {
        if (event.source() == StarwardHearthEvents.FlavorChanged.Source.COMMAND
                || !(event.actor() instanceof ServerPlayer player)) {
            return;
        }
        int attached = 0;
        int upgraded = 0;
        int stripped = 0;
        for (StarwardHearthEvents.FlavorChanged.Change change : event.changes()) {
            FlavorStatDelta.Counts counts = FlavorStatDelta.of(change.oldLevel(), change.newLevel());
            attached += counts.attached();
            upgraded += counts.upgraded();
            stripped += counts.stripped();
        }
        ModStats.award(player, ModStats.FLAVOR_ATTACHED, attached);
        ModStats.award(player, ModStats.FLAVOR_UPGRADED, upgraded);
        ModStats.award(player, ModStats.FLAVOR_STRIPPED, stripped);
    }
}
