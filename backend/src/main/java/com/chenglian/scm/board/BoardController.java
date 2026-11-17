package com.chenglian.scm.board;

import com.chenglian.scm.common.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/board")
public class BoardController {
    private final BoardService service;

    public BoardController(BoardService service) { this.service = service; }

    @GetMapping("/overview")
    public Result<Map<String, Object>> overview() { return Result.ok(service.overview()); }
}
