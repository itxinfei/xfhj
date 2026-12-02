<div align="center">
  <a href="https://gitee.com/itxinfei/xfhj">
    <img src="docs/brand/banner.png" alt="心飞呼叫 · XINFEI CALL CENTER" width="100%" />
  </a>

  <h3>心飞呼叫 · 开源 AI 呼叫中心</h3>
  <p><strong>Asterisk 22 内核 · AI 与人工同一条通话链 · 多租户运营台 · 单仓单包交付</strong></p>

  <p>
    <a href="https://gitee.com/itxinfei/xfhj"><img src="https://img.shields.io/badge/Gitee-xfhj-c71d23?style=flat-square&logo=gitee&logoColor=white" alt="Gitee"></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-2563eb?style=flat-square" alt="License"></a>
    <img src="https://img.shields.io/badge/JDK-25-f97316?style=flat-square" alt="JDK 25">
    <img src="https://img.shields.io/badge/Spring%20Boot-4.0.10-6db33f?style=flat-square&logo=springboot&logoColor=white" alt="Spring Boot">
    <img src="https://img.shields.io/badge/Asterisk-22%20LTS-0ea5e9?style=flat-square" alt="Asterisk">
    <img src="https://img.shields.io/badge/Vue-3.5-42b883?style=flat-square&logo=vuedotjs&logoColor=white" alt="Vue">
    <img src="https://img.shields.io/badge/status-v1.0.9%20%C2%B7%20alpha-f59e0b?style=flat-square" alt="Status">
  </p>

  <p>
    <b>GitHub Pages</b>
    <a href="https://itxinfei.github.io/xfhj/"><b>🌐 官网</b></a> ·
    <a href="https://itxinfei.github.io/xfhj/demo/admin/"><b>🖥 后台演示</b></a> ·
    <a href="https://itxinfei.github.io/xfhj/demo/admin/softphone.html"><b>📞 H5 软电话</b></a>
    <br>
    <b>Cloudflare</b>
    <a href="https://itxinfei-xfhj.pages.dev/xfhj/"><b>🌐 官网</b></a> ·
    <a href="https://itxinfei-xfhj.pages.dev/xfhj/demo/admin/"><b>🖥 后台演示</b></a> ·
    <a href="https://itxinfei-xfhj.pages.dev/xfhj/demo/admin/softphone.html"><b>📞 H5 软电话</b></a>
  </p>

  <p>
    <a href="#二界面">界面</a> ·
    <a href="#五坐席怎么用">坐席上手</a> ·
    <a href="#七八种对接方式">对接方式</a> ·
    <a href="#八架构">架构</a> ·
    <a href="#十快速开始">快速开始</a> ·
    <a href="#十三路线图">路线图</a>
  </p>
</div>

## 一、一句话

电话进来，交给 AI 或人工，记好账、分好租户——全在一套能编译、能打包、能继续演进的工程里。

后端、管理端、SQL、部署脚本、压测工具、验收文档同仓维护。**17 个 Maven 模块、110 条接口路由、13 个真实页面、21 项多租户隔离断言。**

## 二、界面

<table>
  <tr>
    <td width="50%"><img src="docs/images/readme-seat.png" alt="坐席管理" /></td>
    <td width="50%"><img src="docs/images/readme-outbound.png" alt="外呼任务" /></td>
  </tr>
  <tr>
    <td align="center"><b>坐席管理</b> · 工号、分机、SIP 账号、并发、启停</td>
    <td align="center"><b>外呼任务</b> · 并发、间隔、时间窗、号码进度</td>
  </tr>
  <tr>
    <td width="50%"><img src="docs/images/readme-agent.png" alt="AI 智能体" /></td>
    <td width="50%"><img src="docs/images/readme-tenant.png" alt="租户后台" /></td>
  </tr>
  <tr>
    <td align="center"><b>智能体管理</b> · 厂商、模型、音色、提示词、启停</td>
    <td align="center"><b>租户后台</b> · 租户、配额、资源用量、操作审计</td>
  </tr>
</table>

<img src="docs/images/readme-dashboard.png" alt="工作台" width="100%" />

**工作台**：今日通话、AI 完成率、在线坐席、平均通话时长，四个数直接取自话单统计接口，不是前端写死的占位。

