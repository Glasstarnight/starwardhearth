package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlock;
import com.glasstarnight.starwardhearth.client.config.DimensionColors;
import com.glasstarnight.starwardhearth.item.ModItems;
import com.glasstarnight.starwardhearth.star.StarKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 客户端观星模式状态机。
 *
 * <p>观星模式是纯客户端视觉状态，服务端不保存：</p>
 * <ol>
 *     <li>站在已激活的星核上右键星核 → {@link #enter(BlockPos)} 进入（旧入口，保留）；</li>
 *     <li>站在已激活的星核上**抬头右键** → 同样 {@link #enter(BlockPos)} 进入
 *         （新入口：抬头右键的判定在 {@code StargazingInputHandler}，条件在
 *         {@code stargazing/StargazeEntryRules}，与服务端进度校验共用；星影球渲染已关闭，
 *         入口不再依赖它）；</li>
 *     <li>每个客户端 tick 检查玩家是否仍站在那台星核上 → 离开、换维度、星核失效时自动退出；</li>
 *     <li>渲染由 {@link StarRenderer} 读取本状态，只有处于观星模式时才绘制星星。</li>
 * </ol>
 *
 * <p><b>退出方式（两条）</b>：按下蹲键立即退出（每 tick 读 {@code options.keyShift} 的物理状态，
 * 不必等玩家真的蹲下去）；离开星核 / 星核失效 / 死亡 / 换维度也照旧自动退出。</p>
 *
 * <p><b>退出按原因分流</b>：蹲键 / 离开星核 / 星核失效 = 完整“西落”（{@link #exit()}）；
 * 传送 / 死亡 / 换维度 = 快速淡出（{@link #exitQuietly()}）——视角本来就会跳，西落反而穿帮。</p>
 *
 * <p><b>星维度模式</b>：默认单星维度——把所有可见维度的星星放进同一片星空，右键不切换
 * （不提示）；服务端关闭跨维度传送时只显示当前维度的星星。多星维度下才按维度分开：
 * 每按一次右键（读物理右键的“按下瞬间”，按住不会连续切换）就在
 * {@link ClientStarCache#dimensions()} 给出的维度里前进一格，且只取**此刻真的有星星会画出来**
 * 的那些——宁可少一个候选，也**绝不切到没有星星的维度**（自己所在的世界里若只有脚下这台
 * 星引，它同样不算“有星星”）。星空只改变“画哪些星”，观测原点仍是脚下这台星引。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StargazingClient {

    /**
     * 唯一观星会话：观星模式与长按选星共用同一份状态，退出 / 切换世界只清这一个对象。
     *
     * <p>以前这些字段散在本类与 {@link StarPickClient} 里，每加一个状态都要在每处清理点补一遍；
     * 现在由本类持有会话，{@link StarPickClient} 通过包内访问器读写同一份。</p>
     */
    private static final StargazingSession SESSION = new StargazingSession();

    /** 工具类，禁止实例化。 */
    private StargazingClient() {
    }

    /**
     * 包内管理器共用的观星会话。
     *
     * @return 唯一的观星会话对象
     */
    static StargazingSession session() {
        return SESSION;
    }

    /**
     * 进入观星模式（客户端右键星核时调用）。
     *
     * <p>同一台星核上重复右键（观星中右键星核会顺带走到这里）只刷新坐标，不重置星空、
     * 不重复提示——星维度由 {@link #cycleSky()} 单独负责。</p>
     *
     * @param pos 玩家脚下那台已激活星核的坐标
     */
    // Level 在 1.20.1 中实现了 AutoCloseable（给服务端释放渲染 / 线程等资源用），
    // 客户端只是读它的维度与方块状态、绝不会也绝不应该 close 它，故抑制“资源未关闭”检查
    @SuppressWarnings("resource")
    public static void enter(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return;
        }
        ResourceLocation playerDimension = player.level().dimension().location();
        // 重复右键不重复提示（换维度后同坐标的星核不是同一台，必须连维度一起比）
        boolean alreadyActive = pos.equals(SESSION.corePos) && playerDimension.equals(SESSION.dimension);
        SESSION.corePos = pos.immutable();
        SESSION.dimension = playerDimension;
        if (alreadyActive) {
            return;
        }
        // 每次（重新）进入都从自己所在的世界看起
        SESSION.skyDimension = playerDimension;
        // 通知过渡动画：构建天穹布局并播放“东升”入场（观星期间保持完全静止）
        StarFieldAnimation.onEnter(SESSION.corePos, SESSION.skyDimension, playerDimension);
        // 记录此刻的右键状态：进入用的那一次右键不该被下一 tick 当成“切换星维度”
        SESSION.rightButtonDown = minecraft.screen == null && isRightMouseDown(minecraft);
        // 进入用的那一次右键也不该触发放大：松开前保持抑制
        SESSION.zoomSuppressed = SESSION.rightButtonDown;

        // 进入音效：原版“叮”——经验球拾取音（entity.experience_orb.pickup），一记短促清亮的提示音
        // 注意必须走 SoundManager：客户端调 Entity#playSound 时内部传的是 null 玩家，
        // 而 ClientLevel#playSound 只处理“本地玩家”，结果会是静音；forUI 不随距离衰减，只有本人听得到
        minecraft.getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F, 1.0F));

        // 统计天空里实际会显示的星数（单星维度下合并所有可见维度；排除脚下这台星引），
        // 让玩家马上知道自己有没有别的星引
        int visibleStars = visibleStarCountForEnter(playerDimension, SESSION.corePos);
        Component message;
        if (Config.starfieldSingleSky) {
            message = visibleStars == 0
                    ? Component.translatable("message.starwardhearth.stargazing.enter_empty_single")
                    : Component.translatable("message.starwardhearth.stargazing.enter_stars_single",
                    visibleStars);
        } else {
            message = visibleStars == 0
                    ? Component.translatable("message.starwardhearth.stargazing.enter_empty")
                    : Component.translatable("message.starwardhearth.stargazing.enter_stars", visibleStars);
        }
        player.displayClientMessage(message, true);
    }

    /**
     * 退出观星模式并显示提示（蹲键、走离星核、星核失效时调用）。
     *
     * <p>这种退出会播放完整的“西落”动画：星星向西沉到地平线以下再淡出。</p>
     */
    public static void exit() {
        if (SESSION.corePos == null) {
            return;
        }
        stop(true);
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.stargazing.exit"), true);
        }
    }

    /**
     * 静默退出观星模式：只清状态，不显示任何提示。
     *
     * <p>用于“长按选星成功、已把传送请求发给服务端”的情况——此时玩家马上要
     * 被传走，再弹一句“已退出观星模式”只会干扰视线。这种退出只做快速淡出，
     * 不做西落：视角会跟着传送跳走，西落动画反而会穿帮。</p>
     */
    public static void exitQuietly() {
        if (SESSION.corePos == null) {
            return;
        }
        stop(false);
    }

    /**
     * 清空观星状态并启动退出动画。
     *
     * @param fullSweep {@code true} = 完整西落（蹲键 / 离开星核 / 星核失效）；
     *                  {@code false} = 快速淡出（传送 / 死亡 / 换维度）
     */
    private static void stop(boolean fullSweep) {
        // 先通知动画再清状态：动画层需要保留布局继续画完收尾
        StarFieldAnimation.beginExit(!fullSweep);
        SESSION.clearViewing();
        // 顺带清空选星状态，避免残留的长按进度影响下一次进入观星
        StarPickClient.reset();
    }

    /**
     * 静默清除状态（例如玩家退出世界），不显示任何提示。
     *
     * <p>同时清空星空缓存：换存档 / 重连后服务端会重新下发整份快照，
     * 但在此之前若沿用上一份数据，可能对着旧坐标画星空。</p>
     */
    private static void clear() {
        SESSION.clearViewing();
        StarPickClient.reset();
        // 世界已经卸载，过渡动画也没有继续绘制的意义，直接清空所有图层
        StarFieldAnimation.reset();
        ClientStarCache.clear();
        // 风味定义同理：换服 / 换存档后那张表完全不同，留着会让悬停框显示上个服的效果名
        ClientFlavorDefinitions.clear();
        // 引路星同理：世界已经卸载，留着只会在下一局星空里画一颗不存在的星
        ClientGuidingStar.clear();
        // 维度清单也要清：换服务器后那张表完全不同，留着会让配置界面列出上个服的世界
        ClientDimensionCache.clear();
    }

    /**
     * 退出世界 / 断开连接时清空占星仪的“最近一次结果”缓存。
     *
     * <p>换存档或重连后不能把上个世界的结果显示在新世界里；观星状态本身由
     * {@link #onClientTick} 在玩家为空时静默清空，这里只补占星仪界面这份静态缓存。</p>
     *
     * @param event 断连事件
     */
    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        AstrolabeScreen.clearLastResult();
        // 引路星也是“这个角色在这个服务器上的数据”，换服 / 换存档后必须清掉
        ClientGuidingStar.clear();
    }

    /**
     * 当前是否处于观星模式。
     *
     * @return 处于观星模式返回 {@code true}
     */
    public static boolean isActive() {
        return SESSION.corePos != null && Minecraft.getInstance().player != null;
    }

    /**
     * 单星维度观星时是否正按住右键放大（缩小 FOV）。
     *
     * <p>有界面打开或主手拿着星引手记时，右键属于界面 / 手记，不触发放大；
     * 多星维度下右键是切换星维度，也不触发放大。</p>
     *
     * @return 处于单星维度观星、界面关闭、未手持手记且按住右键时返回 {@code true}
     */
    public static boolean isZoomHeld() {
        if (!Config.starfieldSingleSky || !isActive() || SESSION.zoomSuppressed) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen != null) {
            return false;
        }
        LocalPlayer player = minecraft.player;
        if (player == null || player.getMainHandItem().is(ModItems.GUIDE_BOOK.get())) {
            return false;
        }
        return isRightMouseDown(minecraft);
    }

    /**
     * 获取当前正在站的星核坐标（渲染时用来排除它自己的星星）。
     *
     * @return 星核坐标；不在观星模式时为 {@code null}
     */
    public static BlockPos corePos() {
        return SESSION.corePos;
    }

    /**
     * 当前天穹显示的是哪个维度的星星。
     *
     * <p>渲染器按它去取星星列表与配色，因此“切星维度”只需要改这一个值：
     * 选星、长按、传送链路都按 {@code StarKey}（维度 + 坐标）走，不需要任何额外处理。</p>
     *
     * @return 星空所属维度；不在观星模式时为 {@code null}
     */
    @Nullable
    public static ResourceLocation displayDimension() {
        return SESSION.skyDimension;
    }

    /**
     * 统计某个维度里“真正会显示在天穹上”的星星数量。
     *
     * <p>脚下那台星引只在**玩家自己所在的世界**里被排除：别的世界不存在“脚下这台”，
     * 同坐标的星引是另一颗完全独立的星星。</p>
     *
     * @param shownDimension  要统计的维度
     * @param playerDimension 玩家此刻所在的维度（可为 {@code null}）
     * @param ownCore         脚下这台星核的坐标（可为 {@code null}）
     * @return 会画出来的星星数量
     */
    public static int visibleStarCount(ResourceLocation shownDimension,
                                       @Nullable ResourceLocation playerDimension,
                                       @Nullable BlockPos ownCore) {
        int count = 0;
        for (StarKey star : ClientStarCache.keysIn(shownDimension)) {
            if (ownCore != null && shownDimension.equals(playerDimension) && star.pos().equals(ownCore)) {
                continue;
            }
            count++;
        }
        // 引路星不在星引缓存里，但它确实会画在天穹上——统计“这个维度还有没有星星”时必须算它，
        // 否则“只有引路星、没有星核”的维度会被切换逻辑当成空天空，玩家永远切不过去
        StarKey guiding = ClientGuidingStar.key();
        if (guiding != null && guiding.dimension().equals(shownDimension)
                && !(ownCore != null && shownDimension.equals(playerDimension)
                && guiding.pos().equals(ownCore))) {
            count++;
        }
        return count;
    }

    /**
     * 进入观星提示里显示的星数：单星维度且跨维度传送可用时合并所有可见维度；
     * 否则只算玩家所在维度（单星维度 + 禁止跨维度 = 只显示本维度；多星维度从本维度看起）。
     *
     * @param playerDimension 玩家所在维度
     * @param ownCore         脚下星核坐标（可为空）
     * @return 会画在天穹上的星星数量
     */
    private static int visibleStarCountForEnter(ResourceLocation playerDimension,
                                                @Nullable BlockPos ownCore) {
        if (!(Config.starfieldSingleSky && ClientGuideRules.crossDimensionEnabled())) {
            return visibleStarCount(playerDimension, playerDimension, ownCore);
        }
        int count = 0;
        for (StarKey star : ClientStarCache.allKeys()) {
            if (ownCore != null && star.dimension().equals(playerDimension) && star.pos().equals(ownCore)) {
                continue;
            }
            count++;
        }
        // 引路星不在星引缓存里，但它确实会画在天穹上——统计时必须算它
        StarKey guiding = ClientGuidingStar.key();
        if (guiding != null && !(ownCore != null && guiding.dimension().equals(playerDimension)
                && guiding.pos().equals(ownCore))) {
            count++;
        }
        return count;
    }

    /**
     * 把天穹切到下一个“有星星”的维度（观星模式中右键触发）。
     *
     * <p>候选列表只含**此刻真的能看到星星**的维度（有星引、且不是脚下这台被排除的星），
     * 按固定顺序循环；{@code reverse} 为 {@code true} 时取上一个（按住星名修饰键时的右键）。
     * 一个候选都没有时只提示、不切换。</p>
     *
     * @param reverse 是否反向切换（上一个而不是下一个）
     */
    public static void cycleSky(boolean reverse) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || SESSION.corePos == null) {
            return;
        }
        // 单星维度：所有可见维度的星星已经在同一片星空里，没有维度可切（右键也不提示）
        if (Config.starfieldSingleSky) {
            return;
        }
        ResourceLocation playerDimension = player.level().dimension().location();
        List<ResourceLocation> candidates = skiableDimensions(playerDimension);
        if (candidates.isEmpty()) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.stargazing.no_other_dimension"), true);
            return;
        }
        ResourceLocation current = SESSION.skyDimension == null ? playerDimension : SESSION.skyDimension;
        int index = candidates.indexOf(current);
        if (index < 0) {
            // 当前星空所在世界已经没有可看的星星（或本来就不在候选里）：直接落到第一个候选
            switchSky(player, candidates.get(0), playerDimension);
            return;
        }
        if (candidates.size() <= 1) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.stargazing.no_other_dimension"), true);
            return;
        }
        int next = reverse
                ? (index - 1 + candidates.size()) % candidates.size()
                : (index + 1) % candidates.size();
        switchSky(player, candidates.get(next), playerDimension);
    }

    /**
     * 收集可以切换过去的维度：**此刻真的有星星会画在天穹上**的那些。
     *
     * <p>只按“缓存里有没有坐标”筛是不够的——自己所在的世界里可能只有脚下这一台星引，
     * 按渲染规则它会被排除，切过去同样是一片空白。因此这里逐维度用
     * {@link #visibleStarCount} 判一次，宁可少一个候选，也不让玩家切进空天空。</p>
     *
     * <p>排序规则与配置界面的维度列表共用 {@link DimensionColors#dimensionOrder()}：
     * “主世界 → 下界 → 末地 → 其它维度按 ID 字典序”。两边一致，玩家在界面里看到的顺序
     * 和自己按右键切出来的顺序就是同一个。</p>
     *
     * @param playerDimension 玩家此刻所在的维度（用于判定“脚下这台”要不要排除）
     * @return 可切换的维度列表（可能为空）
     */
    private static List<ResourceLocation> skiableDimensions(ResourceLocation playerDimension) {
        // 候选维度 = 有星核的维度 + 引路星所在维度：引路星不是星核，可能落在一个
        // 连一台星引都没有的世界里，只遍历星空缓存会永远切不过去
        Set<ResourceLocation> dimensions = new LinkedHashSet<>(ClientStarCache.dimensions());
        StarKey guiding = ClientGuidingStar.key();
        if (guiding != null) {
            dimensions.add(guiding.dimension());
        }
        List<ResourceLocation> candidates = new ArrayList<>();
        for (ResourceLocation dimension : dimensions) {
            if (visibleStarCount(dimension, playerDimension, SESSION.corePos) > 0) {
                candidates.add(dimension);
            }
        }
        candidates.sort(DimensionColors.dimensionOrder());
        return candidates;
    }

    /**
     * 实际执行一次星维度切换：换维度、清长按进度、播提示音、显示提示。
     *
     * @param player          客户端玩家
     * @param target          目标维度
     * @param playerDimension 玩家此刻所在的维度（用于统计“脚下那台”是否要排除）
     */
    private static void switchSky(LocalPlayer player, ResourceLocation target, ResourceLocation playerDimension) {
        SESSION.skyDimension = target;
        // 换了星空就把长按进度清掉：旧目标可能属于上一个世界，留着会误传
        StarPickClient.reset();
        // 通知过渡动画：旧星空向西落出、新星空从东方升入
        if (SESSION.corePos != null) {
            StarFieldAnimation.onSwitchSky(SESSION.corePos, target, playerDimension);
        }
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.75F, 1.0F));
        int visibleStars = visibleStarCount(target, playerDimension, SESSION.corePos);
        player.displayClientMessage(Component.translatable("message.starwardhearth.stargazing.switched",
                dimensionName(target), visibleStars), true);
    }

    /**
     * 取维度的显示名。
     *
     * <p>统一走 {@link DimensionColors#displayName}：优先原版约定翻译键
     * {@code dimension.<命名空间>.<路径>}（lang JSON 里的键值对，别的模组提供同名键就会自动翻译），
     * 缺少翻译时退回美化后的维度 ID，而不是一串裸 ID。</p>
     *
     * @param dimension 维度 ID
     * @return 显示名组件
     */
    private static Component dimensionName(ResourceLocation dimension) {
        return DimensionColors.displayName(dimension);
    }

    /**
     * 读取物理右键状态。
     *
     * @param minecraft 客户端实例
     * @return 右键按住返回 {@code true}
     */
    private static boolean isRightMouseDown(Minecraft minecraft) {
        long window = minecraft.getWindow().getWindow();
        return GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
    }

    /**
     * 客户端 tick 检查：玩家是否还满足观星条件、是否该切星维度。
     *
     * <p>判定与进入时保持一致（站在这台星核上、星核仍有激活状态、维度未变），
     * 任何一条不满足就退出观星模式。</p>
     *
     * @param event 客户端 tick 事件
     */
    @SubscribeEvent
    // 同上：本方法只是读取 Level 的维度与方块状态来判断“还站不站在星核上”，不存在需要关闭的资源
    @SuppressWarnings("resource")
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        // 每个 tick 只在结束阶段检查一次，避免开始/结束阶段重复执行
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (SESSION.corePos == null) {
            SESSION.rightButtonDown = false;
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            // 世界已卸载，静默清空状态
            clear();
            return;
        }

        // 蹲键即退出：读物理按键状态，按下当 tick 就生效（不必等玩家真的蹲下去）
        if (minecraft.options != null && minecraft.options.keyShift.isDown()) {
            exit();
            return;
        }

        // 死亡 / 换维度：视角会跟着跳走，退场只做快速淡出（且不提示）
        if (player.isDeadOrDying()
                || !player.level().dimension().location().equals(SESSION.dimension)) {
            exitQuietly();
            return;
        }

        // 走离星核顶面：玩家还在原地，播完整“西落”并提示为什么星空消失了
        if (!StarCoreBlock.isStandingOn(player, SESSION.corePos)) {
            exit();
            return;
        }

        // 星核被破坏或结构被解除后，观星模式随之结束（玩家还在原地，同样播完整西落）
        BlockState state = player.level().getBlockState(SESSION.corePos);
        if (!state.is(ModBlocks.STAR_CORE.get()) || !state.getValue(StarCoreBlock.ACTIVATED)) {
            exit();
            return;
        }

        // 正在看的那个世界已经没有星星了（星核被拆）：退回自己的世界，避免对着一片空白
        if (!Config.starfieldSingleSky && SESSION.skyDimension != null
                && !SESSION.skyDimension.equals(SESSION.dimension)
                && visibleStarCount(SESSION.skyDimension, SESSION.dimension, SESSION.corePos) == 0) {
            SESSION.skyDimension = SESSION.dimension;
            StarPickClient.reset();
            // 同样走一次切换动画：旧星空落出、自己世界的星空升入
            StarFieldAnimation.onSwitchSky(SESSION.corePos, SESSION.dimension, SESSION.dimension);
            player.displayClientMessage(Component.literal(
                    "那个世界的星星已经熄灭，已切回" + dimensionName(SESSION.dimension).getString()), true);
        }

        // 右键切换星维度：只认“按下瞬间”，按住不放不会连续切换；有界面打开时右键属于界面。
        // 主手拿着星引手记时不切星维度：那一记右键要拿去打开手记（观星途中翻书是允许的，
        // 见 GuideBookDesign 的待定项结论），两件事不能同时发生
        boolean holdingBook = player.getMainHandItem().is(ModItems.GUIDE_BOOK.get());
        boolean physicalRightDown = isRightMouseDown(minecraft);
        if (!physicalRightDown) {
            // 进入观星的那次右键松开后，才允许按住右键放大
            SESSION.zoomSuppressed = false;
        }
        boolean rightDown = minecraft.screen == null && !holdingBook && physicalRightDown;
        if (rightDown && !SESSION.rightButtonDown) {
            // 按住星名修饰键（默认 Ctrl）时右键反向切换；与星名一起展开共用同一可配置键
            cycleSky(ModKeyMappings.STAR_NAMES.isDown());
        }
        SESSION.rightButtonDown = rightDown;
    }
}
