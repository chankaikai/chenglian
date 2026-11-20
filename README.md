# 澄链 · 供应链协同管理系统（精简重写版）

Spring Boot 3 + Vue 3 + MySQL 8，「液态玻璃」风格，Docker 一键部署。

本仓库是对旧版（角色过多、模块臃肿）的重写：只保留 **4 个角色**——系统管理员（ADMIN）、采购方（BUYER）、供应商（SUPPLIER）、仓储物流管理员（WH_ADMIN），围绕
「需求 → 报价 → 订单 → 接单 → 生产反馈 → 发货申请 → 仓储审核/出入库/物流单 → 在途 → 收货通知 → 采购方验收 → 自动对账单 → 供应商确认 → 结算」主流程实现。

保留自旧版的能力：整体 UI、登录页、工作台、云上云、站内信、群组空间、审批中心、数据中心、系统设置、系统管理（用户/部门/角色/日志/数据迁移）。

## 启动（Docker Desktop）

1. 在项目根目录执行 `docker compose up -d --build`（或在 `docker-compose.yml` 上右键 Compose Up）。
2. 浏览器访问 http://localhost ，账号 `admin`，初始密码 `admin123`，登录后请先修改密码。
3. 构建报 `Temporary failure in name resolution` 时，在 Docker Desktop → Settings → Docker Engine 加入 `"dns": ["223.5.5.5", "8.8.8.8"]` 后重启再构建。

端口：前端 80/443，后端本机端口 18080（容器内仍是 8080，避开 Windows 对 8080 的保留），MySQL 映射本机 13307（可用 `MYSQL_HOST_PORT` 修改）。浏览器访问走前端 80/443，后端本机端口只用于直接调试。

## 本地开发（IDEA 运行后端）

MySQL 和 Redis 仍用 Docker，后端在 IDEA 里运行，前端用 `npm run dev`：

1. 起数据库和 Redis（端口映射到本机 3306 / 6379，与后端默认配置一致）：
   `docker compose -f docker-compose.dev.yml -p scm-dev up -d`
   本机 3306 或 6379 已被占用时，加环境变量换端口，例如 `MYSQL_DEV_PORT=13306 REDIS_DEV_PORT=16379`，并在 IDEA 运行配置里同步设置 `DB_PORT`、`REDIS_PORT`。
2. IDEA 用 JDK 17 打开 `backend/pom.xml`，安装并启用 Lombok（Settings → Build → Compiler → Annotation Processors → Enable annotation processing）。
3. 运行共享配置 `ScmApplication`（仓库 `.run/` 目录，IDEA 会自动识别；没有的话手动新建 Spring Boot 配置，主类 `com.chenglian.scm.ScmApplication`）。它已设置 `SERVER_PORT=18080`（避开 Windows 对 8080 的保留）和 `UPLOAD_DIR=项目目录/data/uploads`。数据库密码、Redis 密码用默认值时无需设置，改过则加 `DB_PASSWORD`、`REDIS_PASSWORD`。
4. 前端：`cd frontend && npm install && npm run dev`，访问 http://localhost:5173 。开发时前端把 `/api` 代理到 `frontend/.env.development` 里的 `VITE_API_TARGET`（默认 `http://localhost:18080`）。
5. 本地开发的数据在 Docker 数据卷 `dev_mysql_data`、`dev_redis_data`，与完整部署的数据互不干扰。运维页的备份目录、异地副本、慢查询等依赖容器环境的功能在本地运行时可能显示不全，不影响业务功能。

## 版本记录（每个版本一个分支，依次累加）

