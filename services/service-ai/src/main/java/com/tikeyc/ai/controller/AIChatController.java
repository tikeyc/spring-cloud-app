package com.tikeyc.ai.controller;

import com.tikeyc.ai.domain.dto.AIChatRequest;
import com.tikeyc.ai.domain.dto.AIChatResponse;
import com.tikeyc.ai.service.AIChatService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/ai/chart")
public class AIChatController {
    @Autowired
    AIChatService aiChatService;


    /** 普通对话：GET /ai/chart/chat?message=用一句话介绍Spring AI&conversationId=user-1 */
    @GetMapping("/chat")
    public String chat(@RequestParam String message,
                       @RequestParam(required = false, defaultValue = "default") String conversationId) {
        return aiChatService.chat(message, conversationId);
    }

    /** 流式对话（SSE）：GET /ai/chart/stream?message=写一首关于春天的诗&conversationId=user-1，响应按 text/event-stream 分段返回 */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> streamChat(@RequestParam String message,
                                   @RequestParam(required = false, defaultValue = "default") String conversationId) {
        return aiChatService.streamChat(message, conversationId);
    }

    /** 清空会话记忆：DELETE /ai/chart/chat/memory?conversationId=user-1 */
    @DeleteMapping("/chat/memory")
    public String clearMemory(@RequestParam(required = false, defaultValue = "default") String conversationId) {
        aiChatService.clearConversation(conversationId);
        return "已清空会话记忆: " + conversationId;
    }

    /** 结构化输出：POST /ai/chart/generate {"prompt":"近五年销售额：120、180、210、260、320 万元，生成柱状图"} */
    @PostMapping("/generate")
    public AIChatResponse generateChart(@RequestBody AIChatRequest request) {
        return aiChatService.generateChart(request);
    }

    /** 生成并直接渲染 ECharts 页面：浏览器打开 GET /ai/chart/page?prompt=近五年销售额柱状图 */
    @GetMapping(value = "/page", produces = MediaType.TEXT_HTML_VALUE)
    public String chartPage(@RequestParam String prompt) {
        return aiChatService.renderChartPage(new AIChatRequest(prompt));
    }
}
