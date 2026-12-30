package com.example.scheduler.solve;

import com.example.scheduler.common.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 排课求解接口：POST /api/terms/{termId}/solve（仅教务员 ADMIN，保留 CSRF 校验）。
 *
 * <p>HTTP 状态只由求解结论决定：
 * OPTIMAL -> 201（草稿已提交）；BUDGET_EXHAUSTED -> 200（不写库）；INFEASIBLE -> 422（不写库）。
 */
@RestController
@RequestMapping("/api/terms/{termId}")
public class SolveController {

    private final SolveService solveService;

    public SolveController(SolveService solveService) {
        this.solveService = solveService;
    }

    @PostMapping("/solve")
    public ResponseEntity<SolveResponse> solve(@PathVariable String termId,
                                               @RequestBody(required = false) SolveRequest request,
                                               HttpServletRequest httpRequest) {
        String requestId = RequestIdFilter.currentRequestId(httpRequest);
        SolveResponse response = solveService.solve(termId, request, requestId);
        if (SolveResult.OPTIMAL.equals(response.status())) {
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        }
        if (SolveResult.INFEASIBLE.equals(response.status())) {
            return ResponseEntity.status(422).body(response);
        }
        return ResponseEntity.ok(response);
    }
}