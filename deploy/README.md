# 学生成长档案平台 · 阿里云季度部署方案（4C8G 轻量）

> 适用场景：单学院试点 3 个月，在册 2000–4000 人，并发峰值 ≤200。
> 目标机器：轻量应用服务器 4 核 8 GiB / 70 GB ESSD / 200 Mbps 峰值不限流量。
> 整套编排按 8 GiB 内存切分：backend 3.5G + MySQL 2G + Redis 0.4G + Nginx 0.13G ≈ 6G，加系统 0.6G 后留约 1.4G 给页缓存和突发。

---

## 一、购买清单

| 项 | 选择 | 备注 |
|---|---|---|
| 产品 | 轻量应用服务器 4 核 8G | 官网折扣价约 ¥220/月 |
| 地域 | 学校所在大区 | 京津冀→华北2(北京)；江浙沪→华东1/2；华南→华南1 |
| 镜像 | 系统镜像 **Ubuntu 22.04 LTS 64 位** | 不要应用镜像 |
| 购买时长 | **3 个月** | 一次付清约 ¥660；到期不续则释放 |
| 系统盘 | 70 GB ESSD（套餐内） | 用到 60% 再考虑加数据盘（0.35 元/GB/月） |
| 带宽 | 200 Mbps 峰值 / 不限流量 | 套餐内，无需另购 |
| 登录 | 密钥对（新建 `growth-key`） | `.pem` 只存本地，丢了只能重置 |
| 自动续费 | **关闭** | 避免第 4 个月自动扣费 |
| 防火墙 | 22（限学校出口 IP）、80、443 | 3306/6379/8080 一律不开 |
| 快照 | 上线前手动打一个 | 之后每次升级前再打 |

> 域名与备案：用 IP 直接访问**不需要** ICP 备案。若要域名 + HTTPS，必须提前 2–3 周备案；来不及就先用 IP 内测，或换中国香港地域（免备案，4C8G 约 ¥99/月）。

---

## 二、目录结构

上传完成后服务器上是这个形态：

```
/opt/growth/
├── docker-compose.yml
├── .env                      # 600 权限，含三个密钥
├── bootstrap.sh
├── backup.sh
├── backfill-basic-fields.sh  # 存量档案补齐学籍字段（一次性/可重复）
├── backend/
│   ├── Dockerfile            # 精简运行镜像
│   └── app.jar               # 本地 mvn package 产物
├── frontend/
│   ├── Dockerfile
│   ├── nginx.conf
│   └── dist/                 # 本地 npm run build 产物
├── data/
│   ├── files/                # 附件（FILE_DIR）
│   └── export/               # 单人/班级 Excel 临时产物（EXPORT_DIR）
└── backups/                  # 每日 mysqldump + 附件打包
```

---

## 三、本地构建（不要在大陆 4C8G 上跑 Maven/npm）

原因：`backend/Dockerfile` 会在容器内跑 Maven 全量构建，`frontend/Dockerfile` 会在容器内跑 `npm ci`，两者同时进行加 MySQL 常驻内存，4C8G 极易 OOM；构建缓存还会吃掉 1–2 GB 磁盘。

```powershell
# 仓库根目录执行（Windows PowerShell）
mvn -f backend/pom.xml -DskipTests clean package
npm --prefix frontend ci
npm --prefix frontend run build
```

产物：

- `backend/target/student-growth-platform.jar`（约 80 MB）
- `frontend/dist/`（约 2–5 MB）

> 如果必须在服务器上构建（例如没有本地环境），先 `bash bootstrap.sh` 把 swap 配上，然后 `docker compose build backend` 与 `docker compose build frontend` **分开执行**，不要一次 `build` 两个。

---

## 四、上传

