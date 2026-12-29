package com.example.scheduler.section;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * 教学班分页筛选参数：
 * keyword 按课程名称包含匹配；teacherId、cohortId 按业务编码精确匹配；weekday 为 1（周一）到 5（周五）；
 * page 从 1 开始，pageSize 为正整数（上限 100）。
 */
public class SectionQuery {

    private String keyword;
    private String teacherId;
    private String cohortId;

    @Min(value = 1, message = "星期取值必须在 1 到 5 之间")
    @Max(value = 5, message = "星期取值必须在 1 到 5 之间")
    private Integer weekday;

    @Min(value = 1, message = "页码必须从 1 开始")
    private Integer page = 1;

    @Min(value = 1, message = "每页数量必须为正整数")
    @Max(value = 100, message = "每页数量不能超过 100")
    private Integer pageSize = 10;

    public String getKeyword() {
        return keyword;
    }

    public void setKeyword(String keyword) {
        this.keyword = keyword;
    }

    public String getTeacherId() {
        return teacherId;
    }

    public void setTeacherId(String teacherId) {
        this.teacherId = teacherId;
    }

    public String getCohortId() {
        return cohortId;
    }

    public void setCohortId(String cohortId) {
        this.cohortId = cohortId;
    }

    public Integer getWeekday() {
        return weekday;
    }

    public void setWeekday(Integer weekday) {
        this.weekday = weekday;
    }

    public Integer getPage() {
        return page;
    }

    public void setPage(Integer page) {
        this.page = page;
    }

    public Integer getPageSize() {
        return pageSize;
    }

    public void setPageSize(Integer pageSize) {
        this.pageSize = pageSize;
    }
}