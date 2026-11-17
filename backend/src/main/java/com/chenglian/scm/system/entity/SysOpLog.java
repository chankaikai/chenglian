package com.chenglian.scm.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sys_op_log")
public class SysOpLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String username;
    private String httpMethod;
    private String uri;
    private String action;
    private String requestBody;
    private String ip;
    /** IP 归属地（省市+运营商），后台异步查询后回填 */
    private String ipRegion;
    private Integer success;
    private Integer costMs;
    private LocalDateTime createdAt;
}
