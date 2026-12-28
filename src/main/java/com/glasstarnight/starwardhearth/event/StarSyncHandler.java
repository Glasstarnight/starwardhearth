package com.glasstarnight.starwardhearth.event;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.flavor.FlavorRegistry;
import com.glasstarnight.starwardhearth.multiblock.StructurePreviewService;
import com.glasstarnight.starwardhearth.network.FlavorDefinitionsMessage;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * 星空数据同步入口：在玩家“刚进入一个世界”时下发星空快照 + 维度清单 + 引路星，
 * 并在玩家退出 / 服务器停止时清理广播指纹与预览操作说明的一次性标记。
 *
 * <p>星星增删改时由 {@link ModNetwork#sync} 主动广播（只发给内容真的变了的玩家）；
 * 这里补齐登录、换维度、重生这三个“客户端缓存为空或已过期”的时机——
 * 这些时机必须整份下发，不能靠指纹跳过。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID)
public final class StarSyncHandler {

    /** 日志记录器：这里的刷新属于事件级排查信息，按日志约定用 debug。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * 上一次为“风味定义变更”刷新过净结果的定义版本；{@code -1} = 本次世界会话还没刷过。
     *
     * <p>用来把“登录也触发的 {@code OnDatapackSyncEvent}”与“真的重载了数据包”区分开：
     * 只有版本号变了才做全量刷新，否则每次玩家登录都会遍历一遍所有星核。</p>
     */
    private static int lastSummaryRevision = -1;

    /** 工具类，禁止实例化。 */
    private StarSyncHandler() {
    }

    /**
     * 玩家登录完成后下发一次星空数据。
     *
     * <p>建造预览的操作说明不在这里播——它改在玩家**第一次打开预览**时播一次
     * （每个世界会话一次，见 {@code StructurePreviewService}）；登录事件只负责同步数据。</p>
     *
     * @param event 玩家登录事件
     */
    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ModNetwork.sendTo(player);
        }
    }

    /**
     * 玩家切换维度后下发新维度的星空数据。
     *
     * @param event 玩家换维度事件
     */
    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ModNetwork.sendTo(player);
        }
    }

    /**
     * 玩家重生后下发一次星空数据（重生可能发生在另一个位置甚至维度）。
     *
     * @param event 玩家重生事件
     */
    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ModNetwork.sendTo(player);
        }
    }

    /**
     * 数据包重载完成后，把新的风味定义补发给在线玩家，**并刷新已加载星核的净结果**。
     *
     * <p>{@code /reload} 会重建 {@code FlavorRegistry}，但已经登录的客户端还拿着旧的一份；
     * 这个事件在重载完成后触发（玩家登录时也会触发一次），正好用来补发。
     * 同时，净结果是用旧定义算好的派生数据——不发新定义却不重算，悬停框会给出
     * “规则已重载”的提示却永远刷新不出来，所以这里按定义版本做一次全量重算
     * （已加载的立刻推、未加载的等下次同步时由方块实体自己补算，见
     * {@link StarCoreBlockEntity#getUpdateTag()}）。</p>
     *
     * @param event 数据包同步事件
     */
    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        FlavorDefinitionsMessage message = FlavorDefinitionsMessage.fromServer();
        if (event.getPlayer() != null) {
            ModNetwork.sendToPlayer(event.getPlayer(), message);
        } else {
            for (ServerPlayer player : event.getPlayerList().getPlayers()) {
                ModNetwork.sendToPlayer(player, message);
            }
        }
        refreshCoreSummaries(event.getPlayerList().getServer());
    }

    /**
     * 风味定义版本变了就重算所有**已加载**星核的净结果，并推给跟踪它们的玩家。
     *
     * <p>未加载的星核直接跳过：它们读档时净结果本来就是空的，第一次同步会走
     * {@link StarCoreBlockEntity#getUpdateTag()} 的版本自检现算。这样一次 {@code /reload}
     * 的开销只与“此刻加载着的星核数”有关，而不是全世界所有星核。</p>
     *
     * @param server 服务端
     */
    private static void refreshCoreSummaries(MinecraftServer server) {
        int revision = FlavorRegistry.revision();
        if (revision == lastSummaryRevision) {
            return;
        }
        lastSummaryRevision = revision;
        StarRegistryData data = StarRegistryData.get(server);
        int refreshed = 0;
        for (ResourceLocation dimension : data.dimensions()) {
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
            if (level == null) {
                continue;
            }
            for (StarEntry entry : data.starsIn(dimension)) {
                if (level.getBlockEntity(entry.pos()) instanceof StarCoreBlockEntity core) {
                    core.refreshDisplay();
                    refreshed++;
                }
            }
        }
        LOGGER.debug("[StarwardHearth] 风味定义版本变为 {}，已刷新 {} 台加载中的星核净结果",
                revision, refreshed);
    }

    /**
     * 玩家退出时丢掉其快照指纹与「预览操作说明已播」标记。
     *
     * <p>重新登录时 {@link ModNetwork#sendTo} 会无条件整份下发并写回新指纹，
     * 因此这里只清理、不需要补发任何东西；标记清掉后，下次进入世界第一次打开预览时会重新提示。</p>
     *
     * @param event 玩家登出事件
     */
    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ModNetwork.forgetPlayer(player.getGameProfile().getId());
            StructurePreviewService.forgetPlayer(player.getGameProfile().getId());
        }
    }

    /**
     * 服务器停止时清空快照指纹与预览的全部静态状态（会话 / 节流 / 提示标记）。
     *
     * <p>单人游戏“退回标题 → 再进另一个世界”时，静态指纹若不清理，新世界的第一次广播
     * 可能被误判为“内容没变”而跳过，导致客户端拿到上一份世界的星空；预览的会话与节流
     * 同理，不清理会把旧世界坐标与 tick 带进新世界。净结果版本标记同样要复位——
     * 新世界的星核必须重新刷一遍，不能沿用上一个世界的“已刷新”状态。</p>
     *
     * @param event 服务器停止事件
     */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ModNetwork.clearFingerprints();
        StructurePreviewService.reset();
        lastSummaryRevision = -1;
    }
}
