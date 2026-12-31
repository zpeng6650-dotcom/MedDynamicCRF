# MedDynamicCRF — 医疗临床动态表单与 AI 辅助分析系统

> 基于 **MongoDB 8.0 灵活文档模型（Flexible Schema）+ Spring Boot 3.5 + Vue 3 + Element Plus + ECharts 5** 的临床科研动态 CRF 表单系统。

## 一、项目背景与核心亮点

在医疗临床科研（如 29 页《广东健康管理学会 ERCP 临床研究 CRF 表》）场景下，不同科室、不同课题的采集项高度异构，且研究推进中经常需要临时追加新化验指标（如降钙素原 PCT、C反应蛋白 CRP）。传统关系型数据库（MySQL）面对此类需求会陷入 `ALTER TABLE` 锁表稀疏列或 EAV 竖表疯狂 `JOIN` 的困境。

本项目深度发挥 **MongoDB 8.0 原生文档数据库特性**，完整实现以下核心能力：

1. **动态自定义与 Schema 无损演进（基本功能 1）**：支持新建自定义医疗表单与在线动态追加字段；通过 MongoDB 单文档原子操作 `findAndModify($push + $inc)` 升级模板版本号，前期 `v1` 历史病例原样保留、零刷库零迁移，前端优雅显示 `未采集(v1)`。
2. **全链路自动同步 CRUD 与动态组合查询（基本功能 2）**：新增弹窗、编辑表单、动态表格列与顶部组合条件筛选器实时读取表单元数据自动渲染；新追加字段无需修改一行代码即可立即录入、展示与区间筛选。
3. **数据域约束与三维关联引擎（加强功能 1 & 2）**：
   - 数据域：数值上下限/精度/单位、单选/多选枚举值域、正则格式校验（内置手机号/身份证模板）与必填拦截；
   - 三维关联：① 条件显隐级联（如性别=女才展开妊娠状态、男性自动豁免必填并剥离脏值）；② 派生公式自动计算（身高+体重自动算 BMI、出入院日期自动算住院天数）；③ 跨指标临床异常预警（如术后淀粉酶 `> 300 U/L` 且持续腹痛自动触发 **ERCP 术后胰腺炎 PEP 高危红色预警**，腹痛+高热+黄疸触发 **Charcot 三联征预警**）。
4. **MongoDB 8.0 深度特性可视化实证**：
   - 建立 **`values.$**` 通配符索引（Wildcard Index）**，内置 **MongoDB BSON 新旧文档对照 & `explain("executionStats")` 索引透视镜**，直观验证新追加未知字段查询依然命中 `IXSCAN`；
   - 基于原生 **Aggregation Pipeline**（`$facet` / `$bucketAuto` / `$unwind` / `$group`）实现科研统计看板，实时展示底层执行的 Pipeline 原文，并支持最新动态列 UTF-8 BOM CSV 一键导出。
5. **双模 AI 临床助手（加分项）**：支持 Web Speech 浏览器语音口述与自由病历文本一键提取回填表单，并生成单病例 / 全队列临床风险分析报告；支持配置 DeepSeek/OpenAI 兼容 API Key，无 Key 或断网时自动无缝降级至**元数据动态感知离线临床规则引擎**（连现场刚追加的新字段也能精准提取！）。

---

## 二、总体架构图

