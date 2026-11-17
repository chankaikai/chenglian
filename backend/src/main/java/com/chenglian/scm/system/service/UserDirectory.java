package com.chenglian.scm.system.service;

import com.chenglian.scm.system.entity.SysDept;
import com.chenglian.scm.system.entity.SysUser;
import com.chenglian.scm.system.mapper.SysDeptMapper;
import com.chenglian.scm.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserDirectory {
    private final SysUserMapper userMapper;
    private final SysDeptMapper deptMapper;

    public String deptNameOf(Long userId) {
        SysUser u = userMapper.selectById(userId);
        if (u == null || u.getDeptId() == null) {
            return null;
        }
        SysDept d = deptMapper.selectById(u.getDeptId());
        return d == null ? null : d.getName();
    }
}
