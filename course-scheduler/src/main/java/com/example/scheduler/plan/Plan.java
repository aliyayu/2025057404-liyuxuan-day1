package com.example.scheduler.plan;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 排课草稿方案（主表 plan）：保存方案主键、学期、状态和总罚分。
 * 本版状态只写 DRAFT；OPTIMAL 是求解结论，不是方案状态。
 */
@TableName("plan")
public class Plan {

    public static final String STATUS_DRAFT = "DRAFT";

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long termId;
    private String status;
    private Integer totalPenalty;
    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getTermId() {
        return termId;
    }

    public void setTermId(Long termId) {
        this.termId = termId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Integer getTotalPenalty() {
        return totalPenalty;
    }

    public void setTotalPenalty(Integer totalPenalty) {
        this.totalPenalty = totalPenalty;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}