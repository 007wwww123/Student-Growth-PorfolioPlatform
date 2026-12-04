# 服务器上线 Checklist · 2C6G 智能体专用型（重置 Ubuntu 版）

> 目标机：2 核 6 GiB / 30 GiB SSD / 公网 `120.79.220.138` / 到期 2027-03-04
> 编排：`docker-compose.2c6g.yml`（4 容器，只对外发布 80）
> 预计耗时：**40–70 分钟**，其中拉镜像 5–15 分钟
> 原则：**本地构建，服务器只运行**。2 核上跑 Maven/npm 必 OOM。

---

## 阶段 0 · 控制台操作（5 分钟）

- [ ] 确认 30G 系统盘里没有要保留的东西（新机器应为空）
- [ ] 点「重置系统」→ 更换镜像 → 系统镜像 **Ubuntu 22.04 LTS 64 位**
  - 若只提供「重置为初始镜像」：实例 → 更多 → **更换操作系统**
  - 两个入口都没有：5 天内可退订重购（Credits 未消耗时），直接买 Ubuntu 镜像的机器
- [ ] 重置后设置 root 密码（或绑定密钥对），记下来
- [ ] 防火墙：放行 **22、80**；443 等有域名再加
  - **不要**放行 3306 / 6379 / 8080 / 3080
- [ ] 记下公网 IP（重置后一般不变）

> 重置会清空系统盘。DSH 应用镜像和它占用的 80 端口会一起消失，这正是我们要的。

---

## 阶段 1 · 登录体检（2 分钟）

```bash
ssh root@120.79.220.138
cat /etc/os-release | head -3     # 期望 Ubuntu 22.04.x
nproc; free -h; df -h /           # 期望 2 核 / 6.0Gi / 30G（可用 ≥26G）
date                              # 期望 CST
```

- [ ] 系统是 Ubuntu 22.04.x
- [ ] 内存 ≈ 6.0 GiB，根分区可用 ≥ 26 GB
- [ ] 时间正确（不对就 `timedatectl set-timezone Asia/Shanghai`）

---

## 阶段 2 · 上传脚本 + 初始化（5 分钟）

```powershell
# 本地 PowerShell，在 成长档案 目录
ssh root@120.79.220.138 "mkdir -p /opt/growth/backend /opt/growth/frontend /opt/growth/backups /opt/growth/data/files /opt/growth/data/export"
scp deploy\bootstrap.sh deploy\backup.sh deploy\docker-compose.2c6g.yml deploy\env.example root@120.79.220.138:/opt/growth/
```

```bash
# 服务器
DOCKER_MIRROR=https://<你的ID>.mirror.aliyuncs.com bash /opt/growth/bootstrap.sh
```

`bootstrap.sh` 做四件事：时区 → 2G swap → 装 Docker → 建目录。镜像加速地址在**控制台 → 容器镜像服务 ACR → 镜像工具 → 镜像加速器**（免费开通）。

- [ ] `free -h` 能看到 2.0Gi swap
- [ ] `docker --version`、`docker compose version` 都有输出
- [ ] `docker info | grep -A2 'Registry Mirrors'` 有你的加速地址
- [ ] `docker pull mysql:8.0` 能成功（`8.0.32` 已下线；拉不动先解决镜像源，别往下走）

---

## 阶段 3 · 本地构建（10–20 分钟）

**源码不在本工作区**（`成长档案\` 里只有 `deploy\` 编排）。源码在 GitHub：

`https://github.com/007wwww123/Student-Growth-PorfolioPlatform.git`（默认分支已到 PR #50）

```powershell
# 本机 schannel 报 SEC_E_NO_CREDENTIALS 时，必须加 -c http.sslBackend=openssl
git -c http.sslBackend=openssl clone https://github.com/007wwww123/Student-Growth-PorfolioPlatform.git C:\Users\lenovo\Desktop\sgp
cd C:\Users\lenovo\Desktop\sgp
```

本机已有 **JDK 17、Node 24、Git**，**缺 Maven**（仓库也没有 `mvnw`）。装一个：

```powershell
# 方式一：便携版（推荐，不动系统环境）
Invoke-WebRequest https://dlcdn.apache.org/maven/maven-3/3.9.9/binaries/apache-maven-3.9.9-bin.zip -OutFile $env:TEMP\maven.zip
Expand-Archive $env:TEMP\maven.zip -DestinationPath D:\tools -Force
$env:Path = "D:\tools\apache-maven-3.9.9\bin;" + $env:Path
mvn -v

# 方式二：有 scoop/choco 的话
# scoop install maven    /    choco install maven -y
```

构建：

```powershell
mvn -f backend/pom.xml -DskipTests clean package
npm --prefix frontend ci
npm --prefix frontend run build
```

- [ ] `backend\target\student-growth-platform.jar`（实测 59.3 MB）
- [ ] `frontend\dist\index.html` 存在（实测 68 个文件 / 0.47 MB）
- [ ] 构建过程无 OOM；`npm ci` 若报 engines 不匹配，改 `npm install`

