package com.tikeyc.gateway.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tikeyc.gateway.service.SSEService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.core.ReactiveStreamOperations;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * SSE 服务：实时推送 + Redis Stream 持久化。
 * 每条事件以 Redis Stream 生成的条目 ID 作为 SSE eventId，写入对应分桶的 Stream：
 * 用户桶 sse:stream:user:{clientId}、主题桶 sse:stream:topic:{topic}（广播事件写入 topic:broadcast）。
 * 断线重连时根据 Last-Event-ID 从对应桶的 Stream 读取之后的事件补发，每个桶只保留最近 MAX_EVENTS_PER_BUCKET 条。
 */
@Slf4j
@Service
public class SSEServiceImpl implements SSEService {

    /** Redis Stream key 前缀，完整 key 为 sse:stream:{bucket} */
    private static final String STREAM_KEY_PREFIX = "sse:stream:";
    private static final String USER_BUCKET_PREFIX = "user:";
    private static final String TOPIC_BUCKET_PREFIX = "topic:";
    /** 广播事件归入的主题桶 */
    private static final String BROADCAST_TOPIC = "broadcast";

    private static final String FIELD_EVENT = "event";
    private static final String FIELD_DATA = "data";

    private static final String EVENT_MESSAGE = "message";
    private static final String EVENT_BROADCAST = "broadcast";

    /** 每个桶保留的最近事件数，超出后裁掉最旧的条目 */
    private static final long MAX_EVENTS_PER_BUCKET = 100;

    private record ClientConnection(String clientId, String bucket, Sinks.Many<ServerSentEvent<Object>> sink) {
    }

    private final Map<String, ClientConnection> connections = new ConcurrentHashMap<>();
    private final ReactiveStreamOperations<String, String, String> streamOps;
    private final ObjectMapper objectMapper;

    public SSEServiceImpl(ReactiveStringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.streamOps = redisTemplate.opsForStream();
        this.objectMapper = objectMapper;
    }

    @Override
    public Flux<ServerSentEvent<Object>> subscribe(String clientId) {
        return subscribe(clientId, null, null);
    }

    @Override
    public Flux<ServerSentEvent<Object>> subscribe(String clientId, String topic, String lastEventId) {
        String bucket = bucketOf(clientId, topic);
        Sinks.Many<ServerSentEvent<Object>> sink = Sinks.many().unicast().onBackpressureBuffer();
        ClientConnection connection = new ClientConnection(clientId, bucket, sink);
        ClientConnection old = connections.put(clientId, connection);
        if (old != null) old.sink().tryEmitComplete();

        // 补发期间也可能有新事件进入 sink，用补发游标过滤掉实时流里的重复事件
        AtomicReference<String> replayCursor = new AtomicReference<>(lastEventId);
        Flux<ServerSentEvent<Object>> replay = Flux.defer(() -> replay(bucket, lastEventId))
                .doOnNext(e -> replayCursor.set(e.id()));
        Flux<ServerSentEvent<Object>> live = sink.asFlux()
                .filter(e -> compareStreamId(e.id(), replayCursor.get()) > 0);

        Flux<ServerSentEvent<Object>> heartbeat = Flux.interval(Duration.ofSeconds(15))
                .map(i -> ServerSentEvent.<Object>builder().comment("ping").build());

        // 先补发缺失事件，再切换到实时流（unicast sink 会缓冲订阅前到达的事件）
        return Flux.merge(Flux.concat(replay, live), heartbeat)
                .doFinally(signal -> connections.remove(clientId, connection));
    }

    @Override
    public void push(String clientId, Object data) {
        String bucket = userBucket(clientId);
        append(bucket, EVENT_MESSAGE, data)
                .doOnNext(id -> emitToClient(clientId, buildEvent(id.getValue(), EVENT_MESSAGE, data)))
                .onErrorResume(e -> {
                    log.error("SSE 事件写入 Redis 失败，降级为仅实时推送 bucket={}", bucket, e);
                    emitToClient(clientId, buildEvent(UUID.randomUUID().toString(), EVENT_MESSAGE, data));
                    return Mono.empty();
                })
                .subscribe();
    }

    @Override
    public void broadcast(Object data) {
        String bucket = topicBucket(BROADCAST_TOPIC);
        append(bucket, EVENT_BROADCAST, data)
                .doOnNext(id -> {
                    ServerSentEvent<Object> event = buildEvent(id.getValue(), EVENT_BROADCAST, data);
                    connections.values().forEach(conn -> emit(conn, event));
                })
                .onErrorResume(e -> {
                    log.error("SSE 广播事件写入 Redis 失败，降级为仅实时广播", e);
                    ServerSentEvent<Object> event = buildEvent(UUID.randomUUID().toString(), EVENT_BROADCAST, data);
                    connections.values().forEach(conn -> emit(conn, event));
                    return Mono.empty();
                })
                .subscribe();
    }