| 分支 | 内容 |
| --- | --- |
| v1.0-base | 精简底座：删除采购/组装/销售/财务/计划/质检/人事/主数据等旧业务模块，角色收敛为 4 个；保留登录与账号安全、工作台、云上云、站内信、群组空间、审批中心、数据中心、系统设置、系统管理；新增后台权限分区（`/api/sc/buyer|supplier|wms|admin|common`）、部门人员直接调动、通用单据详情组件 |
| v1.1-master-data | 管理员主数据：供应商档案与合作状态、供应商账号关联、资质审核、物料分类（属性模板）、商品 SPU/SKU（包装换算如 1箱=24件）、供货关系、仓库与库位、流程配置（5 条预置规则）、公告（发布后站内信通知）；表驱动 CRUD 与配置驱动的 `BizPage` 页面；演示主数据 |
| v1.2-demand-quote-order | 采购方：需求发布/撤回/关闭、报价查看与选定、订单创建（按流程规则审批）/取消/重新提交/重新排期；供应商：需求查看与报价、我的报价、订单接单/拒单、生产反馈（预计完成晚于交期自动延期预警）；通用单据详情（含生产反馈）；「待我办理」清单与站内信通知；管理员数据导出 |
| v1.3-fulfillment | 供应商发货申请（数量/物流方式/单号/照片，可部分发货）与撤销；仓储物流管理员审核、生成物流单、在途节点与延迟预警、到达、收货确认（自动入库+通知采购方验收，短收生成异常）；入库/出库（先进先出，库存不足提示补货或换供应商）、批次库存与汇总、库存流水、上下限预警、异常处理；采购方物流追踪；发货单详情；流程指引新增发货待办 |
| v1.4-accept-settle | 采购方收货验收（实收/合格数量、结论、照片，不合格自动生成异常）、退换货申请（按流程规则审批）→ 供应商补发/退款 → 仓储退货出库 → 办结；验收合格自动生成对账单 → 采购方核对发票 → 供应商确认/异议 → 应付账单 → 结算，订单随之关闭；供应商质检报告（图片）、验收结果、绩效（交期达成率/验收合格率/响应及时率）；比价页增加历史验收合格率与交期达成率；采购方历史查询 |
| v1.5-count-dashboard | 库存盘点（账面快照→录入实盘→完成盘点自动调整库存并登记差异异常）；工作台新增按角色的业务指标；主链路看板登记需求/订单/发货/退换货/对账五个环节及卡点；管理员数据看板（近 6 个月订单与采购额、订单状态分布、供应商采购额排名、各仓库库存） |
| v1.6-ops-security | 个人信息去掉银行卡；运维与安全页：服务器监控（CPU/内存/磁盘/数据库连通与连接数）、接口监控（调用次数/失败/耗时/慢请求，进程内统计）、数据库整库备份与恢复（每天 02:00 自动备份、保留份数可配、恢复前自动再备份、需输入 RESTORE）、IP 白名单（单 IP 或 IPv4 网段，启用前校验不会锁死自己）、系统配置；登录 IP 审计和操作审计沿用日志审计页。**未做：**备份不含附件文件，不支持增量备份/时间点恢复；HTTPS 与 HTTP 跳转由 nginx 负责，页面只报告状态；CORS 目前允许任意来源；备用恢复码、7 天免登录/刷新 Token 未做 |
| v1.7-demo-data | 数据中心增加发货单、库存（按批次）、验收单、对账单四个可导出的数据集（仅系统管理员） |
| v1.8-pay-bank | 采购方付款结算时选择付款银行（带银行标识的选择面板）并可填流水号，记录到应付账单；对账列表显示收款账户（开户行+尾号）和付款信息；银行 Logo 放在 `frontend/src/assets/banks/`，没放时显示色块。系统只记录付款信息，不真实划转资金 |
| v1.9-cleanup | 清理冗余：删除无人引用的 DocDetail、CrudController、StepBuilder、CrudPage.vue、serverTime.js 及几个未使用的常量/导入；业务列表里重复的物料名、数量单位格式化抽成 `utils/bizFmt.js`，不改变功能 |
| v1.9.1-port-config | 后端本机端口可配置（`BACKEND_HOST_PORT`，默认 8080），解决 Windows 上 8080 被保留导致容器无法启动 |
| v1.9.2-port-18080 | 后端本机端口固定为 18080:8080 |
| v1.10-no-meeting | 取消在线会议功能：去掉 livekit 容器及其环境变量、nginx 的会议信令与录制上传转发、vite 代理、前端 livekit 依赖、管理台 livekit 检查命令、会议数据表建表语句、后端 livekit 配置、部署文档里的会议排障；顺带去掉未使用的 echarts 依赖。已有数据库里的旧会议表不会被删除，也不影响运行 |
| v1.11-profile-edit | 去掉协同办公里的「部门文件与交接」（前后端、菜单、路由、建表）；后端启动时自动删除旧的 mt_meeting、mt_attendee、cloud_handover_notice 三张表；删除用户时一并释放其云上云空间；个人信息维护页新增本人可改的姓名、性别、身份证号、手机号（唯一性与格式校验，打码值视为不修改），保存后刷新页面与右上角姓名，切换标签页时重新读取以避免显示旧数据 |
| v1.12-redis | 新增 Redis 7 容器（AOF 每秒落盘、独立数据卷、密码保护、内存上限 48MB），后端通过 `KvStore` 使用：命令提示框身份核验的失败计数与锁定、个人信息小眼睛验证的失败计数与锁定，后端重启不再丢失；Redis 故障时自动退回进程内存，不影响登录与业务。业务数据仍全部在 MySQL，Redis 只存可丢失的临时计数 |
| v1.13-security | 安全加固：跨域默认只允许同源，需要时用环境变量 `CORS_ORIGINS` 指定；启动时检查 JWT_SECRET / ADMIN_PASSWORD / DB_PASSWORD / REDIS_PASSWORD 是否仍是出厂默认值，默认只告警，设 `SCM_STRICT=true` 则拒绝启动；新增 2FA 备用恢复码（8 个、一次性、只存哈希，个人信息维护页生成，登录验证码框可直接输入，管理员重置 2FA 时一并清除）；生产 compose 补上 Redis 服务 |
| v1.14-reliability | 可靠性：整库备份改为一致性快照（所有表同一时间点），写完立即读回校验并记录 SHA-256，恢复前先校验；每份备份自动复制到异地目录（宿主机 `BACKUP_HOST_DIR`，默认 `./backup-offsite`，应指向另一块磁盘/网络盘）；MySQL 开启 binlog 保留 7 天，可配合整库备份做时间点恢复（步骤见 docs/PITR.md）；两步验证登录票据与失败计数迁入 Redis，后端重启不再让正在登录的人失效 |
| v1.14.1-card-networks | 更正付款选择：由各大银行改为支付机构（Visa、Mastercard、银联 UnionPay、美国运通 American Express、其他方式/银行转账），面板、对账列表、后端校验同步修改，旧记录里的银行代码自动归为「其他方式」。官方 Logo 图片需自行放到 `frontend/src/assets/pay-orgs/`（文件名 visa / mastercard / unionpay / amex，见该目录 README），没放时显示首字母圆标；供应商档案里的银行字段不受影响 |
| v1.15-gaps | 补功能缺口：质检报告除图片外支持上传 PDF / Word / Excel（单个 ≤10MB，非图片文件点击下载，下载接口加 nosniff）；运维页「接口监控」底部新增 MySQL 慢查询明细（MySQL 以表方式记录超过 1 秒的查询，可刷新/清空）；管理员命令提示框 `oobe\sysdata` 加载演示数据时同时生成 4 张演示订单（已结算全流程含付款、运输中、生产中、待接单） |
| v1.16-tests | 补自动化测试（JUnit 5 + Mockito，不依赖数据库）：账号字段校验与身份证/手机号生成、Redis 键值存储及故障时退回内存、2FA 备用恢复码（一次性、只存哈希）、默认密钥启动检查、个人信息打码、支付机构白名单、验收结论与对账金额计算；为可测试性把验收结论和对账金额抽成独立方法。运行：`cd backend && mvn test`；订单流转、库存增减、审批等依赖数据库的流程尚无自动化测试 |
| v1.17-refresh-token | 登录页新增「7 天内免登录」：登录成功后签发刷新令牌（服务端只存哈希，存 Redis，总有效期 7 天），访问令牌过期时前端静默换新并重试原请求，多个请求同时过期只刷新一次；刷新令牌每次轮换、绑定会话版本，被踢下线、改密码、重置 2FA、账号停用/删除后自动失效，维护期间只放行管理员；需要 2FA 的高权限角色（管理员、经理级）和被强制 2FA 的账号不发放刷新令牌；退出登录时撤销。顺带清理界面词典里已删功能（会议、部门文件与交接）的词条 |
| v1.17.1-more-card-orgs | 支付机构扩充到 12 家：Visa、Mastercard、银联、美国运通、JCB、Discover、大来卡、Maestro、RuPay、Mir、Elo、Troy，另有「其他方式 / 银行转账」；Logo 文件名与代码见 `frontend/src/assets/pay-orgs/README.md` |
| v1.17.2-wallets | 付款方式补全并分组展示：卡组织 12 家；电子钱包/第三方支付 7 家（微信支付、支付宝、云闪付、PayPal、Apple Pay、Google Pay、Samsung Pay）；其他（银行转账/电汇、其他方式）。对账页列名改为「付款方式」；Logo 文件名见 `frontend/src/assets/pay-orgs/README.md` |
| v1.17.3-backup-cleanup | 自查修正：备份写完后校验不通过时，删除磁盘上的坏文件及校验文件，不留残留 |
| v1.17.4-dev-compose | 本地开发支持：新增 `docker-compose.dev.yml`（只起 MySQL 与 Redis，映射本机 3306/6379，容器与数据卷独立），IDEA 共享运行配置 `.run/ScmApplication.run.xml`（端口 18080、上传目录在项目 data/ 下），前端开发代理地址可用 `VITE_API_TARGET` 配置；README 增加「本地开发」步骤 |
| v1.17.5-fix-photowall | 修复 v1.15 起 PhotoWall.vue 的语法错误（`if` 后漏了花括号）导致前端构建失败；并用 node 对全部前端脚本做语法检查、对近期改动的模板做标签配对检查 |
| v1.17.6-pay-logos | 放入 19 个付款方式 Logo（224×128 透明 PNG，均 ≤30KB）；Maestro 的字标原为白色、在白底上看不见，已改为深灰；银行转账、其他方式两项未提供图片，显示首字母圆标 |
| v1.17.7-fix-cors | 修复登录返回 403：v1.13 把跨域改成「默认不放行」后，经 nginx 反代、HTTPS 或 Vite 开发代理访问时，浏览器带的 Origin 与后端看到的 Host 端口/协议对不上，被 Spring 直接拒绝。现改为：来源主机名与请求主机名相同即放行（端口、协议可不同），其他来源仍只放行 `CORS_ORIGINS` 里列出的；新增单元测试 |

> 说明：每个版本在交付时均未经过完整编译与浏览器实测（开发环境无法联网下载依赖），仅做了语法与引用的静态检查，部署时如遇构建报错请贴日志。
