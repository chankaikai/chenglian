package com.chenglian.scm.excel;

import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.CurrentUser;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/import")
@RequiredArgsConstructor
public class ImportController {

    private final ImportService service;

    /** 当前用户可导入的类型 */
    @GetMapping("/types")
    public Result<List<Map<String, String>>> types() {
        return Result.ok(service.specs().stream().filter(s -> CurrentUser.has(s.roles()))
                .map(s -> Map.of("key", s.key(), "title", s.title())).toList());
    }

    @GetMapping("/{key}/template")
    public void template(@PathVariable String key, HttpServletResponse resp) throws IOException {
        ImportService.Spec s = service.authorized(key);
        ExcelKit.writeTemplate(resp, s.title() + "导入模板.xlsx", s.title(), s.headers(), s.example(), s.notes());
    }

    /** dryRun=true 只校验不写入；false 时全部通过才写入 */
    @PostMapping("/{key}")
    public Result<ImportService.Report> run(@PathVariable String key, @RequestParam("file") MultipartFile file,
                                            @RequestParam(defaultValue = "true") boolean dryRun) throws IOException {
        return Result.ok(service.run(key, file, dryRun));
    }
}
