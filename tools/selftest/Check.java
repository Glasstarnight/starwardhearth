/** 极简断言器：只依赖 JDK，不引入 JUnit。 */
final class Check {
    private static int passes;
    private static int fails;

    private Check() {
    }

    static void eq(String name, long actual, long expected) {
        if (actual == expected) {
            passes++;
            System.out.println("ok   " + name + " = " + actual);
        } else {
            fails++;
            System.out.println("FAIL " + name + " -> " + actual + " (expected " + expected + ")");
        }
    }

    static void eq(String name, double actual, double expected) {
        if (Double.compare(actual, expected) == 0) {
            passes++;
            System.out.println("ok   " + name + " = " + actual);
        } else {
            fails++;
            System.out.println("FAIL " + name + " -> " + actual + " (expected " + expected + ")");
        }
    }

    /**
     * 引用类型断言：Set / List / record / 可空包装值用这个比较。
     *
     * <p>为什么要单独一个重载：这些返回值没有数值表示，拿 equals 比较才能表达
     * 「集合去重后是这几项」「record 合并结果与另一份完全相同」这类语义——
     * 用 toString 比字符串会把「元素顺序」也算进去，而 Set 本来就没有顺序。</p>
     *
     * @param name     断言名
     * @param actual   实际值
     * @param expected 期望值
     */
    static void eq(String name, Object actual, Object expected) {
        if (java.util.Objects.equals(actual, expected)) {
            passes++;
            System.out.println("ok   " + name + " = " + actual);
        } else {
            fails++;
            System.out.println("FAIL " + name + " -> " + actual + " (expected " + expected + ")");
        }
    }

    static void isTrue(String name, boolean condition) {
        eq(name, condition ? 1 : 0, 1);
    }

    static int finish() {
        String result = fails == 0 ? "RESULT: PASS" : "RESULT: FAIL";
        System.out.println(result + " (" + passes + " ok / " + fails + " fail)");
        return fails;
    }
}
