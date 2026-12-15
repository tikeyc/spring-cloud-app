package com.tikeyc.gateway.controller;

import com.tikeyc.gateway.service.SSEService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

@Slf4j
@RestController
@RequestMapping("/gate")
public class SSEController {

    @Autowired
    private SSEService sseService;

    @GetMapping(value = "/ssetest", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> sse(@RequestParam(defaultValue = "1") long intervalSeconds) {
        return Flux.interval(Duration.ZERO, Duration.ofSeconds(intervalSeconds))
                .map(i -> ServerSentEvent.<String>builder()
                        .id(String.valueOf(i))
                        .event("message")
                        .data("hello sse " + i + " " + LocalTime.now().format(DateTimeFormatter.ISO_LOCAL_TIME))
                        .build())
                .doOnSubscribe(s -> log.info("SSE 连接建立"))
                .doFinally(signal -> log.info("SSE 连接结束：{}", signal));
    }

    @GetMapping(value = "/sse", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Object>> subscribe(
            @RequestParam String clientId,
            @RequestParam(required = false) String topic,
            @RequestHeader(value = "Last-Event-ID", required = false) String lastEventIdHeader,
            @RequestParam(value = "lastEventId", required = false) String lastEventIdParam) {
        // 浏览器 EventSource 断线重连会自动带上 Last-Event-ID 请求头；手动测试也可用 query 参数传
        String lastEventId = lastEventIdHeader != null ? lastEventIdHeader : lastEventIdParam;
        return sseService.subscribe(clientId, topic, lastEventId);
    }

    @GetMapping(value = "/push")
    public void push(@RequestParam String clientId, @RequestParam String data) {
        sseService.push(clientId, data);
    }

    @GetMapping(value = "/broadcast")
    public void broadcast(@RequestParam String data) {
        sseService.broadcast(data);
    }

    @GetMapping(value = "/topic/push")
    public void publish(@RequestParam String topic, @RequestParam String data) {
        sseService.publish(topic, data);
    }
}