```powershell
# 0) 先建目录（scp 的目标目录必须已存在）
ssh root@<公网IP> "mkdir -p /opt/growth/backend /opt/growth/frontend"

# 1) 编排文件与脚本（逐个列出，避免 Windows scp 对通配符处理不一致）
scp -r deploy\backend deploy\frontend root@<公网IP>:/opt/growth/
scp deploy\docker-compose.yml deploy\env.example deploy\bootstrap.sh deploy\backup.sh deploy\README.md root@<公网IP>:/opt/growth/

# 2) 后端 jar
scp backend\target\student-growth-platform.jar root@<公网IP>:/opt/growth/backend/app.jar

# 3) 前端产物
scp -r frontend\dist root@<公网IP>:/opt/growth/frontend/
```

Windows 自带 OpenSSH 客户端即可；不习惯命令行就用 WinSCP 拖拽，路径保持一致。

---

## 五、服务器初始化与密钥

```bash
# 1) 初始化：时区、2G swap、Docker、目录
#    国内机器务必带镜像加速地址，否则 mysql/nginx/temurin 基础镜像大概率拉不下来
#    地址获取：控制台 → 容器镜像服务 ACR → 镜像工具 → 镜像加速器（免费开通）
DOCKER_MIRROR=https://<你的ID>.mirror.aliyuncs.com bash /opt/growth/bootstrap.sh

# 2) 生成三个密钥（三个都换掉，不要用 env.example 里的占位值）
openssl rand -hex 32        # → JWT_SECRET
openssl rand -base64 32     # → ID_CARD_KEY，解码后正好 32 字节
openssl rand -base64 24     # → MYSQL_ROOT_PASSWORD

# 3) 写 .env
cd /opt/growth
cp env.example .env
vi .env                      # 填入上面三个值
chmod 600 .env
```

> 镜像拉取验证：`docker pull mysql:8.0` 能成功再往下走（2026-12 起 `8.0.32` 这个补丁 tag 已从镜像源下线，统一用 `8.0`）。若卡在 `Pulling`，先确认 `docker info` 的 Registry Mirrors 已生效；加速器也有单账号限流，失败重试一次通常就过。

> `ID_CARD_KEY` 上线后**不可更换**：换了历史身份证密文全部解不开。生成后单独存一份到密码管理器/学院密钥库。

### 5.1 可选：启用 AI 简历与现状总结

在 `/opt/growth/.env` 追加以下四行（密钥只放服务端，不要提交）：

```bash
AI_ENABLED=true
AI_BASE_URL=https://maas-api.simple-server.cn/v1
AI_API_KEY=<你的模型密钥>
AI_MODEL=qwen3.8-flash
```

然后只重建后端：`docker compose up -d --build backend`。不需要新增数据库迁移。
未开启时两个 AI 接口返回 `EC-50301`，其它功能不受影响；开启后学生简历会发送到该外部模型服务，启用前请确认学校的数据合规口径。

---

## 六、启动与自检

```bash
cd /opt/growth
docker compose up -d --build
docker compose ps
docker compose logs -f backend        # 观察 Flyway V1→V6 与 "Started GrowthPlatformApplication"
```

预期：四个容器 `healthy`，backend 启动约 40–90 秒（首次 Flyway 建 31 张表）。

```bash
curl -s http://127.0.0.1/api/actuator/health      # {"status":"UP",...}
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1/   # 200
docker stats --no-stream                           # 看内存占用
df -h /
```

---

## 七、验收清单（UAT 前逐项打勾）

| # | 检查 | 通过标准 |
|---|---|---|
| 1 | 健康检查 | `/api/actuator/health` 返回 `UP` |
| 2 | 页面 | 浏览器打开 `http://<IP>/` 到登录页，静态资源无 404 |
| 3 | 登录 | `admin` / `Passw0rd!` 能进（**当天改密**） |
| 4 | 建档 | 新建学生 → 填基本信息 → 提交 → 辅导员审核通过 |
| 5 | 单人 Excel | 导出单人档案，文件头 `PK`、Excel 能打开、中文字段不乱码 |
| 6 | Excel | 班级汇总导出；敏感列导出前二次确认 |
| 7 | 附件 | 上传 10 MB 图片/PDF 成功，落盘在 `data/files/` |
| 8 | 权限 | 用 `viewer9001` 登录，写接口返回 `EC-40303` |
| 9 | 内存 | `docker stats` 全部容器合计 < 7 GiB，无重启记录 |
| 10 | 备份 | 手动跑一次 `backup.sh`，`backups/` 出现 db + files 两个包 |

