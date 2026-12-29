package com.example.scheduler.schedule;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 试排请求体：items 保留原始顺序与重复条目，交由校验逻辑逐条处理。
 */
public class ScheduleCheckRequest {

    @NotEmpty(message = "试排条目不能为空")
    @Valid
    private List<@NotNull(message = "试排条目不能为空") ScheduleCheckItem> items;

    public List<ScheduleCheckItem> getItems() {
        return items;
    }

    public void setItems(List<ScheduleCheckItem> items) {
        this.items = items;
    }
}