package com.glasstarnight.starwardhearth.domain;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.damage.ModDamageTypes;
import com.glasstarnight.starwardhearth.flavor.DomainRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerXpEvent;
import net.minecraftforge.event.entity.player.SleepingTimeCheckEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

/**
 * 风味带来的**「玩家在领域内的个人规则」**执行者。
 *
 * <p>与 {@link DomainHandler} 分工：那边管“世界规则”（免摔 / 刷怪 / 爆炸），对所有人一致；
 * 这里管“玩家自己身上的数值与状态”——受伤倍率、被击退倍率、经验倍率、随时可睡。
 * 两条链路都从 {@link DomainIndex#rulesAt} 取规则快照，领域本身仍是纯数据。</p>
 *
 * <p><b>挖掘速度两端各管一份</b>：客户端 {@code ClientDomainBreakSpeedHandler} 用星空快照里的
 * 倍率改本地破坏进度（1.20.1 的破坏进度由客户端计算），这里用 {@code DomainIndex} 改服务端进度。
 * 两端倍率一致时进度同步，方块不会闪回；**只改一端**会出现“客户端先挖完、服务端还没完”的
 * 预测回弹。</p>
 *
 * <p><b>为什么全部只对玩家生效</b>：这几条原语的语义都是“玩家站在领域里”，与
 * {@link DomainEffectHandler} 的玩家状态同一口径。领域内的怪物不受影响——否则“领域内怪物受伤
 * 倍率”会让同一块地面变成怪物的陷阱，而玩家根本看不出是谁在改。</p>
 *
 * <p><b>为什么每个事件都先判 {@code ServerPlayer}</b>：{@code LivingDamageEvent} /
 * {@code LivingKnockBackEvent} 在客户端预测路径也会触发，
 * 而客户端没有领域规则数据（规则只存在于服务端），两端都改会变成“本地预测和服务端各乘一次”。
 * {@link ServerPlayer} 判断同时承担“只服务端”与“只玩家”两件事。</p>
 *
 * <p><b>性能</b>：五个事件都是偶发或低频——受伤 / 击退只在受伤时，挖掘速度每 tick 会触发多次
 * 但查询带区块标记（没被领域覆盖的区块一次哈希就排除），经验只在拾取经验球时，睡眠检查只在
 * 上床与睡眠中。没有一条是“每 tick 扫实体”。</p>
 *
 * <p><b>引星失谐不受领域规则影响</b>：{@code onLivingDamage} 对
 * {@code ModDamageTypes.STAR_DISSONANCE} 直接 {@code return}——失谐是传送本身的代价，
 * 落点领域有 {@code domain_damage_floor} 时不该把 1 点扣血抬到下限。流星击中
 * （{@code METEOR_STRIKE}）<b>不隔离</b>：那是真实伤害，落在领域里就该吃领域的减伤
 * （失谐余温的流星增伤在 {@code HIGH} 优先级先结算，这里再处理放大后的数值）。</p>
 *
 * <p>另外：护甲后的伤害倍率只挂 {@link LivingDamageEvent}，<b>不要</b>再挂
 * {@code LivingHurtEvent}（同一次伤害会乘两次）。</p>
 *
 * <p><b>伤害事件为什么用 {@code LOW} 优先级</b>：Forge 同一优先级的监听器按注册顺序执行，
 * 如果这里留在默认 {@code NORMAL}，就会和其它把伤害修正写在 {@code NORMAL} 的模组「拼注册」。
 * 放到 {@code LOW} 后，领地倍率 / 上限 / 下限稳定地排在常见伤害修改（{@code NORMAL}）之后、
 * {@code DomainApiEvents} 的公开 {@code DomainDamage}（{@code LOWEST}）之前：上下限钳制的是
 * 其它模组改完后的最终伤害，而不是「先钳制又被别的模组抬高」。其它模组若也用 {@code LOW}
 * 仍会回到注册顺序，这是 Forge 优先级只有五档的固有限制。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DomainPlayerHandler {

    /** 工具类，禁止实例化。 */
    private DomainPlayerHandler() {
    }

    /**
     * 受伤结算：**玩家在领域里时，按倍率改最终扣血**。
     *
     * <p>用 {@link LivingDamageEvent} 而不是 {@code LivingHurtEvent}：这个事件在护甲与附魔减免
     * 之后、真正扣血之前触发，改的是“最终伤害”。只挂这一个事件，不要两个都挂，
     * 否则同一次伤害会被乘两次。</p>
     *
     * <p>优先级 {@link EventPriority#LOW}：晚于其它模组常见的 {@code NORMAL} 伤害修正，
     * 早于 {@code DomainApiEvents} 的 {@code LOWEST} 公开事件；避免与 {@code NORMAL} 监听器
     * 在注册顺序上不确定。见类注释。</p>
     *
     * @param event 生物受伤结算事件
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        // 引星失谐是**传送本身的代价**，不该被落点领域的受伤倍率 / 伤害窗口改写：
        // 否则落点恰好有 domain_damage_floor 时，1 点失谐扣血会被抬到下限。
        // 流星击中不在此列——那是真实伤害，落在领域里就该吃领域的减伤。
        if (event.getSource().is(ModDamageTypes.STAR_DISSONANCE)) {
            return;
        }
        // 注：领域每秒流血**不经过这个事件**（DomainEffectHandler 直接改血量），
        // 所以这里不需要为它开特例——受伤倍率与伤害窗口只作用于真正的“伤害”。
        DomainRules rules = rulesFor(player);
        if (rules == null) {
            return;
        }
        Double multiplier = rules.rates().damageTaken();
        int cap = rules.window().cap();
        int floor = rules.window().floor();
        if (multiplier == null && cap <= 0 && floor <= 0) {
            return;
        }
        float amount = event.getAmount();
        if (multiplier != null) {
            amount = (float) (amount * multiplier);
        }
        // 固定顺序：倍率 → 上限 → 下限。cap < floor 时下限赢（代价语义优先于愿望语义）
        if (cap > 0) {
            amount = Math.min(amount, cap);
        }
        if (floor > 0) {
            amount = Math.max(amount, floor);
        }
        // 负伤害等于回血，钳到 0：数据包把倍率写成负数时也不能让玩家靠挨打回血
        event.setAmount(Math.max(0.0F, amount));
    }

    /**
     * 击退结算：**玩家在领域里被击退时，按倍率改击退强度**。
     *
     * <p>只改 {@code strength}，不动 {@code ratioX} / {@code ratioZ}——那两个是方向比例，
     * 改了会把击退方向拧歪。1.20.1 的事件没有攻击者字段，所以语义只能是“被击退者站在领域里”。</p>
     *
     * @param event 击退事件
     */
    @SubscribeEvent
    public static void onLivingKnockBack(LivingKnockBackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        DomainRules rules = rulesFor(player);
        if (rules == null) {
            return;
        }
        Double multiplier = rules.rates().knockback();
        if (multiplier == null) {
            return;
        }
        event.setStrength((float) (event.getStrength() * multiplier));
    }

    /**
     * 挖掘速度：**玩家在领域里时按倍率加速 / 减速（服务端进度）**。
     *
     * <p>客户端那份在 {@code ClientDomainBreakSpeedHandler}（用星空快照里的倍率）。两端必须都乘：
     * 1.20.1 的破坏进度由客户端计算并预测移除，服务端若还按原速，客户端会先完成、随后被服务端
     * 的方块更新“恢复”回来（闪回），等它自己算完才真正破坏。两端倍率一致时进度对齐。</p>
     *
     * @param event 挖掘速度事件
     */
    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        DomainRules rules = rulesFor(player);
        if (rules == null) {
            return;
        }
        Double multiplier = rules.rates().mineSpeed();
        if (multiplier != null) {
            event.setNewSpeed((float) (event.getNewSpeed() * multiplier));
        }
    }

    /**
     * 经验拾取：**玩家在领域里捡经验球时，把这一球的经验按倍率放大**。
     *
     * <p>用 {@link PlayerXpEvent.PickupXp} 而不是 {@code LivingExperienceDropEvent}：后者只覆盖
     * “生物死亡掉落经验”，挖矿 / 熔炉 / 钓鱼的经验球都走不到；这个事件在“球碰到玩家、还没给经验”
     * 时触发，改 {@code orb} 的数值就能覆盖所有来源。</p>
     *
     * <p>倍率 1.0 直接跳过，省一次赋值；结果夹到 {@code Integer.MAX_VALUE / 2}，
     * 防止大倍率把 int 撑爆。1.20.1 的 {@link ExperienceOrb} 只有 public 字段 {@code value}
     * 与 {@code getValue()}，**没有 setter**——直接写字段。</p>
     *
     * @param event 经验拾取事件
     */
    @SubscribeEvent
    public static void onPickupXp(PlayerXpEvent.PickupXp event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        DomainRules rules = rulesFor(player);
        if (rules == null) {
            return;
        }
        Double multiplier = rules.rates().expGain();
        if (multiplier == null || multiplier == 1.0D) {
            return;
        }
        ExperienceOrb orb = event.getOrb();
        int current = orb.value;
        if (current <= 0) {
            return;
        }
        long scaled = Math.round(current * multiplier);
        orb.value = (int) Math.min(Integer.MAX_VALUE / 2, Math.max(1L, scaled));
    }

    /**
     * 睡眠时间检查：**玩家在领域里时允许任何时候上床（白天也算）**。
     *
     * <p>必须用 {@link SleepingTimeCheckEvent} 而不是 {@code PlayerSleepInBedEvent}：后者只拦
     * “尝试上床”，原版的“白天不能睡”判定在 {@code ServerPlayer#startSleepInBed} 里，清掉结果
     * 仍会走原版时间检查。这个事件用 {@code setResult(ALLOW)} 直接告诉游戏“现在可以睡”，
     * 并且同时覆盖“入睡检查”与“已在睡的持续检查”——领域拆掉或玩家离开后，下一次检查失败会
     * 按原版逻辑把人叫醒。</p>
     *
     * <p>“附近有怪物”不归这个事件管，仍然按原版拦人：随时可睡只放开时间，不放开安全。</p>
     *
     * @param event 睡眠时间检查事件
     */
    @SubscribeEvent
    public static void onSleepingTimeCheck(SleepingTimeCheckEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        DomainRules rules = rulesFor(player);
        // 只有风味显式写了 true 才放行；null（没设定）与 false（关闭随时可睡）都留给原版判定
        if (rules == null || !Boolean.TRUE.equals(rules.sleep())) {
            return;
        }
        event.setResult(Event.Result.ALLOW);
    }

    /**
     * 取玩家所在位置的领域规则快照。
     *
     * <p>{@code null} = 不在任何领域里（或领域总开关关闭）；返回 {@link DomainRules#EMPTY}
     * 表示“在领域里但这颗星没有风味”，此时各倍率为 {@code null}、{@code sleep} 为 {@code null}，
     * 各事件自然会跳过。</p>
     *
     * @param player 服务端玩家
     * @return 合并后的规则；不在领域里时返回 {@code null}
     */
    @Nullable
    private static DomainRules rulesFor(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return null;
        }
        return DomainIndex.rulesAt(level, player.blockPosition());
    }
}
