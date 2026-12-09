# 中间件部署说明（Docker Compose）

> MySQL / Nacos / Sentinel / Seata / Elasticsearch / Kibana 一体化本地开发环境
> 宿主机 IP：`192.168.198.128`（如本机 IP 变化，请全局替换该地址）

---

## 1. 组件概览

| 组件 | 镜像 | 版本 | 端口 | 说明 |
|---|---|---|---|---|
| MySQL | `mysql:8.0` | 8.0 | 3306 | 数据库，字符集 utf8mb4，时区 Asia/Shanghai |
| Nacos | `nacos/nacos-server:v2.4.3` | 2.4.3 | 8848 / 9848 | 注册中心 + 配置中心，standalone 模式，MySQL 存储 |
| Sentinel | `bladex/sentinel-dashboard:1.8.8` | 1.8.8 | 8858 | 流量控制控制台 |
| Seata | `apache/seata-server:2.3.0` | 2.3.0 | 8091 / 7091 | 分布式事务 TC 服务，MySQL 存储，注册到 Nacos |
| Elasticsearch | `middleware-elasticsearch:8.15.3`（基于 `elasticsearch:8.15.3` 构建） | 8.15.3 | 9200 | 搜索引擎，单节点模式，关闭 xpack 安全，堆内存 1g，内置 analysis-ik 中文分词插件 |
| Kibana | `kibana:8.15.3` | 8.15.3 | 5601 | ES 可视化控制台，中文界面，连接 `elasticsearch:9200` |

> 注意：Seata 官方镜像已从 `seataio/seata-server` 迁移为 `apache/seata-server`。
> Nacos 2.x 客户端除 8848 外还必须连通 9848（gRPC）端口。

---

## 2. 访问入口与账号

| 服务 | 地址 | 账号 / 密码 |
|---|---|---|
| Nacos 控制台 | http://192.168.198.128:8848/nacos | 默认未开启鉴权（可直接访问） |
| Sentinel 控制台 | http://192.168.198.128:8858 | `sentinel / sentinel` |
| Seata 控制台 | http://192.168.198.128:7091 | `seata / seata` |
| Seata TC 服务 | `192.168.198.128:8091` | 客户端通过 Nacos 自动发现 |
| MySQL | `192.168.198.128:3306` | `root / root` |
| Elasticsearch | http://192.168.198.128:9200 | 无鉴权（xpack.security 已关闭） |
| Kibana | http://192.168.198.128:5601 | 无登录页（随 ES 关闭 xpack 安全） |

### 数据库与业务账号

| 数据库 | 用途 | 表数量 | 业务账号 |
|---|---|---|---|
| `nacos_config` | Nacos 配置持久化 | 12 | `nacos / nacos` |
| `seata` | Seata 事务存储 | 5（global/branch/lock/distributed_lock/vgroup_table） | `seata / seata` |

- root 密码修改：改 `.env` 中 `MYSQL_ROOT_PASSWORD`（仅影响 root；业务账号固定在初始化 SQL 中）
- 业务账号在首次初始化时自动创建（见 `mysql/init/*.sql`）

---

## 3. 文件清单

```
middleware/
├── docker-compose.yml                    # 编排文件（6 个服务）
├── .env                                  # 版本 / 端口 / root 密码 / ES 堆大小
├── elasticsearch/
│   └── Dockerfile                        # 官方 ES 镜像 + analysis-ik 中文分词插件
├── mysql/init/
│   ├── 01-nacos-schema.sql               # Nacos 建表 + nacos 账号
│   └── 02-seata-schema.sql               # Seata 建表 + seata 账号
└── seata/
    ├── application.yml                   # Seata 服务端配置（DB 存储 + Nacos 注册）
    └── mysql-connector-j-8.0.33.jar      # Seata 镜像未内置，启动时注入 classpath
```

关键配置说明：