<table>
  <tr>
    <td width="64%"><img src="docs/images/readme-nav-open.png" alt="抽屉式导航" /></td>
    <td width="36%"><img src="docs/images/readme-mobile.png" alt="手机端" width="230" /></td>
  </tr>
  <tr>
    <td align="center"><b>抽屉式导航</b> · 点左上角汉堡滑出，不常驻、不占内容宽度</td>
    <td align="center"><b>手机端</b> · 390px 宽度下筛选自动换行，表格转卡片</td>
  </tr>
</table>

## 三、九个硬指标

**一、Asterisk 22 LTS 全链路打通。** PJSIP 信令、AGI 控制、AudioSocket 媒体流、AMI 事件四件套齐活，呼入、呼出、排队、录音、话单全在 PBX 里完成，不在应用层模拟电话。

**二、AI 和人工坐席共用一条腿。** 同一个中继、同一套路由、同一份录音、同一张话单。AI 转人工不是换系统，是换接听对象。

**三、多租户做到物理资源级。** 队列、分机、中继、DID 全部带租户命名空间，跨租户写 401、停用租户 403、作用域令牌带审计，21 项隔离断言全部通过。

**四、单仓单包，一条命令出交付物。** `build.ps1` 后端 + 前端一起构建，`package.ps1` 直接产出 `release/xfhj-*.zip`；前端类型不过不产包。

**五、技术栈不将就。** JDK 25、Spring Boot 4.0.10、MyBatis-Flex 1.11.8、Vue 3.5、Vite 8、Ant Design Vue 4。不为了兼容旧环境把版本压回去。

**六、实时语音是 20ms 帧级。** AudioPacer 匀速投喂、实时打断、静默引导、挂机结束语全链路跑通，实时模型适配器可插拔，换厂商不改主流程。

**七、容量有实测，不是估算。** 单机 16 vCPU 跑 200 路 AI 并发、20cps 起呼：SIPp **200/200 全通、媒体建连 0 失败、会话 0 错误**；300 路压出真实拐点。数据在 [`docs/16`](docs/16-模拟压测工具与首轮基线.md)。

**八、门面是设计过的。** Logo、App 图标、Banner、空状态插画、16 枚模块图标全套输出 512px 母版，一套视觉语言覆盖全站；导航是抽屉式（点汉堡滑出，不常驻占宽），二级页统一标题 + 面包屑，390px 窄屏筛选换行、表格转卡片，一屏到手机都不用改代码。设计规范与 token 写死在 `DESIGN.md`，配色、间距、圆角只用变量，stylelint 卡裸值和 `!important`。

**九、一个大模型 Key 都不填，也能跑起来。** 这是很多 AI 项目死在第一屏的地方：Spring AI 的模型自动配置拿不到 Key 就直接抛异常，服务连起来的机会都没有。这里在启动最早期按厂商逐个判断，没配 Key 的厂商自动配置整体排除（当前依赖下 12 个），话务、坐席、工单、话单、报表照常工作，只有意图识别、情绪分析、槽位抽取退化成规则匹配；配了 Key 重启即自动装载，代码和镜像一个字节都不用改。无 Key 14.3 秒起、有 Key 13.4 秒起，`/model/ai-status` 同步翻转，管理端据此给配置引导而不是报错；带 `probe=true` 能真实打一次模型，实测千问首字返回 1.05 秒。

## 四、模块全景

<img src="docs/images/brand/icon-set-sheet.png" alt="心飞呼叫模块图标" width="100%" />

## 五、坐席怎么用

坐席不用装插件、不用学 PBX：一个 13MB 的 MicroSIP 便携版，填四个字段，底部变绿就能拨号。仓库自带免安装副本 `docs/MicroSIP-3.23.6/`，账号凭据由 `POST /xfhj-aster/seat/{seatId}/client-profile` 现取现用。

<table>
  <tr>
    <td width="50%" align="center"><img src="docs/images/readme-microsip-account.png" alt="MicroSIP 账号配置" width="290" /></td>
    <td width="50%" align="center"><img src="docs/images/readme-microsip-main.png" alt="MicroSIP 注册在线" width="300" /></td>
  </tr>
  <tr>
    <td align="center"><b>第一步 · 填账号</b><br><sub>服务器 192.168.20.88，用户名 / 登录名 2002，传输 UDP</sub></td>
    <td align="center"><b>第二步 · 在线</b><br><sub>底部绿灯、右下角分机 2002，号码框已填 8888</sub></td>
  </tr>
  <tr>
    <td width="50%" align="center"><img src="docs/images/readme-microsip-call.png" alt="MicroSIP 通话日志" width="420" /></td>
    <td width="50%" align="center"><img src="docs/images/readme-microsip-cdr.png" alt="MicroSIP 呼叫记录" width="300" /></td>
  </tr>
  <tr>
    <td align="center"><b>第三步 · 接通 AI</b><br><sub>已连接 8888，PCMU 8 kHz / 64 Kbit/s<br>多通话模式（singleMode=0）的通话窗口</sub></td>
    <td align="center"><b>第四步 · 通话留痕</b><br><sub>8888 两通、70001 会议、1001 / 3003 分机</sub></td>
  </tr>
