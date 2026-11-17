package com.chenglian.scm.system.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.system.entity.SysLoginLog;
import com.chenglian.scm.system.entity.SysOpLog;
import com.chenglian.scm.system.mapper.SysLoginLogMapper;
import com.chenglian.scm.system.mapper.SysOpLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/system/logs")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class LogController {

    private final SysLoginLogMapper loginLogMapper;
    private final SysOpLogMapper opLogMapper;

    @GetMapping("/login")
    public Result<Page<SysLoginLog>> login(@RequestParam(defaultValue = "1") long current,
                                           @RequestParam(defaultValue = "10") long size) {
        return Result.ok(loginLogMapper.selectPage(new Page<>(current, Math.min(size, 200)),
                new LambdaQueryWrapper<SysLoginLog>().orderByDesc(SysLoginLog::getId)));
    }

    @GetMapping("/operation")
    public Result<Page<SysOpLog>> operation(@RequestParam(defaultValue = "1") long current,
                                            @RequestParam(defaultValue = "10") long size) {
        return Result.ok(opLogMapper.selectPage(new Page<>(current, Math.min(size, 200)),
                new LambdaQueryWrapper<SysOpLog>().orderByDesc(SysOpLog::getId)));
    }
}
