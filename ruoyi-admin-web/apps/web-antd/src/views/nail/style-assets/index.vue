<script setup lang="ts">
/* eslint-disable vue/html-closing-bracket-newline */
import type {
  FormInstance,
  FormProps,
  UploadFile,
  UploadProps,
} from 'ant-design-vue';

import type { NailStyleAsset, NailStyleAssetInput } from '#/api/nail';

import { computed, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  DeleteOutlined,
  EditOutlined,
  InboxOutlined,
  PlusOutlined,
  ReloadOutlined,
} from '@ant-design/icons-vue';
import {
  Button as AButton,
  Card as ACard,
  Empty as AEmpty,
  Form as AForm,
  FormItem as AFormItem,
  Image as AImage,
  Input as AInput,
  Modal as AModal,
  Pagination as APagination,
  Select as ASelect,
  Space as ASpace,
  Spin as ASpin,
  Switch as ASwitch,
  Tag as ATag,
  Tooltip as ATooltip,
  Upload as AUpload,
  message,
} from 'ant-design-vue';

import { nailApi } from '#/api/nail';

import {
  assetCategoryOptions,
  assetTagOptions,
  colorFamilyOptions,
  copyrightStatusOptions,
  designStyleOptions,
  finishOptions,
  nailOptionLabel,
  nailShapeOptions,
} from '../_shared/options';
import { runIdempotent } from '../_shared/request-ids';
import { usePagedList } from '../_shared/use-paged-list';
import NailFilterBar from '../components/filter-bar.vue';
import NailPageHeader from '../components/page-header.vue';
import StatusTag from '../components/status-tag.vue';

const { changePage, load, loading, pagination, query, reset, rows, search } =
  usePagedList(nailApi.styleList, {
    category: '',
    copyrightStatus: undefined as string | undefined,
    name: '',
    status: undefined as string | undefined,
    style: '',
  });

const modalOpen = ref(false);
const saving = ref(false);
const editingId = ref<number>();
const formRef = ref<FormInstance>();
const selectedFile = ref<File>();
const fileList = ref<UploadFile[]>([]);
const UploadDragger = AUpload.Dragger;
const form = reactive<NailStyleAssetInput>({
  aiUsable: false,
  category: '',
  colorFamily: '',
  copyrightStatus: 'UNKNOWN',
  craft: '',
  nailShape: '',
  name: '',
  status: 'ACTIVE',
  style: '',
  tags: [],
});
const modalTitle = computed(() =>
  editingId.value ? '编辑款式资产' : '上传款式资产',
);
const formRules: FormProps['rules'] = {
  copyrightStatus: [{ required: true, message: '请选择版权状态' }],
  name: [
    { required: true, message: '请填写款式名称' },
    { max: 160, message: '款式名称不能超过 160 个字符' },
  ],
};

function openEditor(record?: NailStyleAsset) {
  editingId.value = record?.id;
  selectedFile.value = undefined;
  fileList.value = [];
  Object.assign(form, {
    aiUsable: record?.aiUsable ?? false,
    category: record?.category ?? '',
    colorFamily: record?.colorFamily ?? '',
    copyrightStatus: record?.copyrightStatus ?? 'UNKNOWN',
    craft: record?.craft ?? '',
    nailShape: record?.nailShape ?? '',
    name: record?.name ?? '',
    status: record?.status ?? 'ACTIVE',
    style: record?.style ?? '',
    tags: [...(record?.tags ?? [])],
  });
  formRef.value?.clearValidate();
  modalOpen.value = true;
}

const beforeUpload: UploadProps['beforeUpload'] = (file) => {
  if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) {
    message.error('仅支持 JPG、PNG 和 WebP 图片');
    return AUpload.LIST_IGNORE;
  }
  if (file.size > 10 * 1024 * 1024) {
    message.error('图片不能超过 10 MB');
    return AUpload.LIST_IGNORE;
  }
  selectedFile.value = file as File;
  fileList.value = [file];
  return false;
};

