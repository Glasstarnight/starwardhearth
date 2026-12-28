package com.glasstarnight.starwardhearth.event;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 全局「空中挖掘不受惩罚」：**与星引领域、风味都无关**，只由配置项
 * {@code stargazing.mineAirPenalty} 控制。
 *
 * <p>原版 {@code Player#getDigSpeed} 末尾对“不在地面”的挖掘固定 ÷5（飞行、跳跃、下落），
 * 没有配置项。{@link PlayerEvent.BreakSpeed} 在它**之前**触发，所以开启时乘 5 精确抵消；
 * 关闭时什么都不做。</p>
 *
 * <p><b>为什么两端都要做</b>：1.20.1 的破坏进度由客户端计算并预测移除，服务端若还按原速，
 * 客户端会先挖完、随后被服务端恢复（闪回）。客户端读服务端下发的权威值
 * （{@code ClientGuideRules#mineAirPenalty}），两端进度一致。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MineAirPenaltyHandler {

    /** 工具类，禁止实例化。 */
    private MineAirPenaltyHandler() {
    }

    /**
     * 空中挖掘补偿（服务端进度）。
     *
     * <p>只补偿“不在地面”那一层；水下无水下速掘的 ÷5 不补偿。</p>
     *
     * @param event 挖掘速度事件
     */
    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!Config.mineAirPenalty || player.onGround()) {
            return;
        }
        event.setNewSpeed(event.getNewSpeed() * 5.0F);
    }
}
