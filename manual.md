# EC2 多EIP出口路由 Demo 部署手册

## 概述

本方案实现在单台EC2实例上绑定多个EIP，根据HTTP请求参数动态选择不同的出口IP发起外部请求。

## 架构原理

```
用户请求 (?user=a) --> EC2 --> ENI1 (EIP1) --> 外部网络
用户请求 (?user=b) --> EC2 --> ENI2 (EIP2) --> 外部网络
```

---

## 第一部分：AWS Console 基础设施配置

### 1.1 创建 VPC

1. 登录 AWS Console，进入 **VPC** 服务
2. 左侧菜单点击 **Your VPCs** → **Create VPC**
3. 填写配置：
   - **Resources to create**: VPC only
   - **Name tag**: `multi-eip-vpc`
   - **IPv4 CIDR block**: `10.0.0.0/16`
4. 点击 **Create VPC**

### 1.2 创建子网（ALB 需要至少 2 个可用区）

**创建子网 1：**
1. 左侧菜单点击 **Subnets** → **Create subnet**
2. 填写配置：
   - **VPC ID**: 选择 `multi-eip-vpc`
   - **Subnet name**: `multi-eip-subnet-1`
   - **Availability Zone**: 选择第一个可用区（如 us-east-1a）
   - **IPv4 CIDR block**: `10.0.1.0/24`
3. 点击 **Create subnet**

**创建子网 2：**
1. 再次点击 **Create subnet**
2. 填写配置：
   - **VPC ID**: 选择 `multi-eip-vpc`
   - **Subnet name**: `multi-eip-subnet-2`
   - **Availability Zone**: 选择第二个可用区（如 us-east-1b）
   - **IPv4 CIDR block**: `10.0.2.0/24`
3. 点击 **Create subnet**

**关联路由表（两个子网都需要）：**
1. 选中子网 → **Actions** → **Edit route table association**
2. 选择包含 Internet Gateway 路由的路由表

### 1.3 创建并附加 Internet Gateway

1. 左侧菜单点击 **Internet gateways** → **Create internet gateway**
2. **Name tag**: `multi-eip-igw`
3. 点击 **Create internet gateway**
4. 在创建成功页面，点击 **Actions** → **Attach to VPC**
5. 选择 `multi-eip-vpc`，点击 **Attach internet gateway**

### 1.4 配置路由表

1. 左侧菜单点击 **Route tables**
2. 找到与 `multi-eip-vpc` 关联的路由表，点击其 ID
3. 点击 **Routes** 标签 → **Edit routes** → **Add route**
4. 填写：
   - **Destination**: `0.0.0.0/0`
   - **Target**: 选择 Internet Gateway → `multi-eip-igw`
5. 点击 **Save changes**

### 1.5 创建安全组

**创建 EC2 安全组：**
1. 左侧菜单点击 **Security groups** → **Create security group**
2. 填写基本信息：
   - **Security group name**: `multi-eip-ec2-sg`
   - **Description**: `Security group for EC2 instance`
   - **VPC**: 选择 `multi-eip-vpc`
3. 添加入站规则（Inbound rules）：

   | Type | Port | Source | Description |
   |------|------|--------|-------------|
   | SSH | 22 | 0.0.0.0/0 | SSH access |
   | Custom TCP | 8080 | 10.0.0.0/16 | ALB health check and traffic |

4. 点击 **Create security group**

**创建 ALB 安全组：**
1. 点击 **Create security group**
2. 填写基本信息：
   - **Security group name**: `multi-eip-alb-sg`
   - **Description**: `Security group for ALB`
   - **VPC**: 选择 `multi-eip-vpc`
3. 添加入站规则（Inbound rules）：

   | Type | Port | Source | Description |
   |------|------|--------|-------------|
   | HTTP | 80 | 0.0.0.0/0 | HTTP access |

4. 点击 **Create security group**

---

### 1.6 创建 EC2 实例

1. 进入 **EC2** 服务 → **Instances** → **Launch instances**
2. 填写配置：

   **Name and tags**
   - Name: `multi-eip-demo`

   **Application and OS Images**
   - 选择 **Amazon Linux 2023 AMI**

   **Instance type**
   - 选择 `t3.micro`（或其他支持多网卡的类型）

   **Key pair**
   - 选择已有密钥对，或创建新的

   **Network settings** → 点击 **Edit**
   - **VPC**: 选择 `multi-eip-vpc`
   - **Subnet**: 选择 `multi-eip-subnet-1`
   - **Auto-assign public IP**: Enable
   - **Firewall**: Select existing security group → `multi-eip-ec2-sg`

