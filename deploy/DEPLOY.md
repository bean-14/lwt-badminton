# LWT 课程预约系统 · Docker Compose 部署手册

> 适合谁：没部署过、刚接触 Linux 的新手。
> 覆盖范围：**后端（Spring Boot）+ 管理端 Web（Vue）**，连同它依赖的 MySQL、Redis、RabbitMQ 一起用 Docker Compose 启动。
> 不含：微信小程序、HTTPS/域名证书、微信真实通知、阿里云 OSS。
> 目标机器：一台全新的 Ubuntu 22.04 / 24.04 或 Alibaba Cloud Linux 3 云服务器，系统盘 40G 以上。
> 内存：**2 核 4G 最省心；2 核 2G 也能跑**（先执行 `bash setup-swap.sh 2` 加 swap 并做小内存适配，见 §7.1）。

---

## 0. 心急版（完整说明在后面，第一次做建议按顺序看）

在 Windows 的 PowerShell / 终端里：

```powershell
ssh root@你的公网IP
```

连上服务器后，依次执行：

```bash
# 1) 安装 Docker（Ubuntu 用官方脚本；Alibaba Cloud Linux 3 用附录 A 的 dnf 命令）
curl -fsSL https://get.docker.com | sh

# 2) 下载后端和前端（两个目录必须是同级的）
cd ~
git clone -b master  https://github.com/bean-14/lwt-badminton.git lwt
git clone -b develop https://github.com/bean-14/lwt-badminton.git lwt-badminton-frontend

# 3) 生成随机密码配置
cd ~/lwt/deploy
bash init-env.sh http://你的公网IP

# 4) 2 核 2G 小内存机器：先加 2G swap（2 核 4G 可跳过这一步）
bash setup-swap.sh 2

# 5) 启动（2 核 2G 建议先 docker compose build backend、docker compose build web 分开构建，再 docker compose up -d）
docker compose up -d
docker compose ps
```

第一次构建要下载镜像和依赖，2 核 4G 通常 **5～20 分钟**，2 核 2G 会更慢（具体见 §7.2）。完成后浏览器打开 `http://你的公网IP`，用 `admin / admin123` 登录，然后**立刻改掉默认密码**（见第 8 节）。

---

## 1. 部署完是什么样

```
你的浏览器
   │  http://服务器公网IP  (80 端口)
   ▼
┌─────────────── 服务器上的 Docker ───────────────────────────────┐
│  web (Nginx)                                                   │
│   ├─ /             → 前端 dist 静态页面                        │
│   ├─ /api/...      → backend:8080（去掉 /api 前缀）            │
│   │                   包括 WebSocket /api/ws-native            │
│   └─ /uploads/...  → backend:8080/uploads/（本地头像）         │
│                                                                │
│  backend (Spring Boot, 8080，不对外)                           │
│     ├─ mysql:3306      数据库 lwt_booking                      │
│     ├─ redis:6379      登录会话 / 在线状态                     │
│     └─ rabbitmq:5672   新预约异步通知                          │
│                                                                │
│  持久化数据卷：mysql-data / redis-data / rabbitmq-data / uploads-data │
└────────────────────────────────────────────────────────────────┘
```

- 只有 Nginx 的 80 端口暴露到公网；MySQL / Redis / RabbitMQ / 后端都只在 Docker 内部网络，不开放端口。
- 数据保存在 Docker 数据卷里，`docker compose down`（不带 `-v`）不会删数据；重建容器、重新部署也不丢。
- 所有密码/密钥都在 `deploy/.env`（已被 `.gitignore` 忽略，不会进 Git）。

部署完成后你会用到这些文件（都在仓库的 `deploy/` 目录）：

| 文件 | 作用 |
|---|---|
| `docker-compose.yml` | 定义 5 个服务 |
| `.env.example` | 环境变量模板（不要直接当 `.env` 用） |
| `init-env.sh` | 一键生成带随机密码的 `.env` |
| `setup-swap.sh` | 2 核 2G 小内存服务器加 2G swap（§7.1） |
| `nginx/default.conf` | Nginx 配置：静态页面 + `/api/` 反代 + WebSocket upgrade + `/uploads/` |
| `backup.sh` | 备份数据库 + 头像 |
| `DEPLOY.md` | 本手册 |

仓库根目录还有：`Dockerfile`（后端多阶段构建）、`.dockerignore`。

