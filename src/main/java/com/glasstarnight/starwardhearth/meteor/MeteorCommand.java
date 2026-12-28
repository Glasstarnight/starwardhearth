package com.glasstarnight.starwardhearth.meteor;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * {@code /meteor} 命令：手动召唤流星 + 流星地点配置管理。
 *
 * <p><b>召唤</b>：{@code /meteor summon [<玩家>] [<半径>]}——跳过时间窗、概率、
 * 冷却与群系校验，直接在目标玩家周围随机落点生成一颗流星（生成逻辑与自然触发
 * 共用 {@link MeteorSpawner#spawnMeteorAt}）。</p>
 *
 * <p><b>流星雨</b>：{@code /meteor shower [<秒数>]} 在当前维度强制开一段雨窗
 * （默认用配置时长，跳过每夜概率与时间窗校验，仍走 {@code venues} 与节拍），
 * {@code /meteor shower stop} 停止强制雨窗；自然雨窗不受影响。强制状态只在内存。</p>
 *
 * <p><b>地点配置</b>：{@code /meteor rule list}、{@code add <维度> <群系>}、
 * {@code remove <维度> <群系>}、{@code clear <维度>}——维度与群系参数都带 Tab 补全
 * （维度取 {@code server.levelKeys()}，群系取 {@code Registries.BIOME}），
 * 改完立即写回配置并落盘，不用手敲群系 ID。</p>
 *
 * <p>权限等级 2（命令方块 / OP）。单人游戏需要开启作弊才能使用。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID)
public final class MeteorCommand {

    /** 命令字面量：{@code /meteor}。 */
    private static final String ROOT = "meteor";

    /** 子命令：{@code summon}。 */
    private static final String SUMMON = "summon";

    /** 子命令：{@code shower}（调试用流星雨后门）。 */
    private static final String SHOWER = "shower";

    /** 流星雨子命令：停止强制雨窗。 */
    private static final String STOP = "stop";

    /** 子命令：{@code rule}。 */
    private static final String RULE = "rule";

    /** 规则子命令：列出全部条目。 */
    private static final String LIST = "list";

    /** 规则子命令：给某维度追加一个群系。 */
    private static final String ADD = "add";

    /** 规则子命令：从某维度移除一个群系。 */
    private static final String REMOVE = "remove";

    /** 规则子命令：清空某个维度的全部条目。 */
    private static final String CLEAR = "clear";

    /** 目标玩家参数名。 */
    private static final String ARG_TARGETS = "targets";

    /** 半径参数名。 */
    private static final String ARG_RADIUS = "radius";

    /** 强制雨窗时长参数名（秒）。 */
    private static final String ARG_SECONDS = "seconds";

    /** 维度参数名。 */
    private static final String ARG_DIMENSION = "dimension";

    /** 群系参数名。 */
    private static final String ARG_BIOME = "biome";

    /** 维度 Tab 补全：服务端已注册的全部维度 ID。 */
    private static final SuggestionProvider<CommandSourceStack> DIMENSION_SUGGESTIONS =
            (context, builder) -> {
                List<ResourceLocation> ids = new ArrayList<>();
                for (ServerLevel level : context.getSource().getServer().getAllLevels()) {
                    ids.add(level.dimension().location());
                }
                return SharedSuggestionProvider.suggestResource(ids, builder);
            };

    /**
     * 群系 Tab 补全：服务端注册表里的全部群系 ID（含数据包 / 其它模组加入的群系）。
     *
     * <p>按“值 → {@code getKey}”收集，不依赖 {@code Registry#keySet()} 在当前映射下
     * 返回的是 ID 还是 {@code ResourceKey}。</p>
     */
    private static final SuggestionProvider<CommandSourceStack> BIOME_SUGGESTIONS =
            (context, builder) -> {
                Registry<Biome> registry = context.getSource().getServer().registryAccess()
                        .registryOrThrow(Registries.BIOME);
                List<ResourceLocation> ids = new ArrayList<>();
                for (Biome biome : registry) {
                    ResourceLocation id = registry.getKey(biome);
                    if (id != null) {
                        ids.add(id);
                    }
                }
                return SharedSuggestionProvider.suggestResource(ids, builder);
            };

    /** 工具类，禁止实例化。 */
    private MeteorCommand() {
    }

