package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.StarwardHearth;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 客户端侧的全局「空中挖掘不受惩罚」：把服务端下发的权威配置值乘到本地挖掘速度上。
 *
 * <p>与 {@link com.glasstarnight.starwardhearth.event.MineAirPenaltyHandler} 成对：1.20.1 的
 * 破坏进度由客户端计算，只改服务端会闪回。配置值来自服务端下发的规则快照
 * （{@link ClientGuideRules#mineAirPenalty()}），单人游戏未收到快照时回退本地配置。</p>
 *
 * <p>只处理 {@link LocalPlayer}；与领域挖掘倍率是乘法叠加，顺序无关。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientMineAirPenaltyHandler {

    /** 工具类，禁止实例化。 */
    private ClientMineAirPenaltyHandler() {
    }

    /**
     * 空中挖掘补偿（客户端进度）。
     *
     * @param event 挖掘速度事件
     */
    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        if (!(event.getEntity() instanceof LocalPlayer player)) {
            return;
        }
        if (!ClientGuideRules.mineAirPenalty() || player.onGround()) {
            return;
        }
        event.setNewSpeed(event.getNewSpeed() * 5.0F);
    }
}
