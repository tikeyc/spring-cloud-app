# Spring Cloud Alibaba 工程开发总结

## 图文资料快速跳转

| 主题 | 说明 | 跳转 |
| --- | --- | --- |
| Linux服务配置 | Docker启动必要服务 | [readme/linux-middleware-config](readme/linux-middleware-config/README.md) |
| Gateway 网关 | 路由 / 过滤器配置与网关调用效果 | [readme/gateway](readme/gateway/README.md) |
| Nacos | 注册中心与配置中心控制台截图 | [readme/nacos](readme/nacos/README.md) |
| OpenFeign | 声明式调用示例截图 | [readme/OpenFeign](readme/OpenFeign/README.md) |
| Seata | 二阶提交协议、TC 控制台与回滚效果 | [readme/seata](readme/seata/README.md) |
| Sentinel | 流控、热点、熔断降级规则截图 | [readme/sentinel](readme/sentinel/README.md) |

---

## 0. 约定、版本与技术栈

### 0.1 命名约定

全文使用如下占位符，请替换为你自己的环境：

| 占位符 | 含义 | 本文示例值 |
| --- | --- | --- |
| `SERVER_IP` | 远程 Linux 服务器公网/内网 IP | `192.168.198.128` |
| `SERVER_IP` 或主机名 | 仓库中用 `192.168.198.128` 指代该服务器(为了直观，统一直接写 IP) | `192.168.198.128` |


### 0.2 版本矩阵

| 组件 | 版本 | 说明 |
| --- | --- | --- |
| JDK | 21 | 业务服务编译运行；中间件服务器建议 JDK 17+ |
| Spring Boot | 3.3.4 | 根 pom `parent` |
| Spring Cloud | 2023.0.3 | `spring-cloud-dependencies` |
| Spring Cloud Alibaba | 2023.0.3.2 | `spring-cloud-alibaba-dependencies` |
| Nacos Server | 2.3.x | 与客户端 2.3.2 对齐 |
| Sentinel Dashboard | 1.8.8 | 与服务端 starter 版本对齐 |
| Seata Server | 2.x（建议 2.0.0） | 与本套 starter 依赖版本一致 |
| MySQL | 8.x | 业务库 + Seata 存储库 |
| MyBatis Spring Boot Starter | 3.0.4 | 适配 Spring Boot 3 |
| Maven | 3.9+ | 多模块聚合构建 |

> 注意：Spring Boot 3.x 要求 JDK 17+，本仓库使用 JDK 21。Seata 2.x 的注解包已从 `io.seata` 迁移到 `org.apache.seata`，代码里 `import org.apache.seata.spring.annotation.GlobalTransactional;` 即为 2.x。

### 0.3 端口规划

**远程 Linux 服务器上的中间件：**

| 组件 | 端口 | 用途 |
| --- | --- | --- |
| MySQL | 3306 | 业务库 order_db / storage_db / account_db，可选 seata 库 |
| Nacos | 8848 | HTTP 控制台 / OpenAPI |
| Nacos | 9848 | 2.x 客户端 gRPC（= 8848 + 1000） |
| Nacos | 9849 | 2.x 集群 gRPC（= 8848 + 1001） |
| Sentinel Dashboard | 8858 | 控制台 |
| Seata Server | 8091 | TC 的 RPC 端口（TM/RM 连接用） |
| Seata Server | 7091 | 2.x 控制台（HTTP，**不是** RPC 端口） |

**本地业务服务：**

| 服务 | 端口 | 说明 |
| --- | --- | --- |
| gateway | 80 | 网关 |
| service-order | 8000 | 订单服务（Feign / Sentinel 演示） |
| service-product | 9000 | 商品服务 |
| seata-account | 11000 | 账户服务（RM） |
| seata-business | 12000 | 业务入口（TM，`@GlobalTransactional`） |
| seata-order | 13000 | 订单服务（RM） |
| seata-storage | 14000 | 库存服务（RM） |

**Sentinel 客户端端口：** 默认 8719（被占用会自动 +1）。Dashboard 下发的规则依赖 dashboard 能反连到 `业务服务所在机器:8719`，同局域网内一般没问题。

### 0.4 整体架构

```text
                         ┌──────────────────────── 远程 Linux 服务器 ────────────────────────┐
                         │  MySQL:3306   Nacos:8848/9848/9849                               │
                         │  Sentinel Dashboard:8858   Seata Server:8091(RPC)/7091(控制台)   │
                         └───────────────────────────────┬──────────────────────────────────┘
                                                         │ 注册 / 配置 / 规则 / 事务
 ┌────────────────────────── 本地开发机 ──────────────────┼──────────────────────────────────┐
 │                                                        │                                  │
 │   浏览器 ──► gateway:80 ──► service-order:8000 ──Feign──► service-product:9000            │
 │                    │                                                                     │
 │                    └──► seata-business:12000 ──Feign──► seata-storage:14000              │
 │                                              └──Feign──► seata-order:13000 ──Feign──► seata-account:11000
 │                                                                                          │
 └──────────────────────────────────────────────────────────────────────────────────────────┘
```

### 0.5 模块划分

```text
spring-cloud-app
├── pom.xml                 # 聚合父工程，统一版本管理
├── model                   # 公共模块：共享实体 + 统一响应体
├── services                # 业务服务聚合
│   ├── service-order       # 订单服务（8000）
│   ├── service-product     # 商品服务（9000）
│   ├── seata-business      # 分布式事务入口（12000）
│   ├── seata-order         # 订单（13000）
│   ├── seata-account       # 账户（11000）
│   └── seata-storage       # 库存（14000）
└── gateway                 # 网关（80）
```

---

## 1. 远程 Linux 中间件部署

> 以下命令以 CentOS/RHEL 系（`firewalld`）为例，Ubuntu/Debian 用 `ufw` 即可。云服务器还需在**安全组**放行同样的端口。

### 1.1 基础准备

```bash
# 安装 JDK 17（Nacos / Seata 运行需要）
sudo dnf install -y java-17-openjdk java-17-openjdk-devel
java -version

# 创建统一安装目录
sudo mkdir -p /opt/middleware
```

放行端口（firewalld）：

```bash
for p in 3306 8848 9848 9849 8858 8091 7091; do
  sudo firewall-cmd --permanent --add-port=${p}/tcp
done
sudo firewall-cmd --reload
sudo firewall-cmd --list-ports
```

Ubuntu 用 `ufw`：

```bash
sudo ufw allow 3306/tcp
sudo ufw allow 8848/tcp
sudo ufw allow 9848/tcp
sudo ufw allow 9849/tcp
sudo ufw allow 8858/tcp
sudo ufw allow 8091/tcp
sudo ufw allow 7091/tcp
sudo ufw reload
```

### 1.2 MySQL 8

```bash
# CentOS/RHEL
sudo dnf install -y mysql-server
sudo systemctl enable --now mysqld
# Ubuntu
# sudo apt install -y mysql-server && sudo systemctl enable --now mysql

sudo mysql_secure_installation
```

允许远程访问（`/etc/my.cnf` 或 `/etc/mysql/mysql.conf.d/mysqld.cnf`）：

```ini
[mysqld]
bind-address = 0.0.0.0
character-set-server = utf8mb4
```

```bash
sudo systemctl restart mysqld
```

创建账号并授权：

```sql
CREATE USER 'app'@'%' IDENTIFIED BY 'App@123456';
GRANT ALL PRIVILEGES ON `order_db`.*   TO 'app'@'%';
GRANT ALL PRIVILEGES ON `storage_db`.* TO 'app'@'%';
GRANT ALL PRIVILEGES ON `account_db`.* TO 'app'@'%';
GRANT ALL PRIVILEGES ON `seata`.*      TO 'app'@'%';
FLUSH PRIVILEGES;
```

本地验证远程连通（在开发机执行）：

```bash
mysql -h 192.168.198.128 -P 3306 -u app -p
```

> MySQL 8 默认 `caching_sha2_password` 认证，JDBC URL 里加 `allowPublicKeyRetrieval=true&useSSL=false` 可避免 `Public Key Retrieval is not allowed`。

### 1.3 Nacos Server

1) 下载并解压（版本与客户端 2.3.2 对齐）：

```bash
cd /opt/middleware
sudo wget https://github.com/alibaba/nacos/releases/download/2.3.2/nacos-server-2.3.2.tar.gz
sudo tar -zxvf nacos-server-2.3.2.tar.gz
```

