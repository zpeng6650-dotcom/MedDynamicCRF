# 01 · 零基础 MongoDB 核心原理与本项目数据库设计白话指南

> **写给 BOSS 的贴心导读**：完全没系统学过 MongoDB 也没关系！这份指南用“医院病历档案袋 vs 纸质登记簿”的大白话，帮你 10 分钟吃透 MongoDB 的底层灵魂，并逐行解剖本项目数据库里的真实数据。上台讲架构、回答老师追问看这份，上台实操演示配合同目录的 `02` 讲稿与 `04` 实操教程就稳了！

---

## 一、3 分钟破冰：为什么医疗复杂表单是 MySQL 的噩梦，却是 MongoDB 的主场？

先想象我们项目参考的真实附件——**29 页的《广东健康管理学会 ERCP 临床研究 CRF 表》**，它有两大让传统关系型数据库（MySQL）头疼欲裂的特点：

1. **不同病人的表单内容千差万别（稀疏且多分支）**：
   - 男病人没有“是否妊娠”“分娩孕产史”；
   - 不发烧的病人没有“最高体温”；
   - 没长结石的病人没有“最大结石直径”“结石位置”；
   - 没放支架的病人没有“支架材质”；
   - 没得术后胰腺炎的病人没有“PEP 严重程度”。
2. **科研课题进行到一半，主任医生随时要“加字段”**：
   - 比如上个月已经录了 600 个 ERCP 病人的老数据（`v1` 版），今天主任开会说：“最新论文提出**降钙素原（PCT）**很关键，从今天起表单里加一项 `降钙素原(PCT)`，还要能按它查、按它画统计图，但前面那 600 个病人绝对不能丢、不能报错！”

### 形象比喻：印死格子的 Excel 登记簿（MySQL） vs 弹性电子病历档案袋（MongoDB）

```mermaid
flowchart LR
    subgraph SQL["关系型数据库 MySQL（印死格子的纸质登记簿）"]
        S1["痛点 1：宽表 ALTER TABLE<br/>每加1个新字段就要改表结构锁表<br/>老病人整列全是空洞 NULL"]
        S2["痛点 2：EAV 竖表（把每项拆成行）<br/>查1个病人要 JOIN 十几次<br/>数字全存成字符串，范围查询慢如蜗牛"]
    end

    subgraph NOSQL["文档型数据库 MongoDB 8.0（弹性电子病历档案袋）"]
        M1["无模式/灵活模式 Flexible Schema<br/>每个病人的文档是一个独立 JSON 档案袋<br/>老病人装 v1 化验单，新病人多塞一张 PCT 化验单"]
        M2["单文档天然完整 + 强类型 BSON<br/>读1个病人只需查1份文档，零 JOIN<br/>配合 values.$** 通配符索引，新字段查询秒出"]
    end
```

| 对比维度 | MySQL 传统宽表方案 | MySQL EAV 竖表方案 | 本项目 MongoDB 8.0 文档方案 |
| :--- | :--- | :--- | :--- |
| **后期追加新字段** | 执行 `ALTER TABLE ADD COLUMN`，大表锁表风险高，且需改后端实体类/Mapper | 插入一条属性记录，但查一次表要拼极其复杂的透视 SQL | 往模板数组 `$push` 一条定义，**病例集合零表结构变更、历史数据一行不动** |
| **老数据兼容性** | 所有老行被迫填充大量 `NULL`，表越来越胖 | 缺失行需要反复 `LEFT JOIN` 补齐 | 老文档保持 `v1` 精简体积，前端自动识别并展示 `未采集(v1)` |
| **数据类型安全** | 固定列强类型，但不灵活 | 所有值被迫存成 `VARCHAR`，`"450" < "90"` 排序失真 | **BSON 原生强类型**：数字存 `Double`、多选存 `Array`、日期存规范格式 |
| **未知字段查询性能** | 需手工 `CREATE INDEX` | 几乎无法对单值做数值范围索引 | 提前建 **`values.$**` 通配符索引**，未来任意新字段自动走 `IXSCAN` |

> **一句话总结（上台金句）**：  
> “MySQL 要求‘**先画好一模一样的格子，才能往里填数据**’；而 MongoDB 允许‘**每个病人的病历袋按需装化验单，随时扩容还不惊动历史老病历**’——这正是它天生契合临床动态 CRF 系统的根本原因。”

---

## 二、零基础核心概念 1 对 1 白话速查表

老师提问时常会提到这些专业词，对照这张表，BOSS 直接脱口而出：

