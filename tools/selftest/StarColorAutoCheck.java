import com.glasstarnight.starwardhearth.config.StarColorAuto;
import net.minecraft.resources.ResourceLocation;

/**
 * 按命名空间自动取色的纯逻辑断言：同模组同色、输入稳定、结果适合夜空显示。
 */
final class StarColorAutoCheck {
    private StarColorAutoCheck() {
    }

    /**
     * 跑一遍自动取色的断言。
     */
    static void run() {
        // 同一命名空间的不同维度必须同色：这是「按模组上色」的核心约定
        int overworld = StarColorAuto.colorFor(new ResourceLocation("minecraft", "overworld"));
        int nether = StarColorAuto.colorFor(new ResourceLocation("minecraft", "the_nether"));
        Check.eq("自动取色：同模组同色", overworld, nether);

        // 纯函数：重复调用必须完全一致（缓存坏了 / 用了随机数都会在这里露馅）
        Check.eq("自动取色：结果稳定", StarColorAuto.colorForNamespace("twilightforest"),
                StarColorAuto.colorForNamespace("twilightforest"));

        // 不同命名空间通常应落成不同颜色（示例取两个差异很大的模组，避免靠运气）
        Check.isTrue("自动取色：不同模组不同色",
                StarColorAuto.colorForNamespace("minecraft") != StarColorAuto.colorForNamespace("twilightforest"));

        // 每个结果都必须是不越界的 0xRRGGBB，且至少有一个通道足够亮（黑底夜空上要看得见）
        String[] namespaces = {"minecraft", "twilightforest", "ad_astra", "create", "thermal",
                "mekanism", "tconstruct", "aether"};
        for (String namespace : namespaces) {
            int rgb = StarColorAuto.colorForNamespace(namespace);
            Check.isTrue("自动取色：颜色在 RGB 范围内 " + namespace, rgb >= 0 && rgb <= 0xFFFFFF);
            int maxChannel = Math.max((rgb >> 16) & 0xFF, Math.max((rgb >> 8) & 0xFF, rgb & 0xFF));
            Check.isTrue("自动取色：夜空亮度足够 " + namespace, maxChannel >= 200);
        }
    }
}
