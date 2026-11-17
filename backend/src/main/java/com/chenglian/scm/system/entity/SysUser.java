package com.chenglian.scm.system.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.chenglian.scm.common.BaseEntity;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;
import java.util.List;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user")
public class SysUser extends BaseEntity {
    private String username;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String password;

    private String realName;
    private String phone;
    private String email;
    private Long deptId;
    private Integer status;
    private Integer loginFailCount;
    private LocalDateTime lockedUntil;
    private LocalDateTime lastLoginAt;
    private String lastLoginIp;

    /** 工号、身份证号、性别（M/F）、职位：均可作为登录凭据或身份核验信息 */
    private String empNo;
    private String idCard;
    private String gender;
    private String position;
    /** 1=下次登录必须先修改密码（新建用户、管理员重置后） */
    private Integer mustChangePwd;
    private LocalDateTime usernameChangedAt;
    /** 单点登录：每次成功登录 +1，旧 token 即失效 */
    @JsonIgnore
    private Integer sessionVer;
    /** 连续被锁定的级别，决定下一次锁定时长 */
    private Integer lockLevel;
    /** 1=锁定级别用尽，只能由管理员重置密码解除 */
    private Integer permLocked;
    @JsonIgnore
    private String twofaSecret;
    private Integer twofaEnabled;
    /** 1=管理员强制该账号启用 2FA（不论角色） */
    @TableField("force_2fa")
    private Integer force2fa;
    /** 离职状态：PENDING 办理中，LEFT 已批准、待下载离职表，GONE 已销户 */
    private String exitState;
    private Integer demoFlag;

    @TableField(exist = false)
    private List<Long> roleIds;

    @TableField(exist = false)
    private List<String> roleNames;
}
