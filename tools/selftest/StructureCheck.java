import com.glasstarnight.starwardhearth.multiblock.StructureRecipe;
import net.minecraft.core.BlockPos;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * 结构配方的纯逻辑断言：8 个朝向变换构成 D4 二面体群。
 *
 * <p>这 8 条 lambda 是手写的，写错一个的症状是「某个朝向看着能搭、就是激活不了」，
 * 属于典型的静默失效。这里用群论性质校验：互异、保 Y、保水平距离、旋转 90° 四阶、
 * 镜像二阶，并核对 180° / 270° 与 90° 幂次的关系。</p>
 */
final class StructureCheck {

    private StructureCheck() {
    }

    static void run() {
        structureTransforms();
    }

    private static void structureTransforms() {
        Check.eq("TRANSFORMS 数量（D4 的 8 个元素）", StructureRecipe.TRANSFORMS.size(), 8);

        BlockPos probe = new BlockPos(1, 7, 2);
        Set<BlockPos> images = new LinkedHashSet<>();
        for (UnaryOperator<BlockPos> transform : StructureRecipe.TRANSFORMS) {
            images.add(transform.apply(probe));
        }
        Check.eq("8 个变换两两互异", images.size(), 8);

        boolean keepsY = true;
        boolean keepsRadius = true;
        for (UnaryOperator<BlockPos> transform : StructureRecipe.TRANSFORMS) {
            BlockPos out = transform.apply(probe);
            if (out.getY() != probe.getY()) {
                keepsY = false;
            }
            if (out.getX() * out.getX() + out.getZ() * out.getZ()
                    != probe.getX() * probe.getX() + probe.getZ() * probe.getZ()) {
                keepsRadius = false;
            }
        }
        Check.isTrue("全部变换保持 Y（Y 轴不参与旋转）", keepsY);
        Check.isTrue("全部变换保持到锚点的水平距离", keepsRadius);

        UnaryOperator<BlockPos> rot90 = StructureRecipe.TRANSFORMS.get(1);
        UnaryOperator<BlockPos> rot180 = StructureRecipe.TRANSFORMS.get(2);
        UnaryOperator<BlockPos> rot270 = StructureRecipe.TRANSFORMS.get(3);
        UnaryOperator<BlockPos> mirror = StructureRecipe.TRANSFORMS.get(4);

        // 旋转 90° 是四阶元素：四次必须回到原位（角度写错会变成 45° 或重复 180°）。
        BlockPos byFour = probe;
        for (int i = 0; i < 4; i++) {
            byFour = rot90.apply(byFour);
        }
        Check.eq("旋转 90° 四次回到原位", byFour, probe);
        Check.eq("旋转 180° = 90° 两次", rot90.apply(rot90.apply(probe)), rot180.apply(probe));
        Check.eq("旋转 270° = 90° 三次", rot90.apply(rot90.apply(rot90.apply(probe))), rot270.apply(probe));

        // 镜像二阶：两次回到原位；且不改变 Y。
        Check.eq("镜像两次回到原位", mirror.apply(mirror.apply(probe)), probe);
    }
}
