# 中间件部署说明（Docker Compose）

> Redis / MySQL / Nacos / Sentinel / Seata / XXL-JOB / Elasticsearch / Kibana / RocketMQ 一体化本地开发环境
> 宿主机 IP：`192.168.198.128`（如本机 IP 变化，请全局替换该地址）

---

## 1. 组件概览

| 组件 | 镜像 | 版本 | 端口 | 说明 |
|---|---|---|---|---|
| MySQL | `mysql:8.0` | 8.0 | 3306 | 数据库，字符集 utf8mb4，时区 Asia/Shanghai |
| Redis（主） | `redis/redis-stack-server:7.2.0-v18` | 7.2 | 6379 | 缓存 / 分布式锁 / 轻量消息队列，支持 RediSearch（向量检索）/ RedisJSON，AOF 持久化，密码 `123456` |
| Redis（从） | `redis/redis-stack-server:7.2.0-v18` | 7.2 | 6380 | 从节点，`replicaof` 主节点，默认只读，AOF 持久化，密码 `123456` |
| Nacos | `nacos/nacos-server:v2.4.3` | 2.4.3 | 8848 / 9848 | 注册中心 + 配置中心，standalone 模式，MySQL 存储 |
| Sentinel | `bladex/sentinel-dashboard:1.8.8` | 1.8.8 | 8858 | 流量控制控制台 |
| Seata | `apache/seata-server:2.3.0` | 2.3.0 | 8091 / 7091 | 分布式事务 TC 服务，MySQL 存储，注册到 Nacos |
| XXL-JOB | `xuxueli/xxl-job-admin:2.4.2` | 2.4.2 | 8081 | 分布式任务调度中心，数据存 MySQL `xxl_job` 库，访问路径 `/xxl-job-admin` |
| Elasticsearch | `middleware-elasticsearch:8.15.3`（基于 `elasticsearch:8.15.3` 构建） | 8.15.3 | 9200 | 搜索引擎，单节点模式，关闭 xpack 安全，堆内存 1g，内置 analysis-ik 中文分词插件 |
| Kibana | `kibana:8.15.3` | 8.15.3 | 5601 | ES 可视化控制台，中文界面，连接 `elasticsearch:9200` |
| RocketMQ NameServer | `apache/rocketmq:5.3.2` | 5.3.2 | 9876 | 路由注册中心，堆内存 256m |
| RocketMQ Broker | `apache/rocketmq:5.3.2` | 5.3.2 | 10911 / 10909 / 10912 | 单机 ASYNC_MASTER，堆内存 512m，开启自动建 Topic |
| RocketMQ Dashboard | `apacherocketmq/rocketmq-dashboard:1.0.0` | 1.0.0 | 8080 | 控制台（主题/消费者/消息查询），堆内存 256m |

> 注意：Seata 官方镜像已从 `seataio/seata-server` 迁移为 `apache/seata-server`。
> Nacos 2.x 客户端除 8848 外还必须连通 9848（gRPC）端口。
> RocketMQ 客户端只连 NameServer（9876），Broker 端口 10911 由客户端从 NameServer 获取后直连。

---

## 2. 访问入口与账号

| 服务 | 地址 | 账号 / 密码 |
|---|---|---|
| Nacos 控制台 | http://192.168.198.128:8848/nacos | 默认未开启鉴权（可直接访问） |
| Sentinel 控制台 | http://192.168.198.128:8858 | `sentinel / sentinel` |
| Seata 控制台 | http://192.168.198.128:7091 | `seata / seata` |
| Seata TC 服务 | `192.168.198.128:8091` | 客户端通过 Nacos 自动发现 |
| XXL-JOB 控制台 | http://192.168.198.128:8081/xxl-job-admin | `admin / 123456` |
| MySQL | `192.168.198.128:3306` | `root / root` |
| Redis | `192.168.198.128:6379` | 密码 `123456`（`requirepass`） |
| Redis 从节点 | `192.168.198.128:6380` | 密码 `123456`，只读（写操作请连主节点） |
| Elasticsearch | http://192.168.198.128:9200 | 无鉴权（xpack.security 已关闭） |
| Kibana | http://192.168.198.128:5601 | 无登录页（随 ES 关闭 xpack 安全） |
| RocketMQ Dashboard | http://192.168.198.128:8080 | 无登录 |
| RocketMQ 客户端接入 | `192.168.198.128:9876`（NameServer） | - |

### 数据库与业务账号

