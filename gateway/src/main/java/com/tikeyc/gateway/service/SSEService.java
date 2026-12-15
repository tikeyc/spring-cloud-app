package com.tikeyc.gateway.service;

import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

public interface SSEService {
    Flux<ServerSentEvent<Object>> subscribe(String clientId);

    /**
     * 订阅 SSE。topic 为空时订阅用户桶 user:{clientId}，否则订阅主题桶 topic:{topic}；
     * lastEventId 为客户端重连带回的 Last-Event-ID，非空时从对应桶的 Redis Stream 补发之后的事件。
     */
    Flux<ServerSentEvent<Object>> subscribe(String clientId, String topic, String lastEventId);

    void push(String clientId, Object data);

    void broadcast(Object data);

    /** 按主题推送，仅订阅了该主题的客户端实时收到，主题桶内的历史事件可断线补发 */
    void publish(String topic, Object data);
}
