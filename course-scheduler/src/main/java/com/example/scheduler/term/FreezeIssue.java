package com.example.scheduler.term;

/**
 * 冻结校验发现的一项问题。type 为问题类型，target 为教学班编码或学生学号，message 为可读说明。
 */
public record FreezeIssue(String type, String target, String message) {
}