</table>

**四步上线：**

第一，打开 `docs/MicroSIP-3.23.6/MicroSIP.exe`，点右上角箭头选「编辑账户」，快捷键 `Ctrl+M`。

第二，照着账号页填四行：账户名称、用户名、登录名都填分机号（`2002`），SIP 服务器与域名填 `192.168.20.88`，密码从接入配置 API 取，传输固定 `UDP`。

第三，点「保存」，底部状态灯变绿、右下角显示分机号，就是注册成功。刷新注册 `300` 秒、保持在线 `15` 秒是默认值，NAT 环境别改小。

第四，拨号：4 位分机内部互拨，`70001` 进会议，`8888` 直连 AI 智能体。

四张图都是现场截的，不是设计稿：账号页写着 `SIP 服务器 192.168.20.88 / 用户名 2002 / 传输 UDP`；通话窗口那行日志是 `已连接 8888（192.168.20.88 B: PCMU @ 8 kHz, 64Kbit/s, 未加密）`；呼叫记录里 `8888` 两通、`70001` 会议、`1001 / 3003` 内部分机全部真实拨出。

**通话界面有两种模式，坐席默认用单通话。** 上面那张「8888」窗口是 `singleMode=0` 的多通话模式（Call Manager）：每通电话占一个标签，暂停 / 转移 / 会议 / 结束呼叫单独一块面板，多占一屏。改成 `singleMode=1` 后，拨号、通话状态、挂断都在主窗口里完成，不再弹第二个窗口。

<img src="docs/images/microsip-single-mode.png" alt="单通话模式" width="240" />

*单通话模式现场截图：拨 8888 后同窗口显示「已连接 1:09」，红色「结束呼叫」，底部绿灯 2002。*

| 模式 | 配置 | 界面 | 能力取舍 |
| --- | --- | --- | --- |
| 单通话（坐席默认） | `singleMode=1` | 一个窗口，拨号盘上方直接显示通话状态 | 不支持多路并发、咨询转、会议 |
| 多通话 Call Manager | `singleMode=0` | 主窗口 + 通话窗口，带通话标签和状态日志 | 支持多路、咨询转、会议 |

改模式必须退出程序再改 ini，否则退出时会被内存里的旧值覆盖：

```powershell
Stop-Process -Name MicroSIP
(Get-Content 'docs/MicroSIP-3.23.6/MicroSIP.ini') -replace '^singleMode=0$','singleMode=1' | Set-Content 'docs/MicroSIP-3.23.6/MicroSIP.ini'
```

只做呼入呼出和盲转的坐席选单通话；要做咨询转、会议、多路同时接听，保留 Call Manager。多出来的那个窗口是 MicroSIP 自带的通话管理器，不是第三方插件。

坐席侧无软电话也能用：浏览器打开 `xfhj-admin-web/softphone.html`，拉取接入配置、点注册，麦克风授权后直接在网页里接听，凭据与桌面软电话是两套、互不冲突。

## 六、适合这些场景

- **客服热线**：DID 呼入 → 路由 → 技能组队列 → 坐席接听，录音和话单自动落库。
- **AI 外呼**：名单导入去重，按并发、间隔、时间窗自动拨，接通后先由 AI 跑首轮筛选，有意向再转人工。
- **7×24 AI 接听**：夜间、节假日没人值守，智能体接单、报价、预约，复杂问题转人工坐席。
- **多租户 SaaS**：一套平台卖给多家客户，租户各自的分机、中继、DID、配额、操作审计互相隔离。
- **质检与回访**：录音、CDR、通话时长、挂断原因全量入库，支撑抽检和回访任务。
- **企业总机**：分机互拨、会议、盲转、点击外呼，一套 Asterisk 顶掉传统程控交换机。
- **CRM 集成**：业务系统一行 REST 调用就能让坐席电话先响、接起后自动外呼客户并桥接。

## 七、八种对接方式

