package com.example.scheduler.section;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 候选时段输入。slotId 使用业务编码（如 FRI-P1），penalty 为非负整数。
 */
public class CandidateRequest {

    @NotBlank(message = "候选时段不能为空")
    private String slotId;

    @NotNull(message = "罚分不能为空")
    @Min(value = 0, message = "罚分不能为负数")
    private Integer penalty;

    public String getSlotId() {
        return slotId;
    }

    public void setSlotId(String slotId) {
        this.slotId = slotId;
    }

    public Integer getPenalty() {
        return penalty;
    }

    public void setPenalty(Integer penalty) {
        this.penalty = penalty;
    }
}