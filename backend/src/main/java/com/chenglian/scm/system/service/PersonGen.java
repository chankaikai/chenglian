package com.chenglian.scm.system.service;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Set;

/** 为演示账号随机生成「看起来合规」的身份证号（含校验位）和手机号，仅用于演示数据。 */
public final class PersonGen {
    private static final SecureRandom R = new SecureRandom();
    private static final String[] AREAS = {"110101", "310101", "440106", "330102", "510104", "420102", "320102", "610103", "370102", "150102"};
    private static final int[] W = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
    private static final char[] CHK = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};
    private static final String[] PHONE_PREFIX = {"130", "131", "132", "135", "136", "137", "138", "139", "150", "151", "152", "157", "158", "159", "180", "181", "182", "185", "186", "187", "188", "189"};

    private PersonGen() {}

    /** gender：M 男 / F 女（决定第 17 位奇偶） */
    public static String idCard(String gender, Set<String> used) {
        for (int t = 0; t < 50; t++) {
            LocalDate birth = LocalDate.of(1975, 1, 1).plusDays(R.nextInt(365 * 27));
            int seq = R.nextInt(100) * 10 + (("M".equals(gender)) ? 1 + 2 * R.nextInt(5) : 2 * R.nextInt(5));
            String body = AREAS[R.nextInt(AREAS.length)] + birth.format(DateTimeFormatter.BASIC_ISO_DATE) + String.format("%03d", seq);
            int sum = 0;
            for (int i = 0; i < 17; i++) sum += (body.charAt(i) - '0') * W[i];
            String id = body + CHK[sum % 11];
            if (used == null || used.add(id)) return id;
        }
        throw new IllegalStateException("无法生成不重复的身份证号");
    }

    public static String phone(Set<String> used) {
        for (int t = 0; t < 50; t++) {
            String p = PHONE_PREFIX[R.nextInt(PHONE_PREFIX.length)] + String.format("%08d", R.nextInt(100_000_000));
            if (used == null || used.add(p)) return p;
        }
        throw new IllegalStateException("无法生成不重复的手机号");
    }

    private static final String[][] CITIES = {{"北京市", "北京市", "朝阳区"}, {"上海市", "上海市", "浦东新区"}, {"广东省", "广州市", "天河区"}, {"浙江省", "杭州市", "西湖区"},
            {"四川省", "成都市", "武侯区"}, {"湖北省", "武汉市", "洪山区"}, {"江苏省", "南京市", "鼓楼区"}, {"陕西省", "西安市", "雁塔区"}, {"山东省", "济南市", "历下区"}, {"内蒙古自治区", "呼和浩特市", "新城区"}};
    private static final String[] STREETS = {"建设路", "人民路", "中山路", "解放路", "文化路", "长江路", "和平路", "科技路"};
    private static final String[] BANKS = {"中国工商银行", "中国农业银行", "中国银行", "中国建设银行", "交通银行", "招商银行", "中国邮政储蓄银行", "兴业银行", "中信银行", "浦发银行"};

    /** 演示用：国别、省市县、住址、籍贯、银行与卡号（Luhn 校验位正确）。返回 {province, city, county, address, nativePlace, bankName, bankCard} */
    public static java.util.Map<String, String> profile() {
        String[] c = CITIES[R.nextInt(CITIES.length)];
        String[] home = CITIES[R.nextInt(CITIES.length)];
        StringBuilder card = new StringBuilder("62" + String.format("%013d", (long) (R.nextDouble() * 1e13)));
        int sum = 0;
        for (int i = 0; i < card.length(); i++) {
            int d = card.charAt(card.length() - 1 - i) - '0';
            if (i % 2 == 0) { d *= 2; if (d > 9) d -= 9; }
            sum += d;
        }
        card.append((10 - sum % 10) % 10);
        java.util.Map<String, String> m = new java.util.LinkedHashMap<>();
        m.put("province", c[0]); m.put("city", c[1]); m.put("county", c[2]);
        m.put("address", STREETS[R.nextInt(STREETS.length)] + (1 + R.nextInt(199)) + "号" + (1 + R.nextInt(30)) + "栋" + (101 + R.nextInt(900)) + "室");
        m.put("nativePlace", home[0] + home[1]);
        m.put("bankName", BANKS[R.nextInt(BANKS.length)]);
        m.put("bankCard", card.toString());
        return m;
    }

    public static String gender() { return R.nextBoolean() ? "M" : "F"; }
}