| MongoDB 术语 | 对应 MySQL 概念 | 医院白话类比 | 在我们项目里的具体体现 |
| :--- | :--- | :--- | :--- |
| **Database（数据库）** | Database | 医院科研**档案室** | 独立库名 `med_dynamic_crf` |
| **Collection（集合）** | Table（表） | 档案室里的**分类档案柜** | 3 个集合：`form_templates`、`form_records`、`ai_assist_logs` |
| **Document（文档）** | Row（一行记录） | 柜子里的**一份个人病历袋** | 一段 JSON 风格的嵌套数据结构，可包含子对象和数组 |
| **BSON** | 二进制行格式 | **带精确标签的密封病历** | Binary JSON。比普通 JSON 更强：能精准区分整数、浮点数 `Double`、日期 `ISODate`、数组 `Array`、`ObjectId` |
| **`_id` / `ObjectId`** | 自增主键 `id` | **自带出生时间戳的防伪条码** | 24 位十六进制字符串，前 4 字节自带精确到秒的创建时间，全局唯一不撞车 |
| **单文档原子性** | 单行锁更新 | **一次盖章同步完成两件事** | 我们用 `findAndModify` 一条指令同时 `$push` 新字段和 `$inc` 版本号，**无需开启高开销多文档事务** |
| **Wildcard Index（通配符索引）** | 无原生等价物 | **智能全字段速查目录** | `{ "values.$**": 1 }`：告诉 MongoDB 把 `values` 嵌套对象里**现在和未来会出现的所有字段**都自动编入 B-Tree 索引 |
| **Aggregation Pipeline（聚合管道）** | `GROUP BY` + 统计子查询 | **医院检验科多步流水线** | 数据像流水一样经过 `$match`（筛人）→ `$unwind`（拆多选数组）→ `$group`/`$bucketAuto`（分组统计）→ `$facet`（一次多维并行汇总） |

---

## 三、本项目 3 张核心集合真实数据解剖

我们的数据库 `med_dynamic_crf` 里只设计了 **3 个极其精炼、职责分明的集合**，拒绝冗余拆表：

### 集合 1：`form_templates`（表单设计图纸 & 动态字段字典）
存的是“**这份表长什么样、有哪些字段、范围是多少、谁控制谁显隐、什么情况报警**”。  
唯一索引：`idx_template_code_unique` → `{ templateCode: 1 }`。

```json
{
  "_id": "67691a8b...",
  "templateCode": "ERCP_CRF_V2",
  "name": "广东健康管理学会 ERCP 临床研究 CRF 表",
  "currentVersion": 2,                       // 初始为 1；每次追加新字段通过 $inc 原子 +1
  "sections": [
    { "sectionKey": "admission", "title": "一、入院与人口学资料", "order": 1 },
    { "sectionKey": "preop",     "title": "二、既往史与术前检验影像", "order": 2 }
  ],
  "fields": [
    {
      "fieldKey": "is_pregnant",
      "label": "是否妊娠状态",
      "sectionKey": "admission",
      "fieldType": "RADIO",
      "required": true,
      "addedInVersion": 1,                   // v1 初始字段
      "active": true,                        // 软停用标记：停用后置 false，绝不物理删以免丢老表头
      "domain": {
        "options": [ { "label": "是", "value": "是" }, { "label": "否", "value": "否" } ]
      },
      "relation": {
        "visibility": {                      // 条件显隐：只有性别=女才显示并校验必填！
          "logic": "AND",
          "conditions": [ { "dependsOn": "gender", "operator": "EQ", "expectedValue": "女" } ]
        }
      }
    },
    {
      "fieldKey": "pct_level",
      "label": "降钙素原(PCT)",
      "sectionKey": "preop",
      "fieldType": "NUMBER",
      "addedInVersion": 2,                   // <--- 现场动态追加！前端自动亮青绿「v2」版本徽章
      "active": true,
      "domain": { "min": 0.0, "max": 100.0, "precision": 2, "unit": "ng/mL" },
      "relation": {
        "visibility": {
          "logic": "AND",
          "conditions": [ { "dependsOn": "fever_high", "operator": "EQ", "expectedValue": "是" } ]
        }
      }
    }
  ],
  "alertRules": [
    {
      "ruleId": "ALERT_ERCP_PEP",
      "title": "ERCP 术后胰腺炎（PEP）高危诊断预警",
      "level": "DANGER",
      "logic": "AND",
      "conditions": [
        { "dependsOn": "postop_amylase", "operator": "GT", "expectedValue": 300.0 },
        { "dependsOn": "postop_pain",    "operator": "EQ", "expectedValue": "是" }
      ]
    }
  ]
}
```

---

### 集合 2：`form_records`（多态临床病例数据 — 核心灵魂！）

看看同一个集合 `form_records` 里，**前期录入的 `v1` 老病例** 和 **追加字段后录入的 `v2` 新病例** 是如何“和平共处”的：

#### 样本 A：前期录入的 `v1` 老病例（男性，无 `is_pregnant`，也无后加的 `pct_level`）
```json
{
  "_id": ObjectId("67691b01..."),
  "templateCode": "ERCP_CRF_V2",
  "templateVersionAtSubmit": 1,              // 记录提交当时的 Schema 版本号 = 1
  "subjectNo": "ERCP2026001",
  "subjectName": "张建国",
  "triggeredAlerts": [
    "ERCP 术后胰腺炎（PEP）高危诊断预警"       // 入库时规则引擎自动算出的临床预警
  ],
  "values": {                                // 所有动态字段统一放在 values 子文档中！
    "gender": "男",                          // <--- 因为是男性，规则引擎自动剥离了 is_pregnant，绝无脏数据
    "age": 58.0,                             // <--- BSON Double 类型（不是字符串 "58"！）
    "height_cm": 172.0,
    "weight_kg": 76.0,
    "bmi": 25.7,                             // <--- 服务端自动按公式重算入库
    "stone_locations": ["胆总管"],            // <--- 多选框原生保存为 BSON Array，方便 $unwind 统计
    "postop_amylase": 465.0,
    "postop_pain": "是"
    // 注意：根本没有 "pct_level" 这个键！完全不需要改老数据！
  },
  "createdAt": ISODate("2026-12-17T09:00:00Z")
}
```