    /**
     * 注册 {@code /meteor} 命令树。
     *
     * @param event Forge 的命令注册事件（game bus）
     */
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(ROOT)
                // 后门命令：只给 OP（等级 2）用，避免普通玩家拿它刷流星 / 改配置
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal(SUMMON)
                        .executes(context -> {
                            // 缺省目标 = 执行者自己；执行者不是玩家时原版会抛出带提示的异常
                            ServerPlayer self = context.getSource().getPlayerOrException();
                            return summon(context.getSource(), List.of(self), Config.meteorTargetRadius);
                        })
                        .then(Commands.argument(ARG_TARGETS, EntityArgument.players())
                                .executes(context -> summon(context.getSource(),
                                        EntityArgument.getPlayers(context, ARG_TARGETS),
                                        Config.meteorTargetRadius))
                                .then(Commands.argument(ARG_RADIUS, IntegerArgumentType.integer(4, 128))
                                        .executes(context -> summon(context.getSource(),
                                                EntityArgument.getPlayers(context, ARG_TARGETS),
                                                IntegerArgumentType.getInteger(context, ARG_RADIUS))))))
                // 流星雨调试后门：强制开一段雨窗（默认用配置时长）或停止
                .then(Commands.literal(SHOWER)
                        .executes(context -> startShower(context.getSource(),
                                Config.meteorShowerDurationSeconds))
                        .then(Commands.argument(ARG_SECONDS, IntegerArgumentType.integer(10, 600))
                                .executes(context -> startShower(context.getSource(),
                                        IntegerArgumentType.getInteger(context, ARG_SECONDS))))
                        .then(Commands.literal(STOP)
                                .executes(context -> stopShower(context.getSource()))))
                // 地点配置：带维度 / 群系 Tab 补全，改完立即落盘
                .then(Commands.literal(RULE)
                        .then(Commands.literal(LIST)
                                .executes(context -> listRules(context.getSource())))
                        .then(Commands.literal(ADD)
                                .then(Commands.argument(ARG_DIMENSION, ResourceLocationArgument.id())
                                        .suggests(DIMENSION_SUGGESTIONS)
                                        .then(Commands.argument(ARG_BIOME, ResourceLocationArgument.id())
                                                .suggests(BIOME_SUGGESTIONS)
                                                .executes(context -> addRule(context.getSource(),
                                                        ResourceLocationArgument.getId(context, ARG_DIMENSION),
                                                        ResourceLocationArgument.getId(context, ARG_BIOME))))))
                        .then(Commands.literal(REMOVE)
                                .then(Commands.argument(ARG_DIMENSION, ResourceLocationArgument.id())
                                        .suggests(DIMENSION_SUGGESTIONS)
                                        .then(Commands.argument(ARG_BIOME, ResourceLocationArgument.id())
                                                .suggests(BIOME_SUGGESTIONS)
                                                .executes(context -> removeRule(context.getSource(),
                                                        ResourceLocationArgument.getId(context, ARG_DIMENSION),
                                                        ResourceLocationArgument.getId(context, ARG_BIOME))))))
                        .then(Commands.literal(CLEAR)
                                .then(Commands.argument(ARG_DIMENSION, ResourceLocationArgument.id())
                                        .suggests(DIMENSION_SUGGESTIONS)
                                        .executes(context -> clearRules(context.getSource(),
                                                ResourceLocationArgument.getId(context, ARG_DIMENSION)))))));
    }

    /**
     * 对每个目标玩家在其周围随机采样落点并立即生成一颗流星。
     *
     * <p>落点取该列地表（忽略树叶）；不校验群系、不看时间窗与冷却——这是后门，
     * 想让它落哪就落哪。</p>
     *
     * @param source  命令来源（用于取当前维度与发送反馈）
     * @param targets 目标玩家
     * @param radius  落点散布半径（格）
     * @return 实际召唤的流星数
     */
    private static int summon(CommandSourceStack source, Collection<ServerPlayer> targets, int radius) {
        int spawned = 0;
        for (ServerPlayer target : targets) {
            // 落点必须按目标玩家自己的世界算：命令源在主世界、目标在下界时，
            // 用 source.getLevel() 会把流星生成到主世界的同坐标高度图上
            ServerLevel level = target.serverLevel();
            // 圆盘均匀采样（sqrt 保证边缘不被挤成一圈）
            double angle = level.random.nextDouble() * Math.PI * 2.0D;
            double dist = Math.sqrt(level.random.nextDouble()) * radius;
            double x = target.getX() + Math.cos(angle) * dist;
            double z = target.getZ() + Math.sin(angle) * dist;
            BlockPos surface = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    new BlockPos((int) Math.floor(x), 0, (int) Math.floor(z)));
            MeteorSpawner.spawnMeteorAt(level, Vec3.atCenterOf(surface.above()), null);
            spawned++;
        }
        final int count = spawned;
        final int usedRadius = radius;
        source.sendSuccess(() -> Component.translatable(
                "commands.starwardhearth.meteor.summon.success", count, usedRadius), true);
        return spawned;
    }

    /**
     * 调试用：在当前维度强制开启一段雨窗（跳过每夜概率与时间窗校验，仍受 venues 与节拍约束）。
     *
     * @param source  命令来源
     * @param seconds 持续秒数
     * @return 持续秒数
     */
    private static int startShower(CommandSourceStack source, int seconds) {
        MeteorSpawner.forceShower(source.getLevel(), seconds);
        source.sendSuccess(() -> Component.translatable(
                "commands.starwardhearth.meteor.shower.started", seconds), true);
        return seconds;
    }

    /**
     * 调试用：停止当前维度由命令强制开启的雨窗（自然雨窗不受影响）。
     *
     * @param source 命令来源
     * @return 恒为 1
     */
    private static int stopShower(CommandSourceStack source) {
        MeteorSpawner.stopForcedShower(source.getLevel());
        source.sendSuccess(() -> Component.translatable(
                "commands.starwardhearth.meteor.shower.stopped"), true);
        return 1;
    }

    /**
     * 列出当前全部流星地点条目（原样输出，和 toml 里看到的一致）。
     *
     * @param source 命令来源
     * @return 条目数量
     */
    private static int listRules(CommandSourceStack source) {
        List<String> entries = Config.meteorVenueEntryList();
        if (entries.isEmpty()) {
            source.sendSuccess(() -> Component.translatable(
                    "commands.starwardhearth.meteor.rule.list.empty"), false);
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(
                "commands.starwardhearth.meteor.rule.list.header", entries.size()), false);
        for (String entry : entries) {
            source.sendSuccess(() -> Component.literal(entry), false);
        }
        return entries.size();
    }

    /**
     * 给某个维度追加一个群系；该维度还不在地点清单里时新建一行。
     *
     * <p>只改 {@code =} 后面的群系列表，行尾已有的参数覆盖段原样保留；维度行是
     * {@code *}（全群系）时视作已包含，不重复添加。</p>
     *
     * @param source    命令来源
     * @param dimension 维度 ID
     * @param biome     群系 ID
     * @return 实际修改的行数（0 表示没有变化）
     */
    private static int addRule(CommandSourceStack source, ResourceLocation dimension, ResourceLocation biome) {
        List<String> entries = new ArrayList<>(Config.meteorVenueEntryList());
        String dimensionId = dimension.toString();
        String biomeId = biome.toString();
        for (int i = 0; i < entries.size(); i++) {
            String line = entries.get(i).trim();
            int separator = line.indexOf('=');
            if (separator <= 0 || !line.substring(0, separator).trim().equals(dimensionId)) {
                continue;
            }
            String rest = line.substring(separator + 1).trim();
            int semicolon = rest.indexOf(';');
            String biomePart = semicolon >= 0 ? rest.substring(0, semicolon).trim() : rest;
            String parameters = semicolon >= 0 ? rest.substring(semicolon) : "";
            if (biomePart.isEmpty() || biomePart.equals("*")) {
                source.sendSuccess(() -> Component.translatable(
                        "commands.starwardhearth.meteor.rule.added_all", dimensionId), false);
                return 0;
            }
            List<String> biomes = new ArrayList<>();
            for (String part : biomePart.split(",")) {
                String id = part.trim();
                if (!id.isEmpty()) {
                    biomes.add(id);
                }
            }
            if (biomes.contains(biomeId)) {
                source.sendSuccess(() -> Component.translatable(
                        "commands.starwardhearth.meteor.rule.added_exists", dimensionId, biomeId), false);
                return 0;
            }
            biomes.add(biomeId);
            entries.set(i, dimensionId + "=" + String.join(",", biomes) + parameters);
            applyRules(entries);
            source.sendSuccess(() -> Component.translatable(
                    "commands.starwardhearth.meteor.rule.added", dimensionId, biomeId), true);
            return 1;
        }
        // 该维度还没有任何条目：新建一行
        entries.add(dimensionId + "=" + biomeId);
        applyRules(entries);
        source.sendSuccess(() -> Component.translatable(
                "commands.starwardhearth.meteor.rule.added", dimensionId, biomeId), true);
        return 1;
    }

    /**
     * 从某个维度移除一个群系；移除后群系列表为空时整行删除（该维度不再出流星）。
     *
     * @param source    命令来源
     * @param dimension 维度 ID
     * @param biome     群系 ID
     * @return 实际修改的行数（0 表示没有变化）
     */
    private static int removeRule(CommandSourceStack source, ResourceLocation dimension, ResourceLocation biome) {
        List<String> entries = new ArrayList<>(Config.meteorVenueEntryList());
        String dimensionId = dimension.toString();
        String biomeId = biome.toString();
        for (int i = 0; i < entries.size(); i++) {
            String line = entries.get(i).trim();
            int separator = line.indexOf('=');
            if (separator <= 0 || !line.substring(0, separator).trim().equals(dimensionId)) {
                continue;
            }
            String rest = line.substring(separator + 1).trim();
            int semicolon = rest.indexOf(';');
            String biomePart = semicolon >= 0 ? rest.substring(0, semicolon).trim() : rest;
            String parameters = semicolon >= 0 ? rest.substring(semicolon) : "";
            if (biomePart.isEmpty() || biomePart.equals("*")) {
                // 全群系行没有“单个群系”可删，提示改用 clear
                source.sendSuccess(() -> Component.translatable(
                        "commands.starwardhearth.meteor.rule.remove_whole_dimension", dimensionId), false);
                return 0;
            }
            List<String> biomes = new ArrayList<>();
            for (String part : biomePart.split(",")) {
                String id = part.trim();
                if (!id.isEmpty()) {
                    biomes.add(id);
                }
            }
            if (!biomes.remove(biomeId)) {
                source.sendSuccess(() -> Component.translatable(
                        "commands.starwardhearth.meteor.rule.remove_missing", dimensionId), false);
                return 0;
            }
            if (biomes.isEmpty()) {
                entries.remove(i);
            } else {
                entries.set(i, dimensionId + "=" + String.join(",", biomes) + parameters);
            }
            applyRules(entries);
            source.sendSuccess(() -> Component.translatable(
                    "commands.starwardhearth.meteor.rule.removed", dimensionId, biomeId), true);
            return 1;
        }
        source.sendSuccess(() -> Component.translatable(
                "commands.starwardhearth.meteor.rule.remove_missing", dimensionId), false);
        return 0;
    }

    /**
     * 清空某个维度的全部地点条目（该维度之后不再出现流星）。
     *
     * @param source    命令来源
     * @param dimension 维度 ID
     * @return 被删除的行数
     */
    private static int clearRules(CommandSourceStack source, ResourceLocation dimension) {
        List<String> entries = new ArrayList<>(Config.meteorVenueEntryList());
        String dimensionId = dimension.toString();
        int before = entries.size();
        entries.removeIf(entry -> {
            int separator = entry.indexOf('=');
            return separator > 0 && entry.substring(0, separator).trim().equals(dimensionId);
        });
        if (entries.size() == before) {
            source.sendSuccess(() -> Component.translatable(
                    "commands.starwardhearth.meteor.rule.cleared_none", dimensionId), false);
            return 0;
        }
        int removed = before - entries.size();
        applyRules(entries);
        source.sendSuccess(() -> Component.translatable(
                "commands.starwardhearth.meteor.rule.cleared", dimensionId, removed), true);
        return removed;
    }

    /**
     * 把编辑后的条目写回配置并立即落盘（命令没有“关闭界面时统一保存”的时机）。
     *
     * @param entries 完整条目列表
     */
    private static void applyRules(List<String> entries) {
        Config.setMeteorVenues(entries);
        Config.saveToDisk();
    }
}
