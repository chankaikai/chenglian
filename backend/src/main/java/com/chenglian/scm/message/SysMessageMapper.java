package com.chenglian.scm.message;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface SysMessageMapper extends BaseMapper<SysMessage> {

    /** 某角色下所有启用账号 */
    @Select("SELECT u.username FROM sys_user u JOIN sys_user_role ur ON ur.user_id = u.id JOIN sys_role r ON r.id = ur.role_id "
            + "WHERE r.code = #{code} AND u.status = 1 AND u.deleted = 0")
    List<String> usernamesOfRole(@Param("code") String roleCode);

    @Select("SELECT u.real_name FROM sys_user u JOIN sys_user_role ur ON ur.user_id = u.id JOIN sys_role r ON r.id = ur.role_id "
            + "WHERE r.code = #{code} AND u.status = 1 AND u.deleted = 0")
    List<String> namesOfRole(@Param("code") String roleCode);
}
