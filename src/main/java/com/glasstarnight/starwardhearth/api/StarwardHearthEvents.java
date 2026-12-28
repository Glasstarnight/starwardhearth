package com.glasstarnight.starwardhearth.api;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.eventbus.api.Event;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * 主模组内部时机的自定义 Forge 事件（用 {@code MinecraftForge.EVENT_BUS} 订阅）。
 *
 * <p>这里放**原版/Forge 观察不到**的时刻，以及需要统一领域语义的动作入口：
 * 破坏 / 放置 / 攻击 / 跳跃统一走可取消的 {@link DomainAction}（其中跳跃原版没有
 * 可取消的前置事件）。交互、弹射物命中这类仍然直接用 Forge 原版事件加
 * {@link StarwardHearthApi} 查询。事件都在服务端主线程触发。</p>
 */
public final class StarwardHearthEvents {

    /** 工具类，禁止实例化。 */
    private StarwardHearthEvents() {
    }

    /**
     * 原语 / 资源两张注册表<b>即将冻结</b>的通知（冻结前发出，服务端主线程）。
     *
     * <p>这是最后一个注册窗口：监听者可以在这里调用
     * {@link FlavorPrimitiveRegistry#register} 与 {@link FlavorResourceRegistry#register}。
     * 触发时机是服务器第一次数据包重载、{@code FlavorLoader} 开始解析风味之前；之后冻结，
     * 再注册会抛 {@link IllegalStateException}。事件只在首次冻结前发一次。</p>
     */
    public static final class RegistriesFreezing extends Event {
    }

    /**
     * 原语 / 资源两张注册表<b>已经冻结</b>的通知（冻结后发出，服务端主线程）。
     *
     * <p>只读通知，不提供取消：此时再注册会抛异常。注册入口请用 mod 构造、
     * {@code FMLCommonSetupEvent} 或 {@link RegistriesFreezing}。</p>
     */
    public static final class RegistriesFrozen extends Event {
    }

    /**
     * 领域的玩家动作前置事件（可取消，服务端主线程）。
     *
     * <p><b>语义</b>：玩家位于至少一个领域内、即将执行动作时，主模组按玩家所在方块坐标查
     * {@link StarwardHearthApi#rulesAt}（多个领域叠加后的位置面规则），然后发出本事件。
     * 附属应在这里读取 {@link #rules()}（含外部资源合并值）决定是否收费 / 惩罚；调用
     * {@link #setCanceled(boolean)} 取消后，主模组会取消原动作：破坏 / 放置 / 攻击取消对应的
     * Forge 事件；跳跃则清零竖直速度，使玩家实际不离地。跳跃的取消点在
     * {@code LivingJumpEvent}（起跳速度已写入、本 tick 位移尚未发生），这是 1.20.1 服务端能
     * 在离地前拦下的最早位置；原版的跳跃统计与食物消耗可能已经记录，无法撤回。</p>
     *
     * <p><b>范围</b>：只覆盖 {@code BREAK} / {@code PLACE} / {@code ATTACK} / {@code JUMP}；
     * 事件只在玩家确实在领域内时触发（领域里没有风味时也会触发，此时规则为空值但
     * {@link #rules()} 非空）。冷却、提示节流与重复触发去重仍由监听者自己维护——主模组不会
     * 替附属合并或限流多次动作。</p>
     */
    public static final class DomainAction extends Event {

        /** 动作种类。 */
        public enum Kind {
            /** 玩家即将破坏方块。 */
            BREAK,
            /** 玩家即将放置方块。 */
            PLACE,
            /** 玩家即将攻击实体。 */
            ATTACK,
            /** 玩家起跳（站在地面按跳键；取消会清零竖直速度）。 */
            JUMP
        }

        /** 动作种类。 */
        private final Kind kind;

        /** 执行动作的玩家。 */
        private final ServerPlayer player;

        /** 采样规则的玩家方块坐标。 */
        private final BlockPos position;

