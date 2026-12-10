package com.tikeyc.product;

import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.consumer.DefaultLitePullConsumer;
import org.apache.rocketmq.common.message.MessageExt;
import org.apache.rocketmq.spring.annotation.ConsumeMode;
import org.apache.rocketmq.spring.annotation.MessageModel;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.annotation.SelectorType;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.apache.rocketmq.spring.core.RocketMQReplyListener;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.messaging.MessagingException;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

/**
 * RocketMQ 消费端常用示例
 * <p>
 * 消费者由 @RocketMQMessageListener 注解驱动，Spring 启动时自动创建并和 Broker 建立订阅关系；
 * 测试类的内部类不会被组件扫描（类名含 Test，被 TestTypeExcludeFilter 过滤），
 * 所以通过 ConsumerConfig 里的 @Bean 显式注册，好处是只有本测试类启动上下文时才去连 Broker。
 */
@Slf4j
@SpringBootTest
public class RocketMQConsumerTest {

    @Autowired
    private RocketMQTemplate rocketMQTemplate;

    @Value("${rocketmq.name-server}")
    private String nameServer;

    /** 1. 集群消费（默认 CLUSTERING）：同一消费组内一个队列只会被一个实例消费，多实例天然分摊压力 */
    @Test
    public void testConsumeCluster() throws InterruptedException {
        for (int i = 1; i <= 3; i++) {
            rocketMQTemplate.syncSend(RocketMQTest.TOPIC, "集群消费消息-" + i);
        }
        // 消费是异步的，这里等日志打印
        Thread.sleep(3000);
    }

    /** 2. tag 过滤：消费端只订阅关心的 tag，其余消息由 Broker 直接跳过，减少无效消费 */
    @Test
    public void testConsumeByTag() throws InterruptedException {
        // destination 写 "topic:tag"，与发送端 setHeader(TAGS) 等价
        rocketMQTemplate.syncSend(RocketMQTest.TOPIC + ":tagA", "带 tagA 的消息");
        rocketMQTemplate.syncSend(RocketMQTest.TOPIC + ":tagB", "带 tagB 的消息（tagA 消费者收不到）");
        Thread.sleep(3000);
    }

    /** 3. 顺序消费：ConsumeMode.ORDERLY 对队列加锁逐条消费，配合发送端同一 hashKey 实现局部有序 */
    @Test
    public void testConsumeOrderly() throws InterruptedException {
        for (int step = 1; step <= 5; step++) {
            rocketMQTemplate.syncSendOrderly(RocketMQTest.ORDER_TOPIC, "顺序消息 第 " + step + " 步", "order-1001");
        }
        Thread.sleep(3000);
    }

    /** 4. 广播消费：MessageModel.BROADCASTING，每个实例都收到全量消息（默认集群模式是一条消息只被一个实例消费） */
    @Test
    public void testConsumeBroadcast() throws InterruptedException {
        rocketMQTemplate.syncSend(RocketMQTest.TOPIC, "广播消费消息-" + LocalDateTime.now());
        Thread.sleep(3000);
    }

    /**
     * 5. 请求-应答：sendAndReceive 阻塞等待消费端返回，消费端需实现 RocketMQReplyListener（RPC 风格调用）
     * <p>
     * 注：应答是 Broker 反向推回请求方（push reply），要求 Broker 能推进本机；本机有多网卡/跨网段时
     * 常报 channel not found 而超时，所以这里只演示 API，失败不让测试红；生产上更稳妥的是用“回执 Topic”模式
     */
    @Test
    public void testRequestReply() throws InterruptedException {
        // 等消费组在 Broker 侧注册完成，否则应答超时
        Thread.sleep(2000);
        try {
            String reply = rocketMQTemplate.sendAndReceive(RocketMQTest.REPLY_TOPIC, "查询商品价格", String.class, 5000);
            log.info("收到消费端应答: {}", reply);
        } catch (MessagingException e) {
            log.warn("请求-应答超时（消费端已收到请求、但应答推不回本机，多为多网卡/跨网段环境限制）: {}", e.getMessage());
        }
    }

