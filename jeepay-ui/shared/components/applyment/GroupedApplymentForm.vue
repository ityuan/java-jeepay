<template>
  <div ref="root">
    <a-row :gutter="24">
      <a-col :xs="24" :md="6" :lg="4">
        <a-anchor ref="anchor" :items="anchorItems" :get-container="getContainer" :affix="desktop" :offset-top="16" :target-offset="16" :get-current-anchor="currentAnchor" @click="preventNavigation" />
      </a-col>
      <a-col :xs="24" :md="18" :lg="20">
        <section v-for="(group, index) in groups" :id="sectionId(index)" :key="group" class="mg-b-30" :aria-labelledby="`${sectionId(index)}-title`">
          <a-typography-title :id="`${sectionId(index)}-title`" :level="5">{{ group }}</a-typography-title>
          <slot v-if="businessFields && group === businessGroup" name="business" />
          <ApplymentFields v-else v-bind="$attrs" :fields="fields.filter(field => (field.group || '主体资料') === group)" :model-value="modelValue" @update:model-value="value => emit('update:modelValue', value)" />
        </section>
      </a-col>
    </a-row>
  </div>
</template>
<script setup lang="ts">
import { computed, ref, getCurrentInstance, nextTick, onMounted, onBeforeUnmount } from 'vue'
import ApplymentFields from './ApplymentFields.vue'
const props = defineProps<{ fields: any[]; modelValue: Record<string, any>; businessFields?: any[] }>()
const emit = defineEmits(['update:modelValue'])
const businessGroup = '支付业务及协议配置'
const groups = computed<string[]>(() => [...new Set(props.fields.map(field => field.group || '主体资料')), ...(props.businessFields ? [businessGroup] : [])])
const root = ref<HTMLElement>(), anchor = ref<any>(), desktop = ref(false)
const prefix = `applyment-${getCurrentInstance()!.uid}`
const sectionId = (index: number) => `${prefix}-section-${index}`
const anchorItems = computed(() => groups.value.map((group, index) => ({ key: sectionId(index), href: `#${sectionId(index)}`, title: group })))
function getContainer() { return root.value?.closest<HTMLElement>('.ant-drawer-body') || window }
function currentAnchor(link: string) { return link || anchorItems.value[0]?.href || '' }
function preventNavigation(event: MouseEvent) { event.preventDefault() }
let media: MediaQueryList | undefined
function updateDesktop() { desktop.value = Boolean(media?.matches) }
onMounted(() => { if (typeof window !== 'undefined' && window.matchMedia) { media = window.matchMedia('(min-width: 768px)'); updateDesktop(); media.addEventListener('change', updateDesktop) } })
onBeforeUnmount(() => media?.removeEventListener('change', updateDesktop))
async function locate(message: string) {
  const field = props.fields.find(field => message.includes(field.label) || message.includes(field.name))
  const businessField = props.businessFields?.find(field => message.includes(field.label) || message.includes(field.name))
  if (!field && !businessField && !(props.businessFields && (message.includes(businessGroup) || message.includes('微信商户配置')))) return
  const group = field ? field.group || '主体资料' : businessGroup
  await nextTick()
  anchor.value?.scrollTo(`#${sectionId(groups.value.indexOf(group))}`)
  const name = (field || businessField)?.name || (message.includes('微信商户配置') ? 'wxMerchantConfig' : undefined)
  if (!name) return
  const target = root.value?.querySelector<HTMLElement>(`[data-applyment-field="${name}"] input, [data-applyment-field="${name}"] textarea`)
  target?.focus({ preventScroll: true })
}
defineExpose({ locate })
</script>

<script lang="ts">
export default { inheritAttrs: false }
</script>
