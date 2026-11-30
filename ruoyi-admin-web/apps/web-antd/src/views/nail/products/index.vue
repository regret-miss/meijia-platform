<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  NailProduct,
  NailProductInput,
  NailProductSku,
  NailProductSkuInput,
  NailStyleAsset,
} from '#/api/nail';

import { computed, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  DeleteOutlined,
  EditOutlined,
  PictureOutlined,
  PlusOutlined,
  ReloadOutlined,
} from '@ant-design/icons-vue';
import {
  Button as AButton,
  Form as AForm,
  FormItem as AFormItem,
  Image as AImage,
  Input as AInput,
  InputNumber as AInputNumber,
  Modal as AModal,
  Segmented as ASegmented,
  Select as ASelect,
  Space as ASpace,
  Switch as ASwitch,
  Table as ATable,
  Tag as ATag,
  Textarea as ATextarea,
  Tooltip as ATooltip,
  message,
} from 'ant-design-vue';
import dayjs from 'dayjs';

import { nailApi } from '#/api/nail';

import { formatCent } from '../_shared/format';
import { nailOptionLabel, productTypeOptions } from '../_shared/options';
import { usePagedList } from '../_shared/use-paged-list';
import NailFilterBar from '../components/filter-bar.vue';
import NailPageHeader from '../components/page-header.vue';
import StatusTag from '../components/status-tag.vue';

const columns: TableColumnsType<NailProduct> = [
  { title: 'ID', dataIndex: 'id', width: 92 },
  { title: '主图', key: 'cover', width: 84 },
  { title: '商品信息', key: 'product', width: 238 },
  { title: '分类', dataIndex: 'productType', width: 128 },
  { title: '最低价', key: 'minPrice', width: 112 },
  { title: '最高价', key: 'maxPrice', width: 112 },
  { title: '库存', key: 'inventory', width: 110 },
  { title: 'SKU', key: 'skuCount', width: 92 },
  { title: '状态', dataIndex: 'status', width: 86 },
  { title: '排序', dataIndex: 'sort', width: 76 },
  { title: '时间', key: 'time', width: 172 },
  { title: '操作', key: 'action', fixed: 'right', width: 208 },
];

const skuColumns: TableColumnsType<NailProductSku> = [
  { title: 'SKU 编码', dataIndex: 'skuCode', width: 180 },
  { title: '规格名称', dataIndex: 'name' },
  { title: '售价', dataIndex: 'priceCent', width: 130 },
  { title: '库存', dataIndex: 'stockQuantity', width: 110 },
  { title: '状态', dataIndex: 'status', width: 90 },
  { title: '更新时间', dataIndex: 'updateTime', width: 164 },
  { title: '操作', key: 'action', width: 136 },
];

const { changePage, load, loading, pagination, query, reset, rows, search } =
  usePagedList(nailApi.productList, {
    name: '',
    productType: '',
    status: undefined as string | undefined,
  });

const coverAssets = ref<NailStyleAsset[]>([]);
const coverLoading = ref(false);
const coverOptions = computed(() =>
  coverAssets.value.map((asset) => ({
    label: asset.name,
    thumbnailUrl: asset.thumbnailUrl,
    value: asset.id,
  })),
);

const productOpen = ref(false);
const productSaving = ref(false);
const editingProductId = ref<number>();
const productForm = reactive<NailProductInput>({
  coverAssetId: undefined,
  description: '',
  name: '',
  productCode: '',
  productType: 'PRESS_ON_NAIL',
  sort: 0,
  status: '0',
});
const productTitle = computed(() =>
  editingProductId.value ? '编辑商品' : '新增商品',
);

const skuOpen = ref(false);
const skuSaving = ref(false);
const skuPriceYuan = ref(0);
const parentProductId = ref<number>();
const editingSkuId = ref<number>();
const skuForm = reactive<NailProductSkuInput>({
  name: '',
  priceCent: 0,
  skuCode: '',
  status: '0',
  stockQuantity: 0,
});

const statusSavingIds = ref(new Set<number>());

function formatPrice(value?: number) {
  return value === undefined || value === null ? '待配置' : formatCent(value);
}

function formatTime(value?: string) {
  return value ? dayjs(value).format('YYYY-MM-DD HH:mm') : '-';
}

function inventoryState(quantity: number | string) {
  const normalized = Number(quantity);
  if (normalized === 0) return 'out';
  if (normalized <= 10) return 'low';
  return 'normal';
}