---

## 2. 买服务器

第一次做，选大厂的“轻量应用服务器”最省事：

| 项目 | 建议 |
|---|---|
| 厂商 | 阿里云 / 腾讯云 都可以（学生优惠、新用户活动以官网为准） |
| 配置 | **2 核 4G** 最省心；**2 核 2G 也能跑**（内存紧，先按 §7.1 加 swap 并做小内存适配）。只有要跑真实 500 并发压测才需要 4 核 8G |
| 镜像 / 系统 | **首选 Ubuntu 24.04 / 22.04 LTS（64 位）**；**Alibaba Cloud Linux 3 也可以**（装 Docker 看附录 A）；别选 Windows 或已停止维护的 CentOS 7 |
| 系统盘 | 40G 以上（镜像和构建缓存比较占空间） |
| 带宽 | 3M 以上够用；按量/套餐按自己情况 |
| 登录方式 | 设置 **root 密码**（或云厂商的密钥），并记下来 |

> 系统镜像一般不影响价格。能选 Ubuntu 就选 Ubuntu；如果没有/就想要阿里云自家的，选 **Alibaba Cloud Linux 3** 也完全没问题——其余步骤相同，只是装工具和 Docker 的命令换成 dnf（附录 A）。

⚠️ 买的时候 / 买完后找“**防火墙**”或“**安全组**”，**入方向**只放行：

| 端口 | 用途 |
|---|---|
| 22 | SSH 登录（建议限制来源 IP，不熟可以先不动） |
| 80 | HTTP 访问网站 |
| 443 | HTTPS（以后配域名证书用） |

**不要**放行 3306（MySQL）、6379（Redis）、5672 / 15672（RabbitMQ）、8080（后端）——这套配置本来也没有把它们映射到公网。

记下控制台里显示的**公网 IP**（例如 `123.45.67.89`）。

> 域名先不用买。先用 `http://公网IP` 验证通过；以后想用域名再领域名、解析、做 HTTPS。服务器在中国大陆时，域名建站还需要 ICP 备案（要等一两周）。

---

## 3. 连上服务器

Windows 10/11 自带 SSH。按 `Win + X` → 选“终端 / Windows PowerShell”，输入：

```powershell
ssh root@你的公网IP
```

- 第一次连接会问 `Are you sure you want to continue connecting (yes/no/[fingerprint])?` → 输入 `yes` 回车。
- 然后提示输密码：**屏幕上不会显示任何字符（连星号都没有），这是正常的**，输完直接回车。
- 成功时提示符会变成类似 `root@iZxxxx:~#`。

如果你在控制台设置的系统用户叫 `ubuntu`，就 `ssh ubuntu@IP`，进去后 `sudo -i` 切成 root。
实在连不上，可以用云厂商控制台自带的“**远程连接 / 登录（WebShell）**”先打开网页终端。

连上后先装几个基础工具（很多系统自带，执行一次没坏处）：

```bash
apt-get update
apt-get install -y git curl openssl
```

> 如果系统是 **Alibaba Cloud Linux 3**：不要用上面的 apt，改成 `dnf install -y git curl openssl wget`；Docker 的安装也改用**附录 A**，不要用 `get.docker.com`。

---

## 4. 安装 Docker

> 这一节适用于 **Ubuntu / Debian**。**Alibaba Cloud Linux 3 请直接跳到附录 A**，装完 Docker 后回来从第 5 节继续。

在服务器上执行官方安装脚本：

```bash
curl -fsSL https://get.docker.com | sh
```

如果下载很慢或超时，可以试阿里云镜像：

```bash
curl -fsSL https://get.docker.com | sh -s docker --mirror Aliyun
```

验证安装成功、并确认 Docker 会开机自启：

```bash
docker --version
docker compose version          # 需要 Compose v2（显示 v2.x 或 v5.x 都可以）
systemctl enable --now docker
```

> 如果 `docker compose version` 报“not a docker command”，执行
> `apt-get install -y docker-compose-plugin` 再试。

---

## 5. 下载代码（两个目录要放在同一层）

```bash
cd ~
git clone -b master  https://github.com/bean-14/lwt-badminton.git lwt
git clone -b develop https://github.com/bean-14/lwt-badminton.git lwt-badminton-frontend
```