        /** 该坐标多个领域叠加后的位置面规则（非空）。 */
        private final DomainRuleView rules;

        /** 破坏 / 放置的目标方块坐标；其它动作可为空。 */
        @Nullable
        private final BlockPos targetPos;

        /** 攻击的目标实体；其它动作可为空。 */
        @Nullable
        private final Entity target;

        /**
         * @param kind      动作种类
         * @param player    执行动作的玩家
         * @param position  规则采样的玩家方块坐标
         * @param rules     叠加后的位置面规则
         * @param targetPos 目标方块坐标，可为 {@code null}
         * @param target    目标实体，可为 {@code null}
         */
        public DomainAction(Kind kind, ServerPlayer player, BlockPos position, DomainRuleView rules,
                            @Nullable BlockPos targetPos, @Nullable Entity target) {
            this.kind = Objects.requireNonNull(kind, "kind");
            this.player = Objects.requireNonNull(player, "player");
            this.position = Objects.requireNonNull(position, "position").immutable();
            this.rules = Objects.requireNonNull(rules, "rules");
            this.targetPos = targetPos == null ? null : targetPos.immutable();
            this.target = target;
        }

        /** @return 动作种类 */
        public Kind kind() {
            return kind;
        }

        /** @return 执行动作的玩家 */
        public ServerPlayer player() {
            return player;
        }

        /** @return 玩家所在的服务端维度（与玩家当前位置一致） */
        public ServerLevel level() {
            return player.serverLevel();
        }

        /** @return 采样规则的玩家方块坐标 */
        public BlockPos position() {
            return position;
        }

        /** @return 该位置多个领域叠加后的位置面规则 */
        public DomainRuleView rules() {
            return rules;
        }

        /** @return 破坏 / 放置的目标方块坐标；其它动作为 {@code null} */
        @Nullable
        public BlockPos targetPos() {
            return targetPos;
        }

        /** @return 攻击的目标实体；其它动作为 {@code null} */
        @Nullable
        public Entity target() {
            return target;
        }

        /**
         * 本事件可取消：取消会阻止这次动作（跳跃清除本次跳跃输入）。
         *
         * @return 恒为 {@code true}
         */
        @Override
        public boolean isCancelable() {
            return true;
        }
    }

    /**
     * 玩家在领域内时的每秒节拍（主模组自己的效果处理完之后触发）。
     *
     * <p>触发频率与主模组的领域节拍一致（约每 20 tick 一次，且只在玩家处于领域内时）；
     * 不是每 tick 事件。{@code rules} 是该位置多个领域合并后的最终规则。</p>
     */
    public static final class DomainPlayerTick extends Event {

        /** 在线玩家。 */
        private final ServerPlayer player;

        /** 玩家此刻命中的领域（按索引顺序）。 */
        private final List<DomainContext> domains;

        /** 合并后的位置面规则视图。 */
        private final DomainRuleView rules;

        /**
         * @param player  玩家
         * @param domains 命中的领域
         * @param rules   合并后的规则
         */
        public DomainPlayerTick(ServerPlayer player, List<DomainContext> domains, DomainRuleView rules) {
            this.player = player;
            this.domains = List.copyOf(domains);
            this.rules = rules;
        }

        /** @return 玩家 */
        public ServerPlayer player() {
            return player;
        }

        /** @return 玩家此刻命中的领域 */
        public List<DomainContext> domains() {
            return domains;
        }

        /** @return 合并后的位置面规则 */
        public DomainRuleView rules() {
            return rules;
        }
    }

    /**
     * 每个领域每秒一次（与该领域里有没有玩家无关）。
     *
     * <p>供需要按领域驱动实体/方块的附属原语使用；监听者自己查领域内实体（AABB）即可。</p>
     */
    public static final class DomainTick extends Event {

        /** 领域所在维度。 */
        private final ServerLevel level;

        /** 领域上下文。 */
        private final DomainContext domain;