| # | 对接方式 | 入口 | 状态 |
| :---: | --- | --- | :---: |
| 1 | **运营商 SIP 中继** | 中继端点 `trunk_<ID>`、`outbound-dialer` 出局 | 🟡 待真线 |
| 2 | **桌面 SIP 软电话** | `UDP 5060`，标准 REGISTER | 🟢 MicroSIP 实测 |
| 3 | **SIP 硬话机** | 同软电话，物理端点独立凭据 | 🟢 协议兼容 |
| 4 | **浏览器 WebRTC** | `ws://:8092/ws`、`wss://:8093/ws` | 🟢 H5 实测 |
| 5 | **AI 智能体直连** | AGI + AudioSocket，`8888` 直连号 | 🟢 实测 |
| 6 | **REST 呼叫控制** | `/xfhj-aster/call-control/*` | 🟢 实测 |
| 7 | **坐席配置下发** | `POST /seat/{id}/client-profile` | 🟢 实测 |
| 8 | **事件与话单** | AMI 事件 JSON 增量 + `cdr` 表 | 🟢 实测 |

**方式 6 · REST 呼叫控制**——业务系统控制通话的四个动作：

```http
POST /xfhj-aster/call-control/originate
{"seatId": 114999725355000111, "target": "3001", "device": "auto"}

POST /xfhj-aster/call-control/{callId}/hangup
POST /xfhj-aster/call-control/{callId}/transfer   {"target": "3002"}
GET  /xfhj-aster/call-control/events?afterId=0&limit=50
```

`device` 支持 `web`（走浏览器坐席）、`udp`（走话机）、`auto`（先找已注册的 WebRTC 再找物理端点）。点击外呼的真实时序：坐席先振铃 → 接听 → 自动呼被叫 → 桥接，AMI 事件按 `ORIGINATE_SENT → RINGING → ANSWERED → HUNGUP` 增量返回。详见 [`docs/16-呼叫控制API`](docs/16-呼叫控制API-2026-11-25.md)。

**方式 7 · 坐席配置下发**——一次调用返回 UDP 与 WebRTC 两套完整凭据：`extension / username / password / sipHost / wsUrl / wssUrl / iceServers`。客户端不需要知道 PBX 在哪，照着返回的字段填即可。

**方式 8 · 事件与话单**——通话中靠 AMI 事件流（7 种事件、`afterId` 增量轮询），通话后靠 `cdr` 表（`uniqueid / duration / billsec / disposition`），不维护第二套通话记录。

## 八、架构

<img src="docs/images/readme-architecture.jpg" alt="心飞呼叫架构图" width="100%" />

- **Asterisk 管通话**：信令、媒体、排队、录音、CDR。
- **xfhj-aster 管链路**：AGI、AudioSocket、AMI、AI 会话、业务规则。
- **管理端管运营**：坐席、技能组、号码、路由、中继、外呼、话单、智能体。

## 九、技术栈

| 层 | 技术 |
| --- | --- |
| 管理端 | Vue 3.5.46、Vite 8.4.0、TypeScript 5.9.3、Ant Design Vue 4.2.6、Pinia |
| 服务端 | JDK 25、Spring Boot 4.0.10、MyBatis-Flex 1.11.8、jpower 3.0.7 |
| 话务 | Asterisk 22 LTS、PJSIP、AGI、AMI、AudioSocket |
| 数据 | MySQL 8.4.13、Redis 8.10.3 |

## 十、快速开始

前置：JDK 25、Maven 3.9.x、Node 26.13.1、MySQL 8.4.13、Redis 8.10.3；联调再准备 Asterisk 22。

```powershell
git clone https://gitee.com/itxinfei/xfhj.git
cd xfhj
```

### 1. 建库

```powershell
mysql -uroot -p smartaster < sql/base/mysql_create_core.sql
mysql -uroot -p smartaster < sql/base/mysql_smartaster.sql
mysql -uroot -p smartaster_asterisk < sql/base/mysql_asterisk.sql
mysql -uroot -p smartaster_asterisk < sql/xfhj-db-cdr-time-columns.sql
mysql -uroot -p smartaster < sql/xfhj-db-call-center.sql
mysql -uroot -p smartaster < sql/xfhj-db-outbound-scheduler.sql
```

### 2. 后端

```powershell
.\scripts\check-env.ps1
mvn -B -pl xfhj-boot -am -DskipTests package
java -jar .\xfhj-boot\target\xfhj-boot-exec.jar
# http://127.0.0.1:9999
```

**大模型是可选项。** 不填 `DASHSCOPE_API_KEY` 也能直接起，日志会写明跳过了多少个 AI 自动配置；填了重启即自动装载，业务代码不用改。四个变量：

