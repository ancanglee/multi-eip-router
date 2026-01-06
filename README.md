# Multi-EIP Demo

基于用户参数选择不同出口 EIP 的 AWS EC2 Demo 应用。

## 功能

- 单台 EC2 绑定多个 EIP
- 根据 HTTP 请求参数 `user=a|b` 选择不同网卡发起外部请求
- 每个网卡对应不同的出口公网 IP

## 架构

```
用户请求 (?user=a) --> ALB --> EC2 --> ENI1 (EIP1) --> 外部网络
用户请求 (?user=b) --> ALB --> EC2 --> ENI2 (EIP2) --> 外部网络
```

## 技术栈

- Java 17
- Spring Boot 3.2
- AWS EC2 + ALB + 多 ENI + 多 EIP

## 快速开始

```bash
# 构建
mvn clean package -DskipTests

# 运行
java -jar target/eip-app-1.0.0.jar

# 测试
curl "http://localhost:8080/a/b.html?user=a"
curl "http://localhost:8080/a/b.html?user=b"
```

## 部署

详细部署步骤请参考 [manual.md](manual.md)

## API

| 端点 | 说明 |
|------|------|
| `GET /a/b.html?user=a` | 通过 EIP1 发起外部请求 |
| `GET /a/b.html?user=b` | 通过 EIP2 发起外部请求 |
| `GET /health` | 健康检查 |