2) 单机启动：

```bash
cd /opt/middleware/nacos
sudo bash bin/startup.sh -m standalone
tail -f logs/start.out
```

3) 验证：

```bash
curl http://127.0.0.1:8848/nacos/v1/console/health/readiness
# 浏览器打开 http://192.168.198.128:8848/nacos ，默认 nacos/nacos
```

4) 用 systemd 托管（可选）：

```ini
# /etc/systemd/system/nacos.service
[Unit]
Description=Nacos Server
After=network.target

[Service]
Type=forking
ExecStart=/opt/middleware/nacos/bin/startup.sh -m standalone
ExecStop=/opt/middleware/nacos/bin/shutdown.sh
Restart=on-failure

[Install]
WantedBy=multi-user.target
```

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now nacos
```

> **关键坑**：Nacos 2.x 客户端还会连 `9848`（gRPC），只放行 8848 会出现“服务注册不上 / 配置拉取超时”。9849 用于集群，单机也建议一并放行。

#### 1.3.1 在 Nacos 控制台建命名空间

进入 `命名空间` → 新建，命名空间 **ID** 直接填 `dev` / `test` / `prod`：

| 命名空间名称 | 命名空间 ID |
| --- | --- |
| 开发环境 | `dev` |
| 测试环境 | `test` |
| 生产环境 | `prod` |

> 配置里的 `namespace` 用的是**命名空间 ID**，不是显示名。仓库里写成 `namespace: ${spring.profiles.active:dev}`，所以必须保证命名空间 ID 与 profile 名一致。

#### 1.3.2 在 Nacos 控制台建配置

`配置管理 → 配置列表`，切到对应命名空间后新增：

| Data ID | Group | 命名空间 | 内容示例 |
| --- | --- | --- | --- |
| `service-order.yaml` | `DEFAULT_GROUP` | dev | 见下方 |
| `common.yaml` | `order` | dev | `order.timeout: 3000` |
| `database.yaml` | `order` | dev | `order.database: mysql` |
| `service-product.yaml` | `DEFAULT_GROUP` | public | 见第 4 章说明 |

`service-order.yaml` 示例：

```yaml
order:
  timeout: 3000
  autoConfirm: true
  env: dev
  database: mysql
```

### 1.4 Sentinel Dashboard

```bash
cd /opt/middleware
sudo wget https://github.com/alibaba/Sentinel/releases/download/1.8.8/sentinel-dashboard-1.8.8.jar

sudo nohup java \
  -Dserver.port=8858 \
  -Dcsp.sentinel.dashboard.server=127.0.0.1:8858 \
  -Dproject.name=sentinel-dashboard \
  -jar sentinel-dashboard-1.8.8.jar > /opt/middleware/sentinel.log 2>&1 &
```

- 控制台：`http://192.168.198.128:8858`，默认账号密码 `sentinel / sentinel`。
- 启动后**不会立刻有应用**：要等业务服务启动并上报心跳后，在“机器列表”里出现。
- 业务服务配置：`spring.cloud.sentinel.transport.dashboard: http://192.168.198.128:8858`，并建议 `eager: true`（启动即连接，不等第一次请求）。

> 若控制台一直看不到服务：确认业务服务机器到 8858 通，且 dashboard 能反连 `业务服务IP:8719`（同局域网一般可达；跨 NAT/公网需做端口映射）。

### 1.5 Seata Server

1) 下载解压：

```bash
cd /opt/middleware
sudo wget https://github.com/seata/seata/releases/download/v2.0.0/seata-server-2.0.0.tar.gz
sudo tar -zxvf seata-server-2.0.0.tar.gz
```

2) 编辑 `conf/application.yml`，改为 file 注册 + file 配置 + file 存储（与仓库客户端配置一致，最省事）：

```yaml
server:
  port: 7091

spring:
  application:
    name: seata-server

seata:
  config:
    type: file
  registry:
    type: file
  store:
    mode: file
    file:
      dir: sessionStore
      max-branch-session-size: 16384
      max-global-session-size: 512
      file-write-buffer-size: 16384
      max-write-batch-size: 32
      resurrect-timeout: 3600
```

> 完整配置项参考安装包里的 `conf/application.example.yml`，只改 `registry.type`、`config.type`、`store.mode` 即可，其余保持默认。

3) 启动（`-p` 是 RPC 端口，务必 8091）：

```bash
cd /opt/middleware/seata
sudo bash bin/seata-server.sh -p 8091 -m file
```

- TC 控制台：`http://192.168.198.128:7091`（2.x 默认账号密码见官方文档，常见为 `seata/seata`）。
- 业务连接地址填 `192.168.198.128:8091`。
- **别把 7091 填进客户端 `grouplist`**：7091 是控制台 HTTP 端口，TM/RM 连不上；RPC 只用 8091。

4) 生产建议改成 db 存储（可选）。先在 MySQL 建 `seata` 库和表：

