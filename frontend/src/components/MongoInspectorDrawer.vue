<template>
  <el-drawer
    :model-value="modelValue"
    title="MongoDB 查询计划与 BSON 透视"
    size="66%"
    destroy-on-close
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <div v-loading="loading">
      <template v-if="data">
        <div class="stat-strip">
          <div class="stat-card" :class="data.winningStage === 'IXSCAN' ? 'is-ok' : 'is-warn'">
            <div class="stat-k">执行阶段</div>
            <div class="stat-v">{{ data.winningStage }}</div>
          </div>
          <div class="stat-card">
            <div class="stat-k">命中索引</div>
            <div class="stat-v is-mono">{{ data.indexName }}</div>
          </div>
          <div class="stat-card">
            <div class="stat-k">键 / 文档 / 返回</div>
            <div class="stat-v">{{ data.keysExamined }} / {{ data.docsExamined }} / {{ data.nReturned }}</div>
          </div>
          <div class="stat-card">
            <div class="stat-k">耗时</div>
            <div class="stat-v">{{ data.executionTimeMs }} ms</div>
          </div>
        </div>

        <div class="med-subtabs" style="margin-bottom: 12px">
          <button type="button" class="med-subtab" :class="{ active: activeTab === 'explain' }" @click="activeTab = 'explain'">
            执行计划
          </button>
          <button type="button" class="med-subtab" :class="{ active: activeTab === 'bson' }" @click="activeTab = 'bson'">
            版本文档对比
          </button>
          <button type="button" class="med-subtab" :class="{ active: activeTab === 'indexes' }" @click="activeTab = 'indexes'">
            集合索引
          </button>
        </div>

        <div v-if="activeTab === 'explain'">
          <div class="block-label">Query Filter</div>
          <pre class="code-viewer">{{ data.mongoQueryJson }}</pre>
          <div class="block-label" style="margin-top: 12px">winningPlan</div>
          <pre class="code-viewer" style="max-height: 320px">{{ data.rawExplainSummary }}</pre>
        </div>

        <div v-else-if="activeTab === 'bson'" class="bson-compare">
          <div>
            <div class="block-label">早期版本文档</div>
            <pre class="code-viewer bson-pre">{{ data.oldestBsonSample || '暂无' }}</pre>
          </div>
          <div>
            <div class="block-label">最新版本文档</div>
            <pre class="code-viewer bson-pre">{{ data.newestBsonSample || '暂无' }}</pre>
          </div>
        </div>

        <div v-else>
          <el-table :data="data.indexes || []" border size="small">
            <el-table-column prop="name" label="索引名" width="240" />
            <el-table-column label="Key Pattern">
              <template #default="{ row }">
                <code class="mono-code">{{ JSON.stringify(row.key) }}</code>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </template>
    </div>
  </el-drawer>
</template>

<script setup>
import { ref } from 'vue'

defineProps({
  modelValue: { type: Boolean, default: false },
  loading: { type: Boolean, default: false },
  data: { type: Object, default: null }
})

defineEmits(['update:modelValue'])

const activeTab = ref('explain')
</script>

<style scoped>
.stat-strip {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
  margin-bottom: 14px;
}

.stat-card {
  background: #ffffff;
  border: 1px solid var(--border);
  border-top: 3px solid var(--teal-main);
  border-radius: 3px;
  padding: 10px 12px;
}

.stat-card.is-ok { border-top-color: var(--success); }
.stat-card.is-warn { border-top-color: var(--warning); }

.stat-k { font-size: 12px; color: var(--text-sub); }
.stat-v { font-size: 17px; font-weight: 700; color: var(--text-main); margin-top: 3px; }
.stat-card.is-ok .stat-v { color: var(--success); }
.stat-v.is-mono { font-size: 12.5px; font-family: var(--font-mono); color: var(--teal-dark); word-break: break-all; }

.block-label { font-size: 12px; font-weight: 600; color: var(--panel-head-text); margin-bottom: 6px; }

.bson-compare {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.bson-pre { max-height: 460px; }
.mono-code { font-family: var(--font-mono); font-size: 12px; color: var(--teal-dark); }
</style>
