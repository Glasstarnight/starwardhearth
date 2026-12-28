package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.effect.ModEffects;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 客户端「重力絮乱」的物理实现：**每 tick 在 travel 之前补一个速度差额，等效 h 倍重力**。
 *
 * <p><b>数学</b>：1.20.1 的空中重力写在 {@code LivingEntity#travel} 里，递推式是</p>
 * <pre>v(n+1) = (v(n) - 0.08) × 0.98</pre>
 * <p>若在 travel 之前先减去 {@code c = 0.08 × (h - 1)}，则</p>
 * <pre>v(n+1) = (v(n) - c - 0.08) × 0.98 = (v(n) - 0.08h) × 0.98</pre>
 * <p>逐项相等——不是近似。终端速度也从 -4 格/tick 精确变成 -4h 格/tick。
 * 有缓降（Slow Falling）时原版把 {@code 0.08} 换成 {@code 0.01}，这里按同一条件
 * 改用 {@code 0.01} 补偿，否则会差 8 倍。</p>
 *
 * <p><b>为什么在客户端</b>：服务端玩家的 {@code travel} 根本不会执行
 * （{@code isControlledByLocalInstance()} 为 false），本地玩家的移动由客户端模拟、
 * 再把位置包发给服务端，所以重力规则天然只能在这里生效。服务端只负责“这次掷多少”
 * （{@code event/GravityDisorderHandler}），倍率由
 * {@code network/GravityDisorderMessage} 下发。</p>
 *
 * <p><b>刻意的边界</b>：创造飞行 / 旁观 / 骑乘 / 无重力实体 / 水中 / 岩浆里原版根本不施加
 * 空中重力，这些状态下直接跳过——否则补偿会变成“缓慢上浮 / 反重力”。与「星云滑行」
 * 同时存在时也让星云滑行优先（它由服务端限速接管下坠，两边叠加会互相打架）。</p>
 *
 * <p><b>与其它模组的语义</b>：这是“相对原版 0.08 的加性偏移”，不是对最终重力的乘性缩放。
 * 若整合包用 Mixin 改了重力（半重力 / 零重力 / 自定义物理），倍率会与它叠加而非相乘；
 * 但我们不注入任何方法、不改 {@code travel}，因此不会与它们在字节码层冲突（不崩、
 * 也不会被禁用），最坏只是手感与预期不同。取舍见 {@code ProjectNote.md}。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GravityDisorderClient {

    /** 原版空中重力加速度（{@code LivingEntity#travel} 里写死的 0.08）。 */
    private static final double BASE_GRAVITY = 0.08D;

    /** 缓降（Slow Falling）且正在下落时的重力加速度（原版 travel 里写死的 0.01）。 */
    private static final double SLOW_FALLING_GRAVITY = 0.01D;

    /** 倍率的合法区间：服务端已保证在 0.1~1.9 内，这里再做一层防御。 */
    private static final double MIN_MULTIPLIER = 0.1D;

    /** 倍率的合法上限。 */
    private static final double MAX_MULTIPLIER = 10.0D;

    /**
     * 本次「重力絮乱」的最终重力倍率（1.0 = 原版）。
     *
     * <p>只由服务端的 {@code GravityDisorderMessage} 写入；效果消失时在 tick 里复位成 1.0
     * （玩家对象暂时为空时保留，等服务端换维度重发）。单人游戏的服务端与客户端同 JVM，
     * 所以这个值必须留在客户端类里、不能与服务端的倍率表共用同一份静态状态。</p>
     */
    private static double multiplier = 1.0D;

    /** 工具类，禁止实例化。 */
    private GravityDisorderClient() {
    }

    /**
     * 接收服务端掷出的倍率（由网络包在主线程调用）。
     *
     * @param value 最终重力倍率
     */
    public static void acceptMultiplier(double value) {
        if (!Double.isFinite(value)) {
            return;
        }
        multiplier = Math.max(MIN_MULTIPLIER, Math.min(MAX_MULTIPLIER, value));
    }

    /**
     * 客户端玩家 tick：在本地玩家 travel 之前补上重力差额。
     *
     * <p>用 {@link TickEvent.PlayerTickEvent} 的 START 阶段是刻意的：它由
     * {@code Player#tick} 开头触发，正好在 {@code travel} 之前，本 tick 的
     * {@code travel} 读到的就是补偿后的速度。<b>不用 {@code ClientTickEvent} 的原因</b>：
     * 单人游戏打开暂停菜单时客户端 tick 可能仍在跑，而玩家自身不 tick——那样补偿会
     * 每 tick 累加一次却没被 {@code travel} 消费，解除暂停时速度会突然爆掉。
     * 挂到玩家 tick 上就天然避免了这个累积问题。</p>
     *
     * <p>效果不存在时把倍率复位成 1.0，保证“效果结束立刻恢复正常重力”。
     * 玩家对象暂时为空（换维度 / 退出世界）时保留倍率，等服务端换维度重发。</p>
     *
     * @param event 玩家 tick 事件
     */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !event.player.level().isClientSide) {
            return;
        }
        if (!(event.player instanceof LocalPlayer player)) {
            return;
        }
        if (!player.hasEffect(ModEffects.GRAVITY_DISORDER.get())) {
            // 效果结束（超时 / 死亡 / 被清除）：立刻恢复原版重力
            multiplier = 1.0D;
            return;
        }
        if (multiplier == 1.0D) {
            // 幅度配置为 0、或包还没到：不做任何修改
            return;
        }
        if (player.isSpectator() || player.isPassenger() || player.getAbilities().flying
                || player.isNoGravity() || player.isFallFlying() || player.isInWater()
                || player.isInLava() || player.hasEffect(ModEffects.NEBULA_GLIDE.get())) {
            // 这些状态下原版不施加空中重力（或由别的规则接管），补了只会出现反效果
            return;
        }
        Vec3 motion = player.getDeltaMovement();
        // 与 travel 完全相同的判据：缓降只在“正在下落”时把重力换成 0.01
        double gravity = player.hasEffect(MobEffects.SLOW_FALLING) && motion.y <= 0.0D
                ? SLOW_FALLING_GRAVITY
                : BASE_GRAVITY;
        // 在 travel 之前补差额：随后原版会算出 (v - 0.08h) * 0.98
        player.setDeltaMovement(motion.x, motion.y - gravity * (multiplier - 1.0D), motion.z);
    }
}
