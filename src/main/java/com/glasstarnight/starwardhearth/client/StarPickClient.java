package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.glasstarnight.starwardhearth.network.SetStarIgnoredMessage;
import com.glasstarnight.starwardhearth.network.StarTeleportMessage;
import com.glasstarnight.starwardhearth.star.StarKey;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 观星模式的“选星”状态机（客户端）。
 *
 * <p>交互方式：观星模式中按住鼠标左键，准星附近（像素半径可配置）最近的一颗星
 * 被锁定；持续按住同一个目标达到配置时长（默认 2 秒）后，向服务端发出传送请求，
 * 并静默退出观星模式。松开左键、准星移开、换目标都会把进度清零。</p>
 *
 * <p>屏幕坐标由 {@link StarRenderer} 每帧写入（渲染时它已经有完整的视图 / 投影
 * 矩阵），本类只负责“准星到星点的像素距离”与长按计时，不重复计算投影。</p>
 *
 * <p>{@link #hovered()} 暴露“此刻准星指着哪颗星”，不依赖左键是否按下：
 * 观星界面的星星名字标签（{@link StarNameLabelRenderer}）用它来决定显示谁的名字，
 * 保证“显示名字的那颗星”与“长按会传送过去的那颗星”始终是同一颗。</p>
 *
 * <p>左键原本的攻击 / 挖掘语义由 {@link StargazingInputHandler} 在观星期间掐掉，
 * 所以这里可以直接读取物理左键状态（GLFW），不受 KeyMapping 被强制抬起的影响。</p>
 *
 * <p>长按进度、帧缓冲与悬停缓存都寄存在 {@link StargazingClient} 持有的
 * {@link StargazingSession} 上；本类只保留状态机逻辑与对外只读入口。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StarPickClient {

    /** 两次长按之间的确认窗口：5 秒（要留够玩家松手 + 重新长按的时间）。 */
    private static final int HIDE_CONFIRM_TICKS = 100;

    /** 工具类，禁止实例化。 */
    private StarPickClient() {
    }

    /**
     * 渲染器开始写本帧星点前调用：清空有效数量并复用上一帧的 ScreenStar 对象。
     */
    public static void beginFrame() {
        StargazingClient.session().clearFrame();
    }

    /**
     * 渲染器每画完一颗本帧可见的星点后调用一次。
     *
     * @param star    星星标识（维度 + 星核坐标）
     * @param screenX 屏幕像素 X
     * @param screenY 屏幕像素 Y
     */
    public static void addFrameStar(StarKey star, float screenX, float screenY) {
        StargazingSession session = StargazingClient.session();
        ScreenStar entry;
        if (session.screenStarCount < session.screenStars.size()) {
            entry = session.screenStars.get(session.screenStarCount);
            entry.reset(star, screenX, screenY);
        } else {
            entry = new ScreenStar(star, screenX, screenY);
            session.screenStars.add(entry);
        }
        session.screenStarCount++;
    }

    /**
     * 渲染器本帧没有可画图层时调用：清空有效星点（保留缓冲容量）。
     */
    public static void clearFrame() {
        StargazingClient.session().clearFrame();
    }

    /**
     * 最近一帧里所有星点的屏幕坐标。
     *
     * <p>只含当前星维度、本帧真的画出来的星星；星名全部展开时由
     * {@link StarNameLabelRenderer} 遍历它为每颗星画名字。</p>
     *
     * @return 本帧星点列表（有效区段的只读视图；渲染器下一帧开始写入后失效）
     */
    public static List<ScreenStar> screenStars() {
        StargazingSession session = StargazingClient.session();
        return session.screenStars.subList(0, session.screenStarCount);
    }

    /**
     * 渲染端每帧写入「视角收缩对星点屏幕偏移的放大倍数」。
     *
     * <p>必须在 FOV 计算时（{@code ViewportEvent.ComputeFov}）与星点投影所用的是
     * 同一个 FOV，否则半径补偿与实际画面不一致。传入非法值（≤0 / NaN / 无穷大）
     * 时一律按 1.0 处理，避免除零式的判定崩坏。</p>
     *
     * @param scale 放大倍数（1.0 表示画面未拉近）
     */
    public static void acceptAimScale(float scale) {
        StargazingClient.session().aimScale = (scale > 0.0F && Float.isFinite(scale)) ? scale : 1.0F;
        invalidateHovered();
    }

    /** 让 hovered() 的缓存失效（星点列表或视角缩放变化时调用）。 */
    private static void invalidateHovered() {
        StargazingSession session = StargazingClient.session();
        session.hoveredComputed = false;
        session.hoveredCache = null;
    }

    /**
     * 当前长按锁定的星星。
     *
     * @return 锁定目标（维度 + 星核坐标）；没有目标时为 {@code null}
     */
    @Nullable
    public static StarKey holdTarget() {
        return StargazingClient.session().holdTarget;
    }

    /**
     * 当前长按进度（0~1），供渲染器做星星渐暗与 FOV 收缩。
     *
     * @return 长按进度；不在观星模式或没有目标时为 0
     */
    public static float holdProgress() {
        StargazingSession session = StargazingClient.session();
        if (session.holdTarget == null || !StargazingClient.isActive() || !Config.stargazingEnabled) {
            return 0.0F;
        }
        int required = requiredTicks();
        if (required <= 0) {
            return 0.0F;
        }
        return Math.min(1.0F, (float) session.holdTicks / (float) required);
    }

    /**
     * 清空长按状态（不动本帧的屏幕坐标缓存）。
     */
    private static void clearHold() {
        StargazingClient.session().clearHold();
    }

    /**
     * 完全重置：长按状态与屏幕坐标缓存一起清空（离开世界 / 退出观星时用）。
     */
    public static void reset() {
        StargazingClient.session().resetPick();
    }

    /**
     * 选出准星此刻指着的星星。
     *
     * <p>“指着”的判定：星点与准星（屏幕正中）的物理像素距离不超过配置的拾取半径，
     * 多个候选时取最近的一个。这里只看准星位置、不看左键状态，所以它同时服务于
     * 名字标签显示与长按选星。</p>
     *
     * <p>拾取半径会乘上会话保存的 {@code aimScale}（视角收缩补偿系数）：长按期间画面拉近会把
     * 星点在屏幕上的偏移同比放大，半径跟着放大才能保证“同一颗星、同一个角度误差”
     * 在缩放前后的判定结果一致，长按进度不会被自己的缩放打断。</p>
     *
     * <p>结果按帧 / 视角缩放缓存：同一帧里文字标签与长按选星会各查一次，
     * 只扫描一遍星点列表。</p>
     *
     * @return 准星指着的星点；没有可用目标时为 {@code null}
     */
    @Nullable
    public static ScreenStar hovered() {
        StargazingSession session = StargazingClient.session();
        if (session.hoveredComputed) {
            return session.hoveredCache;
        }
        session.hoveredComputed = true;
        session.hoveredCache = computeHovered();
        return session.hoveredCache;
    }

    /**
     * 扫描本帧星点，找出离准星最近且在拾取半径内的一颗。
     *
     * @return 命中的星点；没有时为 {@code null}
     */
    @Nullable
    private static ScreenStar computeHovered() {
        StargazingSession session = StargazingClient.session();
        if (session.screenStarCount == 0) {
            return null;
        }
        Minecraft minecraft = Minecraft.getInstance();
        float centerX = minecraft.getWindow().getWidth() / 2.0F;
        float centerY = minecraft.getWindow().getHeight() / 2.0F;
        double limit = Config.teleportAimRadiusPixels * (double) session.aimScale;
        double limitSquared = limit * limit;
        ScreenStar best = null;
        double bestDistanceSquared = Double.MAX_VALUE;
        for (int index = 0; index < session.screenStarCount; index++) {
            ScreenStar star = session.screenStars.get(index);
            double deltaX = star.screenX - centerX;
            double deltaY = star.screenY - centerY;
            double distanceSquared = deltaX * deltaX + deltaY * deltaY;
            if (distanceSquared <= limitSquared && distanceSquared < bestDistanceSquared) {
                bestDistanceSquared = distanceSquared;
                best = star;
            }
        }
        return best;
    }

    /**
     * 客户端 tick：推进长按计时，拉满后发送传送请求。
     *
     * @param event 客户端 tick 事件
     */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        StargazingSession session = StargazingClient.session();

        // 不在观星模式 / 服务器关掉了传送：不推进，顺手清状态
        if (!StargazingClient.isActive() || !Config.stargazingEnabled) {
            clearHold();
            return;
        }
        // 已经发过请求，等客户端随位置变化自行退出观星模式
        if (session.fired) {
            return;
        }

        // 移除确认窗口倒计时：超时作废，必须重新两次长按
        if (session.pendingHideTicks > 0) {
            session.pendingHideTicks--;
            if (session.pendingHideTicks == 0) {
                session.pendingHide = null;
            }
        }

        Minecraft minecraft = Minecraft.getInstance();
        // 有界面打开时（暂停菜单 / 改名界面 / 配置界面…）左键属于界面操作，
        // 不能算作长按选星，否则点一下界面按钮就可能把玩家传送走
        if (minecraft.screen != null) {
            session.holdTarget = null;
            session.holdTicks = 0;
            return;
        }
        if (!isLeftMouseDown(minecraft)) {
            // 松开左键：进度清零，同时解除“必须先松手”的等待
            session.holdTarget = null;
            session.holdTicks = 0;
            session.awaitRelease = false;
            return;
        }
        if (session.awaitRelease) {
            // 第一次确认后还没松手：不推进，等玩家真正松开再按
            return;
        }

        ScreenStar hoveredStar = hovered();
        if (hoveredStar == null) {
            // 准星附近没有星星：丢失目标
            session.holdTarget = null;
            session.holdTicks = 0;
            return;
        }
        StarKey picked = hoveredStar.star();
        if (!picked.equals(session.holdTarget)) {
            // 换了一颗星：从头计时
            session.holdTarget = picked;
            session.holdTicks = 0;
            return;
        }

        session.holdTicks++;
        if (session.holdTicks >= requiredTicks()) {
            if (ClientStarCache.isIgnored(picked)) {
                // 灰显星：长按不再传送，改为“再长按一次从这名玩家的星空移除”
                handleIgnoredHold(picked);
                return;
            }
            // 长按拉满：请求服务端传送，并静默退出观星模式（传送后本来也不在星核上了）
            session.fired = true;
            ModNetwork.sendToServer(new StarTeleportMessage(picked));
            StargazingClient.exitQuietly();
            reset();
        }
    }

    /**
     * 灰显星的长按处理：不传送，改为“两次长按从星空移除”。
     *
     * <p>第一次长按满只提示并记下目标；确认窗口内再次长按同一颗才真正移除。
     * 换星、超时、退出观星都会作废，避免手滑清掉星星。移除只影响这名玩家自己，
     * 注册表与别人的星空一概不动。</p>
     *
     * @param picked 被长按的灰显星
     */
    private static void handleIgnoredHold(StarKey picked) {
        Minecraft minecraft = Minecraft.getInstance();
        StargazingSession session = StargazingClient.session();
        if (session.pendingHide != null && session.pendingHide.equals(picked)
                && session.pendingHideTicks > 0) {
            // 第二次长按同一颗：从这名玩家的星空移除
            ModNetwork.sendToServer(new SetStarIgnoredMessage(picked.id(), SetStarIgnoredMessage.Action.HIDE));
            if (minecraft.player != null) {
                minecraft.player.displayClientMessage(
                        Component.translatable("message.starwardhearth.star.removed"), true);
            }
            session.pendingHide = null;
            session.pendingHideTicks = 0;
        } else {
            session.pendingHide = picked;
            session.pendingHideTicks = HIDE_CONFIRM_TICKS;
            session.awaitRelease = true;
            if (minecraft.player != null) {
                minecraft.player.displayClientMessage(
                        Component.translatable("message.starwardhearth.star.remove_confirm"), true);
            }
        }
        // 这次长按用完，进度清零等下一次
        session.holdTarget = null;
        session.holdTicks = 0;
    }

    /**
     * 读取物理左键状态。
     *
     * <p>不读 {@code options.keyAttack.isDown()}：观星期间那个 KeyMapping 会被
     * 强制抬起以阻止挖方块，直接读 GLFW 才能拿到真实按住状态。</p>
     *
     * @param minecraft 客户端实例
     * @return 左键按住返回 {@code true}
     */
    private static boolean isLeftMouseDown(Minecraft minecraft) {
        long window = minecraft.getWindow().getWindow();
        return GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
    }

    /**
     * 长按触发传送所需的 tick 数（20 tick = 1 秒）。
     *
     * @return 至少为 1 的 tick 数
     */
    private static int requiredTicks() {
        return Math.max(1, (int) Math.round(Config.teleportHoldSeconds * 20.0D));
    }

    /**
     * 一帧中一颗星在屏幕上的位置。
     *
     * <p>除屏幕坐标外还带着 {@link StarKey}（维度 + 星核坐标）：长按成功后要把目标
     * 原样发给服务端，维度必须一起带上，否则服务端只能按“发送者所在维度”去猜，
     * 跨维度传送就永远无从表达。</p>
     */
    public static final class ScreenStar {

        /** 星星标识（维度 + 星核坐标）。 */
        private StarKey star;

        /** 屏幕像素 X（物理像素，左上角为原点）。 */
        private float screenX;

        /** 屏幕像素 Y（物理像素，左上角为原点）。 */
        private float screenY;

        /**
         * 构造一个星点屏幕位置。
         *
         * @param star    星星标识（维度 + 星核坐标）
         * @param screenX 屏幕像素 X
         * @param screenY 屏幕像素 Y
         */
        public ScreenStar(StarKey star, float screenX, float screenY) {
            this.star = star;
            this.screenX = screenX;
            this.screenY = screenY;
        }

        /**
         * 复用本对象：换成本帧的星与屏幕坐标（只在 {@link StarPickClient} 的帧缓冲里调用）。
         *
         * @param star    星星标识
         * @param screenX 屏幕像素 X
         * @param screenY 屏幕像素 Y
         */
        private void reset(StarKey star, float screenX, float screenY) {
            this.star = star;
            this.screenX = screenX;
            this.screenY = screenY;
        }

        /**
         * 星星标识（维度 + 星核坐标）。
         *
         * @return 星星标识
         */
        public StarKey star() {
            return star;
        }

        /**
         * 星点在屏幕上的物理像素 X 坐标。
         *
         * @return 物理像素 X
         */
        public float screenX() {
            return screenX;
        }

        /**
         * 星点在屏幕上的物理像素 Y 坐标。
         *
         * @return 物理像素 Y
         */
        public float screenY() {
            return screenY;
        }
    }
}
