package com.glasstarnight.starwardhearth.command;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.api.FlavorPrimitive;
import com.glasstarnight.starwardhearth.api.FlavorPrimitiveRegistry;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.flavor.FlavorAccess;
import com.glasstarnight.starwardhearth.flavor.FlavorIngredient;
import com.glasstarnight.starwardhearth.flavor.FlavorLimits;
import com.glasstarnight.starwardhearth.flavor.FlavorOperations;
import com.glasstarnight.starwardhearth.flavor.FlavorRegistry;
import com.glasstarnight.starwardhearth.flavor.FlavorType;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorEffect;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

/**
 * {@code /starwardhearth flavor ...} 命令族：风味的**查看、体检、直接改写**。
 *
 * <p>存在的理由是“把排查从日志搬到命令”：风味是数据包内容，服主 / 整合包作者改一个 JSON
 * 就要知道它到底有没有加载、材料写没写错、存档里有没有残留的已删除风味；此前这些信息只能
 * 从控制台日志里翻（而且那些日志按日志约定必须是 debug，默认根本看不到）。</p>
 *
 * <ul>
 *     <li>{@code list}（权限 0）——列出已加载风味、等级上限、材料与效果条数；</li>
 *     <li>{@code validate}（权限 2）——检查材料物品是否已注册、存档里是否挂着已删除的风味、
 *     并列出没有任何已加载风味在用的原语；</li>
 *     <li>{@code attach <pos> <flavor> [level]}（权限 2）——直接设定等级，测试用；</li>
 *     <li>{@code detach <pos> <flavor> [count]}（权限 2）——直接降级 / 移除，清理脏数据用。</li>
 * </ul>
 *
 * <p><b>attach / detach 不是玩家玩法的入口</b>：玩家仍只能“把东西丢到星核上方”
 * （{@code event/FlavorTossHandler}）。命令走的是同一套同步（写活跃注册表 + 重算净结果 +
 * 广播星空快照），所以它改出来的结果与玩家亲手操作完全等价，只是跳过了材料消耗。</p>
 */
public final class FlavorCommand {

    /** 子命令：{@code flavor}。 */
    private static final String FLAVOR = "flavor";

    /** 错误：目标坐标没有星核。 */
    private static final SimpleCommandExceptionType ERROR_NOT_CORE = new SimpleCommandExceptionType(
            Component.translatable("commands.starwardhearth.flavor.error.not_core"));

    /** 工具类，禁止实例化。 */
    private FlavorCommand() {
    }

