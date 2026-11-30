<script setup lang="ts">
/* eslint-disable vue/html-closing-bracket-newline */
import type { TableColumnsType, UploadFile, UploadProps } from 'ant-design-vue';

import type {
  KnowledgeDocument,
  KnowledgeEntry,
  KnowledgeEntryInput,
} from '#/api/nail';

import { computed, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  CheckOutlined,
  DeleteOutlined,
  EditOutlined,
  FileTextOutlined,
  PlusOutlined,
  ReloadOutlined,
  SendOutlined,
  StopOutlined,
  SyncOutlined,
  UploadOutlined,
} from '@ant-design/icons-vue';
import {
  Button as AButton,
  Form as AForm,
  FormItem as AFormItem,
  Input as AInput,
  Modal as AModal,
  Segmented as ASegmented,
  Select as ASelect,
  Space as ASpace,
  Table as ATable,
  Tag as ATag,
  Textarea as ATextarea,
  Tooltip as ATooltip,
  Upload as AUpload,
  message,
} from 'ant-design-vue';

import { nailApi } from '#/api/nail';

import { parseTags, statusLabel } from '../_shared/format';
import {
  assetTagOptions,
  knowledgeEntryTypeOptions,
  nailOptionLabel,
} from '../_shared/options';
import { runIdempotent } from '../_shared/request-ids';
import { usePagedList } from '../_shared/use-paged-list';
import NailFilterBar from '../components/filter-bar.vue';
import NailPageHeader from '../components/page-header.vue';
import StatusTag from '../components/status-tag.vue';

const vectorStatusOptions = ['PENDING', 'INDEXING', 'INDEXED', 'FAILED'].map(
  (value) => ({ label: statusLabel(value), value }),
);
const columns: TableColumnsType<KnowledgeEntry> = [
  { title: '标题', dataIndex: 'title', width: 240 },
  { title: '类型', dataIndex: 'entryType', width: 130 },
  { title: '标签', dataIndex: 'tagsJson' },
  { title: '来源', dataIndex: 'sourceName', width: 180 },
  { title: '版本', dataIndex: 'version', width: 80 },
  { title: '向量状态', dataIndex: 'vectorStatus', width: 110 },
  { title: '内容状态', dataIndex: 'status', width: 100 },
  { title: '更新时间', dataIndex: 'updateTime', width: 180 },
  { title: '操作', key: 'action', fixed: 'right', width: 280 },
];
const documentColumns: TableColumnsType<KnowledgeDocument> = [
  { title: '文件名', dataIndex: 'fileName', width: 280 },
  { title: '类型', dataIndex: 'entryType', width: 130 },
  { title: '分块数', dataIndex: 'chunkCount', width: 90 },
  { title: '文本字符', dataIndex: 'characterCount', width: 110 },
  { title: '文件大小', dataIndex: 'fileSize', width: 110 },
  { title: '状态', dataIndex: 'status', width: 110 },
  { title: '导入时间', dataIndex: 'createTime', width: 180 },
  { title: '操作', key: 'action', fixed: 'right', width: 280 },
];

const { changePage, load, loading, pagination, query, reset, rows, search } =
  usePagedList(nailApi.knowledgeList, {
    entryType: undefined as string | undefined,
    status: undefined as string | undefined,
    title: '',
    vectorStatus: undefined as string | undefined,
  });
const modalOpen = ref(false);
const saving = ref(false);
const editingId = ref<number>();
const tags = ref<string[]>([]);
const form = reactive<KnowledgeEntryInput>({
  content: '',
  entryType: 'FAQ',
  status: 'ACTIVE',
  tagsJson: '[]',
  title: '',
});
const modalTitle = computed(() => (editingId.value ? '编辑知识' : '新增知识'));
const activeView = ref<'documents' | 'entries'>('entries');
const documentList = usePagedList(nailApi.knowledgeDocumentList, {
  entryType: undefined as string | undefined,
  fileName: '',
  status: undefined as string | undefined,
});
const documentModalOpen = ref(false);
const importing = ref(false);
const selectedDocument = ref<File>();
const documentFileList = ref<UploadFile[]>([]);
const documentTags = ref<string[]>([]);
const documentForm = reactive({ entryType: 'OTHER', tagsJson: '[]' });
type GovernanceAction =
  | 'approve'
  | 'delete'
  | 'reindex'
  | 'revoke'
  | 'submit-review';
