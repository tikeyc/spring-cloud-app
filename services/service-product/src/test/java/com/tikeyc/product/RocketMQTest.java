package com.tikeyc.product;

import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.producer.SendCallback;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.TransactionSendResult;
import org.apache.rocketmq.spring.annotation.RocketMQTransactionListener;
import org.apache.rocketmq.spring.core.RocketMQLocalTransactionListener;
import org.apache.rocketmq.spring.core.RocketMQLocalTransactionState;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.apache.rocketmq.spring.support.RocketMQHeaders;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * RocketMQ 发送端常用示例，消费端见 {@link RocketMQConsumerTest}
 * <p>
 * 服务端地址见 application.yaml 的 spring.rocketmq 配置：
 * NameServer 9876（路由）、Broker 10911（收发）、10909（VIP 通道）、10912（主从同步），
 * 8080 是 Dashboard 控制台，浏览器看监控用，代码里不要连。
 */
@Slf4j
@SpringBootTest
public class RocketMQTest {

    /** 普通消息 Topic：Broker 默认 autoCreateTopicEnable=true，首次发送自动创建（默认 4 个队列） */
    public static final String TOPIC = "product-topic";

    /** 顺序消息单独一个 Topic，避免和普通消息抢队列 */
    public static final String ORDER_TOPIC = "product-order-topic";

    /** 请求-应答用的 Topic，消费端必须是 RocketMQReplyListener 才会回消息 */
    public static final String REPLY_TOPIC = "product-reply-topic";

    @Autowired
    private RocketMQTemplate rocketMQTemplate;

    /** 1. 同步发送：拿到 SendResult（msgId/queueId/offset）才返回，最常用，业务上最不易丢 */
    @Test
    public void testSyncSend() {
        String payload = "普通消息-" + LocalDateTime.now();
        SendResult result = rocketMQTemplate.syncSend(TOPIC, payload);
        log.info("同步发送成功: status={}, msgId={}, queueId={}, offset={}",
                result.getSendStatus(), result.getMsgId(),
                result.getMessageQueue().getQueueId(), result.getQueueOffset());
    }

    /** 2. tag + key：tag 给消费端做过滤，key 是业务唯一标识，可在 Dashboard 按 key 查消息轨迹 */
    @Test
    public void testSendWithTagAndKey() {
        String key = "sku-" + System.currentTimeMillis();
        Message<String> message = MessageBuilder.withPayload("带 tag 与 key 的消息")
                .setHeader(RocketMQHeaders.TAGS, "tagA")
                .setHeader(RocketMQHeaders.KEYS, key)
                .build();
        SendResult result = rocketMQTemplate.syncSend(TOPIC, message);
        log.info("tag/key 消息发送成功: key={}, msgId={}", key, result.getMsgId());

        // destination 也可以直接写 "topic:tag"，效果与 setHeader(TAGS) 相同，二选一即可
        SendResult tagResult = rocketMQTemplate.syncSend(TOPIC + ":tagB", "destination 带 tag 的消息");
        log.info("destination 带 tag 发送成功: msgId={}", tagResult.getMsgId());
    }

