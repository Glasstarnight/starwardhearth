package com.glasstarnight.starwardhearth.event;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.damage.ModDamageTypes;
import com.glasstarnight.starwardhearth.effect.ModEffects;
import com.glasstarnight.starwardhearth.guide.GuideService;
import com.glasstarnight.starwardhearth.guide.GuideStep;
import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * 「失谐余温」的服务端规则：等级用原版 {@code amplifier} 表示（0 = I 级，不封顶）。
 *
 * <p>效果本体（{@code effect/DissonanceAfterglowEffect}）只当标记，规则放这里：</p>
 * <ul>
 *     <li>{@link #levelOf} / {@link #raise}：失谐时读取当前等级（无余温 = 0 级），
 *         扣血由调用方按等级算；随后把等级 +1 并刷新时长（新 {@code amplifier} 恰好等于旧等级）；</li>
 *     <li>{@link #onEffectExpired}：自然到期且等级大于 I 时，补上低一级的效果
 *         并重新计时；I 级到期按原版直接移除；</li>
 *     <li>{@link #onLivingDamage}：拥有余温时受到 {@code meteor_strike} 类型的伤害，
 *         数值乘以当前余温等级（I 级 ×1、II 级 ×2…），伤害类型保持不变；该伤害类型由
 *         数据包标签跳过护甲与魔法减免（抗性 / 附魔保护），乘余温等级发生在领地规则之前。</li>
 * </ul>
 *
 * <p><b>为什么不在 Expired 事件里同步补效果</b>：原版此刻正在把到期的实例从
 * {@code activeEffects} 里移除，直接 {@code addEffect} 会被紧随其后的移除覆盖。
 * 这里用 {@link MinecraftServer#tell} 排到下一次任务队列再补（1.20.1 的 TickTask delay
 * 不生效，见 {@code MultiblockStructure} 里的实测记录）；补之前检查玩家此刻没有余温，
 * 避免覆盖刚被新失谐叠上去的等级。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DissonanceAfterglowHandler {

    /** 「灼尽者」的门槛：失谐余温达到的等级。 */
    private static final int SCORCHED_LEVEL = 10;

    /** 日志记录器。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 工具类，禁止实例化。 */
    private DissonanceAfterglowHandler() {
    }

    /**
     * 读取玩家当前的失谐余温等级。
     *
     * @param player 玩家
     * @return 当前等级（I 级 = 1）；没有余温时为 0
     */
    public static int levelOf(ServerPlayer player) {
        MobEffectInstance instance = player.getEffect(ModEffects.DISSONANCE_AFTERGLOW.get());
        return instance == null ? 0 : instance.getAmplifier() + 1;
    }

    /**
     * 失谐结算时把余温升一级并刷新时长。
     *
     * @param player       刚经历失谐的玩家
     * @param currentLevel 失谐结算前读到的当前等级（没有余温时为 0）
     */
    public static void raise(ServerPlayer player, int currentLevel) {
        int seconds = Config.teleportDissonanceAfterglowSeconds;
        if (seconds <= 0 || player.isDeadOrDying()) {
            return;
        }
        // 新等级 = 旧等级 + 1：amplifier = 等级 - 1，恰好等于传入的旧等级
        player.addEffect(new MobEffectInstance(ModEffects.DISSONANCE_AFTERGLOW.get(),
                seconds * 20, currentLevel));
        LOGGER.debug("[StarwardHearth] 失谐余温：{} 升到 {} 级（{} 秒）",
                player.getGameProfile().getName(), currentLevel + 1, seconds);
    }

    /**
     * 失谐余温被添加上时（含升级、命令 / 其它模组直接给效果）：达到 10 级授予「灼尽者」。
     *
     * <p>不只挂在 {@link #raise} 里：玩家用命令把余温直接设到高等级同样是「达到 10 级」，
     * 条件应跟着实际等级走。</p>
     *
     * @param event 效果添加事件
     */
    @SubscribeEvent
    public static void onEffectAdded(MobEffectEvent.Added event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        MobEffectInstance instance = event.getEffectInstance();
        if (instance == null || !instance.getEffect().equals(ModEffects.DISSONANCE_AFTERGLOW.get())) {
            return;
        }
        // amplifier 0 = I 级，所以等级 = amplifier + 1
        if (instance.getAmplifier() + 1 >= SCORCHED_LEVEL) {
            GuideService.award(player, GuideStep.SCORCHED);
        }
    }

    /**
     * 余温自然到期：等级大于 I 时降一级并重新计时；I 级到期保持原版的直接移除。
     *
     * @param event 效果到期事件（只在自然到期触发；牛奶 / 命令 / 死亡不会走到这里）
     */
    @SubscribeEvent
    public static void onEffectExpired(MobEffectEvent.Expired event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        MobEffectInstance instance = event.getEffectInstance();
        if (instance == null) {
            return;
        }
        MobEffect effect = ModEffects.DISSONANCE_AFTERGLOW.get();
        if (!instance.getEffect().equals(effect)) {
            return;
        }
        int level = instance.getAmplifier() + 1;
        if (level <= 1) {
            return;
        }
        int seconds = Config.teleportDissonanceAfterglowSeconds;
        if (seconds <= 0) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        // 原版此刻还在移除这个实例：排到下一次任务队列再补，避免被随后的移除覆盖
        server.tell(new TickTask(server.getTickCount() + 1, () -> {
            if (player.isRemoved() || player.isDeadOrDying()) {
                return;
            }
            if (player.hasEffect(effect)) {
                // 期间又失谐拿到了新的余温（新等级更高）：以新的为准，不用旧等级覆盖
                return;
            }
            // 新等级 = 旧等级 - 1 → amplifier = 新等级 - 1 = 旧等级 - 2
            player.addEffect(new MobEffectInstance(effect, seconds * 20, level - 2));
            LOGGER.debug("[StarwardHearth] 失谐余温：{} 到期降为 {} 级（{} 秒）",
                    player.getGameProfile().getName(), level - 1, seconds);
        }));
    }

    /**
     * 余温期间流星伤害放大：拥有「失谐余温」的生物受到 {@code meteor_strike} 伤害时，
     * 把最终伤害乘以当前余温等级（I 级 ×1、II 级 ×2…），伤害类型仍是 {@code meteor_strike}。
     *
     * <p><b>为什么挂 {@code LivingDamageEvent} 且优先级 {@link EventPriority#HIGH}</b>：
     * 这是在护甲 / 附魔之后、真正扣血之前的「最终伤害」阶段（与 {@code DomainPlayerHandler}
     * 同一事件）。{@code meteor_strike} 已通过数据包标签 {@code bypasses_armor} 与
     * {@code bypasses_effects} 跳过护甲值和整个魔法减免阶段（抗性提升、附魔保护等），所以进入
     * 这里的伤害不含这些折扣。本监听器用 {@code HIGH} 先乘余温等级，{@code DomainPlayerHandler}
     * 再用默认的 {@code NORMAL} 对放大后的数值套领域倍率 / 上下限；最后 {@code DomainApiEvents}
     * 在 {@code LOWEST} 若受害者或攻击者位于领域内，则把最终值转发给公开的
     * {@code StarwardHearthEvents.DomainDamage} 事件（订阅者可以改写 amount，改写后写回原事件）。
     * 只改 {@code event.setAmount}，不动 {@code DamageSource}，因此死亡消息与击杀统计仍归到流星击中。</p>
     *
     * <p><b>为什么只处理服务端、不限玩家</b>：{@code LivingDamageEvent} 在客户端预测路径也会触发，
     * 两端都乘会变成双重放大；只服务端处理能让服务端血量成为唯一真相（与领域规则同一口径）。
     * 不限定 {@code ServerPlayer}，是为了让命令 / 其它模组把余温挂到别的生物身上时规则同样成立。</p>
     *
     * <p><b>为什么等级 1 直接跳过</b>：I 级乘数是 1，结果与原伤害一致；跳过可省一次赋值，
     * 也避免浮点运算带来的无意义改动。</p>
     *
     * @param event 生物受伤结算事件
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingDamage(LivingDamageEvent event) {
        if (!event.getSource().is(ModDamageTypes.METEOR_STRIKE)) {
            return;
        }
        if (event.getEntity().level().isClientSide) {
            return;
        }
        MobEffectInstance instance = event.getEntity().getEffect(ModEffects.DISSONANCE_AFTERGLOW.get());
        if (instance == null) {
            return;
        }
        int level = instance.getAmplifier() + 1;
        if (level <= 1) {
            return;
        }
        event.setAmount(event.getAmount() * level);
    }
}
