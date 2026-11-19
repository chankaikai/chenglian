package com.chenglian.scm.sc;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

/** 结算规则：付款方式白名单（与前端 utils/payOrgs.js 一致）、验收结论、对账金额 */
class SettleRulesTest {

    @Test
    void acceptsCardNetworksAndOther() {
        for (String c : new String[]{"visa", "mastercard", "unionpay", "amex", "jcb", "discover", "diners", "maestro", "rupay", "mir", "elo", "troy", "wechat", "alipay", "cloudpay", "paypal", "applepay", "googlepay", "samsungpay", "bank", "other"}) assertTrue(SettleService.PAY_ORGS.contains(c), c);
    }

    @Test
    void rejectsBanksAndUnknownValues() {
        for (String c : new String[]{"icbc", "ccb", "VISA", "", "paypal"}) assertFalse(SettleService.PAY_ORGS.contains(c), c);
    }

    private static BigDecimal d(String v) { return new BigDecimal(v); }

    @Test
    void acceptResultCoversAllThreeOutcomes() {
        assertEquals("PASS", SettleService.acceptResult(d("100"), d("0")));
        assertEquals("PARTIAL", SettleService.acceptResult(d("90"), d("10")));
        assertEquals("FAIL", SettleService.acceptResult(d("0"), d("100")));
    }

    @Test
    void statementAmountRoundsToCents() {
        assertEquals(d("8650.00"), SettleService.statementAmount(d("100"), d("86.5000")));
        assertEquals(d("0.33"), SettleService.statementAmount(d("3"), d("0.1111")));     // 0.3333 → 0.33
        assertEquals(d("0.01"), SettleService.statementAmount(d("1"), d("0.005")));      // 半入
        assertEquals(d("0.00"), SettleService.statementAmount(d("0"), d("99")));
    }
}
