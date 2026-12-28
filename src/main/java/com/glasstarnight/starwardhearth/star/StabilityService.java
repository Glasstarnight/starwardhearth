package com.glasstarnight.starwardhearth.star;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.domain.Domain;
import com.glasstarnight.starwardhearth.domain.DomainIndex;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * 星引稳定度：伤害扣减、自然演变 / 恶化、材料修复与领域关闭的执行入口。
 *
 * <p><b>数据流</b>：星引活跃时，稳定度状态以 {@link StarRegistryData}（SavedData）为权威镜像，
 * 记录不依赖区块加载；方块实体在激活 / 解除 / 精准采集时负责携带身份上的数值。方块实体
 * 的显示字段在 {@code getUpdateTag()} 里由服务端按当前配置重算，客户端只读同步结果，
 * 因此联机服上客户端本地配置与服务端不同也不会显示错。</p>
 *
 * <p><b>时间基准</b>：统一使用主世界 {@code gameTime}（SavedData 本身也挂在主世界），而不是
 * 某个维度的 tick 或玩家 tick——稳定度按“绝对经过时间”推进，与玩家离线、星核区块是否加载
 * 无关。自然变化按错过的时间一次补齐，见 {@link StabilityMath#advance}。</p>
 *
 * <p><b>为什么每秒才扫描一次</b>：自然变化的最小单位是 10 秒起（配置允许 1 秒），每秒
 * 扫描一次既足够精确，又把“遍历所有活跃星引 + 已加载星核显示刷新”的开销压到可忽略；
 * 受伤事件则实时扣减，不等到下一次扫描。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StabilityService {

    /** 强制计入“敌对生物”的数据包标签（给未实现 Enemy 的模组 Boss 补洞）。 */
    private static final TagKey<EntityType<?>> HOSTILE_TAG = TagKey.create(Registries.ENTITY_TYPE,
            new ResourceLocation(StarwardHearth.MOD_ID, "stability_hostile"));

    /** 强制排除的“敌对生物”标签（默认放末影人 / 猪灵 / 僵尸猪灵这类被激怒才敌对的中立生物）。 */
    private static final TagKey<EntityType<?>> NEUTRAL_TAG = TagKey.create(Registries.ENTITY_TYPE,
            new ResourceLocation(StarwardHearth.MOD_ID, "stability_neutral"));

    /** 扫描间隔（刻）：每秒一次。 */
    private static final int SCAN_INTERVAL_TICKS = 20;

    /** 上次处理过的服务器实例，用来识别“换存档 / 重启”并避免把新世界的计时当成旧世界。 */
    @Nullable
    private static MinecraftServer trackedServer;

    /** 上次扫描时功能总开关的值，用来检测开启 / 关闭时刻（只给开关切换时做一次性重排与刷新）。 */
    private static boolean lastEnabled;

    /** 上次扫描时的设置快照；配置改动后只对齐上下限，只有时间参数变化才重排计时（null = 本世界首次扫描）。 */
    @Nullable
    private static StabilitySettings lastSettings;

    /** 上次校验修复材料表时的修订号；-1 = 尚未校验 / 新服务器。 */
    private static long lastRepairRulesRevision = -1L;

    /** 工具类，禁止实例化。 */
    private StabilityService() {
    }

    /**
     * 取主世界的游戏刻（全局时间基准，跨维度统一）。
     *
     * @param server 服务端
     * @return 游戏刻
     */
    private static long gameTime(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    /**
     * 激活时把方块实体携带的稳定度状态接回活跃注册表。
     *
     * <p>解除结构会从活跃注册表移除星引、但方块实体保留身份与稳定度；这里优先采用注册表里
     * 已有的状态（旧存档补登记），没有时才使用方块实体上的旧状态（解除后重新激活），两者
     * 都没有才按初始值创建。<b>解除 / 携带期间冻结</b>：方块实体上的旧状态在停用期间没有
     * 被推进，重新激活时从当前时刻重排下一次自然变化，不补算停用期间；注册表里已有的
     * 权威状态（旧存档补登记时已在活跃索引中）只做对齐，不改它正在走的计时。</p>
     *
     * @param level  星核所在维度
     * @param core   星核方块实体
     * @param starId 星核身份
     */
    public static void ensureOnActivation(ServerLevel level, StarCoreBlockEntity core, UUID starId) {
        StarRegistryData registry = StarRegistryData.get(level);
        StabilitySettings settings = StabilitySettings.fromConfig();
        long now = gameTime(level.getServer());
        StabilityState state = registry.stability(starId);
        boolean reactivating = false;
        if (state == null) {
            state = core.stabilityState();
            reactivating = state != null;
        }
        if (state == null) {
            // 机制关闭时也保存一份初始状态：之后开启时才能知道“这是刚激活的星引”，
            // 而不会把已经激活很久的星引误当成首次启用（见 enable 时的重排逻辑）
            state = StabilityMath.initial(settings, now, Config.stabilityEnabled);
        } else if (reactivating) {
            // 解除 / 携带期间冻结：停用期间没有推进，不能把旧 nextChangeTick 到现在的间隔
            // 一次性补出来；从现在重新等待首次演变，避免“刚装回去就雪崩 / 关闭”。
            state = StabilityMath.reschedule(state, settings, now);
        } else {
            state = StabilityMath.reconcile(state, settings);
        }
        registry.setStability(starId, state);
        core.setStabilityState(state);
    }

    /**
     * 取一件主手物品的修复量（服务端执行用本端配置；客户端的预测用星核同步下来的表，
     * 不经过这里）。
     *
     * @param stack 主手物品
     * @return 单次修复量；不是修复材料返回 0
     */
    public static double repairAmount(ItemStack stack) {
        return StabilityRepairRules.matchAmount(stack);
    }

    /**
     * 服务器每秒推进稳定度：初始化缺状态、自然演变 / 恶化、按需刷新已加载星核的显示。
     *
     * @param event 服务端 tick 事件
     */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        long now = gameTime(server);
        boolean newServer = trackedServer != server;
        if (newServer) {
            trackedServer = server;
            lastEnabled = Config.stabilityEnabled;
            lastSettings = null;
            lastRepairRulesRevision = -1L;
            if (!Config.stabilityEnabled) {
                return;
            }
        }
        if (now % SCAN_INTERVAL_TICKS != 0L) {
            return;
        }
        boolean enabled = Config.stabilityEnabled;
        boolean toggledOn = enabled && !lastEnabled;
        boolean toggledOff = !enabled && lastEnabled;
        lastEnabled = enabled;
        if (!enabled && !toggledOff) {
            return;
        }
        if (toggledOff) {
            // 关闭机制：不再推进，但要把已加载星核上的稳定度文字从客户端收回来
            refreshLoadedCores(server);
            ModNetwork.sync(server.overworld());
            return;
        }
        if (lastRepairRulesRevision != StabilityRepairRules.revision()) {
            lastRepairRulesRevision = StabilityRepairRules.revision();
            StabilityRepairRules.validate();
        }
        StabilitySettings settings = StabilitySettings.fromConfig();
        // 只有时间参数变化才需要重排所有星引的“无损失计时”；改倍率 / 上下限 / 初始值 / 步长
        // 只需对齐数值与上下限，不能让整服星引的计时无缘无故从当前时刻重新开始。
        boolean timingChanged = lastSettings != null
                && (lastSettings.firstTicks() != settings.firstTicks()
                || lastSettings.repeatTicks() != settings.repeatTicks());
        boolean reschedule = toggledOn || timingChanged;
        lastSettings = settings;
        StarRegistryData registry = StarRegistryData.get(server);
        boolean domainChanged = false;
        for (ResourceLocation dimension : registry.dimensions()) {
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
            for (StarEntry entry : registry.starsIn(dimension)) {
                StabilityState old = registry.stability(entry.id());
                StabilityState base;
                if (old == null) {
                    base = initialState(level, entry.pos(), now, settings, true);
                } else {
                    base = StabilityMath.reconcile(old, settings);
                }
                if (reschedule) {
                    base = StabilityMath.reschedule(base, settings, now);
                }
                // 配置离线改动（例如把下限再调低）后，旧状态可能停在“无排程但已不在边界”的
                // 状态；这里补一次排程，不让它因为计时器被清空而永远停住
                if (!reschedule && base.nextChangeTick() < 0L
                        && StabilityMath.nextAfterReset(base.value(), now, settings) >= 0L) {
                    base = StabilityMath.reschedule(base, settings, now);
                }
                StabilityState next = StabilityMath.advance(base, now, settings);
                if (old == null || !next.equals(old)) {
                    if (registry.setStability(entry.id(), next)) {
                        boolean wasClosed = old != null && old.closed();
                        if (wasClosed != next.closed()) {
                            domainChanged = true;
                        }
                    }
                }
                if (level != null && level.hasChunkAt(entry.pos())
                        && level.getBlockEntity(entry.pos()) instanceof StarCoreBlockEntity core) {
                    core.refreshStabilityDisplayIfNeeded(level);
                }
            }
        }
        if (domainChanged || toggledOn) {
            // 领域几何随“稳定度关闭”消失 / 出现：星空快照里的边界、挖掘倍率与颜色要跟着变
            ModNetwork.sync(server.overworld());
        }
    }

    /**
     * 服务器停止时清掉跟踪状态，防止把本轮世界的开关 / 设置快照带进下一个存档。
     *
     * @param event 服务器停止事件
     */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        trackedServer = null;
        lastEnabled = false;
        lastSettings = null;
        lastRepairRulesRevision = -1L;
    }

    /**
     * 刷新所有已加载星核的稳定度显示（开关关闭时只做一次“收回文字”）。
     *
     * @param server 服务端
     */
    private static void refreshLoadedCores(MinecraftServer server) {
        StarRegistryData registry = StarRegistryData.get(server);
        for (ResourceLocation dimension : registry.dimensions()) {
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
            if (level == null) {
                continue;
            }
            for (StarEntry entry : registry.starsIn(dimension)) {
                if (level.hasChunkAt(entry.pos())
                        && level.getBlockEntity(entry.pos()) instanceof StarCoreBlockEntity core) {
                    core.refreshStabilityDisplayIfNeeded(level);
                }
            }
        }
    }

    /**
     * 受伤结算：玩家在领域内对敌对生物造成伤害、或被敌对生物（含其弹射物）伤害时扣稳定值。
     *
     * <p>读的是 {@link LivingHurtEvent} 的伤害量（护甲 / 附魔减免前的原始伤害）。每个覆盖玩家的
     * 领域各扣一次，与领域几何索引使用同一套“玩家位置判定”；事件不取消、不改伤害。</p>
     *
     * @param event 生物受伤事件
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (!Config.stabilityEnabled || event.isCanceled()) {
            return;
        }
        float rawDamage = event.getAmount();
        if (!(rawDamage > 0.0F)) {
            return;
        }
        Entity victim = event.getEntity();
        Entity attacker = attackerOf(event.getSource());
        ServerPlayer player;
        if (victim instanceof ServerPlayer serverPlayer && isHostile(attacker)) {
            player = serverPlayer;
        } else if (attacker instanceof ServerPlayer serverPlayer && isHostile(victim)) {
            player = serverPlayer;
        } else {
            return;
        }
        ServerLevel level = player.serverLevel();
        List<Domain> domains = DomainIndex.domainsAt(level, player.blockPosition());
        if (domains.isEmpty()) {
            return;
        }
        StarRegistryData registry = StarRegistryData.get(level);
        StabilitySettings settings = StabilitySettings.fromConfig();
        long now = gameTime(level.getServer());
        boolean domainChanged = false;
        for (Domain domain : domains) {
            UUID id = domain.starId();
            StabilityState state = registry.stability(id);
            if (state == null) {
                state = initialState(level, domain.center(), now, settings, true);
                registry.setStability(id, state);
            }
            StabilityState next = StabilityMath.damage(state, rawDamage, now, settings);
            if (next.equals(state)) {
                continue;
            }
            if (registry.setStability(id, next) && state.closed() != next.closed()) {
                domainChanged = true;
            }
        }
        if (domainChanged) {
            ModNetwork.sync(level);
        }
    }

    /**
     * 材料修复：消耗一个材料并增加稳定值（不超过上限），重置无损失计时，修到 0 以上解除关闭。
     *
     * @param player 触发玩家
     * @param core   被右键的已激活星核
     * @param stack  主手里的修复材料
     * @return 已匹配材料并处理一次交互返回 {@code true}（满值提示也算已处理）；
     *         机制关闭、材料无效或星核没有身份时返回 {@code false}
     */
    public static boolean repair(ServerPlayer player, StarCoreBlockEntity core, ItemStack stack) {
        if (!Config.stabilityEnabled) {
            return false;
        }
        double amount = repairAmount(stack);
        if (!(amount > 0.0D)) {
            return false;
        }
        UUID id = core.getStarId();
        if (id == null) {
            return false;
        }
        ServerLevel level = player.serverLevel();
        StarRegistryData registry = StarRegistryData.get(level);
        StabilitySettings settings = StabilitySettings.fromConfig();
        long now = gameTime(level.getServer());
        StabilityState state = registry.stability(id);
        if (state == null) {
            state = core.stabilityState();
            if (state == null) {
                state = StabilityMath.initial(settings, now, true);
            } else {
                state = StabilityMath.reconcile(state, settings);
            }
            registry.setStability(id, state);
        }
        if (state.value() >= settings.max() - 1e-9D) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.stability.full"), true);
            return true;
        }
        boolean closedBefore = state.closed();
        StabilityState next = StabilityMath.repair(state, amount, now, settings);
        registry.setStability(id, next);
        core.setStabilityState(next);
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        player.displayClientMessage(Component.translatable(
                "message.starwardhearth.stability.repaired",
                StabilityMath.formatValue(next.value())), true);
        if (closedBefore != next.closed()) {
            ModNetwork.sync(level);
        }
        // 修复是主动交互，立刻刷新悬停框数据，不等每秒扫描
        core.refreshDisplay();
        return true;
    }

    /**
     * 为缺失状态的星引建立初始状态：优先用已加载方块实体携带的旧值，否则按配置初始值。
     *
     * @param level    所在维度（可为 {@code null}：维度未加载时无法读区块）
     * @param pos      星核坐标
     * @param now      当前游戏刻
     * @param settings 规则设置
     * @param schedule 是否排定自然变化
     * @return 初始 / 还原出的状态
     */
    private static StabilityState initialState(@Nullable ServerLevel level, BlockPos pos, long now,
                                               StabilitySettings settings, boolean schedule) {
        if (level != null && level.hasChunkAt(pos)
                && level.getBlockEntity(pos) instanceof StarCoreBlockEntity core) {
            StabilityState carried = core.stabilityState();
            if (carried != null) {
                return StabilityMath.reconcile(carried, settings);
            }
        }
        return StabilityMath.initial(settings, now, schedule);
    }

    /**
     * 判断一个实体是否属于本机制认为的“对玩家敌对生物”。
     *
     * <p>默认判据是原版 {@link Enemy} 标记（覆盖僵尸 / 骷髅 / 苦力怕 / 恶魂 / 末影龙等，也覆盖
     * 实现该标记的模组 Boss）；再叠加两个数据包标签让整合包补充或剔除：显式加入的优先，
     * 其次默认排除“被激怒才敌对”的中立生物，最后回落到 Enemy 标记。</p>
     *
     * @param entity 待判断的实体（可为 {@code null}）
     * @return 是敌对生物返回 {@code true}
     */
    private static boolean isHostile(@Nullable Entity entity) {
        if (!(entity instanceof Mob mob)) {
            return false;
        }
        if (mob.getType().is(HOSTILE_TAG)) {
            return true;
        }
        if (mob.getType().is(NEUTRAL_TAG)) {
            return false;
        }
        return mob instanceof Enemy;
    }

    /**
     * 取一次伤害的“责任攻击者”：弹射物取发射者，避免把箭本身当成来源。
     *
     * <p>原版箭矢 / 火球通常已经在 {@code getEntity()} 里给出施放者；这里再兜一层
     * {@code Projectile#getOwner() }，兼容只设置了直接实体的模组弹射物。</p>
     *
     * @param source 伤害来源
     * @return 责任攻击者；无法判定时返回 {@code null}
     */
    @Nullable
    private static Entity attackerOf(DamageSource source) {
        Entity attacker = source.getEntity();
        if (attacker instanceof Projectile projectile && projectile.getOwner() != null) {
            attacker = projectile.getOwner();
        }
        if (attacker == null) {
            Entity direct = source.getDirectEntity();
            if (direct instanceof Projectile projectile && projectile.getOwner() != null) {
                attacker = projectile.getOwner();
            }
        }
        return attacker;
    }
}