    /**
     * 构造 {@code flavor} 子命令节点。
     *
     * @return 命令节点，供 {@code ModCommands} 挂到根下
     */
    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal(FLAVOR)
                .then(Commands.literal("list")
                        .executes(context -> list(context.getSource())))
                .then(Commands.literal("validate")
                        .requires(source -> source.hasPermission(2))
                        .executes(context -> validate(context.getSource())))
                .then(Commands.literal("attach")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .then(Commands.argument("flavor", ResourceLocationArgument.id())
                                        .executes(context -> attach(context.getSource(),
                                                BlockPosArgument.getLoadedBlockPos(context, "pos"),
                                                ResourceLocationArgument.getId(context, "flavor"), 1))
                                        .then(Commands.argument("level",
                                                        IntegerArgumentType.integer(1, FlavorLimits.MAX_LEVEL))
                                                .executes(context -> attach(context.getSource(),
                                                        BlockPosArgument.getLoadedBlockPos(context, "pos"),
                                                        ResourceLocationArgument.getId(context, "flavor"),
                                                        IntegerArgumentType.getInteger(context, "level")))))))
                .then(Commands.literal("detach")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .then(Commands.argument("flavor", ResourceLocationArgument.id())
                                        .executes(context -> detach(context.getSource(),
                                                BlockPosArgument.getLoadedBlockPos(context, "pos"),
                                                ResourceLocationArgument.getId(context, "flavor"), 1))
                                        .then(Commands.argument("count",
                                                        IntegerArgumentType.integer(1, FlavorLimits.MAX_LEVEL))
                                                .executes(context -> detach(context.getSource(),
                                                        BlockPosArgument.getLoadedBlockPos(context, "pos"),
                                                        ResourceLocationArgument.getId(context, "flavor"),
                                                        IntegerArgumentType.getInteger(context, "count")))))));
    }

    /**
     * 列出已加载的全部风味。
     *
     * @param source 命令来源
     * @return 列出的风味数量
     */
    private static int list(CommandSourceStack source) {
        List<FlavorType> all = FlavorRegistry.all();
        if (all.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("commands.starwardhearth.flavor.list.empty"), false);
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("commands.starwardhearth.flavor.list.header",
                all.size()), false);
        for (FlavorType flavor : all) {
            // 每行一个风味：ID 金色、材料与效果条数直接给出，数据包作者一眼能核对自己写了什么
            Component line = Component.translatable("commands.starwardhearth.flavor.list.entry",
                    Component.literal(flavor.id().toString()).withStyle(ChatFormatting.GOLD),
                    flavor.maxLevel(),
                    materialsOf(flavor),
                    flavor.effects().size());
            source.sendSuccess(() -> line, false);
        }
        return all.size();
    }

    /**
     * 体检：数据包层面的材料 ID 是否已注册、存档层面是否挂着已删除的风味。
     *
     * <p>体检：数据包层面的材料 ID 是否已注册、存档层面是否挂着已删除的风味、总开关状态，
     * 并顺带列出「没有任何已加载风味在用」的原语（不是错误，用来判断哪条原语是白加的）。</p>
     *
     * <p>这两类静默问题此前都查不到：材料写错只是永远匹配不到，风味被删则存档里留一条
     * 谁也取不下来的旧 ID。命令把它们点名报出来。</p>
     *
     * @param source 命令来源
     * @return 发现的问题总数
     */
    private static int validate(CommandSourceStack source) {
        source.sendSuccess(() -> Component.translatable("commands.starwardhearth.flavor.validate.header"), false);
        if (!Config.flavorEnabled) {
            source.sendSuccess(() -> Component.translatable("commands.starwardhearth.flavor.validate.disabled")
                    .withStyle(ChatFormatting.YELLOW), false);
        }
        int issues = 0;
        // 1. 材料：物品标签是动态的，无法静态判断；这里只查“具体物品 ID 是否已注册”
        for (FlavorType flavor : FlavorRegistry.all()) {
            for (FlavorIngredient ingredient : flavor.ingredients()) {
                ResourceLocation item = ingredient.itemId();
                if (item == null || ForgeRegistries.ITEMS.containsKey(item)) {
                    continue;
                }
                issues++;
                Component line = Component.translatable(
                        "commands.starwardhearth.flavor.validate.material_missing",
                        flavor.id().toString(), item.toString()).withStyle(ChatFormatting.RED);
                source.sendSuccess(() -> line, false);
            }
        }
        // 2. 存档：活跃星核上挂着、但数据包已经删掉的风味（取下时找不到定义）
        int orphans = 0;
        MinecraftServer server = source.getServer();
        StarRegistryData data = StarRegistryData.get(server);
        for (ResourceLocation dimension : data.dimensions()) {
            for (StarEntry entry : data.starsIn(dimension)) {
                for (ResourceLocation id : entry.flavors().keySet()) {
                    if (FlavorRegistry.byId(id) != null) {
                        continue;
                    }
                    orphans++;
                    Component line = Component.translatable(
                            "commands.starwardhearth.flavor.validate.orphan",
                            dimension.toString(), coordinatesOf(entry.pos()), id.toString())
                            .withStyle(ChatFormatting.RED);
                    source.sendSuccess(() -> line, false);
                }
            }
        }
        final int issueCount = issues;
        final int orphanCount = orphans;
        // 3. 台账覆盖：哪些原语没有任何已加载风味在用。
        //    这不是错误（原语是给数据包作者的工具，空着也合法），只是让加原语的人一眼看到
        //    「哪条是白加的」——风味原语数量已经到健康区间上沿，大多数新原语会长期零使用。
        Map<String, Integer> usage = new LinkedHashMap<>();
        // 台账覆盖统计也要把附属注册的外部原语算进去，否则它们永远不出现在“未使用”清单里
        for (FlavorPrimitive primitive : FlavorPrimitiveRegistry.all()) {
            usage.put(primitive.id(), 0);
        }
        for (FlavorType flavor : FlavorRegistry.all()) {
            for (FlavorEffect effect : flavor.effects()) {
                usage.merge(effect.kind().id(), 1, Integer::sum);
            }
        }
        List<String> unused = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : usage.entrySet()) {
            if (entry.getValue() == 0) {
                unused.add(entry.getKey());
            }
        }
        if (!unused.isEmpty()) {
            Component line = Component.translatable("commands.starwardhearth.flavor.validate.unused",
                    unused.size(), String.join(", ", unused)).withStyle(ChatFormatting.GRAY);
            source.sendSuccess(() -> line, false);
        }
        if (issueCount == 0 && orphanCount == 0) {
            source.sendSuccess(() -> Component.translatable(
                    "commands.starwardhearth.flavor.validate.ok").withStyle(ChatFormatting.GREEN), false);
        }
        source.sendSuccess(() -> Component.translatable(
                "commands.starwardhearth.flavor.validate.summary", issueCount, orphanCount), false);
        return issueCount + orphanCount;
    }

    /**
     * 直接设定某台星核上某种风味的等级。
     *
     * @param source      命令来源
     * @param pos         星核坐标
     * @param id          风味 ID
     * @param targetLevel 目标等级（1 ~ 该风味上限）
     * @return 设定后的等级
     * @throws CommandSyntaxException 坐标不是星核 / 风味没有加载时抛出
     */
    private static int attach(CommandSourceStack source, BlockPos pos, ResourceLocation id, int targetLevel)
            throws CommandSyntaxException {
        ServerLevel level = source.getLevel();
        if (!(level.getBlockEntity(pos) instanceof StarCoreBlockEntity core)) {
            throw ERROR_NOT_CORE.create();
        }
        if (FlavorRegistry.byId(id) == null) {
            throw unknownFlavor(id);
        }
        int actual = FlavorOperations.setFlavorLevel(level, pos, id, targetLevel);
        if (actual < 0) {
            // 理论上前面已经校验过；保留兜底，避免命令报“成功”而实际什么都没做
            throw ERROR_NOT_CORE.create();
        }
        // 命令绕开 ownerOnly（权限等级已约束），但同样留一条审计：谁改了什么必须可查
        FlavorAccess.auditCommand(actorOf(source), source.getTextName(), core, id, actual);
        final int applied = actual;
        source.sendSuccess(() -> Component.translatable("commands.starwardhearth.flavor.attach.done",
                id.toString(), applied, coordinatesOf(pos)), true);
        return applied;
    }

    /**
     * 直接降低 / 移除某台星核上的某种风味。
     *
     * <p>对“数据包已删除的风味”也有效（{@code targetLevel} 到 0 即移除）——那正是清理
     * {@code validate} 报出来的脏数据的入口。</p>
     *
     * @param source 命令来源
     * @param pos    星核坐标
     * @param id     风味 ID
     * @param count  要降的级数（降到 0 即移除）
     * @return 设定后的等级（0 = 已移除）
     * @throws CommandSyntaxException 坐标不是星核 / 星核上没有该风味时抛出
     */
    private static int detach(CommandSourceStack source, BlockPos pos, ResourceLocation id, int count)
            throws CommandSyntaxException {
        ServerLevel level = source.getLevel();
        if (!(level.getBlockEntity(pos) instanceof StarCoreBlockEntity core)) {
            throw ERROR_NOT_CORE.create();
        }
        int current = core.getFlavors().levelOf(id);
        if (current <= 0) {
            Component message = Component.translatable(
                    "commands.starwardhearth.flavor.error.not_present", id.toString());
            throw new SimpleCommandExceptionType(message).create();
        }
        int actual = FlavorOperations.setFlavorLevel(level, pos, id, Math.max(0, current - count));
        if (actual < 0) {
            throw ERROR_NOT_CORE.create();
        }
        // 命令绕开 ownerOnly（权限等级已约束），但同样留一条审计：谁改了什么必须可查
        FlavorAccess.auditCommand(actorOf(source), source.getTextName(), core, id, actual);
        final int remaining = actual;
        Component message = remaining == 0
                ? Component.translatable("commands.starwardhearth.flavor.detach.removed",
                id.toString(), coordinatesOf(pos))
                : Component.translatable("commands.starwardhearth.flavor.detach.done",
                id.toString(), remaining, coordinatesOf(pos));
        source.sendSuccess(() -> message, true);
        return remaining;
    }

    /**
     * 把风味的材料条件拼成一行可读文本（{@code 物品ID} 或 {@code #标签}）。
     *
     * @param flavor 风味定义
     * @return 材料文本
     */
    private static Component materialsOf(FlavorType flavor) {
        List<String> parts = new ArrayList<>(flavor.ingredients().size());
        for (FlavorIngredient ingredient : flavor.ingredients()) {
            if (ingredient.itemId() != null) {
                parts.add(ingredient.itemId().toString());
            } else if (ingredient.tagId() != null) {
                parts.add("#" + ingredient.tagId());
            }
        }
        return Component.literal(String.join(", ", parts));
    }

    /**
     * 把方块坐标拼成 {@code x y z} 文本。
     *
     * @param pos 坐标
     * @return 坐标文本
     */
    private static String coordinatesOf(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    /**
     * 取命令执行者中的玩家；控制台 / 命令方块执行时返回 {@code null}。
     *
     * <p>审计日志需要区分“谁亲手改的”与“控制台改的”，但两者都不该绕过
     * {@link FlavorAccess#auditCommand}——命令入口同样要留痕。</p>
     *
     * @param source 命令来源
     * @return 玩家执行者；非玩家来源返回 {@code null}
     */
    @Nullable
    private static Player actorOf(CommandSourceStack source) {
        return source.getEntity() instanceof Player player ? player : null;
    }

    /**
     * 构造“风味没有加载”的异常，带上是哪个 ID。
     *
     * <p>{@link SimpleCommandExceptionType} 每次新建而不是复用静态实例：它的提示文本要带
     * 具体风味 ID，静态实例做不到（构造后提示就固定了）。</p>
     *
     * @param id 风味 ID
     * @return 命令异常
     */
    private static CommandSyntaxException unknownFlavor(ResourceLocation id) {
        return new SimpleCommandExceptionType(Component.translatable(
                "commands.starwardhearth.flavor.error.unknown_flavor", id.toString())).create();
    }
}