async function loadCoverOptions() {
  if (coverLoading.value || coverAssets.value.length > 0) return;
  coverLoading.value = true;
  try {
    const result = await nailApi.styleList({
      pageNum: 1,
      pageSize: 100,
      status: 'ACTIVE',
    });
    coverAssets.value = result.rows;
  } finally {
    coverLoading.value = false;
  }
}

function openProduct(record?: NailProduct) {
  editingProductId.value = record?.id;
  Object.assign(productForm, {
    coverAssetId: record?.coverAssetId,
    description: record?.description ?? '',
    name: record?.name ?? '',
    productCode: record?.productCode ?? '',
    productType: record?.productType ?? 'PRESS_ON_NAIL',
    sort: record?.sort ?? 0,
    status: record?.status ?? '0',
  });
  productOpen.value = true;
  void loadCoverOptions();
}

async function saveProduct() {
  productForm.name = productForm.name.trim();
  productForm.productCode = productForm.productCode.trim();
  if (!productForm.name || !productForm.productCode) {
    message.warning('请填写商品编码和商品名称');
    return;
  }
  productSaving.value = true;
  try {
    await (editingProductId.value
      ? nailApi.productUpdate(editingProductId.value, { ...productForm })
      : nailApi.productCreate({ ...productForm }));
    productOpen.value = false;
    await load();
  } finally {
    productSaving.value = false;
  }
}

async function toggleProductStatus(record: NailProduct, enabled: boolean) {
  statusSavingIds.value = new Set(statusSavingIds.value).add(record.id);
  try {
    await nailApi.productUpdateStatus(record.id, enabled ? '0' : '1');
    await load();
  } finally {
    const next = new Set(statusSavingIds.value);
    next.delete(record.id);
    statusSavingIds.value = next;
  }
}

function removeProduct(record: NailProduct) {
  AModal.confirm({
    title: `删除商品“${record.name}”？`,
    content: '商品和 SKU 将被软删除，历史消费记录不受影响。',
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    onOk: async () => {
      await nailApi.productDelete([record.id]);
      await load();
    },
  });
}

function openSku(product: NailProduct, sku?: NailProductSku) {
  parentProductId.value = product.id;
  editingSkuId.value = sku?.id;
  skuPriceYuan.value = (sku?.priceCent ?? 0) / 100;
  Object.assign(skuForm, {
    name: sku?.name ?? '',
    priceCent: sku?.priceCent ?? 0,
    skuCode: sku?.skuCode ?? '',
    status: sku?.status ?? '0',
    stockQuantity: sku?.stockQuantity ?? 0,
  });
  skuOpen.value = true;
}

async function saveSku() {
  if (!parentProductId.value) return;
  skuForm.name = skuForm.name.trim();
  skuForm.skuCode = skuForm.skuCode.trim();
  skuForm.priceCent = Math.round(skuPriceYuan.value * 100);
  if (!skuForm.name || !skuForm.skuCode) {
    message.warning('请填写 SKU 编码和规格名称');
    return;
  }
  skuSaving.value = true;
  try {
    await (editingSkuId.value
      ? nailApi.skuUpdate(parentProductId.value, editingSkuId.value, {
          ...skuForm,
        })
      : nailApi.skuCreate(parentProductId.value, { ...skuForm }));
    skuOpen.value = false;
    await load();
  } finally {
    skuSaving.value = false;
  }
}

