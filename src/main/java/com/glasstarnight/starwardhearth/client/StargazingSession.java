package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.star.StarKey;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 一次观星会话的客户端状态。
 *
 * <p><b>为什么收拢</b>：观星模式与长按选星的状态原先散在 {@link StargazingClient} /
 * {@link StarPickClient} 的多个静态字段里，退出、切维度、切世界要各自记得清；新增一项状态就要在
 * 每处清理点补一遍。现在由 {@code StargazingClient} 持有唯一实例，清理只动这一个对象。
 * 渲染端与标签渲染器不直接碰这些字段，仍走 {@link StarPickClient} 的公开入口。</p>
 *
 * <p>字段为包内可见：{@code StargazingClient} 与 {@code StarPickClient} 是同一包的两个管理器，
 * 读写的是同一份会话。</p>
 */
final class StargazingSession {

    /** 当前观星的星核坐标；{@code null} 表示不在观星模式。 */
    @Nullable
    BlockPos corePos;

    /** 进入观星时玩家所在的维度，用于发现换维度。 */
    @Nullable
    ResourceLocation dimension;

    /** 当前天穹显示的星维度（多星维度下右键切换的目标）。 */
    @Nullable
    ResourceLocation skyDimension;

    /**
     * 上一 tick 物理右键是否按住：切星维度只认按下瞬间。
     *
     * <p>用“按下瞬间”而不是“按住”：原版右键按住会以固定间隔重复触发，按状态判定会把星维度
     * 一路转完。进入观星时把这个标记同步成当前真实状态，避免进入用的那次右键在下一 tick 又被
     * 当成一次切换。</p>
     */
    boolean rightButtonDown;

    /**
     * 进入观星用的那一次右键在松开前抑制放大。
     *
     * <p>若按住不放就直接进入放大，FOV 会立刻骤缩、很突兀；等物理右键松开一次后才允许放大。</p>
     */
    boolean zoomSuppressed;

    /** 本帧星点缓冲：复用对象，避免每帧分配；有效性由 {@link #screenStarCount} 控制。 */
    final List<StarPickClient.ScreenStar> screenStars = new ArrayList<>();

    /** {@link #screenStars} 中本帧有效的数量。 */
    int screenStarCount;

    /**
     * 视角收缩对星点屏幕偏移的放大倍数（1.0 = 未拉近）。
     *
     * <p>长按选星时 {@link StarRenderer#onComputeFov} 会拉近 FOV，星点在屏幕上的偏移与
     * {@code 1 / tan(FOV / 2)} 成正比；若拾取半径固定为像素值，停在半径边缘的星星会被自己造成的
     * 缩放挤出半径（进度清零 → FOV 回弹 → 重新计时）。渲染端每帧写入放大倍数、拾取判定把它乘到
     * 半径上，两侧同步缩放，判定在缩放前后等价，长按进度才能单调推进。</p>
     */
    float aimScale = 1.0F;

    /** 准星悬停星的缓存；{@link #hoveredComputed} 为 false 时需要重算。 */
    @Nullable
    StarPickClient.ScreenStar hoveredCache;

    /** {@link #hoveredCache} 是否已经算过（没有命中时也缓存 null）。 */
    boolean hoveredComputed;

    /** 当前长按锁定的星星；没有目标时为 {@code null}。 */
    @Nullable
    StarKey holdTarget;

    /** 已连续按住当前目标的 tick 数。 */
    int holdTicks;

    /** 已发出传送请求、等待位置变化退出观星。 */
    boolean fired;

    /** 正在等待“再长按一次”确认移除的灰显星；不在确认窗口内时为 {@code null}。 */
    @Nullable
    StarKey pendingHide;

    /** 移除确认窗口剩余 tick。 */
    int pendingHideTicks;

    /** 第一次确认后必须松开左键一次，才能重新计时（防连续长按）。 */
    boolean awaitRelease;

    /** 清掉观星本身的状态（坐标 / 维度 / 右键边沿），不碰选星与帧缓冲。 */
    void clearViewing() {
        corePos = null;
        dimension = null;
        skyDimension = null;
        rightButtonDown = false;
        zoomSuppressed = false;
    }

    /** 清掉本帧星点与悬停缓存（保留缓冲对象容量）。 */
    void clearFrame() {
        screenStarCount = 0;
        hoveredComputed = false;
        hoveredCache = null;
    }

    /** 清掉长按与移除确认状态；不动帧缓冲与 aimScale。 */
    void clearHold() {
        holdTarget = null;
        holdTicks = 0;
        fired = false;
        pendingHide = null;
        pendingHideTicks = 0;
        awaitRelease = false;
    }

    /** 清掉全部选星状态（长按、帧缓冲、悬停缓存、缩放补偿）。 */
    void resetPick() {
        clearHold();
        clearFrame();
        aimScale = 1.0F;
    }
}