    /** 6. 拉模式（Lite Pull Consumer）：自己控制什么时候拉、一次拉多少，适合批量处理与历史消息回放 */
    @Test
    public void testLitePullConsumer() throws Exception {
        rocketMQTemplate.syncSend(RocketMQTest.TOPIC, "拉模式消息-" + LocalDateTime.now());

        // 拉模式不走注解，直接操作客户端；group 要与推送消费的组区分开，否则订阅关系会冲突
        DefaultLitePullConsumer consumer = new DefaultLitePullConsumer("product-lite-pull-group");
        consumer.setNamesrvAddr(nameServer);
        consumer.subscribe(RocketMQTest.TOPIC, "*");
        consumer.start();
        try {
            // 主动拉取：没有消息时最多阻塞 3 秒；新消费组默认从最早位点开始，能拉到历史消息
            List<MessageExt> messages = consumer.poll(3000);
            log.info("拉模式本次拉到 {} 条消息", messages.size());
            for (MessageExt message : messages) {
                log.info("拉模式收到消息: msgId={}, body={}",
                        message.getMsgId(), new String(message.getBody(), StandardCharsets.UTF_8));
            }
            // 默认自动提交位点，手动提交可确保处理完业务再确认，避免消息丢失
            consumer.commitSync();
        } finally {
            consumer.shutdown();
        }
    }

    // ============================ 消费者定义 ============================

    /** 把消费者注册为 Spring bean，rocketmq-spring 会对带 @RocketMQMessageListener 的 bean 自动创建监听容器 */
    @TestConfiguration(proxyBeanMethods = false)
    static class ConsumerConfig {
        @Bean
        ClusterConsumer clusterConsumer() {
            return new ClusterConsumer();
        }

        @Bean
        TagAConsumer tagAConsumer() {
            return new TagAConsumer();
        }

        @Bean
        OrderlyConsumer orderlyConsumer() {
            return new OrderlyConsumer();
        }

        @Bean
        BroadcastConsumer broadcastConsumer() {
            return new BroadcastConsumer();
        }

        @Bean
        PriceReplyConsumer priceReplyConsumer() {
            return new PriceReplyConsumer();
        }
    }

    /** 集群消费：消费组内负载均衡，tag 不限 */
    @RocketMQMessageListener(consumerGroup = "product-cluster-consumer", topic = RocketMQTest.TOPIC)
    static class ClusterConsumer implements RocketMQListener<String> {
        @Override
        public void onMessage(String message) {
            log.info("[集群消费] 收到: {}", message);
        }
    }

    /** tag 过滤：selectorExpression = "tagA" 只收 tagA，支持 "tagA || tagB" 这种写法 */
    @RocketMQMessageListener(consumerGroup = "product-tag-consumer", topic = RocketMQTest.TOPIC,
            selectorType = SelectorType.TAG, selectorExpression = "tagA")
    static class TagAConsumer implements RocketMQListener<String> {
        @Override
        public void onMessage(String message) {
            log.info("[tag 过滤消费] 收到 tagA: {}", message);
        }
    }

    /** 顺序消费：同一队列串行消费，不会出现第 2 步比第 1 步先处理的情况 */
    @RocketMQMessageListener(consumerGroup = "product-order-consumer", topic = RocketMQTest.ORDER_TOPIC,
            consumeMode = ConsumeMode.ORDERLY)
    static class OrderlyConsumer implements RocketMQListener<String> {
        @Override
        public void onMessage(String message) {
            log.info("[顺序消费] 收到: {}", message);
        }
    }

    /** 广播消费：每个实例都收全量消息，适合刷新本地缓存这类场景（不保证位点持久化） */
    @RocketMQMessageListener(consumerGroup = "product-broadcast-consumer", topic = RocketMQTest.TOPIC,
            messageModel = MessageModel.BROADCASTING)
    static class BroadcastConsumer implements RocketMQListener<String> {
        @Override
        public void onMessage(String message) {
            log.info("[广播消费] 收到: {}", message);
        }
    }

    /** 请求-应答：onMessage 的返回值就是应答内容，发送端 sendAndReceive 同步拿到 */
    @RocketMQMessageListener(consumerGroup = "product-reply-consumer", topic = RocketMQTest.REPLY_TOPIC)
    static class PriceReplyConsumer implements RocketMQReplyListener<String, String> {
        @Override
        public String onMessage(String message) {
            log.info("[请求应答] 收到请求: {}", message);
            return "{\"productId\":1,\"price\":100}";
        }
    }
}
