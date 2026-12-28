package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.star.StarKey;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 观星星空的**过渡动画状态机**（进入 / 退出 / 切换星维度时的“东升西落”）。
 *
 * <p><b>模型</b>：整片星空被当成一个绕**北天极**旋转的刚体。北天极方向固定在世界里
 * （{@code starfield.transition.poleTiltDeg} 度仰角、正北），根据真实天球的规律，
 * “时间流逝”对应相位角**递减**：东边的星升起、西边的星落下，整片星空向西转。</p>
 *
 * <p><b>三个动作都只改相位与透明度</b>：</p>
 * <ol>
 *     <li><b>进入</b>：相位从 {@code +sweep} 快速回到 0，同时整体淡入——东侧地平线下的星星
 *         升上来，西侧的星星沿轨道落下，看起来就是星空从东方升起；</li>
 *     <li><b>退出</b>：相位从 0 继续向 {@code -sweep} 走、淡出——东边升、西边落；
 *         传送 / 死亡 / 换维度这类“视角会跳”的退出只做快速淡出，不做西落，避免穿帮；</li>
 *     <li><b>切换星维度</b>：旧星空向西落出、新星空从东方升入，两套星群在过渡期间同时绘制。</li>
 * </ol>
 *
 * <p><b>快速连切</b>：旧层不会立刻丢弃，而是进入退场列表继续播完；被切走或被退出时
 * 如果它还在入场 / 切换的半途，就从当前弧线位置继续向西落出（起点取当前弧线，不归零），
 * 所以仍然是连续的“东升西落”，不会原地淡出、也不会瞬移回基准线。</p>
 *
 * <p><b>观星期间完全静止</b>：相位停在 0、透明度为 1，不做任何逐帧推进——这也是
 * “每帧只做投影”的性能前提。</p>
 *
 * <p><b>时间基准</b>：用客户端 tick 计数 + 渲染 partialTick，而不是每帧乘衰减系数，
 * 因此动画时长与帧率无关；暂停（单人 Esc）时客户端 tick 停止，动画也会停住，恢复后继续。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StarFieldAnimation {

    /** 每秒多少客户端 tick。 */
    private static final double TICKS_PER_SECOND = 20.0D;

    /** 客户端 tick 时钟（只增不减，动画进度都相对它计算）。 */
    private static double clock;

    /** 当前正在显示的星空层（可能处于入场 / 退出动画中）。 */
    @Nullable
    private static Layer current;

    /** 退场中的旧星空层（向西落出或淡出）；快速连切时可能同时存在多层。 */
    private static final List<Layer> retiring = new ArrayList<>();

    /** 同时保留的退场层上限：超过后让最老的加速淡出，避免多套星群叠在一起过亮、拖慢绘制。 */
    private static final int MAX_RETIRING_LAYERS = 3;

    /** 工具类，禁止实例化。 */
    private StarFieldAnimation() {
    }

    /**
     * 客户端 tick：推进动画时钟。
     *
     * @param event 客户端 tick 事件
     */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            clock += 1.0D;
        }
    }

    /**
     * 进入观星模式：为当前星维度构建布局并播放“东升”入场。
     *
     * <p>重复右键同一台星核不会走到这里（{@link StargazingClient#enter} 已经挡掉），
     * 因此每次调用都是一次真正的重新进入。</p>
     *
     * @param core            脚下星核坐标（观测原点）
     * @param dimension       星维度（进入时即玩家所在维度）
     * @param playerDimension 玩家所在维度（用于判断“脚下这台”要不要排除）
     */
    public static void onEnter(BlockPos core, ResourceLocation dimension, ResourceLocation playerDimension) {
        // 上一次退出动画可能还没播完（蹲下退出后立刻又右键进入）：让它继续落完，
        // 直接丢掉会让上一片星空在屏幕上瞬间消失
        if (current != null) {
            if (!current.isLeaving()) {
                // 兜底仍在东升 / 静止的旧层：从当前弧线位置继续西落
                current.start(Kind.SWITCH_OUT, -sweepRadians(), 1.0F, 0.0F,
                        Config.starfieldSwitchSeconds, false);
            }
            addRetiring(current);
        }
        current = enterLayer(buildLayout(core, dimension, playerDimension));
    }

    /**
     * 切换星维度：旧星空向西落出，新星空从东方升入。
     *
     * <p>连续右键时旧层可能还在过渡中：从它当前的弧线位置接续向西落出（不重置进度、
     * 不原地淡出）；退场层继续播完才丢弃（最多同时保留 {@code MAX_RETIRING_LAYERS} 层，
     * 超出时最老的加速落完）。</p>
     *
     * @param core            观测原点（脚下星核坐标）
     * @param dimension       新的星维度
     * @param playerDimension 玩家所在维度
     */
    public static void onSwitchSky(BlockPos core, ResourceLocation dimension, ResourceLocation playerDimension) {
        StarFieldLayout layout = buildLayout(core, dimension, playerDimension);
        if (!Config.starfieldTransitionEnabled || Config.starfieldSwitchSeconds <= 0.0D) {
            current = restLayer(layout);
            retiring.clear();
            return;
        }
        if (current == null) {
            current = enterLayer(layout);
            return;
        }
        Layer old = current;
        if (!old.isLeaving()) {
            // 无论稳定还是在东升 / 切换半途，都从当前弧线位置继续西落：
            // start 会把终点改成西地平线，起点取当前 arc，因此不会瞬移回基准线
            old.start(Kind.SWITCH_OUT, -sweepRadians(), 1.0F, 0.0F,
                    Config.starfieldSwitchSeconds, false);
        }
        addRetiring(old);
        Layer fresh = new Layer(layout, sweepRadians(), 0.0F, Kind.SWITCH_IN, -1.0F);
        fresh.start(Kind.SWITCH_IN, 0.0F, 0.0F, 1.0F, Config.starfieldSwitchSeconds, true);
        current = fresh;
    }

    /**
     * 开始退出动画（不清理任何观星状态，状态清理仍由 {@link StargazingClient} 负责）。
     *
     * @param quick {@code true} = 只快速淡出（传送 / 死亡 / 换维度这类视角会跳的场景）；
     *              {@code false} = 完整西落 + 淡出
     */
    public static void beginExit(boolean quick) {
        if (current == null || current.isLeaving()) {
            return;
        }
        if (!Config.starfieldTransitionEnabled) {
            current = null;
            retiring.clear();
            return;
        }
        double seconds = quick ? Config.starfieldQuickExitSeconds : Config.starfieldExitSeconds;
        if (seconds <= 0.0D) {
            // 时长为 0 = 配置要求瞬间消失，不保留退场层
            current = null;
            retiring.clear();
            return;
        }
        if (quick) {
            // 视角马上要跳（传送 / 死亡 / 换维度）：不转向，只在当前位置淡出
            current.start(Kind.EXIT_QUICK, current.theta(), current.arc(), 0.0F, seconds, false);
        } else {
            // 完整西落：从当前弧线位置走到西地平线（半途被打断也不跳）
            current.start(Kind.EXIT_FULL, -sweepRadians(), 1.0F, 0.0F, seconds, false);
        }
    }

    /**
     * 渲染前一帧的准备：同步逻辑状态、推进动画，返回本帧需要绘制的图层。
     *
     * <p>调用方是 {@link StarRenderer}（渲染线程，每帧一次）。这里做四件事：</p>
     * <ol>
     *     <li>逻辑在观星 → 保证当前层存在、星核 / 星维度没变、星星数据没过期；</li>
     *     <li>逻辑已退出但没人通知 → 兜底走快速淡出；</li>
     *     <li>推进当前层与旧层的动画；</li>
     *     <li>清理已经播完的退出层，返回“当前层 + 旧层”。</li>
     * </ol>
     *
     * @param active           逻辑上是否处于观星模式
     * @param core             脚下星核坐标（不在观星时可为空）
     * @param displayDimension 当前星维度（不在观星时可为空）
     * @param playerDimension  玩家所在维度
     * @param partialTick      当前帧的 tick 插值（0~1）
     * @return 本帧要绘制的图层（可能为空）
     */
    public static List<Layer> prepareForRender(boolean active, @Nullable BlockPos core,
                                               @Nullable ResourceLocation displayDimension,
                                               ResourceLocation playerDimension, float partialTick) {
        if (active && core != null && displayDimension != null) {
            // 单星维度且服务端允许跨维度传送时，把全部维度的星星合进同一片星空；
            // 否则按当前星维度取星（单星维度 + 禁止跨维度 = 只显示本维度）
            boolean merged = Config.starfieldSingleSky && ClientGuideRules.crossDimensionEnabled();
            List<StarKey> keys = merged
                    ? ClientStarCache.allKeys()
                    : ClientStarCache.keysIn(displayDimension);
            StarKey guiding = ClientGuidingStar.key();
            if (current == null) {
                current = enterLayer(buildLayout(core, displayDimension, playerDimension));
            } else if (!current.layout.core().equals(core)
                    || !current.layout.dimension().equals(displayDimension)
                    || current.layout.merged() != merged) {
                // 换了星核、星维度或星维度模式：按“重新进入”处理（正常切维度走 onSwitchSky，这里只兜底）。
                // 旧层从当前弧线位置继续西落，别让它瞬间消失、也别原地淡出
                if (!current.isLeaving()) {
                    current.start(Kind.SWITCH_OUT, -sweepRadians(), 1.0F, 0.0F,
                            Config.starfieldSwitchSeconds, false);
                }
                addRetiring(current);
                current = enterLayer(buildLayout(core, displayDimension, playerDimension));
            } else if (current.layout.isStale(keys, guiding)) {
                // 星星数据变了（别人激活 / 拆除了星引）：原地换布局，保留当前动画进度
                current.replaceLayout(buildLayout(core, displayDimension, playerDimension));
            }
        } else if (current != null && !current.isLeaving()) {
            // 兜底：逻辑上已经退出，但没人通知动画（例如状态被静默清空）
            if (!Config.starfieldTransitionEnabled || Config.starfieldQuickExitSeconds <= 0.0D) {
                current = null;
                retiring.clear();
            } else {
                // 快速淡出：位置冻结在当前弧线位置，不跳回基准线
                current.start(Kind.EXIT_QUICK, current.theta(), current.arc(), 0.0F,
                        Config.starfieldQuickExitSeconds, false);
            }
        }

        double now = clock + partialTick;
        if (current != null) {
            current.update(now);
        }
        for (Layer layer : retiring) {
            layer.update(now);
        }
        if (current != null && current.isDone() && current.isLeaving()) {
            current = null;
        }
        retiring.removeIf(Layer::isDone);

        if (current == null && retiring.isEmpty()) {
            return List.of();
        }
        List<Layer> layers = new ArrayList<>(retiring.size() + 1);
        layers.addAll(retiring);
        if (current != null) {
            layers.add(current);
        }
        return layers;
    }

    /**
     * 清空所有图层（退出世界 / 换存档时调用）。
     *
     * <p>不做任何动画：世界都已经卸载了，没有继续绘制的意义。</p>
     */
    public static void reset() {
        current = null;
        retiring.clear();
    }

    /**
     * 星空此刻是否稳定（当前层没有在播入场 / 切换 / 退出动画，也没有旧的落出层）。
     *
     * <p>名字标签的“全部展开”只在稳定时生效：过渡动画里星点在屏幕上飞，标签跟着乱跑
     * 很花。过渡动画关闭或时长为 0 时图层直接归位，所以仍算稳定。</p>
     *
     * @return 可以安全展开全部星名时返回 {@code true}
     */
    public static boolean isStable() {
        return current != null && !current.isAnimating() && retiring.isEmpty();
    }

    /**
     * 把旧层转入退场列表。
     *
     * <p>同一层已经在列表里时不重复添加（快速连切时会被多次调用）；
     * 叠得超过上限时让最老的一层加速淡出，避免多套星空长时间叠在一起过亮。</p>
     *
     * @param layer 旧层
     */
    private static void addRetiring(Layer layer) {
        if (layer == null || retiring.contains(layer)) {
            return;
        }
        retiring.add(layer);
        int overflow = retiring.size() - MAX_RETIRING_LAYERS;
        for (int i = 0; i < overflow; i++) {
            retiring.get(i).hurryRetire();
        }
    }

    /**
     * 构建一份当前数据的布局。
     *
     * @param core            观测原点
     * @param dimension       星维度
     * @param playerDimension 玩家所在维度
     * @return 布局
     */
    private static StarFieldLayout buildLayout(BlockPos core, ResourceLocation dimension,
                                               ResourceLocation playerDimension) {
        boolean merged = Config.starfieldSingleSky && ClientGuideRules.crossDimensionEnabled();
        List<StarKey> keys = merged
                ? ClientStarCache.allKeys()
                : ClientStarCache.keysIn(dimension);
        return StarFieldLayout.build(dimension, core, playerDimension, merged,
                keys, ClientGuidingStar.key());
    }

    /**
     * 创建一个“静止”的图层（一次性完全显示，不做入场动画）。
     *
     * @param layout 布局
     * @return 图层
     */
    private static Layer restLayer(StarFieldLayout layout) {
        return new Layer(layout, 0.0F, 1.0F, Kind.IDLE, 0.0F);
    }

    /**
     * 创建一个“入场”图层：相位从 +sweep 回到 0、透明度从 0 到 1。
     *
     * @param layout 布局
     * @return 图层
     */
    private static Layer enterLayer(StarFieldLayout layout) {
        Layer layer = new Layer(layout, sweepRadians(), 0.0F, Kind.ENTER, -1.0F);
        if (!Config.starfieldTransitionEnabled || Config.starfieldEnterSeconds <= 0.0D) {
            layer.settle();
            return layer;
        }
        layer.start(Kind.ENTER, 0.0F, 0.0F, 1.0F, Config.starfieldEnterSeconds, true);
        return layer;
    }

    /**
     * 入场 / 退场 / 切换的相位摆幅（弧度）。
     *
     * <p>相位为正表示“星空更早的时刻”（星星更偏东、更低），时间流逝让相位向负方向走。
     * 摆幅越大，升落越夸张。</p>
     *
     * @return 摆幅（弧度）
     */
    private static float sweepRadians() {
        return (float) Math.toRadians(Config.starfieldSweepDegrees);
    }

    /**
     * 动画种类：决定播完后是“归位静止”还是“被清理”。
     */
    private enum Kind {
        /** 静止：不再推进。 */
        IDLE,
        /** 入场：+sweep → 0，淡入。 */
        ENTER,
        /** 完整退出：0 → -sweep，淡出。 */
        EXIT_FULL,
        /** 快速退出：只淡出，不转向。 */
        EXIT_QUICK,
        /** 切换维度时旧星空：0 → -sweep，淡出。 */
        SWITCH_OUT,
        /** 切换维度时新星空：+sweep → 0，淡入。 */
        SWITCH_IN
    }

    /**
     * 一个星空图层：一份布局 + 当前的相位与透明度。
     *
     * <p>图层不持有任何“谁在观星”的状态：逻辑状态在 {@link StargazingClient}，
     * 这里只负责“这一层现在该转多少度、多透明”。</p>
     */
    static final class Layer {

        /** 本层使用的天穹布局。 */
        private StarFieldLayout layout;

        /** 动画种类。 */
        private Kind kind;

        /** 当前相位（弧度，0 = 基准布局）。 */
        private float theta;

        /** 当前透明度（0~1）。 */
        private float alpha;

        /** 演出式升落的弧线参数：-1 = 东地平线，0 = 基准位置，1 = 西地平线。 */
        private float arc;

        /** 动画起点相位。 */
        private float fromTheta;

        /** 动画起点透明度。 */
        private float fromAlpha;

        /** 动画起点弧线参数（中断并重设动画时从当前 arc 接续，避免位置瞬移）。 */
        private float fromArc;

        /** 动画终点相位。 */
        private float toTheta;

        /** 动画终点透明度。 */
        private float toAlpha;

        /** 动画终点弧线参数。 */
        private float toArc;

        /** 动画开始的时钟值（tick）。 */
        private double startClock;

        /** 动画总时长（tick）；0 表示已完成。 */
        private float duration;

        /** 缓动方向：入场用 ease-out（先快后慢），退出用 ease-in（先慢后快）。 */
        private boolean easeOut;

        /** 动画是否已经播完。 */
        private boolean done;

        /**
         * 构造一个图层。
         *
         * @param layout 布局
         * @param theta  初始相位（弧度）
         * @param alpha  初始透明度
         * @param kind   动画种类
         * @param arc    初始弧线参数（-1 东地平线 / 0 基准 / 1 西地平线）
         */
        private Layer(StarFieldLayout layout, float theta, float alpha, Kind kind, float arc) {
            this.layout = layout;
            this.theta = theta;
            this.alpha = alpha;
            this.kind = kind;
            this.arc = arc;
            this.done = kind == Kind.IDLE;
        }

        /**
         * 启动一段动画。
         *
         * @param kind    动画种类
         * @param toTheta 终点相位
         * @param toArc   终点弧线参数（-1 / 0 / 1）
         * @param toAlpha 终点透明度
         * @param seconds 时长（秒）
         * @param easeOut 是否 ease-out 缓动
         */
        private void start(Kind kind, float toTheta, float toArc, float toAlpha, double seconds, boolean easeOut) {
            this.kind = kind;
            this.fromTheta = this.theta;
            this.fromAlpha = this.alpha;
            this.fromArc = this.arc;
            this.toTheta = toTheta;
            this.toArc = toArc;
            this.toAlpha = toAlpha;
            this.easeOut = easeOut;
            this.duration = (float) Math.max(0.0D, seconds * TICKS_PER_SECOND);
            this.startClock = StarFieldAnimation.clock;
            this.done = this.duration <= 0.0F;
            if (this.done) {
                this.theta = toTheta;
                this.arc = toArc;
                this.alpha = toAlpha;
            }
        }

        /**
         * 剩余时间太长时压缩到 0.2 秒（退场层叠得过多时用）。
         *
         * <p>仍然走西落（或原本就是快速淡出的保持原地淡出），不直接丢层——
         * 丢层会让屏幕上的星星瞬间少一片。</p>
         */
        private void hurryRetire() {
            final double hurrySeconds = 0.2D;
            if (this.done) {
                return;
            }
            double elapsed = (StarFieldAnimation.clock - this.startClock) / TICKS_PER_SECOND;
            double remaining = this.duration / TICKS_PER_SECOND - elapsed;
            if (this.kind == Kind.EXIT_QUICK) {
                // 原地淡出：只压缩剩余淡出时间
                if (remaining > hurrySeconds) {
                    start(Kind.EXIT_QUICK, this.theta, this.arc, 0.0F, hurrySeconds, false);
                }
                return;
            }
            if (this.isLeaving()) {
                // 正在完整西落：从当前位置加速走完
                if (remaining > hurrySeconds) {
                    start(Kind.EXIT_FULL, this.toTheta, this.toArc, 0.0F, hurrySeconds, false);
                }
                return;
            }
            // 还在静止 / 东升 / 切换入场：立刻从当前弧线位置加速西落
            if (remaining > hurrySeconds) {
                start(Kind.SWITCH_OUT, -sweepRadians(), 1.0F, 0.0F, hurrySeconds, false);
            }
        }

        /**
         * 立刻归位到静止状态（用于“过渡动画关闭”时保持原有观感）。
         */
        private void settle() {
            this.theta = 0.0F;
            this.alpha = 1.0F;
            this.arc = 0.0F;
            this.done = true;
            this.kind = Kind.IDLE;
        }

        /**
         * 按当前时钟推进动画。
         *
         * @param now 当前时钟（tick + partialTick）
         */
        private void update(double now) {
            if (this.done) {
                return;
            }
            float progress = (float) Math.min(1.0D, Math.max(0.0D, (now - this.startClock) / this.duration));
            float eased = this.easeOut
                    ? 1.0F - cube(1.0F - progress)
                    : progress * progress;
            this.theta = this.fromTheta + (this.toTheta - this.fromTheta) * eased;
            this.alpha = this.fromAlpha + (this.toAlpha - this.fromAlpha) * eased;
            this.arc = this.fromArc + (this.toArc - this.fromArc) * eased;
            if (progress >= 1.0F) {
                this.done = true;
                this.theta = this.toTheta;
                this.alpha = this.toAlpha;
                this.arc = this.toArc;
            }
        }

        /**
         * 立方。
         *
         * @param value 输入
         * @return 该值的立方
         */
        private static float cube(float value) {
            return value * value * value;
        }

        /** 本层使用的天穹布局。 */
        StarFieldLayout layout() {
            return this.layout;
        }

        /** 当前相位（弧度）。 */
        float theta() {
            return this.theta;
        }

        /** 当前透明度（0~1）。 */
        float alpha() {
            return this.alpha;
        }

        /** 当前演出式弧线参数（-1 东地平线，0 基准位置，1 西地平线）。 */
        float arc() {
            return this.arc;
        }

        /** 是否仍在播放过渡动画（静止时为 false）。 */
        boolean isAnimating() {
            return !this.done;
        }

        /** 是否是正在后退（不再作为可拾取的当前星空）。 */
        boolean isLeaving() {
            return this.kind == Kind.EXIT_FULL || this.kind == Kind.EXIT_QUICK;
        }

        /** 动画是否已经播完。 */
        boolean isDone() {
            return this.done;
        }

        /** 是否是“当前层”（拾取与名字标签只认它）。 */
        boolean isCurrent() {
            return this == StarFieldAnimation.current;
        }

        /**
         * 原地替换布局（星星数据变化时使用，保留当前相位 / 透明度 / 动画进度）。
         *
         * @param layout 新布局
         */
        void replaceLayout(StarFieldLayout layout) {
            this.layout = layout;
        }
    }
}