function removeSku(product: NailProduct, sku: NailProductSku) {
  AModal.confirm({
    title: `删除 SKU“${sku.name}”？`,
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    onOk: async () => {
      await nailApi.skuDelete(product.id, sku.id);
      await load();
    },
  });
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="零售商品"
        description="维护穿戴甲与零售商品的主图、售价、库存、排序和上下架状态。"
      >
        <template #actions>
          <ATooltip title="刷新">
            <AButton :loading="loading" aria-label="刷新商品列表" @click="load">
              <template #icon><ReloadOutlined /></template>
            </AButton>
          </ATooltip>
          <AButton
            type="primary"
            v-access:code="['nail:product:create']"
            @click="openProduct()"
          >
            <template #icon><PlusOutlined /></template>
            新增商品
          </AButton>
        </template>
      </NailPageHeader>

      <NailFilterBar :model="query" @search="search" @reset="reset">
        <AFormItem label="商品名称">
          <AInput
            v-model:value="query.name"
            allow-clear
            placeholder="名称关键词"
          />
        </AFormItem>
        <AFormItem label="商品分类">
          <ASelect
            v-model:value="query.productType"
            allow-clear
            placeholder="全部分类"
            style="width: 160px"
            :options="productTypeOptions"
          />
        </AFormItem>
        <AFormItem label="上架状态">
          <ASelect
            v-model:value="query.status"
            allow-clear
            placeholder="全部状态"
            style="width: 136px"
            :options="[
              { label: '已上架', value: '0' },
              { label: '已下架', value: '1' },
            ]"
          />
        </AFormItem>
      </NailFilterBar>

      <ATable
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        :pagination="pagination"
        row-key="id"
        :scroll="{ x: 1514 }"
        @change="changePage"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.dataIndex === 'id'">
            <ATooltip :title="`系统 ID：${record.id}`">
              <span class="record-id">{{ record.id }}</span>
            </ATooltip>
          </template>
          <template v-else-if="column.key === 'cover'">
            <AImage
              v-if="record.coverThumbnailUrl"
              class="product-cover"
              :alt="`${record.name}主图`"
              :src="record.coverThumbnailUrl"
            />
            <div v-else class="product-cover product-cover--empty">
              <PictureOutlined />
            </div>
          </template>
          <template v-else-if="column.key === 'product'">
            <div class="product-identity">
              <strong>{{ record.name }}</strong>
              <span>{{ record.productCode }}</span>
              <ATooltip v-if="record.description" :title="record.description">
                <small>{{ record.description }}</small>
              </ATooltip>
            </div>
          </template>
          <template v-else-if="column.dataIndex === 'productType'">
            <ATag :bordered="false">
              {{ nailOptionLabel(record.productType) }}
            </ATag>
          </template>
          <template v-else-if="column.key === 'minPrice'">
            <span
              class="price-value"
              :class="{ 'text-muted': record.minPriceCent == null }"
            >
              {{ formatPrice(record.minPriceCent) }}
            </span>
          </template>
          <template v-else-if="column.key === 'maxPrice'">
            <span
              class="price-value"
              :class="{ 'text-muted': record.maxPriceCent == null }"
            >
              {{ formatPrice(record.maxPriceCent) }}
            </span>
          </template>
          <template v-else-if="column.key === 'inventory'">
            <div
              class="inventory-cell"
              :data-state="inventoryState(record.totalStockQuantity)"
            >
              <strong>{{ record.totalStockQuantity }}</strong>
              <span v-if="Number(record.totalStockQuantity) === 0"> 缺货 </span>
              <span v-else-if="Number(record.totalStockQuantity) <= 10">
                库存偏低
              </span>
              <span v-else>库存充足</span>
            </div>
          </template>
          <template v-else-if="column.key === 'skuCount'">
            <div class="sku-summary">
              <strong>{{ record.skuCount }}</strong>
              <span>{{ record.activeSkuCount }} 个启用</span>
            </div>
          </template>
          <template v-else-if="column.dataIndex === 'status'">
            <ATooltip :title="record.status === '0' ? '点击下架' : '点击上架'">
              <ASwitch
                :checked="record.status === '0'"
                :loading="statusSavingIds.has(record.id)"
                size="small"
                v-access:code="['nail:product:edit']"
                @change="
                  toggleProductStatus(record as NailProduct, Boolean($event))
                "
              />
            </ATooltip>
          </template>
          <template v-else-if="column.key === 'time'">
            <div class="time-cell">
              <span>{{ formatTime(record.createTime) }}</span>
              <small>更新 {{ formatTime(record.updateTime) }}</small>
            </div>
          </template>
          <template v-else-if="column.key === 'action'">
            <ASpace :size="2">
              <AButton
                size="small"
                type="link"
                v-access:code="['nail:product:edit']"
                @click="openSku(record as NailProduct)"
              >
                <template #icon><PlusOutlined /></template>
                SKU
              </AButton>
              <AButton
                size="small"
                type="link"
                v-access:code="['nail:product:edit']"
                @click="openProduct(record as NailProduct)"
              >
                <template #icon><EditOutlined /></template>
                编辑
              </AButton>
              <ATooltip title="删除商品">
                <AButton
                  danger
                  size="small"
                  type="link"
                  aria-label="删除商品"
                  v-access:code="['nail:product:remove']"
                  @click="removeProduct(record as NailProduct)"
                >
                  <template #icon><DeleteOutlined /></template>
                </AButton>
              </ATooltip>
            </ASpace>
          </template>
        </template>
        <template #expandedRowRender="{ record }">
          <div class="sku-detail">
            <div class="sku-detail__heading">
              <div>
                <strong>SKU 明细</strong>
                <span>{{ record.name }} · 共 {{ record.skuCount }} 个规格</span>
              </div>
              <AButton
                size="small"
                type="link"
                v-access:code="['nail:product:edit']"
                @click="openSku(record as NailProduct)"
              >
                <template #icon><PlusOutlined /></template>
                新增 SKU
              </AButton>
            </div>
            <ATable
              :columns="skuColumns"
              :data-source="record.skus ?? []"
              :pagination="false"
              row-key="id"
              :scroll="{ x: 920 }"
              size="small"
            >
              <template #bodyCell="{ column, record: sku }">
                <template v-if="column.dataIndex === 'priceCent'">
                  <strong>{{ formatCent(sku.priceCent) }}</strong>
                </template>
                <template v-else-if="column.dataIndex === 'stockQuantity'">
                  <span
                    class="stock-value"
                    :data-state="inventoryState(sku.stockQuantity)"
                  >
                    {{ sku.stockQuantity }}
                  </span>
                </template>
                <template v-else-if="column.dataIndex === 'status'">
                  <StatusTag :status="sku.status" />
                </template>
                <template v-else-if="column.dataIndex === 'updateTime'">
                  <span class="table-time">{{
                    formatTime(sku.updateTime)
                  }}</span>
                </template>
                <template v-else-if="column.key === 'action'">
                  <ASpace :size="2">
                    <AButton
                      size="small"
                      type="link"
                      v-access:code="['nail:product:edit']"
                      @click="
                        openSku(record as NailProduct, sku as NailProductSku)
                      "
                    >
                      编辑
                    </AButton>
                    <AButton
                      danger
                      size="small"
                      type="link"
                      v-access:code="['nail:product:edit']"
                      @click="
                        removeSku(record as NailProduct, sku as NailProductSku)
                      "
                    >
                      删除
                    </AButton>
                  </ASpace>
                </template>
              </template>
            </ATable>
          </div>
        </template>
      </ATable>
    </div>

    <AModal
      v-model:open="productOpen"
      :confirm-loading="productSaving"
      :title="productTitle"
      :width="720"
      @ok="saveProduct"
    >
      <AForm layout="vertical" :model="productForm">
        <div class="form-row">
          <AFormItem label="商品编码" required>
            <AInput
              v-model:value="productForm.productCode"
              :maxlength="64"
              placeholder="例如 PRESS-001"
            />
          </AFormItem>
          <AFormItem label="商品名称" required>
            <AInput
              v-model:value="productForm.name"
              :maxlength="100"
              placeholder="请输入对外展示名称"
            />
          </AFormItem>
        </div>
        <div class="form-row">
          <AFormItem label="商品分类" required>
            <ASelect
              v-model:value="productForm.productType"
              show-search
              option-filter-prop="label"
              :options="productTypeOptions"
            />
          </AFormItem>
          <AFormItem label="展示排序" required>
            <AInputNumber
              v-model:value="productForm.sort"
              :min="0"
              :max="999999"
              style="width: 100%"
            />
          </AFormItem>
        </div>
        <AFormItem label="商品主图">
          <ASelect
            v-model:value="productForm.coverAssetId"
            allow-clear
            :loading="coverLoading"
            option-filter-prop="label"
            placeholder="从款式资产库选择"
            show-search
            :options="coverOptions"
          >
            <template #option="option">
              <div class="cover-option">
                <AImage
                  v-if="option.thumbnailUrl"
                  :preview="false"
                  :src="option.thumbnailUrl"
                />
                <span>{{ option.label }}</span>
              </div>
            </template>
          </ASelect>
        </AFormItem>
        <AFormItem label="商品说明">
          <ATextarea
            v-model:value="productForm.description"
            :maxlength="1000"
            :rows="3"
            show-count
          />
        </AFormItem>
        <AFormItem label="上架状态">
          <ASegmented
            v-model:value="productForm.status"
            :options="[
              { label: '立即上架', value: '0' },
              { label: '暂不上架', value: '1' },
            ]"
          />
        </AFormItem>
      </AForm>
    </AModal>

    <AModal
      v-model:open="skuOpen"
      :confirm-loading="skuSaving"
      :title="editingSkuId ? '编辑 SKU' : '新增 SKU'"
      :width="620"
      @ok="saveSku"
    >
      <AForm layout="vertical" :model="skuForm">
        <div class="form-row">
          <AFormItem label="SKU 编码" required>
            <AInput
              v-model:value="skuForm.skuCode"
              :maxlength="64"
              placeholder="例如 PRESS-001-S"
            />
          </AFormItem>
          <AFormItem label="规格名称" required>
            <AInput
              v-model:value="skuForm.name"
              :maxlength="100"
              placeholder="例如 短方形 S 码"
            />
          </AFormItem>
        </div>
        <div class="form-row">
          <AFormItem label="售价（元）" required>
            <AInputNumber
              v-model:value="skuPriceYuan"
              :min="0"
              :max="1000000"
              :precision="2"
              prefix="¥"
              style="width: 100%"
            />
          </AFormItem>
          <AFormItem label="库存数量" required>
            <AInputNumber
              v-model:value="skuForm.stockQuantity"
              :min="0"
              :max="1000000000"
              style="width: 100%"
            />
          </AFormItem>
        </div>
        <AFormItem label="SKU 状态">
          <ASegmented
            v-model:value="skuForm.status"
            :options="[
              { label: '启用', value: '0' },
              { label: '停用', value: '1' },
            ]"
          />
        </AFormItem>
      </AForm>
    </AModal>
  </Page>
