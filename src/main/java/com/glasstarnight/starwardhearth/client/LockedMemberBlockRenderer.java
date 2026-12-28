package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.block.LockedMemberBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;

/**
 * 锁定成员方块的渲染器：把「锁定方块」画成它「被锁定前」的原方块外观。
 *
 * <p>锁定方块自身 {@code getRenderShape} 返回 {@code INVISIBLE}（不画自己的模型），
 * 这里每帧从方块实体读出原方块状态，用原版 {@code BlockRenderDispatcher#renderSingleBlock}
 * 把它画在方块位置。这样玩家看到的仍是自己放进去的钻石块 / 其它材料，几乎无感。</p>
 *
 * <p><b>渲染通道按原方块取</b>：活板门、树叶、玻璃板是 cutout，玻璃、冰、水是 translucent。
 * 一律用 {@code RenderType.solid()} 会把带 alpha 的贴图画成不透明，侧面看就像「一整块」。</p>
 *
 * <p>只处理「有原方块记录」的情况；记录缺失（旧存档 / 解析失败）时不画任何东西，
 * 方块位置会短暂空着，但结构判定与掉落仍按方块实体数据兜底。</p>
 */
public class LockedMemberBlockRenderer implements BlockEntityRenderer<LockedMemberBlockEntity> {

    /**
     * 构造渲染器（1.20.1 的 BER 由原版以 {@code Context} 调用）。
     *
     * @param context 原版提供的渲染上下文（本渲染器用不到，签名必须保留）
     */
    public LockedMemberBlockRenderer(BlockEntityRendererProvider.Context context) {
    }

    /**
     * 每帧渲染锁定成员方块：画成原方块。
     *
     * @param blockEntity   锁定成员方块实体
     * @param partialTick   部分 tick（插值用，本渲染不需要）
     * @param poseStack     已平移到方块位置的姿态栈
     * @param bufferSource  顶点缓冲源
     * @param packedLight   合并光照
     * @param packedOverlay 合并覆盖
     */
    @Override
    public void render(LockedMemberBlockEntity blockEntity, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        // 探针开关打开时外观由区块网格 + LockedMemberBakedModel 负责，这里再画一次会重影
        if (com.glasstarnight.starwardhearth.block.LockedMemberBlock.isDynamicModel()) {
            return;
        }
        BlockState original = blockEntity.getOriginalState();
        if (original == null || original.isAir()) {
            return;
        }
        // 用原版渲染器把「原方块」画在当前位置（poseStack 已平移到方块原点）。
        // renderType 必须跟随原方块：cutout 的活板门 / 树叶、translucent 的玻璃 / 冰
        // 在 solid 通道下会丢掉透明像素，看起来像一整块不透明方块。
        RenderType renderType = ItemBlockRenderTypes.getChunkRenderType(original);
        // 7 参重载是 Forge 1.20.1 推荐版本（5 参版本已 @Deprecated）：
        // 普通完整方块没有 ModelData，用 ModelData.EMPTY。
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(
                original, poseStack, bufferSource, packedLight, packedOverlay,
                ModelData.EMPTY, renderType);
    }
}
