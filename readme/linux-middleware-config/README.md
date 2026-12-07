# 中间件部署说明（Docker Compose）

> MySQL / Nacos / Sentinel / Seata 一体化本地开发环境
> 宿主机 IP：`192.168.198.128`（如本机 IP 变化，请全局替换该地址）

---

## 1. 组件概览

| 组件 | 镜像 | 版本 | 端口 | 说明 |
|---|---|---|---|---|
| MySQL | `mysql:8.0` | 8.0 | 3306 | 数据库，字符集 utf8mb4，时区 Asia/Shanghai |
| Nacos | `nacos/nacos-server:v2.4.3` | 2.4.3 | 8848 / 9848 | 注册中心 + 配置中心，standalone 模式，MySQL 存储 |
| Sentinel | `bladex/sentinel-dashboard:1.8.8` | 1.8.8 | 8858 | 流量控制控制台 |
| Seata | `apache/seata-server:2.3.0` | 2.3.0 | 8091 / 7091 | 分布式事务 TC 服务，MySQL 存储，注册到 Nacos |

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
├── docker-compose.yml                    # 编排文件（4 个服务）
├── .env                                  # 版本 / 端口 / root 密码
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
- **Docker 镜像加速**：已配置 `/etc/docker/daemon.json`，镜像源为 daocloud / 1ms.run / 轩辕 / 1panel / dockerproxy

---

## 4. 常用管理命令

```bash
cd /home/tikeyc/qoder-workspace/middleware

# 查看状态 / 日志
docker compose ps
docker compose logs -f nacos
docker compose logs -f seata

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

---

## 6. 注意事项

1. **首次初始化**：MySQL 的建库建表脚本只在数据卷为空时执行；修改初始化 SQL 后需 `docker compose down -v` 后重新启动才会生效（会清空数据）。
2. **跨机器访问**：Seata 向 Nacos 注册的是容器内网 IP（如 `172.18.0.x:8091`），宿主机上的应用可直接访问；**局域网其他机器**的应用无法直接连通该 IP，需将相关应用放入同一 docker 网络，或改用 host 网络 / 注册宿主机 IP。
3. **安全提醒**：当前 MySQL root、Sentinel、Seata 控制台均为默认弱口令，Nacos 未开启鉴权，仅适合本地开发；对公网开放前请修改密码并开启 Nacos 鉴权。
4. **网络环境**：本机外网带宽受限（单连接约 60–90 KB/s），拉取大镜像较慢，已配置多镜像加速源并建议多镜像并行拉取。
5. **升级版本**：改 `.env` 中版本号后执行 `docker compose pull && docker compose up -d`；升级 Seata 时需确认镜像内 classpath 与配置项（本项目已适配 `apache/seata-server` 与 `vgroup-table` 配置项）。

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
```