3. 点击 **Launch instance**
4. 等待实例状态变为 **Running**

---

### 1.7 创建第二个网卡 (ENI)

1. 进入 **EC2** → 左侧菜单 **Network & Security** → **Network Interfaces**
2. 点击 **Create network interface**
3. 填写配置：
   - **Description**: `Secondary ENI for EIP2`
   - **Subnet**: 选择 `multi-eip-subnet-1`（必须与 EC2 同一子网）
   - **Security groups**: 选择 `multi-eip-ec2-sg`
4. 点击 **Create network interface**
5. 记录新创建的 ENI ID 和分配的私有 IP

**附加到 EC2 实例：**

1. 选中刚创建的网卡，点击 **Actions** → **Attach**
2. **Instance**: 选择 `multi-eip-demo`
3. 点击 **Attach**

---

### 1.8 分配并关联 EIP

**分配 EIP1（关联到主网卡）：**

1. 进入 **EC2** → 左侧菜单 **Network & Security** → **Elastic IPs**
2. 点击 **Allocate Elastic IP address** → **Allocate**
3. 选中新分配的 EIP，点击 **Actions** → **Associate Elastic IP address**
4. 配置：
   - **Resource type**: Network interface
   - **Network interface**: 选择 EC2 实例的主网卡（eth0，Device index 为 0）
   - **Private IP address**: 选择主网卡的私有 IP
5. 点击 **Associate**
6. 记录此 EIP 地址为 **EIP1**

**分配 EIP2（关联到第二网卡）：**

1. 再次点击 **Allocate Elastic IP address** → **Allocate**
2. 选中新 EIP，点击 **Actions** → **Associate Elastic IP address**
3. 配置：
   - **Resource type**: Network interface
   - **Network interface**: 选择第二个网卡（刚创建的 ENI）
   - **Private IP address**: 选择第二网卡的私有 IP
4. 点击 **Associate**
5. 记录此 EIP 地址为 **EIP2**

---

### 1.9 记录关键信息

完成以上步骤后，记录以下信息供后续使用：

| 项目 | 值 |
|------|-----|
| EIP1 (eth0) | 例: 54.xxx.xxx.xxx |
| EIP2 (eth1) | 例: 52.xxx.xxx.xxx |
| eth0 私有 IP | 例: 10.0.1.10 |
| eth1 私有 IP | 例: 10.0.1.20 |
| 子网网关 | 10.0.1.1 |

---

## 第二部分：EC2 实例内部配置

通过 SSH 登录到 EC2 实例：
```bash
ssh -i your-key.pem ec2-user@<EIP1>
```

### 2.1 查看网卡名称并配置

**首先查看实际的网卡名称：**
```bash
ip link show
```

输出示例（注意网卡名称可能是 ens5/ens6 而不是 eth0/eth1）：
```
1: lo: <LOOPBACK,UP,LOWER_UP> ...
2: ens5: <BROADCAST,MULTICAST,UP,LOWER_UP> ...    # 主网卡
3: ens6: <BROADCAST,MULTICAST> ...                 # 第二网卡
```

**设置网卡名称变量（根据实际输出修改）：**
```bash
# 根据 ip link show 的输出设置，常见命名：ens5/ens6 或 eth0/eth1
PRIMARY_IF="ens5"
SECONDARY_IF="ens6"
```

**获取网卡私有 IP（支持 IMDSv2）：**
```bash
# 获取 IMDSv2 token
TOKEN=$(curl -s -X PUT "http://169.254.169.254/latest/api/token" -H "X-aws-ec2-metadata-token-ttl-seconds: 21600")

# 获取主网卡 MAC 和 IP
PRIMARY_MAC=$(cat /sys/class/net/$PRIMARY_IF/address)
PRIMARY_IP=$(curl -s -H "X-aws-ec2-metadata-token: $TOKEN" http://169.254.169.254/latest/meta-data/network/interfaces/macs/$PRIMARY_MAC/local-ipv4s)

# 获取第二网卡 MAC 和 IP
SECONDARY_MAC=$(cat /sys/class/net/$SECONDARY_IF/address)
SECONDARY_IP=$(curl -s -H "X-aws-ec2-metadata-token: $TOKEN" http://169.254.169.254/latest/meta-data/network/interfaces/macs/$SECONDARY_MAC/local-ipv4s)

echo "主网卡 $PRIMARY_IF: $PRIMARY_IP"
echo "第二网卡 $SECONDARY_IF: $SECONDARY_IP"
```

