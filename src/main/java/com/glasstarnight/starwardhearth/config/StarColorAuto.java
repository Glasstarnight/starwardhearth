package com.glasstarnight.starwardhearth.config;

import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 没有单独配置颜色的维度：按维度命名空间（模组 ID）自动算一个稳定的星星颜色。
 *
 * <p>这是「不写配置也能有颜色」的兜底规则：同一个模组的所有维度颜色相同，模组以后
 * 新增维度也自动沿用。计算只依赖命名空间字符串本身，不依赖维度清单、不依赖整合包
 * 里还有哪些模组，因此增删模组不会让其它模组的颜色漂移，也不需要任何预置名单——
 * 冷门模组、整合包作者自己写的模组同样适用。</p>
 *
 * <p>颜色由固定哈希映射到色相，再从固定的饱和度 / 明度档位里取一档；色相、饱和度、
 * 明度都在「夜空黑底上看得清」的亮色范围里。常量一旦发布就不要改：改了会让所有
 * 没单独配置的维度在版本之间集体换色。玩家想固定或改掉某个维度的颜色，仍然走
 * {@code starfield.colors.dimensions} 里的显式条目（优先级高于本类）。</p>
 */
public final class StarColorAuto
{
    /** 色相由哈希低 16 位映射，分辨率足够覆盖 0–360°。 */
    private static final int HUE_BITS = 0xFFFF;

    /** 饱和度档位：都落在高饱和区间，但留两档差别，让颜色不只是色相不同。 */
    private static final float[] SATURATIONS = {0.72F, 0.85F};

    /** 明度档位：偏亮，保证星点在黑色夜空里不会被底色吞掉。 */
    private static final float[] LIGHTNESSES = {0.70F, 0.78F, 0.86F};

    /**
     * 按命名空间缓存结果：渲染每帧都会按维度查色，重复哈希没有意义。
     *
     * <p>键只是命名空间字符串，数量等于加载了的模组数，有界；纯函数结果不随配置
     * 或存档变化，因此不需要清理挂点。</p>
     */
    private static final Map<String, Integer> CACHE = new ConcurrentHashMap<>();

    /** 工具类，禁止实例化。 */
    private StarColorAuto()
    {
    }

    /**
     * 取某个维度在「自动按模组取色」下的颜色。
     *
     * @param dimension 维度 ID（只看它的命名空间）
     * @return 0xRRGGBB
     */
    public static int colorFor(ResourceLocation dimension)
    {
        return colorForNamespace(dimension.getNamespace());
    }

    /**
     * 按命名空间取自动色（带缓存）。
     *
     * @param namespace 模组命名空间（如 {@code twilightforest}）
     * @return 0xRRGGBB
     */
    public static int colorForNamespace(String namespace)
    {
        return CACHE.computeIfAbsent(namespace, StarColorAuto::computeColor);
    }

    /**
     * 真正计算自动色：FNV-1a 哈希 → 色相，哈希的其它位 → 饱和度 / 明度档位。
     *
     * <p>用 FNV-1a 而不是 {@link String#hashCode()}，是为了不和语言实现 / 平台细节
     * 耦合，算法本身简单、显式、稳定。档位选 2 档饱和度 × 3 档明度，既避免不同模组
     * 完全撞成同一个颜色，也避免颜色亮暗差异过大。</p>
     *
     * @param namespace 命名空间
     * @return 0xRRGGBB
     */
    private static int computeColor(String namespace)
    {
        int hash = fnv1a(namespace);
        float hue = ((hash & HUE_BITS) / (float) (HUE_BITS + 1)) * 360.0F;
        float saturation = SATURATIONS[(hash >>> 16) % SATURATIONS.length];
        float lightness = LIGHTNESSES[(hash >>> 20) % LIGHTNESSES.length];
        return hslToRgb(hue, saturation, lightness);
    }

    /**
     * FNV-1a 32 位哈希（按字符逐个混合，结果只取决于字符串内容）。
     *
     * @param text 输入字符串
     * @return 32 位哈希（允许为负）
     */
    private static int fnv1a(String text)
    {
        int hash = 0x811C9DC5;
        for (int index = 0; index < text.length(); index++)
        {
            hash ^= text.charAt(index);
            hash *= 0x01000193;
        }
        return hash;
    }

    /**
     * HSL 转 0xRRGGBB（Minecraft 的顶点色是线性取 0–255，这里直接用标准 HSL 公式）。
     *
     * @param hue        色相（度，0–360）
     * @param saturation 饱和度（0–1）
     * @param lightness  明度（0–1）
     * @return 0xRRGGBB
     */
    private static int hslToRgb(float hue, float saturation, float lightness)
    {
        float chroma = (1.0F - Math.abs(2.0F * lightness - 1.0F)) * saturation;
        float hPrime = hue / 60.0F;
        float second = chroma * (1.0F - Math.abs(hPrime % 2.0F - 1.0F));
        float red;
        float green;
        float blue;
        if (hPrime < 1.0F)
        {
            red = chroma;
            green = second;
            blue = 0.0F;
        }
        else if (hPrime < 2.0F)
        {
            red = second;
            green = chroma;
            blue = 0.0F;
        }
        else if (hPrime < 3.0F)
        {
            red = 0.0F;
            green = chroma;
            blue = second;
        }
        else if (hPrime < 4.0F)
        {
            red = 0.0F;
            green = second;
            blue = chroma;
        }
        else if (hPrime < 5.0F)
        {
            red = second;
            green = 0.0F;
            blue = chroma;
        }
        else
        {
            red = chroma;
            green = 0.0F;
            blue = second;
        }
        float match = lightness - chroma / 2.0F;
        return (channel(red + match) << 16) | (channel(green + match) << 8) | channel(blue + match);
    }

    /**
     * 把一个 0–1 颜色通道转成 0–255 并夹取，避免浮点误差算出 256 或负数。
     *
     * @param value 通道值（0–1）
     * @return 0–255
     */
    private static int channel(float value)
    {
        int scaled = Math.round(value * 255.0F);
        return Math.max(0, Math.min(255, scaled));
    }
}
