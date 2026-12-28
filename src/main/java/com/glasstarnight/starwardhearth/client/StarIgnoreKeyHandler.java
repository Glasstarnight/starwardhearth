package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.glasstarnight.starwardhearth.network.SetStarIgnoredMessage;
import com.glasstarnight.starwardhearth.star.StarKey;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 观星模式里“个人忽略 / 取消忽略”的按键处理（仅客户端）。
 *
 * <p>观星时左键（长按传送）、右键（多星维度下切换星维度）、蹲下（退出）都已被占用，所以这个操作
 * 走键盘：准星指着一颗星时按 {@link ModKeyMappings#IGNORE_STAR}（默认 {@code I}），
 * 已灰显的再按一次即取消。非观星状态、或准星没有星时不做事。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StarIgnoreKeyHandler {

    /** 工具类，禁止实例化。 */
    private StarIgnoreKeyHandler() {
    }

    /**
     * 每个客户端 tick 检查一次按键（只在结束阶段处理）。
     *
     * @param event 客户端 tick 事件
     */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        // 把队列里积压的点击全部取出：只关心“这期间有没有按过”
        boolean pressed = false;
        while (ModKeyMappings.IGNORE_STAR.consumeClick()) {
            pressed = true;
        }
        if (!pressed) {
            return;
        }
        // 只在观星模式里生效：普通画面下按 I 不该有任何副作用
        if (!StargazingClient.isActive()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.screen != null) {
            return;
        }
        StarPickClient.ScreenStar hovered = StarPickClient.hovered();
        if (hovered == null) {
            return;
        }
        StarKey star = hovered.star();
        boolean ignored = ClientStarCache.isIgnored(star);
        // 提示由服务端统一发（右键恢复与 I 键共用同一条），这里只发包
        ModNetwork.sendToServer(new SetStarIgnoredMessage(star.id(),
                ignored ? SetStarIgnoredMessage.Action.UNIGNORE : SetStarIgnoredMessage.Action.IGNORE));
    }
}