        /**
         * @param level  维度
         * @param domain 领域
         */
        public DomainTick(ServerLevel level, DomainContext domain) {
            this.level = level;
            this.domain = domain;
        }

        /** @return 领域所在维度 */
        public ServerLevel level() {
            return level;
        }

        /** @return 领域上下文 */
        public DomainContext domain() {
            return domain;
        }
    }

    /**
     * 玩家跨入某颗星核的领域（每秒边沿检测；首次登录采样只做初始化，不算进入）。
     */
    public static final class DomainEnter extends Event {

        /** 玩家。 */
        private final ServerPlayer player;

        /** 进入的领域。 */
        private final DomainContext domain;

        /**
         * @param player 玩家
         * @param domain 进入的领域
         */
        public DomainEnter(ServerPlayer player, DomainContext domain) {
            this.player = player;
            this.domain = domain;
        }

        /** @return 玩家 */
        public ServerPlayer player() {
            return player;
        }

        /** @return 进入的领域 */
        public DomainContext domain() {
            return domain;
        }
    }

    /**
     * 玩家离开某颗星核的领域（每秒边沿检测；用离开前的领域上下文，含它的规则与风味）。
     */
    public static final class DomainLeave extends Event {

        /** 玩家。 */
        private final ServerPlayer player;

        /** 离开的领域。 */
        private final DomainContext domain;

        /**
         * @param player 玩家
         * @param domain 离开的领域
         */
        public DomainLeave(ServerPlayer player, DomainContext domain) {
            this.player = player;
            this.domain = domain;
        }

        /** @return 玩家 */
        public ServerPlayer player() {
            return player;
        }

        /** @return 离开的领域 */
        public DomainContext domain() {
            return domain;
        }
    }

    /**
     * 伤害最终结算后的时机（主模组的领域伤害规则已应用，其他 mod 的 {@code LivingDamageEvent}
     * 监听也已按优先级完成后触发）。
     *
     * <p>只在受害者或攻击者位于领域内时触发；{@link #setAmount} 可以改写最终伤害值
     * （例如"吸血"附属在这里读最终伤害再回血）。</p>
     */
    public static final class DomainDamage extends Event {

        /** 受害者。 */
        private final LivingEntity victim;

        /** 攻击者（可为空，例如自然伤害/环境伤害）。 */
        @Nullable
        private final Entity attacker;

        /** 伤害源。 */
        private final DamageSource source;

        /** 最终伤害值（可被监听者改写）。 */
        private float amount;

        /**
         * @param victim   受害者
         * @param attacker 攻击者，可为 {@code null}
         * @param source   伤害源
         * @param amount   伤害值
         */
        public DomainDamage(LivingEntity victim, @Nullable Entity attacker, DamageSource source, float amount) {
            this.victim = victim;
            this.attacker = attacker;
            this.source = source;
            this.amount = amount;
        }

        /** @return 受害者 */
        public LivingEntity victim() {
            return victim;
        }

        /** @return 攻击者，可为 {@code null} */
        @Nullable
        public Entity attacker() {
            return attacker;
        }

        /** @return 伤害源 */
        public DamageSource source() {
            return source;
        }

        /** @return 当前伤害值 */
        public float amount() {
            return amount;
        }

        /**
         * 改写最终伤害值。
         *
         * @param amount 新的伤害值
         */
        public void setAmount(float amount) {
            this.amount = amount;
        }
    }

    /**
     * 一颗星核成功激活并登记进活跃索引时触发（只读通知，服务端主线程）。
     *
     * <p>在登记数据写入、本次星空同步完成之后发出；旧存档“已激活但索引里缺失”的补登记
     * 路径不算激活，不会触发本事件。没有可指向的方块实体时（例如已被拆掉）也不会触发。</p>
     */
    public static final class StarCoreActivated extends Event {

        /** 所在维度。 */
        private final ResourceLocation dimension;

        /** 星核坐标。 */
        private final BlockPos pos;