| 数据库 | 用途 | 表数量 | 业务账号 |
|---|---|---|---|
| `nacos_config` | Nacos 配置持久化 | 12 | `nacos / nacos` |
| `seata` | Seata 事务存储 | 5（global/branch/lock/distributed_lock/vgroup_table） | `seata / seata` |
| `xxl_job` | XXL-JOB 调度中心 | 8 | `root / root`（随 `MYSQL_ROOT_PASSWORD`） |

- root 密码修改：改 `.env` 中 `MYSQL_ROOT_PASSWORD`（仅影响 root；业务账号固定在初始化 SQL 中）
- 业务账号在首次初始化时自动创建（见 `mysql/init/*.sql`）

---

## 3. 文件清单

```
middleware/
├── docker-compose.yml                    # 编排文件（13 个服务，含一次性卷初始化）
├── .env                                  # 版本 / 端口 / root 密码 / 各服务堆大小
├── elasticsearch/
│   └── Dockerfile                        # 官方 ES 镜像 + analysis-ik 中文分词插件
├── mysql/init/
│   ├── 01-nacos-schema.sql               # Nacos 建表 + nacos 账号
│   ├── 02-seata-schema.sql               # Seata 建表 + seata 账号
│   └── 03-xxl-job-schema.sql             # XXL-JOB 建库建表（官方 2.4.2 脚本）
├── redis/
│   ├── redis.conf                        # 主节点配置（AOF 持久化 / 密码 / 自动重写）
│   └── redis-slave.conf                  # 从节点配置（replicaof 主节点 / masterauth）
├── rocketmq/
│   └── broker.conf                       # Broker 配置（brokerIP1 / 自动建 Topic）
└── seata/
    ├── application.yml                   # Seata 服务端配置（DB 存储 + Nacos 注册）
    └── mysql-connector-j-8.0.33.jar      # Seata 镜像未内置，启动时注入 classpath
```

关键配置说明：