**启用第二网卡：**
```bash
sudo ip link set $SECONDARY_IF up
sudo ip addr add $SECONDARY_IP/24 dev $SECONDARY_IF
```

### 2.2 配置策略路由

```bash
GATEWAY="10.0.1.1"

# 创建路由表配置文件（Amazon Linux 2023 可能没有这个文件）
sudo mkdir -p /etc/iproute2
sudo tee /etc/iproute2/rt_tables << 'EOF'
#
# reserved values
#
255     local
254     main
253     default
0       unspec
#
# custom tables
#
100     rt_primary
200     rt_secondary
EOF

# 配置路由规则
sudo ip route add default via $GATEWAY dev $PRIMARY_IF table rt_primary
sudo ip route add default via $GATEWAY dev $SECONDARY_IF table rt_secondary
sudo ip rule add from $PRIMARY_IP table rt_primary priority 100
sudo ip rule add from $SECONDARY_IP table rt_secondary priority 200
```

### 2.3 持久化配置

```bash
# 先确认网卡名称，写入配置
echo "PRIMARY_IF=$PRIMARY_IF" | sudo tee /etc/multi-eip.conf
echo "SECONDARY_IF=$SECONDARY_IF" | sudo tee -a /etc/multi-eip.conf

sudo tee /etc/rc.local << 'EOF'
#!/bin/bash
sleep 5

# 读取网卡配置
source /etc/multi-eip.conf
GATEWAY="10.0.1.1"

# 获取 IMDSv2 token
TOKEN=$(curl -s -X PUT "http://169.254.169.254/latest/api/token" -H "X-aws-ec2-metadata-token-ttl-seconds: 21600")

PRIMARY_MAC=$(cat /sys/class/net/$PRIMARY_IF/address)
PRIMARY_IP=$(curl -s -H "X-aws-ec2-metadata-token: $TOKEN" http://169.254.169.254/latest/meta-data/network/interfaces/macs/$PRIMARY_MAC/local-ipv4s)

SECONDARY_MAC=$(cat /sys/class/net/$SECONDARY_IF/address)
SECONDARY_IP=$(curl -s -H "X-aws-ec2-metadata-token: $TOKEN" http://169.254.169.254/latest/meta-data/network/interfaces/macs/$SECONDARY_MAC/local-ipv4s)

ip link set $SECONDARY_IF up
ip addr add $SECONDARY_IP/24 dev $SECONDARY_IF 2>/dev/null
ip route add default via $GATEWAY dev $PRIMARY_IF table rt_primary 2>/dev/null
ip route add default via $GATEWAY dev $SECONDARY_IF table rt_secondary 2>/dev/null
ip rule add from $PRIMARY_IP table rt_primary priority 100 2>/dev/null
ip rule add from $SECONDARY_IP table rt_secondary priority 200 2>/dev/null
exit 0
EOF
sudo chmod +x /etc/rc.local
```

---

## 第三部分：Java 应用部署

### 3.1 安装 Java 和 Maven

```bash
sudo dnf install -y java-17-amazon-corretto-devel maven
java -version
mvn -version
```

### 3.2 上传并构建项目

**本地执行（上传项目文件）：**
```bash
scp -i your-key.pem -r pom.xml src/ ec2-user@<EIP1>:/home/ec2-user/eip-demo/
```

**EC2 上执行（构建）：**
```bash
cd /home/ec2-user/eip-demo
mvn clean package -DskipTests
```

### 3.3 创建 Systemd 服务

