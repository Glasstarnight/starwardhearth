package com.glasstarnight.starwardhearth.event;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.effect.ModEffects;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 流星形态（「星云滑行」）的服务端权威逻辑。
 *
 * <p>引路星选择「高空」落点时，玩家会被送到目标上方的天空里并获得
 * {@link ModEffects#NEBULA_GLIDE}。这个类负责把“流星形态”做成一套完整规则：</p>
 * <ol>
 *     <li><b>缓降</b>：每 tick 把玩家竖直速度夹到 {@code guidingStar.glideFallSpeed}
 *         （默认 0.6 格/tick，约 12 格/秒），同时清零坠落距离——流星形态期间不掉血；</li>
 *     <li><b>落地即结束</b>：一旦接触地面 / 进入水面，效果自动移除并结算落地，
 *         不会留下一个“还在天上”的空效果；</li>
 *     <li><b>蹲键解除</b>：客户端检测到玩家按下蹲键后发
 *         {@code ReleaseMeteorFormMessage}，服务端移除效果，并把玩家记进
 *         {@link #FALL_IMMUNE}——下一次真正落地时取消那一次坠落伤害，也就是需求里的
 *         “解除流星形态并免疫下次坠落伤害”；</li>
 *     <li><b>兜底</b>：效果本身有 {@code guidingStar.glideSeconds} 时限，超时自动失效；
 *         玩家退出时清掉免疫标记，避免集合无限增长。</li>
 * </ol>
 *
 * <p><b>为什么不用 {@code MobEffect#applyEffectTick}</b>：1.20.1 的效果 tick 在服务端与
 * 客户端各跑一次，两边同时改速度会与客户端预测互相拉扯。这里只在服务端的玩家 tick 末尾做
 * 一次权威修正。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MeteorFormHandler {

    /**
     * 已经解除流星形态、还欠一次「坠落免疫」的玩家 → 免疫失效的游戏时间。
     *
     * <p><b>为什么带到期时间而不是一个纯集合</b>：标记只在“解除形态后仍在空中”时写下，而
     * 玩家未必真的会摔伤——落进水里、被别的模组接住、切到创造模式飞行，这些情况都不会走到
     * {@code LivingFallEvent}。纯集合会把这些“白拿的免疫”一直留到某次真正的坠落，等于凭空
     * 多免一次伤害。因此这里同时记录到期时间，并由 {@link #pruneFallImmunity} 在玩家着陆 /
     * 入水 / 创造旁观 / 超时后主动作废。</p>
     *
     * <p>只在服务端主线程读写（玩家 tick / 落地事件都在主线程），普通 {@link HashMap} 即可。
     * 命中一次就移除——需求要的是“免疫**下一次**坠落伤害”，不是永久免摔。</p>
     */
    private static final Map<UUID, Long> FALL_IMMUNE_UNTIL = new HashMap<>();

    /**
     * 坠落免疫的最长有效期（tick）：60 秒。
     *
     * <p>正常的 160 格缓降约 13 秒，留足余量即可；真正的失效判据是“玩家已经落地 / 入水”，
     * 这个时限只是兜住“被传送、被别的东西挪走”等永远等不到落地的情况。</p>
     */
    private static final long FALL_IMMUNE_TIMEOUT_TICKS = 60L * 20L;

    /** 工具类，禁止实例化。 */
    private MeteorFormHandler() {
    }

    /**
     * 给玩家施加流星形态（传送完成后调用）。
     *
     * <p>重力与视角由原版负责，这里只给效果；下坠限速由 {@link #onPlayerTick} 每 tick 修正。
     * 时长读 {@code guidingStar.glideSeconds}，落地或蹲键解除都会提前结束。</p>
     *
     * @param player 刚被投放到高空的玩家
     */
    public static void applyForm(ServerPlayer player) {
        int ticks = Math.max(1, Config.guidingGlideSeconds) * 20;
        // 重新施加时刷新时长；不隐藏粒子（HUD 上要能看见自己正处在流星形态）
        player.addEffect(new MobEffectInstance(ModEffects.NEBULA_GLIDE.get(), ticks, 0, false, false, true));
        // 刚被送到高空：清掉传送路上可能积累的坠落距离，避免“还没开始滑行就记账”
        player.resetFallDistance();
        // 又进入流星形态了：上一次“解除后欠的那次免摔”已经不可能再兑现（这一次的落地
        // 由形态自己免），留着只会白送一次免疫给更之后的坠落
        FALL_IMMUNE_UNTIL.remove(player.getUUID());
    }

    /**
     * 解除流星形态（客户端按下蹲键时由网络包调用）。
     *
     * <p><b>不管这一 tick 服务端认为玩家在不在空中，都记一次坠落免疫。</b>服务端玩家的
     * {@code onGround} 由客户端移动包驱动、在落地前后有抖动，用它做“要不要免疫”的判断会让
     * 玩家明明还在空中却拿不到免疫（就是“解除后照样摔伤”的成因之一）。玩家如果真的已经
     * 站在地上，下一次 {@link #pruneFallImmunity} 会按“落地且坠落距离已归零”立刻把标记作废，
     * 不会白留。重复调用是安全的：没有效果时直接返回 {@code false}。</p>
     *
     * @param player 玩家
     * @return 这次调用确实解除了效果返回 {@code true}
     */
    public static boolean releaseForm(ServerPlayer player) {
        if (!player.hasEffect(ModEffects.NEBULA_GLIDE.get())) {
            return false;
        }
        player.removeEffect(ModEffects.NEBULA_GLIDE.get());
        player.resetFallDistance();
        // 解除后继续普通坠落，但那一次落地不扣血（LivingFallEvent 里消费这个标记）。
        // 记录到期时间：万一玩家落进水里 / 切创造模式，免疫不会一直挂到下一次真正摔落
        FALL_IMMUNE_UNTIL.put(player.getUUID(),
                player.level().getGameTime() + FALL_IMMUNE_TIMEOUT_TICKS);
        // 动作栏不再播报解除结果：形态消失（HUD 图标没了）+ 落地不受伤就是反馈
        return true;
    }

    /**
     * 服务端玩家 tick：流星形态期间限速、清零坠落距离，落地则结束形态。
     *
     * <p>{@code PlayerTickEvent} 在两端都会触发，这里用 {@code level().isClientSide} 挡掉
     * 客户端那一次，保证速度修正只有一个权威来源。</p>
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
        // 先维护「解除形态后的坠落免疫」——每 tick 检查一次，落地 / 入水 / 创造旁观 / 超时即作废。
        // 必须放在“没有效果就 return”之前，否则解除形态后的玩家根本走不到这里
        pruneFallImmunity(player);
        if (!player.hasEffect(ModEffects.NEBULA_GLIDE.get())) {
            return;
        }
        // 落地 / 入水 / 骑乘都视为“形态结束”：再挂着效果只会让 HUD 一直显示一个假状态
        if (player.onGround() || player.isInWater() || player.isInLava() || player.isPassenger()) {
            player.removeEffect(ModEffects.NEBULA_GLIDE.get());
            player.resetFallDistance();
            return;
        }
        double maxFall = Math.max(0.05D, Config.guidingGlideFallSpeed);
        Vec3 motion = player.getDeltaMovement();
        if (motion.y < -maxFall) {
            // 只夹竖直分量：水平方向仍由玩家自己操控，但整体轨迹明显是“竖直坠落”
            player.setDeltaMovement(motion.x, -maxFall, motion.z);
            // 服务端改速度要让客户端知道，否则客户端预测会继续按自由落体插值（画面抖）
            player.hurtMarked = true;
        }
        player.resetFallDistance();
    }

    /**
     * 作废已经不再需要的坠落免疫。
     *
     * <p>免疫只在“解除形态后仍在空中、且尚未落地”的这段时间有意义。以下任一情况说明那一次
     * 坠落已经结束（或者根本不会受伤），标记必须立刻丢掉，否则它会一直留到玩家下一次真正
     * 摔落时被白白消费——也就是“掉进水里 / 切创造模式之后，下一次摔伤莫名不疼”：</p>
     * <ul>
     *     <li>玩家已经落地 <b>并且坠落距离已经被结算清零</b>（真正的坠落已经在
     *         {@code LivingFallEvent} 里结算过，或者本来就不够摔伤）；</li>
     *     <li>玩家在水里 / 岩浆里（落水不触发坠落伤害）；</li>
     *     <li>玩家在创造 / 旁观模式，或正在骑乘（都不会因落地受伤）；</li>
     *     <li>超过 {@link #FALL_IMMUNE_TIMEOUT_TICKS} 兜底时限（被传送 / 被别的东西挪走时
     *         可能永远等不到落地）。</li>
     * </ul>
     *
     * <p><b>为什么落地判据必须带上“坠落距离已清零”</b>：服务端玩家的竖直位移与 {@code onGround}
     * 是在处理客户端移动包时更新的，而 {@code LivingFallEvent} 要等坠落真正结算（同一个落地位移
     * 被 {@code checkFallDamage} 消费）才派发。两者之间有先后差，如果这里只看 {@code onGround}，
     * 就会在事件赶来消费免疫之前先把标记删掉——表现就是“按蹲键解除后照样摔伤”。{@code fallDistance}
     * 只在结算完（或被我们清零）之后才是 0，因此 {@code onGround && fallDistance <= 0} 既不会抢跑，
     * 也不会把已经落地却没摔伤（落点不足 3 格）的标记留到下一次。</p>
     *
     * @param player 服务端玩家（每 tick 调用一次）
     */
    private static void pruneFallImmunity(ServerPlayer player) {
        Long until = FALL_IMMUNE_UNTIL.get(player.getUUID());
        if (until == null) {
            return;
        }
        long now = player.level().getGameTime();
        boolean landed = (player.onGround() && player.fallDistance <= 0.0F)
                || player.isInWater() || player.isInLava()
                || player.isPassenger() || player.isCreative() || player.isSpectator();
        if (landed || now >= until) {
            FALL_IMMUNE_UNTIL.remove(player.getUUID());
        }
    }

    /**
     * 落地事件：流星形态期间免摔；解除形态后的那一次坠落也免摔。
     *
     * @param event 生物落地事件
     */
    @SubscribeEvent
    public static void onLivingFall(LivingFallEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide) {
            return;
        }
        if (player.hasEffect(ModEffects.NEBULA_GLIDE.get())) {
            event.setCanceled(true);
            player.resetFallDistance();
            return;
        }
        if (FALL_IMMUNE_UNTIL.remove(player.getUUID()) != null) {
            // 需求：按下蹲键解除流星形态后，免疫“下一次”坠落伤害——消费掉这次标记
            event.setCanceled(true);
            player.resetFallDistance();
            // 动作栏不再播报“安然落地”：玩家发现自己没掉血就是最好的反馈
        }
    }

    /**
     * 玩家退出时清掉坠落免疫标记，避免集合随在线人数无限增长。
     *
     * @param event 玩家登出事件
     */
    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            FALL_IMMUNE_UNTIL.remove(player.getUUID());
        }
    }
}
