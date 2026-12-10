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
