<script setup lang="ts">
defineProps<{ title: string }>();
</script>

<template>
  <section class="nail-detail-section">
    <div class="nail-detail-section__head">
      <h3 class="nail-detail-section__title">{{ title }}</h3>
      <slot name="extra"></slot>
    </div>
    <slot></slot>
  </section>
</template>