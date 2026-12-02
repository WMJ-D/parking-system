# 智泊 · 小区停车管理系统

Vue3 + Element Plus 前端 / Express + MySQL 后端的小区停车管理系统，内置 25 套主题可随时切换（默认玻璃拟态）。

## 界面预览

**登录页**

![登录页](docs/screenshots/login.jpg)

**数据看板与 AI 助手左右分栏**

| 数据看板 | AI 助手（展开后左侧系统自动收缩） |
|---|---|
| ![数据看板](docs/screenshots/dashboard.jpg) | ![AI 分栏](docs/screenshots/ai-split.jpg) |

**AI 对话：数据查询与报表导出**

| 自然语言查询车位数据 | 对话触发 Excel 下载 |
|---|---|
| ![AI 查询](docs/screenshots/ai-chat.jpg) | ![AI 导出](docs/screenshots/ai-export.jpg) |

**业务管理**

| 车位管理（车位图） | 车辆管理 |
|---|---|
| ![车位管理](docs/screenshots/spots.jpg) | ![车辆管理](docs/screenshots/vehicles.jpg) |

| 报表中心 | 操作日志（支持导出 Excel） |
|---|---|
| ![报表中心](docs/screenshots/reports.jpg) | ![操作日志](docs/screenshots/logs.jpg) |

## 主题系统

顶栏右侧调色板按钮打开主题面板（按浅色 / 深色分组，25 套），点击即切换，选择记在 `localStorage` 的 `app-theme` 上，登录页同步跟随。

| 主题 | 风格 |
|---|---|
| 玻璃拟态 | 实景背景 + 磨砂玻璃卡片（默认） |
| 新拟态 | 浅灰浮雕，双向投影，无模糊无边框 |
| 简约 | 纯白留白 + 细分割线，零冗余装饰 |
| 抖音 | 深黑底 + 霓虹青 / 电光粉 |
| 豆包 | 清透底色 + 蓝紫渐变 |
| 蓝白 | 商务蓝 + 纯净白，侧栏浅蓝渐变 |
| 彩色蛋糕 | 奶油粉彩 + 糖果色光斑 |
| 火星 | 锈红岩尘 + 落日橙 |
| 太阳 | 暖金日光 + 明亮通透 |
| 月亮 | 深空夜蓝 + 星点微光 |
| 地球 | 海洋青绿 + 大气光晕 |
| 樱花 | 淡粉花瓣 + 浅樱柔光 |
| 草原 | 青草绿地 + 暖阳 |
| 大海 | 深海蓝 + 波光青 |
| 沙漠 | 沙丘金 + 暖日光 |
| 赛博朋克 | 紫黑底 + 霓虹品红 / 电光青 |
| 废土 | 锈黄尘埃 + 残破灰 |
| 未来科技 | 深空蓝 + 荧光蓝 |
| 机械 | 石墨钢 + 黄铜质感，方正硬朗 |
| 天空 | 晴空蓝 + 云朵白 |
| 雪山 | 冷白蓝 + 雪线高光 |
| 火山 | 黑岩 + 岩浆橙红 |
| 欧式 | 米白 + 古典金，方正典雅 |
| 银河 | 深紫星云 + 点点星光 |
| 政务 | 白底正红 + 严谨排版 |

实现方式：`src/styles/themes.css` 用约 40 个语义 token（`--surface` / `--border` / `--shadow` / `--blur` / `--primary` / `--login-card` …）定义每套配色，组件只消费 token。Element Plus 的 `--el-*` 统一映射到 token，并用 `color-mix()` 派生浅色档位，因此新增深色主题不需要单独写一套 Element 样式。

新增主题只需在 `themes.css` 追加一段 `[data-theme="xxx"] { ... }`，再在 `composables/useTheme.js` 的 `THEMES` 里加一条预览信息。

## 启动

```bash
# 1. 初始化数据库（MySQL root 密码 123456）
mysql -uroot -p123456 < db/schema.sql
mysql -uroot -p123456 < db/seed.sql

# 已有数据库升级 AI 助手（幂等；全新部署已包含在 schema.sql 中，可跳过）
mysql -uroot -p123456 < db/ai.sql

# 已有库升级登录日志（幂等；全新部署已包含在 schema.sql 中，可跳过）
mysql -uroot -p123456 < db/login_logs.sql

# 已有库升级日志审计字段（接口路径/参数/响应；幂等，重复执行可忽略 1060）
mysql -uroot -p123456 < db/log_audit.sql

# 2. 启动后端 (端口 3001)
cd server && npm install && npm start

# 3. 启动前端 (端口 5173，/api 代理到 3001)
cd web && npm install && npm run dev
```

访问 http://localhost:5173 ，默认账号 `admin / 123456`（另有一个操作员账号 `zhangsan / 123456`）。

> 已有库升级：无需重建，只需补建刷新令牌表
> `CREATE TABLE IF NOT EXISTS refresh_tokens (...)`，见 `db/schema.sql`。

## 鉴权与自动续期

采用 access token + refresh token 双令牌方案：

| 令牌 | 有效期 | 存放 | 说明 |
|---|---|---|---|
| access token | 30 分钟 | localStorage `token` | 每次请求放在 `Authorization: Bearer` |
| refresh token | 7 天（滑动续期） | localStorage `refreshToken` | 同时落库 `refresh_tokens` 表，可服务端撤销 |

运行机制：