说明：原仓库把三端放在同一个 Git 仓库的不同分支——后端在 `master`，前端在 `develop`，小程序在 `wechat`。这里只下前两个。

检查一下目录对不对：

```bash
ls ~/lwt/deploy/docker-compose.yml
ls ~/lwt-badminton-frontend/Dockerfile
```

两条命令都应该打印出文件路径。最终目录应当是：

```
~/lwt/                          ← 后端 + deploy/
~/lwt/deploy/docker-compose.yml
~/lwt-badminton-frontend/       ← 前端（根目录就是前端工程）
```

⚠️ 两个文件夹必须放在同一个父目录、名字保持 `lwt` 和 `lwt-badminton-frontend`（因为 compose 里的构建路径是按“同级目录”写的）。

---

## 6. 生成配置（随机密码）

```bash
cd ~/lwt/deploy
bash init-env.sh http://你的公网IP
```

把 `http://你的公网IP` 换成真实地址，例如：

```bash
bash init-env.sh http://123.45.67.89
```

脚本会自动生成 `deploy/.env`（权限 600），里面是随机的 MySQL root 密码、应用数据库密码、Redis 密码、RabbitMQ 密码、JWT 密钥，并把 CORS 白名单设成你给的地址。

**这个参数怎么填？** 就填以后浏览器地址栏里网址的“协议 + 主机 + 端口”，不带末尾 `/`：

| 访问方式 | 参数 |
|---|---|
| `http://123.45.67.89` | `bash init-env.sh http://123.45.67.89` |
| 换了端口 8080：`http://123.45.67.89:8080` | `bash init-env.sh http://123.45.67.89:8080`（之后还要按第 10 节 FAQ 改 `HTTP_PORT`） |
| 域名 HTTPS：`https://lwt.example.com` | `bash init-env.sh https://lwt.example.com`（需要先配好 HTTPS） |

- 填错的话登录请求会被后端 CORS 拒绝。之后改：`nano .env` 修改 `CORS_ALLOWED_ORIGINS=`，保存（Ctrl+O 回车，Ctrl+X 退出），再执行 `docker compose up -d backend`。
- 脚本检测到已有 `.env` 时不会覆盖（避免改了数据库密码连不上旧数据）。
- `.env` 里有真实密码：**不要** `cat .env` 发到群里或截图，**不要**提交到 Git。

---

## 7. 启动

### 7.1 2 核 2G 小内存服务器：先加 swap（2 核 4G 及以上可跳过）

```bash
cd ~/lwt/deploy
bash setup-swap.sh 2     # 创建并启用 2G swap，写入 fstab（重启后仍生效）
free -h                  # Swap 那一行显示约 2.0Gi 就成功了
```

swap 就是拿系统盘上的一小块空间当“应急内存”：速度比内存慢，但能避免构建或内存高峰时进程被系统直接杀掉。
本项目已经按 2G 小内存调好了默认值（后端容器上限 768m、JVM 最大堆约 460m；MySQL 关闭 performance_schema、限制 80 个连接、调小缓冲池），你不用改配置。

### 7.2 构建并启动

**2 核 2G：建议分开构建**，一次只跑一个，更省内存：

```bash
cd ~/lwt/deploy
docker compose build backend
docker compose build web
docker compose up -d
```

**2 核 4G 及以上**可以直接一条命令：

```bash
cd ~/lwt/deploy
docker compose up -d --build
```

- 第一次会拉取镜像（mysql、redis、rabbitmq、maven、jre、node、nginx）并构建后端和前端，**2 核 4G 通常 5～20 分钟，2 核 2G 会更慢**，取决于服务器网络和 CPU。中途输出停住是正常的，耐心等；SSH 断了重跑当前那条命令即可（Docker 会复用已完成的步骤）。
- 出现 `Started` / 回到命令提示符后，检查：

```bash
docker compose ps
```

正常时 5 个服务都在运行：`mysql`、`redis`、`rabbitmq`、`backend` 显示 `healthy`，`web` 显示 `running`。第一次启动 `backend` 可能需要几十秒才变 healthy（2 核 2G 更慢些，多等一会），`web` 会等它健康后再启动。

看日志（`Ctrl + C` 只是退出查看，不会停容器）：

```bash
docker compose logs -f --tail=100 backend
```

等后端起来后，浏览器打开：

```
http://你的公网IP
```