**演示账号必须处理**（V5 种子）：`admin`、`admin0`、`cou9001`、`cou9003`、`2024010101`、`viewer9001`，密码统一 `Passw0rd!`。UAT 阶段至少全部改密；正式收数据前删掉或停用 40 名演示学生，避免和真实学籍混在一起。

---

## 八、备份与恢复

```bash
chmod +x /opt/growth/backup.sh
/opt/growth/backup.sh                 # 先手动验证一次

# 每天 02:00 执行，保留 14 天
( crontab -l 2>/dev/null; echo '0 2 * * * /opt/growth/backup.sh >> /var/log/growth-backup.log 2>&1' ) | crontab -
```

恢复（演练过一次再上线）：

```bash
# 停业务写入
docker compose stop backend
# 还原数据库
gunzip -c /opt/growth/backups/db-YYYYMMDD-HHMM.sql.gz | docker exec -i growth-mysql sh -c \
  'exec mysql -uroot -p"$MYSQL_ROOT_PASSWORD" "${MYSQL_DATABASE:-student_growth}"'
# 还原附件
tar -xzf /opt/growth/backups/files-YYYYMMDD-HHMM.tar.gz -C /opt/growth/data
docker compose start backend
```

异地一份：控制台给实例打周快照（约 ¥7/月），或把 `backups/` 用 ossutil 同步到 OSS。

---

## 九、日常运维

| 项 | 命令 / 位置 | 频率 |
|---|---|---|
| 磁盘 | `df -h /`，`docker system df` | 每周 |
| 内存 | `docker stats --no-stream` | 每周 / 报障时 |
| 日志 | `docker compose logs --since 1h backend` | 报障时 |
| 清理构建缓存 | `docker builder prune -f` | 上线后一次 |
| 快照 | 控制台 → 快照 → 创建 | 升级前 |
| 应用日志级别 | `.env` 加 `LOG_LEVEL_APP=debug` 后 `docker compose up -d backend` | 排查时，用完改回 |

容量红线：系统盘 >80%（56 GB）时加数据盘或清理备份；MySQL 单表过大先看 `audit_log`、`change_log` 这类流水表。

### 9.1 存量档案回填（一次性，可重复执行）

上线「导入/建档自动物化学籍字段」之前的档案可能只有壳、没有值：学生首次打开基本信息是空白、完成度恒为 0。用下面的脚本补一次，幂等（只补空缺、不覆盖已有值），已归档档案自动跳过：

```bash
# 在服务器 /opt/growth 下执行；密码走环境变量，不进 shell 历史
ADMIN_USER=admin ADMIN_PASSWORD='***' ./backfill-basic-fields.sh
# 只想补基本信息板块（默认就是 BASIC）
SECTION=ALL ADMIN_USER=admin ADMIN_PASSWORD='***' ./backfill-basic-fields.sh
```

返回体里重点看 `updatedProfiles`、`writtenFields`、`failedProfiles`；失败样本会带上 profileId 与原因，失败档案已整条回滚，修完原因后可重跑。每次执行都会写一条 `sys_audit_log`（业务类型 COMPLETION，动作 SYNC）。

---

## 十、HTTPS（可选，有备案域名再做）

1. 阿里云「数字证书管理服务」申请免费 DV 证书，下载 Nginx 格式。
2. 上传到 `/opt/growth/certs/`，在 `docker-compose.yml` 的 frontend 加挂载：
   ```yaml
   volumes:
     - ./certs:/etc/nginx/certs:ro
   ```
3. `nginx.conf` 增加 443 server 块，复用同一组 `location`，并加 80→443 跳转。
4. `docker compose up -d frontend`。

> 没备案就用 IP 访问，但学生档案含身份证等敏感信息，正式收数据前建议把 HTTPS 补上，至少别在公网明文跑一个月。