const removeSelectedFile: UploadProps['onRemove'] = () => {
  selectedFile.value = undefined;
  fileList.value = [];
  return true;
};

async function save() {
  form.name = form.name.trim();
  try {
    await formRef.value?.validate();
  } catch {
    return;
  }
  if (!editingId.value && !selectedFile.value) {
    message.warning('请选择款式图片');
    return;
  }
  form.tags = [...new Set(form.tags.map((tag) => tag.trim()).filter(Boolean))];
  saving.value = true;
  try {
    const key = `style:${editingId.value ?? 'upload'}:${form.name}`;
    await runIdempotent(key, (requestId) =>
      editingId.value
        ? nailApi.styleUpdate(editingId.value, { ...form }, requestId)
        : nailApi.styleUpload(selectedFile.value!, { ...form }, requestId),
    );
    modalOpen.value = false;
    await load();
  } finally {
    saving.value = false;
  }
}

function remove(record: NailStyleAsset) {
  AModal.confirm({
    title: `删除款式“${record.name}”？`,
    content: '资产将被软删除，历史创作和审计记录继续保留。',
    okType: 'danger',
    onOk: async () => {
      await runIdempotent(`style:delete:${record.id}`, (requestId) =>
        nailApi.styleDelete(record.id, requestId),
      );
      await load();
    },
  });
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page asset-page">
      <NailPageHeader
        title="款式资产"
        description="集中管理实拍与 AI 采纳款式的版权、标签和可用状态。"
      >
        <template #actions>
          <ATooltip title="刷新">
            <AButton :loading="loading" @click="load">
              <template #icon><ReloadOutlined /></template>
            </AButton>
          </ATooltip>
          <AButton
            type="primary"
            v-access:code="['nail:style-asset:create']"
            @click="openEditor()"
          >
            <template #icon><PlusOutlined /></template>上传款式
          </AButton>
        </template>
      </NailPageHeader>

      <NailFilterBar :model="query" @search="search" @reset="reset">
        <AFormItem label="名称">
          <AInput v-model:value="query.name" allow-clear />
        </AFormItem>
        <AFormItem label="分类">
          <ASelect
            v-model:value="query.category"
            allow-clear
            show-search
            option-filter-prop="label"
            placeholder="全部分类"
            style="width: 150px"
            :options="assetCategoryOptions"
          />
        </AFormItem>
        <AFormItem label="风格">
          <ASelect
            v-model:value="query.style"
            allow-clear
            show-search
            option-filter-prop="label"
            placeholder="全部风格"
            style="width: 150px"
            :options="designStyleOptions"
          />
        </AFormItem>
        <AFormItem label="版权">
          <ASelect
            v-model:value="query.copyrightStatus"
            allow-clear
            placeholder="全部"
            style="width: 130px"
            :options="copyrightStatusOptions"
          />
        </AFormItem>
      </NailFilterBar>

      <div class="asset-panel">
        <ASpin :spinning="loading">
          <div v-if="rows.length > 0" class="asset-grid">
            <ACard v-for="asset in rows" :key="asset.id" size="small">
              <template #cover>
                <div class="asset-media">
                  <AImage
                    :src="asset.thumbnailUrl || asset.previewUrl"
                    :preview="{ src: asset.previewUrl }"
                    :alt="asset.name"
                  />
                </div>
              </template>
              <div class="asset-title">
                <strong>{{ asset.name }}</strong
                ><StatusTag :status="asset.status" />
              </div>
              <div class="asset-meta">
                <span>{{ nailOptionLabel(asset.category) }}</span
                ><span>{{ nailOptionLabel(asset.style) }}</span
                ><span>{{ asset.width }} × {{ asset.height }}</span>
              </div>
              <ASpace wrap class="asset-tags">
                <ATag v-for="tag in asset.tags" :key="tag">
                  {{ tag }}
                </ATag>
              </ASpace>
              <div class="asset-footer">
                <div>
                  <StatusTag :status="asset.copyrightStatus" /><ATag
                    :color="asset.aiUsable ? 'blue' : 'default'"
                  >
                    {{ asset.aiUsable ? '可用于 AI' : '仅展示' }}
                  </ATag>
                </div>
                <ASpace :size="2">
                  <ATooltip title="编辑">
                    <AButton
                      type="text"
                      v-access:code="['nail:style-asset:edit']"
                      @click="openEditor(asset)"
                    >
                      <template #icon><EditOutlined /></template>
                    </AButton>
                  </ATooltip>
                  <ATooltip title="删除">
                    <AButton
                      danger
                      type="text"
                      v-access:code="['nail:style-asset:remove']"
                      @click="remove(asset)"
                    >
                      <template #icon><DeleteOutlined /></template>
                    </AButton>
                  </ATooltip>
                </ASpace>
              </div>
            </ACard>
          </div>
          <AEmpty v-else-if="!loading" description="暂无款式资产" />
        </ASpin>
        <APagination
          v-model:current="pagination.current"
          v-model:page-size="pagination.pageSize"
          :total="pagination.total"
          show-size-changer
          :show-total="pagination.showTotal"
          @change="() => changePage(pagination)"
        />
      </div>
    </div>

    <AModal
      v-model:open="modalOpen"
      :confirm-loading="saving"
      :ok-button-props="{ disabled: !editingId && !selectedFile }"
      :title="modalTitle"
      width="min(720px, 94vw)"
      wrap-class-name="nail-asset-editor"
      @ok="save"
    >
      <AForm ref="formRef" layout="vertical" :model="form" :rules="formRules">
        <section v-if="!editingId" class="editor-section upload-section">
          <div class="section-heading">
            <h3>款式图片</h3>
            <span>上传后将用于款式库预览</span>
          </div>
          <AFormItem required>
            <UploadDragger
              v-model:file-list="fileList"
              accept="image/jpeg,image/png,image/webp"
              :before-upload="beforeUpload"
              :max-count="1"
              :multiple="false"
              @remove="removeSelectedFile"
            >
              <p class="upload-icon"><InboxOutlined /></p>
              <p class="upload-title">拖入图片，或点击选择</p>
              <p class="upload-hint">支持 JPG、PNG、WebP，单张不超过 10 MB</p>
            </UploadDragger>
          </AFormItem>
        </section>

        <section class="editor-section">
          <div class="section-heading">
            <h3>基础信息</h3>
            <span>名称用于门店检索与客户沟通</span>
          </div>
          <AFormItem label="款式名称" name="name" required>
            <AInput
              v-model:value="form.name"
              :maxlength="160"
              placeholder="如：奶油杏仁猫眼法式"
              show-count
            />
          </AFormItem>
          <div class="form-grid">
            <AFormItem label="分类">
              <ASelect
                v-model:value="form.category"
                allow-clear
                show-search
                option-filter-prop="label"
                placeholder="选择款式分类"
                :options="assetCategoryOptions"
              />
            </AFormItem>
            <AFormItem label="设计风格">
              <ASelect
                v-model:value="form.style"
                allow-clear
                show-search
                option-filter-prop="label"
                placeholder="选择设计风格"
                :options="designStyleOptions"
              />
            </AFormItem>
            <AFormItem label="主色系">
              <ASelect
                v-model:value="form.colorFamily"
                allow-clear
                show-search
                option-filter-prop="label"
                placeholder="选择主色系"
                :options="colorFamilyOptions"
              />
            </AFormItem>
            <AFormItem label="推荐甲型">
              <ASelect
                v-model:value="form.nailShape"
                allow-clear
                show-search
                option-filter-prop="label"
                placeholder="选择推荐甲型"
                :options="nailShapeOptions"
              />
            </AFormItem>
            <AFormItem label="主要工艺">
              <ASelect
                v-model:value="form.craft"
                allow-clear
                show-search
                option-filter-prop="label"
                placeholder="选择主要工艺"
                :options="finishOptions"
              />
            </AFormItem>
            <AFormItem label="版权状态" name="copyrightStatus" required>
              <ASelect
                v-model:value="form.copyrightStatus"
                placeholder="选择版权状态"
                :options="copyrightStatusOptions"
              />
            </AFormItem>
          </div>
          <AFormItem label="场景标签">
            <ASelect
              v-model:value="form.tags"
              mode="tags"
              :max-tag-count="8"
              :max-tag-text-length="64"
              placeholder="选择常用标签，也可输入自定义标签"
              :options="assetTagOptions"
            />
          </AFormItem>
        </section>

        <section class="editor-section settings-section">
          <div class="section-heading"><h3>使用设置</h3></div>
          <div class="setting-row">
            <div>
              <strong>允许 AI 创作参考</strong>
              <span>仅在版权确认后建议开启</span>
            </div>
            <ASwitch v-model:checked="form.aiUsable" />
          </div>
          <div class="setting-row">
            <div>
              <strong>立即启用资产</strong>
              <span>停用后不会出现在日常选款中</span>
            </div>
            <ASwitch
              v-model:checked="form.status"
              checked-value="ACTIVE"
              un-checked-value="INACTIVE"
            />
          </div>
        </section>
      </AForm>
    </AModal>
  </Page>
</template>

<style scoped>
.asset-title,
.asset-footer,
.switch-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.asset-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}
.asset-grid :deep(.ant-card) {
  overflow: hidden;
  border-radius: var(--nail-radius-md);
}
.asset-media {
  width: 100%;
  aspect-ratio: 4 / 3;
  overflow: hidden;
  background: hsl(var(--muted));
}
.asset-media :deep(.ant-image),
.asset-media :deep(img) {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.asset-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 12px;
  margin-top: 8px;
  color: hsl(var(--muted-foreground));
  font-size: 12px;
}
.asset-tags {
  min-height: 30px;
  margin-top: 10px;
}
.asset-footer {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px solid hsl(var(--border));
}
.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 16px;
}
.editor-section + .editor-section {
  margin-top: 22px;
}
.section-heading {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}
.section-heading h3 {
  margin: 0;
  color: var(--nail-text);
  font-size: 15px;
  font-weight: 700;
}
.section-heading span,
.setting-row span {
  color: var(--nail-text-muted);
  font-size: 12px;
}
.upload-section :deep(.ant-form-item) {
  margin-bottom: 0;
}
.upload-section :deep(.ant-upload-drag) {
  border-color: var(--nail-border);
  background: var(--nail-surface);
}
.upload-section :deep(.ant-upload-drag:hover) {
  border-color: var(--nail-accent);
}
.upload-icon {
  margin: 0 0 8px;
  color: var(--nail-accent);
  font-size: 30px;
}
.upload-title {
  margin: 0;
  color: var(--nail-text);
  font-size: 14px;
  font-weight: 650;
}
.upload-hint {
  margin: 5px 0 0;
  color: var(--nail-text-muted);
  font-size: 12px;
}
.settings-section {
  border-top: 1px solid var(--nail-border);
  padding-top: 18px;
}
.setting-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  min-height: 52px;
}
.setting-row + .setting-row {
  border-top: 1px solid var(--nail-border);
}
.setting-row > div {
  display: grid;
  gap: 3px;
}
.setting-row strong {
  color: var(--nail-text);
  font-size: 13px;
  font-weight: 650;
}
@media (max-width: 1100px) {
  .asset-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
@media (max-width: 800px) {
  .asset-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 560px) {
  .asset-grid,
  .form-grid {
    grid-template-columns: 1fr;
  }
  .section-heading {
    align-items: flex-start;
    flex-direction: column;
    gap: 3px;
  }
}
</style>
