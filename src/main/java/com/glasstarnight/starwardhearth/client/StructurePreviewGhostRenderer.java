package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.Config;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;

/**
 * 客户端「星引建造预览」的半透明 ghost 方块。
 *
 * <p>建造预览原本只画金色线框；本类在玩家<b>准星对准某一格缺失线框</b>时，
 * 把这一格“可以放的方块”用半透明模型画进线框里，并在候选不止一个时<b>每秒轮换</b>一种
 * （默认祭坛用的是 {@code forge:stone}、{@code forge:storage_blocks/amethyst} 与
 * {@code minecraft:beacon_base_blocks}，于是玩家能看到“同标签里换一种也行”）。</p>
 *
 * <p><b>为什么不用 {@code Minecraft.hitResult} 找目标</b>：缺失位置是空气，原版射线会直接
 * 穿过它命中后面的方块，永远不会指向线框本身。所以这里自己沿视线做线段求交：先用整格
 * {@link AABB} 粗筛，再对当前显示方块的 {@link VoxelShape} 精算，取最近的一格。</p>
 *
 * <p><b>为什么用原版 {@link RenderType#translucent()} 而不是自定义通道</b>：半透明方块本来
 * 就是原版走熟的路（玻璃、冰），兼容性与光影表现最稳；透明度靠
 * {@link AlphaVertexConsumer} 把顶点 alpha 乘小，不改任何渲染状态。</p>
 *
 * <p><b>画序</b>：由 {@link StructurePreviewRenderer} 先画线框、再调用本类。translucent 会写
 * 深度，放在线框之后才不会因为深度相等把线框剔除；半透明混合又能让线框从方块底下透出来。</p>
 *
 * <p>每帧成本：最多 128 格粗筛 + 少量形状求交，且只在预览打开、准星扫到线框时执行；只渲染
 * <b>一个</b>方块，相比一个区块的顶点量可以忽略。</p>
 */
public final class StructurePreviewGhostRenderer {

    /** 准星到 ghost 的最远距离（格）。取 8 格：比生存交互距离宽，但不至于隔着半座祭坛就亮。 */
    private static final double REACH = 8.0D;

    /** 工具类，禁止实例化。 */
    private StructurePreviewGhostRenderer() {
    }

    /**
     * 画准星对准的那一格 ghost 方块（每帧调用，由 {@link StructurePreviewRenderer} 触发）。
     *
     * @param poseStack   渲染姿态（世界坐标 = 相机坐标 + 偏移）
     * @param buffers     全局顶点缓冲源（与线框共用）
     * @param camera      相机位置（世界坐标）
     * @param partialTick 部分 tick（视线插值用）
     */
    public static void render(PoseStack poseStack, MultiBufferSource.BufferSource buffers,
                              Vec3 camera, float partialTick) {
        // 配置总开关：关掉后只保留线框，行为与旧版完全一致
        if (!Config.previewGhostEnabled) {
            return;
        }
        if (!ClientStructurePreview.isValid()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            return;
        }
        // 不再要求手持星引之钥：预览开着、准星扫到缺失格就显示。
        // 钥匙只留给「蹲下 + 滚轮切换配方」那条路径（见 StructurePreviewInput）。
        float opacity = (float) Math.max(0.0D, Math.min(1.0D, Config.previewGhostOpacity));
        if (opacity <= 0.0F) {
            return;
        }

        Vec3 eye = player.getEyePosition(partialTick);
        Vec3 end = eye.add(player.getViewVector(partialTick).scale(REACH));
        // 视线被实体方块挡住时不显示：ghost 不该穿过墙出现在眼前
        double occluderSq = occluderDistanceSqr(minecraft, player, eye, end);
        ClientStructurePreview.PreviewEntry target = findTarget(minecraft, eye, end, occluderSq);
        if (target == null) {
            return;
        }

        BlockState state = displayState(target, minecraft.level.getGameTime());
        int light = LevelRenderer.getLightColor(minecraft.level, target.pos());
        // 把所有方块模型的顶点 alpha 统一乘上配置的透明度（原版 translucent 通道负责混合）
        MultiBufferSource ghostBuffers = type ->
                new AlphaVertexConsumer(buffers.getBuffer(RenderType.translucent()), opacity);

        poseStack.pushPose();
        // 世界坐标 → 相机坐标；方块模型以 (0,0,0) 为原点绘制
        poseStack.translate(target.pos().getX() - camera.x,
                target.pos().getY() - camera.y,
                target.pos().getZ() - camera.z);
        minecraft.getBlockRenderer().renderSingleBlock(
                state, poseStack, ghostBuffers, light, OverlayTexture.NO_OVERLAY,
                ModelData.EMPTY, RenderType.translucent());
        poseStack.popPose();
        // 只把 ghost 这一批冲掉：该桶在 AFTER_TRANSLUCENT_BLOCKS 阶段已经是空的
        buffers.endBatch(RenderType.translucent());
    }

