package com.example.scheduler.solve;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 求解请求体：{"maxNodes": 正整数}。
 *
 * <p>maxNodes 用 JsonNode 接收，保留 JSON 原始数字类型：
 * 省略或 null 使用默认 100000；0、负数、小数（含 1.0）、字符串或溢出 int 的值都会被拒绝为 400 INVALID_FIELD，
 * 避免 Jackson 默认把 1.5 截断成 1。请求体即使伪造 role 等字段也不参与鉴权。
 */
public class SolveRequest {

    private JsonNode maxNodes;

    public JsonNode getMaxNodes() {
        return maxNodes;
    }

    public void setMaxNodes(JsonNode maxNodes) {
        this.maxNodes = maxNodes;
    }
}