- **主动续期**：请求前检测 access token 剩余 < 5 分钟，先静默刷新再发请求，避免请求白跑一趟。
- **401 兜底**：接口返回 401 时用 refresh token 静默换新令牌并**重放原请求**，用户无感知。
- **并发合并**：页面同时发出多个请求时，只发起一次刷新，其余排队等待结果。
- **令牌旋转**：每次刷新都签发新的 refresh token 并作废旧令牌，防止令牌被重放。
- **彻底失效**：refresh token 也无效时，清空本地凭证 + 同步清空 pinia 状态，跳回登录页并带 `?redirect=`，登录后自动回到原页面。
- **强制下线**：修改 / 重置密码后，服务端撤销该账号全部刷新令牌。

## 功能模块

| 模块 | 说明 |
|---|---|
| 登录认证 | 双令牌鉴权，admin/operator 两种角色，token 失效自动跳登录页 |
| 布局交互 | 左侧菜单可收缩为图标栏（220px ⇄ 72px），折叠状态本地记忆，收缩时悬停显示菜单名称；切换页面带淡入上浮过渡并自动滚回顶部 |
| 数据看板 | 车位统计、今日/本月收入、近7日收费趋势图（ECharts）、车位使用率仪表盘、月卡到期提醒 |
| 车位管理 | 车位图 / 车位列表双 Tab 切换，分区管理，车位类型（固定/临时）、状态（空闲/占用/停用）、绑定住户车辆，分页 |
| 车辆管理 | 住户/临时车辆档案、月卡及有效期，按车牌/车主/电话/房号搜索，分页 |
| 进出管理 | 入场自动分配车位（固定车位优先），出场自动计费（免费时长 + 小时计费向上取整 + 每日封顶），月卡有效免费，预缴费，记录分页与条件查询 |
| 月卡缴费 | 续费计价、未到期顺延、缴费记录分页 |
| 收费规则 | 免费时长/小时单价/每日封顶/月卡价格 可配置 |
| 系统用户 | 管理员可增删账号，操作员无权限访问（403） |
| 操作日志 | 业务操作留痕，分页，支持导出 Excel |
| 登录日志 | 登录成功 / 失败 / 退出独立记录（含 IP、浏览器），仅管理员可见，支持筛选与导出 |
| AI 助手 | 顶栏入口展开右侧 AI 分栏（左侧系统自动收缩、非浮层遮挡）；SSE 流式回答、自然语言查询数据、办理业务、页面跳转；支持大模型 API 配置 |

## AI 助手

顶栏右侧「AI 助手」按钮展开右侧 AI 对话分栏：左侧系统主内容自动收缩为左右并排布局（展开/收起带过渡动画，窄窗口自动占满），支持用自然语言完成数据查询、业务办理和页面跳转（Agent 能力），回答以 SSE 流式逐字输出。

### 大模型配置

管理员点击面板右上角齿轮，填写 OpenAI 兼容接口（API 地址、API Key、模型名称），「测试连接」通过后保存：

| 服务商 | API 地址 | 模型示例 |
|---|---|---|
| DeepSeek | `https://api.deepseek.com/v1` | `deepseek-chat` |
| 通义千问 | `https://dashscope.aliyuncs.com/compatible-mode/v1` | `qwen-plus` |
| Moonshot | `https://api.moonshot.cn/v1` | `moonshot-v1-8k` |
| OpenAI | `https://api.openai.com/v1` | `gpt-4o-mini` |

地址填到 `/v1` 即可，系统自动补全 `/chat/completions`。API Key 仅以掩码返回；仅管理员可修改配置，操作员可正常对话。

### 能力清单

| 能力 | 说明 |
|---|---|
| 数据查询 | 经营看板、车位/分区、车辆档案、进出记录、欠费汇总/明细、收入报表、月卡缴费、收费规则、操作日志、系统用户（仅管理员） |
| 业务办理 | 登记车辆、车辆入场（自动分配车位）、车辆出场（自动计费）、月卡续费、结清欠费、新增车位/分区、修改收费规则 |
| 页面导航 | 说「打开欠费管理」即自动跳转对应页面 |
| 报表导出 | 收入报表、进出记录、操作日志一键导出 Excel；AI 可直接对话触发浏览器下载 |
| 多轮对话 | 会话按用户隔离存库，可查看历史、新建/删除会话 |
| 流式输出 | SSE 逐字返回，首字即显示；工具执行徽章实时出现；支持中途停止生成 |

示例问句：

- 今天经营情况怎么样？
- 现在有多少空闲车位？
- 列出 30 天内到期的月卡
- 帮我登记车辆：京A12345，车主王小明，电话13800138000
- 把京A12345 开进场 / 办理出场
- 打开欠费管理页面

实现方式：`POST /api/ai/chat/stream` 以 SSE 返回事件流（`meta` 会话信息 → `delta` 文本增量 → `tool` 工具执行 → `navigate` 跳转 → `download` 文件下载 → `done` 完成），前端用 fetch 流式读取并逐字渲染，支持中途停止；`POST /api/ai/chat` 为非流式兼容接口。Agent 以 OpenAI function calling 驱动工具调用（单次最多 6 轮），工具直接复用业务 SQL 与计费规则；所有写操作都会记录操作日志（`AI 登记车辆` / `AI 车辆出场` 等）。删除类高风险操作未开放给 AI，写操作失败会如实返回原因。导出文件统一由 `exceljs` 生成 `.xlsx`（收入报表 / 进出记录 / 操作日志）。

## 数据库

`parking_system` 库：users / zones / spots / vehicles / fee_rules / records / payments / logs / ai_config / ai_conversations / ai_messages，见 `db/schema.sql`；演示数据见 `db/seed.sql`，AI 相关表也可用 `db/ai.sql` 单独升级。

## 计费规则

- 免费时长内（默认15分钟）不收费，0 元出场记为"免费"
- 超出后按小时向上取整 × 单价，单日封顶
- 月卡在有效期内出场免费，月卡续费在到期日基础上顺延
