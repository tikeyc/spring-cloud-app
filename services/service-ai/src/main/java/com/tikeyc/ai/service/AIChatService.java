package com.tikeyc.ai.service;

import com.tikeyc.ai.domain.dto.AIChatRequest;
import com.tikeyc.ai.domain.dto.AIChatResponse;
import reactor.core.publisher.Flux;

public interface AIChatService {

    /** 简单对话：一次性返回完整回答，conversationId 用于隔离多段会话（为空时归入 default 会话） */
    String chat(String message, String conversationId);

    /** 流式对话：逐段返回模型输出，conversationId 用于隔离多段会话（为空时归入 default 会话） */
    Flux<String> streamChat(String message, String conversationId);

    /** 清空指定会话的历史记忆 */
    void clearConversation(String conversationId);

    /** 让模型按约定 JSON 结构输出 ECharts 配置，并反序列化为对象 */
    AIChatResponse generateChart(AIChatRequest request);

    /** 生成图表配置后渲染为可直接在浏览器打开的 ECharts 页面 */
    String renderChartPage(AIChatRequest request);
}
