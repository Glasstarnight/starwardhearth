package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.StarwardHearth;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 客户端侧的**领域挖掘速度**：把服务端随星空快照下发的倍率乘到本地挖掘速度上。
 *
 * <p><b>为什么必须客户端改</b>：1.20.1 的方块破坏进度由客户端自己的
 * {@code getDestroyProgress} 计算，服务端改 {@code BreakSpeed} 不会让客户端进度变快
 * ——玩家看到的仍然是原速。服务端把每颗可见星核的 `domain_mine_speed` 合并结果
 * （已按等级乘方、各风味相乘）随星空快照下发（{@code SyncStarsMessage#mineRates}），
 * 这里只按“玩家在不在领域里”查 {@link ClientStarCache#mineSpeedAt}，重叠时相乘，
 * 与服务端 {@code DomainRates} 的合并口径一致。</p>
 *
 * <p>只处理 {@link LocalPlayer}：服务端那份在 {@code DomainPlayerHandler#onBreakSpeed}，
 * 两端必须都乘同一倍率——只改客户端会出现“客户端先挖完、服务端还没完”的预测回弹
 * （方块被服务端更新恢复，等它自己算完才真正破坏）。</p>
 *
 * <p>客户端只对快照里**可见**的星核生效（私有且未记录的星核不在快照里）：这种情况下客户端
 * 倍率 ≤ 服务端倍率，进度只会比服务端慢，最多由服务端先破坏并广播，不会闪回。</p>
 *
 * <p><b>性能</b>：{@code BreakSpeed} 每次计算挖掘进度都会触发，但这里只遍历当前维度的
 * 可见星核列表（通常个位数）并做两次整数比较，没有分配、没有网络请求。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientDomainBreakSpeedHandler {

    /** 工具类，禁止实例化。 */
    private ClientDomainBreakSpeedHandler() {
    }

    /**
     * 挖掘速度：**玩家在领域里时按倍率加速 / 减速**。
     *
     * <p>只改 {@code newSpeed}，不动 {@code state} 与原速；倍率为 1.0 时跳过乘法。</p>
     *
     * @param event 挖掘速度事件
     */
    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        if (!(event.getEntity() instanceof LocalPlayer player)) {
            return;
        }
        ResourceLocation dimension = player.level().dimension().location();
        BlockPos pos = player.blockPosition();
        double multiplier = ClientStarCache.mineSpeedAt(dimension, pos);
        if (multiplier != 1.0D) {
            event.setNewSpeed((float) (event.getNewSpeed() * multiplier));
        }
    }
}
