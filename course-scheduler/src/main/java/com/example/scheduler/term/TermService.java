package com.example.scheduler.term;

import com.example.scheduler.common.ApiException;
import com.example.scheduler.common.ErrorCodes;
import com.example.scheduler.section.SectionMapper;
import com.example.scheduler.student.StudentMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 学期服务：冻结排课输入。
 * 冻结与创建教学班锁定同一条学期记录（SELECT ... FOR UPDATE），避免并发写入绕过检查。
 */
@Service
public class TermService {

    private static final Logger log = LoggerFactory.getLogger(TermService.class);

    private final TermMapper termMapper;
    private final SectionMapper sectionMapper;
    private final StudentMapper studentMapper;

    public TermService(TermMapper termMapper, SectionMapper sectionMapper, StudentMapper studentMapper) {
        this.termMapper = termMapper;
        this.sectionMapper = sectionMapper;
        this.studentMapper = studentMapper;
    }

    /**
     * 冻结流程：
     * 1. 锁定学期行；已冻结或不在 PREPARING 阶段直接拒绝；
     * 2. 逐班检查候选是否缺失、候选时段是否属于本学期、必修班行政班绑定与容量；
     * 3. 按学生汇总必修学分 + 已获学分，与学籍学分上限比较；
     * 4. 有任何问题返回 409 + 问题清单且不修改冻结标志；全部通过则置 frozen = 1（phase 仍为 PREPARING）。
     */
    @Transactional
    public FreezeResult freeze(String termCode) {
        Term term = termMapper.selectByCodeForUpdate(termCode);
        if (term == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.TERM_NOT_FOUND, "学期不存在：" + termCode);
        }
        if (Integer.valueOf(1).equals(term.getFrozen())) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCodes.TERM_FROZEN,
                    "学期 " + termCode + " 已冻结，无需重复冻结");
        }
        if (!"PREPARING".equals(term.getPhase())) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCodes.TERM_NOT_EDITABLE,
                    "学期 " + termCode + " 不处于 PREPARING 阶段，不能冻结");
        }

        List<FreezeIssue> issues = new ArrayList<>();
        List<SectionMapper.SectionCheckRow> sectionRows = sectionMapper.findCheckRows(term.getId());
        for (SectionMapper.SectionCheckRow row : sectionRows) {
            if (row.candidateCount() == 0) {
                issues.add(new FreezeIssue("MISSING_CANDIDATE", row.code(),
                        "教学班 " + row.code() + " 缺少候选时段"));
            } else if (row.validCandidateCount() < row.candidateCount()) {
                issues.add(new FreezeIssue("SLOT_TERM_MISMATCH", row.code(),
                        "教学班 " + row.code() + " 存在不属于本学期 " + termCode + " 的候选时段"));
            }
            if ("REQUIRED".equals(row.category())) {
                if (row.cohortId() == null || row.cohortExists() == null || row.cohortExists() == 0) {
                    issues.add(new FreezeIssue("MISSING_COHORT", row.code(),
                            "必修班 " + row.code() + " 缺少有效的行政班绑定"));
                } else if (row.capacity() < row.cohortSize()) {
                    issues.add(new FreezeIssue("CAPACITY_BELOW_COHORT_SIZE", row.code(),
                            "必修班 " + row.code() + " 容量 " + row.capacity()
                                    + " 小于行政班人数 " + row.cohortSize()));
                }
            } else if ("ELECTIVE".equals(row.category()) && row.cohortId() != null) {
                issues.add(new FreezeIssue("ELECTIVE_COHORT_FORBIDDEN", row.code(),
                        "选修班 " + row.code() + " 不应绑定行政班"));
            }
        }

        List<StudentMapper.StudentCreditRow> creditRows = studentMapper.findCreditSummary(term.getId());
        for (StudentMapper.StudentCreditRow row : creditRows) {
            int earned = row.earnedCredits() == null ? 0 : row.earnedCredits();
            int required = row.requiredCredits() == null ? 0 : row.requiredCredits();
            int total = earned + required;
            if (total > row.creditLimit()) {
                issues.add(new FreezeIssue("CREDIT_LIMIT_EXCEEDED", row.studentCode(),
                        "学生 " + row.studentCode() + " 已获学分 " + earned + " + 本学期必修学分 " + required
                                + " = " + total + "，超过学籍学分上限 " + row.creditLimit()));
            }
        }

        if (!issues.isEmpty()) {
            log.warn("freeze rejected term={} issueCount={}", termCode, issues.size());
            throw ApiException.freezeFailed(issues);
        }

        int updated = termMapper.markFrozen(term.getId());
        if (updated != 1) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCodes.TERM_FROZEN, "学期 " + termCode + " 冻结状态已变化，请重试");
        }
        log.info("term frozen term={} sectionCount={} studentCount={}", termCode, sectionRows.size(), creditRows.size());
        return new FreezeResult(term.getTermCode(), term.getPhase(), true, sectionRows.size(), creditRows.size());
    }
}