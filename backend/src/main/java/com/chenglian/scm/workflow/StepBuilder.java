package com.chenglian.scm.workflow;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 构造审批节点：同一角色只出现一次，多个触发原因合并显示 */
public class StepBuilder {
    private final Map<String, String[]> map = new LinkedHashMap<>();

    public StepBuilder add(String nodeName, String roleCode, String reason) {
        String[] cur = map.get(roleCode);
        if (cur == null) {
            map.put(roleCode, new String[]{nodeName, reason});
        } else if (reason != null) {
            cur[1] = cur[1] == null ? reason : cur[1] + "；" + reason;
        }
        return this;
    }

    public List<StepDef> build() {
        List<StepDef> list = new ArrayList<>();
        map.forEach((role, v) -> list.add(new StepDef(v[0], role, v[1])));
        return list;
    }
}