    /** 3. 异步发送：不阻塞主线程，结果走 SendCallback，适合对响应时间敏感、能接受回调补偿的场景 */
    @Test
    public void testAsyncSend() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);
        rocketMQTemplate.asyncSend(TOPIC, "异步消息-" + LocalDateTime.now(), new SendCallback() {
            @Override
            public void onSuccess(SendResult sendResult) {
                log.info("异步发送成功: msgId={}", sendResult.getMsgId());
                latch.countDown();
            }

            @Override
            public void onException(Throwable throwable) {
                log.error("异步发送失败", throwable);
                latch.countDown();
            }
        });
        // 测试里等回调返回，真实业务中失败需要落库重试
        latch.await(5, TimeUnit.SECONDS);
    }

    /** 4. 单向发送：只发不确认，没有 SendResult，适合日志/埋点这类丢了也不影响主流程的数据 */
    @Test
    public void testSendOneWay() {
        rocketMQTemplate.sendOneWay(TOPIC, "单向消息（不保证送达）-" + LocalDateTime.now());
        log.info("单向消息已发出（无 SendResult，Broker 不可达也不会抛异常）");
    }

    /** 5. 批量发送：一次网络请求发多条，同 topic、整批不超过 4MB（producer.max-message-size 默认 4MB） */
    @Test
    public void testBatchSend() {
        List<Message<String>> messages = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            messages.add(MessageBuilder.withPayload("批量消息-" + i)
                    .setHeader(RocketMQHeaders.KEYS, "batch-" + i)
                    .build());
        }
        SendResult result = rocketMQTemplate.syncSend(TOPIC, messages);
        log.info("批量发送成功: msgId={}, 条数={}", result.getMsgId(), messages.size());
    }

    /** 6. 顺序发送：同一个 hashKey 落同一队列，配合消费端 ConsumeMode.ORDERLY 才能保证局部有序 */
    @Test
    public void testOrderlySend() {
        Long orderId = 1001L;
        for (int step = 1; step <= 5; step++) {
            String payload = "订单 " + orderId + " 第 " + step + " 步";
            SendResult result = rocketMQTemplate.syncSendOrderly(ORDER_TOPIC, payload, String.valueOf(orderId));
            log.info("顺序消息发送成功: queueId={}, payload={}",
                    result.getMessageQueue().getQueueId(), payload);
        }
    }

    /** 7. 延时消息：4.x Broker 只支持 18 个固定等级（1s 5s 10s 30s 1m ... 2h），这里 3 = 10s */
    @Test
    public void testDelaySend() {
        Message<String> message = MessageBuilder.withPayload("延时消息（10 秒后才可被消费）").build();
        // syncSend(destination, message, timeout, delayLevel)
        SendResult result = rocketMQTemplate.syncSend(TOPIC, message, 3000, 3);
        log.info("延时消息发送成功: delayLevel=3(10s), msgId={}", result.getMsgId());
        // 5.x Broker 才支持任意时间：syncSendDelayTimeSeconds / syncSendDeliverTimeMills
    }

    /** 8. 事务消息：先发半消息（消费端不可见），本地事务结果决定提交还是回滚 */
    @Test
    public void testTransactionSend() {
        Message<String> message = MessageBuilder.withPayload("事务消息-" + System.currentTimeMillis())
                .setHeader(RocketMQHeaders.KEYS, "tx-" + System.currentTimeMillis())
                .build();
        // 第三个参数 arg 会原样透传给监听器的 executeLocalTransaction，可放本地事务需要的参数
        TransactionSendResult result = rocketMQTemplate.sendMessageInTransaction(TOPIC, message, null);
        log.info("事务消息发送完成: localTransactionState={}, msgId={}",
                result.getLocalTransactionState(), result.getMsgId());
        // 半消息对消费者不可见的窗口期就是本地事务执行时间：COMMIT 后可见，ROLLBACK 后直接丢弃
    }

    /**
     * 测试类的内部类不会被组件扫描（类名含 Test，被 TestTypeExcludeFilter 过滤），
     * 所以用 @TestConfiguration + @Bean 显式注册，也不会影响 ElasticSearchTest 等其他测试
     */
    @TestConfiguration(proxyBeanMethods = false)
    static class TransactionConfig {
        @Bean
        DemoTransactionListener demoTransactionListener() {
            return new DemoTransactionListener();
        }
    }

    /**
     * 事务监听器：@RocketMQTransactionListener 默认绑定名为 rocketMQTemplate 的生产者，
     * 同一上下文只能有一个；executeLocalTransaction 抛异常或返回 UNKNOWN 时，Broker 会回查 checkLocalTransaction
     */
    @RocketMQTransactionListener
    static class DemoTransactionListener implements RocketMQLocalTransactionListener {

        @Override
        public RocketMQLocalTransactionState executeLocalTransaction(Message msg, Object arg) {
            Object payload = msg.getPayload();
            log.info("执行本地事务, payload={}",
                    payload instanceof byte[] bytes ? new String(bytes, StandardCharsets.UTF_8) : payload);
            // 真实场景：执行本地库操作，成功 COMMIT、失败 ROLLBACK、结果未知 UNKNOWN（等 Broker 回查）
            return RocketMQLocalTransactionState.COMMIT;
        }

        @Override
        public RocketMQLocalTransactionState checkLocalTransaction(Message msg) {
            // Broker 回查：查本地事务表/日志判断本地事务到底成功没有
            log.info("Broker 回查本地事务, msgId={}", msg.getHeaders().get(RocketMQHeaders.MESSAGE_ID));
            return RocketMQLocalTransactionState.COMMIT;
        }
    }
}