type GovernanceKind = 'document' | 'entry';
interface GovernanceTarget {
  id: number;
  kind: GovernanceKind;
  label: string;
  version: number;
}
const governanceModalOpen = ref(false);
const governanceSaving = ref(false);
const governanceReason = ref('');
const governanceAction = ref<GovernanceAction>('submit-review');
const governanceTarget = ref<GovernanceTarget>();
const governanceCopy: Record<
  GovernanceAction,
  { button: string; title: string }
> = {
  approve: { button: '发布', title: '发布知识' },
  delete: { button: '删除', title: '删除文档' },
  reindex: { button: '重建', title: '重建向量索引' },
  revoke: { button: '撤销', title: '撤销知识' },
  'submit-review': { button: '提交', title: '提交审核' },
};
const governanceModalTitle = computed(
  () => governanceCopy[governanceAction.value].title,
);

function openGovernance(
  kind: GovernanceKind,
  record: KnowledgeDocument | KnowledgeEntry,
  action: GovernanceAction,
) {
  governanceTarget.value = {
    id: record.id,
    kind,
    label: 'fileName' in record ? record.fileName : record.title,
    version: record.version,
  };
  governanceAction.value = action;
  governanceReason.value = '';
  governanceModalOpen.value = true;
}

async function confirmGovernance() {
  const target = governanceTarget.value;
  const reason = governanceReason.value.trim();
  if (!target || !reason) {
    message.warning('请填写操作原因');
    return;
  }
  governanceSaving.value = true;
  try {
    const action = governanceAction.value;
    const key = `knowledge-governance:${target.kind}:${target.id}:${action}:${target.version}`;
    await runIdempotent(key, async (requestId) => {
      const data = { reason };
      if (action === 'delete') {
        if (target.kind !== 'document') {
          throw new Error('仅源文档支持此删除流程');
        }
        await nailApi.knowledgeDocumentDelete(target.id, reason, requestId);
        return;
      }
      if (target.kind === 'document') {
        if (action === 'submit-review') {
          await nailApi.knowledgeDocumentSubmitReview(
            target.id,
            data,
            requestId,
          );
          return;
        }
        if (action === 'approve') {
          await nailApi.knowledgeDocumentApprove(target.id, data, requestId);
          return;
        }
        if (action === 'revoke') {
          await nailApi.knowledgeDocumentRevoke(target.id, data, requestId);
          return;
        }
        await nailApi.knowledgeDocumentReindex(target.id, data, requestId);
        return;
      }
      if (action === 'submit-review') {
        await nailApi.knowledgeSubmitReview(target.id, data, requestId);
        return;
      }
      if (action === 'approve') {
        await nailApi.knowledgeApprove(target.id, data, requestId);
        return;
      }
      if (action === 'revoke') {
        await nailApi.knowledgeRevoke(target.id, data, requestId);
        return;
      }
      await nailApi.knowledgeReindex(target.id, data, requestId);
    });
    governanceModalOpen.value = false;
    await Promise.all([documentList.load(), load()]);
  } finally {
    governanceSaving.value = false;
  }
}

const beforeDocumentUpload: UploadProps['beforeUpload'] = (file) => {
  const extension = file.name.split('.').pop()?.toLowerCase() ?? '';
  if (!['doc', 'docx', 'markdown', 'md', 'pdf', 'txt'].includes(extension)) {
    message.error('仅支持 PDF、DOC、DOCX、TXT 和 Markdown 文档');
    return AUpload.LIST_IGNORE;
  }
  if (file.size > 10 * 1024 * 1024) {
    message.error('文档不能超过 10 MB');
    return AUpload.LIST_IGNORE;
  }
  selectedDocument.value = file as File;
  documentFileList.value = [file];
  return false;
};

function openDocumentImporter() {
  selectedDocument.value = undefined;
  documentFileList.value = [];
  documentTags.value = [];
  documentForm.entryType = 'OTHER';
  documentForm.tagsJson = '[]';
  documentModalOpen.value = true;
}

async function importDocument() {
  if (!selectedDocument.value) {
    message.warning('请选择要导入的文档');
    return;
  }
  documentForm.tagsJson = JSON.stringify(documentTags.value);
  importing.value = true;
  try {
    const key = `knowledge-document:${selectedDocument.value.name}:${selectedDocument.value.size}`;
    await runIdempotent(key, (requestId) =>
      nailApi.knowledgeDocumentUpload(
        selectedDocument.value!,
        { ...documentForm },
        requestId,
      ),
    );
    documentModalOpen.value = false;
    await Promise.all([documentList.load(), load()]);
  } finally {
    importing.value = false;
  }
}

function removeDocument(record: KnowledgeDocument) {
  openGovernance('document', record, 'delete');
}