```powershell
DASHSCOPE_API_KEY=                # 百炼 API Key，留空即关闭 AI
DASHSCOPE_BASE_URL=               # 只填域名，如 https://llm-<空间ID>.cn-beijing.maas.aliyuncs.com
DASHSCOPE_COMPLETIONS_PATH=       # /compatible-mode/v1/chat/completions
DASHSCOPE_WS_URL=                 # 实时语音 WebSocket，留空走官方，专属网关填 wss://<域名>/api-ws/v1/realtime
```

**为什么 base-url 和 completions-path 要拆开写：** 百炼「默认业务空间」下发的专属网关会丢掉 base-url 里的路径段，只保留域名。全写进 base-url 会 404，报错还是空 body，很难查。拆开配之后两种拼接语义下都能落到同一个 URL。配好可以用 `GET /xfhj-aster/model/ai-status?probe=true` 真实调一次模型，返回耗时和回答首句。

**实时语音只认 `/api-ws/v1/realtime`。** 专属网关同样支持，但路径必须和官方一致；有人会照着兼容模式写成 `/compatible-mode/v1/realtime`，那是 404。8 kHz PCM（电话采样率）实测可直通识别，不必先升采样。

<img src="docs/images/ai-degrade-agent.png" alt="智能体页：未接入大模型时给配置引导" width="100%" />

<img src="docs/images/ai-degrade-model.png" alt="模型配置页：区分实时模型与环境 Key 两套配置" width="100%" />

配好 Key 之后同一页自动变干净，提示条不再出现：

<img src="docs/images/ai-configured-agent.png" alt="配好 Key 后智能体页无告警，可直接创建智能体" width="100%" />

### 3. 管理端

```powershell
cd xfhj-admin-web
npm ci
npm run dev
# http://localhost:3008
```

### 4. 打包

```powershell
.\scripts\build.ps1
.\scripts\package.ps1   # release/xfhj-*.zip
```

数据库、Redis、Asterisk 的端口与版本见 [`docs/04-中间件版本要求.md`](docs/04-中间件版本要求.md)。

## 十一、当前进度

| 模块 | 状态 | 落地内容 |
| --- | :---: | --- |
| 话务资源 | 🟢 | 坐席、技能组、队列、号码池、中继、DID、路由、语音文件、日程 |
| 呼入链路 | 🟡 | `call_route` 分派坐席/技能组/SIP/IVR，DID 归属优先 |
| 外呼任务 | 🟡 | 任务配置、导入去重、并发/间隔/时间窗、Originate、AMI 回写、超时回收 |
| AI 智能体 | 🟢 | 模型、音色、开场语、提示词、VAD、实时会话、打断、静默、挂机 |
| 多租户平台 | 🟢 | 租户隔离、启停、配额、作用域令牌、平台审计、21 项回归 |
| 管理端 | 🟢 | 13 个业务页接真实接口，110 条路由前后端对齐 |
| 坐席工作台 | 🔵 | 签入签出、示忙示闲、保持转接、WebRTC |
| 报表与 IVR 编排 | 🔵 | 底座已有 `ivr_call_route.flow` JSON，待节点编辑器 |

🟢 已跑通　🟡 代码完成、待真实运营商外线验收　🔵 规划中

## 十二、实测记录

| 项目 | 结果 |
| --- | --- |
| 桌面软电话 | MicroSIP 3.23.6 注册 2002 在线，拨 8888 接通 9.5 秒正常挂断 |
| WebRTC 坐席 | `2002web → 3001web` 双方 Established，CDR 22 秒 ANSWERED |
| 开源客户端 | baresip 1.0.0 用 API 下发的 UDP 凭据注册，呼叫 H5 坐席 44 秒，双向 RTP 64 kbps |
| 点击外呼 | 坐席 2002web 接听后自动呼 3001 并桥接，事件五连、CDR 落库 |
| 盲转 | 已接通通话转 3002，原坐席腿释放、无残留通道 |
| 200 路 AI 并发 @20cps | SIPp 200/200 成功，媒体建连 0 失败，会话错误 0，CPU 约 1.4 核 |
| 300 路 AI 并发 @15cps | 255/300，定位出 AudioSocket 建连速率拐点 |
| 信令层 800 路 | 798 成功，约 3 核 |
| 大模型对话 | 百炼网关 `qwen3.8-flash` 探活 1050 ms 返回，页面状态直接翻成已接入 |
| 实时语音识别 | `qwen3-asr-flash-realtime` 8k PCM 电话采样，5.1 秒语音出「你好，我想查询一下我的订单物流到哪里了。」 |
| 实时语音合成 | `qwen3-tts-flash-realtime` 合成 4.2 秒播报，回灌识别一致（「心飞」听成「新飞」属同音字） |
| 智能体实时对话 | `qwen3.8-omni-flash-realtime`、`qwen-audio-3.1-realtime-plus` 建连开会话成功 |

