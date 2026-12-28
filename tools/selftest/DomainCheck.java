import com.glasstarnight.starwardhearth.domain.DomainGeometry;

/**
 * 领域几何的纯逻辑断言：倍率乘性、四舍五入、双向夹取。
 *
 * <p>几何公式同时被领域索引 / 悬停框净结果 / 星空快照三处消费，公式分散就会「只有一半生效」，
 * 所以断言集中在 {@code DomainGeometry.resolve} 这一份实现上。</p>
 */
final class DomainCheck {

    private DomainCheck() {
    }

    static void run() {
        domainGeometry();
    }

    private static void domainGeometry() {
        expect("resolve(100,20,1,1)", DomainGeometry.resolve(100, 20, 1.0, 1.0), 100, 20);
        expect("resolve(100,20,1.25,0.8)", DomainGeometry.resolve(100, 20, 1.25, 0.8), 125, 16);
        expect("resolve(1,1,0.5,0.5)", DomainGeometry.resolve(1, 1, 0.5, 0.5), 1, 1);
        expect("resolve(3,3,0.1,0.1)", DomainGeometry.resolve(3, 3, 0.1, 0.1), 1, 1);
        expect("resolve(600,600,1.5,1.5)", DomainGeometry.resolve(600, 600, 1.5, 1.5), 512, 512);
        // 倍率两端（FlavorLimits.MIN/MAX_MULTIPLIER）：下界仍要留出 1 格，上界不能越过 512
        expect("resolve(100,20,0.25,0.25)", DomainGeometry.resolve(100, 20, 0.25, 0.25), 25, 5);
        expect("resolve(100,20,4,4)", DomainGeometry.resolve(100, 20, 4.0, 4.0), 400, 80);
        expect("resolve(600,600,4,4)", DomainGeometry.resolve(600, 600, 4.0, 4.0), 512, 512);
        expect("resolve(0,0,1,1)", DomainGeometry.resolve(0, 0, 1.0, 1.0), 1, 1);

        // 构造器双向夹取：负值与超界都不能漏过去
        expect("new DomainGeometry(-5,600)", new DomainGeometry(-5, 600), 0, 512);
        expect("new DomainGeometry(600,-5)", new DomainGeometry(600, -5), 512, 0);
        Check.isTrue("hasDomain(0,10) == false", !new DomainGeometry(0, 10).hasDomain());
        Check.isTrue("hasDomain(1,0) == true", new DomainGeometry(1, 0).hasDomain());
        Check.eq("NONE.radius", DomainGeometry.NONE.radius(), 0);
        Check.eq("NONE.vertical", DomainGeometry.NONE.verticalHalf(), 0);
    }

    private static void expect(String name, DomainGeometry geometry, int radius, int vertical) {
        Check.eq(name + ".radius", geometry.radius(), radius);
        Check.eq(name + ".vertical", geometry.verticalHalf(), vertical);
    }
}
