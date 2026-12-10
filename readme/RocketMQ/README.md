# RocketMQ

## 服务端（192.168.198.128）

| 端口 | 用途 |
| --- | --- |
| 9876 | NameServer，生产者/消费者先连它拿 Broker 路由 |
| 10911 | Broker 主端口，真正收发消息 |
| 10909 | Broker VIP 通道（= 10911 - 2），旧客户端默认走这里 |
| 10912 | Broker 主从同步（HA） |
| 8080 | Dashboard 控制台，浏览器看监控用，代码里不要连 |

Dashboard：`http://192.168.198.128:8080`

## RocketMQ的底层实现原理

RocketMQ由NameServer集群、Producer集群、Consumer集群、Broker集群组成，消息生产和消费的大致原理如下:
- 1.Broker在启动的时候向所有的NameServer注册，并保持长连接，每30s发送一次心跳
- 2.Producer在发送消息的时候从NameServer获取Broker服务器地址，根据负载均衡算法选择一台服务器来发送消息
- 3.Conusmer消费消息的时候同样从NameServer获取Broker地址，然后主动拉取消息来消费

![img](img.png)

![img](img_1.png)

![img](img_2.png)

## 客户端配置

依赖（`services/service-product/pom.xml`，2.3.x 起才支持 Spring Boot 3）：

```xml
<dependency>
    <groupId>org.apache.rocketmq</groupId>
    <artifactId>rocketmq-spring-boot-starter</artifactId>
    <version>2.3.1</version>
</dependency>
```

`application.yaml`：

```yaml
rocketmq:
  name-server: 192.168.198.128:9876 # 多个用分号隔开
  producer:
    group: service-product-producer # 生产者组：重试、事务回查都以组为单位
    send-message-timeout: 3000
```
