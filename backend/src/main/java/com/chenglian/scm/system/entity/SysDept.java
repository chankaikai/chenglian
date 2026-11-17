package com.chenglian.scm.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.chenglian.scm.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_dept")
public class SysDept extends BaseEntity {
    private String name;
    private Long parentId;
    private Integer sortNo;
    private Integer status;
}
