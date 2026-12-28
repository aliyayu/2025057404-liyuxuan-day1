package com.example.scheduler.section;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.List;

/**
 * 创建教学班请求（任务 3 完整版）。
 * code/courseId/teacherId/cohortId/slotId 均按业务编码传入：E05、C202、T11、G01、FRI-P1。
 * 请求体中即使带有 role 字段也会被忽略，权限只由服务端认证上下文决定。
 */
public class CreateSectionRequest {

    @NotBlank(message = "教学班编码不能为空")
    private String code;

    @NotBlank(message = "课程不能为空")
    private String courseId;

    @NotBlank(message = "教师不能为空")
    private String teacherId;

    @NotBlank(message = "教学班类别不能为空")
    private String category;

    private String cohortId;

    @NotNull(message = "容量不能为空")
    @Positive(message = "容量必须大于零")
    private Integer capacity;

    @NotBlank(message = "教室类型不能为空")
    private String roomType;

    @NotEmpty(message = "候选时段列表不能为空")
    @Valid
    private List<CandidateRequest> candidates;

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getCourseId() {
        return courseId;
    }

    public void setCourseId(String courseId) {
        this.courseId = courseId;
    }

    public String getTeacherId() {
        return teacherId;
    }

    public void setTeacherId(String teacherId) {
        this.teacherId = teacherId;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getCohortId() {
        return cohortId;
    }

    public void setCohortId(String cohortId) {
        this.cohortId = cohortId;
    }

    public Integer getCapacity() {
        return capacity;
    }

    public void setCapacity(Integer capacity) {
        this.capacity = capacity;
    }

    public String getRoomType() {
        return roomType;
    }

    public void setRoomType(String roomType) {
        this.roomType = roomType;
    }

    public List<CandidateRequest> getCandidates() {
        return candidates;
    }

    public void setCandidates(List<CandidateRequest> candidates) {
        this.candidates = candidates;
    }
}