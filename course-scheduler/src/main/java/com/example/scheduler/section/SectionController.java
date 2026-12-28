package com.example.scheduler.section;

import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 教学班接口：
 * POST /api/terms/{termId}/sections          创建教学班（仅教务员；事务内保存主记录与候选）
 * GET  /api/terms/{termId}/sections/{id}     按学期回查详情（仅教务员）
 */
@RestController
@RequestMapping("/api/terms/{termId}/sections")
public class SectionController {

    private final SectionService sectionService;

    public SectionController(SectionService sectionService) {
        this.sectionService = sectionService;
    }

    @PostMapping
    public ResponseEntity<SectionDetailVO> create(@PathVariable String termId,
                                                  @Valid @RequestBody CreateSectionRequest request) {
        SectionDetailVO created = sectionService.createSection(termId, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(HttpHeaders.LOCATION, "/api/terms/" + termId + "/sections/" + created.id())
                .body(created);
    }

    @GetMapping("/{sectionId}")
    public SectionDetailVO detail(@PathVariable String termId, @PathVariable Long sectionId) {
        return sectionService.getSection(termId, sectionId);
    }
}