> **2026-12-04 14:35 已构建完成**（commit `2700421`，含 PR #51「敏感列导出改页面二次确认」）：
> `_build\growth-release-2700421.tar.gz`（53.3 MB），内含 `backend\app.jar`（59.2 MB）、`frontend\dist`（107 文件）与 `VERSION`。
> **阶段 3 可跳过**，直接走阶段 4 的 tar 上传方式。
> 注意：PR #51 删除了敏感导出的管理员审批接口并新增 Flyway V11，**前后端必须成对部署**，只换一侧会报接口不存在。
>
> 本机构建的两个坑（已踩过）：
> 1. `npm ci` 会因 postinstall 子进程被沙箱拦（`spawn EPERM`），需 `--ignore-scripts`；
> 2. `npm run build` 的 esbuild 需要管道子进程，必须在放开的权限下执行，否则同样 `spawn EPERM`。

---

## 阶段 4 · 上传产物（5 分钟）

```powershell
scp deploy\backend\Dockerfile        root@120.79.220.138:/opt/growth/backend/
scp backend\target\student-growth-platform.jar root@120.79.220.138:/opt/growth/backend/app.jar
scp deploy\frontend\Dockerfile deploy\frontend\nginx.conf root@120.79.220.138:/opt/growth/frontend/
scp -r frontend\dist root@120.79.220.138:/opt/growth/frontend/
```

**更省事的方式（已打好包，一条命令）**：

```powershell
scp _build\growth-release-2700421.tar.gz root@120.79.220.138:/opt/
```

```bash
mkdir -p /opt/growth && tar -xzf /opt/growth-release-2700421.tar.gz -C /opt/growth && rm /opt/growth-release-2700421.tar.gz
```

- [ ] 服务器上 `/opt/growth/backend/` 有 `Dockerfile` + `app.jar`
- [ ] `/opt/growth/frontend/` 有 `Dockerfile`、`nginx.conf`、`dist/`

---

## 阶段 5 · 生成密钥与 .env（3 分钟）

```bash
cd /opt/growth
cp env.example .env

openssl rand -hex 32       # → JWT_SECRET
openssl rand -base64 32    # → ID_CARD_KEY（解码后 32 字节）
openssl rand -base64 24    # → MYSQL_ROOT_PASSWORD

vi .env                    # 填上面三个值，DB_NAME 保持 student_growth
chmod 600 .env
```

- [ ] 三个值都换掉了，不是 `CHANGE_ME_*`
- [ ] `ID_CARD_KEY` 另存一份到密码管理器（**上线后不可更换**，换了历史身份证密文全解不开）

---

## 阶段 6 · 启动与自检（5 分钟 + 首次启动 2 分钟）

```bash
cd /opt/growth
docker compose -f docker-compose.2c6g.yml up -d --build
docker compose -f docker-compose.2c6g.yml ps
docker compose -f docker-compose.2c6g.yml logs -f backend
```

等日志出现 `Started GrowthPlatformApplication`（首次 Flyway 建表约 40–90 秒），然后 `Ctrl+C` 退出日志。

```bash
curl -s http://127.0.0.1/api/actuator/health          # {"status":"UP"...}
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1/   # 200
docker stats --no-stream                              # 四容器合计 < 5.5G
```

- [ ] 四个容器都是 `healthy`
- [ ] 健康检查返回 `UP`
- [ ] 首页返回 200
- [ ] 内存没顶到 6G、没出现重启

---

## 阶段 7 · 对外验收（10 分钟）

- [ ] 控制台防火墙已放行 80
- [ ] 浏览器打开 `http://120.79.220.138/` 到登录页，静态资源无 404
- [ ] `admin` / `Passw0rd!` 能登录（**当天改密**）

| # | 检查 | 通过标准 |
|---|---|---|
| 1 | 健康检查 | `/api/actuator/health` = `UP` |
| 2 | 建档 | 新建学生 → 填基本信息 → 提交 → 辅导员审核通过 |
| 3 | 单人 Excel | 导出能打开、中文不乱码 |
| 4 | 班级汇总 | 导出成功，敏感列二次确认生效 |
| 5 | 附件 | 上传 10 MB 图片/PDF，落盘 `data/files/` |
| 6 | 权限 | `viewer9001` 登录，写接口返回 `EC-40303` |
| 7 | 内存 | `docker stats` 合计 < 5.5 GiB |
| 8 | 备份 | 手动跑 `backup.sh`，`backups/` 出现 db + files 两个包 |

---

## 阶段 8 · 首日必做（20 分钟）

