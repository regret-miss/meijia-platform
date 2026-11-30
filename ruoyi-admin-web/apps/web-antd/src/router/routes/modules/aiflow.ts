import type { RouteRecordRaw } from 'vue-router';

const routes: RouteRecordRaw[] = [
  {
    meta: {
      title: '编辑工作流',
      hideInMenu: true,
    },
    name: 'WorkflowEdit',
    path: '/aiflow/edit/:uuid',
    component: () => import('#/views/aiflow/edit.vue'),
  },
  {
    meta: {
      title: '运行工作流',
      hideInMenu: true,
    },
    name: 'WorkflowRun',
    path: '/aiflow/run/:uuid',
    component: () => import('#/views/aiflow/run.vue'),
  },
];

export default routes;