</template>

<style scoped>
.product-cover {
  width: 56px;
  height: 56px;
  overflow: hidden;
  border: 1px solid var(--nail-border);
  border-radius: 6px;
  background: var(--nail-canvas);
  object-fit: cover;
}

:deep(.product-cover .ant-image-img) {
  width: 56px;
  height: 56px;
  object-fit: cover;
}

.product-cover--empty {
  display: grid;
  place-items: center;
  color: var(--nail-text-muted);
  font-size: 22px;
}

.product-identity,
.inventory-cell,
.sku-summary {
  display: grid;
  min-width: 0;
}

.product-identity {
  gap: 3px;
}

.product-identity strong {
  overflow: hidden;
  color: var(--nail-text);
  font-size: 14px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.product-identity span,
.product-identity small,
.sku-summary span,
.inventory-cell span,
.time-cell small {
  color: var(--nail-text-muted);
  font-size: 12px;
}

.product-identity small {
  display: block;
  overflow: hidden;
  max-width: 28ch;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.inventory-cell,
.sku-summary {
  gap: 1px;
}

.inventory-cell strong,
.sku-summary strong {
  font-size: 15px;
  font-variant-numeric: tabular-nums;
}

.inventory-cell[data-state='low'] strong,
.stock-value[data-state='low'] {
  color: #b7791f;
}

.inventory-cell[data-state='out'] strong,
.stock-value[data-state='out'] {
  color: #c2414f;
}

.table-time,
.stock-value,
.price-value,
.record-id,
.time-cell {
  font-variant-numeric: tabular-nums;
}

.table-time,
.text-muted,
.record-id,
.time-cell small {
  color: var(--nail-text-muted);
}

.record-id {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.price-value {
  white-space: nowrap;
}

.time-cell {
  display: grid;
  gap: 2px;
  white-space: nowrap;
}

.time-cell small {
  font-size: 12px;
}

.sku-detail {
  padding: 8px 10px 14px 44px;
}

.sku-detail__heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 10px;
}

.sku-detail__heading > div {
  display: flex;
  align-items: baseline;
  min-width: 0;
  gap: 8px;
}

.sku-detail__heading span {
  overflow: hidden;
  color: var(--nail-text-muted);
  font-size: 12px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.form-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 16px;
}

.cover-option {
  display: flex;
  align-items: center;
  min-height: 36px;
  gap: 10px;
}

.cover-option :deep(.ant-image),
.cover-option :deep(.ant-image-img) {
  width: 32px;
  height: 32px;
  border-radius: 4px;
  object-fit: cover;
}

@media (max-width: 640px) {
  .form-row {
    grid-template-columns: minmax(0, 1fr);
    gap: 0;
  }

  .sku-detail {
    padding-left: 8px;
  }
}
</style>
