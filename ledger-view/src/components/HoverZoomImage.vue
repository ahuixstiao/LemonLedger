<script setup>
import { computed, nextTick, onBeforeUnmount, reactive, ref, watch } from 'vue'

const props = defineProps({
  src: { type: String, required: true },
  alt: { type: String, default: '图片' },
  fit: { type: String, default: 'cover' },
  previewSrcList: { type: Array, default: () => [] },
  previewSize: { type: Number, default: 320 },
})

const triggerRef = ref(null)
const previewRef = ref(null)
const visible = ref(false)
const position = reactive({ left: 0, top: 0 })

const resolvedPreviewList = computed(() =>
  props.previewSrcList.length ? props.previewSrcList : [props.src],
)

const previewStyle = computed(() => ({
  left: `${position.left}px`,
  top: `${position.top}px`,
  '--hover-zoom-preview-size': `${props.previewSize}px`,
}))

const hidePreview = () => {
  visible.value = false
}

const positionPreview = () => {
  if (!visible.value || !triggerRef.value) return
  const gap = 12
  const margin = 8
  const rect = triggerRef.value.getBoundingClientRect()
  const previewWidth = previewRef.value?.offsetWidth || props.previewSize
  const previewHeight = previewRef.value?.offsetHeight || props.previewSize
  let left = rect.right + gap
  let top = rect.top + (rect.height - previewHeight) / 2

  if (left + previewWidth > window.innerWidth - margin) {
    left = rect.left - previewWidth - gap
  }
  if (left < margin) {
    left = rect.left + (rect.width - previewWidth) / 2
  }
  left = Math.max(margin, Math.min(left, window.innerWidth - previewWidth - margin))
  top = Math.max(margin, Math.min(top, window.innerHeight - previewHeight - margin))

  position.left = Math.round(left)
  position.top = Math.round(top)
}

const showPreview = async () => {
  visible.value = true
  await nextTick()
  positionPreview()
}

const handleViewportChange = () => hidePreview()

watch(visible, (isVisible) => {
  if (isVisible) {
    window.addEventListener('scroll', handleViewportChange, true)
    window.addEventListener('resize', handleViewportChange)
  } else {
    window.removeEventListener('scroll', handleViewportChange, true)
    window.removeEventListener('resize', handleViewportChange)
  }
})

watch(() => props.src, hidePreview)

onBeforeUnmount(() => {
  window.removeEventListener('scroll', handleViewportChange, true)
  window.removeEventListener('resize', handleViewportChange)
})
</script>

<template>
  <span
    ref="triggerRef"
    class="hover-zoom-image"
    @mouseenter="showPreview"
    @mouseleave="hidePreview"
  >
    <el-image
      :src="src"
      :alt="alt"
      :fit="fit"
      :preview-src-list="resolvedPreviewList"
      preview-teleported
      class="hover-zoom-image__thumb"
      @click="hidePreview"
    />
    <Teleport to="body">
      <Transition name="hover-zoom-fade">
        <div
          v-if="visible"
          ref="previewRef"
          class="hover-zoom-image__preview"
          :style="previewStyle"
          aria-hidden="true"
        >
          <img
            :src="src"
            :alt="`${alt}放大预览`"
            class="hover-zoom-image__preview-img"
            draggable="false"
          />
        </div>
      </Transition>
    </Teleport>
  </span>
</template>

<style scoped>
.hover-zoom-image {
  display: inline-flex;
  overflow: hidden;
  vertical-align: middle;
  cursor: zoom-in;
}

.hover-zoom-image__thumb {
  display: block;
  width: 100%;
  height: 100%;
}

.hover-zoom-image__thumb :deep(.el-image__inner) {
  display: block;
  width: 100%;
  height: 100%;
}

.hover-zoom-image__preview {
  position: fixed;
  z-index: 9999;
  display: flex;
  align-items: center;
  justify-content: center;
  width: var(--hover-zoom-preview-size, 320px);
  height: var(--hover-zoom-preview-size, 320px);
  max-width: calc(100vw - 16px);
  max-height: calc(100vh - 16px);
  padding: 6px;
  box-sizing: border-box;
  border: 1px solid var(--admin-card-border, #e9eef7);
  border-radius: 12px;
  background: var(--card-bg, #ffffff);
  box-shadow: 0 14px 36px rgba(15, 23, 42, 0.24);
  pointer-events: none;
}

.hover-zoom-image__preview-img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: contain;
  border-radius: 6px;
  user-select: none;
}

.hover-zoom-fade-enter-active,
.hover-zoom-fade-leave-active {
  transition: opacity 0.12s ease;
}

.hover-zoom-fade-enter-from,
.hover-zoom-fade-leave-to {
  opacity: 0;
}
</style>
