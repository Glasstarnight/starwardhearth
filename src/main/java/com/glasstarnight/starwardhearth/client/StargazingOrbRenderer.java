package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.List;

/**
 * 星影球的客户端渲染：在每台已激活星核正上方第三格画一颗**潮涌核心激活态式的菱形笼子晶体**。
 *
 * <p><b>当前渲染已关闭（暂不对外开放）</b>：{@link ClientStargazingOrb#RENDERING_ENABLED} 为
 * {@code false}，{@link #onRenderLevel} 与索引、粒子都直接早退，世界里看不到任何星影球。
 * 抬头右键进观星的入口不受影响（已不依赖星影球可见）。</p>
 *
 * <p><b>观感参照潮涌核心激活态</b>：外层是 4 片竖直矩形叶片，绕世界竖直轴（Y）每 90° 分布一片，
 * 每片绕自身切向轴向外翻转 45°（激活态固定展开角），展开后构成菱形笼子轮廓；笼子整体绕 Y 轴
 * 缓慢自转。中心再压一个较小的核心立方体，绕**竖直轴（Y）稳定自转**并做 5% 幅度的呼吸缩放，
 * 让中心看起来在脉动（不绕 X 轴翻滚，避免核心倾斜错位）。潮涌核心的蓝青玻璃在这里换成星引的
 * 暖金框 + 紫玻璃面，与星核 / 落星尘 / 占星仪 / 观星镜同源。</p>
 *
 * <p><b>自发光</b>：贴图 alpha 只负责玻璃通透度，顶点 uv2 用 {@link LightTexture#FULL_BRIGHT}，
 * 等于不吃方块光照——矿洞里和夜里都亮。</p>
 *
 * <p><b>纯视觉</b>：不占方块、没有实体、没有网络包；位置由
 * {@link ClientStargazingOrb} 每秒重建一次的索引给出，画不画由本类自己决定。
 * 因此「每个客户端独立渲染」是字面意义上的——每个客户端各画各的，互不影响。</p>
 *
 * <p><b>观星时看不见自己那颗</b>：只看 {@link StargazingClient} 的本地状态，且只跳过
 * 「自己正在使用的那台星核」上方那颗球；其他玩家、其他星核照常绘制。</p>
 *
 * <p><b>材质</b>：{@code textures/entity/observatory_crystal.png}（64×64：上半 48×32 是核心
 * 6 面的标准立方体展开，下半 64×32 是 4 片笼叶各 16×32，生成脚本
 * {@code drawing/draw_observatory_crystal.py}）。资源包替换这张 PNG 就能换外观。</p>
 *
 * <p><b>性能</b>：笼子 4 片 × 8 顶点（正反双面）= 32 顶点 + 核心 24 顶点 = 56 顶点/球；
 * 几何常量全部预计算，每帧只做「自转 + 翻转 + 浮动 + 投影」；相机距离超过
 * {@link #RENDER_DISTANCE} 的球直接跳过。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StargazingOrbRenderer {

    /** 渲染距离（格）：与索引扫描半径保持一致（3 个区块 = 48 格）。 */
    private static final double RENDER_DISTANCE = 48.0D;

    /** 渲染距离的平方，避免每帧开方。 */
    private static final double RENDER_DISTANCE_SQ = RENDER_DISTANCE * RENDER_DISTANCE;

    /** 笼叶 + 核心共用的贴图（64×64：上半核心 6 面 + 下半 4 片笼叶，见 draw_observatory_crystal.py）。 */
    private static final ResourceLocation TEXTURE = new ResourceLocation(
            StarwardHearth.MOD_ID, "textures/entity/observatory_crystal.png");

    /** 笼叶激活展开角（弧度）：45°，固定不动画，表达「已激活」状态。 */
    private static final float CAGE_DEPLOY = (float) (Math.PI / 4.0D);

    /** 笼叶半宽（格，径向）：叶片宽 0.5，展开后构成菱形水平轮廓。 */
    private static final float CAGE_HALF_WIDTH = 0.25F;

    /** 笼叶半高（格，竖直）：叶片高 1.0，展开后构成菱形上下轮廓。 */
    private static final float CAGE_HALF_HEIGHT = 0.5F;

    /** 笼子整体绕 Y 轴自转角速度（rad/tick）：0.02，比上一版框架 A 的 0.035 慢，贴近潮涌核心稳重感。 */
    private static final float CAGE_SPIN_RATE = 0.02F;

    /** 核心立方体基础半径（格）：呼吸缩放在此基础上 ±5%。 */
    private static final float CORE_RADIUS = 0.20F;

    /** 核心呼吸幅度：半径 × (1 ± 此值)，周期约 6.28 秒。 */
    private static final float CORE_BREATH = 0.05F;

    /** 核心绕 Y 轴自转角速度（rad/tick）：稳定自转，不翻滚。 */
    private static final float CORE_YAW_RATE = 0.05F;

    /** 立方体 8 个角（半边长 1，缩放时乘半径）。 */
    private static final float[][] CORNERS = {
            {-1, -1, -1}, {1, -1, -1}, {1, -1, 1}, {-1, -1, 1},
            {-1, 1, -1}, {1, 1, -1}, {1, 1, 1}, {-1, 1, 1},
    };

    /** 6 个面，每面 4 个角下标（按边连续绕一圈，关闭了背面剔除）。 */
    private static final int[][] FACES = {
            {4, 5, 6, 7},   // 顶
            {0, 3, 2, 1},   // 底
            {0, 1, 5, 4},   // 北
            {3, 7, 6, 2},   // 南
            {1, 2, 6, 5},   // 东
            {0, 4, 7, 3},   // 西
    };

    /** 核心每面在贴图上的 UV 区域：u0, v0, u1, v1（3×2 网格，每面 16px，占贴图上半 48×32）。 */
    private static final float[][] FACE_UV = {
            {0.00F, 0.00F, 0.25F, 0.25F},   // 顶
            {0.25F, 0.00F, 0.50F, 0.25F},   // 底
            {0.50F, 0.00F, 0.75F, 0.25F},   // 北
            {0.00F, 0.25F, 0.25F, 0.50F},   // 南
            {0.25F, 0.25F, 0.50F, 0.50F},   // 东
            {0.50F, 0.25F, 0.75F, 0.50F},   // 西
    };

    /** 4 片笼叶在贴图上的 UV 区域（各 16×32，占贴图下半 64×32，从左到右排列）。 */
    private static final float[][] CAGE_UV = {
            {0.00F, 0.50F, 0.25F, 1.00F},   // 片 0
            {0.25F, 0.50F, 0.50F, 1.00F},   // 片 1
            {0.50F, 0.50F, 0.75F, 1.00F},   // 片 2
            {0.75F, 0.50F, 1.00F, 1.00F},   // 片 3
    };

    /** 工具类，禁止实例化。 */
    private StargazingOrbRenderer() {
    }

    /**
     * 在方块渲染之后画星影晶体。
     *
     * <p>选 {@code AFTER_TRANSLUCENT_BLOCKS}：此时方块与半透明方块都已画完，晶体叠在最上层
     * 但不穿墙（保持深度测试），被屋顶 / 山体挡住时会被正确遮掉。</p>
     *
     * @param event 关卡渲染阶段事件
     */
    @SubscribeEvent
    // Level 实现了 AutoCloseable（1.20.1），渲染只借它取游戏时间，不会也不需要 close
    @SuppressWarnings("resource")
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        // 星影球暂不对外开放：渲染已关死（orbs() 也已兜底为空，这里显式早退，不做任何渲染准备）
        if (!ClientStargazingOrb.RENDERING_ENABLED) {
            return;
        }
        List<ClientStargazingOrb.Orb> orbs = ClientStargazingOrb.orbs();
        if (orbs.isEmpty()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return;
        }

        Camera camera = event.getCamera();
        Vec3 cameraPos = camera.getPosition();
        float partialTick = event.getPartialTick();
        // 观星中只隐藏「自己正在用的那台星核」上方那颗球；别的星核、别的玩家不受影响
        BlockPos activeCore = StargazingClient.isActive() ? StargazingClient.corePos() : null;
        // 用游戏时间驱动自转 / 浮动，加 partialTick 让动画在帧间平滑
        float ticks = player.level().getGameTime() + partialTick;

        // poseStack 已包含相机旋转（世界 → 视图），顶点用「世界坐标 - 相机位置」即可
        Matrix4f viewMatrix = new Matrix4f(event.getPoseStack().last().pose());

        // 使用事件给出的世界投影矩阵，并临时把模型视图矩阵置为单位矩阵，
        // 确保顶点只经过 viewMatrix 与投影矩阵，不受上一阶段遗留状态影响
        Matrix4f previousProjection = RenderSystem.getProjectionMatrix();
        VertexSorting previousSorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(event.getProjectionMatrix(), previousSorting);
        PoseStack modelViewStack = RenderSystem.getModelViewStack();
        modelViewStack.pushPose();
        modelViewStack.setIdentity();
        RenderSystem.applyModelViewMatrix();

        // entityTranslucent 自带半透明混合与深度状态；uv2 用全亮，等于自发光
        RenderType renderType = RenderType.entityTranslucent(TEXTURE);
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        VertexConsumer consumer = buffers.getBuffer(renderType);

        for (ClientStargazingOrb.Orb orb : orbs) {
            if (activeCore != null && activeCore.equals(orb.corePos())) {
                continue;
            }
            if (cameraPos.distanceToSqr(orb.centerX(), orb.centerY(), orb.centerZ())
                    > RENDER_DISTANCE_SQ) {
                continue;
            }
            drawCrystal(consumer, viewMatrix, orb, cameraPos, ticks);
        }

        buffers.endBatch(renderType);

        // 恢复被我们改动的渲染状态（RenderType 自己的状态由 endBatch 收尾）
        modelViewStack.popPose();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(previousProjection, previousSorting);
    }

    /**
     * 画一颗星影晶体：4 片笼叶（绕 Y 等距分布、向外翻转 45°、整体缓慢自转）+ 一个核心立方体
     * （绕 Y 轴稳定自转 + 呼吸缩放）。
     *
     * <p>4 片笼叶绕世界 Y 轴每 90° 分布一片，每片绕自身切向轴翻转 45° 展开成菱形笼子；
     * 笼子整体绕 Y 缓慢自转。核心立方体较小，绕竖直轴（Y）稳定自转（不翻滚，避免倾斜错位）
     * 并做 5% 呼吸缩放，让中心脉动。整体保留上下浮动 + 初始相位偏移（按星核坐标哈希），
     * 避免多颗球同步晃。</p>
     *
     * @param consumer   顶点消费者（entityTranslucent 通道）
     * @param viewMatrix 世界 → 视图矩阵
     * @param orb        星影球
     * @param camera     相机世界坐标
     * @param ticks      游戏时间（含 partialTick）
     */
    private static void drawCrystal(VertexConsumer consumer, Matrix4f viewMatrix,
                                    ClientStargazingOrb.Orb orb, Vec3 camera, float ticks) {
        int hash = orb.corePos().getX() * 7349 + orb.corePos().getY() * 9151 + orb.corePos().getZ() * 1289;
        float phase = (hash & 0x3FF) / 1024.0F * (float) (Math.PI * 2.0D);
        // 上下浮动：约 6 秒一个来回，幅度 0.07 格（保留上一版节奏）
        float bob = Mth.sin(ticks * 0.05F + phase) * 0.07F;
        float offsetX = (float) (orb.centerX() - camera.x);
        float offsetY = (float) (orb.centerY() - camera.y) + bob;
        float offsetZ = (float) (orb.centerZ() - camera.z);

        // 笼子整体绕 Y 轴缓慢自转
        float cageSpin = ticks * CAGE_SPIN_RATE + phase * 0.5F;
        // 4 片笼叶：绕 Y 每 90° 分布，每片向外翻转 45°（激活态固定展开）
        for (int k = 0; k < 4; k++) {
            float azimuth = k * (float) (Math.PI / 2.0D) + cageSpin;
            drawCageBlade(consumer, viewMatrix, offsetX, offsetY, offsetZ,
                    CAGE_HALF_WIDTH, CAGE_HALF_HEIGHT, azimuth, CAGE_DEPLOY, CAGE_UV[k]);
        }

        // 核心：只绕 Y 轴稳定自转（不翻滚，避免倾斜错位）+ 5% 呼吸缩放，让中心脉动
        float coreYaw = ticks * CORE_YAW_RATE + phase * 1.3F;
        float breath = 1.0F + CORE_BREATH * Mth.sin(ticks * 0.1F + phase);
        drawCube(consumer, viewMatrix, offsetX, offsetY, offsetZ,
                CORE_RADIUS * breath, coreYaw, 0.0F, 1.0F);
    }

    /**
     * 画一片笼叶：竖直矩形，绕自身切向轴翻转 deploy 后再绕世界 Y 轴转 azimuth，正反双面提交。
     *
     * <p>叶片局部坐标在「径向 r - 竖直 y」平面（切向 t=0）：
     * 先绕切向轴（局部 Z）翻转 deploy（叶片顶部向外倾倒、底部向内收），再绕世界竖直轴（Y）
     * 转 azimuth 定位到 4 个方位。4 片展开后构成菱形笼子轮廓。</p>
     *
     * <p>双面渲染：{@code entityTranslucent} 默认剔除背面，叶片正反两面各提交一次
     * （顶点序相反），共用同一 UV，alpha 1.0 / 0.80 区分前后。</p>
     *
     * @param consumer   顶点消费者
     * @param viewMatrix 世界 → 视图矩阵
     * @param offsetX    球心相对相机的 X 偏移
     * @param offsetY    球心相对相机的 Y 偏移（含浮动）
     * @param offsetZ    球心相对相机的 Z 偏移
     * @param halfWidth  叶片半宽（径向）
     * @param halfHeight 叶片半高（竖直）
     * @param azimuth    绕世界 Y 轴的方位角（弧度）
     * @param deploy     向外翻转角（弧度，激活态 45°）
     * @param uv         这片叶片在贴图上的 UV：u0, v0, u1, v1
     */
    private static void drawCageBlade(VertexConsumer consumer, Matrix4f viewMatrix,
                                      float offsetX, float offsetY, float offsetZ,
                                      float halfWidth, float halfHeight,
                                      float azimuth, float deploy, float[] uv) {
        float cosD = Mth.cos(deploy);
        float sinD = Mth.sin(deploy);
        float cosA = Mth.cos(azimuth);
        float sinA = Mth.sin(azimuth);
        // 叶片 4 角（局部 r-y 平面，t=0）：左下 → 右下 → 右上 → 左上，正面法线朝 +t
        float[][] local = {
                {-halfWidth, -halfHeight},
                { halfWidth, -halfHeight},
                { halfWidth,  halfHeight},
                {-halfWidth,  halfHeight},
        };
        // UV：u 随径向（左→右），v 随竖直（底→顶，注意贴图 v=0 在顶、v=1 在底）
        float[] u = {uv[0], uv[2], uv[2], uv[0]};
        float[] v = {uv[3], uv[3], uv[1], uv[1]};
        // 正面（顶点序 0→1→2→3，法线朝 +t）+ 反面（顶点序 0→3→2→1，法线朝 -t）
        int[][] orders = {{0, 1, 2, 3}, {0, 3, 2, 1}};
        float[] alphas = {1.0F, 0.80F};
        for (int side = 0; side < 2; side++) {
            int[] order = orders[side];
            float alpha = alphas[side];
            float normalT = side == 0 ? 1.0F : -1.0F;
            for (int i = 0; i < 4; i++) {
                int idx = order[i];
                float r = local[idx][0];
                float y = local[idx][1];
                // 绕切向轴翻转 deploy：叶片顶部向外倾倒（r 增大）、底部向内收（r 减小）
                float deployedR = r * cosD + y * sinD;
                float deployedY = -r * sinD + y * cosD;
                // 绕世界 Y 轴转 azimuth：径向 r → 世界 (x, z)
                float worldX = deployedR * cosA;
                float worldZ = -deployedR * sinA;
                consumer.vertex(viewMatrix,
                                offsetX + worldX,
                                offsetY + deployedY,
                                offsetZ + worldZ)
                        .color(1.0F, 1.0F, 1.0F, alpha)
                        .uv(u[i], v[i])
                        .overlayCoords(OverlayTexture.NO_OVERLAY)
                        // 全亮：笼叶自发光，夜里 / 矿洞也亮，不吃方块光照
                        .uv2(LightTexture.FULL_BRIGHT)
                        .normal(0.0F, 0.0F, normalT)
                        .endVertex();
            }
        }
    }

    /**
     * 画核心立方体：绕竖直轴（Y）自转、绕水平轴（X）翻转，按半径缩放后写到世界坐标。
     *
     * <p>核心调用时 pitch 固定为 0（只绕 Y 自转，不翻滚，避免倾斜错位）；
     * 半径传入时已乘呼吸系数，中心看起来在脉动。</p>
     *
     * @param consumer   顶点消费者
     * @param viewMatrix 世界 → 视图矩阵
     * @param offsetX    球心相对相机的 X 偏移
     * @param offsetY    球心相对相机的 Y 偏移（含浮动）
     * @param offsetZ    球心相对相机的 Z 偏移
     * @param radius     核心半径（含呼吸缩放）
     * @param yaw        绕竖直轴（Y）自转角度（弧度）
     * @param pitch      绕水平轴（X）翻转角度（弧度）
     * @param alpha      顶点透明度（与贴图 alpha 相乘）
     */
    private static void drawCube(VertexConsumer consumer, Matrix4f viewMatrix,
                                 float offsetX, float offsetY, float offsetZ,
                                 float radius, float yaw, float pitch, float alpha) {
        float cosY = Mth.cos(yaw);
        float sinY = Mth.sin(yaw);
        float cosX = Mth.cos(pitch);
        float sinX = Mth.sin(pitch);
        for (int face = 0; face < FACES.length; face++) {
            int[] corners = FACES[face];
            float[] uv = FACE_UV[face];
            // 四边形 4 角按 (u0,v0) → (u1,v0) → (u1,v1) → (u0,v1) 对应
            float[] u = {uv[0], uv[2], uv[2], uv[0]};
            float[] v = {uv[1], uv[1], uv[3], uv[3]};
            for (int corner = 0; corner < 4; corner++) {
                int index = corners[corner];
                float x = CORNERS[index][0];
                float y = CORNERS[index][1];
                float z = CORNERS[index][2];
                // 先绕竖直轴（Y）自转，再绕水平轴（X）翻转
                float yawX = x * cosY + z * sinY;
                float yawZ = -x * sinY + z * cosY;
                float finalX = yawX;
                float finalY = y * cosX - yawZ * sinX;
                float finalZ = y * sinX + yawZ * cosX;
                consumer.vertex(viewMatrix,
                                offsetX + finalX * radius,
                                offsetY + finalY * radius,
                                offsetZ + finalZ * radius)
                        .color(1.0F, 1.0F, 1.0F, alpha)
                        .uv(u[corner], v[corner])
                        .overlayCoords(OverlayTexture.NO_OVERLAY)
                        // 全亮：核心自发光，夜里 / 矿洞也亮，不吃方块光照
                        .uv2(LightTexture.FULL_BRIGHT)
                        .normal(x, y, z)
                        .endVertex();
            }
        }
    }
}
