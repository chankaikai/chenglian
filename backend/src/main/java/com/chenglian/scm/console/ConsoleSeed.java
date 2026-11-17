package com.chenglian.scm.console;

import org.springframework.stereotype.Component;

/** oobe\\sysdata：写入演示数据。业务演示数据随各业务版本加入（见 DemoData）。 */
@Component
public class ConsoleSeed {

    private final DemoData demoData;

    public ConsoleSeed(DemoData demoData) {
        this.demoData = demoData;
    }

    /** 返回一行摘要 */
    public String seed() {
        return demoData.seed();
    }
}
