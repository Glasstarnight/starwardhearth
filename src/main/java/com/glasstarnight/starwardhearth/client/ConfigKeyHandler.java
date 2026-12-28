package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.client.config.StarwardConfigScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 配置界面的键位处理（仅客户端）。
 *
 * <p>三条规则，都是为了“别在错误的时机弹界面”：</p>
 * <ol>
 *     <li>只在世界里、且当前没有任何界面（{@code screen == null}）时打开；标题界面 / 暂停菜单里
 *         请走“模组 → 配置”。</li>
 *     <li>观星模式中不打开：观星时左键被 {@link StarPickClient} 借去长按选星，界面里点一下按钮
 *         就可能把玩家传送走，必须先离开星核。这里给一句动作栏提示而不是静默忽略。</li>
 *     <li>队列里的点击一次性吃干净（{@code while (consumeClick())}），连点两下不会残留一次待处理。</li>
 * </ol>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ConfigKeyHandler
{
    /** 工具类，禁止实例化。 */
    private ConfigKeyHandler() {
    }

    /**
     * 每个客户端 tick 检查一次按键（只在结束阶段处理，避免开始/结束各触发一遍）。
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
        while (ModKeyMappings.OPEN_CONFIG.consumeClick()) {
            pressed = true;
        }
        if (!pressed) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.screen != null) {
            return;
        }

        if (StargazingClient.isActive()) {
            LocalPlayer player = minecraft.player;
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.config.in_stargazing"), true);
            return;
        }

        // 从游戏内直接打开：关闭后 setScreen(null) 即回到画面
        minecraft.setScreen(new StarwardConfigScreen(null));
    }
}