完整方法与根因复盘见 [`docs/16-模拟压测工具与首轮基线.md`](docs/16-模拟压测工具与首轮基线.md)。

## 十三、路线图

| 优先级 | 事项 | 完成标志 |
| :---: | --- | --- |
| P0 | 外呼调度器真实外线验收 | 真实号码按并发/时段/重呼拨出并回写，不卡 `status=2` |
| P0 | AMI 实时状态 | 坐席、队列、中继状态可查可推 |
| P0 | 呼入路由真实外线验收 | 振铃、排队、挂断原因、CDR 全链路可验 |
| P0 | 坐席工作台 + WebRTC | 签入签出、接听挂断、保持转接、浏览器双向音频 |
| P1 | 统计报表 | 呼叫趋势、AI/人工占比、坐席效能、外呼达成 |
| P2 | IVR 可视化编排 | `ivr_call_route.flow` 节点编辑器与 schema 导出 |
| P2 | AI 技能与知识库 | 技能、知识库、画像、变量可配 |
| P2 | 权限码与 CI | 菜单/按钮码对齐 `tb_core_function`，JDK 25 流水线 |

## 十四、文档

| 文档 | 内容 |
| --- | --- |
| [`docs/02`](docs/02-管理端接口清单.md) | 模块接口、字段、校验与未完成项 |
| [`docs/04`](docs/04-中间件版本要求.md) | MySQL/Redis/Asterisk/Node 版本、端口与验收清单 |
| [`docs/05`](docs/05-外呼调度器.md) | 外呼链路、时间窗、并发重呼与 AMI 回写 |
| [`docs/12`](docs/12-多租户隔离验收报告.md) | 21 项接口断言、浏览器场景与迁移演练 |
| [`docs/15-呼叫控制API`](docs/16-呼叫控制API-2026-11-25.md) | 点击外呼、挂断、盲转、AMI 事件流 |
| [`docs/17`](docs/17-队列H5坐席与桌面SIP客户端选型-2026-11-25.md) | H5 坐席与桌面 SIP 客户端选型、MicroSIP 配置 |
| [`docs/16`](docs/16-模拟压测工具与首轮基线.md) | 模拟线路、全链路打通与容量基线 |
| [`docs/18`](docs/18-测试账号与人工测试手册.md) | 测试账号、人工测试清单与实测结果 |
| [`docs/21`](docs/21-坐席状态与设备注册使用手册.md) | 坐席签入状态与话机注册的区别、自动离线规则、上岗操作流程 |
| [`docs/22`](docs/22-竞品调研与功能补齐路线.md) | 容联七陌/智齿/天润/海外 CCaaS 调研，缺口清单与 P0-P2 迭代路线 |
| [`docs/23`](docs/23-功能补齐实施计划.md) | 8 个批次的实施计划：改哪些文件、加哪些表、Asterisk 改哪段、验收标准 |

## 参与贡献

- **报 Bug / 提需求**：[Gitee Issues](https://gitee.com/itxinfei/xfhj/issues)，附版本、日志、复现步骤。
- **提 PR**：一个 PR 只做一件事，先跑通构建再提交。
- **改协议 / 表结构**：先开 Issue 对齐兼容、迁移与回滚。

如果这个项目对你有用，Star 一下，或者把真实 Asterisk 联调的坑补进文档。

## 致谢

- [SmartCall](https://gitee.com/gdzWork/SmartCall)：Asterisk AI 语音内核与 jpower 底座。
- [openCallHub](https://gitee.com/itxinfei/openCallHub-master)：坐席、技能组、号码池、路由等运营模型。
- [MicroSIP](https://www.microsip.org/)：开源 Windows SIP 软电话，仓库内置便携版。
- [Asterisk](https://www.asterisk.org/)：开源 PBX 与媒体能力。

## 许可

Apache License 2.0，见 [`LICENSE`](LICENSE)。上游 SmartCall 与 openCallHub 同为 Apache 2.0，二次开发与分发需保留原版权声明、LICENSE 与 NOTICE；商用前请自行确认上游依赖授权范围。