function formatBytes(value: number) {
  if (value < 1024) return `${value} B`;
  if (value < 1024 * 1024) return `${(value / 1024).toFixed(1)} KB`;
  return `${(value / 1024 / 1024).toFixed(1)} MB`;
}

function refreshCurrentView() {
  return activeView.value === 'entries' ? load() : documentList.load();
}

function openEditor(record?: KnowledgeEntry) {
  editingId.value = record?.id;
  Object.assign(form, {
    content: record?.content ?? '',
    entryType: record?.entryType ?? 'FAQ',
    status: 'DRAFT',
    tagsJson: record?.tagsJson ?? '[]',
    title: record?.title ?? '',
  });
  tags.value = parseTags(record?.tagsJson);
  modalOpen.value = true;
}

async function save() {
  form.title = form.title.trim();
  form.content = form.content.trim();
  if (!form.title || !form.content) {
    message.warning('请填写知识标题和内容');
    return;
  }
  form.tagsJson = JSON.stringify(tags.value);
  saving.value = true;
  try {
    const key = `knowledge:${editingId.value ?? 'create'}:${form.title}`;
    await runIdempotent(key, (requestId) =>
      editingId.value
        ? nailApi.knowledgeUpdate(editingId.value, { ...form }, requestId)
        : nailApi.knowledgeCreate({ ...form }, requestId),
    );
    modalOpen.value = false;
    await load();
  } finally {
    saving.value = false;
  }
}

