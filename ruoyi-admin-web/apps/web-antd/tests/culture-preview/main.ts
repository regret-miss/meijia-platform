import { createApp, defineComponent, h, ref } from 'vue';
import { ConfigProvider } from 'ant-design-vue';
import zhCN from 'ant-design-vue/es/locale/zh_CN';
import Culture from '../../src/views/nail/culture/index.vue';
import ConsumerMerges from '../../src/views/nail/consumer-merges/index.vue';
import 'ant-design-vue/dist/reset.css';
import './preview.css';

// Isolated, disposable UI fixture. Never imports admin sessions or calls the business server.
const app = createApp(defineComponent({ setup() {
  const selection = ref('culture');
  return () => h(ConfigProvider, { locale: zhCN }, {
    default: () => [h('aside', { class: 'fixture-label' }, [
      '交互验证 · 内存模拟数据，不连接业务数据库 ',
      h('button', { onClick: () => { selection.value = 'culture'; } }, '文化授权预览'), ' / ',
      h('button', { onClick: () => { selection.value = 'merge'; } }, '合并申请预览'),
    ]), h(selection.value === 'culture' ? Culture : ConsumerMerges)],
  });
} }));
app.directive('access', { mounted() { /* All fixture actions enabled for interaction checks. */ } });
app.mount('#app');
