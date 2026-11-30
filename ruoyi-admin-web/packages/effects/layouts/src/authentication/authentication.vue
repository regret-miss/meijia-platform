<script setup lang="ts">
import type { ToolbarType } from './types';

import { preferences, usePreferences } from '@vben/preferences';

import { Copyright } from '../basic/copyright';
import AuthenticationFormView from './form.vue';
import SloganIcon from './icons/slogan.vue';
import Toolbar from './toolbar.vue';

interface Props {
  appName?: string;
  coverImage?: string;
  logo?: string;
  pageTitle?: string;
  pageDescription?: string;
  sloganImage?: string;
  toolbar?: boolean;
  copyright?: boolean;
  toolbarList?: ToolbarType[];
  clickLogo?: () => void;
}

withDefaults(defineProps<Props>(), {
  appName: '',
  coverImage: '',
  copyright: true,
  logo: '',
  pageDescription: '',
  pageTitle: '',
  sloganImage: '',
  toolbar: true,
  toolbarList: () => ['color', 'language', 'layout', 'theme'],
  clickLogo: () => {},
});

const { authPanelCenter, authPanelLeft, authPanelRight, isDark } =
  usePreferences();
</script>

<template>
  <div
    :class="[isDark ? 'dark' : '']"
    class="flex min-h-full flex-1 select-none overflow-x-hidden"
  >
    <template v-if="toolbar">
      <slot name="toolbar">
        <Toolbar :toolbar-list="toolbarList" />
      </slot>
    </template>
    <!-- 左侧认证面板 -->
    <AuthenticationFormView
      v-if="authPanelLeft"
      class="min-h-full w-2/5 flex-1"
      transition-name="slide-left"
    >
      <template v-if="copyright" #copyright>
        <slot name="copyright">
          <Copyright
            v-if="preferences.copyright.enable"
            v-bind="preferences.copyright"
          />
        </slot>
      </template>
    </AuthenticationFormView>

    <slot name="logo">
      <!-- 头部 Logo 和应用名称 -->
      <div
        v-if="logo || appName"
        :class="{ 'auth-brand-cover': coverImage && !authPanelCenter }"
        class="absolute left-0 top-0 z-10 flex flex-1"
        @click="clickLogo"
      >
        <div
          class="text-foreground lg:text-foreground ml-4 mt-4 flex flex-1 items-center sm:left-6 sm:top-6"
        >
          <img v-if="logo" :alt="appName" :src="logo" class="mr-2" width="42" />
          <p v-if="appName" class="m-0 text-xl font-medium">
            {{ appName }}
          </p>
        </div>
      </div>
    </slot>

    <!-- 系统介绍 -->
    <div v-if="!authPanelCenter" class="relative hidden w-0 flex-1 lg:block">
      <div
        class="bg-background-deep absolute inset-0 h-full w-full dark:bg-[#070709]"
      >
        <img
          v-if="coverImage"
          :alt="pageTitle || appName"
          :src="coverImage"
          class="auth-cover-image"
        />
        <div
          :class="coverImage ? 'auth-cover-scrim' : 'login-background'"
          class="absolute left-0 top-0 size-full"
        ></div>
        <div
          :class="
            coverImage
              ? 'auth-cover-content'
              : 'flex-col-center -enter-x mr-20 h-full'
          "
        >
          <template v-if="sloganImage">
            <img
              :alt="appName"
              :src="sloganImage"
              class="animate-float h-64 w-2/5"
            />
          </template>
          <SloganIcon
            v-else-if="!coverImage"
            :alt="appName"
            class="animate-float h-64 w-2/5"
          />
          <div
            class="auth-cover-title text-1xl text-foreground mt-6 font-sans lg:text-2xl"
          >
            {{ pageTitle }}
          </div>
          <div class="auth-cover-description dark:text-muted-foreground mt-2">
            {{ pageDescription }}
          </div>
        </div>
      </div>
    </div>

    <!-- 中心认证面板 -->
    <div v-if="authPanelCenter" class="flex-center relative w-full">
      <div class="login-background absolute left-0 top-0 size-full"></div>
      <AuthenticationFormView
        class="md:bg-background shadow-primary/5 shadow-float w-full rounded-3xl pb-20 md:w-2/3 lg:w-1/2 xl:w-[36%]"
      >
        <template v-if="copyright" #copyright>
          <slot name="copyright">
            <Copyright
              v-if="preferences.copyright.enable"
              v-bind="preferences.copyright"
            />
          </slot>
        </template>
      </AuthenticationFormView>
    </div>

    <!-- 右侧认证面板 -->
    <AuthenticationFormView
      v-if="authPanelRight"
      class="min-h-full w-[34%] flex-1"
    >
      <template v-if="copyright" #copyright>
        <slot name="copyright">
          <Copyright
            v-if="preferences.copyright.enable"
            v-bind="preferences.copyright"
          />
        </slot>
      </template>
    </AuthenticationFormView>
  </div>
</template>

<style scoped>
.login-background {
  background: linear-gradient(
    154deg,
    #07070915 30%,
    hsl(var(--primary) / 30%) 48%,
    #07070915 64%
  );
  filter: blur(100px);
}

.auth-cover-image {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  object-position: center 48%;
}

.auth-cover-scrim {
  background:
    linear-gradient(90deg, rgba(20, 18, 20, 0.7), rgba(20, 18, 20, 0.08) 72%),
    linear-gradient(0deg, rgba(20, 18, 20, 0.46), transparent 55%);
}

.auth-cover-content {
  position: absolute;
  z-index: 1;
  bottom: 68px;
  left: clamp(40px, 6vw, 92px);
  max-width: 520px;
}

.auth-cover-title {
  color: #f5f2f4;
  font-size: clamp(28px, 3vw, 44px);
  font-weight: 720;
  line-height: 1.18;
}

.auth-cover-description {
  max-width: 36ch;
  color: rgba(245, 242, 244, 0.78) !important;
  font-size: 15px;
  line-height: 1.7;
}

.auth-brand-cover p {
  color: #f5f2f4;
  text-shadow: 0 1px 12px rgba(20, 18, 20, 0.25);
}

@media (max-width: 520px) {
  .auth-brand-cover p {
    display: none;
  }
}

.dark {
  .login-background {
    background: linear-gradient(
      154deg,
      #07070915 30%,
      hsl(var(--primary) / 20%) 48%,
      #07070915 64%
    );
    filter: blur(100px);
  }
}
</style>