function remove(record: KnowledgeEntry) {
  AModal.confirm({
    title: `删除知识“${record.title}”？`,
    content: '删除后将从租户检索范围中移除。',
    okType: 'danger',
    onOk: async () => {
      await runIdempotent(
        `knowledge-delete:${record.id}:${record.version}`,
        (requestId) =>
          nailApi.knowledgeDelete(record.id, '由管理端删除', requestId),
      );
      await load();
    },
  });
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="接待知识库"
        description="维护租户私有知识，并查看向量索引状态与版本。"
      >
        <template #actions>
          <ATooltip title="刷新">
            <AButton
              :loading="loading || documentList.loading.value"
              @click="refreshCurrentView"
            >
              <template #icon><ReloadOutlined /></template>
            </AButton>
          </ATooltip>
          <AButton
            v-if="activeView === 'documents'"
            type="primary"
            v-access:code="['nail:knowledge:add']"
            @click="openDocumentImporter"
          >
            <template #icon><UploadOutlined /></template>导入文档
          </AButton>
          <AButton
            v-else
            type="primary"
            v-access:code="['nail:knowledge:add']"
            @click="openEditor()"
          >
            <template #icon><PlusOutlined /></template>新增知识
          </AButton>
        </template>
      </NailPageHeader>
      <ASegmented
        v-model:value="activeView"
        class="view-switcher"
        :options="[
          { label: '知识条目', value: 'entries' },
          { label: '源文档', value: 'documents' },
        ]"
      />
      <NailFilterBar
        v-if="activeView === 'entries'"
        :model="query"
        @search="search"
        @reset="reset"
      >
        <AFormItem label="标题">
          <AInput v-model:value="query.title" allow-clear />
        </AFormItem>
        <AFormItem label="类型">
          <ASelect
            v-model:value="query.entryType"
            allow-clear
            placeholder="全部"
            style="width: 150px"
            :options="knowledgeEntryTypeOptions"
          />
        </AFormItem>
        <AFormItem label="向量状态">
          <ASelect
            v-model:value="query.vectorStatus"
            allow-clear
            placeholder="全部"
            style="width: 130px"
            :options="vectorStatusOptions"
          />
        </AFormItem>
      </NailFilterBar>
      <NailFilterBar
        v-else
        :model="documentList.query"
        @search="documentList.search"
        @reset="documentList.reset"
      >
        <AFormItem label="文件名">
          <AInput v-model:value="documentList.query.fileName" allow-clear />
        </AFormItem>
        <AFormItem label="类型">
          <ASelect
            v-model:value="documentList.query.entryType"
            allow-clear
            placeholder="全部"
            style="width: 150px"
            :options="knowledgeEntryTypeOptions"
          />
        </AFormItem>
      </NailFilterBar>
      <ATable
        v-if="activeView === 'entries'"
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        :pagination="pagination"
        row-key="id"
        :scroll="{ x: 1100 }"
        @change="changePage"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.dataIndex === 'entryType'">
            {{ nailOptionLabel(record.entryType) }}
          </template>
          <template v-else-if="column.dataIndex === 'tagsJson'">
            <ASpace wrap>
              <ATag v-for="tag in parseTags(record.tagsJson)" :key="tag">
                {{ tag }}
              </ATag>
            </ASpace>
          </template>
          <template
            v-else-if="
              column.dataIndex === 'vectorStatus' ||
              column.dataIndex === 'status'
            "
          >
            <StatusTag :status="record[column.dataIndex]" />
          </template>
          <template v-else-if="column.key === 'action'">
            <ASpace v-if="!record.documentId" :size="4">
              <AButton
                v-if="record.status === 'DRAFT'"
                size="small"
                type="link"
                v-access:code="['nail:knowledge:submit']"
                @click="
                  openGovernance(
                    'entry',
                    record as KnowledgeEntry,
                    'submit-review',
                  )
                "
              >
                <template #icon><SendOutlined /></template>提交
              </AButton>
              <AButton
                v-else-if="record.status === 'PENDING_REVIEW'"
                size="small"
                type="link"
                v-access:code="['nail:knowledge:review']"
                @click="
                  openGovernance('entry', record as KnowledgeEntry, 'approve')
                "
              >
                <template #icon><CheckOutlined /></template>发布
              </AButton>
              <AButton
                v-if="record.status === 'ACTIVE'"
                size="small"
                type="link"
                v-access:code="['nail:knowledge:reindex']"
                @click="
                  openGovernance('entry', record as KnowledgeEntry, 'reindex')
                "
              >
                <template #icon><SyncOutlined /></template>重建
              </AButton>
              <AButton
                v-if="record.status === 'ACTIVE'"
                danger
                size="small"
                type="link"
                v-access:code="['nail:knowledge:review']"
                @click="
                  openGovernance('entry', record as KnowledgeEntry, 'revoke')
                "
              >
                <template #icon><StopOutlined /></template>撤销
              </AButton>
              <AButton
                size="small"
                type="link"
                v-access:code="['nail:knowledge:edit']"
                @click="openEditor(record as KnowledgeEntry)"
              >
                <template #icon><EditOutlined /></template>编辑
              </AButton>
              <AButton
                danger
                size="small"
                type="link"
                v-access:code="['nail:knowledge:remove']"
                @click="remove(record as KnowledgeEntry)"
              >
                <template #icon><DeleteOutlined /></template>
              </AButton>
            </ASpace>
            <ATooltip v-else title="请在源文档视图统一管理">
              <FileTextOutlined class="document-source-icon" />
            </ATooltip>
          </template>
          <template v-else-if="column.dataIndex === 'sourceName'">
            <span v-if="record.sourceName" class="source-name">
              {{ record.sourceName }} · {{ record.chunkIndex }}/{{
                record.chunkCount
              }}
            </span>
            <span v-else>手工录入</span>
          </template>
        </template>
      </ATable>
      <ATable
        v-else
        :columns="documentColumns"
        :data-source="documentList.rows.value"
        :loading="documentList.loading.value"
        :pagination="documentList.pagination"
        row-key="id"
        :scroll="{ x: 1080 }"
        @change="documentList.changePage"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.dataIndex === 'entryType'">
            {{ nailOptionLabel(record.entryType) }}
          </template>
          <template v-else-if="column.dataIndex === 'fileName'">
            <div class="document-name">
              <FileTextOutlined />
              <span>{{ record.fileName }}</span>
            </div>
          </template>
          <template v-else-if="column.dataIndex === 'fileSize'">
            {{ formatBytes(record.fileSize) }}
          </template>
          <template v-else-if="column.dataIndex === 'status'">
            <StatusTag :status="record.status" />
          </template>
          <template v-else-if="column.key === 'action'">
            <ASpace :size="4">
              <AButton
                v-if="record.status === 'DRAFT'"
                size="small"
                type="link"
                v-access:code="['nail:knowledge:submit']"
                @click="
                  openGovernance(
                    'document',
                    record as KnowledgeDocument,
                    'submit-review',
                  )
                "
              >
                <template #icon><SendOutlined /></template>提交
              </AButton>
              <AButton
                v-else-if="record.status === 'PENDING_REVIEW'"
                size="small"
                type="link"
                v-access:code="['nail:knowledge:review']"
                @click="
                  openGovernance(
                    'document',
                    record as KnowledgeDocument,
                    'approve',
                  )
                "
              >
                <template #icon><CheckOutlined /></template>发布
              </AButton>
              <AButton
                v-if="record.status === 'ACTIVE'"
                size="small"
                type="link"
                v-access:code="['nail:knowledge:reindex']"
                @click="
                  openGovernance(
                    'document',
                    record as KnowledgeDocument,
                    'reindex',
                  )
                "
              >
                <template #icon><SyncOutlined /></template>重建
              </AButton>
              <AButton
                v-if="record.status === 'ACTIVE'"
                danger
                size="small"
                type="link"
                v-access:code="['nail:knowledge:review']"
                @click="
                  openGovernance(
                    'document',
                    record as KnowledgeDocument,
                    'revoke',
                  )
                "
              >
                <template #icon><StopOutlined /></template>撤销
              </AButton>
              <AButton
                danger
                size="small"
                type="link"
                v-access:code="['nail:knowledge:remove']"
                @click="removeDocument(record as KnowledgeDocument)"
              >
                <template #icon><DeleteOutlined /></template>
              </AButton>
            </ASpace>
          </template>
        </template>
      </ATable>
    </div>

    <AModal
      v-model:open="modalOpen"
      :confirm-loading="saving"
      :title="modalTitle"
      width="min(760px, 94vw)"
      @ok="save"
    >
      <AForm layout="vertical" :model="form">
        <div class="form-row">
          <AFormItem label="标题" required>
            <AInput v-model:value="form.title" :maxlength="200" />
          </AFormItem>
          <AFormItem label="类型" required>
            <ASelect
              v-model:value="form.entryType"
              :options="knowledgeEntryTypeOptions"
            />
          </AFormItem>
        </div>
        <AFormItem label="标签">
          <ASelect
            v-model:value="tags"
            mode="tags"
            :max-tag-count="8"
            placeholder="选择常用标签，也可输入自定义标签"
            :options="assetTagOptions"
          />
        </AFormItem>
        <AFormItem label="知识内容" required>
          <ATextarea
            v-model:value="form.content"
            :maxlength="20000"
            :rows="12"
            show-count
          />
        </AFormItem>
      </AForm>
    </AModal>

    <AModal
      v-model:open="governanceModalOpen"
      :confirm-loading="governanceSaving"
      :ok-button-props="{ danger: governanceAction === 'delete' }"
      :ok-text="governanceCopy[governanceAction].button"
      :title="governanceModalTitle"
      width="min(520px, 94vw)"
      @ok="confirmGovernance"
    >
      <AForm layout="vertical">
        <AFormItem :label="governanceTarget?.label" />
        <AFormItem label="操作原因" required>
          <ATextarea
            v-model:value="governanceReason"
            :maxlength="500"
            :rows="4"
            show-count
          />
        </AFormItem>
      </AForm>
    </AModal>

    <AModal
      v-model:open="documentModalOpen"
      :confirm-loading="importing"
      :ok-button-props="{ disabled: !selectedDocument }"
      title="导入知识文档"
      width="min(620px, 94vw)"
      @ok="importDocument"
    >
      <AForm layout="vertical" :model="documentForm">
        <AFormItem label="文档" required>
          <AUpload
            v-model:file-list="documentFileList"
            accept=".pdf,.doc,.docx,.txt,.md,.markdown"
            :before-upload="beforeDocumentUpload"
            :max-count="1"
          >
            <AButton>
              <template #icon><UploadOutlined /></template>选择文档
            </AButton>
          </AUpload>
          <p class="field-hint">
            支持 PDF、Word、TXT、Markdown，单个文件不超过 10 MB
          </p>
        </AFormItem>
        <AFormItem label="知识类型" required>
          <ASelect
            v-model:value="documentForm.entryType"
            :options="knowledgeEntryTypeOptions"
          />
        </AFormItem>
        <AFormItem label="标签">
          <ASelect
            v-model:value="documentTags"
            mode="tags"
            :max-tag-count="8"
            :max-tag-text-length="50"
            placeholder="选择常用标签，也可输入自定义标签"
            :options="assetTagOptions"
          />
        </AFormItem>
      </AForm>
    </AModal>
  </Page>
</template>

<style scoped>
.form-row {
  display: grid;
  grid-template-columns: 1.6fr 1fr;
  gap: 16px;
}
.view-switcher {
  justify-self: start;
}
.document-name {
  display: flex;
  align-items: center;
  min-width: 0;
  gap: 8px;
}
.document-name span,
.source-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.document-source-icon {
  color: hsl(var(--muted-foreground));
}
.field-hint {
  margin-top: 8px;
  color: hsl(var(--muted-foreground));
  font-size: 13px;
}
@media (max-width: 640px) {
  .form-row {
    grid-template-columns: 1fr;
    gap: 0;
  }
}
</style>
