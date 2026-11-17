# 运维脚本

| 脚本 | 作用 |
|---|---|
| `backup.sh [目录]` | 备份数据库 + 上传文件，自动只保留最近 14 份 |
| `restore.sh <db包> [uploads包]` | 恢复（需输入 yes 确认） |

## 数据库结构升级策略
- 全新部署：`db/init.sql` 建库建表。
- 老库升级：后端启动时 `SchemaPatch` 自动 `ALTER TABLE ADD COLUMN`（已存在则忽略），所以**升级前先 backup.sh，再 `docker compose -p scm up --build`**即可，不需要手工迁移。
- 新增字段时同时改 `db/init.sql` 与 `SchemaPatch`，两处保持一致。
- 日后表结构变更变复杂（改类型、迁移数据）再引入 Flyway；目前规模下 SchemaPatch 够用，引入它需要给现有库做基线，风险大于收益。

## 生产部署提示
务必在 `.env` 中设置 `DB_PASSWORD`、`JWT_SECRET`、`ADMIN_PASSWORD`，不要使用默认值；`.env` 已在 .gitignore 中。

## 小内存服务器部署（推荐：服务器不构建）
1. 把代码推到 GitHub，Actions 会自动构建前后端镜像并推到 GHCR（`.github/workflows/build-images.yml`，也可在 Actions 页手动运行）。
2. 第一次需要让服务器能拉镜像：GitHub 头像 → Packages 里把两个镜像设为 Public，或在服务器 `docker login ghcr.io`（用有 read:packages 权限的 token）。
3. 服务器上只需要 `docker-compose.prod.yml`、`db/init.sql` 和 `.env`：
   `docker compose -p scm -f docker-compose.prod.yml pull && docker compose -p scm -f docker-compose.prod.yml up -d`
4. 必须在服务器上构建时：先 `sudo ./scripts/add-swap.sh 6` 加 6G swap（构建很慢，但能成功）。

## 2GB 内存服务器怎么配（v0.68）
内存预算（合计约 1.5GB，剩余给系统缓存）：MySQL ≤520MB（缓冲池 160MB）、后端 ≤720MB（JVM 堆 400MB）、LiveKit ≤200MB、nginx ≤80MB。
1. **服务器不要构建**，用上面的预构建镜像方案；
2. 加 swap 作安全垫：`sudo ./scripts/add-swap.sh 2`（2GB 机器建议 2~4G，仅防突发，平时不应大量使用）；
3. 不开会议功能时可停掉 LiveKit 再省约 100MB：`docker compose -p scm stop livekit`（会议页面将不可用）；
4. 用 `docker stats --no-stream` 看各容器实际内存；后端若经常被 OOM 杀掉（`docker inspect chenglian-backend` 里 OOMKilled=true），把 `mem_limit` 和 `-Xmx` 同步调大。

## IP 与归属地（v0.70）
- 后端从 nginx 转发的 `X-Real-IP` 取访问者真实 IP。若日志里 IP 仍是 172.x/10.x 这类内网地址，说明 Docker 把外部连接做了地址转换（常见于 Docker Desktop / 部分云厂商网络），需要让 nginx 容器直接看到真实来源地址（Linux 服务器一般默认就可以）。
- 归属地来自在线接口（whois.pconline.com.cn、ip-api.com），服务器需要能访问外网；查询失败不影响业务，10 分钟后重试。归属地只到城市级别，不是门牌地址。

## 正式 HTTPS（v0.74）
系统自带的是**自签名证书**，浏览器会提示"不安全"。要换成正式证书（浏览器不再报警告，摄像头/屏幕共享也能用）：
1. 你需要一个**域名**，并解析到服务器 IP。⚠️ 服务器在中国大陆时，域名要先**备案**，否则 80/443 端口会被运营商拦截。
2. 二选一：
   - **云厂商免费证书**（阿里云、腾讯云等都有免费 DV 证书）：下载 Nginx 格式，把证书改名为 `fullchain.pem`、私钥改名为 `privkey.pem`，放进项目的 `certs/` 目录。
   - **Let's Encrypt**：`./scripts/letsencrypt.sh 你的域名 你的邮箱`（自动申请并放进 `certs/`，每 60 天再运行一次续期）。
3. 在 `.env` 里加一行 `FORCE_HTTPS=1`（http 自动跳转 https），然后 `docker compose -p scm up -d`。
4. 以后访问 `https://你的域名`。`certs/` 里的 pem 文件已被 .gitignore 忽略，不会被提交到仓库。

### 服务器在国内、没有备案域名时（毕设/内部使用推荐）
继续用自签名证书，但让使用者的电脑"信任"它，浏览器就不再报警告：
1. 在 `.env` 里写 `HOST_IP=服务器公网IP`，重启前端（`docker compose -p scm up -d frontend`），证书会按这个 IP 重新生成。
2. 导出证书：`docker cp chenglian-frontend:/etc/nginx/certs/scm.crt .`
3. Windows：双击 `scm.crt` → 安装证书 → 选"本地计算机" → 选"将所有的证书都放入下列存储"→ 浏览 → **受信任的根证书颁发机构** → 完成。重启浏览器后访问 `https://服务器IP` 即无警告。（macOS：钥匙串访问里导入并设为"始终信任"。）
4. 每台要用的电脑都要装一次。证书有效期 825 天，保存在持久卷里，重建容器不会变。

## 在线会议连不上（提示「连接会议服务失败」）

会议的信令走 nginx 的 `/livekit/`，音视频走单独的端口，部署到云服务器时要三件事都对：

1. **容器在运行**：`docker ps` 里能看到 `chenglian-livekit`。没有的话 `docker logs chenglian-livekit --tail 50` 看原因，再 `docker compose -p scm up -d livekit`。
2. **HOST_IP 是公网 IP**：在 `.env` 里写 `HOST_IP=服务器公网IP`，然后 `docker compose -p scm up -d livekit frontend`。不写的话 livekit 会对外宣告 127.0.0.1，别人的浏览器连不上媒体。
3. **防火墙放行端口**：腾讯云轻量服务器在控制台「防火墙」里添加规则：TCP `7881`、UDP `50000-50100`（另外 80/443 本来就要开）。只开 TCP 7881 也能通，但会慢一些。

另外浏览器出于安全限制，只有 https 或 localhost 才能打开摄像头和麦克风；用 http 访问公网 IP 时只能旁听、不能开摄像头。
