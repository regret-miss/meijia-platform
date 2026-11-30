import { defineComponent, h } from 'vue';
export const Page = defineComponent({
  props: { title: String, description: String },
  setup: (props, { slots }) => () => h('main', { style: 'padding:24px;max-width:1440px;margin:auto' }, [
    h('h1', props.title), h('p', props.description), slots.default?.(),
  ]),
});