---

## 十一、到期前（第 3 个月）

```bash
# 1) 全量导出
/opt/growth/backup.sh
# 2) 打包下载
tar -czf /tmp/growth-final-$(date +%F).tar.gz -C /opt/growth backups data .env
# 3) 本地取回
#    scp root@<IP>:/tmp/growth-final-*.tar.gz .
```

顺序很重要：**先备份并验证能解开，再释放实例**。实例释放后磁盘数据不可恢复，快照也会随实例到期清理（保留期以控制台为准）。

---

## 十二、常见故障

| 现象 | 原因 | 处理 |
|---|---|---|
| 镜像拉取超时 / `context deadline exceeded` | Docker Hub 国内不可达 | 配好 ACR 加速器后 `systemctl restart docker`，`docker info` 确认 Registry Mirrors；仍失败隔几分钟重试 |
| 502 Bad Gateway | backend 未 healthy | `docker compose logs backend`，多为 MySQL 没起来或 Flyway 失败 |
| 容器反复重启、退出码 137 | 内存超限被 OOM Kill | `docker stats` 定位；确认 `JAVA_TOOL_OPTIONS` 生效，必要时降 `-Xmx` 到 1536m |
| 登录后立刻退回登录页 | 浏览器残留 mock 令牌，或 JWT_SECRET 变更 | 清站点数据重登录；确认 `.env` 未被改 |
| 导出报 `EC-50003` | 后端生成失败 | `docker compose logs backend` 看堆栈；确认 `EXPORT_DIR` 可写、磁盘未满 |
| 上传大文件 413 | Nginx 限制 | `client_max_body_size` 已是 100m；检查是否绕过 Nginx 直连 |
| Flyway 报 checksum 不一致 | 改过已发布的迁移脚本 | 恢复原脚本，新增变更另起 `V11__*.sql` |
| 磁盘满 | 镜像/日志/备份堆积 | `docker system prune -f`、清旧备份、扩数据盘 |
| 时间差 8 小时 | 容器时区 | 确认 compose 里 `TZ=Asia/Shanghai` 与 `--default-time-zone=+08:00` |

---

## 十三、与原仓库编排的差异

| 项 | 仓库 `docker-compose.yml` | 本方案 | 原因 |
|---|---|---|---|
| 端口 | 80/8080/3306/6379/9000/9001 全发布 | 只发 80 | 避免数据库/Redis 裸奔公网 |
| JVM | `MaxRAMPercentage=75` | `-Xmx2g` | 8G 机器上 75% 会挤死 MySQL |
| MySQL | 默认参数 | buffer pool 1G、binlog 保留 7 天 | 默认 128M 太慢；binlog 不清理会写满盘 |
| Redis | 默认 | 限 256M、noeviction | 只存吊销名单，淘汰会导致登出失效 |
| MinIO | 启用 | 去掉 | 后端未接入，白占内存和端口 |
| 日志 | 无限制 | 50m × 3 轮转 | 3 个月足够写满 70G |
| 镜像构建 | 容器内 Maven/npm | 本地构建 + 精简镜像 | 4C8G 构建易 OOM、占盘 |

---

## 十四、预算版：≤100 元/月（2 核 4G）

如果预算压到 100 元/月以内，4C8G（220 元/月）不成立，唯一可行的是 **轻量应用服务器 2 核 4 GiB / 50 GB ESSD / 200 Mbps**，月付约 60–80 元，3 个月约 200–240 元。

### 配置差异

| 项 | 4C8G 标准版 | 2C4G 预算版 |
|---|---|---|
| 实例 | 4 核 8G / 70G，约 ¥220/月 | 2 核 4G / 50G，约 ¥70/月 |
| JVM 堆 | `-Xmx2g`（容器 3.5G） | `-Xmx1200m`（容器 2G），OOM 即退出重启 |
| MySQL | buffer pool 1G、连接 200 | buffer pool 384M、连接 80、关 performance_schema |
| Redis | 256M / 容器 384M | 96M / 容器 160M |
| DB 连接池 | 20 | 10 |
| 编排文件 | `docker-compose.yml` | `docker-compose.budget.yml` |