        /** 星核身份。 */
        private final UUID starId;

        /** 星引等级。 */
        private final int level;

        /** 触发这次激活的玩家。 */
        @Nullable
        private final Player actor;

        /**
         * @param dimension 所在维度
         * @param pos       星核坐标
         * @param starId    星核身份
         * @param level     星引等级
         * @param actor     触发激活的玩家
         */
        public StarCoreActivated(ResourceLocation dimension, BlockPos pos, UUID starId, int level,
                                 @Nullable Player actor) {
            this.dimension = Objects.requireNonNull(dimension, "dimension");
            this.pos = Objects.requireNonNull(pos, "pos").immutable();
            this.starId = Objects.requireNonNull(starId, "starId");
            this.level = Math.max(1, level);
            this.actor = actor;
        }

        /** @return 所在维度 */
        public ResourceLocation dimension() {
            return dimension;
        }

        /** @return 星核坐标 */
        public BlockPos pos() {
            return pos;
        }

        /** @return 星核身份 */
        public UUID starId() {
            return starId;
        }

        /** @return 星引等级 */
        public int level() {
            return level;
        }

        /** @return 触发激活的玩家 */
        @Nullable
        public Player actor() {
            return actor;
        }
    }

    /**
     * 一颗已登记星核被拆除 / 替换 / 炸毁 / 命令清除后触发（只读通知，服务端主线程）。
     *
     * <p>携带的是拆除前的快照；是否由哪名玩家、什么原因触发目前不在事件里，避免把
     * {@code onRemove} 这条汇总路径猜不准的因果关系固定成契约。</p>
     */
    public static final class StarCoreRemoved extends Event {

        /** 拆除前的星核快照。 */
        private final StarView star;

        /**
         * @param star 拆除前的星核快照
         */
        public StarCoreRemoved(StarView star) {
            this.star = Objects.requireNonNull(star, "star");
        }

        /** @return 拆除前的星核快照 */
        public StarView star() {
            return star;
        }
    }

    /**
     * 星核风味发生实际变化时触发（只读通知，服务端主线程）。
     *
     * <p>在风味写入方块实体 / 活跃注册表并完成同步之后发出；只在等级真的发生变化时触发。
     * 命令入口没有具体玩家，{@link #actor()} 为 {@code null}；未激活星核还没有排进活跃索引，
     * {@link #starId()} 可能为 {@code null}。</p>
     */
    public static final class FlavorChanged extends Event {

        /** 变化来源。 */
        public enum Source {
            /** 玩家把材料丢到星核上方。 */
            TOSS,
            /** 玩家用褪星露取下。 */
            DETACH,
            /** 玩家把风味结晶贴回。 */
            CRYSTAL,
            /** 管理员命令直接设定。 */
            COMMAND
        }

        /**
         * 单条风味的变化。
         *
         * @param flavorId 风味 ID
         * @param oldLevel 变化前等级（0 = 原本没有）
         * @param newLevel 变化后等级（0 = 已移除）
         */
        public record Change(ResourceLocation flavorId, int oldLevel, int newLevel) {
        }

        /** 所在维度。 */
        private final ResourceLocation dimension;

        /** 星核坐标。 */
        private final BlockPos pos;

        /** 星核身份；未激活时可能为 {@code null}。 */
        @Nullable
        private final UUID starId;

        /** 操作玩家；命令改级时为 {@code null}。 */
        @Nullable
        private final Player actor;

        /** 变化来源。 */
        private final Source source;

        /** 本次发生变化的风味（只包含真正变了的条目）。 */
        private final List<Change> changes;