- **Nacos**：`MODE=standalone`，`SPRING_DATASOURCE_PLATFORM=mysql`，连接 `mysql:3306/nacos_config`，JVM 256m~512m
- **Redis**：`redis/redis-stack-server:7.2.0-v18`（版本由 `.env` 的 `REDIS_STACK_VERSION` 控制），配置来自 `redis/redis.conf`（`appendonly yes` AOF 持久化，数据存 `redis-data` 卷；`auto-aof-rewrite-percentage 100` + `auto-aof-rewrite-min-size 64mb` 开启自动重写；`requirepass 123456` 开启密码认证，客户端需先 `AUTH`；通过 `loadmodule` 加载 `rediscompat` / `redisearch` / `rejson`，支持 RediSearch 向量索引与 RedisJSON）
- **Redis 从节点**：`redis-slave` 同样使用 `redis/redis-stack-server:7.2.0-v18` 并在 `redis-slave.conf` 中显式加载相同模块，通过 `replicaof redis 6379` + `masterauth 123456` 复制主节点，默认只读，数据存 `redis-slave-data` 卷；对外端口 6380（容器内仍为 6379）
- **Seata**：`store.mode=db`（数据源 `seata` 库），`registry.type=nacos`（应用名 `seata-server`、组 `SEATA_GROUP`、集群 `default`），控制台端口 7091、TC 端口 8091
- **Seata 驱动注入**：compose 中覆盖了 entrypoint，将 `mysql-connector-j-8.0.33.jar` 追加到 classpath；升级 Seata 版本时注意保留该逻辑
- **XXL-JOB**：官方镜像入口为 `java -jar app.jar ${PARAMS}`，数据源与 `--xxl.job.accessToken` 全部经 `PARAMS` 注入，连接 `mysql:3306/xxl_job`；接入令牌在 `.env` 的 `XXL_JOB_ACCESS_TOKEN` 修改，**执行器侧 `xxl.job.accessToken` 必须与其一致**；堆内存通过 `JAVA_TOOL_OPTIONS` 控制（默认 512m）；控制台访问路径固定为 `/xxl-job-admin`，默认账号 `admin / 123456`（登录后请改密码）
- **Elasticsearch**：`discovery.type=single-node`，数据卷 `es-data`，端口仅暴露 9200（REST）；`ES_HEAP` 控制堆内存（默认 1g）；`bootstrap.memory_lock=true` 需要 `vm.max_map_count >= 262144`（本机已是 1048576）
- **ES 中文分词**：使用 `elasticsearch/Dockerfile` 基于官方镜像安装 [analysis-ik](https://github.com/infinilabs/analysis-ik)（安装包来自 `get.infini.cloud`，版本号取 `ES_VERSION`，需与 ES 版本一致）；compose 中 `elasticsearch` 服务改为 `build`。提供 `ik_smart` / `ik_max_word` 两种分词器
- **Kibana**：`ELASTICSEARCH_HOSTS=http://elasticsearch:9200`（走容器内网），`XPACK_SECURITY_ENABLED=false` 与 ES 关闭安全保持一致，避免登录页；`I18N_LOCALE=zh-CN` 中文界面
- **RocketMQ**：NameServer standalone；Broker 单机 `ASYNC_MASTER + ASYNC_FLUSH`，`brokerIP1=192.168.198.128`（**宿主机 IP 变化时需同步修改 `rocketmq/broker.conf`**，否则客户端拿到容器内网 IP 无法连接）；`autoCreateTopicEnable=true` 方便本地开发自动建 Topic；NameServer/Broker 通过 `JAVA_OPT_EXT`、Dashboard 通过 `JAVA_OPTS` 控制堆内存，默认 256m/512m/256m（**必须同时覆盖 `-Xmn`**，镜像默认 `-Xmn512M/1g` 大于覆盖后的堆会启动失败）；消息数据存于 `rocketmq-store` 卷，保留 48 小时
- **RocketMQ 卷初始化**：`rocketmq-volume-init` 是一次性服务（`user: root`），将 `rocketmq-store` / 两个日志卷 `chown` 给 uid 3000（镜像以 `rocketmq` 用户运行，空命名卷默认 root 属主会导致 Broker 启动即崩溃），NameServer/Broker 通过 `depends_on: service_completed_successfully` 等它完成后再启动
- **RocketMQ Dashboard**：环境变量注入 `-Drocketmq.namesrv.addr=rocketmq-namesrv:9876`，并关闭 VIP Channel（`sendMessageWithVIPChannel=false`），客户端统一走 10911
- **Docker 镜像加速**：已配置 `/etc/docker/daemon.json`，镜像源为 daocloud / 1ms.run / 轩辕 / 1panel / dockerproxy

---

## 4. 常用管理命令

```bash
cd /home/tikeyc/qoder-workspace/middleware

# 查看状态 / 日志
docker compose ps
docker compose logs -f redis
docker compose logs -f redis-slave
docker compose logs -f nacos
docker compose logs -f seata
docker compose logs -f xxl-job-admin
docker compose logs -f elasticsearch
docker compose logs -f kibana
docker compose logs -f rocketmq-namesrv
docker compose logs -f rocketmq-broker
docker compose logs -f rocketmq-dashboard

# 启动 / 停止 / 重启
docker compose up -d                     # 全部启动
docker compose restart seata             # 重启单个服务
docker compose down                      # 停止（保留数据）
docker compose down -v                   # 停止并删除数据卷（会清空 MySQL 并重新执行初始化 SQL）

# 进入 MySQL
docker exec -it middleware-mysql mysql -uroot -proot

# 进入 Redis 命令行
docker exec -it middleware-redis redis-cli -a 123456

# RocketMQ 管理命令（mqadmin）
docker exec middleware-rocketmq-broker sh mqadmin clusterList -n rocketmq-namesrv:9876
docker exec middleware-rocketmq-broker sh mqadmin topicList -n rocketmq-namesrv:9876
docker exec middleware-rocketmq-broker sh mqadmin sendMessage -n rocketmq-namesrv:9876 -t TestTopic -p "hello rocketmq"
# 消费消息验证收发链路（-c 为队列数，单机 8 队列）
docker exec middleware-rocketmq-broker sh mqadmin consumeMessage -n rocketmq-namesrv:9876 -t TestTopic -c 8

# 验证 Nacos 中 Seata 注册情况
curl "http://127.0.0.1:8848/nacos/v1/ns/instance/list?serviceName=seata-server&groupName=SEATA_GROUP"
```

> 若当前会话不在 docker 组，命令前加 `sudo`，或执行 `newgrp docker`。

---

## 5. 应用接入配置示例（Spring Cloud Alibaba）

### Nacos 注册 / 配置中心

```yaml
spring:
  cloud:
    nacos:
      server-addr: 192.168.198.128:8848
      # 当前未开启鉴权，无需 username/password
```

> 依赖（以 2023.x 版本系为例）：`spring-cloud-starter-alibaba-nacos-discovery`、`spring-cloud-starter-alibaba-nacos-config`
> 注意：Nacos 2.x 客户端需同时能连通 8848 与 9848 端口。

### Sentinel

```yaml
spring:
  cloud:
    sentinel:
      transport:
        dashboard: 192.168.198.128:8858
        port: 8719        # 客户端本地与控制台通信端口
```

> 依赖：`spring-cloud-starter-alibaba-sentinel`

### Seata 客户端

```yaml
seata:
  enabled: true
  application-id: ${spring.application.name}
  tx-service-group: default_tx_group
  service:
    vgroup-mapping:
      default_tx_group: default     # 与服务端集群 default 对应
  registry:
    type: nacos
    nacos:
      server-addr: 192.168.198.128:8848
      application: seata-server
      group: SEATA_GROUP
      cluster: default
  config:
    type: file                     # 服务端使用 file 配置，不需要配置中心
```

> 依赖：`spring-cloud-starter-alibaba-seata`（或 `io.seata:seata-spring-boot-starter`，版本与 2.3.0 服务端匹配）
> 业务库中需为每个参与事务的库准备 `undo_log` 表

### XXL-JOB 执行器

```yaml
xxl:
  job:
    admin:
      addresses: http://192.168.198.128:8081/xxl-job-admin   # 调度中心地址
    accessToken: xxl_job_access_token                        # 与 .env 中 XXL_JOB_ACCESS_TOKEN 一致
    executor:
      appname: my-executor            # 需先在控制台「执行器管理」中新增同名执行器
      address: ""
      ip: ""
      port: 9999                      # 执行器内嵌 HTTP 端口，被调度中心回调
      logpath: ./logs/xxl-job
      logretentiondays: 30
```

> 依赖：`com.xuxueli:xxl-job-core:2.4.2`（与服务端版本一致）
> 执行器以 SDK 形式嵌入业务应用，无需单独部署；启动后自动注册到调度中心，可在「执行器管理」看到在线机器

### Elasticsearch

```yaml
spring:
  elasticsearch:
    uris: http://192.168.198.128:9200
```

> 依赖：`spring-boot-starter-data-elasticsearch`（Spring Boot 3.x 对应客户端 8.x，与本环境 8.15.3 兼容）
> 当前关闭了安全认证，无需配置 username/password；若后续开启 xpack 安全，需改用 https 并配置证书校验

### RocketMQ

```yaml
rocketmq:
  name-server: 192.168.198.128:9876
  producer:
    group: my-producer-group
```

> 依赖：`org.apache.rocketmq:rocketmq-spring-boot-starter:2.3.3`（与 5.3.2 服务端协议兼容；也可用 5.x 原生客户端 `rocketmq-client-java`）
> 消费端需自行实现 `RocketMQListener` 并标注 `@RocketMQMessageListener(topic = "...", consumerGroup = "...")`
> Broker 已开启自动建 Topic，发送时指定新 Topic 即可；生产环境建议在控制台或 `mqadmin updateTopic` 预建并配置队列数

---

## 6. 注意事项

1. **首次初始化**：MySQL 的建库建表脚本只在数据卷为空时执行；修改初始化 SQL 后需 `docker compose down -v` 后重新启动才会生效（会清空数据）。
2. **跨机器访问**：Seata 向 Nacos 注册的是容器内网 IP（如 `172.18.0.x:8091`），宿主机上的应用可直接访问；**局域网其他机器**的应用无法直接连通该 IP，需将相关应用放入同一 docker 网络，或改用 host 网络 / 注册宿主机 IP。
3. **安全提醒**：当前 MySQL root、Sentinel、Seata 控制台均为默认弱口令，Nacos 未开启鉴权，Elasticsearch/Kibana 关闭了 xpack 安全，Redis 使用弱口令 `123456`，仅适合本地开发；对公网开放前请修改密码、开启 Nacos 鉴权和 ES/Kibana 安全认证，并为 Redis 更换强密码/配置 ACL。
4. **网络环境**：本机外网带宽受限（单连接约 60–90 KB/s），拉取大镜像较慢，已配置多镜像加速源并建议多镜像并行拉取。
5. **升级版本**：改 `.env` 中版本号后执行 `docker compose pull && docker compose up -d`（RocketMQ 升级时注意确认新版镜像脚本仍支持 `JAVA_OPT_EXT` 覆盖堆参数，默认堆为 8g，内存不足会启动失败）；**升级 Elasticsearch 时需执行 `docker compose build elasticsearch`**（自定义镜像内含 IK 插件，插件版本随 `ES_VERSION` 自动匹配），再 `docker compose up -d elasticsearch`；升级 Seata 时需确认镜像内 classpath 与配置项（本项目已适配 `apache/seata-server` 与 `vgroup-table` 配置项）。

---

## 7. 快速自检

```bash
# 1. MySQL 就绪
docker exec middleware-mysql mysql -uroot -proot -e "SELECT 1"

# 2. Nacos 控制台可访问（期望 200）
curl -s -o /dev/null -w "%{http_code}\n" http://127.0.0.1:8848/nacos/

# 3. Nacos 已加载外部存储（日志出现 "use external storage"）
docker logs middleware-nacos 2>&1 | grep -i "external storage"

# 4. Sentinel 控制台可访问（期望 200）
curl -s -o /dev/null -w "%{http_code}\n" http://127.0.0.1:8858/

# 5. Seata 控制台可访问（期望 200）
curl -s -o /dev/null -w "%{http_code}\n" http://127.0.0.1:7091/

# 6. Seata 已注册进 Nacos（返回 SEATA_GROUP@@seata-server 及实例）
curl -s "http://127.0.0.1:8848/nacos/v1/ns/instance/list?serviceName=seata-server&groupName=SEATA_GROUP"

# 6.1 XXL-JOB 控制台可访问（期望 302 跳转到登录页）
curl -s -o /dev/null -w "%{http_code}\n" http://127.0.0.1:8081/xxl-job-admin/

# 7. Elasticsearch 就绪（返回 200 和版本信息）
curl -s http://127.0.0.1:9200/ | grep number
# 8. 集群状态（期望 status 为 green 或 yellow）
curl -s "http://127.0.0.1:9200/_cluster/health?pretty"

# 9. Kibana 就绪（期望 200，且 status.overall.level 为 available）
curl -s -o /dev/null -w "%{http_code}\n" http://127.0.0.1:5601/api/status

# 10. IK 分词器可用（使用 ik_smart 分析，期望返回「中华人民共和国 / 国歌」）
curl -s -X POST "http://127.0.0.1:9200/_analyze" -H "Content-Type: application/json" \
  -d '{"analyzer":"ik_smart","text":"中华人民共和国国歌"}'

# 11. RocketMQ 集群正常（期望出现 broker-a / DefaultCluster，且 broker 地址为 192.168.198.128:10911）
docker exec middleware-rocketmq-broker sh mqadmin clusterList -n rocketmq-namesrv:9876

# 12. RocketMQ 收发链路验证（发送并消费一条消息，期望输出 BODY: hello rocketmq）
docker exec middleware-rocketmq-broker sh mqadmin sendMessage -n rocketmq-namesrv:9876 -t TestTopic -p "hello rocketmq"
docker exec middleware-rocketmq-broker sh mqadmin consumeMessage -n rocketmq-namesrv:9876 -t TestTopic -c 8

# 13. RocketMQ Dashboard 可访问（期望 200）
curl -s -o /dev/null -w "%{http_code}\n" http://127.0.0.1:8080/

# 14. Redis 就绪（期望 PONG，且 set/get 返回 hello；未认证时应返回 NOAUTH）
docker exec middleware-redis redis-cli -a 123456 --no-auth-warning ping
docker exec middleware-redis redis-cli -a 123456 --no-auth-warning set test:key hello
docker exec middleware-redis redis-cli -a 123456 --no-auth-warning get test:key

# 15. Redis 主从复制正常（主节点期望 connected_slaves:1，从节点期望 role:slave、master_link_status:up）
docker exec middleware-redis redis-cli -a 123456 --no-auth-warning info replication | grep -E 'role|connected_slaves'
docker exec middleware-redis-slave redis-cli -a 123456 --no-auth-warning info replication | grep -E 'role|master_link_status'

# 16. Redis Stack 模块与向量检索可用（期望 MODULE LIST 含 search/ReJSON，FT._LIST 含 idx:vec_demo）
docker exec middleware-redis redis-cli -a 123456 --no-auth-warning MODULE LIST | grep -E 'search|ReJSON'
docker exec middleware-redis redis-cli -a 123456 --no-auth-warning JSON.SET doc:demo '$' '{"text":"hello","vec":[0.1,0.2,0.3]}'
docker exec middleware-redis redis-cli -a 123456 --no-auth-warning FT.CREATE idx:vec_demo ON JSON PREFIX 1 doc: SCHEMA '$.text' AS text TEXT '$.vec' AS vec VECTOR HNSW 6 TYPE FLOAT32 DIM 3 DISTANCE_METRIC L2
docker exec middleware-redis redis-cli -a 123456 --no-auth-warning FT.SEARCH idx:vec_demo '*'
docker exec middleware-redis-slave redis-cli -a 123456 --no-auth-warning FT._LIST
```