```sql
CREATE DATABASE IF NOT EXISTS `seata` DEFAULT CHARSET utf8mb4;
USE `seata`;

CREATE TABLE IF NOT EXISTS `global_table` (
  `xid` varchar(128) NOT NULL,
  `transaction_id` bigint DEFAULT NULL,
  `status` tinyint NOT NULL,
  `application_id` varchar(64) DEFAULT NULL,
  `transaction_service_group` varchar(128) DEFAULT NULL,
  `transaction_name` varchar(128) DEFAULT NULL,
  `timeout` int DEFAULT NULL,
  `begin_time` bigint DEFAULT NULL,
  `application_data` varchar(2000) DEFAULT NULL,
  `gmt_create` datetime DEFAULT NULL,
  `gmt_modified` datetime DEFAULT NULL,
  PRIMARY KEY (`xid`),
  KEY `idx_status_gmt_modified` (`status`,`gmt_modified`),
  KEY `idx_transaction_id` (`transaction_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `branch_table` (
  `branch_id` bigint NOT NULL,
  `xid` varchar(128) NOT NULL,
  `transaction_id` bigint DEFAULT NULL,
  `resource_group_id` varchar(32) DEFAULT NULL,
  `resource_id` varchar(256) DEFAULT NULL,
  `branch_type` varchar(8) DEFAULT NULL,
  `status` tinyint DEFAULT NULL,
  `client_id` varchar(64) DEFAULT NULL,
  `application_data` varchar(2000) DEFAULT NULL,
  `gmt_create` datetime(6) DEFAULT NULL,
  `gmt_modified` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`branch_id`),
  KEY `idx_xid` (`xid`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `lock_table` (
  `row_key` varchar(128) NOT NULL,
  `xid` varchar(128) DEFAULT NULL,
  `transaction_id` bigint DEFAULT NULL,
  `branch_id` bigint NOT NULL,
  `resource_id` varchar(256) DEFAULT NULL,
  `table_name` varchar(32) DEFAULT NULL,
  `pk` varchar(36) DEFAULT NULL,
  `status` tinyint NOT NULL DEFAULT '0',
  `gmt_create` datetime DEFAULT NULL,
  `gmt_modified` datetime DEFAULT NULL,
  PRIMARY KEY (`row_key`),
  KEY `idx_status` (`status`),
  KEY `idx_branch_id` (`branch_id`),
  KEY `idx_xid` (`xid`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `distributed_lock` (
  `lock_key` varchar(20) NOT NULL,
  `lock_value` varchar(20) NOT NULL,
  `expire` bigint DEFAULT NULL,
  PRIMARY KEY (`lock_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT IGNORE INTO `distributed_lock` (`lock_key`,`lock_value`,`expire`) VALUES
('AsyncCommitting',' ',0),('RetryCommitting',' ',0),
('RetryRollbacking',' ',0),('TxTimeoutCheck',' ',0);
```

> 上述 DDL 以 Seata 官方 `script/server/db/mysql.sql` 为准，版本不同字段略有差异，**优先用安装包内脚本执行**。

然后改 `conf/application.yml`：

```yaml
seata:
  store:
    mode: db
    db:
      datasource: druid
      db-type: mysql
      driver-class-name: com.mysql.cj.jdbc.Driver
      url: jdbc:mysql://127.0.0.1:3306/seata?useUnicode=true&characterEncoding=utf-8&useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true
      user: app
      password: App@123456
      min-conn: 5
      max-conn: 100
      global-table: global_table
      branch-table: branch_table
      lock-table: lock_table
      distributed-lock-table: distributed_lock
      query-limit: 100
      max-wait: 5000
```

启动：

```bash
sudo bash bin/seata-server.sh -p 8091 -m db
```

### 1.6 中间件自检清单

```bash
# MySQL
nc -zv 192.168.198.128 3306
# Nacos
curl http://192.168.198.128:8848/nacos/v1/console/health/readiness
nc -zv 192.168.198.128 9848
# Sentinel
nc -zv 192.168.198.128 8858
# Seata
nc -zv 192.168.198.128 8091
nc -zv 192.168.198.128 7091
```

---

## 2. 工程骨架搭建

对应提交 `1b92120 SpringCloud架构init`。

### 2.1 父工程 `pom.xml`

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.3.4</version>
        <relativePath/>
    </parent>
    <packaging>pom</packaging>
    <modules>
        <module>services</module>
        <module>model</module>
        <module>gateway</module>
    </modules>
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.tikeyc</groupId>
    <artifactId>spring-cloud-app</artifactId>
    <version>0.0.1-SNAPSHOT</version>

    <properties>
        <java.version>21</java.version>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
        <spring-cloud.version>2023.0.3</spring-cloud.version>
        <spring-cloud-alibaba.version>2023.0.3.2</spring-cloud-alibaba.version>
    </properties>

    <dependencyManagement>
        <dependencies>
            <dependency>
                <groupId>org.springframework.cloud</groupId>
                <artifactId>spring-cloud-dependencies</artifactId>
                <version>${spring-cloud.version}</version>
                <type>pom</type>
                <scope>import</scope>
            </dependency>
            <dependency>
                <groupId>com.alibaba.cloud</groupId>
                <artifactId>spring-cloud-alibaba-dependencies</artifactId>
                <version>${spring-cloud-alibaba.version}</version>
                <type>pom</type>
                <scope>import</scope>
            </dependency>
        </dependencies>
    </dependencyManagement>

    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
            </plugin>
        </plugins>
    </build>
</project>
```

### 2.2 公共模块 `model`

`model` 只放共享实体与统一响应体，被 `services` 依赖，避免各服务重复定义。

```xml
<project ...>
    <parent>
        <groupId>com.tikeyc</groupId>
        <artifactId>spring-cloud-app</artifactId>
        <version>0.0.1-SNAPSHOT</version>
    </parent>
    <artifactId>model</artifactId>
    <properties>
        <maven.compiler.source>21</maven.compiler.source>
        <maven.compiler.target>21</maven.compiler.target>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
    </properties>
    <dependencies>
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <optional>true</optional>
        </dependency>
    </dependencies>
</project>
```

统一响应体 `model/src/main/java/com/tikeyc/common/ResponseMessage.java`：

```java
package com.tikeyc.common;

import lombok.Data;

@Data
public class ResponseMessage<T> {
    private T data;
    private String message;
    private Integer code;

    public ResponseMessage(T data, String message, Integer code) {
        this.data = data;
        this.message = message;
        this.code = code;
    }

    public static <T> ResponseMessage<T> of(T data, String message, Integer code) {
        return new ResponseMessage<>(data, message, code);
    }

    public static <T> ResponseMessage<T> success(T data) {
        return new ResponseMessage<>(data, "success", 200);
    }

    public static <T> ResponseMessage<T> fail(String message) {
        return new ResponseMessage<>(null, message, 500);
    }
}
```

共享实体 `OrderEntity` / `ProductEntity`：

```java
package com.tikeyc.order.bean;

import com.tikeyc.product.bean.ProductEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class OrderEntity {
    private Long id;
    private BigDecimal totalAmount;
    private Long userId;
    private String nickName;
    private String address;
    private List<ProductEntity> productList;
}
```

```java
package com.tikeyc.product.bean;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ProductEntity {
    private Long id;
    private BigDecimal price;
    private String productName;
    private int num;
}
```

### 2.3 `services` 聚合模块

`services/pom.xml` 把各服务公共依赖集中管理（Nacos、Sentinel、Feign、Seata、Lombok、Test），子模块只声明自己额外的依赖：

```xml
<project ...>
    <packaging>pom</packaging>
    <modules>
        <module>service-product</module>
        <module>service-order</module>
        <module>seata-account</module>
        <module>seata-business</module>
        <module>seata-order</module>
        <module>seata-storage</module>
    </modules>
    <parent>
        <groupId>com.tikeyc</groupId>
        <artifactId>spring-cloud-app</artifactId>
        <version>0.0.1-SNAPSHOT</version>
    </parent>
    <artifactId>services</artifactId>

    <dependencies>
        <dependency>
            <groupId>com.tikeyc</groupId>
            <artifactId>model</artifactId>
            <version>0.0.1-SNAPSHOT</version>
        </dependency>
        <!-- Seata 分布式事务 -->
        <dependency>
            <groupId>com.alibaba.cloud</groupId>
            <artifactId>spring-cloud-starter-alibaba-seata</artifactId>
            <version>2023.0.3.2</version>
        </dependency>
        <!-- 服务保护（限流、熔断降级） -->
        <dependency>
            <groupId>com.alibaba.cloud</groupId>
            <artifactId>spring-cloud-starter-alibaba-sentinel</artifactId>
        </dependency>
        <!-- 配置中心 -->
        <dependency>
            <groupId>com.alibaba.cloud</groupId>
            <artifactId>spring-cloud-starter-alibaba-nacos-config</artifactId>
        </dependency>
        <!-- 服务发现 -->
        <dependency>
            <groupId>com.alibaba.cloud</groupId>
            <artifactId>spring-cloud-starter-alibaba-nacos-discovery</artifactId>
        </dependency>
        <!-- 声明式 HTTP 客户端 -->
        <dependency>
            <groupId>org.springframework.cloud</groupId>
            <artifactId>spring-cloud-starter-openfeign</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <optional>true</optional>
        </dependency>
    </dependencies>
</project>
```

> 公共依赖放在 `services` 的 `<dependencies>`（不是 `dependencyManagement`）里，意味着**每个子服务都会继承这些 starter**。这是仓库的做法，适合学习/演示；严格的生产工程更推荐按需引入，避免网关等服务被误引入 Web 相关依赖。

构建顺序：`services` 依赖 `model`，直接在根目录 `mvn clean install` 由 Maven reactor 处理顺序即可。

---

## 3. 服务注册发现与负载均衡

对应提交 `3f93b2e @LoadBalanced负载均衡`。

### 3.1 服务提供者 `service-product`

`services/service-product/pom.xml`：

```xml
<parent>
    <groupId>com.tikeyc</groupId>
    <artifactId>services</artifactId>
    <version>0.0.1-SNAPSHOT</version>
</parent>
<artifactId>service-product</artifactId>

<dependencies>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-web</artifactId>
    </dependency>
</dependencies>
```

`application.yaml`（`spring.config.import` 在下一章讲）：

```yaml
server:
  port: 9000
spring:
  application:
    name: service-product
  profiles:
    include:
      - feign
  config:
    import: optional:nacos:service-product.yaml
  cloud:
    nacos:
      server-addr: 192.168.198.128:8848
      discovery:
        server-addr: ${spring.cloud.nacos.server-addr}
      config:
        server-addr: ${spring.cloud.nacos.server-addr}
        group: DEFAULT_GROUP
        file-extension: yaml
logging:
  level:
    com.tikeyc.product.feign: debug
```

启动类：

```java
package com.tikeyc.product;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

@EnableDiscoveryClient
@SpringBootApplication
public class ProductMainApplication {
    public static void main(String[] args) {
        SpringApplication.run(ProductMainApplication.class, args);
    }
}
```

控制器：

```java
@RestController
@RequestMapping("/product")
public class ProductController {

    @Autowired
    private ProductService productService;

    @GetMapping("/getProduct/{productId}")
    public ProductEntity getProduct(@PathVariable Long productId, HttpServletRequest request) {
        String token = request.getHeader("X-TOKEN");
        System.out.println("request: " + request.getRequestURL());
        System.out.println("X-TOKEN: " + token);
        return productService.getProduct(productId);
    }
}
```

### 3.2 服务消费者 `service-order`

`services/service-order/pom.xml`：

```xml
<parent>
    <groupId>com.tikeyc</groupId>
    <artifactId>services</artifactId>
    <version>0.0.1-SNAPSHOT</version>
</parent>
<artifactId>service-order</artifactId>

<dependencies>
    <dependency>
        <groupId>org.springframework.cloud</groupId>
        <artifactId>spring-cloud-starter-loadbalancer</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-web</artifactId>
    </dependency>
</dependencies>
```

> Spring Cloud 2023 已移除 Ribbon，负载均衡统一用 `spring-cloud-starter-loadbalancer`。

### 3.3 三种远程调用/负载均衡写法

`DiscoveryClient`（不做负载均衡，取第一个实例）：

```java
List<ServiceInstance> instances = discoveryClient.getInstances("service-product");
ServiceInstance instance = instances.get(0);
String url = "http://" + instance.getHost() + ":" + instance.getPort()
           + "/product/getProduct/" + productId;
ProductEntity product = restTemplate.getForObject(url, ProductEntity.class);
```

`LoadBalancerClient`（自己做负载均衡选实例）：

```java
ServiceInstance instance = loadBalancerClient.choose("service-product");
String url = "http://" + instance.getHost() + ":" + instance.getPort()
           + "/product/getProduct/" + productId;
ProductEntity product = restTemplate.getForObject(url, ProductEntity.class);
```

`@LoadBalanced RestTemplate`（推荐，直接写服务名）：

```java
@LoadBalanced
@Bean
public RestTemplate restTemplate() {
    return new RestTemplate();
}
```

```java
String url = "http://service-product/product/getProduct/" + productId;
ProductEntity product = restTemplate.getForObject(url, ProductEntity.class);
```

`@LoadBalanced` 会给 RestTemplate 加一个拦截器，把 `service-product` 解析成注册中心里的具体实例地址并按策略负载均衡。

### 3.4 验证

1. 启动 `service-product` 与 `service-order`。
2. 打开 `http://192.168.198.128:8848/nacos` → 服务管理 → 服务列表，应看到 `service-product`、`service-order`。
3. 启动两个 `service-product`（`--server.port=9001`），多次请求可看到端口轮换，说明负载均衡生效。

---

## 4. Nacos 配置中心

对应提交 `4b83ae7 nacos-config配置中心`、`02b802c 配置中心-namespace-环境变量`。

### 4.1 依赖

`spring-cloud-starter-alibaba-nacos-config` 已在 `services` 父模块统一引入。

### 4.2 `application.yaml` 关键配置（service-order）

```yaml
server:
  port: 8000
spring:
  application:
    name: service-order
  profiles:
    active: dev
    include:
      - feign
  config:
    # optional: 配置中心不可用或配置不存在时不阻断启动
    import:
      - optional:nacos:service-order.yaml?group=DEFAULT_GROUP
  cloud:
    nacos:
      server-addr: 192.168.198.128:8848
      discovery:
        server-addr: ${spring.cloud.nacos.server-addr}
      config:
        import-check:
          enabled: false
        server-addr: ${spring.cloud.nacos.server-addr}
        file-extension: yaml
        namespace: ${spring.profiles.active:dev}
logging:
  level:
    com.tikeyc.order.feign: debug

---
spring:
  config:
    activate:
      on-profile: dev
    import:
      - optional:nacos:common.yaml?group=order
      - optional:nacos:database.yaml?group=order
---
spring:
  config:
    activate:
      on-profile: test
    import:
      - optional:nacos:common.yaml?group=order
      - optional:nacos:database.yaml?group=order
---
spring:
  config:
    activate:
      on-profile: prod
    import:
      - optional:nacos:common.yaml?group=order
      - optional:nacos:database.yaml?group=order
```

要点解释：

| 配置 | 作用 |
| --- | --- |
| `spring.config.import` | Spring Cloud 2023 起配置中心**必须显式 import**，不再默认读 `bootstrap.yml` |
| `optional:` 前缀 | 配置不存在时不阻断启动（缺失项由代码默认值兜底） |
| `import-check.enabled: false` | 关闭导入检查，配合 optional 使用 |
| `namespace` | 用**命名空间 ID**，仓库用 `${spring.profiles.active:dev}` 实现按环境隔离 |
| `group` | Data ID 的分组，`common.yaml`/`database.yaml` 放在 `order` 组 |
| `file-extension: yaml` | 与 Data ID 后缀一致 |

> 后 import 的配置优先级更高，所以 `database.yaml` 会覆盖 `common.yaml` 中的同名项。
> `service-product` 的配置没有设置 `namespace`，默认落在 `public` 命名空间，这一点仓库里并不统一；生产建议所有服务统一命名空间。

### 4.3 绑定配置并自动刷新

```java
package com.tikeyc.order.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "order") // 无需 @RefreshScope，Nacos 变更会自动刷新
@Data
public class OrderProperties {
    private String timeout;
    private String autoConfirm;
    private String env;
    private String database;
}
```

读取：

```java
@GetMapping("/config")
public String getConfig() {
    return orderProperties.toString();
}
```

> `@ConfigurationProperties` + Nacos 的自动刷新机制可以做到不重启刷新；如果用的是 `@Value`，则需要 `@RefreshScope`。

### 4.4 配置变更监听（进阶）

仓库在启动类里注册了 Nacos 原生监听器，配置变更时打印并触发自定义逻辑（如邮件通知）：

```java
@Bean
ApplicationRunner applicationRunner(NacosConfigManager nacosConfigManager) {
    return args -> {
        ConfigService configService = nacosConfigManager.getConfigService();
        configService.addListener("service-order.yaml", "DEFAULT_GROUP", new Listener() {
            @Override
            public Executor getExecutor() {
                return Executors.newFixedThreadPool(4);
            }

            @Override
            public void receiveConfigInfo(String configInfo) {
                System.out.println("receiveConfigInfo=" + configInfo);
                System.out.println("邮件通知");
            }
        });
    };
}
```

### 4.5 验证

1. 访问 `http://localhost:8000/order/config` 看到 Nacos 中的值。
2. 在 Nacos 控制台修改 `service-order.yaml` 中 `order.env`，发布。
3. 再次访问，值已更新（无需重启）。

---

## 5. OpenFeign 声明式调用

对应提交：`106adad` → `39dadce` → `3d63b7b` → `8905e3a` → `3afc2b9` → `c6d07fc`。

### 5.1 开启与基础用法

启动类加 `@EnableFeignClients`：

```java
@EnableFeignClients
@EnableDiscoveryClient
@SpringBootApplication
public class OrderMainApplication { ... }
```

声明客户端（`name` 对应提供者的 `spring.application.name`）：

```java
@FeignClient(name = "service-product")
public interface ProductFeignClient {

    @GetMapping("/product/getProduct/{productId}")
    ProductEntity getProductById(@PathVariable Long productId);
}
```

> Feign 接口上的 `@GetMapping` 是“发请求”的语义；同一个注解在 Controller 上是“接请求”的语义。

直连外部地址（不走注册中心）：

```java
@FeignClient(name = "url-client", url = "https://api.example.com")
public interface UrlFeignClient {
    @GetMapping("/ping")
    String ping();
}
```

### 5.2 日志

```yaml
logging:
  level:
    com.tikeyc.order.feign: debug   # Feign 客户端所在包
```

```yaml
spring:
  cloud:
    openfeign:
      client:
        config:
          default:
            logger-level: full       # NONE / BASIC / HEADERS / FULL
```

`FULL` 会打印请求头、请求体、响应头和响应体，只在排障时开。

### 5.3 超时

```yaml
spring:
  cloud:
    openfeign:
      client:
        config:
          default:
            connect-timeout: 2000
            read-timeout: 2000
          service-product:          # 针对具体服务覆盖
            connect-timeout: 3000
            read-timeout: 5000
```

> 单位毫秒。`default` 是全局，服务名键覆盖全局。

### 5.4 重试

```java
@Configuration
public class ProductServiceConfig {
    @Bean
    Retryer retryer() {
        return new Retryer.Default(100, 1000, 3); // 初始间隔、最大间隔、最大次数
    }

    @Bean
    Logger.Level feignLoggerLevel() {
        return Logger.Level.FULL;
    }
}
```

> 重试只对幂等请求安全。配合 `Retryer` 时要注意 read-timeout 与重试次数的叠加，避免放大下游压力。

### 5.5 请求拦截器（统一加 Header）

```java
@Component
public class XTokenRequestInterceptor implements RequestInterceptor {
    @Override
    public void apply(feign.RequestTemplate template) {
        template.header("X-TOKEN", UUID.randomUUID().toString());
    }
}
```

注册为 `@Component` 即全局生效；也可以在 `application-feign.yaml` 中配置：

```yaml
spring:
  cloud:
    openfeign:
      client:
        config:
          default:
            request-interceptors:
              - com.tikeyc.order.interceptor.XTokenRequestInterceptor
```

### 5.6 Sentinel 兜底（fallbackFactory）

先开启 Feign 与 Sentinel 的整合：

```yaml
feign:
  sentinel:
    enabled: true
```

客户端声明工厂：

```java
@FeignClient(
    name = "service-product",
    fallbackFactory = ProductFeignClientFallback.class
)
public interface ProductFeignClient {
    @GetMapping("/product/getProduct/{productId}")
    ProductEntity getProductById(@PathVariable Long productId);
}
```

兜底工厂（必须是 Spring Bean）：

```java
@Component
public class ProductFeignClientFallback implements FallbackFactory<ProductFeignClient> {

    @Override
    public ProductFeignClient create(Throwable cause) {
        return productId -> {
            System.out.println("getProductById 兜底, 原因: " + cause.getMessage());
            ProductEntity fallback = new ProductEntity();
            fallback.setId(productId);
            fallback.setPrice(BigDecimal.ZERO);
            fallback.setNum(0);
            fallback.setProductName("兜底商品");
            return fallback;
        };
    }
}
```

> 兜底数据必须字段完整：调用方会执行 `price.multiply(...)`，price 为 null 会 NPE。
> `fallback` 用类，`fallbackFactory` 用工厂（能拿到异常原因）。仓库用的是 `fallbackFactory`。

### 5.7 踩坑

- `fallback`/`fallbackFactory` 不生效：检查 `feign.sentinel.enabled=true`，且兜底类被 Spring 扫描到。
- 兜底类写成普通类而非 Bean：启动即报找不到实例。
- 重试 + 超时 + 熔断同时生效时，排查顺序：先看日志级别 `full` 的耗时，再看 Sentinel 熔断规则，最后看 `Retryer`。

---

## 6. Sentinel 服务保护

对应提交：`02f8b2e` → `4e14cfd` → `9d5148c` → `bba36c2` → `5c10198`。

### 6.1 接入与 Dashboard

依赖已在 `services` 引入。配置：

```yaml
spring:
  cloud:
    sentinel:
      transport:
        dashboard: http://192.168.198.128:8858
        # port: 8719              # 客户端被 dashboard 反连的端口，默认 8719
      eager: true                 # 启动即连接 dashboard，不等第一次请求
      web-context-unify: false    # 关闭 Web 上下文统一，按 URL 拆分簇点链路
```

启动服务后，在 `http://192.168.198.128:8858` 的“机器列表”应能看到本服务。

### 6.2 自定义限流响应（BlockExceptionHandler）

Spring Boot 3（Jakarta）使用 `webmvc_v6x` 包下的接口：

```java
@Component
public class MyBlockExceptionHandler implements BlockExceptionHandler {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       String resourceName, BlockException e) throws Exception {
        response.setContentType("application/json;charset=utf-8");
        ResponseMessage<?> body = ResponseMessage.fail(resourceName + "被Sentinel限流了:" + e.getClass());
        PrintWriter writer = response.getWriter();
        writer.write(objectMapper.writeValueAsString(body));
        writer.flush();
        writer.close();
    }
}
```

> 这个处理器只对“Web 接口资源”（走 Sentinel Web 拦截器的链路）生效。方法级 `@SentinelResource` 的限流/熔断由 `fallback`/`blockHandler` 处理。

### 6.3 `@SentinelResource`：fallback 与 blockHandler

```java
@SentinelResource(value = "createOrder", fallback = "createOrderFallback")
@Override
public OrderEntity createOrder(Long productId, Long userId) {
    ProductEntity product = productFeignClient.getProductById(productId);
    // ... 组装订单
    return orderEntity;
}

// fallback 方法签名规则（Sentinel 反射匹配）：
// 1. 参数与原方法一致，或在末尾追加一个 Throwable
// 2. 返回类型能接收原方法返回值
// 3. 与原方法在同一个类中
public OrderEntity createOrderFallback(Long productId, Long userId, Throwable e) {
    log.info("createOrderFallback, 原因: {}", e.getClass().getName());
    OrderEntity order = new OrderEntity();
    order.setId(0L);
    order.setTotalAmount(BigDecimal.ZERO);
    order.setUserId(userId);
    order.setProductList(List.of());
    return order;
}
```

区别：

| 注解属性 | 处理哪些异常 | 典型用途 |
| --- | --- | --- |
| `blockHandler` | `BlockException`（限流、熔断、热点、授权） | 返回“被限流”提示 |
| `fallback` | 业务异常 + 无 blockHandler 时的 BlockException | 兜底数据 |
| `defaultFallback` | 类级别的 fallback | 统一兜底 |

> 只写 `fallback` 时，限流抛出的 `BlockException` 也会进入 fallback（仓库的 `createOrderKill` 就是这种写法）。

### 6.4 流控规则（QPS / 线程数）

在 dashboard → 簇点链路 → 找到资源 → `+流控`：

- 资源名：例如 `/order/createOrder`
- 阈值类型：QPS 或 线程数
- 流控模式：直接 / 关联 / 链路
- 流控效果：快速失败 / Warm Up / 排队等待

快速验证：把 QPS 设为 1，快速刷新接口，超出部分返回你在 6.2 定义的响应。

### 6.5 热点参数限流

仓库在 `OrderController` 的秒杀接口上演示：

```java
@GetMapping("/createOrderKill")
@SentinelResource(value = "createOrderKill", fallback = "createOrderKillFallback")
public OrderEntity createOrderKill(@RequestParam Long productId, @RequestParam Long userId) {
    OrderEntity order = orderService.createOrder(productId, userId);
    order.setId(Long.MAX_VALUE);
    return order;
}
```

Dashboard → 热点规则 → 新建：

- 资源名：`createOrderKill`
- 参数索引：`0`（对应 `productId`）
- 单机阈值：例如 2
- 参数例外项：可为某个具体 `productId` 单独设阈值

> 热点规则是“同一参数值”的频次限制；参数索引从 0 开始，和方法的入参顺序一致。

### 6.6 熔断降级

Dashboard → 熔断规则 → 新建：

- 资源名：例如 `createOrder` 或 Web 路径
- 熔断策略：慢调用比例 / 异常比例 / 异常数
- 最小请求数、统计时长、熔断时长

演示方式：把 `ProductServiceImpl` 中模拟异常的代码打开（`System.out.println(10 / 0);`），或把 Feign 的 `read-timeout` 调小制造慢调用，然后反复请求触发熔断，观察 fallback 返回兜底数据。

### 6.7 `web-context-unify: false` 的作用

默认 `true` 时，所有 Web 请求共享一个 Sentinel 上下文，簇点链路里只能看到统一的入口资源，难以按 URL 配置规则。设为 `false` 后，**每个 URL 是独立资源**，才能在“簇点链路”里对具体接口配置流控/熔断。

```yaml
spring:
  cloud:
    sentinel:
      web-context-unify: false
```

### 6.8 规则持久化（生产提示）

Dashboard 配置的规则默认存在**内存**，应用重启即丢失。生产可通过 Nacos 数据源持久化：

```yaml
spring:
  cloud:
    sentinel:
      datasource:
        flow:
          nacos:
            server-addr: 192.168.198.128:8848
            data-id: ${spring.application.name}-flow-rules
            group-id: SENTINEL_GROUP
            rule-type: flow
```

> 学习阶段可先用内存规则；上线前务必做持久化。

---

## 7. Gateway 网关

对应提交 `18242ff gateway网关配置`。

> 模块目录名、`artifactId`、Java 包名统一为 `gateway`（历史拼写 `geteway` / `com.tikeyc.getway` 已全部更正）。

### 7.1 依赖（注意 WebFlux 冲突）

```xml
<parent>
    <groupId>com.tikeyc</groupId>
    <artifactId>spring-cloud-app</artifactId>
    <version>0.0.1-SNAPSHOT</version>
</parent>
<artifactId>gateway</artifactId>

<dependencies>
    <dependency>
        <groupId>org.springframework.cloud</groupId>
        <artifactId>spring-cloud-starter-loadbalancer</artifactId>
    </dependency>
    <dependency>
        <groupId>com.alibaba.cloud</groupId>
        <artifactId>spring-cloud-starter-alibaba-nacos-discovery</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.cloud</groupId>
        <artifactId>spring-cloud-starter-gateway</artifactId>
    </dependency>
    <dependency>
        <groupId>org.projectlombok</groupId>
        <artifactId>lombok</artifactId>
        <optional>true</optional>
    </dependency>
</dependencies>
```

> 网关基于 **WebFlux**，**绝不能**再引入 `spring-boot-starter-web`（Servlet），否则启动报 `Spring MVC found on classpath, which is incompatible with Spring Cloud Gateway`。
> 另外网关模块不要继承 `services` 的公共依赖（否则会把 Sentinel/Seata/Web 都带进来）。仓库把网关独立在根工程下，正是这个原因。

### 7.2 基础配置

`application.yaml`：

```yaml
server:
  port: 80
spring:
  application:
    name: gateway
  profiles:
    active: dev
    include:
      - route
  cloud:
    nacos:
      server-addr: 192.168.198.128:8848
      discovery:
        server-addr: ${spring.cloud.nacos.server-addr}
logging:
  level:
    com.tikeyc.order.feign: debug
```

`application-route.yaml`：

```yaml
spring:
  cloud:
    gateway:
      globalcors:
        add-to-simple-url-handler-mapping: true
        cors-configurations:
          '[/**]':
            allowed-origin-patterns: '*'
            allowed-headers: '*'
            allowed-methods: '*'

      routes:
        - id: order-route
          uri: lb://service-order
          predicates:
            - Path=/api/order/**
          filters:
            - OnceToken=X-Response-Token, jwt
        - id: product-route
          uri: lb://service-product
          predicates:
            - Path=/api/product/**
      default-filters:
        - StripPrefix=1
        - AddResponseHeader=X-Request-ABC, 123
```

> 仓库原始 YAML 中 `allowed-origin-patterns` 等三行与 `'[/**]':` 同级，属于缩进错误，正确写法是缩进到 `'[/**]':` 之下（如上）。跨域不生效时先检查这里。

### 7.3 断言与过滤器全示例

`application-demo.yaml` 展示了常见组合：

```yaml
spring:
  cloud:
    gateway:
      routes:
        # 1. 常规转发 + 去前缀
        - id: order-route
          uri: lb://service-order
          predicates:
            - Path=/api/order/**
            - Method=GET,POST
          filters:
            - StripPrefix=2          # /api/order/x -> /x

        # 2. 请求头断言
        - id: product-route
          uri: lb://service-product
          predicates:
            - Path=/api/product/**
            - Header=X-Token, .+
          filters:
            - StripPrefix=2

        # 3. 重试 + 熔断降级
        - id: pay-route
          uri: lb://service-pay
          predicates:
            - Path=/api/pay/**
          filters:
            - name: Retry
              args:
                retries: 2
                methods: GET
            - name: CircuitBreaker
              args:
                name: payCB
                fallbackUri: forward:/fallback

        # 4. 直连外部地址
        - id: baidu-route
          uri: https://www.baidu.com
          predicates:
            - Path=/baidu/**
          filters:
            - StripPrefix=1
```

常用内置断言：`Path`、`Method`、`Header`、`Query`、`Cookie`、`Host`、`After/Before/Between`、`Weight`。
常用内置过滤器：`StripPrefix`、`PrefixPath`、`AddRequestHeader`、`AddResponseHeader`、`RewritePath`、`Retry`、`CircuitBreaker`、`RequestRateLimiter`。

### 7.4 自定义过滤器

**路由级过滤器（OnceToken）**——继承 `AbstractNameValueGatewayFilterFactory`，类名去掉 `GatewayFilterFactory` 后缀即为 YAML 中的名字：

```java
@Component
public class OnceTokenGatewayFilterFactory extends AbstractNameValueGatewayFilterFactory {
    @Override
    public GatewayFilter apply(NameValueConfig config) {
        return (exchange, chain) -> chain.filter(exchange).then(Mono.fromRunnable(() -> {
            HttpHeaders headers = exchange.getResponse().getHeaders();
            String value = config.getValue();
            if ("uuid".equalsIgnoreCase(value)) {
                value = UUID.randomUUID().toString();
            }
            if ("jwt".equalsIgnoreCase(value)) {
                value = "eyJhbGddvcv";
            }
            headers.add(config.getName(), value);
        }));
    }
}
```

配置：`- OnceToken=X-Response-Token, jwt`（name=响应头名，value=令牌类型）。

**全局过滤器（RtGlobalFilter）**——实现 `GlobalFilter` + `Ordered`，统计耗时：

```java
@Component
@Slf4j
public class RtGlobalFilter implements GlobalFilter, Ordered {
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String uri = exchange.getRequest().getURI().toString();
        long start = System.currentTimeMillis();
        return chain.filter(exchange).doFinally(r -> {
            long end = System.currentTimeMillis();
            log.info("请求【{}】耗时：{}ms", uri, end - start);
        });
    }

    @Override
    public int getOrder() {
        return 0; // 数字越小越先执行
    }
}
```

**自定义断言（VipRoutePredicateFactory）**——按查询参数匹配：

```java
@Component
public class VipRoutePredicateFactory extends AbstractRoutePredicateFactory<VipRoutePredicateFactory.Config> {

    public VipRoutePredicateFactory() {
        super(Config.class);
    }

    @Override
    public Predicate<ServerWebExchange> apply(Config config) {
        return exchange -> {
            String first = exchange.getRequest().getQueryParams().getFirst(config.param);
            return StringUtils.hasText(first) && first.equals(config.value);
        };
    }

    @Override
    public List<String> shortcutFieldOrder() {
        return Arrays.asList("param", "value");
    }

    @Validated
    public static class Config {
        @NotEmpty private String param;
        @NotEmpty private String value;
        // getter / setter 省略
    }
}
```

配置：`- Vip=user, tikeyc`（只有 `?user=tikeyc` 才命中）。

### 7.5 验证

```bash
# 经过网关到订单服务
curl "http://localhost/api/order/createOrder?productId=1&userId=1"

# 带 X-Token 访问商品
curl -H "X-Token: abc" "http://localhost/api/product/getProduct/1"
```

观察响应头是否出现 `X-Response-Token`、`X-Request-ABC`。

---

## 8. Seata 分布式事务（AT 模式）

对应提交：`68b1a41 seata分佈式事物`、`f4d0f21 seata分布式事物`、`8c59cfd 调整虚拟机访问地址`。

### 8.1 角色与流程

- **TC（Transaction Coordinator）**：Seata Server，维护全局/分支事务状态。
- **TM（Transaction Manager）**：事务发起方，`seata-business` 上的 `@GlobalTransactional`。
- **RM（Resource Manager）**：各分支服务，代理 DataSource，写 `undo_log`。

AT 模式两阶段：

```text
浏览器 → seata-business(TM)
  1. TM 向 TC 开启全局事务，拿到 xid
  2. 调 seata-storage.deduct（RM）：本地事务提交 + 写 undo_log + 注册分支
  3. 调 seata-order.create（RM）→ 再调 seata-account.debit（RM）
  4. seata-order 抛异常（模拟 10/0）
  5. TM 向 TC 发起全局回滚（按 xid）
  6. TC 通知各 RM 用 undo_log 反向补偿
```

### 8.2 数据库准备

在远程 MySQL 执行（每个业务库都必须有 `undo_log`）：

```sql
-- 库存库
CREATE DATABASE IF NOT EXISTS `storage_db` DEFAULT CHARSET utf8mb4;
USE `storage_db`;
DROP TABLE IF EXISTS `storage_tbl`;
CREATE TABLE `storage_tbl` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `commodity_code` varchar(255) DEFAULT NULL,
  `count` int(11) DEFAULT 0,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_commodity_code` (`commodity_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT INTO storage_tbl (commodity_code, count) VALUES ('P0001', 100);
INSERT INTO storage_tbl (commodity_code, count) VALUES ('B1234', 10);

-- 订单库
CREATE DATABASE IF NOT EXISTS `order_db` DEFAULT CHARSET utf8mb4;
USE `order_db`;
DROP TABLE IF EXISTS `order_tbl`;
CREATE TABLE `order_tbl` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `user_id` varchar(255) DEFAULT NULL,
  `commodity_code` varchar(255) DEFAULT NULL,
  `count` int(11) DEFAULT 0,
  `money` int(11) DEFAULT 0,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 账户库
CREATE DATABASE IF NOT EXISTS `account_db` DEFAULT CHARSET utf8mb4;
USE `account_db`;
DROP TABLE IF EXISTS `account_tbl`;
CREATE TABLE `account_tbl` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `user_id` varchar(255) DEFAULT NULL,
  `money` int(11) DEFAULT 0,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT INTO account_tbl (user_id, money) VALUES ('1', 10000);

-- 三个库都要执行 undo_log（以 storage_db 为例，其他库切库后重复执行）
USE `storage_db`;
DROP TABLE IF EXISTS `undo_log`;
CREATE TABLE `undo_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `branch_id` bigint(20) NOT NULL,
  `xid` varchar(100) NOT NULL,
  `context` varchar(128) NOT NULL,
  `rollback_info` longblob NOT NULL,
  `log_status` int(11) NOT NULL,
  `log_created` datetime NOT NULL,
  `log_modified` datetime NOT NULL,
  `ext` varchar(100) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `ux_undo_log` (`xid`,`branch_id`)
) ENGINE=InnoDB AUTO_INCREMENT=1 DEFAULT CHARSET=utf8mb4;
```

> 仓库的 `readme/seata` 已包含三库建表 + undo_log + 初始数据，可直接导入。
> **order_db / storage_db / account_db 三个库都必须有 `undo_log`**，缺一个就会在对应 RM 启动/参与事务时报 `undo_log table not exist`。

### 8.3 四个服务的依赖

`seata-business`：入口服务（TM），只需 Web + Feign + Seata。

```xml
<dependencies>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-web</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.cloud</groupId>
        <artifactId>spring-cloud-starter-loadbalancer</artifactId>
    </dependency>
    <dependency>
        <groupId>com.alibaba.cloud</groupId>
        <artifactId>spring-cloud-starter-alibaba-seata</artifactId>
    </dependency>
</dependencies>
```

`seata-order` / `seata-account` / `seata-storage`：RM，需要 Web + MyBatis + MySQL + Seata。

```xml
<dependencies>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-web</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.cloud</groupId>
        <artifactId>spring-cloud-starter-loadbalancer</artifactId>
    </dependency>
    <dependency>
        <groupId>org.mybatis.spring.boot</groupId>
        <artifactId>mybatis-spring-boot-starter</artifactId>
        <version>3.0.4</version>
    </dependency>
    <dependency>
        <groupId>com.mysql</groupId>
        <artifactId>mysql-connector-j</artifactId>
        <scope>runtime</scope>
    </dependency>
    <dependency>
        <groupId>com.alibaba.cloud</groupId>
        <artifactId>spring-cloud-starter-alibaba-seata</artifactId>
    </dependency>
</dependencies>
```

### 8.4 配置（以 seata-order 为例，其余同构）

```yaml
spring:
  application:
    name: seata-order
  datasource:
    url: jdbc:mysql://192.168.198.128:3306/order_db?useUnicode=true&characterEncoding=utf-8&useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true
    username: app
    password: App@123456
    driver-class-name: com.mysql.cj.jdbc.Driver
  cloud:
    nacos:
      server-addr: 192.168.198.128:8848
      discovery:
        server-addr: ${spring.cloud.nacos.server-addr}
      config:
        import-check:
          enabled: false

server:
  port: 13000

mybatis:
  mapper-locations: classpath:mapper/*.xml

seata:
  enabled: true
  tx-service-group: default_tx_group
  service:
    vgroup-mapping:
      default_tx_group: default
    grouplist:
      default: 192.168.198.128:8091   # 必须是 TC 的 RPC 端口 8091
  registry:
    type: file
  config:
    type: file
  data-source-proxy-mode: AT         # 自动代理 DataSource，本地事务才会注册为分支事务
```

四个服务端口与库对应：

| 服务 | 端口 | 数据库 |
| --- | --- | --- |
| seata-account | 11000 | account_db |
| seata-business | 12000 | 无（只编排） |
| seata-order | 13000 | order_db |
| seata-storage | 14000 | storage_db |

> `seata-business` 没有数据源，配置去掉 `spring.datasource` 和 `data-source-proxy-mode` 即可。

### 8.5 代码

**RM 启动类**（必须 `@MapperScan`、开启事务管理）：

```java
@EnableFeignClients(basePackages = "com.tikeyc.order.feign")
@EnableTransactionManagement
@MapperScan("com.tikeyc.order.mapper")
@EnableDiscoveryClient
@SpringBootApplication
public class SeataOrderMainApplication { ... }
```

**business 入口（TM）**：

```java
import org.apache.seata.spring.annotation.GlobalTransactional;

@Service
public class BusinessServiceImpl implements BusinessService {

    @Autowired StorageFeignClient storageFeignClient;
    @Autowired OrderFeignClient orderFeignClient;

    @GlobalTransactional   // 全局事务只在入口方法上标注
    @Override
    public void purchase(String userId, String commodityCode, int orderCount) {
        storageFeignClient.deduct(commodityCode, orderCount); // 1. 扣库存
        orderFeignClient.create(userId, commodityCode, orderCount); // 2. 创建订单
    }
}
```

```java
@RestController
public class PurchaseRestController {

    @Autowired BusinessService businessService;

    @GetMapping("/purchase")
    public String purchase(@RequestParam("userId") String userId,
                           @RequestParam("commodityCode") String commodityCode,
                           @RequestParam("count") int orderCount) {
        businessService.purchase(userId, commodityCode, orderCount);
        return "business purchase success";
    }
}
```

**order（RM，制造异常）**：

```java
@Service
public class OrderServiceImpl implements OrderService {

    @Autowired OrderTblMapper orderTblMapper;
    @Autowired AccountFeignClient accountFeignClient;

    @Transactional   // 本地事务，作为全局事务的分支
    @Override
    public OrderTbl create(String userId, String commodityCode, int orderCount) {
        int orderMoney = 9 * orderCount;
        accountFeignClient.debit(userId, orderMoney); // 扣余额

        OrderTbl order = new OrderTbl();
        order.setUserId(userId);
        order.setCommodityCode(commodityCode);
        order.setCount(orderCount);
        order.setMoney(orderMoney);
        orderTblMapper.insert(order);

        int i = 10 / 0;   // 模拟异常，触发全局回滚
        return order;
    }
}
```

**account（RM）**：

```java
@Service
public class AccountServiceImpl implements AccountService {

    @Autowired AccountTblMapper accountTblMapper;

    @Transactional
    @Override
    public void debit(String userId, int money) {
        accountTblMapper.debit(userId, money);
    }
}
```

**storage（RM，模拟库存不足）**：

```java
@Service
public class StorageServiceImpl implements StorageService {

    @Autowired StorageTblMapper storageTblMapper;

    @Transactional
    @Override
    public void deduct(String commodityCode, int count) {
        storageTblMapper.deduct(commodityCode, count);
        if (count == 5) {
            throw new RuntimeException("库存不足");
        }
    }
}
```

**Mapper 示例**（`StorageTblMapper` + XML）：

```java
public interface StorageTblMapper {
    // ... 通用 CRUD
    void deduct(String commodityCode, int count);
}
```

```xml
<update id="deduct">
    update storage_tbl
    set count = count - #{count}
    where commodity_code = #{commodityCode}
</update>
```

### 8.6 验证全局回滚

启动顺序：中间件 → Seata Server → account / order / storage → business。

```bash
# 正常：count=2
curl "http://localhost:12000/purchase?userId=1&commodityCode=P0001&count=2"
# 预期：business purchase success；storage count 100 -> 98；order 表新增；account money 10000 -> 9982

# 回滚：count=5 触发 storage 抛异常
curl "http://localhost:12000/purchase?userId=1&commodityCode=P0001&count=5"
# 预期：business 返回 500；storage 不扣减；order/account 均无新增/扣减
```

也可以把 order 的 `10/0` 保留，任何一次 purchase 都会在扣库存、扣余额后于订单落库阶段回滚，用来验证“跨三个库一起回滚”。

### 8.7 踩坑清单

1. **grouplist 用 8091，不要用 7091**：7091 是 2.x 控制台 HTTP 端口，TM/RM 连上会超时。
2. **每个 RM 库都要有 undo_log**：漏建会导致分支事务注册失败。
3. **`data-source-proxy-mode: AT` 必须开**：否则本地事务不会被代理，等于没参与全局事务。
4. **`@GlobalTransactional` 只放入口**：business 上标注即可，order/account/storage 用本地 `@Transactional`。
5. **Seata 2.x 包名是 `org.apache.seata`**，网上 1.x 示例是 `io.seata`，导错包注解不生效。
6. **客户端与 Server 版本对齐**：本套 SCA 2023.0.3.2 默认带 Seata 2.0.0，Server 也用 2.0.0。
7. **服务器与业务机时间要同步**（NTP）：时间偏差过大会导致事务超时判断异常。
8. **`tx-service-group` 与 `vgroup-mapping` 的 key 必须一致**：`default_tx_group` 对 `default_tx_group`。

---

## 9. 启动顺序与联调

### 9.1 启动顺序

1. 远程 Linux：MySQL → Nacos → Sentinel Dashboard → Seata Server。
2. Nacos 中确认命名空间（dev/test/prod）与配置（各服务 yaml、common.yaml、database.yaml）已就绪。
3. 本地：`service-product` → `service-order` → `gateway`。
4. 本地：`seata-account` → `seata-storage` → `seata-order` → `seata-business`。
5. 检查 Nacos 服务列表、Sentinel 机器列表、Seata 控制台。

### 9.2 联调用例

| 场景 | 请求 | 预期 |
| --- | --- | --- |
| 服务发现 | Nacos 控制台服务列表 | 7 个服务在线 |
| 配置中心 | `GET localhost:8000/order/config` | 返回 Nacos 配置 |
| Feign | `GET localhost:8000/order/createOrder?productId=1&userId=1` | 返回订单，totalAmount=10000 |
| Feign 兜底 | 停掉 product 后再次调用 | 返回“兜底商品”数据，不报 500 |
| 网关 | `GET localhost/api/order/createOrder?productId=1&userId=1` | 正常返回，响应头含 `X-Response-Token` |
| Sentinel 流控 | 对 `createOrderKill` 配热点规则后高频请求 | 返回限流兜底 JSON |
| Seata 回滚 | `GET localhost:12000/purchase?userId=1&commodityCode=P0001&count=5` | 全局回滚，数据不变 |

---

## 10. 常见问题排查

| 现象 | 排查方向 |
| --- | --- |
| 服务注册不上 Nacos | 8848/9848 是否放行；`server-addr` 是否可达；控制台命名空间是否正确 |
| 启动报 `No spring.config.import property` | Spring Cloud 2023 必须写 `spring.config.import`，或加 `optional:` |
| 配置不生效 | Data ID / Group / namespace(ID) / 后缀是否与 `file-extension` 一致 |
| Feign 404 | `@FeignClient(name)` 与提供者 `spring.application.name` 是否一致；路径是否多/少前缀 |
| Feign 兜底不触发 | `feign.sentinel.enabled=true` 是否开启；兜底类是否 Bean |
| 网关 503 | `lb://服务名` 与注册名是否一致；loadbalancer 依赖是否存在 |
| 网关启动报 MVC 冲突 | 是否误引入 `spring-boot-starter-web` |
| 网关跨域不生效 | `cors-configurations` 缩进是否正确；`add-to-simple-url-handler-mapping: true` |
| Sentinel 看不到应用 | 8858 是否可达；`eager: true`；dashboard 能否反连 `服务IP:8719` |
| Sentinel 规则重启丢失 | 默认内存存储，需接 Nacos 数据源持久化 |
| Seata 连不上 TC | grouplist 是否 8091；服务器 8091 是否放行；版本是否一致 |
| Seata 报 undo_log 不存在 | 对应业务库是否建了 `undo_log` |
| MySQL 8 连接报公钥错误 | JDBC URL 加 `allowPublicKeyRetrieval=true&useSSL=false` |
| `192.168.198.128` 解析失败 | 配置 hosts，或直接把配置改成服务器 IP |

---

## 11. 打包与部署

### 11.1 构建

```bash
# 根目录执行，reactor 保证 model 先于 services 构建
mvn clean package -DskipTests
```

产物：

```text
services/service-order/target/service-order-0.0.1-SNAPSHOT.jar
services/service-product/target/service-product-0.0.1-SNAPSHOT.jar
services/seata-account/target/seata-account-0.0.1-SNAPSHOT.jar
services/seata-order/target/seata-order-0.0.1-SNAPSHOT.jar
services/seata-storage/target/seata-storage-0.0.1-SNAPSHOT.jar
services/seata-business/target/seata-business-0.0.1-SNAPSHOT.jar
gateway/target/gateway-0.0.1-SNAPSHOT.jar
```

### 11.2 启动示例

```bash
java -jar service-order-0.0.1-SNAPSHOT.jar --spring.profiles.active=dev
```

若要在服务器上部署业务服务（而非本地），用环境变量覆盖地址更安全：

```bash
export NACOS_ADDR=192.168.198.128:8848
java -jar service-order-0.0.1-SNAPSHOT.jar \
  --spring.cloud.nacos.server-addr=${NACOS_ADDR} \
  --spring.profiles.active=prod
```

> 生产环境把 `seata.grouplist`、`sentinel.transport.dashboard`、JDBC 地址也改为环境变量/配置中心托管，避免硬编码 IP。

---

## 附录 A：git 提交与章节对照

| 提交 | 说明 | 对应章节 |
| --- | --- | --- |
| `1b92120` | SpringCloud 架构 init | 第 2 章 |
| `45bd2ef` | add data（实体补字段） | 第 2 章 |
| `3f93b2e` | @LoadBalanced 负载均衡 | 第 3 章 |
| `4b83ae7` | nacos-config 配置中心 | 第 4 章 |
| `02b802c` | 配置中心 namespace / 环境变量 | 4.2、4.4 |
| `106adad` | openfeign 客户端 | 5.1 |
| `39dadce` | openfeign 日志 | 5.2 |
| `3d63b7b` | openfeign 超时 | 5.3 |
| `8905e3a` | openfeign 重试 | 5.4 |
| `3afc2b9` | openfeign 请求拦截器 | 5.5 |
| `c6d07fc` | openfeign 兜底（Sentinel） | 5.6 |
| `02f8b2e` | Sentinel 配置 + BlockExceptionHandler | 6.1、6.2 |
| `4e14cfd` | @SentinelResource 异常处理 | 6.3 |
| `9d5148c` | 限流异常处理 / web-context-unify | 6.7 |
| `bba36c2` | 熔断降级 | 6.6 |
| `5c10198` | 热点参数限流 | 6.5 |
| `18242ff` | gateway 网关配置 | 第 7 章 |
| `68b1a41` | seata 分布式事务 | 第 8 章 |
| `f4d0f21` | seata 二阶段提交说明 | 8.1 |
| `8c59cfd` | 调整虚拟机访问地址 | 0.1、第 8 章 |

## 附录 B：端口与地址速查

```text
中间件（远程 Linux）
  MySQL              192.168.198.128:3306
  Nacos HTTP         192.168.198.128:8848
  Nacos gRPC         192.168.198.128:9848 / 9849
  Sentinel Dashboard 192.168.198.128:8858
  Seata TC (RPC)     192.168.198.128:8091
  Seata 控制台        192.168.198.128:7091

业务服务（本地/服务器）
  gateway            80
  service-order      8000
  service-product    9000
  seata-account      11000
  seata-business     12000
  seata-order        13000
  seata-storage      14000
  Sentinel 客户端     8719（被占用自动 +1）
```

## 附录 C：命令速查

```bash
# 构建
mvn clean package -DskipTests

# 本地启动某服务
mvn -pl services/service-order spring-boot:run

# 端口连通性
nc -zv 192.168.198.128 8848

# Nacos 健康检查
curl http://192.168.198.128:8848/nacos/v1/console/health/readiness

# Seata 日志
tail -f /opt/middleware/seata/logs/start.out

# Sentinel 日志
tail -f /opt/middleware/sentinel.log
```