        /**
         * @param dimension 所在维度
         * @param pos       星核坐标
         * @param starId    星核身份，可为 {@code null}
         * @param actor     操作玩家，可为 {@code null}
         * @param source    变化来源
         * @param changes   本次发生变化的条目
         */
        public FlavorChanged(ResourceLocation dimension, BlockPos pos, @Nullable UUID starId,
                             @Nullable Player actor, Source source, List<Change> changes) {
            this.dimension = Objects.requireNonNull(dimension, "dimension");
            this.pos = Objects.requireNonNull(pos, "pos").immutable();
            this.starId = starId;
            this.actor = actor;
            this.source = Objects.requireNonNull(source, "source");
            this.changes = List.copyOf(Objects.requireNonNull(changes, "changes"));
        }

        /** @return 所在维度 */
        public ResourceLocation dimension() {
            return dimension;
        }

        /** @return 星核坐标 */
        public BlockPos pos() {
            return pos;
        }

        /** @return 星核身份；未激活时可能为 {@code null} */
        @Nullable
        public UUID starId() {
            return starId;
        }

        /** @return 操作玩家；命令改级时为 {@code null} */
        @Nullable
        public Player actor() {
            return actor;
        }

        /** @return 变化来源 */
        public Source source() {
            return source;
        }

        /** @return 本次发生变化的风味条目 */
        public List<Change> changes() {
            return changes;
        }
    }

    /**
     * 一次星引传送真正成功后触发（只读通知，服务端主线程）。
     *
     * <p>在玩家位置、代价（星核费用 / 观星镜充能）、落点落地形态与表现都结算完之后发出；
     * 失败或未执行传送不触发。</p>
     */
    public static final class StarTeleportCompleted extends Event {

        /** 传送来源。 */
        public enum Kind {
            /** 观星长按选中星核传送。 */
            CORE,
            /** 观星镜传送。 */
            MIRROR,
            /** 传送到我自己的引路星。 */
            GUIDING_STAR
        }

        /** 传送的玩家。 */
        private final ServerPlayer player;

        /** 传送来源。 */
        private final Kind kind;

        /** 出发维度。 */
        private final ResourceLocation fromDimension;

        /** 出发坐标（传送前玩家所在方块）。 */
        private final BlockPos fromPos;

        /** 到达维度。 */
        private final ResourceLocation toDimension;

        /** 到达坐标（传送后玩家所在方块）。 */
        private final BlockPos toPos;

        /** 目标身份：星核传送为星核 UUID；引路星传送为引路星记录 UUID。 */
        @Nullable
        private final UUID targetId;

        /**
         * @param player        传送的玩家
         * @param kind          传送来源
         * @param fromDimension 出发维度
         * @param fromPos       出发坐标
         * @param toDimension   到达维度
         * @param toPos         到达坐标
         * @param targetId      目标身份，可为 {@code null}
         */
        public StarTeleportCompleted(ServerPlayer player, Kind kind, ResourceLocation fromDimension, BlockPos fromPos,
                                     ResourceLocation toDimension, BlockPos toPos, @Nullable UUID targetId) {
            this.player = Objects.requireNonNull(player, "player");
            this.kind = Objects.requireNonNull(kind, "kind");
            this.fromDimension = Objects.requireNonNull(fromDimension, "fromDimension");
            this.fromPos = Objects.requireNonNull(fromPos, "fromPos").immutable();
            this.toDimension = Objects.requireNonNull(toDimension, "toDimension");
            this.toPos = Objects.requireNonNull(toPos, "toPos").immutable();
            this.targetId = targetId;
        }

        /** @return 传送的玩家 */
        public ServerPlayer player() {
            return player;
        }

        /** @return 传送来源 */
        public Kind kind() {
            return kind;
        }

        /** @return 出发维度 */
        public ResourceLocation fromDimension() {
            return fromDimension;
        }

        /** @return 出发坐标 */
        public BlockPos fromPos() {
            return fromPos;
        }

        /** @return 到达维度 */
        public ResourceLocation toDimension() {
            return toDimension;
        }

        /** @return 到达坐标 */
        public BlockPos toPos() {
            return toPos;
        }

        /** @return 目标身份；可为 {@code null} */
        @Nullable
        public UUID targetId() {
            return targetId;
        }
    }
}