```bash
cd /opt/growth
docker compose -f docker-compose.budget.yml up -d --build
```

### 能干什么、不能干什么

| 场景 | 2C4G 预算版 |
|---|---|
| 演示、UAT、几十人同时在线 | ✅ 够用 |
| 每天几十份单人 Excel 导出 | ✅ 够用，单次约 1–2 秒 |
| 全院 4000 人集中填报、峰值 200 并发 | ❌ 明显吃力，CPU 和内存都会顶到上限 |
| 一次批量导出 40 份单人 Excel / 全量班级 Excel | ⚠️ 必须错峰，串行执行；并发导出会 OOM |
| 附件长期大量上传 | ⚠️ 50G 盘更紧，到 70% 就要清理或加盘 |

### 预算版必须做的三件事

1. **2G swap 一定要配**（`bootstrap.sh` 已包含），并确认 `free -h` 里 swap 可用。
2. **导出错峰**：告诉辅导员别在同一分钟点“导出班级”或批量导出单人档案，Excel 一次只跑一个人。
3. **每周看两个数**：`free -h`（swap 用了多少）、`df -h /`（50G 盘到 70% 就处理）。

> 价格参考：同样 4C8G 年付约 1,159 元（折 96 元/月），但一次要付一年，3 个月项目不划算；月付 2C4G 才是 100 元以内的正解。若学校能开到 2 核 8G 的规格（部分活动机型有），优先选它——这套系统吃内存远大于吃 CPU。

---

## 十五、智能体专用型 2 核 6G（99 元/月）

这个规格族（`swas.as.c2m6s30b1c12500.linux`）是给 AI Agent 用的，套餐里绑了 12,500 Credits 的模型额度，**你的平台用不上**；但 99 元拿到 2 核 6 GiB，比 2 核 4G 多 2G 内存，价格仍在 100 元内，对这套吃内存的系统是合适的。

### 三个硬限制（官方文档明写）

| 限制 | 影响 |
|---|---|
| **仅华北2（北京）售卖** | 学校不在京津冀，访问延迟 30–50ms，能接受但不理想 |
| **不支持挂载数据盘、不支持升级配置** | 30 GB 系统盘是天花板，满了只能清理或迁移实例 |
| **2 vCPU 高峰期性能可能波动** | 批量 Excel 导出、集中填报会慢，必须错峰 |

另外：每账号最多保有 1 台；5 天无理由退订在 Credits 有消耗时不适用（不碰 AI 就不会消耗）。

### 购买时这样选

| 项 | 选择 | 说明 |
|---|---|---|
| 规格 | 2 vCPU / 6 GiB / 30 GiB | 截图这个 |
| **镜像** | **系统镜像 → Ubuntu 22.04 LTS** | 关键：不要用应用镜像 |
| 地域 | 北京 | 固定，不可选 |
| 时长 | 3 个月 | 约 297 元 |
| 数量 | 1 | |
| 登录 | 密钥对 | |
| 自动续费 | 关闭 | |

**绝对不要选这些应用镜像**：`DeepSeek Harness`、`OpenClaw`、`Hermes Agent`、`AstroBot`、`Daily Stock Analysis`。它们是跑 AI 智能体的现成环境，装完会占掉 30G 盘的一大块和几百 M 内存，而你的学生成长档案平台是 Spring Boot + MySQL，跟它们没有任何关系，只需要一台干净的 Linux。

### 用哪个编排

```bash
cd /opt/growth
docker compose -f docker-compose.2c6g.yml up -d --build
```

相比 4G 预算版：JVM 堆 1536m、MySQL buffer 768M、Redis 128M、日志 20m×2、binlog 只留 3 天。

### 30G 盘怎么分

