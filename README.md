# MedDynamicCRF — 医疗临床动态表单与 AI 辅助分析系统

> 基于 **MongoDB 8.0 灵活文档模型（Flexible Schema）+ Spring Boot 3.5 + Vue 3 + Element Plus + ECharts 5** 的临床科研动态 CRF 表单系统。

## 一、项目背景与核心亮点

在医疗临床科研（如 ERCP 临床研究 CRF 表）场景下，不同科室、不同课题的采集项高度异构，且研究推进中经常需要临时追加新化验指标（如降钙素原 PCT、C 反应蛋白 CRP）。传统关系型数据库（MySQL）面对此类需求会陷入 `ALTER TABLE` 锁表稀疏列或 EAV 竖表多次 `JOIN` 的困境。

本项目深度发挥 **MongoDB 8.0 原生文档数据库特性**，完整实现以下核心能力：

1. **动态自定义与 Schema 无损演进**：支持新建自定义医疗表单与在线动态追加字段；通过 MongoDB 单文档原子操作 `findAndModify($push + $inc)` 升级模板版本号，前期 `v1` 历史病例原样保留、零刷库零迁移，前端优雅显示 `未采集(v1)`。
2. **全链路自动同步 CRUD 与动态组合查询**：新建弹窗、编辑表单、动态表格列与顶部组合筛选器实时读取表单元数据自动渲染；新追加字段无需修改一行代码即可立即录入、展示与区间筛选。
3. **数据域约束与三维关联引擎**：
   - **数据域校验**：数值上下限/精度/单位、单选/多选枚举值域、正则格式校验（内置手机号/身份证快捷模板）与必填拦截；
   - **三维关联**：① 条件显隐级联（如性别=女才展开妊娠状态、男性自动豁免必填并剥离脏值）；② 派生公式自动计算（身高+体重自动算 BMI、出入院日期自动算住院天数）；③ 跨指标临床异常预警（如术后淀粉酶 `> 300 U/L` 且持续腹痛自动触发 **ERCP 术后胰腺炎 PEP 高危红色预警**，腹痛+高热+黄疸触发 **Charcot 三联征预警**）。
4. **MongoDB 8.0 深度特性可视化实证**：
   - 建立 **`values.$**` 通配符索引（Wildcard Index）** 与 ESR 复合索引，内置 **MongoDB 查询计划与 BSON 透视** 抽屉（支持 `explain("executionStats")` 验证新字段命中 `IXSCAN` 及 `v1` / `v2` 文档并排对比）；
   - 基于原生 **Aggregation Pipeline**（`$facet` / `$bucketAuto` / `$unwind` / `$group`）实现 **科研统计** 页面，实时展示底层执行的 Pipeline 原文，并支持最新动态列 UTF-8 BOM CSV 导出。
5. **双模 AI 临床助手**：支持浏览器 Web Speech 语音输入与自由病历文本一键解析回填动态表单，并生成单病例 / 全队列临床风险分析报告；支持在页面右上角配置 DeepSeek / OpenAI 兼容 API Key，无 Key 或断网时自动无缝降级至**元数据动态感知离线临床规则引擎**（现场刚追加的新字段同样可自动提取）。

---

## 二、总体架构

```mermaid
flowchart TB
    subgraph FE["前端展示层 · Vue 3.5 + Vite 6 + Element Plus + ECharts 5 (5173)"]
        V1["临床病例<br/>动态表头 / 组合查询 / 查询计划与 BSON 透视"]
        V2["模板与规则<br/>自定义模板 / 追加字段 / 数据域与预警配置"]
        V3["科研统计<br/>ECharts 图表 / Pipeline 展示 / AI 报告 / CSV 导出"]
        RE_FE["同构规则求值器 ruleEvaluator.js<br/>+ Web Speech 语音输入"]
    end

    subgraph BE["后端服务层 · Spring Boot 3.5.15 + Java 17 (8080)"]
        M1["module1_template<br/>单文档原子 Schema 版本演进"]
        M2["module2_rule<br/>四步清洗 / BSON 强转型 / 三维关联规则"]
        M3["module3_record<br/>多态病例 CRUD / explain 透视"]
        M4["module4_analytics<br/>原生 Aggregation Pipeline / CSV"]
        M5["module5_ai<br/>在线 LLM + 离线元数据动态引擎"]
    end

    subgraph DB["数据存储层 · MongoDB 8.0 (127.0.0.1:27017 / med_dynamic_crf)"]
        C1[("form_templates<br/>唯一索引 templateCode")]
        C2[("form_records<br/>ESR 复合索引 + values.$** 通配符索引")]
        C3[("ai_assist_logs<br/>AI 使用审计日志")]
    end

    FE -- "/api REST JSON + 可选 AI Header" --> BE
    M3 --> M2
    M5 --> M4
    M1 --> C1
    M3 --> C2
    M4 --> C2
    M5 --> C3
```

---

## 三、仓库目录结构

```text
MedDynamicCRF/
├── README.md        # 项目说明文档
├── .gitignore       # Git 忽略清单
├── backend/         # Spring Boot 3.5 + MongoDB 8.0 后端源码与集成测试
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/medcrf/
│       │   ├── common/            # 统一响应体与全局异常处理
│       │   ├── config/            # CORS 与索引/双模板种子幂等初始化器
│       │   ├── module1_template/  # 模板元数据与单文档原子版本演进
│       │   ├── module2_rule/      # 数据域清洗与三维关联规则引擎
│       │   ├── module3_record/    # 多态病例 CRUD、动态检索与 explain 透视
│       │   ├── module4_analytics/ # 原生 Aggregation Pipeline 与动态列 CSV
│       │   └── module5_ai/        # 在线/离线双模 AI 病历提取与风险分析
│       └── test/java/com/medcrf/  # 端到端 MongoDB 自动化集成测试
└── frontend/        # Vue 3.5 + Vite 6 + Element Plus + ECharts 5 前端源码
    ├── package.json
    ├── vite.config.js
    └── src/
        ├── api/                   # Axios 封装与本地 AI 引擎配置
        ├── utils/                 # 前端同构规则求值器
        ├── components/            # 动态表单、追加字段、组合查询、透视镜、AI 抽屉
        └── views/                 # 临床病例、模板与规则、科研统计三大工作页
```

---

## 四、本地运行与测试

### 环境要求
- **MongoDB**：8.0+（单节点直连即可，默认连接 `mongodb://127.0.0.1:27017/med_dynamic_crf`）
- **Java / Maven**：JDK 17 + Maven 3.6+
- **Node.js**：Node 20+ / npm 10+

### 启动步骤
1. **启动 MongoDB**（监听本地 `127.0.0.1:27017`）。
2. **启动后端**（端口 `8080`，首次启动自动初始化索引与 2 套医疗模板 + 10 条种子病例）：
   ```bash
   cd backend
   mvn spring-boot:run
   ```
3. **启动前端**（端口 `5173`，Vite 自动将 `/api` 代理转发至 `127.0.0.1:8080`）：
   ```bash
   cd frontend
   npm install
   npm run dev
   ```
4. 浏览器访问 `http://localhost:5173`。

### 运行后端自动化集成测试
确保本地 MongoDB 处于运行状态后执行：
```bash
cd backend
mvn test
```

### 安全说明
本仓库源码**不包含任何硬编码 API Key**。在线 AI 能力可通过环境变量 `AI_API_KEY` 注入，或在前端右上角点击 **「离线引擎」** 打开 **「AI 引擎设置」** 本地配置（仅保存于当前浏览器 `localStorage`）；留空即自动使用内置离线临床规则引擎。