- **Nacos**：`MODE=standalone`，`SPRING_DATASOURCE_PLATFORM=mysql`，连接 `mysql:3306/nacos_config`，JVM 256m~512m
- **Seata**：`store.mode=db`（数据源 `seata` 库），`registry.type=nacos`（应用名 `seata-server`、组 `SEATA_GROUP`、集群 `default`），控制台端口 7091、TC 端口 8091
- **Seata 驱动注入**：compose 中覆盖了 entrypoint，将 `mysql-connector-j-8.0.33.jar` 追加到 classpath；升级 Seata 版本时注意保留该逻辑
- **Elasticsearch**：`discovery.type=single-node`，数据卷 `es-data`，端口仅暴露 9200（REST）；`ES_HEAP` 控制堆内存（默认 1g）；`bootstrap.memory_lock=true` 需要 `vm.max_map_count >= 262144`（本机已是 1048576）
- **ES 中文分词**：使用 `elasticsearch/Dockerfile` 基于官方镜像安装 [analysis-ik](https://github.com/infinilabs/analysis-ik)（安装包来自 `get.infini.cloud`，版本号取 `ES_VERSION`，需与 ES 版本一致）；compose 中 `elasticsearch` 服务改为 `build`。提供 `ik_smart` / `ik_max_word` 两种分词器
- **Kibana**：`ELASTICSEARCH_HOSTS=http://elasticsearch:9200`（走容器内网），`XPACK_SECURITY_ENABLED=false` 与 ES 关闭安全保持一致，避免登录页；`I18N_LOCALE=zh-CN` 中文界面
- **Docker 镜像加速**：已配置 `/etc/docker/daemon.json`，镜像源为 daocloud / 1ms.run / 轩辕 / 1panel / dockerproxy

---

## 4. 常用管理命令

```bash
cd /home/tikeyc/qoder-workspace/middleware

# 查看状态 / 日志
docker compose ps
docker compose logs -f nacos
docker compose logs -f seata
docker compose logs -f elasticsearch
docker compose logs -f kibana

# 启动 / 停止 / 重启
docker compose up -d                     # 全部启动
docker compose restart seata             # 重启单个服务
docker compose down                      # 停止（保留数据）
docker compose down -v                   # 停止并删除数据卷（会清空 MySQL 并重新执行初始化 SQL）

# 进入 MySQL
docker exec -it middleware-mysql mysql -uroot -proot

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

### Elasticsearch

```yaml
spring:
  elasticsearch:
    uris: http://192.168.198.128:9200
```

> 依赖：`spring-boot-starter-data-elasticsearch`（Spring Boot 3.x 对应客户端 8.x，与本环境 8.15.3 兼容）
> 当前关闭了安全认证，无需配置 username/password；若后续开启 xpack 安全，需改用 https 并配置证书校验

---

## 6. 注意事项

1. **首次初始化**：MySQL 的建库建表脚本只在数据卷为空时执行；修改初始化 SQL 后需 `docker compose down -v` 后重新启动才会生效（会清空数据）。
2. **跨机器访问**：Seata 向 Nacos 注册的是容器内网 IP（如 `172.18.0.x:8091`），宿主机上的应用可直接访问；**局域网其他机器**的应用无法直接连通该 IP，需将相关应用放入同一 docker 网络，或改用 host 网络 / 注册宿主机 IP。
3. **安全提醒**：当前 MySQL root、Sentinel、Seata 控制台均为默认弱口令，Nacos 未开启鉴权，Elasticsearch/Kibana 关闭了 xpack 安全，仅适合本地开发；对公网开放前请修改密码、开启 Nacos 鉴权和 ES/Kibana 安全认证。
4. **网络环境**：本机外网带宽受限（单连接约 60–90 KB/s），拉取大镜像较慢，已配置多镜像加速源并建议多镜像并行拉取。
5. **升级版本**：改 `.env` 中版本号后执行 `docker compose pull && docker compose up -d`；**升级 Elasticsearch 时需执行 `docker compose build elasticsearch`**（自定义镜像内含 IK 插件，插件版本随 `ES_VERSION` 自动匹配），再 `docker compose up -d elasticsearch`；升级 Seata 时需确认镜像内 classpath 与配置项（本项目已适配 `apache/seata-server` 与 `vgroup-table` 配置项）。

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

# 7. Elasticsearch 就绪（返回 200 和版本信息）
curl -s http://127.0.0.1:9200/ | grep number
# 8. 集群状态（期望 status 为 green 或 yellow）
curl -s "http://127.0.0.1:9200/_cluster/health?pretty"

# 9. Kibana 就绪（期望 200，且 status.overall.level 为 available）
curl -s -o /dev/null -w "%{http_code}\n" http://127.0.0.1:5601/api/status

# 10. IK 分词器可用（使用 ik_smart 分析，期望返回「中华人民共和国 / 国歌」）
curl -s -X POST "http://127.0.0.1:9200/_analyze" -H "Content-Type: application/json" \
  -d '{"analyzer":"ik_smart","text":"中华人民共和国国歌"}'
```
