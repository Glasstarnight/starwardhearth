package com.glasstarnight.starwardhearth.domain;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.api.DomainRuleView;
import com.glasstarnight.starwardhearth.api.StarwardHearthEvents;
import com.glasstarnight.starwardhearth.bridge.DomainContexts;
import com.glasstarnight.starwardhearth.flavor.DomainRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

/**
 * 把主模组内部时机转成公开事件：伤害最终结算后的
 * {@link StarwardHearthEvents.DomainDamage}，以及领域内玩家动作前置的
 * {@link StarwardHearthEvents.DomainAction}。
 *
 * <p><b>为什么单独一个监听器</b>：{@link DomainPlayerHandler#onLivingDamage} 只对“玩家当受害者”
 * 生效；而吸血这类语义需要「伤害已经在主模组与其他 mod 的规则下结算完」之后的值，
 * 并且受害者可能是任何生物。这里用 {@code LOWEST} 优先级在 {@code LivingDamageEvent} 末尾
 * 读最终值，再发给订阅公开事件的附属；事件允许改写 amount，改写后写回原事件。</p>
 *
 * <p>只在受害者或攻击者位于领域内时触发，没有领域参与就不额外发事件。</p>
 *
 * <p>动作事件只在玩家位于领域内时触发，读取的是玩家所在位置的叠加规则
 * （{@link DomainIndex#rulesAt}）。放置 / 攻击挂在对应 Forge 事件的 LOWEST 优先级，让其他
 * 保护类模组先决定；更早的模组已经取消原事件时不触发，避免“动作没发生却收费”。破坏动作
 * 由 {@code StructureBreakingHandler} 在其权限 / 结构处理放行之后调用
 * {@link #fireBlockBreakAction}，主模组自己拒绝的破坏不会触发。
 * 跳跃原版没有可取消的前置事件，这里在 {@code LivingJumpEvent}（起跳速度刚写入、本 tick
 * 位移尚未发生之前）转发；取消后把竖直速度清零，玩家实际不会离开地面。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DomainApiEvents {

    /** 工具类，禁止实例化。 */
    private DomainApiEvents() {
    }

    /**
     * 伤害事件末尾：领域相关性检查 → 发公开事件 → 把改写后的值写回。
     *
     * @param event 原版伤害结算事件
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDamage(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level)) {
            return;
        }
        Entity attacker = event.getSource().getEntity();
        boolean involved = DomainIndex.covers(level, victim.blockPosition())
                || (attacker != null && DomainIndex.covers(level, attacker.blockPosition()));
        if (!involved) {
            return;
        }
        StarwardHearthEvents.DomainDamage apiEvent = new StarwardHearthEvents.DomainDamage(
                victim, attacker, event.getSource(), event.getAmount());
        MinecraftForge.EVENT_BUS.post(apiEvent);
        if (apiEvent.amount() != event.getAmount()) {
            event.setAmount(apiEvent.amount());
        }
    }

    /**
     * 方块放置前：发领域动作事件，取消时同时取消原版放置事件。
     *
     * @param event 原版方块放置事件（含多格放置）
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel) || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (fireAction(StarwardHearthEvents.DomainAction.Kind.PLACE, player, event.getPos(), null)) {
            event.setCanceled(true);
        }
    }

    /**
     * 攻击实体前：发领域动作事件，取消时同时取消原版攻击事件。
     *
     * @param event 原版攻击实体事件
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onAttack(AttackEntityEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (fireAction(StarwardHearthEvents.DomainAction.Kind.ATTACK, player, null, event.getTarget())) {
            event.setCanceled(true);
        }
    }

    /**
     * 玩家起跳时：发领域跳跃动作事件，取消时把竖直速度清零，阻止实际离地。
     *
     * <p>为什么用 {@code LivingJumpEvent}：1.20.1 没有可取消的起跳前置事件，也没有公开的
     * “正在按跳键”读取口；{@code LivingJumpEvent} 在 {@code jumpFromGround} 写入起跳速度之后、
     * 本 tick 的位移之前触发，是服务端能在离地前拦下的最早位置。注意原版的跳跃统计与食物消耗
     * 可能在事件之后才记录，取消无法撤回这两项。</p>
     *
     * @param event 生物起跳事件
     */
    @SubscribeEvent
    public static void onLivingJump(LivingEvent.LivingJumpEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (fireAction(StarwardHearthEvents.DomainAction.Kind.JUMP, player, null, null)) {
            Vec3 motion = player.getDeltaMovement();
            player.setDeltaMovement(motion.x, 0.0D, motion.z);
        }
    }

    /**
     * 方块破坏动作的前置通知入口：由主模组的结构破坏处理在放行之后调用。
     *
     * <p>为什么不在本类直接监听 {@code BlockEvent.BreakEvent}：主模组的结构保护也在
     * LOWEST 优先级，若本类先发事件，附属可能对一次马上会被主模组取消的破坏收费。</p>
     *
     * @param player    破坏方块的玩家
     * @param targetPos 目标方块坐标
     * @return 监听者是否取消了这次破坏
     */
    public static boolean fireBlockBreakAction(ServerPlayer player, BlockPos targetPos) {
        return fireAction(StarwardHearthEvents.DomainAction.Kind.BREAK, player, targetPos, null);
    }

    /**
     * 按玩家所在位置查叠加规则并发领域动作事件。
     *
     * <p>玩家不在任何领域里（规则为 {@code null}）时什么都不发，避免没有领域参与的收费 / 取消。</p>
     *
     * @param kind      动作种类
     * @param player    执行动作的玩家
     * @param targetPos 目标方块坐标，可为 {@code null}
     * @param target    目标实体，可为 {@code null}
     * @return 监听者是否取消了这次动作
     */
    private static boolean fireAction(StarwardHearthEvents.DomainAction.Kind kind, ServerPlayer player,
                                      @Nullable BlockPos targetPos, @Nullable Entity target) {
        DomainRules rules = DomainIndex.rulesAt(player.serverLevel(), player.blockPosition());
        if (rules == null) {
            return false;
        }
        BlockPos position = player.blockPosition();
        DomainRuleView view = DomainContexts.ruleView(rules);
        StarwardHearthEvents.DomainAction apiEvent =
                new StarwardHearthEvents.DomainAction(kind, player, position, view, targetPos, target);
        MinecraftForge.EVENT_BUS.post(apiEvent);
        return apiEvent.isCanceled();
    }
}
