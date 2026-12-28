package com.glasstarnight.starwardhearth.command;

import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/**
 * {@code /starwardhearth prune}：清理失效星星（幽灵星引）。
 *
 * <ul>
 *     <li>{@code prune} —— 真正删除；</li>
 *     <li>{@code prune list} —— 只预览名单，一条都不删（删除不可逆，先看一眼更稳）。</li>
 * </ul>
 *
 * <p>适用场景：维度数据被外部删除 / 回档、旧版本结构重写遗留、方块被不触发
 * {@code onRemove} 的方式替换——这些情况下星空里还挂着星，传送过去却没有星核。</p>
 *
 * <p>只检查**当前已加载的维度**：没加载的维度会原样保留（命令会报出跳过了几个维度），
 * 避免把从未去过的末地/自定义维度整张表误清空。</p>
 */
public final class PruneCommand {

    /** 工具类，禁止实例化。 */
    private PruneCommand() {
    }

    /**
     * 构建 {@code prune} 子命令片段。
     *
     * @return 挂在 {@code /starwardhearth} 下的字面量节点
     */
    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("prune")
                .requires(source -> source.hasPermission(2))
                .executes(context -> run(context, false))
                .then(Commands.literal("list")
                        .executes(context -> run(context, true)));
    }

    /**
     * 执行一次清理（或预览）。
     *
     * @param context 命令上下文
     * @param dryRun  为 {@code true} 时只统计不删除
     * @return 命中的失效星星数量
     */
    private static int run(CommandContext<CommandSourceStack> context, boolean dryRun) {
        CommandSourceStack source = context.getSource();
        StarRegistryData.PruneResult result =
                StarRegistryData.get(source.getLevel()).prune(source.getServer(), dryRun);
        if (result.removed() > 0) {
            source.sendSuccess(() -> Component.translatable(
                    dryRun ? "commands.starwardhearth.prune.preview" : "commands.starwardhearth.prune.removed",
                    result.removed()), true);
        } else {
            source.sendSuccess(() -> Component.translatable(
                    "commands.starwardhearth.prune.none"), false);
        }
        if (result.skippedDimensions() > 0) {
            source.sendSuccess(() -> Component.translatable(
                    "commands.starwardhearth.prune.skipped", result.skippedDimensions()), false);
        }
        return result.removed();
    }
}