```bash
# 1) 演示账号处理（V5 种子：admin/admin0/cou9001/cou9003/2024010101/viewer9001，密码统一 Passw0rd!）
#    UAT 阶段至少全部改密；正式收数据前删掉或停用 40 名演示学生

# 2) 备份验证
chmod +x /opt/growth/backup.sh
KEEP_DAYS=7 /opt/growth/backup.sh
( crontab -l 2>/dev/null; echo '0 2 * * * KEEP_DAYS=7 /opt/growth/backup.sh >> /var/log/growth-backup.log 2>&1' ) | crontab -

# 3) 打快照（控制台 → 快照 → 创建）
# 4) 确认 swap 生效
free -h
```

- [ ] 演示账号已改密/停用
- [ ] 备份两件套生成，且能 `gunzip -c` 解开
- [ ] 上线前快照已打
- [ ] swap 已挂载

---

## 阶段 9 · AI 接入（可选，二期再做）

现在只验证「能通」，不改代码：

```bash
curl -sS https://maas-api.simple-server.cn/v1/chat/completions \
  -H "Authorization: Bearer $AI_API_KEY" -H "Content-Type: application/json" \
  -d '{"model":"qwen4-max","messages":[{"role":"user","content":"回复 ok"}]}'
```

- [ ] 控制台「API Key 管理」能复制完整 key（当前是打码的；「重置」会让旧 key 立即失效）
- [ ] 上面的 curl 返回正常回复（不是 401）

三条红线（详见 [AI能力接入方案建议.md](../AI能力接入方案建议.md)）：

1. Key **只放服务器环境变量**，绝不进前端产物或 git；
2. 12,500 Credits/月 与 DSH 共用，平台 AI 建议另开按量计费 key；
3. 身份证、家庭经济、心理自评**不出服务器**；AI 产物只进 `ai_draft`，确认后才进正式档案。

---

## 阶段 10 · 红线与到期

| 项 | 阈值 | 处理 |
|---|---|---|
| 根分区 | > 70%（21G） | 清旧备份、`docker system prune -f` |
| 附件 `data/files` | > 8G | 归档到 OSS/校内存放，别硬塞 |
| 容器内存 | 合计 > 5.5G | 降 `-Xmx` 或错峰导出 |
| 备份保留 | 7 天 | 2C6G 默认 `KEEP_DAYS=7` |
| 到期 | 2027-03-04 | **先** `backup.sh` + 打包下载 + 验证能解开，**再**释放实例 |

该规格**不支持挂数据盘、不支持升配**，30G 是天花板。4000 人长期使用不现实，3 个月试点没问题。

---

## 附 A · 故障速查

| 现象 | 原因 | 处理 |
|---|---|---|
| 拉镜像 `context deadline exceeded` | Docker Hub 国内不可达 | 配 ACR 加速 → `systemctl restart docker` → `docker info` 确认 |
| 502 Bad Gateway | backend 未 healthy | `docker compose logs backend`，多为 MySQL 未起或 Flyway 失败 |
| 容器反复重启，退出码 137 | OOM | 把 `-Xmx1408m` 降到 `1200m`，确认 swap 生效 |
| 上传 413 | Nginx 体积限制 | 已是 100m；检查是否绕过 Nginx 直连 |
| 登录后立刻退回登录页 | 浏览器残留旧令牌 / JWT_SECRET 变过 | 清站点数据；确认 `.env` 没被改 |
| 时间差 8 小时 | 容器时区 | 确认 `TZ=Asia/Shanghai` 与 `--default-time-zone=+08:00` |
| `docker compose` 命令不存在 | 只装了旧版 compose | `apt install docker-compose-plugin` 或重跑 bootstrap |
| 磁盘满 | 镜像/日志/备份堆积 | `docker system prune -f`、删旧备份 |

## 附 B · 一键核对

```bash
cd /opt/growth && \
docker compose -f docker-compose.2c6g.yml ps && \
curl -s http://127.0.0.1/api/actuator/health && echo && \
curl -s -o /dev/null -w 'web %{http_code}\n' http://127.0.0.1/ && \
df -h / | tail -1 && free -h | head -2
```

## 附 C · 开工前还缺的信息

1. 源码仓库能否直接 clone（私有仓库需要 token 或已登录的凭据）；
2. ACR 镜像加速地址（`https://<ID>.mirror.aliyuncs.com`）；
3. root 密码或密钥对；
4. 是否已有现成的 `student-growth-platform.jar` 和 `dist/`（有的话阶段 3 可跳过）。

---

## 时间线

| 阶段 | 耗时 | 卡点 |
|---|---|---|
| 0 重置镜像 | 5 min | 控制台操作 |
| 1 体检 | 2 min | — |
| 2 初始化 | 5 min | 拉 Docker 镜像源 |
| 3 本地构建 | 10–20 min | 首次 `npm ci` 最慢 |
| 4 上传 | 5 min | 80 MB jar 上传 |
| 5 密钥 | 3 min | — |
| 6 启动 | 5 min | 首次 Flyway |
| 7 验收 | 10 min | — |
| 8 首日 | 20 min | — |
