package com.chenglian.scm.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.chenglian.scm.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_role")
public class SysRole extends BaseEntity {
    private String code;
    private String name;
    private String description;
    private String dataScope;
    private Integer status;
    /** 自定义角色沿用哪个内置角色的后端权限；内置角色为空 */
    private String baseCode;
    /** 可见业务模块（逗号分隔：purchase,assembly,sales,finance,plan,wms,master）；空表示不额外限制 */
    private String perms;
    /** 1=管理员/总经理新增的自定义角色 */
    private Integer custom;
}