应看到登录页。用演示管理员账号 **`admin` / `admin123`** 登录，能进后台看板、用户管理、场地管理等页面，就说明部署成功了。

### 命令行验证（可选）

在服务器上执行（不用登录浏览器）：

```bash
curl -s http://127.0.0.1/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}'
```

返回的 JSON 里包含 `"code":200` 和 `"token":"..."` 就说明 Nginx 反代和登录都通了。

---

## 8. 上线前必做的安全加固

这套数据库初始化脚本带的是**公开的演示账号和密码**，正式分享地址前务必处理：

1. **改掉管理员密码**（在服务器上执行；先把第一行引号里的示例改成你自己的新密码，12～32 位，建议只用字母、数字和 `-` `_`）：

```bash
cd ~/lwt/deploy
NEW_PASSWORD='LwtAdmin-2026-xyz'     # ← 把引号里的示例改成你自己的强密码

LOGIN=$(curl -s http://127.0.0.1/api/auth/login -H 'Content-Type: application/json' -d '{"username":"admin","password":"admin123"}')
TOKEN=$(echo "$LOGIN" | grep -o '"token":"[^"]*"' | cut -d'"' -f4)
USER_ID=$(echo "$LOGIN" | grep -o '"userId":[0-9]*' | cut -d: -f2)
echo "userId=$USER_ID, token已获取: ${TOKEN:0:12}..."

curl -s -X PUT "http://127.0.0.1/api/admin/user/${USER_ID}/password" \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d "{\"password\":\"$NEW_PASSWORD\"}"
```

   返回 `"code":200` 表示成功，之后旧的 `admin123` 就不能用了。请把新密码记在安全的地方。

2. **处理演示账号**：登录 Web 后台 →「用户管理」，在教练 / 学生列表里重置密码，或把用不到的演示账号禁用。`coach1 / coach123`、`student1 / student123` 这些账号的密码在项目说明里是公开的。
3. **确认防火墙只开了 22 / 80 / 443**；MySQL、Redis、RabbitMQ 不要开。
4. **不要把 `.env` 和 `application-local.yml` 发给别人 / 上传到网盘 / 提交 Git。**
5. 有条件的话，之后配置 SSH 密钥登录并关闭密码登录（属于加分项，不影响现在跑起来）。

---

## 9. 日常维护

以下命令都在服务器的 `~/lwt/deploy` 目录下执行。

### 查看状态 / 日志

```bash
cd ~/lwt/deploy
docker compose ps
docker compose logs -f --tail=100 backend
docker compose logs -f --tail=100 web
```

只看最近日志：`docker compose logs --tail=50 backend`
重启：`docker compose restart backend`（只重启后端）

### 停止 / 启动（数据保留）

```bash
docker compose down     # 停止并删除容器，数据卷保留
docker compose up -d    # 再启动
```

> ⚠️ **千万不要在正式环境执行 `docker compose down -v`**：`-v` 会删除数据卷 = 删库 + 删头像。

### 更新代码后重新部署

```bash
cd ~/lwt && git pull
cd ~/lwt-badminton-frontend && git pull
cd ~/lwt/deploy && docker compose up -d --build
```

如果更新说明里要求执行数据库迁移 SQL，按说明单独执行（本次部署的自动初始化只在数据库第一次为空时执行）。

### 备份

```bash
cd ~/lwt/deploy
bash backup.sh
ls -lh backups/
```

会生成两个文件：`lwt_booking_日期时间.sql`（数据库）和 `uploads_日期时间.tar.gz`（头像）。
另外建议把 `deploy/.env` 也单独抄一份保存在安全的地方（不要放在公开网盘）——恢复时还需要里面的数据库密码。
**备份要下载到自己的电脑保存**，在 Windows 上另开一个终端：

```powershell
scp root@你的公网IP:~/lwt/deploy/backups/* C:\Users\Lenovo\Desktop\lwt-backup\
```

（先建好本地文件夹；也可以使用 WinSCP 等工具拖文件。）

想自动每天备份，可以 `crontab -e` 加一行（路径按你实际用户名调整）：

```
0 3 * * * cd /root/lwt/deploy && bash backup.sh >> /root/lwt/deploy/backups/backup.log 2>&1
```

**恢复**（会覆盖当前数据，操作前先想清楚）：