    @Override
    public void publish(String topic, Object data) {
        String bucket = topicBucket(topic);
        append(bucket, EVENT_MESSAGE, data)
                .doOnNext(id -> {
                    ServerSentEvent<Object> event = buildEvent(id.getValue(), EVENT_MESSAGE, data);
                    emitToBucket(bucket, event);
                })
                .onErrorResume(e -> {
                    log.error("SSE 主题事件写入 Redis 失败，降级为仅实时推送 topic={}", topic, e);
                    emitToBucket(bucket, buildEvent(UUID.randomUUID().toString(), EVENT_MESSAGE, data));
                    return Mono.empty();
                })
                .subscribe();
    }

    /** 按 Last-Event-ID 从桶对应的 Stream 补发之后的事件，左开区间避免重复补发已收到的事件 */
    private Flux<ServerSentEvent<Object>> replay(String bucket, String lastEventId) {
        if (lastEventId == null || lastEventId.isBlank()) {
            return Flux.empty();
        }
        return streamOps.range(streamKey(bucket), Range.leftOpen(lastEventId.trim(), "+"))
                .map(this::toServerSentEvent)
                .onErrorResume(e -> {
                    log.warn("SSE 补发历史事件失败 bucket={} lastEventId={}", bucket, lastEventId, e);
                    return Flux.empty();
                });
    }

    /** 写入 Redis Stream 并裁掉超出上限的旧事件，返回这条事件在 Stream 中的 ID（即 SSE eventId） */
    private Mono<RecordId> append(String bucket, String eventName, Object data) {
        String key = streamKey(bucket);
        Map<String, String> body = new HashMap<>();
        body.put(FIELD_EVENT, eventName);
        body.put(FIELD_DATA, serialize(data));
        return streamOps.add(key, body)
                .flatMap(id -> streamOps.trim(key, MAX_EVENTS_PER_BUCKET).thenReturn(id));
    }

    private ServerSentEvent<Object> toServerSentEvent(MapRecord<String, String, String> record) {
        Map<String, String> value = record.getValue();
        String eventName = value.getOrDefault(FIELD_EVENT, EVENT_MESSAGE);
        return buildEvent(record.getId().getValue(), eventName, deserialize(value.get(FIELD_DATA)));
    }

    private ServerSentEvent<Object> buildEvent(String id, String eventName, Object data) {
        return ServerSentEvent.builder(data)
                .id(id)
                .event(eventName)
                .build();
    }

    private void emitToClient(String clientId, ServerSentEvent<Object> event) {
        ClientConnection connection = connections.get(clientId);
        if (connection != null) {
            emit(connection, event);
        }
    }

    private void emitToBucket(String bucket, ServerSentEvent<Object> event) {
        connections.values().stream()
                .filter(conn -> bucket.equals(conn.bucket()))
                .forEach(conn -> emit(conn, event));
    }

    private void emit(ClientConnection connection, ServerSentEvent<Object> event) {
        Sinks.EmitResult result = connection.sink().tryEmitNext(event);
        if (result.isFailure() && result != Sinks.EmitResult.FAIL_ZERO_SUBSCRIBER) {
            connections.remove(connection.clientId(), connection);
        }
    }

    private String serialize(Object data) {
        if (data == null) {
            return "";
        }
        try {
            return objectMapper.writeValueAsString(data);
        } catch (Exception e) {
            log.warn("SSE 事件序列化失败，降级为 toString", e);
            return String.valueOf(data);
        }
    }

    private Object deserialize(String json) {
        if (json == null || json.isEmpty()) {
            return "";
        }
        try {
            return objectMapper.readValue(json, Object.class);
        } catch (Exception e) {
            return json;
        }
    }

    private static String userBucket(String clientId) {
        return USER_BUCKET_PREFIX + clientId;
    }

    private static String topicBucket(String topic) {
        return TOPIC_BUCKET_PREFIX + topic;
    }

    private static String bucketOf(String clientId, String topic) {
        return (topic == null || topic.isBlank()) ? userBucket(clientId) : topicBucket(topic);
    }

    private static String streamKey(String bucket) {
        return STREAM_KEY_PREFIX + bucket;
    }

    /** 比较 Redis Stream 条目 ID（格式 毫秒时间戳-序号），用于判断事件是否已补发过 */
    private static int compareStreamId(String a, String b) {
        if (a == null) return b == null ? 0 : -1;
        if (b == null) return 1;
        try {
            String[] pa = a.split("-");
            String[] pb = b.split("-");
            int ts = Long.compare(Long.parseLong(pa[0]), Long.parseLong(pb[0]));
            if (ts != 0) return ts;
            long sa = pa.length > 1 ? Long.parseLong(pa[1]) : 0L;
            long sb = pb.length > 1 ? Long.parseLong(pb[1]) : 0L;
            return Long.compare(sa, sb);
        } catch (NumberFormatException e) {
            return a.compareTo(b);
        }
    }
}
