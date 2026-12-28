package com.glasstarnight.starwardhearth.event;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.effect.ModEffects;
import com.glasstarnight.starwardhearth.network.GravityDisorderMessage;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 「重力絮乱」的服务端规则：**每次获得时掷一次最终重力倍率，并同步给本人**。
 *
 * <p>效果**默认不启用**（{@code gravityDisorderSeconds} 默认 0，由服主在配置里开启）；
 * 这里的所有逻辑都只在效果真正被施加时运行。</p>
 *
 * <p>1.20.1 没有原版重力属性（{@code generic.gravity} 要到 1.20.5 之后才有），重力值在
 * {@code LivingEntity#travel} 里写死为 {@code 0.08}。真正让重力生效的物理在**客户端**
 * （服务端玩家的 {@code travel} 不执行，位置由客户端移动包驱动），所以这里只做三件事：</p>
 * <ol>
 *     <li><b>掷骰</b>：效果<b>从无到有</b>时掷一次，倍率在
 *         {@code 1 - X% ~ 1 + X%} 之间均匀随机（{@code stargazing.teleport.gravityDisorderRandomPercent}，
 *         默认 50，即 0.5~1.5 倍）；</li>
 *     <li><b>同步</b>：把倍率用 {@link GravityDisorderMessage} 发给本人，客户端据此在本地补速度
 *         （见 {@code client/GravityDisorderClient}）；</li>
 *     <li><b>兜底</b>：效果不是经由 {@link #apply} 施加的（{@code /effect give}、其它模组直接
 *         {@code addEffect}）时，每 tick 检查一次并补掷，保证任何来源都能随机；效果消失、
 *         玩家退出、服务器停止时清理记录。</li>
 * </ol>
 *
 * <p><b>为什么不用 {@code MobEffect#applyEffectTick}</b>：效果 tick 两端各跑一次，而且
 * {@code MobEffectInstance} 的原版同步包只带 {@code amplifier}（整数等级，HUD 会显示成
 * “重力絮乱 C”），塞不下 0.5~1.5 这种浮点倍率，所以倍率必须走自定义包，规则也不该塞进
 * 效果类——效果继续只当标记。</p>
 *
 * <p><b>与其它模组改重力时的语义</b>：客户端的补偿是“相对原版 0.08 的加性偏移”，
 * 不是对“最终重力”的乘性缩放。整合包若有重力模组（半重力 / 零重力 / 自定义物理），
 * 本效果的倍率会与它们叠加而不是相乘（最坏情况：零重力世界里“变轻”会变成向上飘）。
 * 这是刻意选择——不引入 Mixin、不与任何模组在字节码层冲突，代价是这种语义漂移；
 * 说明与取舍见 {@code ProjectNote.md} 的名词规范。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GravityDisorderHandler {

    /** 日志记录器。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * 玩家 UUID → 本次「重力絮乱」随机到的最终重力倍率。
     *
     * <p>只在服务端主线程读写（施加 / 玩家 tick / 退出事件都在主线程），普通
     * {@link HashMap} 即可。倍率与效果实例同寿：效果消失就删，重新获得时重新掷。</p>
     */
    private static final Map<UUID, Double> MULTIPLIERS = new HashMap<>();

    /** 随机幅度的硬上限（与配置项的 0~90 对齐，避免倍率被调到 0 或负数）。 */
    private static final double MAX_PERCENT = 90.0D;

    /** 工具类，禁止实例化。 */
    private GravityDisorderHandler() {
    }

    /**
     * 给玩家施加「重力絮乱」，并在**从无到有**时掷一次重力倍率。
     *
     * <p>效果已经在身上时（第二次不规范传送）只刷新持续时间，<b>不重新掷</b>——同一段
     * 絮乱期间手感保持稳定；这是与作者确认过的语义。倍率通过
     * {@link GravityDisorderMessage} 只发给本人：别的玩家既摸不到你的重力，也不需要这份数据。</p>
     *
     * @param player  刚经历引星失谐的玩家
     * @param seconds 持续时间（秒）；小于等于 0 时直接返回（配置上关掉了这项表现）
     */
    public static void apply(ServerPlayer player, int seconds) {
        if (seconds <= 0) {
            return;
        }
        int ticks = Math.max(1, seconds) * 20;
        boolean already = player.hasEffect(ModEffects.GRAVITY_DISORDER.get());
        // 先施加效果再同步倍率：两者走同一条连接，客户端收到包时效果已经在了
        player.addEffect(new MobEffectInstance(ModEffects.GRAVITY_DISORDER.get(), ticks, 0));
        if (already) {
            // 刷新时长：保留原倍率。只有“效果已经在了但本模组没有记录”（极少见）才补掷
            if (!MULTIPLIERS.containsKey(player.getUUID())) {
                publish(player, roll(player));
            }
            return;
        }
        publish(player, roll(player));
    }

    /**
     * 掷一次最终重力倍率。
     *
     * <p>均匀分布在 {@code [1 - X%, 1 + X%]} 上，例如默认 50 得到 {@code [0.5, 1.5]}；
     * 幅度配置为 0 时恒返回 1.0（客户端不做任何补偿，效果退化成只有图标与计时）。
     * 取到千分位就够用，也让日志里的数字更好读。</p>
     *
     * @param player 玩家（用玩家自己的随机源，避免单独维护 Random）
     * @return 最终重力倍率
     */
    private static double roll(ServerPlayer player) {
        double percent = Math.max(0.0D, Math.min(MAX_PERCENT, Config.teleportGravityDisorderRandomPercent));
        if (percent <= 0.0D) {
            return 1.0D;
        }
        double offset = (player.getRandom().nextDouble() * 2.0D - 1.0D) * (percent / 100.0D);
        return Math.round((1.0D + offset) * 1000.0D) / 1000.0D;
    }

    /**
     * 记录倍率并同步给该玩家。
     *
     * @param player     目标玩家
     * @param multiplier 最终重力倍率
     */
    private static void publish(ServerPlayer player, double multiplier) {
        MULTIPLIERS.put(player.getUUID(), multiplier);
        ModNetwork.sendToPlayer(player, new GravityDisorderMessage(multiplier));
        // 事件级日志按项目约定走 debug：每次不规范传送都会刷
        LOGGER.debug("[StarwardHearth] 引星失谐：{} 的「重力絮乱」本次最终重力 ×{}",
                player.getGameProfile().getName(), multiplier);
    }

    /**
     * 服务端玩家 tick：清掉已结束的记录，并给“非本模组途径获得”的效果补掷倍率。
     *
     * <p>放在 END 阶段只是为了不与其它玩家 tick 监听器抢执行顺序；这里不做任何物理模拟，
     * 每 tick 只查一次 {@code hasEffect} 与 map，开销可以忽略。</p>
     *
     * @param event 玩家 tick 事件
     */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        UUID playerId = player.getUUID();
        if (!player.hasEffect(ModEffects.GRAVITY_DISORDER.get())) {
            // 效果结束（超时 / 被清除 / 死亡）：倍率随之作废，下次获得会重新掷
            MULTIPLIERS.remove(playerId);
            return;
        }
        if (!MULTIPLIERS.containsKey(playerId)) {
            // 效果不是经由 apply 施加的（/effect give、其它模组）：补掷一次并同步
            publish(player, roll(player));
        }
    }

    /**
     * 玩家换维度时补发一次倍率。
     *
     * <p>客户端在换维度时会重建 {@code LocalPlayer}，客户端缓存的倍率可能丢失（包只在
     * 效果从无到有时发过一次）。这里按服务端记录重发，保证“换维度之后重力絮乱还是一样的值”，
     * 不需要在客户端做任何脏检查。</p>
     *
     * @param event 玩家换维度事件
     */
    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Double multiplier = MULTIPLIERS.get(player.getUUID());
        if (multiplier != null && player.hasEffect(ModEffects.GRAVITY_DISORDER.get())) {
            ModNetwork.sendToPlayer(player, new GravityDisorderMessage(multiplier));
        }
    }

    /**
     * 玩家退出时清掉倍率记录，避免静态 Map 随历史玩家数增长。
     *
     * @param event 玩家登出事件
     */
    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            MULTIPLIERS.remove(player.getUUID());
        }
    }

    /**
     * 服务器停止时清空全部倍率记录。
     *
     * <p>单人游戏退回标题再进另一个世界时，旧世界的倍率不应被当成新世界的状态。</p>
     *
     * @param event 服务器停止事件
     */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        MULTIPLIERS.clear();
    }
}
