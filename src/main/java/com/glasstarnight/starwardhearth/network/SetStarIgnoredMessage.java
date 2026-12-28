package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.mojang.logging.LogUtils;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import org.slf4j.Logger;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * 客户端 → 服务端：**个人视图**上的忽略 / 取消 / 移除某颗星。
 *
 * <p>三种动作都只改“这名玩家自己的星空视图”，不动注册表、不动方块、不影响别人：</p>
 * <ul>
 *     <li>{@code IGNORE}：灰显——星还在星空里，但画成暗色、长按不传送；</li>
 *     <li>{@code UNIGNORE}：取消灰显与个人隐藏，恢复正常；</li>
 *     <li>{@code HIDE}：从这名玩家的星空里移除（不再下发）。</li>
 * </ul>
 *
 * <p>服务端不信任 id：先确认这颗星仍在注册表里、且对这名玩家可见，才写表；
 * 写完后靠星空快照指纹的变化触发一次重发（只有本人的指纹会变）。</p>
 */
public class SetStarIgnoredMessage {

    /** 日志记录器：个人视图的写入与拒绝都写成 debug，便于对照“右键为什么没恢复”。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * 个人视图动作。
     */
    public enum Action {

        /** 灰显（忽略）：仍可见，但不可传送。 */
        IGNORE(0),

        /** 取消忽略与个人隐藏，恢复正常。 */
        UNIGNORE(1),

        /** 从星空移除（个人隐藏）。 */
        HIDE(2);

        /** 网络包中的动作编号。 */
        private final int id;

        /**
         * 构造动作。
         *
         * @param id 网络包编号
         */
        Action(int id) {
            this.id = id;
        }

        /**
         * @return 网络包编号
         */
        public int id() {
            return id;
        }

        /**
         * 按编号还原动作（未知编号按“忽略”兜底，不抛异常打断连接）。
         *
         * @param id 网络包编号
         * @return 动作
         */
        public static Action byId(int id) {
            for (Action action : values()) {
                if (action.id == id) {
                    return action;
                }
            }
            return IGNORE;
        }
    }

    /** 目标星核身份。 */
    private final UUID starId;

    /** 要执行的动作。 */
    private final Action action;

    /**
     * 构造请求。
     *
     * @param starId 星核身份
     * @param action 动作
     */
    public SetStarIgnoredMessage(UUID starId, Action action) {
        this.starId = starId;
        this.action = action == null ? Action.IGNORE : action;
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public SetStarIgnoredMessage(FriendlyByteBuf buffer) {
        this(buffer.readUUID(), Action.byId(buffer.readByte()));
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeUUID(starId);
        buffer.writeByte(action.id());
    }

    /**
     * 服务端主线程处理。
     *
     * @param message         请求
     * @param contextSupplier 网络上下文
     */
    public static void handle(SetStarIgnoredMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            apply(player, message.starId, message.action);
        }
        context.setPacketHandled(true);
    }

    /**
     * 校验并写入个人视图状态，然后按指纹重发这位玩家的星空快照。
     *
     * @param player  请求者
     * @param starId  星核身份
     * @param action  动作
     */
    private static void apply(ServerPlayer player, UUID starId, Action action) {
        String playerName = player.getGameProfile().getName();
        StarRegistryData registry = StarRegistryData.get(player.serverLevel());
        StarEntry entry = registry.byId(starId);
        if (entry == null) {
            // 记录已经不存在（可能刚被 prune 或星核被拆）：什么都不用做
            LOGGER.debug("[StarwardHearth] 个人视图：{} 对已不存在的星核 {} 发来 {}，忽略",
                    playerName, starId, action);
            return;
        }
        UUID playerId = player.getGameProfile().getId();
        boolean discovered = registry.hasDiscovered(playerId, entry.id());
        if (!entry.isVisibleTo(playerId.toString(), playerName, discovered)) {
            // 看不见的星不许标记：挡住伪造 id 的个人视图污染
            LOGGER.debug("[StarwardHearth] 个人视图：{} 对星核 {} 的 {} 被拒（对该玩家不可见）",
                    playerName, entry.id(), action);
            return;
        }
        LOGGER.debug("[StarwardHearth] 个人视图：{} 对星核 {} 执行 {}", playerName, entry.id(), action);
        switch (action) {
            case IGNORE -> {
                registry.setIgnored(playerId, entry.id(), true);
                // 提示统一由服务端发：I 键、右键恢复都走同一条，客户端不再自己喊一遍
                player.displayClientMessage(
                        Component.translatable("message.starwardhearth.star.ignored"), true);
            }
            case UNIGNORE -> {
                boolean changed = registry.setIgnored(playerId, entry.id(), false);
                boolean unhidden = registry.setHidden(playerId, entry.id(), false);
                if (changed || unhidden) {
                    player.displayClientMessage(
                            Component.translatable("message.starwardhearth.star.unignored"), true);
                }
            }
            case HIDE -> registry.setHidden(playerId, entry.id(), true);
            default -> {
            }
        }
        // 忽略 / 隐藏位进了可见快照指纹，所以这次调用只会重发本人的快照
        ModNetwork.sync(player.serverLevel());
    }
}
