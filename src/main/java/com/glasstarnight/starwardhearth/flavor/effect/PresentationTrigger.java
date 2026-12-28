package com.glasstarnight.starwardhearth.flavor.effect;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * 表现类原语的触发时机。
 *
 * <p><b>四个「边界事件」都只播一次</b>，不依赖任何 tick 扫描：</p>
 * <ul>
 *     <li>{@link #ACTIVATE}——星引被点亮的那一刻；</li>
 *     <li>{@link #ATTACH}——把材料丢到星核上、风味附加成功的那一刻；</li>
 *     <li>{@link #ENTER} / {@link #LEAVE}——玩家踏进 / 离开领域的那一刻（由
 *         {@code DomainEdgeService} 在每秒轮询里做边沿检测，零额外扫描）；</li>
 *     <li>{@link #ARRIVE} / {@link #DEPART}——传送到达 / 从这台星核传送走（由
 *         {@code StarTeleportHandler} 在成功分支里调一次）；</li>
 *     <li>{@link #SHATTER}——星核被破坏的那一刻（由 {@code StarCoreBlock#onRemove}
 *         在产出掉落物之前调一次，玩家挖掘 / 爆炸 / 命令替换都走这一条路）。</li>
 * </ul>
 *
 * <p><b>为什么不做“周期性 / 领域内持续”</b>：那需要每 tick 或低频扫描实体，属于最容易
 * 卡服的写法；而“一次性”的表现已经足够让风味“看得见、听得见”。真要加持续特效，
 * 应该走客户端渲染（如星空 / 领域边界），而不是服务端发粒子包。</p>
 */
public enum PresentationTrigger {

    /** 星引激活时播放一次。 */
    ACTIVATE("activate"),

    /** 风味附加成功时播放一次。 */
    ATTACH("attach"),

    /** 玩家进入领域时播放一次。 */
    ENTER("enter"),

    /** 玩家离开领域时播放一次。 */
    LEAVE("leave"),

    /** 传送到这台星核时播放一次。 */
    ARRIVE("arrive"),

    /** 从这台星核传送走时播放一次。 */
    DEPART("depart"),

    /**
     * 星核被破坏时播放一次。
     *
     * <p>与 {@code on_break} 的「粉碎」是两件事：粉碎决定掉什么，这个触发点只管
     * 「拆掉的那一刻有没有一声响 / 一阵粒子」。带这个触发的粒子与音效不需要
     * {@code on_break} 配合。</p>
     */
    SHATTER("shatter");

    /** 数据包里的写法。 */
    private final String id;

    /**
     * @param id 数据包里的写法
     */
    PresentationTrigger(String id) {
        this.id = id;
    }

    /**
     * 数据包里的写法。
     *
     * @return 触发点 ID
     */
    public String id() {
        return id;
    }

    /**
     * 按数据包里的写法查触发点。
     *
     * @param id 触发点写法（大小写不敏感）
     * @return 对应触发点；无法识别时返回 {@code null}（由调用方警告并回退）
     */
    @Nullable
    public static PresentationTrigger byId(@Nullable String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        String key = id.toLowerCase(Locale.ROOT);
        for (PresentationTrigger trigger : values()) {
            if (trigger.id.equals(key)) {
                return trigger;
            }
        }
        return null;
    }
}