| 用途 | 预估 |
|---|---|
| Ubuntu 系统 | 2.5 G |
| Docker 引擎 + 基础镜像 | 2.5 G |
| 业务镜像（backend/frontend） | 0.5 G |
| MySQL 数据 + binlog(3天) | 2–4 G |
| 附件 `data/files` | **≤10 G** |
| 备份（7 天） | 1–2 G |
| 余量 | 5 G |

30G 盘装 4000 名学生的附件不现实，但 3 个月 UAT、几百名学生的材料没问题。备份改成 7 天并同步到 OSS：

```bash
KEEP_DAYS=7 /opt/growth/backup.sh
# crontab 里同样带上：KEEP_DAYS=7 /opt/growth/backup.sh >> /var/log/growth-backup.log 2>&1
```

### 什么时候别选它

- 学校不在北京且对访问速度敏感；
- 预期附件总量超过 10 G（每人多份证书扫描件、照片）；
- 需要长期用、以后要升配——这台不能升配，只能重建迁移。

这三条命中任何一条，回到第四节/十四节的通用型 2 核 4G（50G 盘、可加数据盘），更稳。

---

## 十六、同机部署 DeepSeek Harness（平台 + Agent 工作台）

DSH 是 MIT 开源、基于 Node.js 的 Agent 运行时，**不需要买「DeepSeek Harness」应用镜像**，在 Ubuntu 上 `npm i -g @deepseek-ai/dsh` 就能跑。所以镜像仍然选系统镜像，两者共用一台 2C6G。

### 资源分配（6 GiB / 30 GiB）

| 用途 | 内存 | 磁盘 |
|---|---|---|
| 档案平台四容器 | 4.0 G | 8 G |
| DSH（Node + 依赖 + 工作区） | 0.7 G（systemd 限 1 G） | 2 G |
| 系统 + Docker 引擎 | 0.6 G | 5 G |
| 数据/附件 | — | ≤8 G |
| 备份（7 天）+ 余量 | — | 3 G |

### 部署

```bash
# 1) Node 22（DSH 要求 >=22.19）
curl -fsSL https://deb.nodesource.com/setup_22.x | bash -
apt-get install -y nodejs
node -v && npm -v

# 2) 独立用户与工作区（不要让 Agent 碰到 /opt/growth）
useradd -m -d /opt/dsh -s /bin/bash dsh
mkdir -p /opt/dsh/workspace && chown -R dsh:dsh /opt/dsh

# 3) 安装（以 dsh 用户执行）
su - dsh -c 'npm i -g @deepseek-ai/dsh && dsh --version && dsh doctor'

# 4) 配模型 API Key（百炼或套餐内模型服务，按控制台入口为准）
#    具体配置文件位置以 `dsh doctor` / Web UI 首次引导为准

# 5) systemd 托管（只监听 127.0.0.1）
cp /opt/growth/dsh.service /etc/systemd/system/dsh.service
systemctl daemon-reload
systemctl enable --now dsh
systemctl status dsh --no-pager
```

### 访问方式（不要暴露公网）

DSH Web UI 默认在 `127.0.0.1:3080`，用 SSH 隧道访问：

```bash
# 本地执行
ssh -N -L 3080:127.0.0.1:3080 root@<公网IP>
# 浏览器打开 http://127.0.0.1:3080
```

不要把 3080 加到安全组/防火墙，也不要用 Nginx 直接反代到公网——它没有内置的多用户鉴权。

### 额度是共享的，必须分开算

套餐里的 12,500 Credits 是**月度**模型额度，用尽后平台自动限流为 0。如果平台 AI 和 DSH 共用一个额度，Agent 跑几次长任务就可能把平台当月的报告生成能力吃光。建议：

- **平台 AI 走百炼独立 API Key**（按量计费，一份报告几分钱），额度独立、账单可查；
- **Credits 只留给 DSH**，用完就停，不影响业务。

### 什么时候要停掉 DSH

```bash
systemctl stop dsh     # 批量导出、集中填报期间
systemctl start dsh    # 平时再开
```

2 核 CPU 上，DSH 跑构建/批处理任务时，平台导出会明显变慢；两者不要同时做重活。