```bash
cd ~/lwt/deploy
docker compose exec -T mysql sh -c 'exec mysql -uroot -p"$MYSQL_ROOT_PASSWORD" --default-character-set=utf8mb4 lwt_booking' < backups/lwt_booking_日期时间.sql
docker compose exec -T backend tar xzf - -C /app/uploads < backups/uploads_日期时间.tar.gz
```

---

## 10. 常见问题

**Q：`docker compose up -d --build` 报“请先执行 bash init-env.sh 生成 .env”。**
→ 没在 `~/lwt/deploy` 目录，或没生成 `.env`。`cd ~/lwt/deploy && bash init-env.sh http://你的公网IP`。

**Q：浏览器打不开 / 一直转圈。**
→ ① 云厂商防火墙（安全组）有没有放行 TCP 80？② 打开的是不是公网 IP 而不是内网 IP？③ 在服务器上 `curl -sI http://127.0.0.1/` 若返回 200，说明服务正常，是网络/防火墙问题。

**Q：页面出现 502 Bad Gateway。**
→ 后端还没启动完或启动失败。等 30 秒再刷新；还不行看 `docker compose logs --tail=100 backend`，常见是数据库连接失败（检查 `.env` 是否被改过，见下一条）。

**Q：登录按钮点了没反应，浏览器控制台有 CORS 报错。**
→ `.env` 的 `CORS_ALLOWED_ORIGINS` 必须和你浏览器地址栏的“协议+主机+端口”**完全一致**（`http` 与 `https`、端口、`www` 都算不同）。改 `.env` 后执行 `docker compose up -d backend` 生效。

**Q：我改了 `.env` 里的 `MYSQL_PASSWORD`，后端连不上数据库了。**
→ MySQL 只在数据卷第一次创建时读取 `.env` 里的密码，之后改 `.env` 不会改数据库里的密码。新手最稳的做法：把密码改回原来的值再 `docker compose up -d`。如果这是全新部署、旧数据不要了：`docker compose down -v`（会清空数据！）再 `docker compose up -d --build`。

**Q：80 端口被占用（或想用别的端口）。**
→ `nano .env` 把 `HTTP_PORT=80` 改成如 `HTTP_PORT=8080`，同时把 `CORS_ALLOWED_ORIGINS` 改成 `http://你的公网IP:8080`（容器里从 80 映射到宿主机的 8080，浏览器要带端口）。保存后 `docker compose up -d`，并且云厂商防火墙放行对应端口。

**Q：`docker compose up` 下载镜像很慢 / 超时。**
→ 国内服务器访问 Docker Hub 可能不稳定。在云厂商的“容器镜像服务”里找镜像加速地址，写入 Docker 配置后重试：

```bash
cat >/etc/docker/daemon.json <<'EOF'
{ "registry-mirrors": ["https://你的镜像加速器地址"] }
EOF
systemctl restart docker
cd ~/lwt/deploy && docker compose up -d --build
```

（加速地址用云厂商控制台给你的专属地址；公共镜像站经常变，这里不写死。）

**Q：`docker compose ps` 里 backend 是 unhealthy 或重启。**
→ `docker compose logs --tail=200 backend` 看报错；常见原因：`.env` 口令改过（上一条）、服务器内存不足（看 `docker stats`；2 核 2G 先确认做过 §7.1 的 swap）、镜像/依赖下载中断导致构建不完整（重跑构建）。

**Q：2 核 2G 构建/运行时卡住、容器退出码 137，或 SSH 很卡。**
→ 这通常是内存不够。按顺序处理：① 确认执行过 `bash setup-swap.sh`（`free -h` 的 Swap 行应有约 2.0Gi）；② 重新构建前先 `docker compose down` 停掉容器释放内存（数据不会丢），构建完再 `docker compose up -d`；③ 还不行就加大 swap：`swapoff /swapfile && rm /swapfile && bash setup-swap.sh 4`；④ 实在不行再考虑升级内存。空闲时可用 `docker stats` 看哪个容器占内存多。

**Q：服务器重启后服务会自动起来吗？**
→ 会。compose 里每个服务都设了 `restart: unless-stopped`，Docker 也默认开机自启（确认 `systemctl is-enabled docker` 返回 enabled）。

**Q：我想恢复成演示数据 / 清空重来。**
→ 仅限放弃全部数据时：`docker compose down -v`（删数据库、Redis、RabbitMQ、头像卷）然后 `docker compose up -d --build`；MySQL 会重新执行 `sql/schema.sql` 写入演示数据。

