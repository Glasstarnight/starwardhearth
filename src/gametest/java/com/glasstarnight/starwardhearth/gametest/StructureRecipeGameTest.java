package com.glasstarnight.starwardhearth.gametest;

import com.glasstarnight.starwardhearth.multiblock.StructureRecipe;
import com.glasstarnight.starwardhearth.multiblock.StructureRecipeLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;

import java.util.List;

/**
 * 结构配方的**全量体检**：遍历数据包里真实加载的每一份配方，而不是只测内置祭坛那四份。
 *
 * <p><b>为什么需要它</b>：{@code MultiblockGameTest} 只摆内置祭坛的预期形状。整合包或
 * 新命名空间往 {@code multiblock/} 里放一份写坏的配方时，加载器只会记一条 {@code warn}
 * 并跳过/容忍，启动日志很容易被忽略——本测试让「任何一份真实配方不可用」在 GameTest 里
 * 直接报红，把「日志里看不出来」的配置错误变成可执行的断言。</p>
 *
 * <p><b>只断言「加载器已经收下的配方」</b>：被拒载的坏配方不会出现在
 * {@link StructureRecipeLoader#recipes()} 里，所以这里不重复测解析期分支
 * （那部分在 {@code MultiblockGameTest} 里用临时 JSON 覆盖）。本测试守的是另一件
 * 更隐蔽的事：配方<b>解析成功了，但结构上不可能被激活</b>——没有 core、core 不在原点、
 * 部件没有任何方块描述。这类配方不报错、不警告，只是永远配不上。</p>
 *
 * <p><b>模板</b>：本测试不摆方块，用 3×3×3 的空板即可；文件名必须与类名对应
 * （{@code structurerecipegametest.empty.nbt}），否则运行时报
 * {@code Could not find structure file}，编译期不会报错。</p>
 */
@GameTestHolder("starwardhearth")
public final class StructureRecipeGameTest {

    /** 工具类。 */
    private StructureRecipeGameTest() {
    }

    /**
     * 每一份已加载的结构配方都必须有且仅有一个位于原点的 core，且每个部件都有方块描述。
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty")
    public static void everyLoadedStructureRecipeIsUsable(GameTestHelper helper) {
        List<StructureRecipe> recipes = StructureRecipeLoader.recipes();
        helper.assertTrue(!recipes.isEmpty(),
                "数据包应当至少加载一份结构配方（当前 0 份：加载器没跑或路径写错）");

        for (StructureRecipe recipe : recipes) {
            String id = recipe.id().toString();
            helper.assertTrue(!recipe.parts().isEmpty(), "配方 " + id + " 没有任何部件");

            int cores = 0;
            boolean coreAtOrigin = false;
            for (StructureRecipe.Part part : recipe.parts()) {
                if (part.core()) {
                    cores++;
                    if (part.offset().equals(BlockPos.ZERO)) {
                        coreAtOrigin = true;
                    }
                }
                helper.assertTrue(part.core() || part.tag() != null || part.block() != null,
                        "配方 " + id + " 在 " + part.offset() + " 的部件没有方块描述（core / tag / block 三选一）");
            }
            helper.assertTrue(cores == 1,
                    "配方 " + id + " 应当恰好有一个 core 部件，实际 " + cores + " 个");
            helper.assertTrue(coreAtOrigin,
                    "配方 " + id + " 的 core 必须位于 (0,0,0)——激活时以星核为锚点展开");
            helper.assertTrue(recipe.level() >= 1,
                    "配方 " + id + " 的等级应至少为 1，实际 " + recipe.level());
        }

        helper.succeed();
    }
}
