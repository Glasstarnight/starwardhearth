package com.glasstarnight.starwardhearth.teleport;

/**
 * 传送落点搜索用到的纯高度边界计算。
 *
 * <p>独立成类、不引用任何 Minecraft 方块或注册表：上封闭维度的最高脚部高度是
 * 「写错不会编译报错、只会让触地落点悄悄回到屋顶」的数值边界，放进
 * {@link LandingSite} 会因静态初始化 {@code Blocks} 而无法在纯逻辑自测里直接断言。</p>
 */
public final class LandingBounds {

    /** 工具类，禁止实例化。 */
    private LandingBounds() {
    }

    /**
     * 声明了封闭顶层的维度里，触地搜索允许的最高脚部高度。
     *
     * <p>逻辑封顶取 {@code minBuildHeight + logicalHeight - 1}，脚部还要再低一格给头留空间；
     * 同时夹到可建筑顶端，防止数据包把 {@code logicalHeight} 写得比世界还高。下界
     * （0 / 256 / 128）得到 126。</p>
     *
     * <p>只在 {@code dimensionType().hasCeiling()} 为真时使用：它是触地分支的局部搜索起点，
     * 不是所有维度的可游玩上限，上层结构仍由高空模式覆盖。</p>
     *
     * @param minBuildHeight 维度最低可建筑高度
     * @param maxBuildHeight 维度最高可建筑高度（不含）
     * @param logicalHeight  维度类型声明的逻辑高度
     * @return 脚部可站立的最高 y
     */
    public static int roofedFeetTop(int minBuildHeight, int maxBuildHeight, int logicalHeight) {
        // 逻辑封顶与建筑顶取更低者，再退一格给头部空间（玩家占脚 + 头两格）
        int logicalTop = minBuildHeight + logicalHeight - 1;
        int buildTop = maxBuildHeight - 1;
        return Math.min(buildTop, logicalTop) - 1;
    }
}
