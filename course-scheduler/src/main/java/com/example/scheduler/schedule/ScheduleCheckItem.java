package com.example.scheduler.schedule;

import jakarta.validation.constraints.NotBlank;

/**
 * 试排请求中的单条安排：教学班、时段、教室均按业务编码传入。
 */
public class ScheduleCheckItem {

    @NotBlank(message = "教学班不能为空")
    private String sectionId;

    @NotBlank(message = "时段不能为空")
    private String slotId;

    @NotBlank(message = "教室不能为空")
    private String roomId;

    public String getSectionId() {
        return sectionId;
    }

    public void setSectionId(String sectionId) {
        this.sectionId = sectionId;
    }

    public String getSlotId() {
        return slotId;
    }

    public void setSlotId(String slotId) {
        this.slotId = slotId;
    }

    public String getRoomId() {
        return roomId;
    }

    public void setRoomId(String roomId) {
        this.roomId = roomId;
    }
}