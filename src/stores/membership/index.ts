// =============================================================
// 会员充值流程 Store —— ★ 唯一维护人:hy
// 流程简化:选择套餐后统一进入加载页(50 秒后显示加载失败)
// =============================================================
import { defineStore } from 'pinia'
import { mockPlans } from '@/views/membership/data'
export type PayStep = 'select-plan' | 'loading'

interface MembershipState {
  /** Mock 登录态:是否已登录 */
  loggedIn: boolean
  /** Mock 当前会员等级 */
  memberLevel: string
  /** 流程步骤 */
  step: PayStep
  /** 选中的套餐 id */
  selectedPlanId: string | null
}

export const useMembershipStore = defineStore('membership', {
  state: (): MembershipState => ({
    loggedIn: true,
    memberLevel: '免费版',
    step: 'select-plan',
    selectedPlanId: null,
  }),

  getters: {
    selectedPlan: (state) => mockPlans.find((p) => p.id === state.selectedPlanId) ?? null,
  },

  actions: {
    /** 任意套餐按钮点击后统一进入加载页 */
    selectPlan(id: string) {
      this.selectedPlanId = id
      this.step = 'loading'
    },
    reset() {
      this.step = 'select-plan'
      this.selectedPlanId = null
    },
  },
})