```mermaid
flowchart TB
    subgraph FE["前端展示层 · Vue 3 + Vite 6 + Element Plus + ECharts 5 (5173)"]
        V1["临床病例工作台<br/>动态表头 / 组合查询 / BSON透视镜"]
        V2["模板与规则设计中心<br/>自定义模板 / 追加字段 / 预警配置"]
        V3["科研聚合统计看板<br/>ECharts 图表 / Pipeline展示 / CSV导出"]
        RE_FE["同构规则求值器 ruleEvaluator.js<br/>+ Web Speech 语音输入"]
    end

    subgraph BE["后端服务层 · Spring Boot 3.5.15 + Java 17 (8080)"]
        M1["module1_template<br/>单文档原子 Schema 版本演进"]
        M2["module2_rule<br/>四步清洗 / BSON 强转型 / 关联规则"]
        M3["module3_record<br/>多态病例 CRUD / explain 透视"]
        M4["module4_analytics<br/>原生 Aggregation Pipeline / CSV"]
        M5["module5_ai<br/>在线 LLM + 离线元数据动态引擎"]
    end

    subgraph DB["数据存储层 · MongoDB 8.0.34 (127.0.0.1:27017 / med_dynamic_crf)"]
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

## 三、5 人团队模块开发分工

| 成员 | 负责后端包名 | 负责前端模块 | 核心 MongoDB 与业务职责 |
| :--- | :--- | :--- | :--- |
| **成员 1** | `com.medcrf.module1_template`、`config/MongoIndexAndSeedInitializer` | `TemplateDesignerView.vue`、`AppendFieldDialog.vue` | 表单元数据建模、`$push` + `$inc` 单文档原子演进、双医疗模板与 10 条种子数据初始化及一键重置 |
| **成员 2** | `com.medcrf.module2_rule` | `utils/ruleEvaluator.js`、`DynamicFormRenderer.vue` | 四步规则求值流水线（级联显隐拓扑、脏值剥离、BSON 强转型、BMI/住院天数计算、PEP/Charcot 预警） |
| **成员 3** | `com.medcrf.module3_record` | `RecordManagerView.vue`、`DynamicQueryBar.vue`、`MongoInspectorDrawer.vue` | 多态文档 CRUD、类型安全动态组合筛选、`values.$**` 通配符索引创建与 `explain("executionStats")` 透视 |
| **成员 4** | `com.medcrf.module4_analytics` | `AnalyticsDashboardView.vue` | `$facet` 概览聚合、任意动态字段 `$bucketAuto`/`$unwind` 实时统计与 Pipeline 透明展示、UTF-8 BOM CSV 导出 |
| **成员 5** | `com.medcrf.module5_ai` | `AiAssistantDrawer.vue`、`App.vue` AI 配置 | 在线 OpenAI/DeepSeek 兼容引擎、元数据动态感知离线临床引擎、Web Speech 语音录入、单病例/全队列 AI 报告与 `ai_assist_logs` 审计 |

---

## 四、目录结构

```text
final/
├── README.md                                        # 项目说明文档
├── .gitignore                                       # Git 忽略清单（零密钥泄露风险）
├── 健康管理学会CRF表-V2.pdf                          # 临床科研需求原始参考附件
├── scripts/
│   ├── start-all.ps1                                # Windows PowerShell 一键启动全栈脚本
│   └── stop-all.ps1                                 # 一键停止前后端服务脚本
├── docs/                                            # 期末汇报、课程项目报告与实机截图（公开脱敏版）
│   ├── 基于MongoDB的医疗临床动态表单与AI辅助分析系统-课程项目报告.pdf
│   ├── 基于MongoDB的医疗临床动态表单与AI辅助分析系统-课程项目报告.docx
│   ├── 基于MongoDB的医疗临床动态表单与AI辅助分析系统-课程项目报告.doc
│   ├── MedDynamicCRF-期末汇报PPT-公开版.pptx
│   ├── images/                                      # 11 张全栈实机原生高清截图
│   ├── 01-零基础MongoDB核心原理与本项目数据库设计白话指南.md
│   ├── 02-期末上台演示8分钟逐字讲稿与防翻车操作剧本.md
│   ├── 03-汇报PPT逐页大纲、5人分工表与老师高频提问Q&A.md
│   └── 04-全功能实操展示教程.md
├── backend/                                         # Spring Boot 3.5 + MongoDB 8.0 后端工程
└── frontend/                                        # Vue 3 + Vite 6 + Element Plus 前端工程
```

---

## 五、快速启动与验证

### 5.1 一键启动（推荐）
在项目根目录打开 PowerShell，执行：
```powershell
.\scripts\start-all.ps1
```
脚本将自动完成：检测并后台启动本机 MongoDB 8.0.34（`127.0.0.1:27017`）→ 启动后端服务（`http://127.0.0.1:8080`）→ 启动前端开发服务器（`http://localhost:5173`）。

停止前后端服务：
```powershell
.\scripts\stop-all.ps1
```

### 5.2 运行后端自动化测试
```powershell
# 请确认 JDK 17 (JAVA_HOME) 与 Maven (mvn) 已配置到环境变量
mvn -f .\backend\pom.xml test
```
测试套件覆盖：
- `TemplateEvolutionAndRuleTest`：单文档原子追加 `v2` 字段、历史 `v1` 无损兼容、男性豁免妊娠必填与脏值剥离、字符串转 BSON Double、BMI/住院天数公式、体温越界拦截、PEP 高危预警。
- `WildcardQueryAnalyticsAndAiTest`：新追加字段区间筛选命中 `idx_dynamic_values_wildcard (IXSCAN)`、`$facet`/`$bucketAuto`/`$unwind` 原生聚合、UTF-8 BOM 动态列 CSV 导出、离线 AI 动态提取新字段与审计落库。

### 5.3 安全声明
本项目源码**不包含任何硬编码 API Key**。在线 AI 能力可通过环境变量 `AI_API_KEY` 注入，或由用户在前端右上角「AI 引擎配置」弹窗中本地保存（仅存放于浏览器 `localStorage`）。留空即可全程使用离线高保真临床规则引擎。
