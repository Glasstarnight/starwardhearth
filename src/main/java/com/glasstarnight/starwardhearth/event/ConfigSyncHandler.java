package com.glasstarnight.starwardhearth.event;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;

/**
 * 配置重载后**重发规则快照**：服务器外部改了 {@code starwardhearth-common.toml}（或整合包
 * 重载配置）时，给所有在线玩家补发一次 {@code GuideRulesPayload}。
 *
 * <p>手记与“空中挖掘”等客户端逻辑读的是服务端下发的快照，而快照原本只在登录 / 换维度 / 重生时
 * 下发；配置变了却不重发，客户端会继续用旧值（例如挖掘进度两端不一致 → 预测回弹）。</p>
 *
 * <p><b>为什么监听 {@code Reloading} 而不是 {@code Loading}</b>：首次加载时服务器还没启动、
 * 也没有在线玩家；只有重载才需要补发。配置界面的“保存”不走配置重载，由
 * {@code Config#saveToDisk()} 自己调 {@link ModNetwork#resendGuideRulesToAll()}。</p>
 *
 * <p>优先级 {@link EventPriority#LOWEST}：确保 {@code Config#onLoad} 先把静态字段同步成
 * 新值，再生成快照。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ConfigSyncHandler {

    /** 工具类，禁止实例化。 */
    private ConfigSyncHandler() {
    }

    /**
     * 配置重载：把最新规则快照发给在线玩家。
     *
     * @param event 配置重载事件（只处理本模组）
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onConfigReloading(ModConfigEvent.Reloading event) {
        if (!StarwardHearth.MOD_ID.equals(event.getConfig().getModId())) {
            return;
        }
        ModNetwork.resendGuideRulesToAll();
    }
}
