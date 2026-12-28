package com.glasstarnight.starwardhearth.command;

import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * {@code /starwardhearth ignore}：查看与恢复**个人视图**里被忽略 / 移除的星。
 *
 * <ul>
 *     <li>{@code ignore list} —— 列出自己灰显（仍可见不可传）与已移除（星空里看不到）的星；</li>
 *     <li>{@code ignore restore <序号>} —— 恢复某一条（灰显与移除一起取消）。</li>
 * </ul>
 *
 * <p>都只影响执行者自己：不改注册表、不改方块、不影响别人的星空。观星时用 {@code I} 键
 * 或长按灰星两次是日常入口，这个命令用于查看与兜底恢复。</p>
 */
public final class IgnoreCommand {

    /** 工具类，禁止实例化。 */
    private IgnoreCommand() {
    }

    /**
     * 构建 {@code ignore} 子命令片段。
     *
     * @return 挂在 {@code /starwardhearth} 下的字面量节点
     */
    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("ignore")
                .then(Commands.literal("list")
                        .executes(IgnoreCommand::list))
                .then(Commands.literal("restore")
                        .then(Commands.argument("index", IntegerArgumentType.integer(1))
                                .executes(context -> restore(context,
                                        IntegerArgumentType.getInteger(context, "index")))));
    }

    /**
     * 收集该玩家个人视图里被忽略 / 移除的星（按身份排序，序号稳定）。
     *
     * @param player 玩家
     * @return 个人视图条目列表
     */
    private static List<Override> overrides(ServerPlayer player) {
        StarRegistryData data = StarRegistryData.get(player.serverLevel());
        UUID playerId = player.getGameProfile().getId();
        List<Override> result = new ArrayList<>();
        for (ResourceLocation dimension : data.dimensions()) {
            for (StarEntry entry : data.starsIn(dimension)) {
                if (data.isIgnored(playerId, entry.id())) {
                    result.add(new Override(dimension, entry));
                }
            }
        }
        result.sort(Comparator.comparing(override -> override.entry().id().toString()));
        return result;
    }

    /**
     * 列出个人视图里被忽略 / 移除的星。
     *
     * @param context 命令上下文
     * @return 条目数
     */
    private static int list(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.translatable("commands.starwardhearth.ignore.players_only"));
            return 0;
        }
        StarRegistryData data = StarRegistryData.get(player.serverLevel());
        UUID playerId = player.getGameProfile().getId();
        List<Override> entries = overrides(player);
        if (entries.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("commands.starwardhearth.ignore.none"), false);
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("commands.starwardhearth.ignore.header"), false);
        for (int i = 0; i < entries.size(); i++) {
            int index = i + 1;
            Override override = entries.get(i);
            boolean hidden = data.isHidden(playerId, override.entry().id());
            String tagKey = hidden
                    ? "commands.starwardhearth.ignore.hidden_tag"
                    : "commands.starwardhearth.ignore.ignored_tag";
            source.sendSuccess(() -> Component.translatable("commands.starwardhearth.ignore.entry",
                    index, override.entry().displayName(),
                    override.dimension().toString() + " " + override.entry().pos().toShortString(),
                    Component.translatable(tagKey)), false);
        }
        return entries.size();
    }

    /**
     * 恢复某一条个人视图记录（取消灰显与移除）。
     *
     * @param context 命令上下文
     * @param index   列表序号（从 1 开始）
     * @return 成功恢复返回 1
     */
    private static int restore(CommandContext<CommandSourceStack> context, int index) {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.translatable("commands.starwardhearth.ignore.players_only"));
            return 0;
        }
        List<Override> entries = overrides(player);
        if (index < 1 || index > entries.size()) {
            source.sendFailure(Component.translatable("commands.starwardhearth.ignore.bad_index", index));
            return 0;
        }
        Override target = entries.get(index - 1);
        StarRegistryData data = StarRegistryData.get(player.serverLevel());
        UUID playerId = player.getGameProfile().getId();
        data.setIgnored(playerId, target.entry().id(), false);
        data.setHidden(playerId, target.entry().id(), false);
        // 忽略 / 隐藏位进了快照指纹，这次同步只会重发本人的星空
        ModNetwork.sync(player.serverLevel());
        source.sendSuccess(() -> Component.translatable("commands.starwardhearth.ignore.restored"), false);
        return 1;
    }

    /**
     * 一条个人视图记录：它属于哪个维度 + 星星档案。
     *
     * @param dimension 维度 ID
     * @param entry     星星档案
     */
    private record Override(ResourceLocation dimension, StarEntry entry) {
    }
}