```bash
# 获取网卡 IP（使用 IMDSv2）
TOKEN=$(curl -s -X PUT "http://169.254.169.254/latest/api/token" -H "X-aws-ec2-metadata-token-ttl-seconds: 21600")
PRIMARY_MAC=$(cat /sys/class/net/$PRIMARY_IF/address)
PRIMARY_IP=$(curl -s -H "X-aws-ec2-metadata-token: $TOKEN" http://169.254.169.254/latest/meta-data/network/interfaces/macs/$PRIMARY_MAC/local-ipv4s)
SECONDARY_MAC=$(cat /sys/class/net/$SECONDARY_IF/address)
SECONDARY_IP=$(curl -s -H "X-aws-ec2-metadata-token: $TOKEN" http://169.254.169.254/latest/meta-data/network/interfaces/macs/$SECONDARY_MAC/local-ipv4s)

sudo tee /etc/systemd/system/eip-app.service << EOF
[Unit]
Description=Multi-EIP Demo Java Application
After=network.target

[Service]
Type=simple
User=ec2-user
WorkingDirectory=/home/ec2-user/eip-demo
Environment="ETH0_IP=$PRIMARY_IP"
Environment="ETH1_IP=$SECONDARY_IP"
Environment="PRIMARY_IF=$PRIMARY_IF"
Environment="SECONDARY_IF=$SECONDARY_IF"
ExecStart=/usr/bin/java -jar target/eip-app-1.0.0.jar
Restart=always
RestartSec=5

[Install]
WantedBy=multi-user.target
EOF

sudo systemctl daemon-reload
sudo systemctl enable eip-app
sudo systemctl start eip-app
sudo systemctl status eip-app
sudo journalctl -u eip-app -f
sudo systemctl stop eip-app
```

### 3.4 创建 Target Group 和 ALB（AWS Console）

**创建 Target Group：**

1. 进入 **EC2** → 左侧菜单 **Load Balancing** → **Target Groups**
2. 点击 **Create target group**
3. 配置：
   - **Target type**: Instances
   - **Target group name**: `multi-eip-tg`
   - **Protocol**: HTTP
   - **Port**: 8080
   - **VPC**: 选择 `multi-eip-vpc`
   - **Health check path**: `/health`
4. 点击 **Next**
5. 选择 EC2 实例 `multi-eip-demo`，点击 **Include as pending below**
6. 点击 **Create target group**

**创建 Application Load Balancer：**

1. 进入 **EC2** → 左侧菜单 **Load Balancing** → **Load Balancers**
2. 点击 **Create load balancer** → 选择 **Application Load Balancer** → **Create**
3. 配置基本信息：
   - **Load balancer name**: `multi-eip-alb`
   - **Scheme**: Internet-facing
   - **IP address type**: IPv4
4. 网络映射：
   - **VPC**: 选择 `multi-eip-vpc`
   - **Mappings**: 勾选两个可用区，分别选择 `multi-eip-subnet-1` 和 `multi-eip-subnet-2`
5. 安全组：
   - 选择 `multi-eip-alb-sg`
6. 监听器和路由：
   - **Protocol**: HTTP
   - **Port**: 80
   - **Default action**: Forward to `multi-eip-tg`
7. 点击 **Create load balancer**
8. 等待 ALB 状态变为 **Active**，记录 **DNS name**（如：`multi-eip-alb-123456.us-east-1.elb.amazonaws.com`）

---

## 第四部分：验证测试

**通过 ALB 访问（替换为你的 ALB DNS name）：**
```bash
# 用户 A（应显示 EIP1）
curl "http://<ALB-DNS-NAME>/a/b.html?user=a"

# 用户 B（应显示 EIP2）
curl "http://<ALB-DNS-NAME>/a/b.html?user=b"
```

**在 EC2 内部直接测试：**
```bash
# 本地测试应用
curl "http://localhost:8080/a/b.html?user=a"
curl "http://localhost:8080/a/b.html?user=b"

# 直接验证网卡出口
curl --interface $PRIMARY_IF https://httpbin.org/ip
curl --interface $SECONDARY_IF https://httpbin.org/ip
```

---

## 第五部分：故障排查

```bash
# 检查服务
sudo systemctl status eip-app
sudo journalctl -u eip-app -f

# 检查网络
ip addr show
ip rule show
ping -I eth0 8.8.8.8
ping -I eth1 8.8.8.8
```

---

## 第六部分：清理资源（Console 操作）

1. **删除 ALB**: EC2 → Load Balancers → 选中 → Actions → Delete
2. **删除 Target Group**: EC2 → Target Groups → 选中 → Actions → Delete
3. **释放 EIP**: EC2 → Elastic IPs → 选中 → Actions → Release
4. **分离并删除 ENI**: EC2 → Network Interfaces → 选中 → Actions → Detach → Delete
5. **终止 EC2**: EC2 → Instances → 选中 → Instance state → Terminate
6. **删除安全组**: VPC → Security groups → 删除 `multi-eip-alb-sg` 和 `multi-eip-ec2-sg`
7. **删除子网**: VPC → Subnets → 删除两个子网
8. **分离并删除 IGW**: VPC → Internet gateways → Detach → Delete
9. **删除 VPC**: VPC → Your VPCs → 选中 → Actions → Delete
