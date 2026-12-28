package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * 客户端「星引建造预览」渲染：金色线框 + 准星对准格的半透明 ghost 方块。
 *
 * <p>线框直接取方块自己的 {@link VoxelShape}——台阶就画半格高，玩家看到的是“这里要放
 * 半砖”而不是一个整格虚影；不需要模型、光照与深度排序，几十个框的顶点量比一个实体还少。</p>
 *
 * <p>线框之后由 {@link StructurePreviewGhostRenderer} 再画准星对准那一格的半透明方块
 * （只看准星，不要求手持星引之钥），让玩家直接看出“这一格能放什么”，候选不止一个时每秒轮换。</p>
 *
 * <p>渲染阶段选 {@code AFTER_TRANSLUCENT_BLOCKS}：此时方块已经画完，线框叠在最上层，
 * 不会被水 / 玻璃的透明层吃掉。</p>
 *
 * <p><b>穿墙</b>：默认关闭深度测试绘制（配置 {@code preview.throughWalls}），埋在方块 /
 * 地形里的缺失格也会透出来，玩家不用先挖开就能看清整份蓝图；关掉该配置则恢复真实的遮挡
 * 关系。实现上<b>不</b>自定义 RenderType，而是临时把模型视图矩阵置为单位、改用
 * {@code position_color} 着色器手动提交线段——与 {@link StarRenderer} 画星空时同一套路，
 * 好处是深度测试完全由我们决定，不会被 {@link RenderType} 预设的状态重新打开。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StructurePreviewRenderer {

    /** 线框颜色：与星引的金色同源（激活音效 / 流星形态的暖金）。 */
    private static final float RED = 1.0F;
    private static final float GREEN = 0.82F;
    private static final float BLUE = 0.35F;
    private static final float ALPHA = 0.9F;

    /** 工具类，禁止实例化。 */
    private StructurePreviewRenderer() {
    }

    /**
     * 在方块渲染之后补画预览线框。
     *
     * @param event 渲染阶段事件
     */
    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        if (!ClientStructurePreview.isValid()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Vec3 camera = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();

        if (Config.previewThroughWalls) {
            drawThroughWallOutlines(event, poseStack, camera);
        } else {
            drawDepthTestedOutlines(poseStack, camera);
        }

        // 线框画完再画半透明 ghost 方块：translucent 会写深度，放在线框之后才不会因为
        // 深度相等把刚画的线框剔除掉；半透明混合又能让线框从方块底下透出来。
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        StructurePreviewGhostRenderer.render(poseStack, buffers, camera, event.getPartialTick());
    }

    /**
     * 画“被墙挡住也看得见”的线框：临时关闭深度测试，手动提交线段。
     *
     * <p>顺序与 {@link StarRenderer} 一致：先把模型视图矩阵置为单位、把事件里的世界投影矩阵
     * 设为当前投影，再把世界坐标手动乘上 {@code poseStack} 的视图矩阵写进顶点。这样最终
     * 计算仍是「投影 × 视图 × 顶点」，但绘制所在的深度状态是我们自己设的。</p>
     *
     * @param event     渲染阶段事件（提供世界投影矩阵）
     * @param poseStack 当前姿态（含相机旋转）
     * @param camera    相机位置（世界坐标）
     */
    private static void drawThroughWallOutlines(RenderLevelStageEvent event, PoseStack poseStack, Vec3 camera) {
        Matrix4f previousProjection = RenderSystem.getProjectionMatrix();
        VertexSorting previousSorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(event.getProjectionMatrix(), previousSorting);
        PoseStack modelViewStack = RenderSystem.getModelViewStack();
        modelViewStack.pushPose();
        modelViewStack.setIdentity();
        RenderSystem.applyModelViewMatrix();

        // position_color 着色器：顶点只有坐标 + 颜色，不需要法线与贴图
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        // 穿墙线框不写深度：否则它会在深度缓冲里留下“墙前”的假深度，影响后续绘制
        RenderSystem.depthMask(false);

        Matrix4f viewMatrix = new Matrix4f(poseStack.last().pose());
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuilder();
        // DEBUG_LINES 就是 GL_LINES（每两个顶点一条独立线段），与原版选中框同一图元
        buffer.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
        for (ClientStructurePreview.PreviewEntry entry : ClientStructurePreview.entries()) {
            // 空气位置没有形状，所以用“该放什么”的默认状态取形状（候选首项，与旧版一致）
            VoxelShape shape = entry.primary().getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            if (shape.isEmpty()) {
                continue;
            }
            BlockPos pos = entry.pos();
            drawShapeOutlineEdges(buffer, viewMatrix, shape,
                    pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
        }
        tesselator.end();

        // 恢复被我们改动的渲染状态（顺序与 StarRenderer 一致）
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        modelViewStack.popPose();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(previousProjection, previousSorting);
    }

    /**
     * 旧行为（配置关闭穿墙时）：走原版 {@link RenderType#lines()}，保留正常深度测试。
     *
     * @param poseStack 当前姿态
     * @param camera    相机位置（世界坐标）
     */
    private static void drawDepthTestedOutlines(PoseStack poseStack, Vec3 camera) {
        // 用全局 RenderBuffers：它与 LevelRenderer 共用同一个 BufferSource，
        // 在当前阶段 endBatch 不会与其它批次打架
        Minecraft minecraft = Minecraft.getInstance();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        VertexConsumer consumer = buffers.getBuffer(RenderType.lines());
        for (ClientStructurePreview.PreviewEntry entry : ClientStructurePreview.entries()) {
            // 空气位置没有形状，所以用“该放什么”的默认状态取形状（候选首项，与旧版一致）
            VoxelShape shape = entry.primary().getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            if (shape.isEmpty()) {
                continue;
            }
            BlockPos pos = entry.pos();
            // 1.20.1 没有独立的 ShapeRenderer 类，LevelRenderer.renderShape 又是 private，
            // 所以自己按 VoxelShape 的每条边写线框顶点（与原版选中框同一套算法）
            drawShapeOutline(poseStack, consumer, shape,
                    pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
        }
        buffers.endBatch(RenderType.lines());
    }

    /**
     * 把一块方块的形状画成线框（真实深度测试版本）。
     *
     * @param poseStack   当前姿态
     * @param consumer    线段顶点消费者（{@code RenderType.lines()} 的 buffer）
     * @param shape       要画的形状（来自“该放什么”的方块的默认状态）
     * @param offsetX     世界坐标到相机坐标的 X 偏移
     * @param offsetY     世界坐标到相机坐标的 Y 偏移
     * @param offsetZ     世界坐标到相机坐标的 Z 偏移
     */
    private static void drawShapeOutline(PoseStack poseStack, VertexConsumer consumer, VoxelShape shape,
                                         double offsetX, double offsetY, double offsetZ) {
        Matrix4f matrix = poseStack.last().pose();
        shape.forAllEdges((x1, y1, z1, x2, y2, z2) -> {
            // 线段的法线方向：单位向量；短线（退化边）也要写，长度为零时保留 (0,0,0)
            float dx = (float) (x2 - x1);
            float dy = (float) (y2 - y1);
            float dz = (float) (z2 - z1);
            float length = Mth.sqrt(dx * dx + dy * dy + dz * dz);
            if (length > 1.0E-5F) {
                dx /= length;
                dy /= length;
                dz /= length;
            }
            consumer.vertex(matrix, (float) (x1 + offsetX), (float) (y1 + offsetY), (float) (z1 + offsetZ))
                    .color(RED, GREEN, BLUE, ALPHA)
                    .normal(dx, dy, dz)
                    .endVertex();
            consumer.vertex(matrix, (float) (x2 + offsetX), (float) (y2 + offsetY), (float) (z2 + offsetZ))
                    .color(RED, GREEN, BLUE, ALPHA)
                    .normal(dx, dy, dz)
                    .endVertex();
        });
    }

    /**
     * 把一块方块的形状画成线框（穿墙版本：{@code position_color} 顶点，无法线）。
     *
     * @param buffer   全局 Tesselator 的线段缓冲（已在 BEGIN 状态）
     * @param view     世界 → 视图的变换矩阵（{@code poseStack} 的当前矩阵）
     * @param shape    要画的形状（来自“该放什么”的方块的默认状态）
     * @param offsetX  世界坐标到相机坐标的 X 偏移
     * @param offsetY  世界坐标到相机坐标的 Y 偏移
     * @param offsetZ  世界坐标到相机坐标的 Z 偏移
     */
    private static void drawShapeOutlineEdges(BufferBuilder buffer, Matrix4f view, VoxelShape shape,
                                              double offsetX, double offsetY, double offsetZ) {
        shape.forAllEdges((x1, y1, z1, x2, y2, z2) -> {
            buffer.vertex(view, (float) (x1 + offsetX), (float) (y1 + offsetY), (float) (z1 + offsetZ))
                    .color(RED, GREEN, BLUE, ALPHA)
                    .endVertex();
            buffer.vertex(view, (float) (x2 + offsetX), (float) (y2 + offsetY), (float) (z2 + offsetZ))
                    .color(RED, GREEN, BLUE, ALPHA)
                    .endVertex();
        });
    }
}