#### 样本 B：动态追加字段后录入的 `v2` 新病例（自动多出 `pct_level` 键！）
```json
{
  "_id": ObjectId("67692c88..."),
  "templateCode": "ERCP_CRF_V2",
  "templateVersionAtSubmit": 2,              // 记录提交当时的 Schema 版本号 = 2
  "subjectNo": "ERCP2026108",
  "subjectName": "林雪梅",
  "triggeredAlerts": [
    "ERCP 术后胰腺炎（PEP）高危诊断预警",
    "急性胆管炎 Charcot 三联征临床预警"
  ],
  "values": {
    "gender": "女",
    "is_pregnant": "否",                     // <--- 女性自动展示并保存该分支
    "age": 48.0,
    "fever_high": "是",
    "body_temp": 39.1,
    "pct_level": 5.1,                        // <--- 刚刚动态追加的新字段，直接以 BSON Double 落库！
    "postop_amylase": 450.0,
    "postop_pain": "是"
  },
  "createdAt": ISODate("2026-12-23T09:30:00Z")
}
```

#### `form_records` 上的 3 个高性能索引
1. `idx_template_created_esr`: `{ templateCode: 1, createdAt: -1 }` — 经典 **ESR 原则**（Equality 等值在前，Sort 排序在后），让按模板分页展示最新病例免内存排序直接出结果。
2. `idx_template_subject`: `{ templateCode: 1, subjectNo: 1 }` — 加速按住院号精确查找。
3. **`idx_dynamic_values_wildcard`: `{ "values.$**": 1 }`** — **全场技术大杀器**！无论医生明天追加 `pct_level`、`crp_level` 还是任何叫不上名的新检验指标，只要筛选条件落在 `values.<任意字段>` 上，MongoDB 查询优化器立刻命中此通配符索引，走 **`IXSCAN`**（索引扫描）而非 `COLLSCAN`（全表扫描）！

---

### 集合 3：`ai_assist_logs`（AI 智能辅助使用审计）
记录每一次语音/文本提取（`EXTRACT_FORM`）和单病例/队列风险分析（`ANALYZE_DATA`）使用的是在线大模型（`ONLINE_LLM`）还是离线临床引擎（`OFFLINE_RULE_ENGINE`）、输入摘要、耗时毫秒数，体现医疗信息系统的可追溯合规意识。

---

## 四、本机 `<MongoDB安装目录>` 实操看库小抄

如果演示时老师说“打开数据库给我看看真实存进去的数据和索引”，先确认已双击 `<MongoDB安装目录>\bin\mongod.exe --config mongod.cfg` 启动了本地数据库（`127.0.0.1:27017`，免密直连），然后用下面任意一招即可：

### 招式 1：图形化看库（Robo 3T 或 IDEA Database 工具）
1. **Robo 3T**：双击本机 `<MongoDB安装目录>\打开Robo 3T.lnk`（或运行 `<MongoDB安装目录>\Robo3T_Old\robo3t.exe`），免密连接 `127.0.0.1:27017`；
2. **IDEA 内置数据库工具**：新建 MongoDB 数据源，URL 填 `mongodb://127.0.0.1:27017/med_dynamic_crf`，**身份验证选择「无认证」**（无需用户名密码）；
3. 展开数据库 **`med_dynamic_crf`** → `Collections` → 打开 `form_records` 或 `form_templates`，直接能给老师看一老一新两份文档的不同字段结构！

### 招式 2：`mongosh` 命令行 3 条镇场指令
在 PowerShell 中执行：
```powershell
& "<MongoDB安装目录>\MongoDBShell\bin\mongosh.exe" "mongodb://127.0.0.1:27017/med_dynamic_crf"
```
进入交互提示符后，直接复制执行以下 3 条命令：

```javascript
// 指令 1：查看 form_records 上的全部索引（重点指给老师看 values.$** 通配符索引！）
db.form_records.getIndexes()

// 指令 2：用 explain("executionStats") 现场证明新追加字段 pct_level 筛选命中 IXSCAN
db.form_records.find({
  templateCode: "ERCP_CRF_V2",
  "values.pct_level": { $gte: 2.0 }
}).explain("executionStats").queryPlanner.winningPlan

// 指令 3：一条原生聚合管道按 Schema 版本号分组统计 v1 / v2 混合共存数量
db.form_records.aggregate([
  { $match: { templateCode: "ERCP_CRF_V2" } },
  { $group: { _id: "$templateVersionAtSubmit", count: { $sum: 1 }, avgAmylase: { $avg: "$values.postop_amylase" } } },
  { $sort: { _id: 1 } }
])
```
