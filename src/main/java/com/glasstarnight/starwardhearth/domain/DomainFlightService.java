package com.glasstarnight.starwardhearth.domain;

import com.glasstarnight.starwardhearth.StarwardHearth;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 风味「领域内允许创造飞行」的服务端状态管理。
 *
 * <p><b>为什么要单独一个类</b>：给飞行能力不是“设一次就完”的——离开领域必须收回，
 * 而且只能收回**我们自己发出去的那一份**。这里用一张“已授权玩家”的集合区分：
 * 只有进过带飞行领域、且不是创造 / 旁观的玩家才会被记录。</p>
 *
 * <p><b>收回时的兜底</b>：玩家可能正飞在半空，直接关掉 {@code mayfly} 会开始下坠。
 * 所以飞行中收回时先取消 {@code flying}、给 3 秒缓降，再关能力。</p>
 *
 * <p><b>调用方式</b>：{@code DomainEffectHandler} 每秒（20 tick）对在线玩家调一次
 * {@link #tick(ServerPlayer, boolean)}；玩家退出与服务器停止时清理集合，避免长期运行后
 * UUID 集合缓慢增长。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DomainFlightService {

    /** 已经被“领域飞行”授权、且需要在离开时收回的玩家。 */
    private static final Set<UUID> GRANTED = new HashSet<>();

    /** 工具类，禁止实例化。 */
    private DomainFlightService() {
    }

    /**
     * 每秒对一名在线玩家刷新一次飞行状态。
     *
     * @param player  在线玩家
     * @param allowed 当前所在领域是否允许飞行
     */
    public static void tick(ServerPlayer player, boolean allowed) {
        UUID id = player.getGameProfile().getId();
        if (allowed) {
            // 创造 / 旁观本来就飞得动：不记录，离开时也不动它们
            if (player.isCreative() || player.isSpectator()) {
                GRANTED.remove(id);
                return;
            }
            GRANTED.add(id);
            // 只在能力真的变化时才发包：每秒重发一次能力包是纯浪费
            if (!player.getAbilities().mayfly) {
                player.getAbilities().mayfly = true;
                player.onUpdateAbilities();
            }
            return;
        }
        // 不在领域内（或领域关掉了飞行）：只有我们自己发出去的那一份才需要收回
        if (!GRANTED.remove(id)) {
            return;
        }
        if (player.isCreative() || player.isSpectator()) {
            return;
        }
        if (player.getAbilities().flying) {
            // 飞行中直接关能力会下坠：先取消飞行、给 3 秒缓降兜底
            player.getAbilities().flying = false;
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, false, false, false));
        }
        if (player.getAbilities().mayfly) {
            player.getAbilities().mayfly = false;
            player.onUpdateAbilities();
        }
    }

    /**
     * 玩家退出时清理授权记录。
     *
     * @param event 玩家退出事件
     */
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        GRANTED.remove(event.getEntity().getGameProfile().getId());
    }

    /**
     * 服务器停止时清空授权记录（避免下一个存档沿用旧 UUID）。
     *
     * @param event 服务器停止事件
     */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        GRANTED.clear();
    }
}
