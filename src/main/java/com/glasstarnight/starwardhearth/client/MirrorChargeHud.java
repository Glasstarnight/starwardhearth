package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.item.ModItems;
import com.glasstarnight.starwardhearth.item.StargazingMirrorItem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * 观星镜的**蓄力进度环**（HUD 层，纯客户端，零网络包）。
 *
 * <p>蓄力期间在准星右下方画一圈暖金色的环：暗金是轨道，亮金是已蓄的进度，
 * 从 12 点方向顺时针长满。松开右键 / 传送完成 / 换手时环自然消失。</p>
 *
 * <p><b>为什么是本地预测而不是服务端同步</b>：这个环只是「我按了多久」的可视化，
 * 真正的判定在服务端（见 {@link StargazingMirrorItem#onUseTick}）。两端用同一个公式
 * {@link StargazingMirrorItem#chargeTicks()} 各数各的，误差只有一个单程延迟；
 * 为它加进度同步包不值得（而且同步本身也会被延迟）。网卡时的表现是「环满了、人稍晚到」，
 * 这是可接受的；反过来**不要**在这里画「完成」之外的确认信息，否则会承诺一个做不到的精度。</p>
 *
 * <p><b>为什么不画贴图</b>：沿用项目「HUD 自绘、不新增贴图」的约定，环用
 * {@link RenderType#gui()} 的四边形拼出来（{@link RenderType#gui()} 是 QUADS 模式，
 * 每段环就是一个四边形），零资源文件。</p>
 *
 * <p><b>什么时候不画</b>：打开任意界面、F1 隐藏 HUD、没在蓄力、手持的不是观星镜、
 * 配置里蓄力为 0 秒——这些情况下都不画，避免在无关场景里多一块东西。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MirrorChargeHud {

    /** 整圈分多少段（越多越圆，40 段在 9.5 半径下已经看不出折线）。 */
    private static final int SEGMENTS = 40;

    /** 环的外半径（GUI 像素）。 */
    private static final float OUTER_RADIUS = 9.5F;

    /** 环的内半径（GUI 像素）；内外差就是环的粗细。 */
    private static final float INNER_RADIUS = 7.0F;

    /** 环心相对准星的偏移：右下 45°，正好避开准星本身。 */
    private static final int OFFSET = 18;

    /** 轨道颜色（RGBA，暗金、半透明）。 */
    private static final float[] TRACK_COLOR = {0.45F, 0.34F, 0.16F, 0.45F};

    /** 已蓄进度的颜色（RGBA，暖金）。 */
    private static final float[] FILL_COLOR = {1.00F, 0.84F, 0.40F, 0.95F};

    /** 工具类，禁止实例化。 */
    private MirrorChargeHud() {
    }

    /**
     * HUD 绘制：蓄力中在准星旁边画进度环。
     *
     * @param event HUD 渲染事件（Post 阶段，画在原版 HUD 之上）
     */
    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.player;
        // 与其它 HUD 保持一致的静默条件：没有玩家 / F1 隐藏 / 打开界面时不画
        if (player == null || minecraft.options.hideGui || minecraft.screen != null) {
            return;
        }
        if (!player.isUsingItem()) {
            return;
        }
        ItemStack using = player.getUseItem();
        if (!using.is(ModItems.STARGAZING_MIRROR.get())) {
            return;
        }
        int total = StargazingMirrorItem.chargeTicks();
        if (total <= 0) {
            // 配置成「点一下就传」时没有蓄力过程，不画环
            return;
        }
        // 本地已用 tick ÷ 本地配置时长：与 onUseTick 同一个公式，误差只有一个单程延迟
        float progress = Mth.clamp(player.getTicksUsingItem() / (float) total, 0.0F, 1.0F);

        GuiGraphics graphics = event.getGuiGraphics();
        int cx = graphics.guiWidth() / 2 + OFFSET;
        int cy = graphics.guiHeight() / 2 + OFFSET;
        // 先画整圈轨道，再画已蓄的那段：同一 buffer 内顺序即绘制顺序
        drawArc(graphics, cx, cy, 0.0F, 1.0F, TRACK_COLOR);
        if (progress > 0.0F) {
            drawArc(graphics, cx, cy, 0.0F, progress, FILL_COLOR);
        }
        graphics.flush();
    }

    /**
     * 画一段圆弧（用四边形拼）。
     *
     * @param graphics 绘制上下文
     * @param cx       圆心 X（GUI 坐标）
     * @param cy       圆心 Y（GUI 坐标）
     * @param from     起始比例（0~1，0 = 12 点方向）
     * @param to       结束比例（0~1，顺时针）
     * @param color    RGBA 颜色
     */
    private static void drawArc(GuiGraphics graphics, int cx, int cy, float from, float to, float[] color) {
        float span = to - from;
        if (span <= 0.0F) {
            return;
        }
        VertexConsumer consumer = graphics.bufferSource().getBuffer(RenderType.gui());
        Matrix4f matrix = graphics.pose().last().pose();
        // 段数跟着圆弧长度走：半圈时只用一半的段，顶点量随进度增长
        int segments = Math.max(1, Mth.ceil(span * SEGMENTS));
        float step = span / segments;
        for (int i = 0; i < segments; i++) {
            float t0 = from + step * i;
            float t1 = t0 + step;
            // -90° 是 12 点方向；屏幕 y 轴向下，所以 sin 增大 = 顺时针
            float angle0 = (float) (-Math.PI / 2.0D + Math.PI * 2.0D * t0);
            float angle1 = (float) (-Math.PI / 2.0D + Math.PI * 2.0D * t1);
            float cos0 = Mth.cos(angle0);
            float sin0 = Mth.sin(angle0);
            float cos1 = Mth.cos(angle1);
            float sin1 = Mth.sin(angle1);
            float outerX0 = cx + cos0 * OUTER_RADIUS;
            float outerY0 = cy + sin0 * OUTER_RADIUS;
            float innerX0 = cx + cos0 * INNER_RADIUS;
            float innerY0 = cy + sin0 * INNER_RADIUS;
            float outerX1 = cx + cos1 * OUTER_RADIUS;
            float outerY1 = cy + sin1 * OUTER_RADIUS;
            float innerX1 = cx + cos1 * INNER_RADIUS;
            float innerY1 = cy + sin1 * INNER_RADIUS;
            // 四边形顶点顺序：外0 → 内0 → 内1 → 外1（GUI 层不做背面剔除，顺序只影响绕法）
            vertex(consumer, matrix, outerX0, outerY0, color);
            vertex(consumer, matrix, innerX0, innerY0, color);
            vertex(consumer, matrix, innerX1, innerY1, color);
            vertex(consumer, matrix, outerX1, outerY1, color);
        }
    }

    /**
     * 写入一个顶点（GUI 是 2D，z 恒为 0）。
     *
     * @param consumer 顶点消费者
     * @param matrix   当前 pose 的矩阵
     * @param x        X
     * @param y        Y
     * @param color    RGBA 颜色
     */
    private static void vertex(VertexConsumer consumer, Matrix4f matrix, float x, float y, float[] color) {
        consumer.vertex(matrix, x, y, 0.0F)
                .color(color[0], color[1], color[2], color[3])
                .endVertex();
    }
}
