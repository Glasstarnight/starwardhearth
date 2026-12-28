package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.item.ModItems;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.glasstarnight.starwardhearth.network.StargazeEnterMessage;
import com.glasstarnight.starwardhearth.stargazing.StargazeEntryRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 观星模式下的鼠标键屏蔽与「抬头右键」入口。
 *
 * <p><b>未观星时</b>：站在已激活星核上、抬头过阈值、不蹲下时，右键直接进入观星——
 * 这是新的观星入口（判定见 {@link StargazeEntryRules}；星影球渲染已关闭，不再要求它可见）。
 * 这一记右键的「使用物品」语义会被
 * 取消，因此手持方块不会被放出去、手持食物也不会被吃掉；条件不满足时完全不干涉原版。</p>
 *
 * <p><b>观星期间</b>：左键被借去“长按选星”，如果不管它，原版会开始挖掘玩家脚下的
 * 星核（站台被挖掉，观星直接结束）。这里做两层保护：</p>
 * <ol>
 *     <li>取消左键的交互语义（{@link InputEvent.InteractionKeyMappingTriggered}
 *         与 {@link PlayerInteractEvent.LeftClickBlock}），不挥臂、不攻击、不起手挖掘；</li>
 *     <li>每个客户端 tick 把 {@code keyAttack} 强制抬起，原版“按住持续挖掘”的
 *         分支不会再被触发。真实的物理按键状态由 {@link StarPickClient} 直接读
 *         GLFW，所以长按判定不受影响。</li>
 * </ol>
 *
 * <p><b>右键</b>在观星期间被借去“切换星维度”（仅多星维度；{@link StargazingClient#cycleSky()} 每 tick
 * 读物理右键的按下沿）。这里同时取消右键的使用语义，避免看着天空时误吃东西 / 误放方块，
 * 也避免同一记右键又走一遍星核交互（改名请求、重复进入观星）。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StargazingInputHandler {

    /** 工具类，禁止实例化。 */
    private StargazingInputHandler() {
    }

    /**
     * 取消观星期间的左键攻击与右键使用语义；未观星时处理「抬头右键进入观星」这一新入口。
     *
     * @param event 交互键触发事件
     */
    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!StargazingClient.isActive()) {
            // 未观星：抬头右键是新的观星入口。取消这次「使用物品」的语义，
            // 于是手持方块不会被放出去、手持食物也不会被吃掉——「不给放」就落在这里。
            // 条件不满足时完全不干涉，原版照常使用物品 / 放置方块。
            if (event.isUseItem() && tryEnterStargazing()) {
                event.setCanceled(true);
                event.setSwingHand(false);
            }
            return;
        }
        if (event.isAttack()) {
            event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }
        // 右键：星维度切换由 StargazingClient 直接读物理右键完成，这里只负责
        // 不让这记右键再触发物品 / 方块的使用（观星时看的是天空，误吃食物、误放方块都很突兀）
        if (event.isUseItem() && !holdingGuideBook()) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    /**
     * 尝试从「抬头右键」进入观星。
     *
     * <p><b>三条条件</b>（站星核上 + 抬头过阈值 + 不蹲下）全部交给
     * {@link StargazeEntryRules#canEnter}，与服务端的进度校验共用同一份规则。
     * 星影球渲染已关闭（暂不对外开放），入口不再要求星影球可见。</p>
     *
     * <p>进入后补发一条 {@link StargazeEnterMessage}：服务端读不到客户端姿态，只有靠这条包
     * 把「首次观星」进度补上；观星状态本身仍留在客户端，不等服务端回包。</p>
     *
     * @return 真的进入了观星返回 {@code true}
     */
    private static boolean tryEnterStargazing() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return false;
        }
        BlockPos corePos = StargazeEntryRules.coreUnderFoot(player);
        if (corePos == null || !StargazeEntryRules.canEnter(player, player.level(), corePos)) {
            return false;
        }
        StargazingClient.enter(corePos);
        ModNetwork.sendToServer(new StargazeEnterMessage());
        return true;
    }

    /**
     * 观星时主手是否拿着星引手记。
     *
     * <p>手记是"查资料"的道具，观星途中翻书不应该强制退出观星（GuideBookDesign 待定项
     * 的结论是**允许**）。因此只对这一种物品放行右键的使用语义——其它物品照旧被拦下，
     * 不会出现观星时误吃东西 / 误放方块；同时 {@link StargazingClient} 在手持手记时
     * 也不再把这次右键当成"切换星维度"，两者不会同时发生。</p>
     *
     * @return 主手拿着星引手记返回 {@code true}
     */
    private static boolean holdingGuideBook() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null
                && minecraft.player.getMainHandItem().is(ModItems.GUIDE_BOOK.get());
    }

    /**
     * 取消观星期间对左键方块的交互（防止起手挖掘）。
     *
     * @param event 左键方块事件
     */
    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (StargazingClient.isActive()) {
            event.setCanceled(true);
        }
    }

    /**
     * 每个客户端 tick 抬起 attack 键，阻止“按住持续挖掘”。
     *
     * @param event 客户端 tick 事件
     */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !StargazingClient.isActive()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options != null) {
            minecraft.options.keyAttack.setDown(false);
        }
    }
}
