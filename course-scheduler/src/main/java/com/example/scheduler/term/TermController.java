package com.example.scheduler.term;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 学期接口：
 * POST /api/terms/{termId}/freeze   冻结排课输入（仅教务员）
 */
@RestController
@RequestMapping("/api/terms/{termId}")
public class TermController {

    private final TermService termService;

    public TermController(TermService termService) {
        this.termService = termService;
    }

    @PostMapping("/freeze")
    public FreezeResult freeze(@PathVariable String termId) {
        return termService.freeze(termId);
    }
}