**Q：怎么看容器名字 / 手动进数据库？**
→ `docker compose ps` 查看状态；`docker compose exec mysql mysql -uroot -p lwt_booking`（回车后输入 `.env` 里的 root 密码）可进入 MySQL 命令行；`docker compose exec backend sh` 进入后端容器。

---

## 11. 之后可以再做

- **绑定域名 + HTTPS**：买域名 → 添加 A 记录指向服务器公网 IP → 用 `certbot` 申请 Let's Encrypt 证书，在 Nginx 加 443 的 `server`，把 `.env` 的 `CORS_ALLOWED_ORIGINS` 改成 `https://你的域名` 并 `docker compose up -d backend`。大陆服务器记得先 ICP 备案。配好后前端 WebSocket 会自动用 `wss://你的域名/api/ws-native`。
- **微信小程序**：需要已备案 HTTPS 域名、微信公众平台 AppID 和合法域名配置，还要把小程序 `BASE_URL` 改成 `https://你的域名`。本项目当前微信订阅消息仍是 Mock，详见根目录 README。
- **用阿里云 OSS 存头像**：把 `.env` 加 `AVATAR_STORAGE=oss` + `OSS_ENDPOINT/OSS_BUCKET/OSS_ACCESS_KEY_ID/OSS_ACCESS_KEY_SECRET`，改用 OSS 后 `/uploads/` 反代就不再需要（当前用本地卷 `uploads-data` 没问题）。
- **把本机已有数据迁到服务器**：本次用的是 `sql/schema.sql` 全新初始化（自带演示数据）。如果你要把本机 `lwt_booking` 的真实数据搬上去，请先说明再做，不要直接在线上库上重跑 `schema.sql`（它会 DROP TABLE 重建！）。

---

## 12. 本次部署已知限制

- 没有配置 HTTPS / 域名，先用 `http://IP` 访问；HTTP 明文传输密码，只适合验收/临时演示，长期对外请尽快上 HTTPS。
- 没有部署微信小程序；微信订阅消息仍为 Mock。
- 头像用本地数据卷 `uploads-data`，没有接 OSS；备份脚本会一并打包。
- `sql/schema.sql` 只在 `mysql-data` 数据卷首次初始化为空时自动执行；之后更新代码不会自动迁移表结构。将来若项目要求增量迁移，需按项目更新说明执行对应 `sql/migration_*.sql`。
- 2 核 2G 机器加 2G swap 后能跑，但速度会比 4G 机器慢（尤其是首次构建、更新镜像时）；这是用时间换内存，不是性能推荐配置。

---

## 附录 A：Alibaba Cloud Linux 3 怎么装 Docker

Alibaba Cloud Linux 3 用 `dnf`，**不要**执行 Ubuntu 的 `apt-get`，也**不要**用 `get.docker.com` 一键脚本；按阿里云官方文档的 dnf 方式安装。装完 Docker 后，回到第 5 节继续（后面的步骤完全一样）。

```bash
# 基础工具（wget 没装的话）
dnf install -y git curl openssl wget

# 添加 Docker CE 软件源（阿里云内网镜像）
wget -O /etc/yum.repos.d/docker-ce.repo http://mirrors.cloud.aliyuncs.com/docker-ce/linux/centos/docker-ce.repo
sed -i 's|https://mirrors.aliyun.com|http://mirrors.cloud.aliyuncs.com|g' /etc/yum.repos.d/docker-ce.repo

# Alibaba Cloud Linux 3 的 dnf 源兼容插件
dnf -y install dnf-plugin-releasever-adapter --repo alinux3-plus

# 安装 Docker 社区版 + containerd + buildx + Compose 插件
dnf -y install docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin

# 启动并设置开机自启
systemctl enable --now docker

# 验证
docker --version
docker compose version
```

命令参考阿里云官方文档 [安装并使用Docker和Docker Compose](https://www.alibabacloud.com/help/zh/ecs/user-guide/install-and-use-docker)（若控制台页面有更新，以最新文档为准）。镜像拉取慢/超时看第 10 节 FAQ 的镜像加速器。

> 其它系统：Debian 12 也可以直接按 Ubuntu 的 `apt-get` / `get.docker.com` 方式；CentOS 7 已停止维护、Windows Server 不要选，都不推荐。
