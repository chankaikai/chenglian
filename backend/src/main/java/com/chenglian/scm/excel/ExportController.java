package com.chenglian.scm.excel;

import com.chenglian.scm.common.BizException;
import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.CurrentUser;
import com.chenglian.scm.system.entity.SysOpLog;
import com.chenglian.scm.system.mapper.SysOpLogMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/api/export")
@RequiredArgsConstructor
public class ExportController {

    private final Datasets datasets;
    private final SysOpLogMapper opLogMapper;
    private final com.chenglian.scm.security.IpGeo geo;

    /** 当前用户有权导出的数据集，数据中心页面据此展示 */
    @GetMapping("/datasets")
    public Result<List<Map<String, String>>> list() {
        List<Map<String, String>> out = new ArrayList<>();
        for (ExportDataset d : datasets.all()) {
            if (CurrentUser.has(d.roles())) {
                out.add(Map.of("key", d.key(), "title", d.title(), "group", d.group()));
            }
        }
        return Result.ok(out);
    }

    @GetMapping("/{key}")
    public void export(@PathVariable String key, @RequestParam(required = false) String keyword,
                       @RequestParam(required = false) String status, @RequestParam(required = false) String from,
                       @RequestParam(required = false) String to, HttpServletRequest req, HttpServletResponse resp) throws IOException {
        ExportDataset d = datasets.find(key).orElseThrow(() -> new BizException(404, "没有这个数据集"));
        if (!CurrentUser.has(d.roles())) {
            throw new BizException(403, "你没有导出「" + d.title() + "」的权限");
        }
        Map<String, String> f = new HashMap<>();
        f.put("keyword", keyword);
        f.put("status", status);
        f.put("from", check(from));
        f.put("to", check(to));
        ExportDataset.Result r = d.load(f);
        SysOpLog l = new SysOpLog();
        l.setUsername(CurrentUser.get().getUsername());
        l.setHttpMethod("EXPORT");
        l.setUri("/api/export/" + key);
        l.setAction("导出「" + d.title() + "」" + r.rows().size() + " 行");
        String ip = com.chenglian.scm.security.ClientIp.of(req);
        l.setIp(ip);
        l.setIpRegion(geo.regionOf(ip));
        l.setSuccess(1);
        l.setCostMs(0);
        l.setCreatedAt(LocalDateTime.now());
        opLogMapper.insert(l);
        ExcelKit.write(resp, d.title() + "_" + LocalDate.now() + ".xlsx", d.title(), r.headers(), r.rows());
    }

    private String check(String date) {
        if (date == null || date.isBlank()) {
            return null;
        }
        try {
            LocalDate.parse(date);
            return date;
        } catch (Exception e) {
            throw new BizException("日期格式应为 yyyy-MM-dd");
        }
    }
}
