import { createRouter, createWebHistory } from 'vue-router'
import RecordManagerView from '../views/RecordManagerView.vue'
import TemplateDesignerView from '../views/TemplateDesignerView.vue'
import AnalyticsDashboardView from '../views/AnalyticsDashboardView.vue'

const routes = [
  {
    path: '/',
    name: 'records',
    component: RecordManagerView,
    meta: { title: '临床病例工作台' }
  },
  {
    path: '/designer',
    name: 'designer',
    component: TemplateDesignerView,
    meta: { title: '动态模板与规则中心' }
  },
  {
    path: '/analytics',
    name: 'analytics',
    component: AnalyticsDashboardView,
    meta: { title: '科研聚合统计看板' }
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

export default router