    /**
     * 找出准星最近指向的那一格缺失线框。
     *
     * @param minecraft   客户端实例
     * @param eye         眼睛位置
     * @param end         射线终点
     * @param occluderSq  实体方块遮挡距离的平方（命中的格子必须比它更近）
     * @return 命中的预览格；没命中返回 {@code null}
     */
    @Nullable
    private static ClientStructurePreview.PreviewEntry findTarget(Minecraft minecraft, Vec3 eye, Vec3 end,
                                                                  double occluderSq) {
        double best = occluderSq;
        ClientStructurePreview.PreviewEntry result = null;
        for (ClientStructurePreview.PreviewEntry entry : ClientStructurePreview.entries()) {
            BlockPos pos = entry.pos();
            // 已经摆上方块的格子不再提示：客户端缓存只在打开 / 切换预览时刷新，
            // 不按当前世界状态过滤的话 ghost 会叠在真实方块上
            if (!minecraft.level.getBlockState(pos).isAir()) {
                continue;
            }
            // 粗筛：整格 AABB 与射线不相交的格子直接排除（128 格里绝大多数都会在这一步被刷掉）
            AABB cell = new AABB(pos.getX(), pos.getY(), pos.getZ(),
                    pos.getX() + 1.0D, pos.getY() + 1.0D, pos.getZ() + 1.0D);
            if (cell.clip(eye, end).isEmpty()) {
                continue;
            }
            // 精算：台阶是半格、活板门是薄片，按当前轮换到的方块形状求交，指向才算命中
            VoxelShape shape = displayState(entry, minecraft.level.getGameTime())
                    .getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            if (shape.isEmpty()) {
                continue;
            }
            double distanceSq = shapeHitDistanceSqr(shape, pos, eye, end);
            if (distanceSq < best) {
                best = distanceSq;
                result = entry;
            }
        }
        return result;
    }

    /**
     * 计算线段与某个方块形状的最近命中距离（平方）。
     *
     * @param shape 方块形状（原点在 (0,0,0)）
     * @param pos   方块世界坐标
     * @param from  线段起点
     * @param to    线段终点
     * @return 命中点到起点的距离平方；没命中返回 {@link Double#MAX_VALUE}
     */
    private static double shapeHitDistanceSqr(VoxelShape shape, BlockPos pos, Vec3 from, Vec3 to) {
        double best = Double.MAX_VALUE;
        for (AABB box : shape.toAabbs()) {
            Optional<Vec3> hit = box.move(pos.getX(), pos.getY(), pos.getZ()).clip(from, to);
            if (hit.isPresent()) {
                best = Math.min(best, hit.get().distanceToSqr(from));
            }
        }
        return best;
    }

    /**
     * 取最近一次实体方块遮挡的距离平方（没挡住时为无穷大）。
     *
     * @param minecraft 客户端实例
     * @param player    玩家（用于流体 / 实体判定上下文）
     * @param eye       眼睛位置
     * @param end       射线终点
     * @return 遮挡距离平方
     */
    private static double occluderDistanceSqr(Minecraft minecraft, LocalPlayer player, Vec3 eye, Vec3 end) {
        BlockHitResult hit = minecraft.level.clip(
                new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.MISS) {
            return Double.MAX_VALUE;
        }
        return hit.getLocation().distanceToSqr(eye);
    }

    /**
     * 取这一格当前该显示哪个候选（每秒轮换）。
     *
     * <p>用游戏时间而不是系统时间：单机暂停时 {@code gameTime} 不动，ghost 也不会在暂停时
     * 偷偷换方块。候选只有一个时永远返回它。</p>
     *
     * @param entry    预览格
     * @param gameTime 当前世界游戏时间（tick）
     * @return 当前应显示的方块状态
     */
    private static BlockState displayState(ClientStructurePreview.PreviewEntry entry, long gameTime) {
        List<BlockState> states = entry.states();
        if (states.size() <= 1) {
            return states.get(0);
        }
        long cycleTicks = Math.max(1L, Math.round(Config.previewGhostCycleSeconds * 20.0D));
        int index = (int) ((gameTime / cycleTicks) % states.size());
        return states.get(index);
    }

    /**
     * 包一层顶点消费者，把写入的 alpha 乘上配置的透明度。
     *
     * <p>只改颜色里的 alpha，不碰坐标 / 贴图 / 光照，因此方块模型看起来与真实放置时一致，
     * 只是整体更透。{@code BlockModelRenderer} 写顶点时会经过 {@code color(...)}，所以这一层
     * 就能覆盖所有面。</p>
     */
    private static final class AlphaVertexConsumer implements VertexConsumer {

        /** 被包装的真实顶点消费者。 */
        private final VertexConsumer delegate;

        /** 要乘上去的透明度（0~1）。 */
        private final float opacity;

        private AlphaVertexConsumer(VertexConsumer delegate, float opacity) {
            this.delegate = delegate;
            this.opacity = opacity;
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            delegate.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer vertex(Matrix4f matrix, float x, float y, float z) {
            delegate.vertex(matrix, x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            delegate.color(red, green, blue, Math.round(alpha * opacity));
            return this;
        }

        @Override
        public VertexConsumer color(float red, float green, float blue, float alpha) {
            delegate.color(red, green, blue, alpha * opacity);
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            delegate.uv(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            delegate.overlayCoords(u, v);
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            delegate.uv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            delegate.normal(x, y, z);
            return this;
        }

        @Override
        public void endVertex() {
            delegate.endVertex();
        }

        @Override
        public void defaultColor(int red, int green, int blue, int alpha) {
            delegate.defaultColor(red, green, blue, Math.round(alpha * opacity));
        }

        @Override
        public void unsetDefaultColor() {
            delegate.unsetDefaultColor();
        }
    }
}
